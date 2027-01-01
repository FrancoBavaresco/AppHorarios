package com.shiftmanager.common.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/** Respuestas de error uniformes en formato RFC 9457 (ProblemDetail). */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail invalid(InvalidRequestException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /** Fechas o períodos inexistentes (p. ej. mes 13). */
    @ExceptionHandler(java.time.DateTimeException.class)
    ProblemDetail invalidDate(java.time.DateTimeException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Fecha o período inválido.");
    }

    @ExceptionHandler(org.springframework.orm.ObjectOptimisticLockingFailureException.class)
    ProblemDetail staleData(RuntimeException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Otra persona modificó estos datos. Recargá e intentá de nuevo.");
    }

    /** Dos envíos a la vez: el segundo choca con una restricción única o con un bloqueo de la base. */
    @ExceptionHandler({org.springframework.dao.DataIntegrityViolationException.class, org.springframework.dao.PessimisticLockingFailureException.class})
    ProblemDetail simultaneous(RuntimeException ex) {
        // Clase 22 de SQL: el dato no entra en la columna (p. ej. una fecha del año 999999999), no es un choque
        if (org.springframework.core.NestedExceptionUtils.getMostSpecificCause(ex) instanceof java.sql.SQLException sql
                && sql.getSQLState() != null && sql.getSQLState().startsWith("22")) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Hay una fecha o un número fuera de rango.");
        }
        log.warn("Conflicto en la base de datos: {}", ex.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Estos datos chocan con otros que se guardaron recién. Recargá e intentá de nuevo.");
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        if (ex.code() != null) pd.setProperty("code", ex.code());
        return pd;
    }

    @ExceptionHandler({ForbiddenException.class, AccessDeniedException.class})
    ProblemDetail forbidden(RuntimeException ex) {
        // Los mensajes propios (p. ej. «solicitud esperando aprobación») se muestran; los de Spring Security no.
        String detail = ex instanceof ForbiddenException && ex.getMessage() != null
                ? ex.getMessage() : "No tiene permisos para realizar esta operación.";
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, detail);
    }

    @ExceptionHandler(TooManyAttemptsException.class)
    org.springframework.http.ResponseEntity<ProblemDetail> tooMany(TooManyAttemptsException ex) {
        return org.springframework.http.ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(org.springframework.http.HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()))
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage()));
    }

    /** 428: el front muestra el paso de contraseña ({@code passwordStep}) y reintenta con ella. */
    @ExceptionHandler(PasswordNeededException.class)
    ProblemDetail passwordNeeded(PasswordNeededException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.PRECONDITION_REQUIRED, ex.getMessage());
        pd.setProperty("passwordStep", ex.step());
        pd.setProperty("email", ex.email());
        return pd;
    }

    @ExceptionHandler(BadCredentialsException.class)
    ProblemDetail badCredentials(BadCredentialsException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ProblemDetail unreadable(RuntimeException ex) {
        if (ex.getCause() instanceof tools.jackson.databind.exc.InvalidFormatException bad && bad.getTargetType() == java.time.LocalDate.class) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Fecha inválida: revisá el día, el mes y el año.");
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "El cuerpo de la solicitud no tiene un formato válido.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Datos inválidos.");
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(fe -> errors.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
        pd.setProperty("errors", errors);
        return pd;
    }
}
