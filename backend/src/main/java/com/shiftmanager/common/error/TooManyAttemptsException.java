package com.shiftmanager.common.error;

/** Demasiados intentos fallidos de ingreso: se responde 429 con Retry-After. */
public class TooManyAttemptsException extends RuntimeException {
    private final long retryAfterSeconds;

    public TooManyAttemptsException(long retryAfterSeconds) {
        super("Demasiados intentos fallidos. Probá de nuevo en " + Math.max(1, (retryAfterSeconds + 59) / 60) + " min.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public TooManyAttemptsException(String message, long retryAfterSeconds) {
        super(message);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
