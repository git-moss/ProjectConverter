// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2021-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.projectconverter.format;

/**
 * Utility functions for converting values.
 *
 * @author Jürgen Moßgraber
 */
public class Conversions
{
    private static final int PITCH_BEND_CENTER = 8192;


    /**
     * Private constructor since this is a utility class.
     */
    private Conversions ()
    {
        // Intentionally empty
    }


    /**
     * Converts a dB value to linear value.
     *
     * @param valueDb The dB value to convert
     * @param maxLevelDB The maximum possible dB value
     * @return The linear value
     */
    public static double dBToValue (final double valueDb, final double maxLevelDB)
    {
        final double dbValue = 20 * Math.log10 (valueDb) + maxLevelDB;
        return dbToLinear (dbValue);
    }


    private static double dbToLinear (final double dbValue)
    {
        if (dbValue <= -150)
            return 0.0000000298023223876953125;
        return Math.exp (dbValue / 8.6858896380650365530225783783321);
    }


    /**
     * Converts a linear value to a dB value.
     *
     * @param linearValue The linear value to convert
     * @param maxLevelDB The maximum possible dB value
     * @return The dB value
     */
    public static double valueToDb (final double linearValue, final double maxLevelDB)
    {
        final double dBValue = linearToDb (linearValue);
        return Math.pow (10, (dBValue - maxLevelDB) / 20.0);
    }


    private static double linearToDb (final double linearValue)
    {
        if (linearValue < 0.0000000298023223876953125)
            return -150;
        return Math.max (-150.0, Math.log (linearValue) * 8.6858896380650365530225783783321);
    }


    /**
     * Converts a value of a Reaper panorama envelope to a normalized value. Note that the envelope
     * is inverted compared to the panorama of the track!
     *
     * @param envelopeValue The value in the range of [-1..1], 1 is left
     * @return The value in the range of [0..1], 0 is left
     */
    public static double panEnvelopeToNormalized (final double envelopeValue)
    {
        return (1.0 - envelopeValue) / 2.0;
    }


    /**
     * Converts a normalized value to a value of a Reaper panorama envelope. Note that the envelope
     * is inverted compared to the panorama of the track!
     *
     * @param normalizedValue The value in the range of [0..1], 0 is left
     * @return The value in the range of [-1..1], 1 is left
     */
    public static double normalizedToPanEnvelope (final double normalizedValue)
    {
        return 1.0 - normalizedValue * 2.0;
    }


    /**
     * Convert a MIDI pitch bend value to a normalized value. There is one more value below the
     * center than above. Therefore, both halves are converted separately to get exactly 0.5 for the
     * center.
     *
     * @param pitchBend The pitch bend in the range of [0..16383], the center is 8192
     * @return The value in the range of [0..1], the center is 0.5
     */
    public static double pitchBendToNormalized (final int pitchBend)
    {
        final int offset = pitchBend - PITCH_BEND_CENTER;
        return 0.5 + offset / (2.0 * (offset > 0 ? PITCH_BEND_CENTER - 1 : PITCH_BEND_CENTER));
    }


    /**
     * Convert a normalized value to a MIDI pitch bend value.
     *
     * @param normalizedValue The value in the range of [0..1], the center is 0.5
     * @return The not rounded pitch bend in the range of [0..16383], the center is 8192
     */
    public static double normalizedToPitchBend (final double normalizedValue)
    {
        final double offset = normalizedValue - 0.5;
        return PITCH_BEND_CENTER + offset * 2.0 * (offset > 0 ? PITCH_BEND_CENTER - 1 : PITCH_BEND_CENTER);
    }
}
