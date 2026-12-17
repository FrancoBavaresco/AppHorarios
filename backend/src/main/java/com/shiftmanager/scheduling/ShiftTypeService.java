package com.shiftmanager.scheduling;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.scheduling.SchedulingDtos.ShiftTypeRequest;
import com.shiftmanager.scheduling.SchedulingDtos.ShiftTypeResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@Service
public class ShiftTypeService {
    private final ShiftTypeRepository repo;
    private final AuditService audit;

    public ShiftTypeService(ShiftTypeRepository repo, AuditService audit) {
        this.repo = repo;
        this.audit = audit;
    }

    /** Tipos iniciales de una empresa nueva (mismos que la migración V3). */
    @Transactional
    public void createDefaults(Long companyId) {
        repo.save(new ShiftType(companyId, "Mañana", "#f59e0b", LocalTime.of(6, 0), LocalTime.of(14, 0), false));
        repo.save(new ShiftType(companyId, "Tarde", "#3b82f6", LocalTime.of(14, 0), LocalTime.of(22, 0), false));
        repo.save(new ShiftType(companyId, "Noche", "#6366f1", LocalTime.of(22, 0), LocalTime.of(6, 0), false));
        repo.save(new ShiftType(companyId, "Cortado", "#14b8a6", LocalTime.of(9, 0), LocalTime.of(21, 0), LocalTime.of(13, 0), LocalTime.of(17, 0)));
        repo.save(new ShiftType(companyId, "Franco", "#94a3b8", null, null, true));
    }

    @Transactional(readOnly = true)
    public List<ShiftType> list(Long companyId) {
        return repo.findByCompanyIdOrderByDayOffAscDefaultStartAscNameAsc(companyId);
    }

    @Transactional
    public ShiftTypeResponse create(CurrentUser cu, ShiftTypeRequest req) {
        validate(req);
        if (repo.existsByCompanyIdAndNameIgnoreCase(cu.companyId(), req.name().trim())) {
            throw new ConflictException("Ya existe un tipo de turno con ese nombre.");
        }
        ShiftType t = new ShiftType(cu.companyId(), req.name(), req.color(), req.defaultStart(), req.defaultEnd(), req.dayOff());
        t.update(req.name(), req.color(), req.defaultStart(), req.defaultEnd(), req.defaultBreakStart(), req.defaultBreakEnd(), req.dayOff());
        t = repo.save(t);
        audit.record(cu.companyId(), cu.userId(), "SHIFT_TYPE_CREATED", "ShiftType", t.getId(), Map.of("name", t.getName()));
        return ShiftTypeResponse.from(t);
    }

    @Transactional
    public ShiftTypeResponse update(CurrentUser cu, Long id, ShiftTypeRequest req) {
        validate(req);
        ShiftType t = find(cu.companyId(), id);
        if (repo.existsByCompanyIdAndNameIgnoreCaseAndIdNot(cu.companyId(), req.name().trim(), id)) {
            throw new ConflictException("Ya existe un tipo de turno con ese nombre.");
        }
        // Cambiar un tipo no altera los turnos ya asignados: sus horarios quedan como estaban.
        t.update(req.name(), req.color(), req.defaultStart(), req.defaultEnd(), req.defaultBreakStart(), req.defaultBreakEnd(), req.dayOff());
        if (req.active() != null) t.setActive(req.active());
        audit.record(cu.companyId(), cu.userId(), "SHIFT_TYPE_UPDATED", "ShiftType", id,
                Map.of("name", t.getName(), "active", t.isActive()));
        return ShiftTypeResponse.from(t);
    }

    ShiftType find(Long companyId, Long id) {
        return repo.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new NotFoundException("Tipo de turno no encontrado"));
    }

    private static void validate(ShiftTypeRequest req) {
        if (!req.dayOff() && (req.defaultStart() == null) != (req.defaultEnd() == null)) {
            throw new ConflictException("Indicá hora de inicio y de fin, o ninguna.");
        }
        if (!req.dayOff() && req.defaultStart() != null && req.defaultStart().equals(req.defaultEnd())) {
            throw new ConflictException("La hora de inicio y la de fin no pueden ser iguales.");
        }
        if (req.dayOff() || (req.defaultBreakStart() == null && req.defaultBreakEnd() == null)) return;
        if (req.defaultStart() == null || req.defaultBreakStart() == null || req.defaultBreakEnd() == null) {
            throw new ConflictException("Un tipo cortado necesita las cuatro horas: entrada y salida de cada tramo.");
        }
        SplitTimes.order(req.defaultStart(), req.defaultBreakStart(), req.defaultBreakEnd(), req.defaultEnd());
    }
}
