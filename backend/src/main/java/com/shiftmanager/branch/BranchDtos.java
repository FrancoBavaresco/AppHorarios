package com.shiftmanager.branch;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class BranchDtos {
    private BranchDtos() {}

    /** minStaff: personas que tienen que estar a la vez (null = dejar como está; 2 al crear). */
    public record BranchRequest(@NotBlank @Size(max = 100) String name, @Size(max = 255) String address,
                                @Min(1) @Max(50) Integer minStaff) {}

    public record BranchResponse(Long id, String name, String address, boolean active, long employees, int minStaff) {}

    public record TransferRequest(@NotNull Long branchId, @NotNull LocalDate startDate) {}

    public record AssignmentResponse(Long branchId, String branchName, LocalDate startDate, LocalDate endDate) {
        public static AssignmentResponse from(BranchAssignment a) {
            return new AssignmentResponse(a.getBranch().getId(), a.getBranch().getName(), a.getStartDate(), a.getEndDate());
        }
    }
}
