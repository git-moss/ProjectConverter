// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2021-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.projectconverter.format.ableton;

import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.boolValue;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.child;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.doubleValue;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.intValue;
import static de.mossgrabers.projectconverter.format.ableton.AbletonXml.path;

import java.util.ArrayList;
import java.util.List;

import org.w3c.dom.Element;

import com.bitwig.dawproject.BoolParameter;
import com.bitwig.dawproject.RealParameter;
import com.bitwig.dawproject.Unit;
import com.bitwig.dawproject.Utility;
import com.bitwig.dawproject.device.BuiltinDevice;
import com.bitwig.dawproject.device.Compressor;
import com.bitwig.dawproject.device.Device;
import com.bitwig.dawproject.device.DeviceRole;
import com.bitwig.dawproject.device.EqBand;
import com.bitwig.dawproject.device.EqBandType;
import com.bitwig.dawproject.device.Equalizer;
import com.bitwig.dawproject.device.Limiter;
import com.bitwig.dawproject.device.NoiseGate;

import de.mossgrabers.projectconverter.format.reaper.ReaperBuiltinDevices;


/**
 * Converts native Live devices to equivalent devices. If DAWproject has a matching built-in
 * device (equalizer, compressor, noise gate, limiter) it is used, the Reaper conversion creates
 * ReaEQ or a JSFX effect from it. Other devices (Utility, delays, chorus, saturator) are converted
 * to a generic JSFX device, which contains the slider values of a JSFX effect installed with
 * Reaper.
 *
 * @author Jürgen Moßgraber
 */
public final class AbletonNativeDevices
{
    /** The minimum volume of Live, which is -inf dB. */
    private static final double   MINIMUM_VOLUME   = 0.0003162277571;

    /** The note lengths of the synchronized delay times in sixteenth notes. */
    private static final int []   SIXTEENTHS       =
    {
        1,
        2,
        3,
        4,
        5,
        6,
        8,
        16
    };

    private static final double [] GLUE_ATTACK_MS   =
    {
        0.01,
        0.1,
        0.3,
        1,
        3,
        10,
        30
    };

    private static final double [] GLUE_RELEASE_S   =
    {
        0.1,
        0.2,
        0.4,
        0.6,
        0.8,
        1.2
    };

    private static final double [] GLUE_RATIO       =
    {
        2,
        4,
        10
    };


    /**
     * The result of the conversion.
     *
     * @param devices The equivalent devices
     * @param description A description of the replacement and its limitations for the report
     */
    public record Result (List<Device> devices, String description)
    {
    }


    /**
     * Private constructor since this is a utility class.
     */
    private AbletonNativeDevices ()
    {
        // Intentionally empty
    }


    /**
     * Convert a native Live device.
     *
     * @param deviceElement The device element
     * @param tempo The tempo of the song, needed for synchronized delay times
     * @return The result or null if there is no equivalent
     */
    public static Result convert (final Element deviceElement, final double tempo)
    {
        return switch (deviceElement.getTagName ())
        {
            case "Eq8" -> convertEq8 (deviceElement);
            case "FilterEQ3" -> convertEq3 (deviceElement);
            case "Compressor2" -> convertCompressor (deviceElement);
            case "GlueCompressor" -> convertGlueCompressor (deviceElement);
            case "Gate" -> convertGate (deviceElement);
            case "Limiter" -> convertLimiter (deviceElement);
            case "StereoGain" -> convertUtility (deviceElement);
            case "Delay" -> convertDelay (deviceElement, tempo);
            case "CrossDelay" -> convertSimpleDelay (deviceElement, tempo);
            case "Chorus" -> convertChorus (deviceElement);
            case "Saturator" -> convertSaturator (deviceElement);
            default -> null;
        };
    }


    /**
     * EQ Eight. The band modes are: 0 = low cut 48dB, 1 = low cut 12dB, 2 = low shelf, 3 = bell, 4
     * = notch, 5 = high shelf, 6 = high cut 12dB, 7 = high cut 48dB.
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertEq8 (final Element device)
    {
        final Equalizer equalizer = new Equalizer ();
        setNames (equalizer, "EQ Eight");
        equalizer.outputGain = createParameter (Unit.DECIBEL, manual (device, "GlobalGain", 0), "Output Gain");
        final double scale = manual (device, "Scale", 1);

        for (int i = 0; i < 8; i++)
        {
            // Parameter B is only used in L/R or M/S mode
            final Element parameters = path (device, "Bands." + i + "/ParameterA");
            if (parameters == null)
                continue;

            final int mode = intValue (parameters, "Mode/Manual", 3);
            final EqBand band = new EqBand ();
            band.enabled = createBool (boolValue (parameters, "IsOn/Manual", false));
            band.freq = createParameter (Unit.HERTZ, manual (parameters, "Freq", 1000), "Frequency");
            band.Q = createParameter (Unit.LINEAR, manual (parameters, "Q", 0.7071), "Q");
            band.gain = createParameter (Unit.DECIBEL, 0, "Gain");
            switch (mode)
            {
                case 0, 1 -> {
                    band.type = EqBandType.HIGH_PASS;
                    band.order = Integer.valueOf (mode == 0 ? 8 : 2);
                }
                case 6, 7 -> {
                    band.type = EqBandType.LOW_PASS;
                    band.order = Integer.valueOf (mode == 7 ? 8 : 2);
                }
                case 2 -> band.type = EqBandType.LOW_SHELF;
                case 4 -> band.type = EqBandType.NOTCH;
                case 5 -> band.type = EqBandType.HIGH_SHELF;
                default -> band.type = EqBandType.BELL;
            }
            if (band.type == EqBandType.BELL || band.type == EqBandType.LOW_SHELF || band.type == EqBandType.HIGH_SHELF)
                band.gain.value = Double.valueOf (manual (parameters, "Gain", 0) * scale);
            equalizer.bands.add (band);
        }

        return new Result (List.of (equalizer), "ReaEQ with all 8 bands (type, frequency, gain, Q, on/off). 48dB cuts use 4 bands, L/R and M/S modes are not converted.");
    }


    /**
     * EQ Three. It is a 3-band isolator, it is approximated with a low shelf, a bell and a high
     * shelf.
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertEq3 (final Element device)
    {
        final double freqLow = manual (device, "FreqLo", 250);
        final double freqHigh = manual (device, "FreqHi", 2500);

        final Equalizer equalizer = new Equalizer ();
        setNames (equalizer, "EQ Three");
        equalizer.bands.add (createBand (EqBandType.LOW_SHELF, freqLow, eq3Gain (device, "GainLo", "LowOn"), 0.7071));

        // The mid band covers the range between the 2 crossover frequencies
        final double octaves = Math.max (0.1, Math.log (freqHigh / freqLow) / Math.log (2));
        final double factor = Math.pow (2, octaves);
        final double q = Math.sqrt (factor) / (factor - 1);
        equalizer.bands.add (createBand (EqBandType.BELL, Math.sqrt (freqLow * freqHigh), eq3Gain (device, "GainMid", "MidOn"), q));
        equalizer.bands.add (createBand (EqBandType.HIGH_SHELF, freqHigh, eq3Gain (device, "GainHi", "HighOn"), 0.7071));

        return new Result (List.of (equalizer), "ReaEQ with low shelf, bell and high shelf (approximation of the isolator bands).");
    }


    private static double eq3Gain (final Element device, final String gainName, final String onName)
    {
        // A band which is off is killed
        if (!boolValue (device, onName + "/Manual", true))
            return -60;
        return linearToDb (manual (device, gainName, 1));
    }


    /**
     * Compressor.
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertCompressor (final Element device)
    {
        final Compressor compressor = new Compressor ();
        setNames (compressor, "Compressor");
        compressor.threshold = createParameter (Unit.DECIBEL, linearToDb (manual (device, "Threshold", 1)), "Threshold");
        compressor.ratio = createParameter (Unit.LINEAR, Math.min (100, manual (device, "Ratio", 4)), "Ratio");
        compressor.attack = createParameter (Unit.SECONDS, manual (device, "Attack", 1) / 1000.0, "Attack");
        compressor.release = createParameter (Unit.SECONDS, manual (device, "Release", 50) / 1000.0, "Release");
        compressor.outputGain = createParameter (Unit.DECIBEL, manual (device, "Gain", 0), "Output Gain");
        compressor.autoMakeup = createBool (boolValue (device, "GainCompensation/Manual", false));
        return new Result (List.of (compressor), "JSFX Major Tom compressor: threshold, ratio, output gain, auto make-up and soft knee. Attack/release are program dependent, dry/wet and side-chain are not converted.");
    }


    /**
     * Glue Compressor. Attack, release and ratio are selections.
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertGlueCompressor (final Element device)
    {
        final Compressor compressor = new Compressor ();
        setNames (compressor, "Glue Compressor");
        compressor.threshold = createParameter (Unit.DECIBEL, manual (device, "Threshold", 0), "Threshold");
        compressor.ratio = createParameter (Unit.LINEAR, select (GLUE_RATIO, (int) manual (device, "Ratio", 0), 2), "Ratio");
        compressor.attack = createParameter (Unit.SECONDS, select (GLUE_ATTACK_MS, (int) manual (device, "Attack", 3), 1) / 1000.0, "Attack");
        final int releaseIndex = (int) manual (device, "Release", 6);
        // The last value is 'Auto'
        if (releaseIndex >= 0 && releaseIndex < GLUE_RELEASE_S.length)
            compressor.release = createParameter (Unit.SECONDS, GLUE_RELEASE_S[releaseIndex], "Release");
        compressor.outputGain = createParameter (Unit.DECIBEL, manual (device, "Makeup", 0), "Makeup");
        compressor.autoMakeup = createBool (false);
        return new Result (List.of (compressor), "JSFX Major Tom compressor: threshold, ratio and make-up gain. Attack/release are program dependent, range, dry/wet and soft clip are not converted.");
    }


    /**
     * Gate.
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertGate (final Element device)
    {
        final NoiseGate gate = new NoiseGate ();
        setNames (gate, "Gate");
        gate.threshold = createParameter (Unit.DECIBEL, linearToDb (manual (device, "Threshold", MINIMUM_VOLUME)), "Threshold");
        gate.ratio = createParameter (Unit.LINEAR, 20, "Ratio");
        gate.attack = createParameter (Unit.SECONDS, manual (device, "Attack", 0.02) / 1000.0, "Attack");
        gate.release = createParameter (Unit.SECONDS, manual (device, "Release", 100) / 1000.0, "Release");
        gate.range = createParameter (Unit.DECIBEL, manual (device, "Gain", -75), "Range");
        return new Result (List.of (gate), "JSFX Downward Expander (ratio 20): threshold, attack, release (max. 100ms). Hold, return, floor and side-chain are not converted.");
    }


    /**
     * Limiter.
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertLimiter (final Element device)
    {
        final Limiter limiter = new Limiter ();
        setNames (limiter, "Limiter");
        limiter.threshold = createParameter (Unit.DECIBEL, manual (device, "Ceiling", -0.3), "Ceiling");
        limiter.inputGain = createParameter (Unit.DECIBEL, manual (device, "Gain", 0), "Gain");
        if (!boolValue (device, "AutoRelease/Manual", false))
            limiter.release = createParameter (Unit.SECONDS, manual (device, "Release", 300) / 1000.0, "Release");
        return new Result (List.of (limiter), "JSFX Event Horizon limiter: gain, ceiling and release (or auto release). Lookahead is not converted.");
    }


    /**
     * Utility.
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertUtility (final Element device)
    {
        // Live 11+ stores the gain as a linear value, older versions in dB
        final double gainDb = child (device, "Gain") != null ? linearToDb (manual (device, "Gain", 1)) : manual (device, "LegacyGain", 0);
        final double balance = manual (device, "Balance", 0);
        final List<Device> devices = new ArrayList<> ();
        devices.add (createJsfx ("utility/volume_pan", "Utility", clamp (gainDb, -60, 12), clamp (balance * 100, -100, 100), 0));

        final StringBuilder description = new StringBuilder ("JSFX Volume/Pan: gain and balance");
        final boolean mono = boolValue (device, "Mono/Manual", false);
        final double width = manual (device, "StereoWidth", 1);
        if (mono || Math.abs (width - 1) > 0.001)
        {
            final double widthDb = mono || width <= 0.01 ? -20 : clamp (linearToDb (width), -20, 20);
            devices.add (createJsfx ("sstillwell/stereowidth", "Utility Width", widthDb, 0, 0, 0, 0));
            description.append (" + JSFX Stereo Width: width");
        }
        description.append (". Phase invert, bass mono and mute are not converted.");
        return new Result (devices, description.toString ());
    }


    /**
     * Delay (Live 10 and later). Only the left delay time is used.
     *
     * @param device The device element
     * @param tempo The tempo
     * @return The result
     */
    private static Result convertDelay (final Element device, final double tempo)
    {
        final double timeMs;
        if (boolValue (device, "DelayLine_SyncL/Manual", false))
            timeMs = sixteenthsToMs ((int) manual (device, "DelayLine_SyncedSixteenthL", 3), tempo);
        else
            timeMs = manual (device, "DelayLine_TimeL", 0.25) * 1000.0;
        return createDelay (timeMs, manual (device, "Feedback", 0.5), manual (device, "DryWet", 0.5), "Delay");
    }


    /**
     * Simple Delay (legacy). Only the left delay time is used.
     *
     * @param device The device element
     * @param tempo The tempo
     * @return The result
     */
    private static Result convertSimpleDelay (final Element device, final double tempo)
    {
        final double timeMs;
        if (boolValue (device, "SyncModeLeft/Manual", true))
            timeMs = sixteenthsToMs ((int) manual (device, "BeatDelayEnumL", 3), tempo);
        else
            timeMs = manual (device, "MsDelayLeft", 250);
        return createDelay (timeMs, manual (device, "Feedback", 0.5), manual (device, "DryWet", 0.5), "Simple Delay");
    }


    private static Result createDelay (final double timeMs, final double feedback, final double dryWet, final String name)
    {
        final Device delay = createJsfx ("delay/delay", name, clamp (timeMs, 0, 4000), clamp (linearToDb (feedback), -120, 6), 0, clamp (linearToDb (dryWet), -120, 6), clamp (linearToDb (1 - dryWet), -120, 6), 0);
        return new Result (List.of (delay), "JSFX Delay: time (left channel, synchronized times are converted with the song tempo), feedback, dry/wet. Ping-pong, filter and modulation are not converted.");
    }


    /**
     * Chorus (legacy).
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertChorus (final Element device)
    {
        final double dryWet = manual (device, "DryWet", 0.5);
        final Device chorus = createJsfx ("sstillwell/chorus_stereo", "Chorus", clamp (manual (device, "DelayTime1", 15), 1, 500), 2, clamp (manual (device, "ModFreq", 0.5), 0.01, 16), 0.7, clamp (linearToDb (dryWet), -100, 12), clamp (linearToDb (1 - dryWet), -100, 12), 0, 0.25);
        return new Result (List.of (chorus), "JSFX Chorus (Stereo): delay time, rate, dry/wet. Modulation amount, feedback and high-pass are not converted.");
    }


    /**
     * Saturator. This is only a rough approximation.
     *
     * @param device The device element
     * @return The result
     */
    private static Result convertSaturator (final Element device)
    {
        final List<Device> devices = new ArrayList<> ();
        final double drive = manual (device, "PreDrive", 0);
        devices.add (createJsfx ("loser/Saturation", "Saturator", clamp (drive / 36.0 * 100.0, 0, 100)));
        final double output = manual (device, "PostDrive", 0);
        if (Math.abs (output) > 0.01)
            devices.add (createJsfx ("utility/volume_pan", "Saturator Output", clamp (output, -60, 12), 0, 0));
        return new Result (devices, "JSFX Saturation (amount from the drive) + output gain. Rough approximation: the curve type, color and dry/wet are not converted.");
    }


    private static double sixteenthsToMs (final int index, final double tempo)
    {
        final int sixteenths = SIXTEENTHS[Math.max (0, Math.min (SIXTEENTHS.length - 1, index))];
        return sixteenths * 15000.0 / tempo;
    }


    private static double select (final double [] values, final int index, final double defaultValue)
    {
        return index >= 0 && index < values.length ? values[index] : defaultValue;
    }


    /**
     * Create a generic JSFX device.
     *
     * @param path The path of the JSFX
     * @param name The name of the device
     * @param sliderValues The values of the sliders starting with slider 1
     * @return The device
     */
    private static BuiltinDevice createJsfx (final String path, final String name, final double... sliderValues)
    {
        final BuiltinDevice device = new BuiltinDevice ();
        device.deviceID = ReaperBuiltinDevices.JSFX_DEVICE_PREFIX + path;
        setNames (device, name);
        for (int i = 0; i < sliderValues.length; i++)
        {
            final RealParameter parameter = createParameter (Unit.LINEAR, sliderValues[i], "Slider " + (i + 1));
            parameter.parameterID = Integer.valueOf (i + 1);
            device.automatedParameters.add (parameter);
        }
        return device;
    }


    private static EqBand createBand (final EqBandType type, final double frequency, final double gain, final double q)
    {
        final EqBand band = new EqBand ();
        band.type = type;
        band.enabled = createBool (true);
        band.freq = createParameter (Unit.HERTZ, frequency, "Frequency");
        band.gain = createParameter (Unit.DECIBEL, gain, "Gain");
        band.Q = createParameter (Unit.LINEAR, q, "Q");
        return band;
    }


    private static void setNames (final Device device, final String name)
    {
        device.name = name;
        device.deviceName = name;
        device.deviceRole = DeviceRole.AUDIO_FX;
    }


    private static RealParameter createParameter (final Unit unit, final double value, final String name)
    {
        final RealParameter parameter = Utility.createRealParameter (unit, value, value, value);
        parameter.min = null;
        parameter.max = null;
        parameter.name = name;
        return parameter;
    }


    private static BoolParameter createBool (final boolean value)
    {
        final BoolParameter parameter = new BoolParameter ();
        parameter.value = Boolean.valueOf (value);
        return parameter;
    }


    /**
     * Get the 'Manual' value of a parameter of a device.
     *
     * @param device The device element
     * @param parameterName The name of the parameter element
     * @param defaultValue The value if not present
     * @return The value
     */
    private static double manual (final Element device, final String parameterName, final double defaultValue)
    {
        return doubleValue (device, parameterName + "/Manual", defaultValue);
    }


    private static double linearToDb (final double value)
    {
        return value <= MINIMUM_VOLUME ? -120 : 20 * Math.log10 (value);
    }


    private static double clamp (final double value, final double min, final double max)
    {
        return Math.max (min, Math.min (max, value));
    }
}
