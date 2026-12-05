package dev.zawarudo.holo.core.command;

import java.util.concurrent.TimeUnit;

/**
 * How long a response stays before it deletes itself.
 * A lasting response has no lifetime: send it without one.
 */
public enum ResponseLifetime {

    /** Confirms an action or reports an error. */
    ACKNOWLEDGEMENT(30, TimeUnit.SECONDS),

    /** Shows a short-lived state, such as the current track. */
    STATUS(1, TimeUnit.MINUTES),

    /** Carries a lot of information, or changes with each invoke, such as a random image. */
    LONG(5, TimeUnit.MINUTES);

    private final long duration;
    private final TimeUnit unit;

    ResponseLifetime(long duration, TimeUnit unit) {
        this.duration = duration;
        this.unit = unit;
    }

    public long duration() {
        return duration;
    }

    public TimeUnit unit() {
        return unit;
    }
}
