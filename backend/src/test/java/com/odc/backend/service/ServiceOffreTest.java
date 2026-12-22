package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Field;
import java.security.Principal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.OffreRequete;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RequeteInvalideException;

@ExtendWith(MockitoExtension.class)
class ServiceOffreTest {

    @Mock
    private OffreDepot offreDepot;
    @Mock
    private FormationDepot formationDepot;
    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private ApplicationEventPublisher evenementPublisher;
    @InjectMocks
    private ServiceOffre serviceOffre;

    private Formation formation;
    private Utilisateur administrateur;
    private Principal principal;

    @BeforeEach
    void preparer() {
        formation = mock(Formation.class);
        administrateur = new Utilisateur("Test", "Admin", "admin@exemple.com", Role.ADMIN, StatutCompte.ACTIF);
        principal = () -> administrateur.getEmail();
    }

    @Test
    void publieLevenementAvecLidentifiantDeOffreCreee() throws ReflectiveOperationException {
        when(formation.getId()).thenReturn(1L);
        when(formationDepot.findAllById(Set.of(1L))).thenReturn(List.of(formation));
        when(utilisateurDepot.findByEmailIgnoreCase(administrateur.getEmail())).thenReturn(Optional.of(administrateur));
        when(offreDepot.save(any(Offre.class))).thenAnswer(invocation -> {
            Offre offre = invocation.getArgument(0);
            Field champId = Offre.class.getDeclaredField("id");
            champId.setAccessible(true);
            champId.set(offre, 42L);
            return offre;
        });

        var reponse = serviceOffre.creer(requete(Set.of(1L)), principal);

        assertThat(reponse.id()).isEqualTo(42L);
        verify(evenementPublisher).publishEvent(new OffrePublieeEvenement(42L));
    }

    @Test
    void refuseUneFormationCibleeInexistante() {
        when(formationDepot.findAllById(Set.of(999L))).thenReturn(List.of());

        assertThatThrownBy(() -> serviceOffre.creer(requete(Set.of(999L)), principal))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessageContaining("formations ciblées");
    }

    private OffreRequete requete(Set<Long> formationsIds) {
        return new OffreRequete(
                "Stage Java",
                "Orange",
                TypeOffre.STAGE,
                "Description",
                "Java",
                "rh@exemple.com",
                null,
                formationsIds);
    }
}
