package gg.projects.mobile.content;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * PHONE-059: a file on this phone could not be written, moved or deleted. Never the connection's
 * failure, whatever wraps it ({@link gg.projects.mobile.join.FailureKind}): trying again with better
 * internet would not help, and no installed set starts in its place.
 */
public final class LocalFileException extends IOException {
    public LocalFileException(String message) {
        super(message);
    }

    public LocalFileException(String message, Throwable cause) {
        super(message, cause);
    }

    /** {@code failure} as one of these (itself when it already is). */
    static LocalFileException of(File file, IOException failure) {
        return failure instanceof LocalFileException ? (LocalFileException) failure
                : new LocalFileException("cannot write " + file + ": " + failure.getMessage(), failure);
    }

    /** {@code file} opened for writing, its failures told apart from those of the line that fills it. */
    static OutputStream open(final File file) throws LocalFileException {
        final FileOutputStream out;
        try {
            out = new FileOutputStream(file);
        } catch (IOException e) {
            throw of(file, e);
        }
        return new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                write(new byte[]{(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] bytes, int offset, int length) throws IOException {
                try {
                    out.write(bytes, offset, length);
                } catch (IOException e) {
                    throw of(file, e);
                }
            }

            @Override
            public void close() throws IOException {
                try {
                    out.close();
                } catch (IOException e) {
                    throw of(file, e);
                }
            }
        };
    }
}
