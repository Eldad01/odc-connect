package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.security.Principal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.OffreRequete;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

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
    @Mock
    private CompteurConsultations compteurConsultations;
    @Mock
    private StockagePdfOffres stockagePdf;
    private ServiceOffre serviceOffre;
    /** Utilisateur connecté : son e-mail est le nom du Principal, comme avec le JWT. */
    private Principal principal;

    private Formation formation;
    private Utilisateur administrateur;

    @BeforeEach
    void preparer() {
        // la vraie règle commune, branchée sur le dépôt simulé
        serviceOffre = new ServiceOffre(offreDepot, formationDepot,
                new ServiceUtilisateurConnecte(utilisateurDepot), evenementPublisher, compteurConsultations,
                stockagePdf, org.mockito.Mockito.mock(ServiceJournalAdmin.class));
        formation = mock(Formation.class);
        administrateur = new Utilisateur("Test", "Admin", "admin@exemple.com", Role.ADMIN, StatutCompte.ACTIF);
        connecter(administrateur.getEmail());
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

        var reponse = serviceOffre.creer(principal, requete(Set.of(1L)));

        assertThat(reponse.id()).isEqualTo(42L);
        verify(evenementPublisher).publishEvent(new OffrePublieeEvenement(42L));
    }

    @Test
    void refuseUneFormationCibleeInexistante() {
        when(formationDepot.findAllById(Set.of(999L))).thenReturn(List.of());

        assertThatThrownBy(() -> serviceOffre.creer(principal, requete(Set.of(999L))))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessageContaining("formations ciblées");
    }

    @Test
    void listeLesOffresOuvertesSansChargerLesFormationsEnBoucle() {
        formation = new Formation("Développement web");
        Offre offre = new Offre("Stage Java", "Orange", TypeOffre.STAGE,
                "Description", "Java", "rh@exemple.com", administrateur);
        Page<Offre> page = new PageImpl<>(List.of(offre), PageRequest.of(0, 20), 1);
        when(offreDepot.rechercher(null, null, null, null, null, PageRequest.of(0, 20))).thenReturn(page);

        var resultat = serviceOffre.lister(principal, null, null, null, false, null, PageRequest.of(0, 20));

        assertThat(resultat.getTotalElements()).isEqualTo(1);
        assertThat(resultat.getContent().get(0).titre()).isEqualTo("Stage Java");
        assertThat(resultat.getContent().get(0).organisation()).isEqualTo("Orange");
    }

    @Test
    void refuseLeFiltreStatutPourUnParticipant() {
        Utilisateur participant = new Utilisateur("Test", "Participant", "participant@exemple.com",
                Role.PARTICIPANT, StatutCompte.ACTIF);
        when(utilisateurDepot.findByEmailIgnoreCase(participant.getEmail()))
                .thenReturn(Optional.of(participant));
        connecter(participant.getEmail());

        assertThatThrownBy(() -> serviceOffre.lister(principal, null, null, StatutOffre.CLOTUREE, false, null,
                PageRequest.of(0, 20)))
                .isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void refuseMesFormationsPourUnAdministrateur() {
        when(utilisateurDepot.findByEmailIgnoreCase(administrateur.getEmail()))
                .thenReturn(Optional.of(administrateur));

        assertThatThrownBy(() -> serviceOffre.lister(principal, null, null, null, true, null, PageRequest.of(0, 20)))
                .isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void refuseUnIdentifiantNumeriqueAuLieuDeLEmail() {
        // le JWT porte l'e-mail dans « sub » : un identifiant numérique n'est plus accepté
        connecter("7");

        assertThatThrownBy(() -> serviceOffre.lister(principal, null, null, StatutOffre.CLOTUREE, false, null,
                PageRequest.of(0, 20)))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Administrateur connecté introuvable.");
        verify(utilisateurDepot, never()).findById(any());
        verifyNoInteractions(offreDepot);
    }

    @Test
    void refuseUnUtilisateurConnecteIntrouvableEnBase() {
        connecter("inconnu@exemple.com");
        when(utilisateurDepot.findByEmailIgnoreCase("inconnu@exemple.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceOffre.lister(principal, null, null, StatutOffre.CLOTUREE, false, null,
                PageRequest.of(0, 20)))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Administrateur connecté introuvable.");
        verifyNoInteractions(offreDepot);
    }

    @Test
    void refuseUnMotCleTropLongAvantTouteRequete() {
        assertThatThrownBy(() -> serviceOffre.lister(principal, null, "a".repeat(101), null, false, null, PageRequest.of(0, 20)))
                .isInstanceOf(RequeteInvalideException.class);
        verifyNoInteractions(offreDepot, utilisateurDepot);
    }

    @Test
    void refuseLaClotureSansDroitAdministrateurAuNiveauDuService() {
        Utilisateur participant = new Utilisateur("Test", "Participant", "participant@exemple.com",
                Role.PARTICIPANT, StatutCompte.ACTIF);
        connecter(participant.getEmail());
        when(utilisateurDepot.findByEmailIgnoreCase(participant.getEmail()))
                .thenReturn(Optional.of(participant));

        assertThatThrownBy(() -> serviceOffre.cloturer(principal, 1L))
                .isInstanceOf(AccesRefuseException.class);
        verifyNoInteractions(offreDepot);
    }

    @Test
    void incrementeLeCompteurLorsDeLaConsultation() {
        Offre offre = new Offre("Stage Java", "Orange", TypeOffre.STAGE,
                "Description", "Java", "rh@exemple.com", administrateur);
        when(offreDepot.trouverAvecFormationsParId(42L)).thenReturn(Optional.of(offre));

        var reponse = serviceOffre.consulter(42L);

        assertThat(reponse.titre()).isEqualTo("Stage Java");
        verify(compteurConsultations).ajouter(42L);
    }

    @Test
    void signaleUneOffreIntrouvableLorsDeLaConsultation() {
        when(offreDepot.trouverAvecFormationsParId(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceOffre.consulter(999L))
                .isInstanceOf(RessourceIntrouvableException.class);
    }

    private void connecter(String identifiant) {
        principal = () -> identifiant;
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
