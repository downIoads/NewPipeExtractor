package org.schabi.newpipe.extractor.exceptions;

/** YouTube listed formats but none of the player responses supplied individual stream URLs. */
public final class YoutubeMissingStreamUrlsException extends ExtractionException {
    public YoutubeMissingStreamUrlsException() {
        super("YouTube listed formats without playback URLs");
    }
}
