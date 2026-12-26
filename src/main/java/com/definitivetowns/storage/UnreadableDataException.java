package com.definitivetowns.storage;

import java.io.File;

/** A data file and its backup can't be read. Going on with empty data would overwrite it, so the caller must stop. */
public final class UnreadableDataException extends RuntimeException {
    UnreadableDataException(File file, Throwable cause) {
        super("Neither " + file.getPath() + " nor its backup can be read: " + cause.getMessage(), cause);
    }
}
