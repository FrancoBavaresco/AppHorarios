package com.shiftmanager.employee;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface MembershipRepository extends JpaRepository<Membership, Long> {

    /** Membresía con la que se puede entrar: activa y con la invitación aceptada. */
    @Query("""
            select m from Membership m join fetch m.user u join fetch m.company c
            where u.id = :userId and c.id = :companyId
              and m.acceptedAt is not null and m.active = true and u.active = true and c.active = true
            """)
    Optional<Membership> findActive(Long userId, Long companyId);

    @Query("""
            select m from Membership m join fetch m.company c
            where m.user.id = :userId and m.acceptedAt is not null and m.active = true and c.active = true
            order by m.createdAt, m.id
            """)
    List<Membership> findActiveByUser(Long userId);

    /** Empresas que invitaron a la persona y todavía no aceptó. */
    @Query("""
            select m from Membership m join fetch m.company c
            where m.user.id = :userId and m.acceptedAt is null and m.active = true and c.active = true
            """)
    List<Membership> findInvitedByUser(Long userId);

    /**
     * Pone en fila los cambios sobre la agenda de una persona (turnos, horas extras, registros, vacaciones) hasta el
     * fin de la transacción: sin esto, dos envíos simultáneos pasan los dos la validación de superposición.
     */
    @Query(value = "select id from memberships where id = :id for no key update", nativeQuery = true)
    Long lock(Long id);

    /** ¿El dueño confirmó su correo? Sin eso la empresa no manda invitaciones por correo. */
    @Query("""
            select count(m) > 0 from Membership m join m.user u
            where m.company.id = :companyId and m.role = com.shiftmanager.employee.Role.OWNER and m.active = true
              and u.emailVerifiedAt is not null
            """)
    boolean ownerEmailVerified(Long companyId);

    /** Incluye invitaciones sin aceptar. */
    boolean existsByUserIdAndCompanyIdAndActiveTrueAndCompanyActiveTrue(Long userId, Long companyId);

    @Query("""
            select m from Membership m join fetch m.user u
            where m.company.id = :companyId
            order by u.lastName, u.firstName
            """)
    List<Membership> findByCompany(Long companyId);

    /** Personas de la empresa que también pertenecen a otra (su nombre lo administra su propia cuenta). */
    @Query("""
            select m.user.id from Membership m
            where m.user.id in (select x.user.id from Membership x where x.company.id = :companyId)
            group by m.user.id having count(m) > 1
            """)
    Set<Long> findUsersInSeveralCompanies(Long companyId);

    @Query("""
            select m from Membership m join fetch m.user join fetch m.company
            where m.id = :id and m.company.id = :companyId
            """)
    Optional<Membership> findInCompany(Long id, Long companyId);

    @Query("""
            select count(m) from Membership m
            where m.company.id = :companyId and m.role in (com.shiftmanager.employee.Role.MANAGER, com.shiftmanager.employee.Role.OWNER)
              and m.active = true and m.user.active = true
            """)
    long countActiveManagers(Long companyId);

    @Query("""
            select m from Membership m join fetch m.user u
            where m.company.id = :companyId and m.role in (com.shiftmanager.employee.Role.MANAGER, com.shiftmanager.employee.Role.OWNER)
              and m.active = true and u.active = true
            """)
    List<Membership> findActiveManagers(Long companyId);

    @Query("select count(m) from Membership m where m.user.id = :userId")
    long countByUser(Long userId);

    boolean existsByCompanyIdAndUserId(Long companyId, Long userId);
}
