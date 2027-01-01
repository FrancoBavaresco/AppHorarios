package com.shiftmanager.shiftswap;

import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.scheduling.Shift;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * RF-06: solicitud de intercambio entre dos turnos. Flujo: PENDING_PEER → (el compañero acepta) PENDING_MANAGER →
 * (el encargado aprueba) APPROVED. Estados finales: PEER_REJECTED, MANAGER_REJECTED, CANCELLED, INVALIDATED.
 */
@Entity
@Table(name = "shift_swaps")
public class ShiftSwap extends AuditedEntity {
    public enum Status {
        PENDING_PEER, PEER_REJECTED, PENDING_MANAGER, APPROVED, MANAGER_REJECTED, CANCELLED, INVALIDATED;

        public static final Set<Status> OPEN = EnumSet.of(PENDING_PEER, PENDING_MANAGER);

        public boolean isOpen() { return OPEN.contains(this); }
    }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Dos respuestas a la vez: la segunda choca y recibe 409. */
    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_membership_id", updatable = false)
    private Membership requester;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_membership_id", updatable = false)
    private Membership target;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_shift_id", updatable = false)
    private Shift requesterShift;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_shift_id", updatable = false)
    private Shift targetShift;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING_PEER;

    private String message;

    @Column(name = "peer_responded_at")
    private Instant peerRespondedAt;

    @Column(name = "manager_id")
    private Long managerId;

    @Column(name = "manager_responded_at")
    private Instant managerRespondedAt;

    @Column(name = "manager_comment")
    private String managerComment;

    protected ShiftSwap() {}

    public ShiftSwap(Shift requesterShift, Shift targetShift, String message) {
        this.companyId = requesterShift.getCompanyId();
        this.requester = requesterShift.getMembership();
        this.target = targetShift.getMembership();
        this.requesterShift = requesterShift;
        this.targetShift = targetShift;
        this.message = message;
    }

    void peerResponse(boolean accepted, Instant now) {
        status = accepted ? Status.PENDING_MANAGER : Status.PEER_REJECTED;
        peerRespondedAt = now;
    }

    void managerResponse(boolean approved, Long managerUserId, String comment, Instant now) {
        status = approved ? Status.APPROVED : Status.MANAGER_REJECTED;
        managerId = managerUserId;
        managerComment = comment;
        managerRespondedAt = now;
    }

    void close(Status finalStatus) { status = finalStatus; }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Membership getRequester() { return requester; }
    public Membership getTarget() { return target; }
    public Shift getRequesterShift() { return requesterShift; }
    public Shift getTargetShift() { return targetShift; }
    public Status getStatus() { return status; }
    public String getMessage() { return message; }
    public Instant getPeerRespondedAt() { return peerRespondedAt; }
    public Long getManagerId() { return managerId; }
    public Instant getManagerRespondedAt() { return managerRespondedAt; }
    public String getManagerComment() { return managerComment; }
}
