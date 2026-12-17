package com.shiftmanager.branch;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class BranchDtos {
    private BranchDtos() {}

    public record BranchRequest(@NotBlank @Size(max = 100) String name, @Size(max = 255) String address) {}

    public record BranchResponse(Long id, String name, String address, boolean active, long employees) {}

    public record TransferRequest(@NotNull Long branchId, @NotNull LocalDate startDate) {}

    public record AssignmentResponse(Long branchId, String branchName, LocalDate startDate, LocalDate endDate) {
        public static AssignmentResponse from(BranchAssignment a) {
            return new AssignmentResponse(a.getBranch().getId(), a.getBranch().getName(), a.getStartDate(), a.getEndDate());
        }
    }
}
