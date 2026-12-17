package com.shiftmanager.common.error;

/** Datos coherentes en formato pero inválidos para la regla de negocio (HTTP 400). */
public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException(String message) { super(message); }
}
