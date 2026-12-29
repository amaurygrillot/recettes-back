package ilenreste.unpeu.recettesback.entities.users;

import ilenreste.unpeu.recettesback.models.users.AdminActionOutcome;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * One line of the journal of administrators' actions, written once and never changed: no setter, and Hibernate ignores
 * any change to an {@link Immutable} entity.
 * <p>
 * {@code actorId} and {@code targetId} are plain ids and not associations on purpose: a line outlives the account or
 * the recipe it speaks of, and must not keep its name. See docs/admin-actions.md.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Immutable
@Table(name = "admin_actions")
public class AdminActionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AdminActionScope scope;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 50)
    private AdminActionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AdminActionOutcome outcome;

    @Column(nullable = false)
    private String actorId;

    private String targetId;

    /** Only for the shared vocabulary, never a username nor a recipe's title. */
    @Column(columnDefinition = "text")
    private String targetLabel;

    /** A line about the site; the console has its own writer. */
    public static AdminActionEntity onSite(Instant occurredAt, AdminActionType type, AdminActionOutcome outcome,
                                           String actorId, String targetId, String targetLabel) {
        AdminActionEntity line = new AdminActionEntity();
        line.occurredAt = occurredAt;
        line.scope = AdminActionScope.SITE;
        line.type = type;
        line.outcome = outcome;
        line.actorId = actorId;
        line.targetId = targetId;
        line.targetLabel = targetLabel;
        return line;
    }
}
