package com.shiftmanager.common.error;

/**
 * Google ya identificó a la persona, pero falta su contraseña: CREATE = la cuenta todavía no tiene y hay que elegir una;
 * CONFIRM = la cuenta ya tiene y hay que escribirla para vincular Google.
 */
public class PasswordNeededException extends RuntimeException {
    public enum Step { CREATE, CONFIRM }

    private final Step step;
    private final String email;

    public PasswordNeededException(Step step, String email) {
        super(step == Step.CREATE ? "Elegí una contraseña para tu cuenta." : "Escribí la contraseña de tu cuenta para vincular Google.");
        this.step = step;
        this.email = email;
    }

    public Step step() { return step; }
    public String email() { return email; }
}
