// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2021-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.projectconverter.format.reaper;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;

import com.bitwig.dawproject.Arrangement;
import com.bitwig.dawproject.BoolParameter;
import com.bitwig.dawproject.Channel;
import com.bitwig.dawproject.ContentType;
import com.bitwig.dawproject.Interpolation;
import com.bitwig.dawproject.Lane;
import com.bitwig.dawproject.MetaData;
import com.bitwig.dawproject.MixerRole;
import com.bitwig.dawproject.Parameter;
import com.bitwig.dawproject.Project;
import com.bitwig.dawproject.RealParameter;
import com.bitwig.dawproject.Scene;
import com.bitwig.dawproject.Send;
import com.bitwig.dawproject.SendType;
import com.bitwig.dawproject.TimeSignatureParameter;
import com.bitwig.dawproject.Track;
import com.bitwig.dawproject.Transport;
import com.bitwig.dawproject.Unit;
import com.bitwig.dawproject.device.BuiltinDevice;
import com.bitwig.dawproject.device.ClapPlugin;
import com.bitwig.dawproject.device.Device;
import com.bitwig.dawproject.device.DeviceRole;
import com.bitwig.dawproject.device.EqBand;
import com.bitwig.dawproject.device.Equalizer;
import com.bitwig.dawproject.device.Plugin;
import com.bitwig.dawproject.device.Vst2Plugin;
import com.bitwig.dawproject.device.Vst3Plugin;
import com.bitwig.dawproject.timeline.Audio;
import com.bitwig.dawproject.timeline.BoolPoint;
import com.bitwig.dawproject.timeline.Clip;
import com.bitwig.dawproject.timeline.ClipSlot;
import com.bitwig.dawproject.timeline.Clips;
import com.bitwig.dawproject.timeline.IntegerPoint;
import com.bitwig.dawproject.timeline.Lanes;
import com.bitwig.dawproject.timeline.Marker;
import com.bitwig.dawproject.timeline.Markers;
import com.bitwig.dawproject.timeline.MediaFile;
import com.bitwig.dawproject.timeline.Note;
import com.bitwig.dawproject.timeline.Notes;
import com.bitwig.dawproject.timeline.Point;
import com.bitwig.dawproject.timeline.Points;
import com.bitwig.dawproject.timeline.RealPoint;
import com.bitwig.dawproject.timeline.TimeSignaturePoint;
import com.bitwig.dawproject.timeline.TimeUnit;
import com.bitwig.dawproject.timeline.Timeline;
import com.bitwig.dawproject.timeline.Video;
import com.bitwig.dawproject.timeline.Warp;
import com.bitwig.dawproject.timeline.Warps;

import de.mossgrabers.projectconverter.INotifier;
import de.mossgrabers.projectconverter.core.AbstractCoreTask;
import de.mossgrabers.projectconverter.core.DawProjectContainer;
import de.mossgrabers.projectconverter.core.IDestinationFormat;
import de.mossgrabers.projectconverter.core.IMediaFiles;
import de.mossgrabers.projectconverter.core.TempoChange;
import de.mossgrabers.projectconverter.core.TempoMap;
import de.mossgrabers.projectconverter.core.TimeUtils;
import de.mossgrabers.projectconverter.format.Conversions;
import de.mossgrabers.projectconverter.format.reaper.model.Chunk;
import de.mossgrabers.projectconverter.format.reaper.model.ClapChunkHandler;
import de.mossgrabers.projectconverter.format.reaper.model.Node;
import de.mossgrabers.projectconverter.format.reaper.model.ReaperMidiEvent;
import de.mossgrabers.projectconverter.format.reaper.model.ReaperProject;
import de.mossgrabers.projectconverter.format.reaper.model.VstChunkHandler;
import de.mossgrabers.projectconverter.utils.UniqueName;
import de.mossgrabers.tools.ExecutionTimer;
import de.mossgrabers.tools.ui.BasicConfig;
import de.mossgrabers.tools.ui.Functions;
import de.mossgrabers.tools.ui.panel.BoxPanel;
import javafx.collections.ObservableList;
import javafx.geometry.Orientation;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;


/**
 * Converts a Reaper project file (the already loaded chunks to be more specific) into a dawproject
 * structure. Needs to be state-less.
 *
 * @author Jürgen Moßgraber
 */
public class ReaperCreator extends AbstractCoreTask implements IDestinationFormat
{
    private static final String                ERR_UNSUPPORTED_PLUGIN_AUTOMATION = "IDS_NOTIFY_UNSUPPORTED_PLUGIN_AUTOMATION";

    private static final int                   TICKS_PER_QUARTER_NOTE            = 960;
    /** The velocity for notes which have none. */
    private static final int                   DEFAULT_VELOCITY                  = 100;
    /** The envelopes which contain volume values. */
    private static final Set<String>           VOLUME_ENVELOPES                  = Set.of (ReaperTags.MASTER_VOLUME_ENVELOPE, ReaperTags.TRACK_VOLUME_ENVELOPE, ReaperTags.TRACK_AUX_ENVELOPE);
    /** Ignore rests of a loop which are caused by rounding errors. */
    private static final double                MINIMUM_ITEM_LENGTH               = 0.0001;
    /** The maximum distance of a tempo and a signature change to be at the same position. */
    private static final double                SAME_TIME_TOLERANCE               = 0.000001;
    /** Ignore notes at the borders of a range which are only visible due to rounding errors. */
    private static final double                NOTE_TOLERANCE                    = 0.000001;
    /** The maximum distance to the start/end of the parent clip to use its fades. */
    private static final double                FADE_TOLERANCE                    = 0.001;

    private static final String                CLIPS_SOURCE                      = "CLIPS_SOURCE";
    private static final Map<Class<?>, String> PLUGIN_TYPES                      = new HashMap<> ();
    private static final Map<String, String>   MEDIA_FILE_TYPES                  = new HashMap<> ();
    static
    {
        PLUGIN_TYPES.put (Vst2Plugin.class, ReaperTags.PLUGIN_VST_2);
        PLUGIN_TYPES.put (Vst3Plugin.class, ReaperTags.PLUGIN_VST_3);
        PLUGIN_TYPES.put (ClapPlugin.class, ReaperTags.PLUGIN_CLAP);

        MEDIA_FILE_TYPES.put ("wav", "WAVE");
        MEDIA_FILE_TYPES.put ("flac", "FLAC");
        MEDIA_FILE_TYPES.put ("mp3", "MP3");
        MEDIA_FILE_TYPES.put ("ogg", "VORBIS");
        MEDIA_FILE_TYPES.put ("mp4", ReaperTags.SOURCE_TYPE_VIDEO);
    }


    /** Helper structure to create a flat track list. */
    private static class TrackInfo
    {
        Track folder    = null;
        Track track     = null;
        int   type      = 0;
        int   direction = 0;
    }


    private ToggleGroup arrangementOrScenesGroup;


    /**
     * Constructor.
     *
     * @param notifier The notifier
     */
    public ReaperCreator (final INotifier notifier)
    {
        super ("Reaper", notifier);
    }


    /** {@inheritDoc} */
    @Override
    public javafx.scene.Node getEditPane ()
    {
        final BoxPanel panel = new BoxPanel (Orientation.VERTICAL);

        panel.createSeparator ("@IDS_ARRANGEMENT_OR_SCENES");
        this.arrangementOrScenesGroup = new ToggleGroup ();
        final RadioButton order1 = panel.createRadioButton ("@IDS_SOURCE_ARRANGEMENT");
        order1.setAccessibleHelp (Functions.getMessage ("IDS_ARRANGEMENT_OR_SCENES"));
        order1.setToggleGroup (this.arrangementOrScenesGroup);
        final RadioButton order2 = panel.createRadioButton ("@IDS_SOURCE_SCENES");
        order2.setAccessibleHelp (Functions.getMessage ("IDS_ARRANGEMENT_OR_SCENES"));
        order2.setToggleGroup (this.arrangementOrScenesGroup);

        return panel.getPane ();
    }


    /** {@inheritDoc} */
    @Override
    public void loadSettings (final BasicConfig config)
    {
        final int sourceIndex = config.getInteger (CLIPS_SOURCE, 0);
        final ObservableList<Toggle> toggles = this.arrangementOrScenesGroup.getToggles ();
        this.arrangementOrScenesGroup.selectToggle (toggles.get (sourceIndex < toggles.size () ? sourceIndex : 0));
    }


    /** {@inheritDoc} */
    @Override
    public void saveSettings (final BasicConfig config)
    {
        final ObservableList<Toggle> toggles = this.arrangementOrScenesGroup.getToggles ();
        for (int i = 0; i < toggles.size (); i++)
            if (toggles.get (i).isSelected ())
            {
                config.setInteger (CLIPS_SOURCE, i);
                break;
            }
    }


    /** {@inheritDoc} */
    @Override
    public boolean needsOverwrite (final String projectName, final File outputPath)
    {
        return getOutputPath (projectName, outputPath).exists ();
    }


    private static File getOutputPath (final String projectName, final File outputPath)
    {
        return new File (outputPath, projectName);
    }


    /** {@inheritDoc} */
    @Override
    public void write (final DawProjectContainer dawProject, final File outputPath) throws IOException
    {
        final Parameters parameters = new Parameters ();

        final Chunk rootChunk = new Chunk ();
        final Project project = dawProject.getProject ();

        setNode (rootChunk, ReaperTags.PROJECT_ROOT, "0.1", "6.33/win64");
        // Show only 1 row of tracks in the mixer and the master track on the right
        addNode (rootChunk, ReaperTags.PROJECT_MIXERUI_FLAGS, "11", "53");

        convertMetadata (dawProject.getMetadata (), rootChunk);
        final boolean arrangementIsBeats = TimeUtils.getArrangementTimeUnit (project.arrangement);
        convertTransport (project, rootChunk, parameters);

        // The tempo changes belong to the arrangement
        final boolean isArrangement = this.arrangementOrScenesGroup.getToggles ().get (0).isSelected ();
        createTempoMap (project, parameters);
        if (!isArrangement)
            parameters.tempoMap = parameters.tempoMap.getStartTempo ();

        final List<Lane> lanes = project.structure;
        if (lanes == null)
            return;

        try (final IMediaFiles mediaFiles = dawProject.getMediaFiles ())
        {
            // Find the master track and handle it separately - this is not stable since it requires
            // the name to be Master
            final Track masterTrack = this.findMastertrack (mediaFiles, rootChunk, lanes, parameters);
            if (masterTrack == null)
                this.notifier.logError ("IDS_NOTIFY_NO_MASTERTRACK_FOUND");

            this.convertTracks (mediaFiles, lanes, rootChunk, parameters);

            // Time values are always in seconds, these indicators seem to be only for visual
            // information
            addNode (rootChunk, ReaperTags.PROJECT_TIME_LOCKMODE, "1");
            addNode (rootChunk, ReaperTags.PROJECT_TIME_ENV_LOCKMODE, "1");

            if (isArrangement)
                this.convertArrangementLanes (rootChunk, project, masterTrack, parameters, arrangementIsBeats);
            else
                this.convertScenes (rootChunk, project, masterTrack, parameters, arrangementIsBeats);

            this.saveProject (rootChunk, dawProject, mediaFiles, parameters, getOutputPath (dawProject.getName (), outputPath));
        }
    }


    private Track findMastertrack (final IMediaFiles mediaFiles, final Chunk rootChunk, final List<Lane> lanes, final Parameters parameters) throws IOException
    {
        Track mastertrack = null;

        for (final Lane lane: lanes)
            if (lane instanceof final Track track && "Master".equals (track.name) && track.channel != null && track.channel.role == MixerRole.MASTER)
            {
                lanes.remove (track);
                mastertrack = track;
                break;
            }
            else if (lane instanceof final Channel channel && channel.role == MixerRole.MASTER)
            {
                lanes.remove (channel);
                mastertrack = wrapChannelIntoTrack (channel);
                break;
            }

        if (mastertrack != null)
            this.convertMaster (mediaFiles, mastertrack, rootChunk, parameters);

        // Wrap all other top level channels into a track
        for (int i = 0; i < lanes.size (); i++)
        {
            final Lane lane = lanes.get (i);
            if (lane instanceof final Channel channel)
                lanes.set (i, wrapChannelIntoTrack (channel));
        }

        return mastertrack;
    }


    private static Track wrapChannelIntoTrack (final Channel channel)
    {
        final Track track = new Track ();
        track.channel = channel;
        track.name = channel.name;
        track.contentType = new ContentType []
        {
            ContentType.AUDIO
        };
        return track;
    }


    /**
     * Stores the filled Reaper structure into the given file.
     *
     * @param rootChunk The root chunk of the Reaper project to store
     * @param dawProject The name of the project file to store to
     * @param mediaFiles The media files
     * @param parameters The parameters
     * @param destinationPath The path to store the project and media files to
     * @throws IOException Could not write the file
     */
    private void saveProject (final Chunk rootChunk, final DawProjectContainer dawProject, final IMediaFiles mediaFiles, final Parameters parameters, final File destinationPath) throws IOException
    {
        if (!destinationPath.exists () && !destinationPath.mkdir ())
        {
            this.notifier.logError ("IDS_NOTIFY_COULD_NOT_CREATE_OUTPUT_DIR");
            return;
        }

        final String projectName = dawProject.getName () + ".rpp";
        final File outputFile = new File (destinationPath, projectName);

        // Store the project file
        final String formattedChunk = ReaperProject.format (rootChunk);
        try (final FileWriter writer = new FileWriter (outputFile, StandardCharsets.UTF_8))
        {
            writer.append (formattedChunk);
        }

        final ExecutionTimer timer = new ExecutionTimer ();
        timer.start ();

        // Store all referenced media files
        for (final Map.Entry<String, String> entry: parameters.mediaFileNames.entrySet ())
        {
            if (this.notifier.isCancelled ())
                return;

            final String mediaFile = entry.getKey ();
            final File sampleOutputFile = new File (destinationPath, entry.getValue ());
            try (final InputStream in = mediaFiles.stream (mediaFile))
            {
                final Path path = sampleOutputFile.toPath ();
                this.notifier.log ("IDS_NOTIFY_WRITING_AUDIO_FILE", path.toString ());
                Files.copy (in, path, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (final FileNotFoundException _)
            {
                this.notifier.logError ("IDS_NOTIFY_AUDIO_FILE_NOT_FOUND", mediaFile);
            }
            catch (final IOException _)
            {
                this.notifier.logError ("IDS_NOTIFY_COULD_NOT_CREATE_AUDIO_CHUNK", mediaFile);
            }
        }

        timer.stop ();
        timer.print (System.out);
    }


    /**
     * Assigns the metadata to different Reaper settings.
     *
     * @param metadata The metadata to read from
     * @param rootChunk The root chunk to add the information
     */
    private static void convertMetadata (final MetaData metadata, final Chunk rootChunk)
    {
        // Only one Authors field in Reaper
        final StringBuilder sb = new StringBuilder ();
        if (metadata.artist != null && !metadata.artist.isBlank ())
            sb.append (metadata.artist);
        if (metadata.producer != null && !metadata.producer.isBlank ())
        {
            if (!sb.isEmpty ())
                sb.append (", ");
            sb.append (metadata.producer);
        }
        if (metadata.composer != null && !metadata.composer.isBlank ())
        {
            if (!sb.isEmpty ())
                sb.append (", ");
            sb.append (metadata.composer);
        }
        if (metadata.songwriter != null && !metadata.songwriter.isBlank ())
        {
            if (!sb.isEmpty ())
                sb.append (", ");
            sb.append (metadata.songwriter);
        }

        final String author = sb.toString ();
        if (!author.isBlank ())
            addNode (rootChunk, ReaperTags.PROJECT_AUTHOR, author);

        // Comment goes into the Notes
        if (metadata.comment != null)
            createNotesChunk (rootChunk, metadata.comment, ReaperTags.PROJECT_NOTES);

        // Fill render metadata
        final Chunk renderChunk = addChunk (rootChunk, ReaperTags.PROJECT_RENDER_METADATA);
        if (metadata.comment != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:COMM", metadata.comment.replace ("\r", "").replace ("\n", " "));
        if (metadata.composer != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TCOM", metadata.composer);
        if (metadata.songwriter != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TCOM", metadata.songwriter);
        if (metadata.genre != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TCON", metadata.genre);
        if (metadata.copyright != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TCOP", metadata.copyright);
        if (metadata.producer != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TIPL", metadata.producer);
        if (metadata.title != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TIT2", metadata.title);
        if (metadata.artist != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TPE1", metadata.artist);
        if (metadata.originalArtist != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TPE2", metadata.originalArtist);
        if (metadata.year != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TYER", metadata.year);
        if (metadata.album != null)
            addNode (renderChunk, ReaperTags.METADATA_TAG, "ID3:TALB", metadata.album);
    }


    private static void createNotesChunk (final Chunk rootChunk, final String comment, final String tag)
    {
        final Chunk notesChunk = addChunk (rootChunk, tag, "0");
        final String [] commentLines = comment.split ("\\R");
        for (final String line: commentLines)
            addNode (notesChunk, "|" + line);
    }


    /**
     * Assigns the Transport data to different Reaper settings.
     *
     * @param project The project to read from
     * @param rootChunk The root chunk to add the information
     * @param parameters The parameters
     */
    private static void convertTransport (final Project project, final Chunk rootChunk, final Parameters parameters)
    {
        // The transport and all of its values are optional
        final Transport transport = project.transport;
        final RealParameter tempo = transport == null ? null : transport.tempo;
        final TimeSignatureParameter timeSignature = transport == null ? null : transport.timeSignature;

        parameters.tempo = tempo == null || tempo.value == null ? Double.valueOf (120) : tempo.value;
        parameters.numerator = timeSignature == null || timeSignature.numerator == null ? 4 : timeSignature.numerator.intValue ();
        parameters.denominator = timeSignature == null || timeSignature.denominator == null ? 4 : timeSignature.denominator.intValue ();
        addNode (rootChunk, ReaperTags.PROJECT_TEMPO, parameters.tempo.toString (), Integer.toString (parameters.numerator), Integer.toString (parameters.denominator));
    }


    /**
     * Find the tempo and time signature automation and create the tempo map from it.
     *
     * @param project The project to read from
     * @param parameters The parameters
     */
    private static void createTempoMap (final Project project, final Parameters parameters)
    {
        final Arrangement arrangement = project.arrangement;
        final Transport transport = project.transport;
        // Beats is the default if there is no time unit set
        boolean tempoIsBeats = true;
        if (arrangement != null)
        {
            final boolean arrangementIsBeats = TimeUtils.getArrangementTimeUnit (arrangement);

            Automation tempoAutomation = null;
            if (arrangement.tempoAutomation != null)
                tempoAutomation = new Automation (arrangement.tempoAutomation, TimeUtils.updateIsBeats (arrangement.tempoAutomation, true));
            else if (transport != null && transport.tempo != null)
                tempoAutomation = findAutomation (arrangement.lanes, transport.tempo, arrangementIsBeats);
            if (tempoAutomation != null)
            {
                parameters.tempoEnvelope = tempoAutomation.points;
                tempoIsBeats = tempoAutomation.isBeats;
            }

            // ProjectConverter up to version 1.2.14 did set the time unit (seconds) only for the
            // tempo automation
            if (arrangement.timeSignatureAutomation != null)
                parameters.signatureAutomation = new Automation (arrangement.timeSignatureAutomation, TimeUtils.updateIsBeats (arrangement.timeSignatureAutomation, tempoIsBeats));
            else if (transport != null && transport.timeSignature != null)
                parameters.signatureAutomation = findAutomation (arrangement.lanes, transport.timeSignature, arrangementIsBeats);
        }

        parameters.tempoMap = TempoMap.create (parameters.tempoEnvelope, tempoIsBeats, parameters.tempo.doubleValue ());
    }


    /**
     * Find the automation of a parameter in the lanes.
     *
     * @param lanes The lanes to search, might be null
     * @param parameter The parameter
     * @param isBeats True if the time base of the parent is in beats
     * @return The automation or null if there is none
     */
    private static Automation findAutomation (final Lanes lanes, final Parameter parameter, final boolean isBeats)
    {
        if (lanes == null || lanes.lanes == null)
            return null;

        final boolean lanesIsBeats = TimeUtils.updateIsBeats (lanes, isBeats);
        for (final Timeline timeline: lanes.lanes)
        {
            if (timeline instanceof final Points points && points.target != null && points.target.parameter == parameter)
                return new Automation (points, TimeUtils.updateIsBeats (points, lanesIsBeats));
            if (timeline instanceof final Lanes childLanes)
            {
                final Automation automation = findAutomation (childLanes, parameter, lanesIsBeats);
                if (automation != null)
                    return automation;
            }
        }
        return null;
    }


    /**
     * Assigns the Master track data to different Reaper settings.
     *
     * @param mediaFiles Access to additional media files
     * @param masterTrack The master track
     * @param rootChunk The root chunk to add the information
     * @param parameters The parameters
     * @throws IOException Units must be linear
     */
    private void convertMaster (final IMediaFiles mediaFiles, final Track masterTrack, final Chunk rootChunk, final Parameters parameters) throws IOException
    {
        if (masterTrack.channel == null)
            return;

        final Channel channel = masterTrack.channel;

        addNode (rootChunk, ReaperTags.MASTER_NUMBER_OF_CHANNELS, channel.audioChannels == null ? "2" : channel.audioChannels.toString ());

        if (channel.volume != null && channel.pan != null)
            addNode (rootChunk, ReaperTags.MASTER_VOLUME_PAN, this.convertVolume (channel.volume, 0), this.convertPanorama (channel.pan));

        int state = channel.solo != null && channel.solo.booleanValue () ? 2 : 0;

        if (getBoolValue (channel.mute, false))
            state |= 1;
        addNode (rootChunk, ReaperTags.MASTER_MUTE_SOLO, Integer.toString (state));

        if (masterTrack.color != null)
            addNode (rootChunk, ReaperTags.MASTER_COLOR, Integer.toString (this.fromHexColor (masterTrack.color)));

        this.convertDevices (mediaFiles, masterTrack.name, channel.devices, masterTrack.loaded == null || masterTrack.loaded.booleanValue (), rootChunk, ReaperTags.MASTER_CHUNK_FXCHAIN, parameters);
    }


    /**
     * Assigns the data of all Tracks to different Reaper settings.
     *
     * @param mediaFiles Access to additional media files
     * @param lanes The lanes which contain the tracks to convert
     * @param rootChunk The root chunk to add the information
     * @param parameters The parameters
     * @throws IOException Units must be linear
     */
    private void convertTracks (final IMediaFiles mediaFiles, final List<Lane> lanes, final Chunk rootChunk, final Parameters parameters) throws IOException
    {
        final List<TrackInfo> flatTracks = new ArrayList<> ();
        this.createTrackStructure (getTracks (lanes), flatTracks, true, parameters);

        for (int i = 0; i < flatTracks.size (); i++)
            this.convertTrack (mediaFiles, flatTracks, i, rootChunk, parameters);

        // Set sends and create automation
        for (final TrackInfo trackInfo: flatTracks)
        {
            final Track track = trackInfo.track;
            if (track != null)
                this.convertSends (track, parameters);
        }
    }


    /**
     * Convert all sends of the track.
     *
     * @param track The track
     * @param parameters The parameters
     */
    private void convertSends (final Track track, final Parameters parameters)
    {
        if (track.channel == null || track.channel.sends == null)
            return;

        for (final Send send: track.channel.sends)
        {
            if (send.destination == null || send.volume == null)
                continue;

            final Track destinationTrack = parameters.channelMapping.get (send.destination);
            if (destinationTrack != null)
            {
                final Chunk auxChunk = parameters.chunkMapping.get (destinationTrack);
                final Integer index = parameters.trackMapping.get (track);
                if (auxChunk != null && index != null)
                {
                    // Don't create feedback effects since Reaper mutes the FX track(s) completely
                    final boolean isMuted = !getBoolValue (send.enable, true);
                    if (isMuted && track.channel.role == MixerRole.EFFECT_TRACK)
                        continue;

                    final String mode = send.type == null || send.type == SendType.POST ? "0" : "1";
                    final String volume = this.convertVolume (send.volume, 0);
                    final String pan = this.convertSendPanorama (send.pan);
                    final Node receiveNode = addNode (auxChunk, ReaperTags.TRACK_AUX_RECEIVE, index.toString (), mode, volume, pan, isMuted ? "1" : "0");
                    parameters.sendMapping.put (send, new SendReceive (auxChunk, receiveNode));
                }
            }
        }
    }


    /**
     * Assigns the data of all Devices of a track to different Reaper settings.
     *
     * @param mediaFiles Access to additional media files
     * @param trackName The name of the track
     * @param devices The devices to convert
     * @param isTrackActive Is the track active?
     * @param parentChunk The chunk where to add the data
     * @param fxChainName The name of the FX chain chunk
     * @param parameters The parameters, the automated VST parameters are registered there
     * @throws IOException Could not create the VST chunks
     */
    private void convertDevices (final IMediaFiles mediaFiles, final String trackName, final List<Device> devices, final boolean isTrackActive, final Chunk parentChunk, final String fxChainName, final Parameters parameters) throws IOException
    {
        if (devices == null || devices.isEmpty ())
            return;

        final Chunk fxChunk = addChunk (parentChunk, fxChainName);

        for (final Device device: devices)
            if (device instanceof BuiltinDevice)
            {
                // TODO Support built-in devices
                if (!isUnusedEqualizer (device))
                    this.notifier.logError ("IDS_NOTIFY_BUILT_IN_DEVICE_NOT_CONVERTED", trackName, device.deviceName);
            }
            else if (device.state != null)
            {
                this.convertDevice (device, fxChunk, mediaFiles, isTrackActive);
                if (device instanceof Vst2Plugin || device instanceof Vst3Plugin)
                {
                    final List<Node> nodes = fxChunk.getChildNodes ();
                    final Node pluginNode = nodes.get (nodes.size () - 1);
                    for (final Parameter parameter: device.automatedParameters)
                        parameters.deviceParameters.put (parameter, new DeviceParameter (device, fxChunk, pluginNode));
                }
            }
    }


    /**
     * Get the name of a track for log messages.
     *
     * @param track The track
     * @param parameters The parameters
     * @return The name or the number of the track in Reaper if the track has no name
     */
    private static String getTrackLabel (final Track track, final Parameters parameters)
    {
        final Integer index = parameters.trackMapping.get (track);
        return track.name == null || track.name.isBlank () ? index == null ? "" : Integer.toString (index.intValue () + 1) : track.name;
    }


    /**
     * Check if a device is an equalizer of which all bands are off. Cubase adds one to nearly all
     * channels.
     *
     * @param device The device to check
     * @return True if it is an equalizer which has no effect
     */
    private static boolean isUnusedEqualizer (final Device device)
    {
        if (!(device instanceof final Equalizer equalizer))
            return false;
        for (final EqBand band: equalizer.bands)
            if (getBoolValue (band.enabled, true))
                return false;
        return true;
    }


    /**
     * Assigns the data of one Device of a track to different Reaper settings.
     *
     * @param device The device to convert
     * @param fxChunk The FX chunk where to add the device information
     * @param mediaFiles Access to additional media files
     * @param isTrackActive Is the track active?
     * @throws IOException Could not create the VST chunks
     */
    private void convertDevice (final Device device, final Chunk fxChunk, final IMediaFiles mediaFiles, final boolean isTrackActive) throws IOException
    {
        final boolean bypass = !getBoolValue (device.enabled, true);
        final boolean offline = !isTrackActive || device.loaded != null && !device.loaded.booleanValue ();
        addNode (fxChunk, ReaperTags.FXCHAIN_BYPASS, bypass ? "1" : "0", offline ? "1" : "0");

        if (device instanceof Vst2Plugin || device instanceof Vst3Plugin)
            this.convertVstDevice (device, fxChunk, mediaFiles);
        else if (device instanceof final ClapPlugin clapPlugin)
            this.convertClapDevice (clapPlugin, fxChunk, mediaFiles);
        else
            // Note: AU plug-ins can be supported here but only necessary if there is another
            // project source format besides Reaper which supports AU (Bitwig does not).
            this.notifier.logError ("IDS_NOTIFY_PLUGIN_TYPE_NOT_SUPPORTED", device.getClass ().getName ());
    }


    /**
     * Convert a VST device to Reaper.
     *
     * @param device The device to convert
     * @param fxChunk The FX chunk where to add the device information
     * @param mediaFiles Access to additional media files
     * @throws IOException Could not create the VST chunks
     */
    private void convertVstDevice (final Device device, final Chunk fxChunk, final IMediaFiles mediaFiles) throws IOException
    {
        // Create the Reaper device ID for the VST chunk
        final StringBuilder id = new StringBuilder ();
        if (device instanceof Vst2Plugin)
        {
            final StringBuilder fakeVst3ID = new StringBuilder ("VST");
            // VST2 ID transformed to ASCII text
            final int vstID = Integer.parseInt (device.deviceID);
            fakeVst3ID.append (intToText (vstID));
            // First 9 lower case characters of the device name
            String fakeID = fakeVst3ID.append (device.deviceName.toLowerCase (Locale.US)).toString ();
            fakeID = fakeID.substring (0, Math.min (16, fakeID.length ()));

            id.append (device.deviceID).append ("<");
            for (int i = 0; i < 16; i++)
                id.append (i < fakeID.length () ? Integer.toHexString (fakeID.charAt (i)) : "00");
            id.append (">");
        }
        else if (device instanceof Vst3Plugin)
        {
            // The ID might be formatted as a UUID with dashes
            final String deviceID = device.deviceID.replace ("-", "");
            // Quick and dirty endian change
            final String [] uuidParts = new String [5];
            uuidParts[0] = deviceID.substring (0, 8);
            uuidParts[1] = deviceID.substring (8, 12);
            uuidParts[2] = deviceID.substring (12, 16);
            uuidParts[3] = deviceID.substring (16, 20);
            uuidParts[4] = deviceID.substring (20, 32);
            final UUID uuid = UUID.fromString (flipBytes (uuidParts[0]) + "-" + flipBytes (uuidParts[1]) + "-" + flipBytes (uuidParts[2]) + "-" + uuidParts[3] + "-" + uuidParts[4]);
            id.append (calculateFNV1AHash (uuid)).append ("{").append (deviceID).append ("}");
        }

        final Chunk vstChunk = addChunk (fxChunk, ReaperTags.CHUNK_VST, createDeviceName (device), "", "0", "", id.toString ());
        try (final InputStream in = mediaFiles.stream (device.state.path))
        {
            new VstChunkHandler (device instanceof Vst2Plugin, null).fileToChunk (in, vstChunk);
        }
        catch (final FileNotFoundException _)
        {
            this.notifier.logError ("IDS_NOTIFY_DEVICE_STATE_FILE_NOT_FOUND", device.state.path);
        }
        catch (final IOException _)
        {
            this.notifier.logError ("IDS_NOTIFY_COULD_NOT_CREATE_VST_CHUNK", device.state.path);
        }
    }


    private static int calculateFNV1AHash (final UUID uuid)
    {
        final ByteBuffer buffer = ByteBuffer.wrap (new byte [16]);
        buffer.putLong (uuid.getMostSignificantBits ());
        buffer.putLong (uuid.getLeastSignificantBits ());

        final int FNV_PRIME = 0x01000193;
        final int FNV_OFFSET_BASIS = 0x811c9dc5;

        int checksum = FNV_OFFSET_BASIS;
        for (int i = 0; i < buffer.capacity (); i++)
        {
            checksum ^= buffer.get (i) & 0xFF;
            checksum *= FNV_PRIME;
        }

        return checksum & 0x7fffffff;
    }


    private static String flipBytes (final String bytesAsText)
    {
        final StringBuilder flipped = new StringBuilder (bytesAsText.length ());
        for (int i = bytesAsText.length () - 2; i >= 0; i -= 2)
            flipped.append (bytesAsText.substring (i, i + 2));
        return flipped.toString ();
    }


    /**
     * Convert a CLAP device to Reaper.
     *
     * @param clapPlugin The CLAP plug-in to convert
     * @param fxChunk The FX chunk where to add the device information
     * @param mediaFiles Access to additional media files
     * @throws IOException Could not create the VST chunks
     */
    private void convertClapDevice (final ClapPlugin clapPlugin, final Chunk fxChunk, final IMediaFiles mediaFiles) throws IOException
    {
        final Chunk clapChunk = addChunk (fxChunk, ReaperTags.CHUNK_CLAP, createDeviceName (clapPlugin), clapPlugin.deviceID, "");
        try (final InputStream in = mediaFiles.stream (clapPlugin.state.path))
        {
            new ClapChunkHandler ().fileToChunk (in, clapChunk);
        }
        catch (final FileNotFoundException _)
        {
            this.notifier.logError ("IDS_NOTIFY_DEVICE_STATE_FILE_NOT_FOUND", clapPlugin.state.path);
        }
        catch (final IOException _)
        {
            this.notifier.logError ("IDS_NOTIFY_COULD_NOT_CREATE_CLAP_CHUNK", clapPlugin.state.path);
        }
    }


    /**
     * Convert a single track.
     *
     * @param mediaFiles All media files, needed for the device states
     * @param flatTracks All flattened
     * @param trackIndex The index of the track to convert
     * @param rootChunk The root chunk to add the information
     * @param parameters The parameters
     * @throws IOException Error converting the track
     */
    private void convertTrack (final IMediaFiles mediaFiles, final List<TrackInfo> flatTracks, final int trackIndex, final Chunk rootChunk, final Parameters parameters) throws IOException
    {
        final TrackInfo trackInfo = flatTracks.get (trackIndex);
        final Chunk trackChunk = addChunk (rootChunk, ReaperTags.CHUNK_TRACK);

        final Track track = trackInfo.track;
        this.createTrack (trackChunk, trackInfo.folder == null ? trackInfo.track : trackInfo.folder, trackInfo.type, trackInfo.direction);

        if (track == null || track.channel == null)
            return;

        parameters.chunkMapping.put (track, trackChunk);
        parameters.trackMapping.put (track, Integer.valueOf (trackIndex));

        final Channel channel = track.channel;

        // Number of channels
        if (channel.audioChannels != null)
            addNode (trackChunk, ReaperTags.TRACK_NUMBER_OF_CHANNELS, channel.audioChannels.toString ());

        // Volume & Panorama
        if (channel.volume != null && channel.pan != null)
            addNode (trackChunk, ReaperTags.TRACK_VOLUME_PAN, this.convertVolume (channel.volume, 0), this.convertPanorama (channel.pan));

        // Mute & Solo
        final String mute = getBoolValue (channel.mute, false) ? "1" : "0";
        final String solo = channel.solo != null && channel.solo.booleanValue () ? "1" : "0";
        addNode (trackChunk, ReaperTags.TRACK_MUTE_SOLO, mute, solo, "0");

        // Convert all FX devices
        this.convertDevices (mediaFiles, getTrackLabel (track, parameters), channel.devices, track.loaded == null || track.loaded.booleanValue (), trackChunk, ReaperTags.CHUNK_FXCHAIN, parameters);
    }


    /**
     * Recursively convert grouped clips into top level media items, since Reaper does not support
     * to wrap clips into a parent clip.
     *
     * @param trackChunk The Reaper track chunk
     * @param track The track which contains the items
     * @param clips The clips to convert
     * @param parentClip Some aggregated info about the parent clip(s)
     * @param parameters The parameters
     */
    private void convertClips (final Chunk trackChunk, final Track track, final Clips clips, final ParentClip parentClip, final Parameters parameters)
    {
        if (clips.clips == null)
            return;

        final boolean clipsIsBeats = TimeUtils.updateIsBeats (clips, parentClip.contentIsBeats);
        for (final Clip clip: clips.clips)
            this.convertClip (trackChunk, track, clip, parentClip, parameters, clipsIsBeats);
    }


    private void convertClip (final Chunk trackChunk, final Track track, final Clip clip, final ParentClip parentClip, final Parameters parameters, final boolean clipsIsBeats)
    {
        final TempoMap tempoMap = parameters.tempoMap;
        final boolean clipContentIsBeats = TimeUtils.updateClipContentTimeIsBeats (clip, clipsIsBeats);

        // All values of a clip are kept in the time unit of the parent (clipsIsBeats), only the
        // start and end of the created item are converted to seconds. This is necessary since the
        // length in seconds depends on the position if there are tempo changes
        final double clipPosition = clip.time;
        final double clipStart = tempoMap.move (parentClip.position, clipPosition, clipsIsBeats);

        final double duration = TimeUtils.getDuration (clip);
        final double clipDuration;
        if (duration >= 0)
            clipDuration = duration;
        else
            clipDuration = tempoMap.convertLength (clipStart, TimeUtils.getPlayRange (clip), clipContentIsBeats, clipsIsBeats);

        // Cannot group clips in clips in Reaper, therefore only create the most inner clips
        if (clip.content instanceof final Clips groupedClips)
        {
            final ParentClip innerParentClip = new ParentClip ();
            innerParentClip.comment = getClipComment (clip, parentClip);
            innerParentClip.mute = clip.enable != null && !clip.enable.booleanValue ();
            innerParentClip.name = getClipName (clip, parentClip);

            // Calculate the absolute position
            innerParentClip.position = clipStart;
            innerParentClip.duration = tempoMap.convertLength (clipStart, clipDuration, clipsIsBeats, false);
            if (parentClip.duration >= 0)
                innerParentClip.duration = Math.min (innerParentClip.duration, parentClip.position + parentClip.duration - clipStart);

            innerParentClip.fadeIn = getFadeIn (clip, parentClip, clipsIsBeats, clipStart, parameters);
            innerParentClip.fadeOut = getFadeOut (clip, parentClip, clipsIsBeats, clipStart + innerParentClip.duration, parameters);

            // Content/reference, playStart, playStop, loopStart, loopEnd use the time unit of the
            // clip content (clipContentIsBeats)
            innerParentClip.contentIsBeats = clipContentIsBeats;
            innerParentClip.offset = clip.playStart == null ? 0 : clip.playStart.doubleValue ();
            innerParentClip.loopStart = clip.loopStart == null ? 0 : clip.loopStart.doubleValue ();
            innerParentClip.loopEnd = clip.loopEnd == null ? -1 : clip.loopEnd.doubleValue ();

            this.convertClips (trackChunk, track, groupedClips, innerParentClip, parameters);
            return;
        }

        if (parentClip.duration < 0)
        {
            this.createItem (trackChunk, clip, parentClip, parameters, clipsIsBeats, clipPosition, clipDuration, 0, true);
            return;
        }

        final double parentClipDuration = tempoMap.convertLength (parentClip.position, parentClip.duration, false, clipsIsBeats);
        final double parentClipOffset = tempoMap.convertLength (parentClip.position, parentClip.offset, parentClip.contentIsBeats, clipsIsBeats);
        final double loopStart = tempoMap.convertLength (parentClip.position, parentClip.loopStart, parentClip.contentIsBeats, clipsIsBeats);
        final double loopEnd = tempoMap.convertLength (parentClip.position, parentClip.loopEnd, parentClip.contentIsBeats, clipsIsBeats);

        final double loopDuration = loopEnd - loopStart;
        if (loopEnd < 0 || loopDuration <= MINIMUM_ITEM_LENGTH)
        {
            // Ignore clips which are fully outside of the view of the parent clip
            final double parentClipEnd = parentClipOffset + parentClipDuration;
            if (clipPosition + clipDuration >= parentClipOffset && clipPosition <= parentClipEnd)
                this.convertClipRange (trackChunk, clip, parentClip, parameters, clipsIsBeats, clipPosition, clipDuration, parentClipOffset, parentClipEnd, 0, true);
            return;
        }

        // The parent clip is looped, convert each pass into an individual item. A play start behind
        // the loop end starts inside of a later loop pass
        double playStart = parentClipOffset;
        if (playStart >= loopEnd)
            playStart = loopStart + (playStart - loopEnd) % loopDuration;

        // First pass: from the play start (which might be before the loop) to the loop end
        final double firstDuration = Math.min (parentClipDuration, loopEnd - playStart);
        boolean isFirst = true;
        if (hasVisibleRange (clipPosition, clipDuration, playStart, playStart + firstDuration))
        {
            this.convertClipRange (trackChunk, clip, parentClip, parameters, clipsIsBeats, clipPosition, clipDuration, playStart, playStart + firstDuration, 0, isFirst);
            isFirst = false;
        }

        // All following passes repeat the loop until the end of the parent clip. Multiply instead
        // of adding up to prevent an additional item caused by rounding errors
        double passPosition = firstDuration;
        for (int i = 1; parentClipDuration - passPosition > MINIMUM_ITEM_LENGTH; i++)
        {
            final double rangeEnd = loopStart + Math.min (loopDuration, parentClipDuration - passPosition);
            if (hasVisibleRange (clipPosition, clipDuration, loopStart, rangeEnd))
            {
                this.convertClipRange (trackChunk, clip, parentClip, parameters, clipsIsBeats, clipPosition, clipDuration, loopStart, rangeEnd, passPosition, isFirst);
                isFirst = false;
            }
            passPosition = firstDuration + i * loopDuration;
        }
    }


    private static boolean hasVisibleRange (final double clipPosition, final double clipDuration, final double rangeStart, final double rangeEnd)
    {
        return Math.min (clipPosition + clipDuration, rangeEnd) - Math.max (clipPosition, rangeStart) > MINIMUM_ITEM_LENGTH;
    }


    /**
     * Convert the part of a clip which is visible in the given range of its parent clip into an
     * item. All times are in the time unit of the clip (clipsIsBeats).
     *
     * @param trackChunk The track chunk to which to add the item
     * @param clip The clip
     * @param parentClip The parent clip
     * @param parameters The parameters
     * @param clipsIsBeats True if the time base of the clip is in beats
     * @param clipPosition The position of the clip in the content of the parent clip
     * @param clipDuration The duration of the clip
     * @param rangeStart The start of the visible range in the content of the parent clip
     * @param rangeEnd The end of the visible range in the content of the parent clip
     * @param rangePosition The position at which the range starts, relative to the start of the
     *            parent clip
     * @param isFirst True if this is the first item which is created for the clip
     */
    private void convertClipRange (final Chunk trackChunk, final Clip clip, final ParentClip parentClip, final Parameters parameters, final boolean clipsIsBeats, final double clipPosition, final double clipDuration, final double rangeStart, final double rangeEnd, final double rangePosition, final boolean isFirst)
    {
        double visibleStart = clipPosition;
        double visibleDuration = clipDuration;
        double cutOffset = 0;

        // Only touch the values if the clip needs to be cut. Otherwise, rounding errors could add
        // notes at the end of looped MIDI clips
        if (clipPosition < rangeStart)
        {
            cutOffset = rangeStart - clipPosition;
            visibleStart = rangeStart;
            visibleDuration -= cutOffset;
        }
        if (clipPosition + clipDuration > rangeEnd)
            visibleDuration = rangeEnd - visibleStart;

        this.createItem (trackChunk, clip, parentClip, parameters, clipsIsBeats, rangePosition - rangeStart + visibleStart, visibleDuration, cutOffset, isFirst);
    }


    /**
     * Create one item from a clip. All times are in the time unit of the clip (clipsIsBeats).
     *
     * @param trackChunk The track chunk to which to add the item
     * @param clip The clip
     * @param parentClip The parent clip
     * @param parameters The parameters
     * @param clipsIsBeats True if the time base of the clip is in beats
     * @param itemPosition The position of the item, relative to the start of the parent clip
     * @param itemDuration The duration of the item
     * @param cutOffset The length which is cut off from the start of the clip
     * @param isFirst True if this is the first item which is created for the clip
     */
    private void createItem (final Chunk trackChunk, final Clip clip, final ParentClip parentClip, final Parameters parameters, final boolean clipsIsBeats, final double itemPosition, final double itemDuration, final double cutOffset, final boolean isFirst)
    {
        final TempoMap tempoMap = parameters.tempoMap;
        final boolean clipContentIsBeats = TimeUtils.updateClipContentTimeIsBeats (clip, clipsIsBeats);

        // The absolute position and length of the item in seconds
        final double start = tempoMap.move (parentClip.position, itemPosition, clipsIsBeats);
        final double length = tempoMap.convertLength (start, itemDuration, clipsIsBeats, false);

        // The visible part of the content in the time unit of the content
        final double contentDuration = tempoMap.convertLength (start, itemDuration, clipsIsBeats, clipContentIsBeats);
        final double contentOffset = tempoMap.convertLength (start, cutOffset, clipsIsBeats, clipContentIsBeats) + (clip.playStart == null ? 0 : clip.playStart.doubleValue ());
        final ItemRange itemRange = new ItemRange (start, length, contentOffset, contentDuration, clipContentIsBeats);

        // Notes are written relative to the play start
        final double itemOffset = isMidiContent (clip.content) ? 0 : getSourceOffset (clip.content, itemRange, tempoMap);
        final double fadeIn = getFadeIn (clip, parentClip, clipsIsBeats, start, parameters);
        final double fadeOut = getFadeOut (clip, parentClip, clipsIsBeats, start + length, parameters);
        final Chunk itemChunk = createClipChunk (trackChunk, getClipName (clip, parentClip), start, length, itemOffset, fadeIn, fadeOut, parentClip.mute || clip.enable != null && !clip.enable.booleanValue ());

        final String comment = getClipComment (clip, parentClip);
        if (isFirst && comment != null && !comment.isBlank ())
            createNotesChunk (itemChunk, comment, ReaperTags.PROJECT_NOTES);

        if (clip.content instanceof final Lanes lanes)
            for (final Timeline timeline: lanes.lanes)
                this.convertClipContent (itemChunk, clip, timeline, parameters, itemRange, isFirst);
        else if (clip.content != null)
            this.convertClipContent (itemChunk, clip, clip.content, parameters, itemRange, isFirst);
    }


    private void convertClipContent (final Chunk itemChunk, final Clip clip, final Timeline content, final Parameters parameters, final ItemRange itemRange, final boolean isFirst)
    {
        switch (content)
        {
            case final Notes notes -> convertMIDI (itemChunk, parameters.tempoMap, clip, notes, itemRange);
            case final MediaFile media -> this.convertMedia (itemChunk, parameters, media, 1);
            case final Warps warps -> this.convertWarps (itemChunk, parameters, warps, itemRange.contentIsBeats, itemRange.start, itemRange.length);
            default -> {
                // Report unsupported content only once and not for each pass of a loop
                if (!isFirst)
                    return;
                if (content instanceof final Points points && points.target != null && points.target.expression != null)
                    this.notifier.logError ("IDS_NOTIFY_UNSUPPORTED_ENVELOPE", points.target.expression.name ());
                else
                    this.notifier.logError ("IDS_NOTIFY_UNSUPPORTED_CLIP_TYPE", content.getClass ().getName ());
            }
        }
    }


    /**
     * Get the name of a clip. If it has none the name of the parent clip is used, since only the
     * most inner clips are created in Reaper.
     *
     * @param clip The clip
     * @param parentClip The parent clip
     * @return The name, might be null
     */
    private static String getClipName (final Clip clip, final ParentClip parentClip)
    {
        return clip.name == null || clip.name.isBlank () ? parentClip.name : clip.name;
    }


    /**
     * Get the comment of a clip. If it has none the comment of the parent clip is used.
     *
     * @param clip The clip
     * @param parentClip The parent clip
     * @return The comment, might be null
     */
    private static String getClipComment (final Clip clip, final ParentClip parentClip)
    {
        return clip.comment == null || clip.comment.isBlank () ? parentClip.comment : clip.comment;
    }


    /**
     * Get the fade-in of a clip. If the clip starts together with its parent clip, the fade-in of
     * the parent clip is considered as well.
     *
     * @param clip The clip
     * @param parentClip The parent clip
     * @param clipsIsBeats True if the time base of the clip is in beats
     * @param start The absolute start of the clip
     * @param parameters The parameters
     * @return The length of the fade-in
     */
    private static double getFadeIn (final Clip clip, final ParentClip parentClip, final boolean clipsIsBeats, final double start, final Parameters parameters)
    {
        final double fadeIn = clip.fadeInTime == null ? 0 : parameters.tempoMap.convertLength (start, clip.fadeInTime.doubleValue (), isFadeInBeats (clip, clipsIsBeats), false);
        return parentClip.fadeIn > 0 && Math.abs (start - parentClip.position) < FADE_TOLERANCE ? Math.max (fadeIn, parentClip.fadeIn) : fadeIn;
    }


    /**
     * Get the fade-out of a clip. If the clip ends together with its parent clip, the fade-out of
     * the parent clip is considered as well.
     *
     * @param clip The clip
     * @param parentClip The parent clip
     * @param clipsIsBeats True if the time base of the clip is in beats
     * @param end The absolute end of the clip
     * @param parameters The parameters
     * @return The length of the fade-out
     */
    private static double getFadeOut (final Clip clip, final ParentClip parentClip, final boolean clipsIsBeats, final double end, final Parameters parameters)
    {
        // Go backwards from the end
        final double fadeOut = clip.fadeOutTime == null ? 0 : -parameters.tempoMap.convertLength (end, -clip.fadeOutTime.doubleValue (), isFadeInBeats (clip, clipsIsBeats), false);
        return parentClip.fadeOut > 0 && Math.abs (end - parentClip.position - parentClip.duration) < FADE_TOLERANCE ? Math.max (fadeOut, parentClip.fadeOut) : fadeOut;
    }


    private static boolean isFadeInBeats (final Clip clip, final boolean clipsIsBeats)
    {
        return clip.fadeTimeUnit == null ? clipsIsBeats : clip.fadeTimeUnit == TimeUnit.BEATS;
    }


    /**
     * Check if the content of a clip are notes, which might be wrapped in lanes.
     *
     * @param content The content of the clip
     * @return True if it contains notes
     */
    private static boolean isMidiContent (final Timeline content)
    {
        if (content instanceof final Lanes lanes)
            for (final Timeline timeline: lanes.lanes)
                if (timeline instanceof Notes)
                    return true;
        return content instanceof Notes;
    }


    private static Chunk createClipChunk (final Chunk trackChunk, final String clipName, final double start, final double duration, final double offset, final double fadeIn, final double fadeOut, final boolean mute)
    {
        final Chunk itemChunk = addChunk (trackChunk, ReaperTags.CHUNK_ITEM);
        if (clipName != null)
            addNode (itemChunk, ReaperTags.ITEM_NAME, clipName);
        if (mute)
            addNode (itemChunk, ReaperTags.ITEM_MUTE, "1");

        addNode (itemChunk, ReaperTags.ITEM_POSITION, Double.toString (start));
        addNode (itemChunk, ReaperTags.ITEM_LENGTH, Double.toString (duration));
        addNode (itemChunk, ReaperTags.ITEM_SAMPLE_OFFSET, Double.toString (offset));

        // FADEIN 1 0 0 1 0 0 0 - 2nd parameter is fade-in time in seconds
        addNode (itemChunk, ReaperTags.ITEM_FADEIN, "1", Double.toString (fadeIn), "0");

        // FADEOUT 1 0 0 1 0 0 0 - 2nd parameter is fade-in time in seconds
        addNode (itemChunk, ReaperTags.ITEM_FADEOUT, "1", Double.toString (fadeOut), "0");
        return itemChunk;
    }


    /**
     * Converts a warped audio clip. Can only handle simple Warps with one warp marker at the
     * beginning and one at the end of the audio clip.
     *
     * @param itemChunk The item chunk
     * @param parameters The parameters to add to the node
     * @param warps The warps information with an audio file and several warp events
     * @param sourceIsBeats True if the time is in beats otherwise in seconds
     * @param start The absolute start of the item in seconds
     * @param length The length of the item in seconds, 0 if not known
     */
    private void convertWarps (final Chunk itemChunk, final Parameters parameters, final Warps warps, final boolean sourceIsBeats, final double start, final double length)
    {
        final boolean warpsTimeIsBeats = TimeUtils.updateIsBeats (warps, sourceIsBeats);
        final boolean contentTimeIsBeats = TimeUtils.updateWarpsTimeIsBeats (warps, warpsTimeIsBeats);
        final double playrate = this.calcPlayrate (warps.events, warpsTimeIsBeats, contentTimeIsBeats, parameters, start, length);
        if (warps.content instanceof final Audio audio)
            this.convertMedia (itemChunk, parameters, audio, playrate);
        else if (warps.content instanceof final Video video)
            this.convertMedia (itemChunk, parameters, video, playrate);
    }


    /**
     * Check if there are only 2 warp events and the first one is at the beginning.
     *
     * @param events The warp events
     * @return True if it can be converted to a play rate
     */
    private static boolean isSimpleWarp (final List<Warp> events)
    {
        return events.size () == 2 && events.get (0).time == 0 && events.get (0).contentTime == 0;
    }


    /**
     * Get the position in the media file at which an item starts. It is in the time of the media
     * file, which means that it is not affected by the play rate.
     *
     * @param content The content of the clip
     * @param itemRange The range of the item
     * @param tempoMap The tempo map
     * @return The offset in seconds
     */
    private static double getSourceOffset (final Timeline content, final ItemRange itemRange, final TempoMap tempoMap)
    {
        Timeline media = content;
        if (content instanceof final Lanes lanes)
            for (final Timeline timeline: lanes.lanes)
                if (timeline instanceof Warps)
                    media = timeline;

        if (media instanceof final Warps warps && isSimpleWarp (warps.events) && warps.events.get (1).time > 0)
        {
            final Warp warpEnd = warps.events.get (1);
            final boolean warpsTimeIsBeats = TimeUtils.updateIsBeats (warps, itemRange.contentIsBeats);
            final boolean contentTimeIsBeats = TimeUtils.updateWarpsTimeIsBeats (warps, warpsTimeIsBeats);
            final double offset = tempoMap.convertLength (itemRange.start, itemRange.contentOffset, itemRange.contentIsBeats, warpsTimeIsBeats);
            final double contentLength = tempoMap.convertLength (itemRange.start, warpEnd.contentTime, contentTimeIsBeats, false);
            return offset * contentLength / warpEnd.time;
        }

        return tempoMap.convertLength (itemRange.start, itemRange.contentOffset, itemRange.contentIsBeats, false);
    }


    /**
     * Calculate the play rate of the media item in Reaper from the a list of warp events. Since
     * there is only one play rate the logic takes only the first 2 warp events into account.
     *
     * @param events The warp events
     * @param sourceIsBeats True if the time is in beats otherwise in seconds
     * @param contentTimeIsBeats True if the time of the warped content is in beats otherwise in
     *            seconds
     * @param parameters The parameters to add to the node
     * @param start The absolute start of the item in seconds
     * @param length The length of the item in seconds, 0 if not known
     * @return The play rate (1 = normal playback, < 1 slower, > 1 faster)
     */
    private double calcPlayrate (final List<Warp> events, final boolean sourceIsBeats, final boolean contentTimeIsBeats, final Parameters parameters, final double start, final double length)
    {
        // Can only map a simple warp to one play rate
        if (!isSimpleWarp (events))
        {
            this.notifier.logError ("IDS_NOTIFY_CAN_ONLY_MAP_SIMPLE_WARP");
            return 1;
        }

        // Calculate play rate from the 2nd, if there are more warps the result will also not be
        // correct
        final Warp warp2 = events.get (1);
        double duration = parameters.tempoMap.convertLength (start, warp2.time, sourceIsBeats, false);
        if (sourceIsBeats && length > 0 && !parameters.tempoMap.isConstant (start, start + length))
        {
            // The item can only have one play rate, therefore use the average tempo of the item
            duration = warp2.time * length / parameters.tempoMap.convertLength (start, length, false, true);
            this.notifier.logError ("IDS_NOTIFY_WARP_WITH_TEMPO_CHANGE", Double.toString (Math.round (start * 1000.0) / 1000.0));
        }
        final double contentTime = parameters.tempoMap.convertLength (start, warp2.contentTime, contentTimeIsBeats, false);
        return contentTime / duration;
    }


    /**
     * Convert an audio or video clip.
     *
     * @param itemChunk The item chunk
     * @param parameters The parameters to add to the node
     * @param media The media file
     * @param playRate The play rate of the media item
     */
    private void convertMedia (final Chunk itemChunk, final Parameters parameters, final MediaFile media, final double playRate)
    {
        if (media.file == null || media.file.path == null || media.file.path.isBlank ())
        {
            this.notifier.logError ("IDS_NOTIFY_AUDIO_FILE_NOT_FOUND", String.valueOf (media.file == null ? null : media.file.path));
            return;
        }

        final String filename = media.file.path;
        final String outputName = createMediaFileName (parameters, filename);

        // TODO support pitch

        final boolean preservePitch = !(media instanceof final Audio audio) || !ReaperTags.ALGORITHM_REPITCH.equals (audio.algorithm);

        // field 1, float, play rate
        // field 2, integer (boolean), preserve pitch while changing rate
        // field 3, float, pitch adjust, in semitones.cents
        // field 4, integer, pitch shifting/time stretch mode and preset: -1 is project default
        addNode (itemChunk, ReaperTags.ITEM_PLAYRATE, String.format (Locale.US, "%.6f", Double.valueOf (playRate)), preservePitch ? "1" : "0", "0.000", "-1");

        final String extension = filename.substring (filename.lastIndexOf (".") + 1).toLowerCase (Locale.ROOT);
        final String sourceType = media instanceof Video ? ReaperTags.SOURCE_TYPE_VIDEO : MEDIA_FILE_TYPES.getOrDefault (extension, "WAVE");
        final Chunk sourceChunk = addChunk (itemChunk, ReaperTags.CHUNK_ITEM_SOURCE, sourceType);
        addNode (sourceChunk, ReaperTags.SOURCE_FILE, outputName);
    }


    /**
     * Get the name for a media file in the output folder. Since all files are stored in 1 folder,
     * files with the same name from different folders need to be renamed.
     *
     * @param parameters The parameters
     * @param mediaFilePath The path of the source file
     * @return The name of the file
     */
    private static String createMediaFileName (final Parameters parameters, final String mediaFilePath)
    {
        // Upper and lower case is identical on Windows and macOS
        return parameters.mediaFileNames.computeIfAbsent (mediaFilePath, path -> UniqueName.create (new File (path).getName (), name -> parameters.mediaFileNames.values ().stream ().anyMatch (name::equalsIgnoreCase)));
    }


    /**
     * Convert a MIDI clip.
     *
     * @param itemChunk The Reaper item chunk
     * @param tempoMap The tempo map
     * @param clip The clip
     * @param notes The notes of the clip
     * @param itemRange The range of the item
     */
    private static void convertMIDI (final Chunk itemChunk, final TempoMap tempoMap, final Clip clip, final Notes notes, final ItemRange itemRange)
    {
        final Chunk sourceChunk = addChunk (itemChunk, ReaperTags.CHUNK_ITEM_SOURCE, "MIDI");

        // Reaper can only loop the whole clip therefore notes are 'printed' below
        addNode (itemChunk, ReaperTags.ITEM_LOOP, "0");

        addNode (sourceChunk, ReaperTags.SOURCE_HASDATA, "1", "960", "QN");

        final List<ReaperMidiEvent> events = new ArrayList<> ();

        // The play start (offset) and the loop are in the time of the clip content, the notes are
        // written relative to the start of the item
        final double duration = itemRange.contentDuration;
        double playStart = itemRange.contentOffset;
        final double loopStart = clip.loopStart == null ? 0 : clip.loopStart.doubleValue ();
        final double loopEnd = clip.loopEnd == null ? 0 : clip.loopEnd.doubleValue ();
        final double loopDuration = loopEnd - loopStart;

        if (clip.loopStart == null || clip.loopEnd == null || loopDuration <= 0)
            // Not looped: the visible range of the content starts at the play start
            addNoteEvents (events, tempoMap, notes, itemRange, playStart, playStart + duration, -playStart);
        else
        {
            // A play start behind the loop end starts inside of a later loop pass
            if (playStart >= loopEnd)
                playStart = loopStart + (playStart - loopEnd) % loopDuration;

            // First pass: from the play start (which might be before the loop) to the loop end
            addNoteEvents (events, tempoMap, notes, itemRange, playStart, loopEnd, -playStart);

            // All following passes repeat the loop until the end of the clip
            for (double position = loopEnd - playStart; position < duration - NOTE_TOLERANCE; position += loopDuration)
                addNoteEvents (events, tempoMap, notes, itemRange, loopStart, loopEnd, position - loopStart);
        }

        addNotesToChunk (itemRange.length, sourceChunk, events);

        // TODO add all MIDI envelope parameters
    }


    /**
     * Add the note on and off events for all notes which start in the given range of the clip
     * content. Notes are cut at the end of the range and at the end of the item. All times are in
     * the time unit of the clip content.
     *
     * @param events Where to add the events
     * @param tempoMap The tempo map
     * @param notes The notes of the clip
     * @param itemRange The range of the item
     * @param rangeStart The start of the range in the clip content
     * @param rangeEnd The end of the range in the clip content
     * @param shift The value to add to a position in the clip content to get the position in the
     *            item
     */
    private static void addNoteEvents (final List<ReaperMidiEvent> events, final TempoMap tempoMap, final Notes notes, final ItemRange itemRange, final double rangeStart, final double rangeEnd, final double shift)
    {
        final double itemDuration = itemRange.contentDuration;
        for (final Note note: notes.notes)
        {
            final double noteStart = note.time.doubleValue ();
            if (noteStart < rangeStart - NOTE_TOLERANCE || noteStart >= rangeEnd - NOTE_TOLERANCE)
                continue;
            final double itemPosition = Math.max (0, noteStart + shift);
            if (itemPosition >= itemDuration - NOTE_TOLERANCE)
                continue;
            final double noteEnd = Math.min (Math.min (noteStart + note.duration.doubleValue (), rangeEnd) + shift, itemDuration);

            // Notes need to be in beats in Reaper!
            final double startInBeats = tempoMap.convertLength (itemRange.start, itemPosition, itemRange.contentIsBeats, true);
            final double endInBeats = tempoMap.convertLength (itemRange.start, noteEnd, itemRange.contentIsBeats, true);
            createNoteEvent (events, note, startInBeats, endInBeats - startInBeats);
        }
    }


    private static void addNotesToChunk (final double clipDuration, final Chunk sourceChunk, final List<ReaperMidiEvent> events)
    {
        // Reaper stores MIDI events not by absolute positions but by relative offsets to the
        // previous event!

        // First, sort the events by their time position
        events.sort (Comparator.comparingLong (ReaperMidiEvent::getPosition));

        // Second, calculate the offsets between the events from their position
        long lastPosition = 0;
        for (final ReaperMidiEvent event: events)
        {
            final long currentPosition = event.getPosition ();
            event.setOffset (currentPosition - lastPosition);
            lastPosition = currentPosition;
            sourceChunk.addChildNode (event.toNode ());
        }

        // Add padding from the last note till the end of the clip with: "E 480 b0 7b 00"
        final long padding = (long) ((clipDuration - lastPosition) * TICKS_PER_QUARTER_NOTE);
        final ReaperMidiEvent event = new ReaperMidiEvent (padding, 0, 0xB0, 0x7B, 0);
        sourceChunk.addChildNode (event.toNode ());
    }


    /**
     * Convert all lanes. Assigns the Markers data to different Reaper settings.
     *
     * @param rootChunk The root chunk to add the information
     * @param project The project to read from
     * @param masterTrack The master track
     * @param parameters The parameters
     * @param arrangementIsBeats If true the arrangement time base is in beats otherwise seconds
     */
    private void convertArrangementLanes (final Chunk rootChunk, final Project project, final Track masterTrack, final Parameters parameters, final boolean arrangementIsBeats)
    {
        if (project.arrangement == null || project.arrangement.lanes == null)
            return;

        if (project.arrangement.markers != null)
            this.convertMarkers (rootChunk, parameters, project.arrangement.markers, arrangementIsBeats);

        for (final Timeline timeline: project.arrangement.lanes.lanes)
            this.convertTimeline (rootChunk, masterTrack, parameters, arrangementIsBeats, timeline);

        createTempoSignatureEnvelope (rootChunk, parameters);
    }


    private void convertTimeline (final Chunk rootChunk, final Track masterTrack, final Parameters parameters, final boolean arrangementIsBeats, final Timeline timeline)
    {
        switch (timeline)
        {
            case final Markers markers when markers.markers != null -> this.convertMarkers (rootChunk, parameters, markers, arrangementIsBeats);
            case final Lanes lanes when lanes.track != null -> this.convertLanes (rootChunk, parameters, null, lanes, masterTrack, arrangementIsBeats);
            default -> this.notifier.logError ("IDS_NOTIFY_UNSUPPORTED_TYPE_IN_LANE", timeline.getClass ().getName ());
        }
    }


    /**
     * Converts all scenes.
     *
     * @param rootChunk The root chunk to add the information
     * @param project The project to read from
     * @param masterTrack The master track
     * @param parameters The parameters
     * @param sourceIsBeats If true the source time base is in beats otherwise seconds
     */
    private void convertScenes (final Chunk rootChunk, final Project project, final Track masterTrack, final Parameters parameters, final boolean sourceIsBeats)
    {
        if (project.scenes == null)
        {
            this.notifier.log ("IDS_NOTIFY_NO_SCENES");
            return;
        }

        // Position all scenes after each other in the arranger
        double sceneOffset = 0;
        int sceneNum = 1;
        for (final Scene scene: project.scenes)
        {
            if (scene.content instanceof final Lanes lanes)
            {
                final List<ClipSlot> clipSlots = getClipSlots (lanes.lanes, masterTrack, parameters);
                final double maxDuration = TimeUtils.getMaxDuration (clipSlots);
                for (final ClipSlot clipSlot: clipSlots)
                {
                    // Null checks of track and clip were already done in getClipSlots
                    final Track track = clipSlot.track;
                    final Clip clip = clipSlot.clip;
                    final Chunk trackChunk = parameters.chunkMapping.get (track);
                    final boolean isBeats = TimeUtils.updateIsBeats (clipSlot, sourceIsBeats);

                    // 'Roll-out' the clip to the length of the longest clip in the scene
                    final ParentClip parentClip = new ParentClip ();
                    parentClip.contentIsBeats = sourceIsBeats;
                    parentClip.position = parameters.tempoMap.toSeconds (sceneOffset, isBeats);
                    parentClip.duration = parameters.tempoMap.toSeconds (maxDuration, isBeats);
                    double duration = TimeUtils.getDuration (clip);
                    if (duration <= 0)
                    {
                        // The duration is optional, use the play range or the length of the scene
                        duration = parameters.tempoMap.convertLength (0, TimeUtils.getPlayRange (clip), TimeUtils.updateClipContentTimeIsBeats (clip, isBeats), isBeats);
                        if (duration <= 0)
                            duration = maxDuration;
                        clip.duration = Double.valueOf (duration);
                    }
                    for (double pos = 0; pos < maxDuration; pos += duration)
                    {
                        this.convertClip (trackChunk, track, clip, parentClip, parameters, isBeats);
                        clip.time += duration;
                    }
                }

                if (maxDuration > 0)
                {
                    // Create a range marker for the scene with the name of the scene
                    final boolean isBeats = TimeUtils.updateIsBeats (scene.content, sourceIsBeats);
                    final int color = 0;
                    double pos = parameters.tempoMap.toSeconds (sceneOffset, isBeats);
                    addNode (rootChunk, ReaperTags.PROJECT_MARKER, Integer.toString (sceneNum), Double.toString (pos), scene.name, "1", Integer.toString (color));
                    sceneOffset += maxDuration;
                    pos = parameters.tempoMap.toSeconds (sceneOffset, isBeats);
                    addNode (rootChunk, ReaperTags.PROJECT_MARKER, Integer.toString (sceneNum), Double.toString (pos), "", "1");
                }
            }

            sceneNum++;
        }
    }


    private static List<ClipSlot> getClipSlots (final List<Timeline> timelines, final Track masterTrack, final Parameters parameters)
    {
        final List<ClipSlot> clipSlots = new ArrayList<> ();
        for (final Timeline timeline: timelines)
            if (timeline instanceof final ClipSlot clipSlot && clipSlot.clip != null && clipSlot.track != null && clipSlot.track != masterTrack)
            {
                // Note: this returns null if the track is a folder track which cannot contain clips
                // in Reaper
                final Chunk trackChunk = parameters.chunkMapping.get (clipSlot.track);
                if (trackChunk != null)
                    clipSlots.add (clipSlot);
            }
        return clipSlots;
    }


    private void convertLanes (final Chunk rootOrItemChunk, final Parameters parameters, final Track ownerTrack, final Lanes lanes, final Track masterTrack, final boolean arrangementIsBeats)
    {
        final Track track = lanes.track == null ? ownerTrack : lanes.track;
        final boolean lanesIsBeats = TimeUtils.updateIsBeats (lanes, arrangementIsBeats);
        final Chunk trackChunk = track == masterTrack ? rootOrItemChunk : parameters.chunkMapping.get (track);
        // Note: it is null for folder tracks which cannot contain clips in Reaper
        if (trackChunk == null)
            return;

        for (final Timeline trackTimeline: lanes.lanes)
        {
            final boolean timelineIsBeats = TimeUtils.updateIsBeats (trackTimeline, lanesIsBeats);

            // TODO these envelopes might be MIDI envelopes and need to be integrated
            // into the MIDI clips. To complicate it, the envelopes are after the clips
            // section, so we need to parse that first...
            // clips/clip/notes
            // points/target
            switch (trackTimeline)
            {
                case final Points trackEnvelope -> this.handleEnvelopeParameter (masterTrack, track, trackChunk, trackEnvelope, timelineIsBeats, parameters);

                case final Lanes nestedLanes -> this.convertLanes (rootOrItemChunk, parameters, track, nestedLanes, masterTrack, timelineIsBeats);

                case final Clips clips -> {
                    final ParentClip parentClip = new ParentClip ();
                    parentClip.contentIsBeats = timelineIsBeats;
                    this.convertClips (trackChunk, track, clips, parentClip, parameters);
                }

                case final Warps warps -> this.convertWarps (rootOrItemChunk, parameters, warps, lanesIsBeats, 0, 0);

                default -> this.notifier.logError ("IDS_NOTIFY_UNSUPPORTED_TYPE_IN_LANE", trackTimeline.getClass ().getName ());

            }
        }
    }


    private void convertMarkers (final Chunk rootChunk, final Parameters parameters, final Markers markers, final boolean sourceIsBeats)
    {
        final boolean isBeats = TimeUtils.updateIsBeats (markers, sourceIsBeats);
        for (int i = 0; i < markers.markers.size (); i++)
        {
            final Marker marker = markers.markers.get (i);
            final double position = parameters.tempoMap.toSeconds (marker.time, isBeats);
            final int color = marker.color == null ? 0 : this.fromHexColor (marker.color);

            // marker.comment - Marker comment not in Reaper

            addNode (rootChunk, ReaperTags.PROJECT_MARKER, Integer.toString (i), Double.toString (position), marker.name, "0", Integer.toString (color));
        }
    }


    /**
     * Combines the tempo and signature automation into the Reaper tempo envelope.
     *
     * @param rootChunk The root chunk to which to add the envelope
     * @param parameters The parameters
     */
    private static void createTempoSignatureEnvelope (final Chunk rootChunk, final Parameters parameters)
    {
        if (parameters.tempoEnvelope == null && parameters.signatureAutomation == null)
            return;

        final TempoMap tempoMap = parameters.tempoMap;
        final List<TempoChange> tempoChanges = new ArrayList<> (tempoMap.getTempoChanges ());
        final Map<TempoChange, TimeSignaturePoint> signatures = new HashMap<> ();

        if (parameters.signatureAutomation != null)
            for (final Point point: parameters.signatureAutomation.points.points)
                if (point instanceof final TimeSignaturePoint signature && signature.time != null && signature.numerator != null && signature.denominator != null)
                {
                    // A signature needs a tempo change at the same position, if there is none add
                    // one which does not modify the tempo
                    final double time = Math.max (0, tempoMap.toSeconds (signature.time.doubleValue (), parameters.signatureAutomation.isBeats));
                    TempoChange tempoChange = null;
                    for (final TempoChange change: tempoChanges)
                        if (Math.abs (change.getTime () - time) < SAME_TIME_TOLERANCE)
                            tempoChange = change;
                    if (tempoChange == null)
                    {
                        tempoChange = tempoMap.getTempoAt (time);
                        tempoChanges.add (tempoChange);
                    }
                    signatures.put (tempoChange, signature);
                }
        tempoChanges.sort (Comparator.comparingDouble (TempoChange::getTime));

        final Chunk tempoChunk = addChunk (rootChunk, ReaperTags.PROJECT_TEMPO_ENVELOPE);
        addNode (tempoChunk, ReaperTags.ENVELOPE_ACTIVE, "1", "-1");
        for (final TempoChange change: tempoChanges)
        {
            final String time = Double.toString (change.getTime ());
            final String tempo = Double.toString (change.getTempo ());
            // 0 = linear, 1 = hold
            final String shape = change.isLinear () ? "0" : "1";
            final TimeSignaturePoint signature = signatures.get (change);
            // Only add a signature where it is set since each one starts a new measure
            if (signature == null)
                addNode (tempoChunk, ReaperTags.ENVELOPE_POINT, time, tempo, shape);
            else
                addNode (tempoChunk, ReaperTags.ENVELOPE_POINT, time, tempo, shape, Integer.toString ((signature.denominator.intValue () << 16) + signature.numerator.intValue ()));
        }
    }


    private void handleEnvelopeParameter (final Track masterTrack, final Track track, final Chunk trackChunk, final Points envelope, final boolean sourceIsBeats, final Parameters parameters)
    {
        if (track.channel == null || envelope.target == null || envelope.target.parameter == null)
            return;
        final Channel channel = track.channel;

        final DeviceParameter deviceParameter = parameters.deviceParameters.get (envelope.target.parameter);
        if (deviceParameter != null)
        {
            this.createDeviceEnvelope (deviceParameter, envelope, sourceIsBeats, parameters);
            return;
        }
        if (channel.devices != null)
            for (final Device device: channel.devices)
                if (device.automatedParameters.contains (envelope.target.parameter))
                {
                    final Integer id = envelope.target.parameter.parameterID;
                    this.notifier.logError (ERR_UNSUPPORTED_PLUGIN_AUTOMATION, device.deviceName, id == null ? "?" : id.toString ());
                    return;
                }

        final String volumePanName = track == masterTrack ? ReaperTags.MASTER_VOLUME_PAN : ReaperTags.TRACK_VOLUME_PAN;

        // Track Volume Parameter
        if (channel.volume == envelope.target.parameter)
        {
            final String envelopeName = track == masterTrack ? ReaperTags.MASTER_VOLUME_ENVELOPE : ReaperTags.TRACK_VOLUME_ENVELOPE;
            final Chunk envelopeChunk = createEnvelope (trackChunk, envelopeName, envelope, DoubleUnaryOperator.identity (), sourceIsBeats, parameters);
            resetTrim (envelopeChunk, trackChunk.getChildNode (volumePanName), 0, "1.0");
            return;
        }

        // Track Panorama Parameter
        if (channel.pan == envelope.target.parameter)
        {
            final String envelopeName = track == masterTrack ? ReaperTags.MASTER_PANORAMA_ENVELOPE : ReaperTags.TRACK_PANORAMA_ENVELOPE;
            final Chunk envelopeChunk = createEnvelope (trackChunk, envelopeName, envelope, Conversions::normalizedToPanEnvelope, sourceIsBeats, parameters);
            resetTrim (envelopeChunk, trackChunk.getChildNode (volumePanName), 1, "0.0");
            return;
        }

        // Track Mute Parameter
        if (channel.mute == envelope.target.parameter)
        {
            final Chunk envelopeChunk = createEnvelope (trackChunk, ReaperTags.TRACK_MUTE_ENVELOPE, envelope, null, sourceIsBeats, parameters);
            resetTrim (envelopeChunk, trackChunk.getChildNode (ReaperTags.TRACK_MUTE_SOLO), 0, "0");
            return;
        }

        // Track Sends Parameter
        if (channel.sends != null)
            for (final Send send: channel.sends)
                if (send.volume == envelope.target.parameter)
                {
                    final SendReceive sendReceive = parameters.sendMapping.get (send);
                    if (sendReceive != null)
                    {
                        final Chunk envelopeChunk = createEnvelope (sendReceive.trackChunk, ReaperTags.TRACK_AUX_ENVELOPE, envelope, DoubleUnaryOperator.identity (), sourceIsBeats, parameters);

                        // The envelope must be directly after the receive to which it belongs
                        final List<Node> nodes = sendReceive.trackChunk.getChildNodes ();
                        nodes.remove (envelopeChunk);
                        nodes.add (nodes.indexOf (sendReceive.receiveNode) + 1, envelopeChunk);

                        resetTrim (envelopeChunk, Optional.of (sendReceive.receiveNode), 2, "1.0");
                    }
                    return;
                }
                else if (send.pan != null && send.pan == envelope.target.parameter)
                {
                    // TODO add panorama envelope
                    this.notifier.logError ("IDS_NOTIFY_SEND_PANORAMA_NOT_CONVERTED", getTrackLabel (track, parameters));
                    return;
                }

        // Note: The tempo and signature automation was already handled in createTempoMap
    }


    /**
     * If there is an envelope, Reaper combines the static value (e.g. the position of the fader)
     * with the values of the envelope. In DAWproject the static value is replaced by the
     * automation.
     *
     * @param envelopeChunk The envelope
     * @param node The node which contains the static value
     * @param index The index of the static value
     * @param neutralValue The value which does not change the envelope
     */
    private static void resetTrim (final Chunk envelopeChunk, final Optional<Node> node, final int index, final String neutralValue)
    {
        // Keep the static value if there are no points
        if (envelopeChunk.getChildNode (ReaperTags.ENVELOPE_POINT).isPresent () && node.isPresent () && node.get ().getParameters ().size () > index)
            node.get ().getParameters ().set (index, neutralValue);
    }


    /**
     * Create a Reaper parameter envelope (PARMENV) for an automated VST 2 or VST 3 parameter. Only
     * normalized parameters in the range of [0..1] with linear or hold points are supported. The
     * envelope is added right after the plug-in in its FX chain.
     *
     * @param mapping The plug-in and FX chain to which the parameter belongs
     * @param envelope The automation envelope
     * @param sourceIsBeats True if the time of the points is in beats otherwise seconds
     * @param parameters The parameters
     */
    private void createDeviceEnvelope (final DeviceParameter mapping, final Points envelope, final boolean sourceIsBeats, final Parameters parameters)
    {
        final Parameter parameter = envelope.target.parameter;
        final String id = parameter.parameterID == null ? "?" : parameter.parameterID.toString ();
        if (!(parameter instanceof final RealParameter realParameter) || parameter.parameterID == null || mapping.device instanceof Vst2Plugin && parameter.parameterID.intValue () < 0 || realParameter.unit != Unit.NORMALIZED && realParameter.unit != Unit.LINEAR || envelope.unit != null && envelope.unit != Unit.NORMALIZED && envelope.unit != Unit.LINEAR || realParameter.unit == Unit.LINEAR && (realParameter.min == null || realParameter.max == null) || realParameter.min != null && realParameter.min.doubleValue () != 0 || realParameter.max != null && realParameter.max.doubleValue () != 1)
        {
            this.notifier.logError (ERR_UNSUPPORTED_PLUGIN_AUTOMATION, mapping.device.deviceName, id);
            return;
        }

        for (final Point point: envelope.points)
            if (!(point instanceof final RealPoint realPoint) || realPoint.time == null || realPoint.value == null || !Double.isFinite (realPoint.time.doubleValue ()) || !Double.isFinite (realPoint.value.doubleValue ()) || realPoint.value.doubleValue () < 0 || realPoint.value.doubleValue () > 1)
            {
                this.notifier.logError (ERR_UNSUPPORTED_PLUGIN_AUTOMATION, mapping.device.deviceName, id);
                return;
            }

        final Chunk chunk = new Chunk ();
        // Reaper resolves VST 3 IDs on load; an invalid index avoids targeting parameter 0 if
        // the plug-in does not contain the ID
        final String identifier = mapping.device instanceof Vst3Plugin ? Integer.MAX_VALUE + ":" + id : id;
        setNode (chunk, ReaperTags.FXCHAIN_PARAMETER_ENVELOPE, identifier, "0", "1", "0.5");
        addNode (chunk, ReaperTags.ENVELOPE_ACTIVE, "1", "-1");
        addNode (chunk, ReaperTags.ENVELOPE_VISIBLE, "1", "1", "1");
        for (final Point point: envelope.points)
        {
            final RealPoint realPoint = (RealPoint) point;
            final double position = parameters.tempoMap.toSeconds (realPoint.time.doubleValue (), sourceIsBeats);
            addNode (chunk, ReaperTags.ENVELOPE_POINT, Double.toString (position), realPoint.value.toString (), realPoint.interpolation == Interpolation.LINEAR ? "0" : "1");
        }
        final List<Node> nodes = mapping.fxChain.getChildNodes ();
        nodes.add (nodes.indexOf (mapping.pluginNode) + 1, chunk);
    }


    /**
     * Create a Reaper envelope for a mixer parameter.
     *
     * @param trackChunk The chunk to which to add the envelope
     * @param envelopeName The name of the envelope chunk
     * @param trackEnvelope The automation to convert
     * @param valueConverter Converts the values of the parameter to the range of the envelope, null
     *            if it is a boolean parameter (mute)
     * @param sourceIsBeats True if the time base is in beats
     * @param parameters The parameters
     * @return The created envelope
     */
    private static Chunk createEnvelope (final Chunk trackChunk, final String envelopeName, final Points trackEnvelope, final DoubleUnaryOperator valueConverter, final boolean sourceIsBeats, final Parameters parameters)
    {
        final Chunk envelopeChunk = addChunk (trackChunk, envelopeName);
        // 1 = fader scaling, otherwise the volume between 2 points differs a lot from e.g. Bitwig
        if (VOLUME_ENVELOPES.contains (envelopeName))
            addNode (envelopeChunk, ReaperTags.ENVELOPE_VOLUME_TYPE, "1");

        final boolean isBeats = TimeUtils.updateIsBeats (trackEnvelope, sourceIsBeats);

        for (final Point point: trackEnvelope.points)
        {
            if (point.time == null)
                continue;

            final double position = parameters.tempoMap.toSeconds (point.time.doubleValue (), isBeats);

            // Note: The unit of the value must already been matched at the parameter itself
            final Double pointValue = switch (point)
            {
                case final RealPoint realPoint -> realPoint.value;
                case final IntegerPoint integerPoint when integerPoint.value != null -> Double.valueOf (integerPoint.value.doubleValue ());
                case final BoolPoint boolPoint when boolPoint.value != null -> Double.valueOf (boolPoint.value.booleanValue () ? 1 : 0);
                default -> null;
            };

            String value = null;
            if (pointValue != null)
                // The only boolean parameter is mute and its envelope is inverted: 1 = not muted,
                // 0 = muted
                if (valueConverter == null)
                    value = pointValue.doubleValue () < 0.5 ? "1" : "0";
                else
                    value = Double.toString (valueConverter.applyAsDouble (pointValue.doubleValue ()));

            if (value != null)
            {
                // 0 = linear, 1 = hold, which is the default in DAWproject
                final boolean isLinear = valueConverter != null && point instanceof final RealPoint realPoint && realPoint.interpolation == Interpolation.LINEAR;
                addNode (envelopeChunk, ReaperTags.ENVELOPE_POINT, Double.toString (position), value, isLinear ? "0" : "1");
            }
        }
        return envelopeChunk;
    }


    /**
     * Set the basic track information, like structure, name and color.
     *
     * @param trackChunk The track chunk to add the information
     * @param track The DAWproject object
     * @param type The folder type
     * @param direction The level direction
     */
    private void createTrack (final Chunk trackChunk, final Track track, final int type, final int direction)
    {
        addNode (trackChunk, ReaperTags.TRACK_NAME, track.name);
        if (track.loaded != null && !track.loaded.booleanValue ())
            addNode (trackChunk, ReaperTags.TRACK_LOCK, "1");
        addNode (trackChunk, ReaperTags.TRACK_STRUCTURE, Integer.toString (type), Integer.toString (direction));
        if (track.color != null)
            addNode (trackChunk, ReaperTags.TRACK_COLOR, Integer.toString (this.fromHexColor (track.color)));
    }


    /**
     * Convert the track hierarchy into a flat list in which two parameters indicate the track state
     * (1 = start track, 2 = end of track) and a direction the number of levels to move into our out
     * of folders (1 = move into a folder, -X = X number of levels to move up).
     *
     * @param tracks The current list of sub-folders and -tracks.
     * @param flatTracks The list with all flat tracks so far
     * @param isTop True if this is the top level
     * @param parameters The parameters
     */
    private void createTrackStructure (final List<Track> tracks, final List<TrackInfo> flatTracks, final boolean isTop, final Parameters parameters)
    {
        for (final Track track: tracks)
        {
            final TrackInfo trackInfo = new TrackInfo ();
            flatTracks.add (trackInfo);

            if (track.channel != null)
                parameters.channelMapping.put (track.channel, track);

            trackInfo.track = track;

            // If it is not a folder/group, it is a 'plain' track
            if (!isFolder (track))
                continue;

            // Handle all child tracks of the group track
            trackInfo.folder = track;
            trackInfo.type = 2;

            final List<Track> childTracks = track.tracks;
            if (childTracks == null)
                continue;

            // Find the track among the child tracks which acts as the mix master for
            // the folder, this will be combined with the parent folder
            final List<Track> children = new ArrayList<> (childTracks);
            for (final Track child: childTracks)
                if (!isFolder (child) && child.channel != null && child.channel.role == MixerRole.MASTER)
                {
                    trackInfo.track = child;
                    children.remove (child);
                    break;
                }

            if (!children.isEmpty ())
            {
                trackInfo.type = 1;
                trackInfo.direction = 1;
            }

            this.createTrackStructure (children, flatTracks, false, parameters);
        }

        // Increase the number of levels to move up, but do not move out of the top level
        if (!flatTracks.isEmpty () && !isTop)
        {
            final TrackInfo trackInfo = flatTracks.get (flatTracks.size () - 1);
            trackInfo.direction--;
            trackInfo.type = 2;
        }
    }


    /**
     * Creates the Reaper device name for the VST chunk.
     *
     * @param device The device for which to create a name
     * @return The name
     */
    private static String createDeviceName (final Device device)
    {
        final StringBuilder name = new StringBuilder ();

        if (device instanceof final Plugin plugin)
        {
            name.append (PLUGIN_TYPES.get (plugin.getClass ()));
            if (plugin.deviceRole == DeviceRole.INSTRUMENT)
                name.append ("i");
        }

        name.append (": ").append (device.deviceName);
        if (device.deviceVendor != null)
            name.append (" (").append (device.deviceVendor).append (")");
        return name.toString ();
    }


    private static void createNoteEvent (final List<ReaperMidiEvent> events, final Note note, final double noteStartInBeats, final double noteDurationInBeats)
    {
        // Round to the closest value since the values in the DAWproject have a limited precision
        final long startPosition = Math.round (noteStartInBeats * TICKS_PER_QUARTER_NOTE);
        final long endPosition = Math.round ((noteStartInBeats + noteDurationInBeats) * TICKS_PER_QUARTER_NOTE);
        // The velocity is optional. A velocity of 0 would be a note-off
        final int velocity = note.velocity == null ? DEFAULT_VELOCITY : Math.clamp (Math.round (note.velocity.doubleValue () * 127.0), 1, 127);
        final int releaseVelocity = note.releaseVelocity == null ? 0 : Math.clamp (Math.round (note.releaseVelocity.doubleValue () * 127.0), 0, 127);
        events.add (new ReaperMidiEvent (startPosition, note.channel, 0x90, note.key, velocity));
        events.add (new ReaperMidiEvent (endPosition, note.channel, 0x80, note.key, releaseVelocity));
    }


    /**
     * Create and add a chunk to a parent chunk.
     *
     * @param parentChunk The parent chunk to which to add the new chunk
     * @param childName The name of the new chunk
     * @param parameters The parameters to add to the chunk
     * @return The newly created chunk
     */
    private static Chunk addChunk (final Chunk parentChunk, final String childName, final String... parameters)
    {
        return (Chunk) addNode (parentChunk, new Chunk (), childName, parameters);
    }


    /**
     * Create and add a node to a parent chunk.
     *
     * @param parentChunk The parent chunk to which to add the new node
     * @param childName The name of the new node
     * @param parameters The parameters to add to the node
     * @return The newly created node
     */
    private static Node addNode (final Chunk parentChunk, final String childName, final String... parameters)
    {
        return addNode (parentChunk, new Node (), childName, parameters);
    }


    /**
     * Add a node to a parent chunk.
     *
     * @param parentChunk The parent chunk to which to add the new node
     * @param child The child node to add to the parent chunk
     * @param childName The name to set for the child node
     * @param parameters The parameters to add to the node
     * @return The added node
     */
    private static Node addNode (final Chunk parentChunk, final Node child, final String childName, final String... parameters)
    {
        parentChunk.addChildNode (child);
        setNode (child, childName, parameters);
        return child;
    }


    /**
     * Set the name and parameters of a node.
     *
     * @param node The node
     * @param nodeName The name to set for the node
     * @param parameters The parameters to add to the node
     */
    private static void setNode (final Node node, final String nodeName, final String... parameters)
    {
        node.setName (nodeName);
        node.getParameters ().addAll (Arrays.asList (parameters));
    }


    /**
     * Parse a hex string to a ARGB color.
     *
     * @param hexColor The hex color to parse
     * @return The color
     */
    private int fromHexColor (final String hexColor)
    {
        if (hexColor == null)
            return 0xCCCCCC;

        try
        {
            String fixedHexColor = hexColor;
            if (fixedHexColor.startsWith ("#"))
                fixedHexColor = fixedHexColor.substring (1);
            if (!fixedHexColor.startsWith ("0x"))
                fixedHexColor = "0x" + fixedHexColor;
            if (fixedHexColor.length () > 8)
                fixedHexColor = fixedHexColor.substring (0, 8);

            final int c = Integer.decode (fixedHexColor).intValue ();
            final int r = c & 0xFF;
            final int g = c >> 8 & 0xFF;
            final int b = c >> 16 & 0xFF;
            return (r << 16) + (g << 8) + b + 0x01000000;
        }
        catch (final NumberFormatException _)
        {
            this.notifier.logError ("IDS_NOTIFY_INVALID_COLOR", hexColor);
            return 0xCCCCCC;
        }
    }


    private static String intToText (final int number)
    {
        final StringBuilder sb = new StringBuilder (4);
        for (int i = 3; i >= 0; i--)
            sb.append ((char) (number >> 8 * i & 0xFF));
        return sb.toString ();
    }


    /**
     * Check if the track is a folder. The content type is optional, if it is missing check for
     * child tracks.
     *
     * @param track The track to check
     * @return True if it is a folder
     */
    private static boolean isFolder (final Track track)
    {
        if (track.contentType == null)
            return track.tracks != null && !track.tracks.isEmpty ();
        for (final ContentType type: track.contentType)
            if (type == ContentType.TRACKS)
                return true;
        return false;
    }


    private static List<Track> getTracks (final List<Lane> lanes)
    {
        final List<Track> tracks = new ArrayList<> ();
        for (final Lane lane: lanes)
            if (lane instanceof final Track track)
                tracks.add (track);
        return tracks;
    }


    private String convertVolume (final RealParameter volume, final double maxLevelDB)
    {
        if (volume == null)
            return "0";
        final double value = this.getDoubleValue (volume, Unit.LINEAR);
        return Double.toString (Conversions.dBToValue (value, maxLevelDB));
    }


    private String convertPanorama (final RealParameter pan)
    {
        if (pan == null)
            return "0";
        return Double.toString (this.getDoubleValue (pan, Unit.NORMALIZED) * 2.0 - 1);
    }


    private String convertSendPanorama (final RealParameter pan)
    {
        if (pan == null || pan.value == null)
            return "0";
        // ProjectConverter up to version 1.2.14 did write the range of [-1..1]
        if (pan.min != null && pan.min.doubleValue () < 0)
            return this.getValueAsString (pan, Unit.NORMALIZED, "0");
        return this.convertPanorama (pan);
    }


    private String getValueAsString (final RealParameter parameter, final Unit supportedUnit, final String defaultValue)
    {
        if (parameter == null)
            return defaultValue;
        if (parameter.unit != supportedUnit)
            this.notifier.logError ("IDS_NOTIFY_UNIT_NOT_SUPPORTED", parameter.name, parameter.unit.toString ());
        if (parameter.value == null)
            return defaultValue;
        return parameter.value.toString ();
    }


    private double getDoubleValue (final RealParameter parameter, final Unit supportedUnit)
    {
        if (parameter.unit != supportedUnit)
            this.notifier.logError ("IDS_NOTIFY_UNIT_NOT_SUPPORTED", parameter.name, parameter.unit.toString ());
        return parameter.value == null ? 0 : parameter.value.doubleValue ();
    }


    private static boolean getBoolValue (final BoolParameter parameter, final boolean defaultValue)
    {
        if (parameter == null)
            return defaultValue;
        return parameter.value == null ? defaultValue : parameter.value.booleanValue ();
    }


    private static class Parameters
    {
        private Points                                tempoEnvelope;
        private Automation                            signatureAutomation;
        private TempoMap                              tempoMap;
        private Double                                tempo;
        private int                                   numerator;
        private int                                   denominator;
        /** The names of the created media files by the path of the source file. */
        private final Map<String, String>             mediaFileNames   = new HashMap<> ();

        private final Map<Track, Chunk>               chunkMapping     = new HashMap<> ();
        private final Map<Channel, Track>             channelMapping   = new HashMap<> ();
        private final Map<Track, Integer>             trackMapping     = new HashMap<> ();
        private final Map<Parameter, DeviceParameter> deviceParameters = new HashMap<> ();
        private final Map<Send, SendReceive>          sendMapping      = new HashMap<> ();
    }


    /**
     * Where an automated plug-in parameter needs to be written to.
     *
     * @param device The plug-in
     * @param fxChain The FX chain which contains the plug-in
     * @param pluginNode The node of the plug-in in the FX chain
     */
    private record DeviceParameter (Device device, Chunk fxChain, Node pluginNode)
    {
    }


    /**
     * Where a send was written to.
     *
     * @param trackChunk The chunk of the destination track
     * @param receiveNode The receive node in the destination track
     */
    private record SendReceive (Chunk trackChunk, Node receiveNode)
    {
    }


    /**
     * Automation points with their time unit.
     *
     * @param points The points
     * @param isBeats True if the positions of the points are in beats otherwise seconds
     */
    private record Automation (Points points, boolean isBeats)
    {
    }


    /**
     * The range of an item.
     *
     * @param start The absolute start in seconds
     * @param length The length in seconds
     * @param contentOffset The position in the clip content at which the item starts
     * @param contentDuration The length of the visible clip content
     * @param contentIsBeats True if the clip content is in beats otherwise seconds
     */
    private record ItemRange (double start, double length, double contentOffset, double contentDuration, boolean contentIsBeats)
    {
    }


    private static class ParentClip
    {
        String  name;
        String  comment;
        boolean mute;
        // The fades of the parent clip in seconds
        double  fadeIn         = 0;
        double  fadeOut        = 0;
        // The absolute position at which the parent clip starts in seconds
        double  position       = 0;
        // The duration of the parent clip in seconds, -1 if not limited
        double  duration       = -1;

        // The time unit of the content of the parent clip, which is used by the following values
        boolean contentIsBeats = true;
        // An offset to the play start in the clip
        double  offset         = 0;
        // The start of the loop
        double  loopStart      = 0;
        // The end of the loop
        double  loopEnd        = -1;
    }
}
