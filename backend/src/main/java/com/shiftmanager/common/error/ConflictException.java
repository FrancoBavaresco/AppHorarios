package com.shiftmanager.common.error;

public class ConflictException extends RuntimeException {
    private final String code;

    public ConflictException(String message) { this(message, null); }

    /** {@code code}: para que la pantalla ofrezca cómo seguir en lugar de solo mostrar el error. */
    public ConflictException(String message, String code) {
        super(message);
        this.code = code;
    }

    public String code() { return code; }
}
