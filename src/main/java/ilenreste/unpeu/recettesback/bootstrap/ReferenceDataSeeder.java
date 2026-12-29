package ilenreste.unpeu.recettesback.bootstrap;

import ilenreste.unpeu.recettesback.entities.reference.UnitEntity;
import ilenreste.unpeu.recettesback.entities.users.RoleEntity;
import ilenreste.unpeu.recettesback.repositories.reference.UnitsRepository;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.services.reference.ReferenceNameNormalizer;
import ilenreste.unpeu.recettesback.services.users.AccountRoles;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Makes a fresh database usable without hand-written SQL.
 * <p>
 * Lives in {@code bootstrap} rather than {@code configuration}: it declares no
 * bean and configures nothing. It is an {@link ApplicationRunner} — behaviour
 * that runs once the context is up — and the only thing in the application whose
 * job is "put the rows in place that the rest of the code assumes already exist".
 * <p>
 * Without this no account can be created on a fresh database: no account exists
 * without a {@code USER} role row, and {@code UserService.createUser} looks that
 * role up rather than creating it.
 * <p>
 * It does <strong>not</strong> make anyone an administrator. It used to, for the
 * account whose username was configured, and usernames are chosen freely at
 * registration and are public: a configured name nobody held yet (a typo, a
 * renamed admin) was an {@code ADMIN} role waiting for whoever registered it
 * first. The first administrator is now promoted by hand, once, by the SQL
 * statement in {@code docs/admin-role.md}.
 *
 * <h2>Why it is not a one-shot script</h2>
 * It is tempting to read this as a migration that has already run and could now
 * be deleted. It is not. Flyway builds the schema and inserts no data, so this
 * class is the only thing that populates an empty database, and an empty database happens more often than "once, in production":
 * every fresh clone on a new machine, every CI run, every restore of a
 * schema-only dump, and every VPS rebuild. It is also what the
 * {@code @SpringBootTest} suites rely on for the {@code USER} role row rather
 * than each seeding it themselves.
 * <p>
 * Everything here is <strong>idempotent</strong>: it inserts only what is
 * missing, so it is safe on every startup rather than only the first. On a
 * database that is already populated it costs a handful of indexed lookups and
 * writes nothing. That is the whole reason it can be left switched on forever
 * instead of being a script somebody has to remember to run.
 * <p>
 * Categories and tags stay empty. Those are product choices — what this
 * particular recipe library is organised by — not defaults an application can
 * guess.
 */
@Log4j2
@Component
public class ReferenceDataSeeder implements ApplicationRunner {

    /**
     * Enough to write a French recipe on day one. Name as displayed, plus the
     * abbreviation the renderer uses.
     */
    private static final List<StarterUnit> STARTER_UNITS = List.of(
            new StarterUnit("gramme", "g", false),
            new StarterUnit("kilogramme", "kg", false),
            new StarterUnit("millilitre", "ml", false),
            new StarterUnit("litre", "l", false),
            new StarterUnit("cuillère à soupe", "c. à s.", false),
            new StarterUnit("cuillère à café", "c. à c.", false),
            new StarterUnit("pincée", "pincée", false),
            // "3 oeufs", not "3 pièces d'oeufs": the unit exists to be picked, never to be rendered
            new StarterUnit("pièce", null, true)
    );

    private record StarterUnit(String name, String abbreviation, boolean hidden) {
    }

    private static final List<String> ROLES = 
            List.of(AccountRoles.USER, AccountRoles.ADMIN, AccountRoles.EXPLOITATION);

    private final RolesRepository rolesRepository;
    private final UnitsRepository unitsRepository;
    private final ReferenceNameNormalizer normalizer;

    public ReferenceDataSeeder(RolesRepository rolesRepository, UnitsRepository unitsRepository,
                               ReferenceNameNormalizer normalizer) {
        this.rolesRepository = rolesRepository;
        this.unitsRepository = unitsRepository;
        this.normalizer = normalizer;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedRoles();
        seedUnits();
    }

    private void seedRoles() {
        for (String roleName : ROLES) {
            if (rolesRepository.findByNameEqualsIgnoreCase(roleName) == null) {
                RoleEntity role = new RoleEntity();
                role.setName(roleName);
                rolesRepository.save(role);
                log.info("Seeded missing role {}", roleName);
            }
        }
    }

    private void seedUnits() {
        STARTER_UNITS.forEach(starter -> {
            String normalized = normalizer.normalize(starter.name());
            if (!unitsRepository.existsByNormalizedName(normalized)) {
                UnitEntity unit = new UnitEntity();
                unit.setName(starter.name());
                unit.setNormalizedName(normalized);
                unit.setAbbreviation(starter.abbreviation());
                unit.setHidden(starter.hidden());
                unitsRepository.save(unit);
                log.info("Seeded missing unit {}", starter.name());
            }
        });
    }
}
