package com.shiftmanager.branch;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public final class BranchDtos {
    private BranchDtos() {}

    /** minStaff: personas que tienen que estar a la vez (null = dejar como está; 2 al crear). */
    public record BranchRequest(@NotBlank @Size(max = 100) String name, @Size(max = 255) String address,
                                @Min(1) @Max(50) Integer minStaff) {}

    public record BranchResponse(Long id, String name, String address, boolean active, long employees, int minStaff,
                                 OpeningPlan openingHours,
                                 /** Temporadas y festivos de la empresa que rigen en esta sucursal. */
                                 List<OpeningPlan.Season> specialSeasons) {
        static BranchResponse from(Branch b, long employees) {
            return new BranchResponse(b.getId(), b.getName(), b.getAddress(), b.isActive(), employees, b.getMinStaff(), b.getOpeningHours(), b.getSpecialSeasons());
        }
    }

    /** branchIds null = todas las sucursales (también las que se creen después). */
    public record SpecialHoursRequest(@NotBlank @Size(max = 60) String name, @NotNull SpecialHours.Kind kind,
                                      @NotEmpty @Size(max = 15) List<SpecialHours.@NotNull @Valid Dates> dates,
                                      @NotNull @Size(min = 7, max = 7) List<OpeningPlan.@Valid Hours> week,
                                      @Size(min = 1, max = 200) List<@NotNull Long> branchIds,
                                      @Min(2000) @Max(2100) Integer year) {}

    public record SpecialHoursResponse(Long id, String name, SpecialHours.Kind kind, List<SpecialHours.Dates> dates,
                                       List<OpeningPlan.Hours> week, List<Long> branchIds, Integer year) {
        static SpecialHoursResponse from(SpecialHours x) {
            return new SpecialHoursResponse(x.getId(), x.getName(), x.getKind(), x.getDates(), x.getWeek(), x.getBranchIds(), x.getYear());
        }
    }

    /** plan null = quitar el horario (los turnos dejan de tener límite). */
    public record OpeningHoursRequest(@NotEmpty @Size(max = 200) List<@NotNull Long> branchIds, @Valid OpeningPlan plan) {}

    /** branchIds (opcional): sucursales que toman este horario en el mismo guardado. */
    public record OpeningTemplateRequest(@NotBlank @Size(max = 80) String name, @NotNull @Valid OpeningPlan plan,
                                         @Size(max = 200) List<@NotNull Long> branchIds) {}

    public record OpeningTemplateResponse(Long id, String name, OpeningPlan plan, String summary) {
        static OpeningTemplateResponse from(OpeningTemplate t) {
            return new OpeningTemplateResponse(t.getId(), t.getName(), t.getPlan(), t.getPlan().summary());
        }
    }

    public record TransferRequest(@NotNull Long branchId, @NotNull LocalDate startDate) {}

    public record AssignmentResponse(Long branchId, String branchName, LocalDate startDate, LocalDate endDate) {
        public static AssignmentResponse from(BranchAssignment a) {
            return new AssignmentResponse(a.getBranch().getId(), a.getBranch().getName(), a.getStartDate(), a.getEndDate());
        }
    }
}
