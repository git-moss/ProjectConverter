// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2021-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.projectconverter.format.ableton;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.w3c.dom.Element;


/**
 * Collects the information about all devices of a Live set which cannot be converted (native Live
 * devices, racks, Max for Live devices, ...) as a readable text.
 *
 * @author Jürgen Moßgraber
 */
public class AbletonDeviceReport
{
    /** Elements which are part of every device but are not parameters. */
    private static final Set<String> IGNORED_ELEMENTS = Set.of ("LomId", "LomIdView", "IsExpanded", "On", "ModulationSourceCount", "ParametersListWrapper", "Pointee", "LastSelectedTimeableIndex", "LastSelectedClipEnvelopeIndex", "LastPresetRef", "LockedScripts", "IsFolded", "ShouldShowPresetName", "UserName", "Annotation", "SourceContext", "OverwriteProtectionNumber", "Branches", "MidiControllerRange", "AutomationTarget", "ModulationTarget", "MidiCCOnOffThresholds", "BranchPresets", "ReturnBranches", "MacroVariations", "ViewData", "SpectrumAnalyzer", "Player", "MidiOutputRouting");

    private static final int         MAX_DEPTH        = 4;

    private final StringBuilder      text             = new StringBuilder ();


    /**
     * Constructor.
     *
     * @param projectName The name of the Live set
     * @param creator The Live version which created the set
     */
    public AbletonDeviceReport (final String projectName, final String creator)
    {
        this.text.append ("Ableton Live devices of: ").append (projectName).append ('\n');
        this.text.append ("Created with: ").append (creator).append ("\n\n");
        this.text.append ("Third party plug-ins (VST2/VST3) are converted with their state.\n");
        this.text.append ("Some native Live devices are replaced by an equivalent Reaper effect (ReaEQ or a JSFX installed with Reaper), see '-> Replaced by'.\n");
        this.text.append ("All settings of the native devices are listed here, since the equivalents cannot reproduce everything.\n");
        this.text.append ("Instruments, racks with parallel chains and Max for Live devices cannot be converted.\n");
        this.text.append ("Note: values are the raw values stored by Live (e.g. gains are linear, times are mostly in ms).\n");
    }


    /**
     * Start the section of a track.
     *
     * @param trackName The name of the track
     * @param trackType The type of the track
     */
    public void startTrack (final String trackName, final String trackType)
    {
        this.text.append ("\n========================================================================\n");
        this.text.append ("Track: ").append (trackName).append (" (").append (trackType).append (")\n");
        this.text.append ("========================================================================\n");
    }


    /**
     * Add a converted plug-in.
     *
     * @param indent The indentation level
     * @param index The position of the device in the chain
     * @param pluginName The name of the plug-in
     * @param pluginType The type, e.g. VST2
     * @param isOn True if the device is active
     */
    public void addPlugin (final int indent, final int index, final String pluginName, final String pluginType, final boolean isOn)
    {
        this.appendLine (indent, "[" + index + "] " + pluginType + ": " + pluginName + (isOn ? "" : " (off)") + " -> converted with its state");
    }


    /**
     * Add a plug-in which could not be converted.
     *
     * @param indent The indentation level
     * @param index The position of the device in the chain
     * @param pluginName The name of the plug-in
     * @param reason Why it could not be converted
     */
    public void addNotConvertedPlugin (final int indent, final int index, final String pluginName, final String reason)
    {
        this.appendLine (indent, "[" + index + "] " + pluginName + " -> NOT converted: " + reason);
    }


    /**
     * Add a native Live device with all its parameters.
     *
     * @param indent The indentation level
     * @param index The position of the device in the chain
     * @param deviceElement The device element
     * @param isOn True if the device is active
     * @param withParameters True to add the parameters of the device
     */
    public void addNativeDevice (final int indent, final int index, final Element deviceElement, final boolean isOn, final boolean withParameters)
    {
        final String userName = AbletonXml.value (deviceElement, "UserName", "");
        final StringBuilder line = new StringBuilder ("[").append (index).append ("] Live: ").append (deviceElement.getTagName ());
        if (!userName.isBlank ())
            line.append (" \"").append (userName).append ('"');
        if (!isOn)
            line.append (" (off)");
        this.appendLine (indent, line.toString ());

        if (withParameters)
            this.addParameters (indent + 2, deviceElement, "", 0);
    }


    /**
     * Add the information how a native device is replaced.
     *
     * @param indent The indentation level
     * @param description The description of the replacement, null if there is no equivalent
     */
    public void addReplacement (final int indent, final String description)
    {
        if (description == null)
            this.appendLine (indent, "-> No equivalent, NOT converted");
        else
            this.appendLine (indent, "-> Replaced by: " + description);
    }


    /**
     * Add a rack (instrument, audio effect, MIDI effect or drum rack).
     *
     * @param indent The indentation level
     * @param index The position of the device in the chain
     * @param deviceElement The rack element
     * @param isOn True if the rack is active
     * @param numberOfChains The number of chains of the rack
     * @param chainsAreConverted True if the plug-ins of the chain are converted
     * @param withParameters True to add the macro settings of the rack
     */
    public void addRack (final int indent, final int index, final Element deviceElement, final boolean isOn, final int numberOfChains, final boolean chainsAreConverted, final boolean withParameters)
    {
        final String userName = AbletonXml.value (deviceElement, "UserName", "");
        final StringBuilder line = new StringBuilder ("[").append (index).append ("] Live rack: ").append (deviceElement.getTagName ());
        if (!userName.isBlank ())
            line.append (" \"").append (userName).append ('"');
        if (!isOn)
            line.append (" (off)");
        line.append (" - ").append (numberOfChains).append (numberOfChains == 1 ? " chain" : " chains");
        if (numberOfChains > 1 && withParameters)
            line.append (" (parallel chains cannot be converted, only the device names are listed)");
        else if (numberOfChains == 1 && withParameters && !chainsAreConverted)
            line.append (" (the rack is off, the devices inside are NOT converted)");
        this.appendLine (indent, line.toString ());

        if (!withParameters)
            return;

        // Macros
        for (int i = 0; i < 16; i++)
        {
            final Element macro = AbletonXml.child (deviceElement, "MacroControls." + i);
            if (macro == null)
                break;
            final String defaultName = "Macro " + (i + 1);
            final String macroName = AbletonXml.value (deviceElement, "MacroDisplayNames." + i, defaultName);
            final double macroValue = AbletonXml.doubleValue (macro, "Manual", 0);
            // Only list macros which are used
            if (macroValue != 0 || !defaultName.equals (macroName))
                this.appendLine (indent + 2, defaultName + " (" + macroName + ") = " + formatValue (AbletonXml.value (macro, "Manual", "?")));
        }
    }


    /**
     * Add the start of a chain of a rack.
     *
     * @param indent The indentation level
     * @param chainName The name of the chain
     * @param chainType The type of the chain
     */
    public void addChain (final int indent, final String chainName, final String chainType)
    {
        this.appendLine (indent, "* Chain: " + chainName + " (" + chainType + ")");
    }


    /**
     * Add a Max for Live device.
     *
     * @param indent The indentation level
     * @param index The position of the device in the chain
     * @param deviceElement The device element
     * @param isOn True if the device is active
     */
    public void addMaxForLiveDevice (final int indent, final int index, final Element deviceElement, final boolean isOn)
    {
        String name = AbletonXml.value (deviceElement, "UserName", "");
        if (name.isBlank ())
        {
            final Element fileRef = AbletonXml.path (deviceElement, "PatchSlot/Value/MxPatchRef/FileRef");
            name = fileRef == null ? "" : AbletonXml.value (fileRef, "Path", AbletonXml.value (fileRef, "RelativePath", ""));
        }
        this.appendLine (indent, "[" + index + "] Max for Live: " + deviceElement.getTagName () + (name.isBlank () ? "" : " \"" + name + "\"") + (isOn ? "" : " (off)") + " -> NOT converted");
    }


    /**
     * Add the information about automation which could not be converted.
     *
     * @param trackName The name of the track
     * @param descriptions The descriptions of the automated parameters
     */
    public void addNotConvertedAutomation (final String trackName, final List<String> descriptions)
    {
        if (descriptions.isEmpty ())
            return;
        this.text.append ("\nAutomation NOT converted on track '").append (trackName).append ("':\n");
        for (final String description: descriptions)
            this.appendLine (1, description);
    }


    /**
     * Add a general note.
     *
     * @param note The note
     */
    public void addNote (final String note)
    {
        this.text.append ("\nNote: ").append (note).append ('\n');
    }


    /**
     * Get the created text.
     *
     * @return The text
     */
    public String getText ()
    {
        return this.text.toString ();
    }


    /**
     * Recursively adds all elements which have a 'Manual' value as parameters.
     *
     * @param indent The indentation level
     * @param element The element to scan
     * @param prefix The path of the parent elements
     * @param depth The recursion depth
     */
    private void addParameters (final int indent, final Element element, final String prefix, final int depth)
    {
        if (depth > MAX_DEPTH)
            return;

        for (final Element child: AbletonXml.children (element))
        {
            final String tagName = child.getTagName ();
            if (IGNORED_ELEMENTS.contains (tagName))
                continue;

            final String name = prefix.isEmpty () ? tagName : prefix + "/" + tagName;
            final Element manual = AbletonXml.child (child, "Manual");
            if (manual != null)
                this.appendLine (indent, name + " = " + formatValue (manual.getAttribute ("Value")));
            else if (!AbletonXml.children (child).isEmpty ())
                this.addParameters (indent, child, name, depth + 1);
        }
    }


    private static String formatValue (final String value)
    {
        try
        {
            final double d = Double.parseDouble (value);
            if (d == Math.rint (d) && Math.abs (d) < 1e9)
                return Long.toString ((long) d);
            return String.format (Locale.US, "%.4f", Double.valueOf (d));
        }
        catch (final NumberFormatException _)
        {
            return value;
        }
    }


    private void appendLine (final int indent, final String line)
    {
        this.text.append ("  ".repeat (indent)).append (line).append ('\n');
    }
}
