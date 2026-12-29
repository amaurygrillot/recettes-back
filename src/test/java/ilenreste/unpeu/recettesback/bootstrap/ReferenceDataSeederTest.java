package ilenreste.unpeu.recettesback.bootstrap;

import ilenreste.unpeu.recettesback.entities.reference.UnitEntity;
import ilenreste.unpeu.recettesback.entities.users.RoleEntity;
import ilenreste.unpeu.recettesback.repositories.reference.UnitsRepository;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.services.reference.ReferenceNameNormalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReferenceDataSeederTest {

    private RolesRepository rolesRepository;
    private UnitsRepository unitsRepository;

    @BeforeEach
    void setUp() {
        rolesRepository = mock(RolesRepository.class);
        unitsRepository = mock(UnitsRepository.class);
    }

    private ReferenceDataSeeder seeder() {
        return new ReferenceDataSeeder(rolesRepository, unitsRepository, new ReferenceNameNormalizer());
    }

    @Test
    void createsTheRolesAndUnitsThatAreMissing() {
        // A fresh database: POST /recipes needs a category, no category exists without an ADMIN, no
        // account exists without a USER role row, and UserService.createUser looks that role up
        // rather than creating it. Four levels of bootstrap trap, all closed here.
        when(rolesRepository.findByNameEqualsIgnoreCase(anyString())).thenReturn(null);
        when(unitsRepository.existsByNormalizedName(anyString())).thenReturn(false);

        seeder().run(null);

        ArgumentCaptor<RoleEntity> roles = ArgumentCaptor.forClass(RoleEntity.class);
        verify(rolesRepository, times(3)).save(roles.capture());
        assertThat(roles.getAllValues()).extracting(RoleEntity::getName)
                .containsExactly("USER", "ADMIN", "EXPLOITATION");

        ArgumentCaptor<UnitEntity> units = ArgumentCaptor.forClass(UnitEntity.class);
        verify(unitsRepository, times(8)).save(units.capture());
        assertThat(units.getAllValues()).extracting(UnitEntity::getName)
                .contains("gramme", "cuillère à soupe", "pincée");
        // Normalized through the same component the services use, so a later "create gramme"
        // request collides with this row instead of adding a duplicate.
        assertThat(units.getAllValues()).extracting(UnitEntity::getNormalizedName)
                .contains("cuillere a soupe", "pincee");
        // "pièce" is picked, never rendered: "3 oeufs". Every other starter unit is shown.
        assertThat(units.getAllValues()).filteredOn(UnitEntity::isHidden)
                .extracting(UnitEntity::getName).containsExactly("pièce");
    }

    @Test
    void insertsNothingWhenEverythingAlreadyExists() {
        // Runs on every startup, not just the first, so it has to be idempotent.
        when(rolesRepository.findByNameEqualsIgnoreCase(anyString())).thenReturn(new RoleEntity());
        when(unitsRepository.existsByNormalizedName(anyString())).thenReturn(true);

        seeder().run(null);

        verify(rolesRepository, never()).save(any());
        verify(unitsRepository, never()).save(any());
    }
}
