package com.shiftmanager.shiftswap;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public final class SwapDtos {
    private SwapDtos() {}

    public record SwapRequest(@NotNull Long requesterShiftId, @NotNull Long targetShiftId, @Size(max = 500) String message) {}

    public record ManagerDecision(@Size(max = 500) String comment) {}

    /** Turno tal como estaba al pedir el intercambio (con su titular original). */
    public record SwapShift(Long id, Long scheduleId, String branchName, LocalDate workDate, LocalTime startTime,
                            LocalTime endTime, boolean overnight, boolean dayOff, String shiftTypeName, String shiftTypeColor,
                            LocalTime breakStart, LocalTime breakEnd) {}

    public record SwapResponse(Long id, String status, Long requesterId, String requesterName, Long targetId, String targetName,
                               SwapShift requesterShift, SwapShift targetShift, String message, Instant createdAt,
                               Instant peerRespondedAt, Instant managerRespondedAt, String managerName, String managerComment,
                               boolean canAccept, boolean canCancel, boolean canDecide) {}
}
