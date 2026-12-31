package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.TypeCibleJournal;

import tools.jackson.databind.json.JsonMapper;

/** Règles d'écriture du journal des administrateurs, sans base de données. */
class ServiceJournalAdminTest {

    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final ServiceJournalAdmin service = new ServiceJournalAdmin(jdbc, JsonMapper.builder().build(),
            Clock.systemDefaultZone());

    @AfterEach
    void viderLeContexte() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void leDetailNAccepteQueDesNombresDesBooleensEtDesCodes() {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("groupeId", 12L);
        detail.put("role", Role.ADMIN);
        detail.put("supprimerMessage", true);
        detail.put("places", null);

        assertThat(ServiceJournalAdmin.detailJson(detail))
                .isEqualTo("{\"groupeId\":12,\"role\":\"ADMIN\",\"supprimerMessage\":true,\"places\":null}");
        assertThat(ServiceJournalAdmin.detailJson(Map.of())).isEqualTo("{}");
    }

    @Test
    void leDetailRefuseLeTexteLibreEtLesClesInvalides() {
        assertThatThrownBy(() -> ServiceJournalAdmin.detailJson(Map.of("email", "awa@exemple.com")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("texte libre");
        assertThatThrownBy(() -> ServiceJournalAdmin.detailJson(Map.of("motif", "Propos déplacés")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ServiceJournalAdmin.detailJson(Map.of("ids", List.of(1, 2))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ServiceJournalAdmin.detailJson(Map.of("x\"y", 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sansUtilisateurConnecteRienNEstEcritEtAucuneErreur() {
        service.tracer(ActionAdmin.OFFRE_CLOTUREE, TypeCibleJournal.OFFRE, 1L);
        service.tracerHorsAction(ActionAdmin.PARTICIPANTS_IMPORT_ANNULE, TypeCibleJournal.IMPORTATION, null,
                Map.of("lignesTraitees", 0));

        verifyNoInteractions(jdbc);
    }

    @Test
    void avecUnAdministrateurMaisHorsTransactionCEstUneErreurDeProgrammation() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "chef@exemple.com", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        assertThatThrownBy(() -> service.tracer(ActionAdmin.OFFRE_CLOTUREE, TypeCibleJournal.OFFRE, 1L))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(jdbc);
    }
}
