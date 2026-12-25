package com.shiftmanager.statistics;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;

/**
 * Horas por mes sumadas en la base: la tendencia de seis meses no necesita traer cada turno.
 * Mismas reglas que {@code Shift.duration()} y {@code LocalRange.hours}: cada franja se redondea a 0,1 h, sin la pausa
 * del cortado; un fichaje abierto suma 0.
 */
@Component
class MonthlyHours {
    record Totals(double scheduled, double worked, double overtime) {
        static final Totals ZERO = new Totals(0, 0, 0);
    }

    private static final String SQL = """
            select kind, cast(extract(year from work_date) as int) as y, cast(extract(month from work_date) as int) as m,
                   sum(round(floor(extract(epoch from worked_time) / 60) / 6.0) / 10.0) as hours
            from (
                select 'S' as kind, s.work_date,
                       (s.ends_at - s.starts_at) - coalesce(s.break_ends_at - s.break_starts_at, interval '0') as worked_time
                from shifts s join schedules sc on sc.id = s.schedule_id
                where s.company_id = :company and sc.status = 'PUBLISHED' and s.status <> 'CANCELLED' and not s.is_day_off
                  and s.membership_id is not null and s.work_date between :from and :to
                  and (cast(:branch as bigint) is null or sc.branch_id = :branch)
                  and (cast(:member as bigint) is null or s.membership_id = :member)
                union all
                select 'W', w.work_date, w.ends_at - w.starts_at from work_records w
                where w.company_id = :company and w.ends_at is not null and w.work_date between :from and :to
                  and (cast(:branch as bigint) is null or w.branch_id = :branch)
                  and (cast(:member as bigint) is null or w.membership_id = :member)
                union all
                select 'O', o.work_date, o.ends_at - o.starts_at from overtime_entries o
                where o.company_id = :company and o.status = 'APPROVED' and o.work_date between :from and :to
                  and (cast(:branch as bigint) is null or o.branch_id = :branch)
                  and (cast(:member as bigint) is null or o.membership_id = :member)
            ) x
            group by kind, y, m
            """;

    private final JdbcClient db;

    MonthlyHours(JdbcClient db) {
        this.db = db;
    }

    /** Totales de los meses con datos, de la empresa, de una sucursal o de una persona. */
    Map<YearMonth, Totals> between(Long companyId, LocalDate from, LocalDate to, Long branchId, Long membershipId) {
        Map<YearMonth, Totals> out = new HashMap<>();
        db.sql(SQL).param("company", companyId).param("from", from).param("to", to)
                .param("branch", branchId, java.sql.Types.BIGINT).param("member", membershipId, java.sql.Types.BIGINT)
                .query(rs -> {
                    double h = rs.getDouble("hours");
                    Totals add = switch (rs.getString("kind")) {
                        case "S" -> new Totals(h, 0, 0);
                        case "W" -> new Totals(0, h, 0);
                        default -> new Totals(0, 0, h);
                    };
                    out.merge(YearMonth.of(rs.getInt("y"), rs.getInt("m")), add, (a, b) ->
                            new Totals(a.scheduled() + b.scheduled(), a.worked() + b.worked(), a.overtime() + b.overtime()));
                });
        return out;
    }
}
