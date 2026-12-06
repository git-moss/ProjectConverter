// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2021-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.projectconverter.format.reaper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import com.bitwig.dawproject.BoolParameter;
import com.bitwig.dawproject.Parameter;
import com.bitwig.dawproject.RealParameter;
import com.bitwig.dawproject.Unit;
import com.bitwig.dawproject.device.BuiltinDevice;
import com.bitwig.dawproject.device.Compressor;
import com.bitwig.dawproject.device.DeviceRole;
import com.bitwig.dawproject.device.EqBand;
import com.bitwig.dawproject.device.EqBandType;
import com.bitwig.dawproject.device.Equalizer;
import com.bitwig.dawproject.device.Limiter;
import com.bitwig.dawproject.device.NoiseGate;

import de.mossgrabers.projectconverter.INotifier;
import de.mossgrabers.projectconverter.format.reaper.model.Chunk;
import de.mossgrabers.projectconverter.format.reaper.model.Node;
import de.mossgrabers.projectconverter.format.reaper.model.VstChunkHandler;


/**
 * Converts the built-in devices of DAWproject (equalizer, compressor, noise gate, limiter) to
 * the matching Reaper effects: ReaEQ and the JSFX effects which are installed with Reaper.
 *
 * Additionally, a built-in device with a device ID starting with {@link #JSFX_DEVICE_PREFIX} is
 * converted to the given JSFX effect. The values of the sliders are taken from the automated
 * parameters of the device, the parameter ID is the slider number (1-based).
 *
 * @author Jürgen Moßgraber
 */
public class ReaperBuiltinDevices
{
    /** The prefix of the device ID of a generic JSFX device, e.g. "jsfx:utility/volume_pan". */
    public static final String  JSFX_DEVICE_PREFIX  = "jsfx:";

    private static final String CHUNK_JS            = "JS";
    private static final int    NUMBER_OF_SLIDERS   = 64;

    private static final int    REAEQ_ID            = 1919247729;
    private static final String REAEQ_VST_ID        = "1919247729<56535472656571726561657100000000>";
    private static final int    REAEQ_VERSION       = 33;

    // ReaEQ band types
    private static final int    REAEQ_LOW_SHELF     = 0;
    private static final int    REAEQ_HIGH_SHELF    = 1;
    private static final int    REAEQ_LOW_PASS      = 3;
    private static final int    REAEQ_HIGH_PASS     = 4;
    private static final int    REAEQ_NOTCH         = 6;
    private static final int    REAEQ_BAND_PASS     = 7;
    private static final int    REAEQ_BAND          = 8;

    /**
     * An equivalent JSFX effect for a device which has no settings (e.g. Bitwig only exports the
     * name of its devices).
     *
     * @param keyword The keyword to search in the device name (lower case)
     * @param path The path of the JSFX effect
     * @param defaults The default values of the sliders
     */
    private record Placeholder (String keyword, String path, double... defaults)
    {
    }


    private static final List<Placeholder> PLACEHOLDERS = List.of (new Placeholder ("delay", "delay/delay", 300, -5, 0, -6, 0, 0), new Placeholder ("flanger", "sstillwell/flangebaby", 5, 0.5, 0, 0.5, 0.5, 0, 0.25, 0), new Placeholder ("chorus", "sstillwell/chorus_stereo", 15, 1, 0.5, 0.7, -6, -6, 0, 0.25), new Placeholder ("compressor", "sstillwell/majortom", 0, 1, 0, 3, 0, 0, 0, 0), new Placeholder ("gate", "sstillwell/expander", -120, 20, 0, 0, 2, 30, 2), new Placeholder ("limiter", "sstillwell/eventhorizon2", 0, -0.1, 0), new Placeholder ("saturator", "loser/Saturation", 0), new Placeholder ("tool", "utility/volume_pan", 0, 0, 0));

    private final INotifier                notifier;


    /**
     * Constructor.
     *
     * @param notifier Where to report errors
     */
    public ReaperBuiltinDevices (final INotifier notifier)
    {
        this.notifier = notifier;
    }


    /**
     * Convert a built-in device.
     *
     * @param device The device
     * @param fxChunk The FX chain chunk to which to add the effect
     * @return The name of the Reaper effect or null if the device could not be converted
     */
    public String convert (final BuiltinDevice device, final Chunk fxChunk)
    {
        try
        {
            if (device instanceof final Equalizer equalizer)
            {
                convertEqualizer (equalizer, fxChunk);
                return "ReaEQ";
            }
            if (device instanceof final Compressor compressor)
            {
                convertCompressor (compressor, fxChunk);
                return "JSFX sstillwell/majortom (Major Tom Compressor)";
            }
            if (device instanceof final NoiseGate noiseGate)
            {
                convertNoiseGate (noiseGate, fxChunk);
                return "JSFX sstillwell/expander (Downward Expander)";
            }
            if (device instanceof final Limiter limiter)
            {
                convertLimiter (limiter, fxChunk);
                return "JSFX sstillwell/eventhorizon2 (Event Horizon Limiter)";
            }
            if (device.deviceID != null && device.deviceID.startsWith (JSFX_DEVICE_PREFIX))
            {
                convertJsfx (device, fxChunk);
                return "JSFX " + device.deviceID.substring (JSFX_DEVICE_PREFIX.length ());
            }
            return null;
        }
        catch (final IOException ex)
        {
            this.notifier.logError ("IDS_NOTIFY_COULD_NOT_CONVERT_PLUGIN_STATE", device.deviceName == null ? device.getClass ().getSimpleName () : device.deviceName);
            return null;
        }
    }


    /**
     * Describe the settings of a built-in device, one line per setting.
     *
     * @param device The device
     * @return The lines, empty if the device has no settings
     */
    public static List<String> describeSettings (final BuiltinDevice device)
    {
        final List<String> lines = new ArrayList<> ();
        if (device instanceof final Equalizer equalizer)
        {
            addSetting (lines, "Input Gain", equalizer.inputGain);
            addSetting (lines, "Output Gain", equalizer.outputGain);
            for (int i = 0; i < equalizer.bands.size (); i++)
            {
                final EqBand band = equalizer.bands.get (i);
                final StringBuilder line = new StringBuilder ("Band ").append (i + 1).append (": ");
                line.append (band.type == null ? "?" : band.type.name ().toLowerCase (Locale.US).replace ('_', ' '));
                if (band.order != null)
                    line.append (" (order ").append (band.order).append (')');
                line.append (", ").append (formatParameter (band.freq));
                line.append (", gain ").append (formatParameter (band.gain));
                line.append (", Q ").append (formatParameter (band.Q));
                if (!getBool (band.enabled, true))
                    line.append (", off");
                lines.add (line.toString ());
            }
        }
        else if (device instanceof final Compressor compressor)
        {
            addSetting (lines, "Threshold", compressor.threshold);
            addSetting (lines, "Ratio", compressor.ratio);
            if (compressor.ratio != null && compressor.ratio.unit == Unit.PERCENT)
                lines.add (String.format (Locale.US, "  (= %.2f:1)", Double.valueOf (getRatio (compressor.ratio, 1))));
            addSetting (lines, "Attack", compressor.attack);
            addSetting (lines, "Release", compressor.release);
            addSetting (lines, "Input Gain", compressor.inputGain);
            addSetting (lines, "Output Gain", compressor.outputGain);
            if (compressor.autoMakeup != null)
                lines.add ("Auto Make-up = " + (getBool (compressor.autoMakeup, false) ? "on" : "off"));
        }
        else if (device instanceof final NoiseGate noiseGate)
        {
            addSetting (lines, "Threshold", noiseGate.threshold);
            addSetting (lines, "Ratio", noiseGate.ratio);
            addSetting (lines, "Attack", noiseGate.attack);
            addSetting (lines, "Release", noiseGate.release);
            addSetting (lines, "Range", noiseGate.range);
        }
        else if (device instanceof final Limiter limiter)
        {
            addSetting (lines, "Threshold", limiter.threshold);
            addSetting (lines, "Input Gain", limiter.inputGain);
            addSetting (lines, "Output Gain", limiter.outputGain);
            addSetting (lines, "Attack", limiter.attack);
            addSetting (lines, "Release", limiter.release);
        }
        else
        {
            // Settings of generic devices are only available as parameters (if at all)
            for (final Parameter parameter: device.automatedParameters)
                if (parameter instanceof final RealParameter realParameter)
                    addSetting (lines, realParameter.name, realParameter);
        }
        return lines;
    }


    private static void addSetting (final List<String> lines, final String label, final RealParameter parameter)
    {
        if (parameter != null && parameter.value != null)
            lines.add ((label == null ? "?" : label) + " = " + formatParameter (parameter));
    }


    private static String formatParameter (final RealParameter parameter)
    {
        if (parameter == null || parameter.value == null)
            return "?";
        final double value = parameter.value.doubleValue ();
        final Unit unit = parameter.unit;
        if (unit == Unit.SECONDS)
            return value < 1 ? formatValue (Math.round (value * 100000.0) / 100.0) + " ms" : formatValue (value) + " s";
        final String suffix = switch (unit == null ? Unit.LINEAR : unit)
        {
            case DECIBEL -> " dB";
            case HERTZ -> " Hz";
            case PERCENT -> " %";
            case SEMITONES -> " st";
            case BPM -> " bpm";
            case BEATS -> " beats";
            default -> "";
        };
        return formatValue (value) + suffix;
    }


    /**
     * Add an equivalent JSFX effect with default settings for a built-in device which has no
     * settings (e.g. Bitwig only exports the name of its devices). Instruments are not replaced.
     *
     * @param device The device
     * @param fxChunk The FX chain chunk to which to add the effect
     * @return The path of the added JSFX or null if there is no equivalent
     */
    public String convertPlaceholder (final BuiltinDevice device, final Chunk fxChunk)
    {
        if (device.deviceRole == DeviceRole.INSTRUMENT || device.deviceName == null)
            return null;
        final String name = device.deviceName.toLowerCase (Locale.US);
        for (final Placeholder placeholder: PLACEHOLDERS)
            if (name.contains (placeholder.keyword ()))
            {
                final Map<Integer, Double> sliders = new TreeMap<> ();
                for (int i = 0; i < placeholder.defaults ().length; i++)
                    sliders.put (Integer.valueOf (i + 1), Double.valueOf (placeholder.defaults ()[i]));
                addJsfx (fxChunk, placeholder.path (), sliders);
                return placeholder.path ();
            }
        return null;
    }


    /**
     * Convert an equalizer to ReaEQ. The ReaEQ state contains: the version (33), the number of
     * bands and for each band: type, enabled, frequency (Hz), gain (linear), bandwidth (octaves)
     * and one unknown byte. It ends with the output gain (linear) and some display settings.
     *
     * @param equalizer The equalizer
     * @param fxChunk The FX chain chunk
     * @throws IOException Could not create the chunk
     */
    private static void convertEqualizer (final Equalizer equalizer, final Chunk fxChunk) throws IOException
    {
        // Count the bands, steep filters are emulated with several 12dB/octave bands
        int numberOfBands = 0;
        for (final EqBand band: equalizer.bands)
            numberOfBands += getNumberOfReaEqBands (band);

        final ByteBuffer data = ByteBuffer.allocate (8 + numberOfBands * 33 + 32).order (ByteOrder.LITTLE_ENDIAN);
        data.putInt (REAEQ_VERSION);
        data.putInt (numberOfBands);
        for (final EqBand band: equalizer.bands)
        {
            final int type = getReaEqBandType (band.type);
            final boolean enabled = band.enabled == null || band.enabled.value == null || band.enabled.value.booleanValue ();
            final double frequency = getValue (band.freq, Unit.HERTZ, 1000);
            final double gain = dbToLinear (getValue (band.gain, Unit.DECIBEL, 0));
            final double q = getValue (band.Q, Unit.LINEAR, 0.7071);
            final double bandwidth = qToBandwidth (q);
            for (int i = 0; i < getNumberOfReaEqBands (band); i++)
            {
                data.putInt (type);
                data.putInt (enabled ? 1 : 0);
                data.putDouble (frequency);
                data.putDouble (gain);
                data.putDouble (bandwidth);
                data.put ((byte) 1);
            }
        }
        data.putInt (1);
        data.putInt (1);
        data.putDouble (dbToLinear (getValue (equalizer.outputGain, Unit.DECIBEL, 0) + getValue (equalizer.inputGain, Unit.DECIBEL, 0)));
        data.putInt (0);
        data.putInt (0);
        data.putInt (0);
        data.putInt (2);

        final Chunk vstChunk = addChunk (fxChunk, ReaperTags.CHUNK_VST, "VST: ReaEQ (Cockos)", "reaeq.dll", "0", "\"\"", REAEQ_VST_ID);
        final byte [] fxp = createOpaqueFxp (REAEQ_ID, data.array ());
        new VstChunkHandler (true, null).fileToChunk (new ByteArrayInputStream (fxp), vstChunk);
    }


    /**
     * Convert a compressor to the 'Major Tom' compressor JSFX. Attack and release are program
     * dependent in this compressor.
     *
     * @param compressor The compressor
     * @param fxChunk The FX chain chunk
     */
    private static void convertCompressor (final Compressor compressor, final Chunk fxChunk)
    {
        final Map<Integer, Double> sliders = new TreeMap<> ();
        // An input gain is the same as lowering the threshold
        sliders.put (Integer.valueOf (1), Double.valueOf (clamp (getValue (compressor.threshold, Unit.DECIBEL, 0) - getValue (compressor.inputGain, Unit.DECIBEL, 0), -60, 0)));
        sliders.put (Integer.valueOf (2), Double.valueOf (clamp (getRatio (compressor.ratio, 1), 1, 20)));
        sliders.put (Integer.valueOf (3), Double.valueOf (clamp (getValue (compressor.outputGain, Unit.DECIBEL, 0), -20, 20)));
        // Soft knee
        sliders.put (Integer.valueOf (4), Double.valueOf (3));
        sliders.put (Integer.valueOf (5), Double.valueOf (0));
        sliders.put (Integer.valueOf (6), Double.valueOf (getBool (compressor.autoMakeup, false) ? 1 : 0));
        sliders.put (Integer.valueOf (7), Double.valueOf (0));
        sliders.put (Integer.valueOf (8), Double.valueOf (0));
        addJsfx (fxChunk, "sstillwell/majortom", sliders);
    }


    /**
     * Convert a noise gate to the 'Downward Expander' JSFX.
     *
     * @param noiseGate The noise gate
     * @param fxChunk The FX chain chunk
     */
    private static void convertNoiseGate (final NoiseGate noiseGate, final Chunk fxChunk)
    {
        final Map<Integer, Double> sliders = new TreeMap<> ();
        sliders.put (Integer.valueOf (1), Double.valueOf (clamp (getValue (noiseGate.threshold, Unit.DECIBEL, -120), -120, 0)));
        sliders.put (Integer.valueOf (2), Double.valueOf (clamp (getRatio (noiseGate.ratio, 20), 1, 20)));
        sliders.put (Integer.valueOf (3), Double.valueOf (0));
        sliders.put (Integer.valueOf (4), Double.valueOf (0));
        // Peak detection
        sliders.put (Integer.valueOf (5), Double.valueOf (2));
        sliders.put (Integer.valueOf (6), Double.valueOf (clamp (getValue (noiseGate.attack, Unit.SECONDS, 0.03) * 1000, 0, 200)));
        sliders.put (Integer.valueOf (7), Double.valueOf (clamp (getValue (noiseGate.release, Unit.SECONDS, 0.002) * 1000, 0, 100)));
        addJsfx (fxChunk, "sstillwell/expander", sliders);
    }


    /**
     * Convert a limiter to the 'Event Horizon' limiter JSFX. The input gain of the limiter is
     * emulated by lowering the threshold, Event Horizon applies the difference between threshold
     * and ceiling as gain.
     *
     * @param limiter The limiter
     * @param fxChunk The FX chain chunk
     */
    private static void convertLimiter (final Limiter limiter, final Chunk fxChunk)
    {
        final double ceiling = clamp (getValue (limiter.threshold, Unit.DECIBEL, -0.1) + getValue (limiter.outputGain, Unit.DECIBEL, 0), -20, 0);
        final double threshold = clamp (ceiling - getValue (limiter.inputGain, Unit.DECIBEL, 0), -30, 0);
        final Map<Integer, Double> sliders = new TreeMap<> ();
        sliders.put (Integer.valueOf (1), Double.valueOf (threshold));
        sliders.put (Integer.valueOf (2), Double.valueOf (ceiling));
        // 0 = automatic release
        sliders.put (Integer.valueOf (3), Double.valueOf (limiter.release == null ? 0 : clamp (getValue (limiter.release, Unit.SECONDS, 0) * 1000, 0, 1200)));
        addJsfx (fxChunk, "sstillwell/eventhorizon2", sliders);
    }


    /**
     * Convert a generic JSFX device. The slider values are stored in the automated parameters.
     *
     * @param device The device
     * @param fxChunk The FX chain chunk
     */
    private static void convertJsfx (final BuiltinDevice device, final Chunk fxChunk)
    {
        final Map<Integer, Double> sliders = new TreeMap<> ();
        for (final Parameter parameter: device.automatedParameters)
            if (parameter.parameterID != null && parameter instanceof final RealParameter realParameter && realParameter.value != null)
                sliders.put (parameter.parameterID, realParameter.value);
        addJsfx (fxChunk, device.deviceID.substring (JSFX_DEVICE_PREFIX.length ()), sliders);
    }


    /**
     * Add a JSFX effect to the FX chain. The format is: &lt;JS path "" followed by a line with the
     * values of all 64 sliders, '-' for unused sliders.
     *
     * @param fxChunk The FX chain chunk
     * @param path The path of the JSFX relative to the Effects folder
     * @param sliders The values of the sliders, the key is the slider number (1-based)
     */
    private static void addJsfx (final Chunk fxChunk, final String path, final Map<Integer, Double> sliders)
    {
        final Chunk jsChunk = addChunk (fxChunk, CHUNK_JS, path, "\"\"");
        final StringBuilder line = new StringBuilder ();
        for (int i = 1; i <= NUMBER_OF_SLIDERS; i++)
        {
            if (i > 1)
                line.append (' ');
            final Double value = sliders.get (Integer.valueOf (i));
            line.append (value == null ? "-" : formatValue (value.doubleValue ()));
        }
        final Node node = new Node ();
        node.setName (line.toString ());
        jsChunk.addChildNode (node);
    }


    /**
     * Create a FXP preset with an opaque chunk.
     *
     * @param uniqueID The ID of the plug-in
     * @param chunk The chunk data
     * @return The FXP file content
     */
    private static byte [] createOpaqueFxp (final int uniqueID, final byte [] chunk)
    {
        final ByteArrayOutputStream out = new ByteArrayOutputStream ();
        final ByteBuffer header = ByteBuffer.allocate (60).order (ByteOrder.BIG_ENDIAN);
        header.put ("CcnK".getBytes (StandardCharsets.US_ASCII));
        header.putInt (52 + chunk.length);
        header.put ("FPCh".getBytes (StandardCharsets.US_ASCII));
        header.putInt (1);
        header.putInt (uniqueID);
        header.putInt (1);
        header.putInt (0);
        // Program name, 28 bytes
        header.put (new byte [28]);
        header.putInt (chunk.length);
        out.writeBytes (header.array ());
        out.writeBytes (chunk);
        return out.toByteArray ();
    }


    private static int getNumberOfReaEqBands (final EqBand band)
    {
        // A ReaEQ low/high pass has 12dB/octave (order 2)
        if ((band.type == EqBandType.HIGH_PASS || band.type == EqBandType.LOW_PASS) && band.order != null && band.order.intValue () > 2)
            return Math.min (4, band.order.intValue () / 2);
        return 1;
    }


    private static int getReaEqBandType (final EqBandType type)
    {
        if (type == null)
            return REAEQ_BAND;
        return switch (type)
        {
            case HIGH_PASS -> REAEQ_HIGH_PASS;
            case LOW_PASS -> REAEQ_LOW_PASS;
            case BAND_PASS -> REAEQ_BAND_PASS;
            case HIGH_SHELF -> REAEQ_HIGH_SHELF;
            case LOW_SHELF -> REAEQ_LOW_SHELF;
            case NOTCH -> REAEQ_NOTCH;
            default -> REAEQ_BAND;
        };
    }


    /**
     * Convert a Q factor to a bandwidth in octaves.
     *
     * @param q The Q factor
     * @return The bandwidth in octaves
     */
    private static double qToBandwidth (final double q)
    {
        final double safeQ = Math.max (0.05, q);
        return 2.0 / Math.log (2) * asinh (1.0 / (2.0 * safeQ));
    }


    private static double asinh (final double x)
    {
        return Math.log (x + Math.sqrt (x * x + 1));
    }


    private static double getValue (final RealParameter parameter, final Unit unit, final double defaultValue)
    {
        if (parameter == null || parameter.value == null)
            return defaultValue;
        final double value = parameter.value.doubleValue ();
        final Unit parameterUnit = parameter.unit == null ? unit : parameter.unit;
        if (parameterUnit == unit)
            return value;
        if (unit == Unit.DECIBEL && parameterUnit == Unit.LINEAR)
            return value <= 0 ? -150 : 20 * Math.log10 (value);
        if (unit == Unit.LINEAR && parameterUnit == Unit.DECIBEL)
            return dbToLinear (value);
        return value;
    }


    /**
     * Get a compression ratio. Bitwig stores the ratio as a percentage of the slope: 0% = 1:1,
     * 100% = infinite:1.
     *
     * @param parameter The ratio parameter
     * @param defaultValue The value if not present
     * @return The ratio (x:1)
     */
    private static double getRatio (final RealParameter parameter, final double defaultValue)
    {
        if (parameter == null || parameter.value == null)
            return defaultValue;
        final double value = parameter.value.doubleValue ();
        if (parameter.unit == Unit.PERCENT)
            return value >= 99.99 ? 100 : 1.0 / (1.0 - value / 100.0);
        return value;
    }


    private static boolean getBool (final BoolParameter parameter, final boolean defaultValue)
    {
        return parameter == null || parameter.value == null ? defaultValue : parameter.value.booleanValue ();
    }


    private static double dbToLinear (final double db)
    {
        return Math.pow (10, db / 20.0);
    }


    private static double clamp (final double value, final double min, final double max)
    {
        return Math.max (min, Math.min (max, value));
    }


    private static String formatValue (final double value)
    {
        if (value == Math.rint (value))
            return Long.toString ((long) value);
        return String.format (Locale.US, "%.4f", Double.valueOf (value)).replaceAll ("\\.?0+$", "");
    }


    private static Chunk addChunk (final Chunk parentChunk, final String name, final String... parameters)
    {
        final Chunk chunk = new Chunk ();
        chunk.setName (name);
        for (final String parameter: parameters)
            chunk.getParameters ().add (parameter);
        parentChunk.addChildNode (chunk);
        return chunk;
    }
}
