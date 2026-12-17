package com.shiftmanager.scheduling;

/** Un turno publicado se modificó o se quitó: los intercambios pendientes que lo involucran dejan de valer. */
public record ShiftChangedEvent(Long companyId, Long shiftId, String reason) {}
