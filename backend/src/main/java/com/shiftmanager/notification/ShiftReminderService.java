package com.shiftmanager.notification;

import com.shiftmanager.scheduling.ScheduleRepository;
import com.shiftmanager.scheduling.SchedulingSupport;
import com.shiftmanager.scheduling.Shift;
import com.shiftmanager.scheduling.ShiftRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Recordatorio de turno: unas horas antes de que empiece un turno publicado se avisa a la persona (notificación de la
 * app y, si corresponde, correo). Cada turno se recuerda una vez; si cambia, se vuelve a recordar.
 */
@Service
public class ShiftReminderService {
    private static final Locale ES = Locale.of("es");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final ShiftRepository shifts;
    private final ScheduleRepository schedules;
    private final SchedulingSupport support;
    private final NotificationService notifications;
    private final NotificationProperties props;

    public ShiftReminderService(ShiftRepository shifts, ScheduleRepository schedules, SchedulingSupport support,
                                NotificationService notifications, NotificationProperties props) {
        this.shifts = shifts;
        this.schedules = schedules;
        this.support = support;
        this.notifications = notifications;
        this.props = props;
    }

    /** Avisa los turnos que empiezan entre ahora y dentro de reminderLeadHours. Devuelve cuántos avisó. */
    @Transactional
    public int sendDue(Instant now) {
        if (props.reminderLeadHours() <= 0) return 0;
        List<Shift> due = shifts.findDueForReminder(now, now.plus(Duration.ofHours(props.reminderLeadHours())));
        Map<Long, String> branchOf = new HashMap<>();
        schedules.findAllById(due.stream().map(Shift::getScheduleId).distinct().toList())
                .forEach(sc -> branchOf.put(sc.getId(), sc.getBranch().getName()));
        for (Shift s : due) {
            ZoneId zone = support.zone(s.getCompanyId());
            ZonedDateTime st = s.getStartsAt().atZone(zone), en = s.getEndsAt().atZone(zone);
            LocalDate today = LocalDate.ofInstant(now, zone);
            String when = st.toLocalDate().equals(today) ? "hoy"
                    : st.toLocalDate().equals(today.plusDays(1)) ? "mañana"
                    : "el " + st.getDayOfWeek().getDisplayName(TextStyle.FULL, ES) + " " + st.getDayOfMonth();
            String body = "Empieza " + when + " a las " + st.format(HM) + " y termina a las " + en.format(HM)
                    + (en.toLocalDate().isAfter(st.toLocalDate()) ? " del día siguiente" : "")
                    + (s.isSplit() ? " (horario cortado: pausa de " + s.getBreakStartsAt().atZone(zone).format(HM) + " a " + s.getBreakEndsAt().atZone(zone).format(HM) + ")" : "")
                    + " · " + branchOf.getOrDefault(s.getScheduleId(), "") + ".";
            notifications.notify(s.getCompanyId(), List.of(s.getMembership().getUser().getId()), NotificationType.SHIFT_REMINDER,
                    "Recordatorio: tenés turno " + when, body, "Shift", s.getId());
            s.markReminded(now);
        }
        return due.size();
    }

    /** Búsqueda periódica (se apaga con app.notifications.reminders-job=false, p. ej. en los tests). */
    @Component
    @ConditionalOnProperty(name = "app.notifications.reminders-job", havingValue = "true", matchIfMissing = true)
    static class Job {
        private static final Logger log = LoggerFactory.getLogger(Job.class);
        private final ShiftReminderService service;

        Job(ShiftReminderService service) {
            this.service = service;
        }

        @Scheduled(fixedDelayString = "${app.notifications.reminder-interval:PT5M}", initialDelayString = "PT1M")
        void run() {
            try {
                int n = service.sendDue(Instant.now());
                if (n > 0) log.info("Recordatorios de turno enviados: {}", n);
            } catch (RuntimeException e) {
                log.warn("Falló la búsqueda de recordatorios de turno", e);
            }
        }
    }
}
