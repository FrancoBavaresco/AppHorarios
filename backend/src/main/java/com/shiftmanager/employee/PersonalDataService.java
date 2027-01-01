package com.shiftmanager.employee;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.EmployeeDtos.EmployeeResponse;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Borrado de los datos personales de alguien en una empresa. Turnos, horas, vacaciones y ausencias se conservan a nombre
 * de «Persona borrada N», sin notas ni motivos; también se limpian las copias en el historial, las versiones publicadas y
 * los avisos. No se puede deshacer. Una tabla o un texto nuevo con datos de una persona ⇒ agregarlo acá.
 */
@Service
public class PersonalDataService {
    /** Claves del historial que describen a la persona o lo que le pasó. */
    private static final Set<String> PRIVATE_KEYS = Set.of("name", "email", "phone", "notes", "note", "employeeCode", "position",
            "hireDate", "kind", "reason", "comment");
    /** Textos de un turno: «quién · día · horario · nota» (ShiftService.describe). */
    private static final Set<String> SHIFT_TEXTS = Set.of("before", "after", "requesterShift", "targetShift");
    private static final Pattern SHIFT_NOTE = Pattern.compile("^([^·]*·[^·]*·[^·]*?) ·.*$", Pattern.DOTALL);
    private static final TypeReference<LinkedHashMap<String, Object>> DETAILS = new TypeReference<>() {};
    /** Quién cargó o respondió cada cosa: si la cuenta sigue en otra empresa, en esta pasa a la persona borrada. */
    private static final List<String> ACTORS = List.of("schedules.created_by", "schedule_versions.published_by",
            "shifts.created_by", "shifts.updated_by", "shift_swaps.manager_id", "overtime_entries.created_by",
            "overtime_entries.reviewed_by", "work_records.recorded_by", "work_records.updated_by", "invitations.created_by",
            "branch_assignments.created_by", "vacation_requests.reviewed_by", "absences.created_by", "absences.reviewed_by",
            "join_requests.reviewed_by", "audit_logs.actor_user_id");

    private final MembershipRepository memberships;
    private final UserRepository users;
    private final EmployeeService employees;
    private final AuditService audit;
    private final NamedParameterJdbcTemplate db;
    private final EntityManager em;
    private final JsonMapper json;

    public PersonalDataService(MembershipRepository memberships, UserRepository users, EmployeeService employees,
                               AuditService audit, NamedParameterJdbcTemplate db, EntityManager em, JsonMapper json) {
        this.memberships = memberships;
        this.users = users;
        this.employees = employees;
        this.audit = audit;
        this.db = db;
        this.em = em;
        this.json = json;
    }

    @Transactional
    public EmployeeResponse erase(CurrentUser cu, Long id) {
        memberships.lock(id);
        Membership m = memberships.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
        EmployeeService.checkCanAdminister(cu, m);
        if (m.isActive()) throw new ConflictException("Primero dale la baja: sus datos se borran cuando ya no trabaja en la empresa.");

        User user = m.getUser();
        long uid = user.getId();
        String fullName = user.getFirstName() + " " + user.getLastName(), email = user.getEmail();
        String last = "borrada " + id, mail = "borrado-" + id + "@borrado.invalid";
        m.markErased(Instant.now());
        em.flush();

        var p = new MapSqlParameterSource().addValue("c", cu.companyId()).addValue("m", id).addValue("u", uid);
        // La cuenta es de la persona: si la usa en otra empresa, para sumarse a otra o en el panel de soporte, sigue intacta
        boolean usedElsewhere = Boolean.TRUE.equals(db.queryForObject("""
                select exists (select 1 from memberships where user_id = :u and id <> :m)
                    or exists (select 1 from join_requests where user_id = :u and company_id <> :c and status = 'PENDING')
                    or exists (select 1 from platform_admins where user_id = :u)""", p, Boolean.class));

        cleanHistory(p, id, fullName, email, "Persona " + last);
        cleanRecords(p);

        if (usedElsewhere) {
            User nobody = new User(mail, null, "Persona", last);
            nobody.setActive(false);
            p.addValue("n", users.saveAndFlush(nobody).getId());
            db.update("update memberships set user_id = :n where id = :m", p);
            for (String actor : ACTORS) {
                String table = actor.substring(0, actor.indexOf('.')), col = actor.substring(table.length() + 1);
                db.update("update " + table + " set " + col + " = :n where company_id = :c and " + col + " = :u", p);
            }
        } else {
            db.update("delete from password_resets where user_id = :u", p);
            db.update("""
                    update users set email = :mail, first_name = 'Persona', last_name = :last, password_hash = null,
                        google_subject = null, active = false, email_notifications = false, sessions_valid_from = now(),
                        email_verified_at = null, email_token_hash = null, email_token_sent_at = null
                    where id = :u""", p.addValue("mail", mail).addValue("last", last));
        }
        em.clear(); // lo de arriba no pasa por Hibernate
        audit.record(cu.companyId(), cu.userId(), "PERSON_ERASED", EmployeeService.ENTITY, id, null);
        return employees.get(cu, id);
    }

    private void cleanRecords(MapSqlParameterSource p) {
        for (String sql : List.of(
                "update employee_profiles set employee_code = null, position = null, phone = null, hire_date = null, notes = null where membership_id = :m",
                "update shifts set notes = null where membership_id = :m",
                "update work_records set notes = null where membership_id = :m",
                "update overtime_entries set reason = null, review_comment = null where membership_id = :m",
                "update vacation_requests set note = null, review_comment = null where membership_id = :m",
                "update absences set kind = 'PERSONAL', note = null, review_comment = null where membership_id = :m",
                "update shift_swaps set message = null, manager_comment = null where :m in (requester_membership_id, target_membership_id)",
                "delete from invitations where membership_id = :m",
                "delete from join_requests where company_id = :c and user_id = :u",
                "delete from notifications where company_id = :c and user_id = :u")) {
            db.update(sql, p);
        }
    }

    /** Copias en texto: historial, versiones publicadas y avisos a otras personas. Va antes de tocar los registros. */
    private void cleanHistory(MapSqlParameterSource p, Long id, String fullName, String email, String nobody) {
        Set<String> names = new LinkedHashSet<>(List.of(fullName)), emails = new LinkedHashSet<>(List.of(email));
        // También los que tuvo antes: «Datos modificados» guarda cada cambio
        db.query("""
                select details ->> 'name' as name, details ->> 'email' as email from audit_logs
                where company_id = :c and entity_type = 'Membership' and entity_id = :m and details is not null""", p, rs -> {
            if (rs.getString("name") != null) names.add(rs.getString("name"));
            if (rs.getString("email") != null) emails.addAll(List.of(rs.getString("email").split(" → ")));
        });
        Map<Pattern, String> words = new LinkedHashMap<>();
        names.forEach(n -> words.put(word(n), nobody));
        emails.forEach(e -> words.put(word(e), "—"));
        List<String> texts = new ArrayList<>(names);
        texts.addAll(emails);
        // Para buscar adentro del JSON, escritos como quedan ahí (comillas, barras)
        List<String> like = texts.stream().map(t -> json.writeValueAsString(t)).map(t -> t.substring(1, t.length() - 1)).toList();
        p.addValue("names", names).addValue("texts", texts.toArray(String[]::new), java.sql.Types.ARRAY, "text")
                .addValue("like", like.toArray(String[]::new), java.sql.Types.ARRAY, "text");

        // Turnos que alguna vez fueron suyos: la nota pudo quedar en el historial aunque hoy los tenga otra persona
        Set<Long> shifts = new HashSet<>(db.queryForList("select id from shifts where membership_id = :m", p, Long.class));
        shifts.addAll(db.queryForList("""
                select distinct (details ->> 'shiftId')::bigint from audit_logs
                where company_id = :c and details ?? 'shiftId' and (details ->> 'membershipId' = :m::text
                   or split_part(details ->> 'before', ' · ', 1) in (:names) or split_part(details ->> 'after', ' · ', 1) in (:names))""", p, Long.class));
        p.addValue("shifts", shifts.toArray(Long[]::new), java.sql.Types.ARRAY, "bigint");

        record Row(long id, String details, boolean own, boolean shift) {}
        List<Row> rows = db.query("""
                select * from (
                    select id, details::text as details,
                        ((entity_type = 'Membership' and entity_id = :m)
                          or details ->> 'membershipId' = :m::text
                          or details ->> 'employee' in (:names)
                          or (entity_type = 'ShiftSwap' and entity_id in
                                (select id from shift_swaps where :m in (requester_membership_id, target_membership_id)))
                          or (entity_type = 'JoinRequest' and entity_id in
                                (select id from join_requests where user_id = :u and company_id = :c))) is true as own,
                        coalesce((details ->> 'shiftId')::bigint = any (:shifts), false) as shift
                    from audit_logs where company_id = :c and details is not null) a
                where own or shift or exists (select 1 from unnest(:like) t where position(t in a.details) > 0)""", p,
                (rs, i) -> new Row(rs.getLong("id"), rs.getString("details"), rs.getBoolean("own"), rs.getBoolean("shift")));
        for (Row r : rows) {
            Map<String, Object> d = json.readValue(r.details(), DETAILS);
            if (r.own()) d.keySet().removeAll(PRIVATE_KEYS);
            d.replaceAll((k, v) -> {
                if (!(v instanceof String s)) return v;
                if ((r.own() || r.shift()) && SHIFT_TEXTS.contains(k)) s = SHIFT_NOTE.matcher(s).replaceFirst("$1");
                return replace(s, words);
            });
            db.update("update audit_logs set details = cast(:d as jsonb) where id = :id",
                    Map.of("d", json.writeValueAsString(d), "id", r.id()));
        }

        db.update("""
                update schedule_versions v set snapshot = (
                    select jsonb_agg(case when (e ->> 'membershipId')::bigint = :m
                        then e || jsonb_build_object('employeeName', :nobody, 'notes', null) else e end order by o)
                    from jsonb_array_elements(v.snapshot) with ordinality t(e, o))
                where company_id = :c and snapshot @> jsonb_build_array(jsonb_build_object('membershipId', :m))""",
                p.addValue("nobody", nobody));
        for (String[] t : new String[][]{{"schedule_versions", "change_summary"}, {"shifts", "notes"}}) {
            Map<Long, String> found = new HashMap<>();
            db.query("select id, " + t[1] + " as txt from " + t[0] + " where company_id = :c and exists (select 1 from unnest(:texts) x where position(x in "
                    + t[1] + ") > 0)", p, rs -> { found.put(rs.getLong("id"), rs.getString("txt")); });
            found.forEach((row, txt) -> db.update("update " + t[0] + " set " + t[1] + " = :t where id = :id",
                    Map.of("t", replace(txt, words), "id", row)));
        }
        // Los avisos a otras personas que la nombran ya cumplieron su función
        List<Long> notices = new ArrayList<>();
        db.query("""
                select id, concat_ws(' ', title, body) as txt from notifications
                where company_id = :c and exists (select 1 from unnest(:texts) x where position(x in concat_ws(' ', title, body)) > 0)""", p, rs -> {
            String txt = rs.getString("txt");
            if (words.keySet().stream().anyMatch(w -> w.matcher(txt).find())) notices.add(rs.getLong("id"));
        });
        if (!notices.isEmpty()) db.update("delete from notifications where id in (:ids)", Map.of("ids", notices));
    }

    /** Palabra completa: borrar a «Ana Paz» no toca a «Ana Pazos». */
    private static Pattern word(String s) {
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(s) + "(?![\\p{L}\\p{N}])");
    }

    private static String replace(String s, Map<Pattern, String> words) {
        for (var w : words.entrySet()) s = w.getKey().matcher(s).replaceAll(Matcher.quoteReplacement(w.getValue()));
        return s;
    }
}
