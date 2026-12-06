// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2021-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.projectconverter.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.ParseException;
import java.util.Map;

import com.bitwig.dawproject.DawProject;

import de.mossgrabers.projectconverter.INotifier;
import javafx.concurrent.Task;


/**
 * The task to run the actual conversion process.
 *
 * @author Jürgen Moßgraber
 */
public class ConversionTask extends Task<Void>
{
    private final File               sourceFile;
    private final ISourceFormat      sourceFormat;
    private final IDestinationFormat destinationFormat;
    private final INotifier          notifier;
    private final File               outputPath;


    /**
     * Constructor.
     *
     * @param sourceFile The source file to convert
     * @param outputPath The output path in which to write the destination file
     * @param sourceFormat The format of the source file
     * @param destinationFormat The destination format
     * @param notifier Where to log to
     */
    public ConversionTask (final File sourceFile, final File outputPath, final ISourceFormat sourceFormat, final IDestinationFormat destinationFormat, final INotifier notifier)
    {
        this.sourceFile = sourceFile;
        this.outputPath = outputPath;
        this.sourceFormat = sourceFormat;
        this.destinationFormat = destinationFormat;
        this.notifier = notifier;
    }


    /** {@inheritDoc} */
    @Override
    protected Void call ()
    {
        // Parse the project file
        this.notifier.log ("IDS_NOTIFY_PARSING_FILE", this.sourceFile.getAbsolutePath ());

        try (final DawProjectContainer dawProject = this.sourceFormat.read (this.sourceFile);)
        {
            if (dawProject == null || this.waitForDelivery ())
                return null;

            this.validateProject (dawProject);

            if (this.waitForDelivery ())
                return null;

            // Write output file(s)
            this.notifier.log ("IDS_NOTIFY_WRITING_FILE", this.outputPath.getAbsolutePath ());

            if (!this.writeProject (dawProject))
                return null;
        }
        catch (final IOException | ParseException ex)
        {
            this.notifier.logError ("IDS_NOTIFY_COULD_NOT_READ", ex);
            return null;
        }
        catch (final Exception ex)
        {
            this.notifier.logError (ex);
        }

        final boolean cancelled = this.isCancelled ();
        this.notifier.log (cancelled ? "IDS_NOTIFY_CANCELED" : "IDS_NOTIFY_CONVERSION_FINISHED");
        return null;
    }


    private boolean writeProject (final DawProjectContainer dawProject)
    {
        try
        {
            this.destinationFormat.write (dawProject, this.outputPath);
            this.writeTextFiles (dawProject);
            return true;
        }
        catch (final IOException ex)
        {
            this.notifier.logError ("IDS_NOTIFY_COULD_NOT_WRITE_FILE", ex);
            return false;
        }
    }


    /**
     * Write the additional text files (e.g. reports) of the source format. They are placed in the
     * project folder if the destination format created one, otherwise into the output folder.
     *
     * @param dawProject The project
     * @throws IOException Could not write a file
     */
    private void writeTextFiles (final DawProjectContainer dawProject) throws IOException
    {
        final Map<String, String> textFiles = dawProject.getTextFiles ();
        if (textFiles.isEmpty ())
            return;

        final File projectFolder = new File (this.outputPath, dawProject.getName ());
        final File folder = projectFolder.isDirectory () ? projectFolder : this.outputPath;
        for (final Map.Entry<String, String> entry: textFiles.entrySet ())
        {
            final File file = new File (folder, entry.getKey ());
            this.notifier.log ("IDS_NOTIFY_WRITING_FILE", file.getAbsolutePath ());
            Files.writeString (file.toPath (), entry.getValue (), StandardCharsets.UTF_8);
        }
    }


    private void validateProject (final DawProjectContainer dawProject)
    {
        try
        {
            this.notifier.log ("IDS_NOTIFY_VALIDATING_FILE");
            DawProject.validate (dawProject.getProject ());
        }
        catch (final IOException ex)
        {
            this.notifier.logError ("IDS_NOTIFY_COULD_NOT_VALIDATE_PROJECT", ex);
        }
    }


    /**
     * Wait a bit.
     *
     * @return The thread was cancelled if true
     */
    protected boolean waitForDelivery ()
    {
        try
        {
            Thread.sleep (10);
        }
        catch (final InterruptedException _)
        {
            if (this.isCancelled ())
                return true;
            Thread.currentThread ().interrupt ();
        }
        return false;
    }
}
