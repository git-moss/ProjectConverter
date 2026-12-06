// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2021-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.projectconverter.format.ableton;

import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.automationTargetId;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.boolValue;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.child;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.children;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.doubleAttribute;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.doubleValue;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.intValue;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.path;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.value;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import com.bitwig.dawproject.Arrangement;
import com.bitwig.dawproject.BoolParameter;
import com.bitwig.dawproject.Channel;
import com.bitwig.dawproject.ContentType;
import com.bitwig.dawproject.FileReference;
import com.bitwig.dawproject.Interpolation;
import com.bitwig.dawproject.MixerRole;
import com.bitwig.dawproject.Parameter;
import com.bitwig.dawproject.Project;
import com.bitwig.dawproject.RealParameter;
import com.bitwig.dawproject.Referenceable;
import com.bitwig.dawproject.Scene;
import com.bitwig.dawproject.Send;
import com.bitwig.dawproject.SendType;
import com.bitwig.dawproject.TimeSignatureParameter;
import com.bitwig.dawproject.Track;
import com.bitwig.dawproject.Transport;
import com.bitwig.dawproject.Unit;
import com.bitwig.dawproject.Utility;
import com.bitwig.dawproject.device.Device;
import com.bitwig.dawproject.device.DeviceRole;
import com.bitwig.dawproject.device.Vst2Plugin;
import com.bitwig.dawproject.device.Vst3Plugin;
import com.bitwig.dawproject.timeline.Audio;
import com.bitwig.dawproject.timeline.BoolPoint;
import com.bitwig.dawproject.timeline.Clip;
import com.bitwig.dawproject.timeline.ClipSlot;
import com.bitwig.dawproject.timeline.Clips;
import com.bitwig.dawproject.timeline.Lanes;
import com.bitwig.dawproject.timeline.Note;
import com.bitwig.dawproject.timeline.Notes;
import com.bitwig.dawproject.timeline.Points;
import com.bitwig.dawproject.timeline.RealPoint;
import com.bitwig.dawproject.timeline.TimeUnit;
import com.bitwig.dawproject.timeline.Warp;
import com.bitwig.dawproject.timeline.Warps;

import de.mossgrabers.projectconverter.INotifier;
import de.mossgrabers.projectconverter.core.AbstractCoreTask;
import de.mossgrabers.projectconverter.core.DawProjectContainer;
import de.mossgrabers.projectconverter.core.IMediaFiles;
import de.mossgrabers.projectconverter.core.ISourceFormat;
import de.mossgrabers.projectconverter.format.Conversions;
import de.mossgrabers.projectconverter.format.reaper.ReaperMediaFiles;
import de.mossgrabers.projectconverter.vst.Vst3Preset;
import de.mossgrabers.tools.FileUtils;
import de.mossgrabers.tools.ui.Functions;
import javafx.stage.FileChooser.ExtensionFilter;


/**
 * Converts an Ableton Live set (*.als) into a dawproject structure. Needs to be state-less, all
 * state of one conversion is kept in a {@link Conversion} object.
 *
 * A Live set is a GZIP compressed XML document. Supported: MIDI, audio, group and return tracks,
 * the mixer settings (volume, panorama, track activator, sends), clips of the arrangement and of
 * the session view (clip slots are converted to scenes), VST2/VST3 plug-ins with their state and
 * the automation of the mixer, tempo and plug-in parameters. Native Live devices, racks with
 * parallel chains and Max for Live devices cannot be converted. Their settings are written to a
 * text file next to the converted project.
 *
 * @author Jürgen Moßgraber
 */
public class AbletonDetector extends AbstractCoreTask implements ISourceFormat
{
    private static final ExtensionFilter EXTENSION_FILTER       = new ExtensionFilter ("Ableton Live Set", "*.als");

    /** The minimum volume of Live, which is -inf dB. */
    private static final double          MINIMUM_VOLUME         = 0.0003162277571;

    /** Send levels are stored relative to +12dB, see the Reaper conversion of send volumes. */
    private static final double          SEND_MAX_LEVEL_DB      = 12;

    private static final int             VST2_CATEGORY_SYNTH    = 2;

    /** Types of devices which contain chains of devices. */
    private static final Set<String>     RACK_DEVICES           = Set.of ("InstrumentGroupDevice", "AudioEffectGroupDevice", "MidiEffectGroupDevice", "DrumGroupDevice");

    /** The device chains which can be inside of a rack branch. */
    private static final String []       BRANCH_DEVICE_CHAINS   =
    {
        "DeviceChain/MidiToAudioDeviceChain/Devices",
        "DeviceChain/AudioToAudioDeviceChain/Devices",
        "DeviceChain/MidiToMidiDeviceChain/Devices"
    };

    private static final String []       TIME_SIGNATURE_DENOMINATORS =
    {
        "1",
        "2",
        "4",
        "8",
        "16"
    };


    /** The kind of an automation target. */
    private enum TargetKind
    {
        TEMPO,
        VOLUME,
        PANORAMA,
        TRACK_ACTIVATOR,
        SEND,
        PLUGIN_PARAMETER,
        DEVICE_ON
    }


    /**
     * A parameter which can be automated.
     *
     * @param parameter The DAWproject parameter
     * @param kind The kind of the parameter
     */
    private record AutomationTarget (Parameter parameter, TargetKind kind)
    {
    }


    /**
     * Constructor.
     *
     * @param notifier The notifier
     */
    public AbletonDetector (final INotifier notifier)
    {
        super ("Ableton Live", notifier);
    }


    /** {@inheritDoc} */
    @Override
    public ExtensionFilter getExtensionFilter ()
    {
        return EXTENSION_FILTER;
    }


    /** {@inheritDoc} */
    @Override
    public DawProjectContainer read (final File sourceFile) throws IOException, ParseException
    {
        final Document document = this.loadDocument (sourceFile);
        if (document == null)
            return null;

        final Element top = document.getDocumentElement ();
        final Element liveSet = child (top, "LiveSet");
        if (!"Ableton".equals (top.getTagName ()) || liveSet == null)
        {
            this.notifier.logError ("IDS_NOTIFY_ABLETON_NOT_A_LIVE_SET", sourceFile.getName ());
            return null;
        }

        Referenceable.setAutoID (true);

        final String projectName = FileUtils.getNameWithoutType (sourceFile);
        final String creator = top.getAttribute ("Creator");
        final IMediaFiles mediaFiles = new ReaperMediaFiles ();
        final DawProjectContainer dawProject = new DawProjectContainer (projectName, mediaFiles);
        final Project project = dawProject.getProject ();
        project.application.name = creator + " (converted with " + Functions.getMessage ("TITLE") + ")";
        project.application.version = top.getAttribute ("MinorVersion");

        final Conversion conversion = new Conversion (sourceFile.getParentFile (), project, new AbletonDeviceReport (projectName, creator));
        this.convert (conversion, liveSet);

        for (final Map.Entry<String, File> entry: conversion.mediaFilesMap.entrySet ())
            mediaFiles.add (entry.getKey (), entry.getValue ());

        dawProject.addTextFile (projectName + " - Ableton Live devices.txt", conversion.report.getText ());
        return dawProject;
    }


    /**
     * Load the GZIP compressed XML document. Uncompressed documents are supported as well.
     *
     * @param sourceFile The Live set file
     * @return The document or null if it could not be read
     */
    private Document loadDocument (final File sourceFile)
    {
        try (final InputStream fileIn = new BufferedInputStream (new FileInputStream (sourceFile)))
        {
            fileIn.mark (2);
            final boolean isCompressed = fileIn.read () == 0x1F && fileIn.read () == 0x8B;
            fileIn.reset ();

            final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance ();
            factory.setNamespaceAware (false);
            factory.setValidating (false);
            factory.setExpandEntityReferences (false);
            final DocumentBuilder builder = factory.newDocumentBuilder ();
            return builder.parse (isCompressed ? new GZIPInputStream (fileIn, 65536) : fileIn);
        }
        catch (final IOException | SAXException | ParserConfigurationException ex)
        {
            this.notifier.logError ("IDS_NOTIFY_ERR_COULD_NOT_READ_PROJECT", ex);
            return null;
        }
    }


    /**
     * Convert the whole Live set.
     *
     * @param conversion The conversion state
     * @param liveSet The LiveSet element
     */
    private void convert (final Conversion conversion, final Element liveSet)
    {
        final Project project = conversion.project;

        final Arrangement arrangement = new Arrangement ();
        project.arrangement = arrangement;
        arrangement.lanes = new Lanes ();
        arrangement.lanes.timeUnit = TimeUnit.BEATS;

        final Element masterTrackElement = child (liveSet, "MasterTrack");
        this.convertTransport (conversion, masterTrackElement);

        // Scenes
        final List<Element> sceneElements = children (child (liveSet, "Scenes"));
        for (int i = 0; i < sceneElements.size (); i++)
        {
            final Scene scene = new Scene ();
            final String sceneName = value (sceneElements.get (i), "Name", "");
            scene.name = sceneName.isBlank () ? "Scene " + (i + 1) : sceneName;
            final Lanes sceneLanes = new Lanes ();
            sceneLanes.timeUnit = TimeUnit.BEATS;
            scene.content = sceneLanes;
            project.scenes.add (scene);
            conversion.sceneLanes.add (sceneLanes);
        }

        // Pre/post fader setting of the sends, one entry per return track
        for (final Element sendPre: children (child (liveSet, "SendsPre")))
            conversion.sendsPre.add (Boolean.valueOf (boolValue (sendPre, "", false)));

        // The master track
        final Track masterTrack = this.createTrack (conversion, masterTrackElement, "Master", MixerRole.MASTER, ContentType.AUDIO);
        project.structure.add (masterTrack);
        conversion.trackElements.put (masterTrack, masterTrackElement);

        // Return tracks need to be created first, since all tracks can send to them
        final List<Element> trackElements = children (child (liveSet, "Tracks"));
        for (final Element trackElement: trackElements)
            if ("ReturnTrack".equals (trackElement.getTagName ()))
            {
                final Track returnTrack = this.createTrack (conversion, trackElement, null, MixerRole.EFFECT_TRACK, ContentType.AUDIO);
                conversion.returnChannels.add (returnTrack.channel);
                conversion.trackElements.put (returnTrack, trackElement);
            }

        // All other tracks in the order of the set
        int returnIndex = 0;
        for (final Element trackElement: trackElements)
        {
            final Track track;
            switch (trackElement.getTagName ())
            {
                case "MidiTrack":
                    track = this.createTrack (conversion, trackElement, null, MixerRole.REGULAR, ContentType.NOTES);
                    break;
                case "AudioTrack":
                    track = this.createTrack (conversion, trackElement, null, MixerRole.REGULAR, ContentType.AUDIO);
                    break;
                case "GroupTrack":
                    track = this.createGroupTrack (conversion, trackElement);
                    break;
                case "ReturnTrack":
                    project.structure.add (conversion.findTrack (conversion.returnChannels.get (returnIndex)));
                    returnIndex++;
                    continue;
                default:
                    this.notifier.logError ("IDS_NOTIFY_ABLETON_UNSUPPORTED_TRACK", trackElement.getTagName ());
                    continue;
            }

            conversion.trackElements.put (track, trackElement);

            // Add it to the parent group or the top level
            final String groupID = value (trackElement, "TrackGroupId", "-1");
            final Track groupTrack = conversion.groupTracks.get (groupID);
            if (groupTrack == null)
                project.structure.add (conversion.getFolderOrTrack (track));
            else
                groupTrack.tracks.add (conversion.getFolderOrTrack (track));
        }

        // Now that all tracks and their sends exist, convert devices, clips and automation
        for (final Map.Entry<Track, Element> entry: conversion.trackElements.entrySet ())
        {
            final Track track = entry.getKey ();
            final Element trackElement = entry.getValue ();

            final Lanes trackLanes = new Lanes ();
            trackLanes.track = track;
            trackLanes.timeUnit = TimeUnit.BEATS;
            arrangement.lanes.lanes.add (trackLanes);
            conversion.trackLanes.put (track, trackLanes);

            final String typeName = track.channel.role == MixerRole.MASTER && track == masterTrack ? "Master" : trackElement.getTagName ().replace ("Track", "");
            conversion.report.startTrack (track.name, typeName);

            final Set<String> automatedTargets = collectAutomatedTargets (trackElement);
            track.channel.devices = this.convertDevices (conversion, track, path (trackElement, "DeviceChain/DeviceChain/Devices"), automatedTargets, 0, true);

            this.convertArrangementClips (conversion, track, trackElement, trackLanes);
            this.convertSessionClips (conversion, track, trackElement);
        }

        // Automation needs all targets (incl. the ones of the devices) to be registered
        for (final Map.Entry<Track, Element> entry: conversion.trackElements.entrySet ())
            this.convertAutomation (conversion, entry.getKey (), entry.getValue (), masterTrack);

        conversion.report.addNote ("Session clips are placed one scene after the other in the arrangement if 'Scenes' is selected for the Reaper output. Follow actions and launch settings are not converted.");
    }


    /**
     * Convert tempo and time signature.
     *
     * @param conversion The conversion state
     * @param masterTrackElement The master track element which contains the tempo
     */
    private void convertTransport (final Conversion conversion, final Element masterTrackElement)
    {
        final Project project = conversion.project;
        project.transport = new Transport ();

        final Element tempoElement = path (masterTrackElement, "DeviceChain/Mixer/Tempo");
        conversion.tempo = doubleValue (tempoElement, "Manual", 120);
        project.transport.tempo = Utility.createRealParameter (Unit.BPM, 20.0, 999.0, conversion.tempo);
        conversion.registerTarget (automationTargetId (tempoElement), project.transport.tempo, TargetKind.TEMPO);

        // Live encodes the time signature as: numerator - 1 + 99 * index of the denominator
        final TimeSignatureParameter timeSignature = new TimeSignatureParameter ();
        project.transport.timeSignature = timeSignature;
        final int encoded = intValue (path (masterTrackElement, "DeviceChain/Mixer/TimeSignature"), "Manual", 201);
        final int denominatorIndex = encoded / 99;
        timeSignature.numerator = Integer.valueOf (encoded % 99 + 1);
        timeSignature.denominator = Integer.valueOf (denominatorIndex >= 0 && denominatorIndex < TIME_SIGNATURE_DENOMINATORS.length ? Integer.parseInt (TIME_SIGNATURE_DENOMINATORS[denominatorIndex]) : 4);
    }


    /**
     * Create a track with its mixer channel.
     *
     * @param conversion The conversion state
     * @param trackElement The track element
     * @param name The name of the track, if null the name is read from the track
     * @param role The mixer role
     * @param contentType The type of the track content
     * @return The created track
     */
    private Track createTrack (final Conversion conversion, final Element trackElement, final String name, final MixerRole role, final ContentType contentType)
    {
        final Track track = new Track ();
        track.name = name == null ? value (trackElement, "Name/EffectiveName", "Track") : name;
        track.contentType = new ContentType []
        {
            contentType
        };

        final Channel channel = new Channel ();
        track.channel = channel;
        channel.role = role;
        channel.audioChannels = Integer.valueOf (2);

        final Element mixer = path (trackElement, "DeviceChain/Mixer");

        final Element volumeElement = child (mixer, "Volume");
        channel.volume = Utility.createRealParameter (Unit.LINEAR, 0.0, 2.0, doubleValue (volumeElement, "Manual", 1));
        channel.volume.name = "Volume";
        conversion.registerTarget (automationTargetId (volumeElement), channel.volume, TargetKind.VOLUME);

        final Element panElement = child (mixer, "Pan");
        channel.pan = Utility.createRealParameter (Unit.NORMALIZED, 0.0, 1.0, (doubleValue (panElement, "Manual", 0) + 1.0) / 2.0);
        channel.pan.name = "Pan";
        conversion.registerTarget (automationTargetId (panElement), channel.pan, TargetKind.PANORAMA);

        // The track activator: on = not muted
        final Element speakerElement = child (mixer, "Speaker");
        channel.mute = createBoolParameter (!boolValue (speakerElement, "Manual", true), "Mute");
        conversion.registerTarget (automationTargetId (speakerElement), channel.mute, TargetKind.TRACK_ACTIVATOR);

        conversion.allTracks.add (track);
        this.createSends (conversion, channel, mixer, trackElement);
        return track;
    }


    /**
     * Create a group track. It is stored as a folder track which contains a master track with the
     * mixer settings of the group.
     *
     * @param conversion The conversion state
     * @param trackElement The group track element
     * @return The master track of the group
     */
    private Track createGroupTrack (final Conversion conversion, final Element trackElement)
    {
        final Track groupMaster = this.createTrack (conversion, trackElement, null, MixerRole.MASTER, ContentType.AUDIO);

        final Track folder = new Track ();
        folder.name = groupMaster.name;
        folder.contentType = new ContentType []
        {
            ContentType.TRACKS
        };
        folder.tracks.add (groupMaster);
        groupMaster.name = groupMaster.name + " Master";

        conversion.groupTracks.put (trackElement.getAttribute ("Id"), folder);
        conversion.folders.put (groupMaster, folder);
        return groupMaster;
    }


    /**
     * Create the sends of a track. Only sends which are not at -inf dB are created.
     *
     * @param conversion The conversion state
     * @param channel The channel of the track
     * @param mixer The mixer element
     * @param trackElement The track element
     */
    private void createSends (final Conversion conversion, final Channel channel, final Element mixer, final Element trackElement)
    {
        if (conversion.returnChannels.isEmpty ())
            return;

        final Set<String> automatedTargets = collectAutomatedTargets (trackElement);
        final List<Element> sendHolders = children (child (mixer, "Sends"), "TrackSendHolder");
        for (int i = 0; i < sendHolders.size () && i < conversion.returnChannels.size (); i++)
        {
            final Channel destination = conversion.returnChannels.get (i);
            if (destination == channel)
                continue;

            final Element sendElement = child (sendHolders.get (i), "Send");
            final double level = doubleValue (sendElement, "Manual", MINIMUM_VOLUME);
            final String targetID = automationTargetId (sendElement);
            if (level <= MINIMUM_VOLUME && (targetID == null || !automatedTargets.contains (targetID)))
                continue;

            final Send send = new Send ();
            send.name = "Send " + (char) ('A' + i);
            send.destination = destination;
            send.volume = Utility.createRealParameter (Unit.LINEAR, 0.0, 1.0, Conversions.valueToDb (level, SEND_MAX_LEVEL_DB));
            send.enable = createBoolParameter (true, "Enable");
            send.type = i < conversion.sendsPre.size () && conversion.sendsPre.get (i).booleanValue () ? SendType.PRE : SendType.POST;
            conversion.registerTarget (targetID, send.volume, TargetKind.SEND);

            if (channel.sends == null)
                channel.sends = new ArrayList<> ();
            channel.sends.add (send);
        }
    }


    /**
     * Convert all devices of a device chain.
     *
     * @param conversion The conversion state
     * @param track The track which contains the devices
     * @param devicesElement The Devices element
     * @param automatedTargets The IDs of all automated parameters of the track
     * @param indent The indentation in the report
     * @param convert True to convert the plug-ins and add the settings of native devices to the
     *            report, false if the devices are in a parallel chain of a rack (only the names
     *            are reported)
     * @return The converted plug-in devices
     */
    private List<Device> convertDevices (final Conversion conversion, final Track track, final Element devicesElement, final Set<String> automatedTargets, final int indent, final boolean convert)
    {
        final List<Device> devices = new ArrayList<> ();
        int index = 1;
        for (final Element deviceElement: children (devicesElement))
        {
            final String deviceType = deviceElement.getTagName ();
            final boolean isOn = boolValue (deviceElement, "On/Manual", true);

            if ("PluginDevice".equals (deviceType))
            {
                if (convert)
                {
                    final Device device = this.convertPlugin (conversion, track, deviceElement, automatedTargets, indent, index);
                    if (device != null)
                        devices.add (device);
                }
                else
                    conversion.report.addNotConvertedPlugin (indent + 1, index, getPluginName (deviceElement), "inside of a rack with parallel chains");
            }
            else if (RACK_DEVICES.contains (deviceType))
                devices.addAll (this.convertRack (conversion, track, deviceElement, automatedTargets, indent, index, isOn, convert));
            else if (deviceType.startsWith ("Mx"))
                conversion.report.addMaxForLiveDevice (indent + 1, index, deviceElement, isOn);
            else
            {
                conversion.report.addNativeDevice (indent + 1, index, deviceElement, isOn, convert);
                conversion.registerNativeDevice (deviceElement, track.name);
                if (convert)
                {
                    // Replace with an equivalent device if possible
                    final AbletonNativeDevices.Result result = AbletonNativeDevices.convert (deviceElement, conversion.tempo);
                    if (result == null)
                        conversion.report.addReplacement (indent + 2, null);
                    else
                    {
                        for (final Device device: result.devices ())
                        {
                            device.enabled = createBoolParameter (isOn, "On/Off");
                            device.loaded = Boolean.TRUE;
                            devices.add (device);
                        }
                        conversion.report.addReplacement (indent + 2, result.description ());
                    }
                }
            }

            index++;
        }
        return devices;
    }


    /**
     * Convert a rack. If the rack has only one chain the plug-ins of the chain are converted (a
     * single chain is serial like the track chain). Parallel chains cannot be converted, the
     * devices are only listed in the report.
     *
     * @param conversion The conversion state
     * @param track The track which contains the devices
     * @param rackElement The rack element
     * @param automatedTargets The IDs of all automated parameters of the track
     * @param indent The indentation in the report
     * @param index The position of the rack in the chain
     * @param isOn True if the rack is active
     * @param convert False if the rack is itself inside of a parallel chain
     * @return The converted plug-in devices of the rack
     */
    private List<Device> convertRack (final Conversion conversion, final Track track, final Element rackElement, final Set<String> automatedTargets, final int indent, final int index, final boolean isOn, final boolean convert)
    {
        final List<Element> branches = children (child (rackElement, "Branches"));
        final boolean convertChain = convert && branches.size () == 1 && isOn;
        conversion.report.addRack (indent + 1, index, rackElement, isOn, branches.size (), convertChain, convert);
        conversion.registerNativeDevice (rackElement, track.name);

        final List<Device> devices = new ArrayList<> ();
        for (final Element branch: branches)
        {
            conversion.report.addChain (indent + 2, value (branch, "Name/EffectiveName", "Chain"), branch.getTagName ().replace ("Branch", ""));
            for (final String chainPath: BRANCH_DEVICE_CHAINS)
            {
                final Element chainDevices = path (branch, chainPath);
                if (chainDevices == null)
                    continue;
                devices.addAll (this.convertDevices (conversion, track, chainDevices, automatedTargets, indent + 2, convertChain));
            }
        }
        return devices;
    }


    /**
     * Convert a VST2 or VST3 plug-in device.
     *
     * @param conversion The conversion state
     * @param track The track which contains the plug-in
     * @param deviceElement The PluginDevice element
     * @param automatedTargets The IDs of all automated parameters of the track
     * @param indent The indentation in the report
     * @param index The position of the device in the chain
     * @return The device or null if it could not be converted
     */
    private Device convertPlugin (final Conversion conversion, final Track track, final Element deviceElement, final Set<String> automatedTargets, final int indent, final int index)
    {
        final Element pluginDesc = child (deviceElement, "PluginDesc");
        final List<Element> infos = children (pluginDesc);
        final Element info = infos.isEmpty () ? null : infos.get (0);
        final boolean isOn = boolValue (deviceElement, "On/Manual", true);
        if (info == null)
        {
            conversion.report.addNotConvertedPlugin (indent + 1, index, "Unknown plug-in", "no plug-in information found");
            return null;
        }

        final Device device;
        try
        {
            switch (info.getTagName ())
            {
                case "VstPluginInfo":
                    device = this.convertVst2Plugin (conversion, info);
                    break;
                case "Vst3PluginInfo":
                    device = this.convertVst3Plugin (conversion, info);
                    break;
                default:
                    conversion.report.addNotConvertedPlugin (indent + 1, index, value (info, "Name", info.getTagName ()), info.getTagName () + " is not supported");
                    return null;
            }
        }
        catch (final IOException ex)
        {
            this.notifier.logError ("IDS_NOTIFY_COULD_NOT_CONVERT_PLUGIN_STATE", ex.getMessage ());
            conversion.report.addNotConvertedPlugin (indent + 1, index, info.getTagName (), "could not convert the state: " + ex.getMessage ());
            return null;
        }

        if (device == null)
        {
            conversion.report.addNotConvertedPlugin (indent + 1, index, value (info, "PlugName", value (info, "Name", "?")), "no plug-in state found");
            return null;
        }

        device.enabled = createBoolParameter (isOn, "On/Off");
        device.loaded = Boolean.TRUE;
        conversion.registerTarget (automationTargetId (child (deviceElement, "On")), device.enabled, TargetKind.DEVICE_ON);

        // Automated parameters, the ID is the VST2 parameter index or VST3 parameter ID
        for (final Element parameterElement: children (child (deviceElement, "ParameterList")))
        {
            final Element valueElement = child (parameterElement, "ParameterValue");
            final String targetID = automationTargetId (valueElement);
            if (targetID == null || !automatedTargets.contains (targetID))
                continue;
            final int parameterID = intValue (parameterElement, "ParameterId", -1);
            if (parameterID < 0)
                continue;
            final RealParameter parameter = Utility.createRealParameter (Unit.NORMALIZED, 0, 1, doubleValue (valueElement, "Manual", 0));
            parameter.parameterID = Integer.valueOf (parameterID);
            parameter.name = value (parameterElement, "ParameterName", null);
            device.automatedParameters.add (parameter);
            conversion.registerTarget (targetID, parameter, TargetKind.PLUGIN_PARAMETER);
        }

        conversion.report.addPlugin (indent + 1, index, device.deviceName, device instanceof Vst2Plugin ? "VST2" : "VST3", isOn);
        return device;
    }


    /**
     * Get the name of a plug-in device.
     *
     * @param deviceElement The PluginDevice element
     * @return The name
     */
    private static String getPluginName (final Element deviceElement)
    {
        for (final Element info: children (child (deviceElement, "PluginDesc")))
        {
            final String name = value (info, "PlugName", value (info, "Name", null));
            if (name != null)
                return name + " (" + info.getTagName ().replace ("PluginInfo", "") + ")";
        }
        return "Unknown plug-in";
    }


    /**
     * Convert a VST2 plug-in. Live stores the plug-in chunk (the result of effGetChunk) in the
     * Buffer element. It is wrapped into a FXP file with an opaque chunk.
     *
     * @param conversion The conversion state
     * @param info The VstPluginInfo element
     * @return The device or null if there is no state
     * @throws IOException Could not create the state file
     */
    private Device convertVst2Plugin (final Conversion conversion, final Element info) throws IOException
    {
        final Element preset = path (info, "Preset/VstPreset");
        final Element bufferElement = child (preset, "Buffer");
        final byte [] chunk = bufferElement == null ? new byte [0] : HexFormat.of ().parseHex (bufferElement.getTextContent ().replaceAll ("\\s", ""));
        if (chunk.length == 0)
            return null;

        final int uniqueID = intValue (info, "UniqueId", 0);
        final Vst2Plugin device = new Vst2Plugin ();
        device.deviceID = Integer.toString (uniqueID);
        device.deviceName = value (info, "PlugName", "VST2 Plug-in");
        device.name = device.deviceName;
        // Note: the Flags value stored by Live are not the VST2 effect flags
        device.deviceRole = intValue (info, "Category", 0) == VST2_CATEGORY_SYNTH ? DeviceRole.INSTRUMENT : DeviceRole.AUDIO_FX;

        final String presetName = value (preset, "Name", "");
        final byte [] fxp = createFxp (uniqueID, intValue (info, "Version", 1), presetName, chunk);
        device.state = conversion.addPluginState (fxp, ".fxp");
        return device;
    }


    /**
     * Convert a VST3 plug-in. Live stores the processor and controller states which are wrapped
     * into a vstpreset file.
     *
     * @param conversion The conversion state
     * @param info The Vst3PluginInfo element
     * @return The device or null if there is no state
     * @throws IOException Could not create the state file
     */
    private Device convertVst3Plugin (final Conversion conversion, final Element info) throws IOException
    {
        final Element preset = path (info, "Preset/Vst3Preset");
        final byte [] processorState = readHex (child (preset, "ProcessorState"));
        if (processorState.length == 0)
            return null;
        final byte [] controllerState = readHex (child (preset, "ControllerState"));

        // The class ID is stored as 4 signed 32-bit integers
        final StringBuilder classID = new StringBuilder ();
        final Element uid = child (info, "Uid");
        for (int i = 0; i < 4; i++)
            classID.append (String.format ("%08X", Integer.valueOf (intValue (uid, "Fields." + i, 0))));

        final Vst3Plugin device = new Vst3Plugin ();
        device.deviceID = classID.toString ();
        device.deviceName = value (info, "Name", "VST3 Plug-in");
        device.name = device.deviceName;
        // Device type 1 = instrument, 2 = audio effect
        device.deviceRole = intValue (info, "DeviceType", 2) == 1 ? DeviceRole.INSTRUMENT : DeviceRole.AUDIO_FX;

        final List<byte []> chunks = new ArrayList<> ();
        chunks.add (processorState);
        if (controllerState.length > 0)
            chunks.add (controllerState);
        final ByteArrayOutputStream out = new ByteArrayOutputStream ();
        new Vst3Preset ().write (out, device.deviceID, chunks);
        device.state = conversion.addPluginState (out.toByteArray (), ".vstpreset");
        return device;
    }


    /**
     * Convert the clips of the arrangement view.
     *
     * @param conversion The conversion state
     * @param track The track
     * @param trackElement The track element
     * @param trackLanes The lanes of the track in the arrangement
     */
    private void convertArrangementClips (final Conversion conversion, final Track track, final Element trackElement, final Lanes trackLanes)
    {
        final Element sequencer = path (trackElement, "DeviceChain/MainSequencer");
        if (sequencer == null)
            return;

        final Clips clips = new Clips ();
        clips.timeUnit = TimeUnit.BEATS;

        for (final Element midiClip: children (path (sequencer, "ClipTimeable/ArrangerAutomation/Events"), "MidiClip"))
            clips.clips.add (this.convertMidiClip (midiClip, true));
        for (final Element audioClip: children (path (sequencer, "Sample/ArrangerAutomation/Events"), "AudioClip"))
        {
            final Clip clip = this.convertAudioClip (conversion, track, audioClip, true);
            if (clip != null)
                clips.clips.add (clip);
        }

        if (!clips.clips.isEmpty ())
            trackLanes.lanes.add (clips);
    }


    /**
     * Convert the clips of the session view. The clip slots are added to the matching scene.
     *
     * @param conversion The conversion state
     * @param track The track
     * @param trackElement The track element
     */
    private void convertSessionClips (final Conversion conversion, final Track track, final Element trackElement)
    {
        final List<Element> slots = children (path (trackElement, "DeviceChain/MainSequencer/ClipSlotList"), "ClipSlot");
        for (int i = 0; i < slots.size () && i < conversion.sceneLanes.size (); i++)
        {
            final Element clipValue = path (slots.get (i), "ClipSlot/Value");
            final List<Element> clipElements = children (clipValue);
            if (clipElements.isEmpty ())
                continue;

            final Element clipElement = clipElements.get (0);
            final Clip clip = "MidiClip".equals (clipElement.getTagName ()) ? this.convertMidiClip (clipElement, false) : this.convertAudioClip (conversion, track, clipElement, false);
            if (clip == null)
                continue;

            final ClipSlot clipSlot = new ClipSlot ();
            clipSlot.track = track;
            clipSlot.clip = clip;
            clipSlot.hasStop = Boolean.valueOf (boolValue (slots.get (i), "HasStop", true));
            conversion.sceneLanes.get (i).lanes.add (clipSlot);
        }
    }


    /**
     * Convert a MIDI clip.
     *
     * @param clipElement The MidiClip element
     * @param isArrangement True if it is a clip of the arrangement, false for the session view
     * @return The clip
     */
    private Clip convertMidiClip (final Element clipElement, final boolean isArrangement)
    {
        final Clip clip = createClip (clipElement, isArrangement);
        clip.contentTimeUnit = TimeUnit.BEATS;

        final Notes notes = new Notes ();
        notes.timeUnit = TimeUnit.BEATS;
        for (final Element keyTrack: children (path (clipElement, "Notes/KeyTracks"), "KeyTrack"))
        {
            final int key = intValue (keyTrack, "MidiKey", -1);
            if (key < 0 || key > 127)
                continue;
            for (final Element noteElement: children (child (keyTrack, "Notes"), "MidiNoteEvent"))
            {
                if ("false".equalsIgnoreCase (noteElement.getAttribute ("IsEnabled")))
                    continue;
                final Note note = new Note ();
                note.key = key;
                note.channel = 0;
                note.time = Double.valueOf (doubleAttribute (noteElement, "Time", 0));
                note.duration = Double.valueOf (doubleAttribute (noteElement, "Duration", 0.25));
                note.velocity = Double.valueOf (Math.min (1, doubleAttribute (noteElement, "Velocity", 100) / 127.0));
                note.releaseVelocity = Double.valueOf (Math.min (1, doubleAttribute (noteElement, "OffVelocity", 64) / 127.0));
                notes.notes.add (note);
            }
        }
        notes.notes.sort (Comparator.comparing (n -> n.time));
        clip.content = notes;

        final LoopInfo loop = new LoopInfo (clipElement);
        clip.playStart = Double.valueOf (loop.start);
        if (loop.isOn)
        {
            clip.loopStart = Double.valueOf (loop.loopStart);
            clip.loopEnd = Double.valueOf (loop.loopEnd);
        }
        else
            clip.playStop = Double.valueOf (loop.end);
        if (!isArrangement)
            clip.duration = Double.valueOf (loop.getLength ());
        return clip;
    }


    /**
     * Convert an audio clip.
     *
     * @param conversion The conversion state
     * @param track The track
     * @param clipElement The AudioClip element
     * @param isArrangement True if it is a clip of the arrangement, false for the session view
     * @return The clip or null if the audio file is not available
     */
    private Clip convertAudioClip (final Conversion conversion, final Track track, final Element clipElement, final boolean isArrangement)
    {
        final Element fileRef = path (clipElement, "SampleRef/FileRef");
        final File sampleFile = this.resolveSampleFile (conversion, fileRef);
        if (sampleFile == null)
            return null;

        final Element sampleRef = child (clipElement, "SampleRef");
        final Audio audio = new Audio ();
        audio.file = new FileReference ();
        audio.file.path = conversion.addAudioFile (sampleFile);
        audio.algorithm = "stretch";
        audio.channels = 2;
        audio.sampleRate = intValue (sampleRef, "DefaultSampleRate", 44100);
        final double durationInSamples = doubleValue (sampleRef, "DefaultDuration", 0);
        audio.duration = audio.sampleRate > 0 ? durationInSamples / audio.sampleRate : 0;

        final Clip clip = createClip (clipElement, isArrangement);
        final LoopInfo loop = new LoopInfo (clipElement);
        final double gain = doubleValue (clipElement, "SampleVolume", 1);
        if (Math.abs (gain - 1) > 0.0001 || doubleValue (clipElement, "PitchCoarse", 0) != 0 || doubleValue (clipElement, "PitchFine", 0) != 0)
            conversion.report.addNote ("The gain/transposition of the audio clip '" + (clip.name == null ? sampleFile.getName () : clip.name) + "' on track '" + track.name + "' is not converted.");

        // Fades in seconds
        final Element fades = child (clipElement, "Fades");
        if (fades != null && boolValue (clipElement, "Fade", false))
        {
            clip.fadeTimeUnit = TimeUnit.SECONDS;
            final double fadeIn = doubleValue (fades, "FadeInLength", 0);
            final double fadeOut = doubleValue (fades, "FadeOutLength", 0);
            if (fadeIn > 0)
                clip.fadeInTime = Double.valueOf (fadeIn);
            if (fadeOut > 0)
                clip.fadeOutTime = Double.valueOf (fadeOut);
        }

        if (!boolValue (clipElement, "IsWarped", false))
        {
            // Not warped: all clip times are in seconds
            clip.contentTimeUnit = TimeUnit.SECONDS;
            setClipRange (clip, loop, 0);
            wrapContent (clip, audio, TimeUnit.SECONDS, loop.isOn ? loop.loopEnd : Math.max (loop.end, audio.duration));
            if (!isArrangement)
                clip.duration = Double.valueOf (loop.getLength () * conversion.tempo / 60.0);
            return clip;
        }

        // Warped: clip times are in beats, the warp markers map beats to seconds of the audio file.
        // The warping is approximated with a constant rate (first and last warp marker).
        final List<double []> markers = new ArrayList<> ();
        for (final Element marker: children (child (clipElement, "WarpMarkers"), "WarpMarker"))
            markers.add (new double []
            {
                doubleAttribute (marker, "BeatTime", 0),
                doubleAttribute (marker, "SecTime", 0)
            });
        markers.sort (Comparator.comparingDouble (m -> m[0]));

        double secondsPerBeat = 60.0 / conversion.tempo;
        double firstBeat = 0;
        double firstSecond = 0;
        if (!markers.isEmpty ())
        {
            final double [] first = markers.get (0);
            final double [] last = markers.get (markers.size () - 1);
            firstBeat = first[0];
            firstSecond = first[1];
            if (last[0] - first[0] > 0 && last[1] - first[1] > 0)
                secondsPerBeat = (last[1] - first[1]) / (last[0] - first[0]);
            if (!isLinear (markers, secondsPerBeat))
                conversion.report.addNote ("The audio clip '" + (clip.name == null ? sampleFile.getName () : clip.name) + "' on track '" + track.name + "' uses complex warping which is approximated with a constant play rate.");
        }

        // Shift the beat time so that beat 0 is the start of the audio file
        final double beatOffset = firstBeat - firstSecond / secondsPerBeat;

        final Warps warps = new Warps ();
        warps.timeUnit = TimeUnit.BEATS;
        warps.contentTimeUnit = TimeUnit.SECONDS;
        warps.content = audio;
        final double lengthInBeats = audio.duration > 0 ? audio.duration / secondsPerBeat : 1;
        warps.events.add (createWarp (0, 0));
        warps.events.add (createWarp (lengthInBeats, lengthInBeats * secondsPerBeat));

        clip.contentTimeUnit = TimeUnit.BEATS;
        setClipRange (clip, loop, beatOffset);
        wrapContent (clip, warps, TimeUnit.BEATS, (loop.isOn ? loop.loopEnd : loop.end) - beatOffset);
        if (!isArrangement)
            clip.duration = Double.valueOf (loop.getLength ());
        return clip;
    }


    /**
     * Find the audio file of a clip. The absolute path is tried first, then the path relative to
     * the Live set.
     *
     * @param conversion The conversion state
     * @param fileRef The FileRef element
     * @return The file or null if not found
     */
    private File resolveSampleFile (final Conversion conversion, final Element fileRef)
    {
        if (fileRef == null)
            return null;

        final String absolutePath = value (fileRef, "Path", "");
        if (!absolutePath.isBlank ())
        {
            final File file = new File (absolutePath);
            if (file.isFile ())
                return file;
        }

        final String relativePath = value (fileRef, "RelativePath", "");
        if (!relativePath.isBlank ())
        {
            final File file = new File (conversion.projectFolder, relativePath);
            if (file.isFile ())
                return file;

            // Collect All and Save: Samples/... next to the set
            final File inProject = new File (conversion.projectFolder, "Samples/" + new File (relativePath).getName ());
            if (inProject.isFile ())
                return inProject;
        }

        String missing = absolutePath.isBlank () ? relativePath : absolutePath;
        if (missing.isBlank ())
        {
            final String livePack = value (fileRef, "LivePackName", "");
            missing = livePack.isBlank () ? "(sample without a file path)" : "(sample of the Live Pack '" + livePack + "')";
        }
        if (conversion.missingFiles.add (missing))
            this.notifier.logError ("IDS_NOTIFY_AUDIO_FILE_NOT_FOUND", missing);
        return null;
    }


    /**
     * Convert all automation envelopes of a track.
     *
     * @param conversion The conversion state
     * @param track The track
     * @param trackElement The track element
     * @param masterTrack The master track, which gets the tempo automation
     */
    private void convertAutomation (final Conversion conversion, final Track track, final Element trackElement, final Track masterTrack)
    {
        final List<String> notConverted = new ArrayList<> ();
        for (final Element envelope: children (path (trackElement, "AutomationEnvelopes/Envelopes"), "AutomationEnvelope"))
        {
            final String pointeeID = value (envelope, "EnvelopeTarget/PointeeId", null);
            final List<Element> events = children (path (envelope, "Automation/Events"));
            // A single event is only the initial value, no real automation
            if (pointeeID == null || events.size () < 2)
                continue;

            final AutomationTarget target = conversion.automationTargets.get (pointeeID);
            if (target == null)
            {
                notConverted.add (conversion.nativeParameterNames.getOrDefault (pointeeID, "Parameter with ID " + pointeeID));
                continue;
            }

            final Points points = createPoints (target, events);
            if (points.points.isEmpty ())
                continue;
            conversion.trackLanes.get (target.kind () == TargetKind.TEMPO ? masterTrack : track).lanes.add (points);
        }
        conversion.report.addNotConvertedAutomation (track.name, notConverted);
    }


    /**
     * Create the automation points from the Live automation events.
     *
     * @param target The automated parameter
     * @param events The FloatEvent, BoolEvent or EnumEvent elements
     * @return The points
     */
    private static Points createPoints (final AutomationTarget target, final List<Element> events)
    {
        final Points points = new Points ();
        points.timeUnit = TimeUnit.BEATS;
        points.target.parameter = target.parameter ();

        final boolean isBoolean = target.kind () == TargetKind.TRACK_ACTIVATOR || target.kind () == TargetKind.DEVICE_ON;
        switch (target.kind ())
        {
            case TEMPO -> points.unit = Unit.BPM;
            case PANORAMA, PLUGIN_PARAMETER -> points.unit = Unit.NORMALIZED;
            case VOLUME, SEND -> points.unit = Unit.LINEAR;
            default -> points.unit = null;
        }

        for (final Element event: events)
        {
            // The first event is the value before the start of the song, Live stores it at a large
            // negative time
            final double time = Math.max (0, doubleAttribute (event, "Time", 0));
            final String valueText = event.getAttribute ("Value");

            if (isBoolean)
            {
                final BoolPoint point = new BoolPoint ();
                point.time = Double.valueOf (time);
                final boolean value = "true".equalsIgnoreCase (valueText);
                // The track activator is the opposite of mute
                point.value = Boolean.valueOf (target.kind () == TargetKind.TRACK_ACTIVATOR ? !value : value);
                points.points.add (point);
                continue;
            }

            final double value;
            try
            {
                value = Double.parseDouble (valueText);
            }
            catch (final NumberFormatException _)
            {
                continue;
            }

            final RealPoint point = new RealPoint ();
            point.time = Double.valueOf (time);
            point.interpolation = Interpolation.LINEAR;
            point.value = Double.valueOf (switch (target.kind ())
            {
                case PANORAMA -> (value + 1.0) / 2.0;
                case SEND -> Conversions.valueToDb (value, SEND_MAX_LEVEL_DB);
                default -> value;
            });
            points.points.add (point);
        }
        return points;
    }


    /**
     * Get the IDs of all automated parameters of a track.
     *
     * @param trackElement The track element
     * @return The IDs of the automation targets which have an envelope
     */
    private static Set<String> collectAutomatedTargets (final Element trackElement)
    {
        final Set<String> ids = new HashSet<> ();
        for (final Element envelope: children (path (trackElement, "AutomationEnvelopes/Envelopes"), "AutomationEnvelope"))
        {
            final String pointeeID = value (envelope, "EnvelopeTarget/PointeeId", null);
            if (pointeeID != null)
                ids.add (pointeeID);
        }
        return ids;
    }


    /**
     * Create a clip with the common settings of MIDI and audio clips.
     *
     * @param clipElement The clip element
     * @param isArrangement True if it is a clip of the arrangement
     * @return The clip
     */
    private static Clip createClip (final Element clipElement, final boolean isArrangement)
    {
        final Clip clip = new Clip ();
        final String name = value (clipElement, "Name", "");
        clip.name = name.isBlank () ? null : name;
        final String annotation = value (clipElement, "Annotation", "");
        if (!annotation.isBlank ())
            clip.comment = annotation;
        if (boolValue (clipElement, "Disabled", false))
            clip.enable = Boolean.FALSE;

        if (isArrangement)
        {
            final double start = doubleValue (clipElement, "CurrentStart", doubleAttribute (clipElement, "Time", 0));
            final double end = doubleValue (clipElement, "CurrentEnd", start);
            clip.time = start;
            clip.duration = Double.valueOf (Math.max (0, end - start));
        }
        else
            clip.time = 0;
        return clip;
    }


    /**
     * Set the play start, loop and play stop of a clip.
     *
     * @param clip The clip
     * @param loop The loop information of the clip
     * @param offset An offset to subtract from all values
     */
    private static void setClipRange (final Clip clip, final LoopInfo loop, final double offset)
    {
        clip.playStart = Double.valueOf (loop.start - offset);
        if (loop.isOn)
        {
            clip.loopStart = Double.valueOf (loop.loopStart - offset);
            clip.loopEnd = Double.valueOf (loop.loopEnd - offset);
        }
        else
            clip.playStop = Double.valueOf (loop.end - offset);
    }


    /**
     * Wrap the content of an audio clip into an inner clip. The outer clip contains the position,
     * play start and loop, the inner clip the audio. This is the same structure as created by
     * Bitwig and allows the Reaper conversion to 'print' loops as several media items.
     *
     * @param clip The outer clip
     * @param content The audio or warps content
     * @param timeUnit The time unit of the content of the outer clip
     * @param duration The duration of the inner clip (the end of the loop or the clip)
     */
    private static void wrapContent (final Clip clip, final com.bitwig.dawproject.timeline.Timeline content, final TimeUnit timeUnit, final double duration)
    {
        final Clip innerClip = new Clip ();
        innerClip.time = 0;
        innerClip.duration = Double.valueOf (Math.max (0, duration));
        innerClip.contentTimeUnit = timeUnit;
        innerClip.content = content;

        // The fades are applied to the media items which are created from the inner clip
        innerClip.fadeTimeUnit = clip.fadeTimeUnit;
        innerClip.fadeInTime = clip.fadeInTime;
        innerClip.fadeOutTime = clip.fadeOutTime;
        clip.fadeInTime = null;
        clip.fadeOutTime = null;

        final Clips clips = new Clips ();
        clips.timeUnit = timeUnit;
        clips.clips.add (innerClip);
        clip.content = clips;
    }


    /**
     * Check if all warp markers are on a line with the given rate.
     *
     * @param markers The markers (beat, seconds)
     * @param secondsPerBeat The rate
     * @return True if the markers are linear
     */
    private static boolean isLinear (final List<double []> markers, final double secondsPerBeat)
    {
        if (markers.size () <= 2)
            return true;
        final double [] first = markers.get (0);
        for (final double [] marker: markers)
        {
            final double expected = first[1] + (marker[0] - first[0]) * secondsPerBeat;
            if (Math.abs (expected - marker[1]) > 0.005)
                return false;
        }
        return true;
    }


    /**
     * Create a FXP preset file with an opaque program chunk.
     *
     * @param uniqueID The unique ID of the plug-in
     * @param version The version of the plug-in
     * @param presetName The name of the preset
     * @param chunk The plug-in chunk
     * @return The FXP file content
     */
    private static byte [] createFxp (final int uniqueID, final int version, final String presetName, final byte [] chunk)
    {
        final ByteArrayOutputStream out = new ByteArrayOutputStream ();
        writeAscii (out, "CcnK");
        // Size of the remaining data
        writeIntBigEndian (out, 52 + chunk.length);
        writeAscii (out, "FPCh");
        // Format version
        writeIntBigEndian (out, 1);
        writeIntBigEndian (out, uniqueID);
        writeIntBigEndian (out, version);
        // Number of parameters - not used for opaque chunks
        writeIntBigEndian (out, 0);
        final byte [] name = new byte [28];
        final byte [] nameBytes = presetName.getBytes (StandardCharsets.US_ASCII);
        System.arraycopy (nameBytes, 0, name, 0, Math.min (27, nameBytes.length));
        out.writeBytes (name);
        writeIntBigEndian (out, chunk.length);
        out.writeBytes (chunk);
        return out.toByteArray ();
    }


    private static void writeAscii (final ByteArrayOutputStream out, final String text)
    {
        out.writeBytes (text.getBytes (StandardCharsets.US_ASCII));
    }


    private static void writeIntBigEndian (final ByteArrayOutputStream out, final int value)
    {
        out.write (value >>> 24 & 0xFF);
        out.write (value >>> 16 & 0xFF);
        out.write (value >>> 8 & 0xFF);
        out.write (value & 0xFF);
    }


    private static byte [] readHex (final Element element)
    {
        if (element == null)
            return new byte [0];
        final String hex = element.getTextContent ().replaceAll ("\\s", "");
        return hex.isEmpty () ? new byte [0] : HexFormat.of ().parseHex (hex);
    }


    private static Warp createWarp (final double time, final double contentTime)
    {
        final Warp warp = new Warp ();
        warp.time = time;
        warp.contentTime = contentTime;
        return warp;
    }


    private static BoolParameter createBoolParameter (final boolean value, final String name)
    {
        final BoolParameter parameter = new BoolParameter ();
        parameter.value = Boolean.valueOf (value);
        parameter.name = name;
        return parameter;
    }


    /**
     * The loop and start/end markers of a clip. Live stores the start marker relative to the loop
     * start.
     */
    private static class LoopInfo
    {
        final boolean isOn;
        final double  loopStart;
        final double  loopEnd;
        final double  start;
        final double  end;


        LoopInfo (final Element clipElement)
        {
            final Element loop = child (clipElement, "Loop");
            this.isOn = boolValue (loop, "LoopOn", false);
            this.loopStart = doubleValue (loop, "LoopStart", 0);
            this.loopEnd = doubleValue (loop, "LoopEnd", this.loopStart);
            this.start = this.loopStart + (this.isOn ? doubleValue (loop, "StartRelative", 0) : 0);
            this.end = doubleValue (loop, "OutMarker", this.loopEnd);
        }


        double getLength ()
        {
            return Math.max (0, this.isOn ? this.loopEnd - this.loopStart : this.end - this.start);
        }
    }


    /**
     * All state of one conversion.
     */
    private static class Conversion
    {
        final File                          projectFolder;
        final Project                       project;
        final AbletonDeviceReport           report;

        double                              tempo                = 120;

        final List<Track>                   allTracks            = new ArrayList<> ();
        final Map<Track, Element>           trackElements        = new LinkedHashMap<> ();
        final Map<Track, Lanes>             trackLanes           = new HashMap<> ();
        final Map<String, Track>            groupTracks          = new HashMap<> ();
        final Map<Track, Track>             folders              = new HashMap<> ();
        final List<Channel>                 returnChannels       = new ArrayList<> ();
        final List<Boolean>                 sendsPre             = new ArrayList<> ();
        final List<Lanes>                   sceneLanes           = new ArrayList<> ();

        final Map<String, AutomationTarget> automationTargets    = new HashMap<> ();
        final Map<String, String>           nativeParameterNames = new HashMap<> ();

        final Map<String, File>             mediaFilesMap        = new HashMap<> ();
        final Map<File, String>             audioFileIDs         = new HashMap<> ();
        final Set<String>                   missingFiles         = new HashSet<> ();


        Conversion (final File projectFolder, final Project project, final AbletonDeviceReport report)
        {
            this.projectFolder = projectFolder;
            this.project = project;
            this.report = report;
        }


        void registerTarget (final String targetID, final Parameter parameter, final TargetKind kind)
        {
            if (targetID != null)
                this.automationTargets.put (targetID, new AutomationTarget (parameter, kind));
        }


        /**
         * Remember the names of the parameters of a native device for the report of not converted
         * automation.
         *
         * @param deviceElement The device element
         * @param trackName The name of the track
         */
        void registerNativeDevice (final Element deviceElement, final String trackName)
        {
            for (final Element parameter: children (deviceElement))
            {
                final String targetID = automationTargetId (parameter);
                if (targetID != null)
                    this.nativeParameterNames.put (targetID, deviceElement.getTagName () + " / " + parameter.getTagName ());
            }
        }


        Track findTrack (final Channel channel)
        {
            for (final Track track: this.allTracks)
                if (track.channel == channel)
                    return track;
            return null;
        }


        Track getFolderOrTrack (final Track track)
        {
            return this.folders.getOrDefault (track, track);
        }


        /**
         * Register an audio file. Files with the same name from different folders get a unique
         * name.
         *
         * @param file The audio file
         * @return The ID (path) of the file in the project
         */
        String addAudioFile (final File file)
        {
            return this.audioFileIDs.computeIfAbsent (file, f -> {
                final String name = f.getName ();
                String id = "samples/" + name;
                int counter = 2;
                while (this.mediaFilesMap.containsKey (id))
                {
                    final int dot = name.lastIndexOf ('.');
                    id = "samples/" + (dot > 0 ? name.substring (0, dot) + "_" + counter + name.substring (dot) : name + "_" + counter);
                    counter++;
                }
                this.mediaFilesMap.put (id, f);
                return id;
            });
        }


        /**
         * Store a plug-in state in a temporary file.
         *
         * @param data The content of the state file
         * @param fileEnding The file ending, e.g. '.fxp'
         * @return The file reference to the state
         * @throws IOException Could not write the temporary file
         */
        FileReference addPluginState (final byte [] data, final String fileEnding) throws IOException
        {
            final File tempFile = File.createTempFile ("dawproject-", "-converter");
            tempFile.deleteOnExit ();
            try (final FileOutputStream out = new FileOutputStream (tempFile))
            {
                out.write (data);
            }

            final FileReference state = new FileReference ();
            state.external = Boolean.FALSE;
            state.path = "plugins/" + UUID.randomUUID ().toString () + fileEnding;
            this.mediaFilesMap.put (state.path, tempFile);
            return state;
        }
    }
}
