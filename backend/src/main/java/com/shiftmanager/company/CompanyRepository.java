package com.shiftmanager.company;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, Long> {
    Optional<Company> findByJoinCode(String joinCode);

    /** Pone en fila lo que se valida contra un tope de la empresa (pedidos para sumarse). */
    @org.springframework.data.jpa.repository.Query(value = "select id from companies where id = :id for no key update", nativeQuery = true)
    Long lock(Long id);

    long countByCreatedAtAfter(java.time.Instant since);

    /** Pone en fila las altas de empresas hasta el fin de la transacción: una ráfaga no pasa el tope por hora. */
    @org.springframework.data.jpa.repository.Query(value = "select 1 from (select pg_advisory_xact_lock(7260002)) x", nativeQuery = true)
    Integer lockRegistrations();
}
