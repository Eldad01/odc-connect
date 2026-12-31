package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.EvenementDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.ParcoursGroupeDepot;
import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.GroupeDetailReponse;
import com.odc.backend.dto.GroupeRequete;
import com.odc.backend.dto.MembreGroupeReponse;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Règles métier des groupes (promotions) et des rôles dans un groupe. */
@ExtendWith(MockitoExtension.class)
class ServiceGroupesTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-30T10:00:00Z");

    @Mock
    private GroupeDepot groupeDepot;
    @Mock
    private MembreGroupeDepot membreDepot;
    @Mock
    private FormationDepot formationDepot;
    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private EvenementDepot evenementDepot;
    @Mock
    private PublicationDepot publicationDepot;
    @Mock
    private ParcoursGroupeDepot parcoursGroupeDepot;

    private ServiceGroupes service;
    private Formation web;
    private Groupe fullStack;

    @BeforeEach
    void creerService() {
        Clock horloge = Clock.fixed(MAINTENANT, ZoneOffset.UTC);
        service = new ServiceGroupes(groupeDepot, membreDepot, formationDepot, utilisateurDepot,
                new ServiceActivite(utilisateurDepot, horloge), horloge, evenementDepot,
                publicationDepot, parcoursGroupeDepot, org.mockito.Mockito.mock(ServiceJournalAdmin.class),
                org.mockito.Mockito.mock(ServiceMediasGroupes.class));
        web = new Formation("Développement web");
        ReflectionTestUtils.setField(web, "id", 3L);
        fullStack = new Groupe(web, "Full Stack 2026", null, LocalDateTime.of(2026, 1, 5, 9, 0));
        ReflectionTestUtils.setField(fullStack, "id", 10L);
    }

    private static Utilisateur utilisateur(long id, Role role, StatutCompte statut) {
        Utilisateur utilisateur = new Utilisateur("Traoré", "Awa", "awa" + id + "@exemple.com", role, statut);
        ReflectionTestUtils.setField(utilisateur, "id", id);
        return utilisateur;
    }

    // ------------------------------------------------------------ création

    @Test
    void creeUnGroupeAvecIntituleNettoyeEtDescriptionVideEnNull() {
        when(formationDepot.findById(3L)).thenReturn(Optional.of(web));
        when(groupeDepot.existsByIntituleIgnoreCase("Full Stack 2026")).thenReturn(false);
        when(groupeDepot.save(any(Groupe.class))).thenAnswer(appel -> appel.getArgument(0));

        GroupeDetailReponse reponse = service.creer(new GroupeRequete(3L, "  Full Stack 2026 ", "   "));

        ArgumentCaptor<Groupe> enregistre = ArgumentCaptor.forClass(Groupe.class);
        verify(groupeDepot).save(enregistre.capture());
        assertThat(enregistre.getValue().getIntitule()).isEqualTo("Full Stack 2026");
        assertThat(enregistre.getValue().getDescription()).isNull();
        assertThat(enregistre.getValue().getDateCreation()).isEqualTo(LocalDateTime.of(2026, 12, 30, 10, 0));
        assertThat(reponse.formation().intitule()).isEqualTo("Développement web");
        assertThat(reponse.nombreMembres()).isZero();
        assertThat(reponse.encadrement()).isEmpty();
    }

    @Test
    void creationRefuseeSiFormationInconnue() {
        when(formationDepot.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.creer(new GroupeRequete(99L, "Full Stack 2026", null)))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Formation introuvable.");
        verify(groupeDepot, never()).save(any());
    }

    @Test
    void creationRefuseeSiIntituleDejaPris() {
        when(formationDepot.findById(3L)).thenReturn(Optional.of(web));
        when(groupeDepot.existsByIntituleIgnoreCase("full stack 2026")).thenReturn(true);

        assertThatThrownBy(() -> service.creer(new GroupeRequete(3L, "full stack 2026", null)))
                .isInstanceOf(ConflitException.class);
        verify(groupeDepot, never()).save(any());
    }

    @Test
    void modificationRefuseeSiUnAutreGroupeALeMemeIntitule() {
        when(groupeDepot.trouverAvecFormation(10L)).thenReturn(Optional.of(fullStack));
        when(formationDepot.findById(3L)).thenReturn(Optional.of(web));
        when(groupeDepot.existsByIntituleIgnoreCaseAndIdNot("Data 2026", 10L)).thenReturn(true);

        assertThatThrownBy(() -> service.modifier(utilisateur(1, Role.ADMIN, StatutCompte.ACTIF), 10L,
                new GroupeRequete(3L, "Data 2026", null)))
                .isInstanceOf(ConflitException.class);
        assertThat(fullStack.getIntitule()).isEqualTo("Full Stack 2026");
    }

    // ---------------------------------------------------------- suppression

    @Test
    void suppressionRefuseeSiLeGroupeADesMembres() {
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(fullStack));
        when(membreDepot.existsByIdGroupeId(10L)).thenReturn(true);

        assertThatThrownBy(() -> service.supprimer(10L)).isInstanceOf(ConflitException.class);
        verify(groupeDepot, never()).delete(any());
    }

    @Test
    void supprimeUnGroupeVide() {
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(fullStack));
        when(membreDepot.existsByIdGroupeId(10L)).thenReturn(false);

        service.supprimer(10L);

        verify(groupeDepot).delete(fullStack);
    }

    @Test
    void suppressionRefuseeSiDesEvenementsSontRattaches() {
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(fullStack));
        when(membreDepot.existsByIdGroupeId(10L)).thenReturn(false);
        when(evenementDepot.existsByGroupeId(10L)).thenReturn(true);

        assertThatThrownBy(() -> service.supprimer(10L))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Impossible de supprimer ce groupe : des événements y sont rattachés.");
        verify(groupeDepot, never()).delete(any());
    }

    @Test
    void suppressionDUnGroupeInconnuRenvoie404() {
        when(groupeDepot.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.supprimer(99L)).isInstanceOf(RessourceIntrouvableException.class);
    }

    // ------------------------------------------------------------- membres

    @Test
    void ajouteUnCompteEnAttenteDActivation() {
        Utilisateur invite = utilisateur(5, Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(fullStack));
        when(utilisateurDepot.findById(5L)).thenReturn(Optional.of(invite));
        when(membreDepot.existsById(new MembreGroupeId(10L, 5L))).thenReturn(false);
        when(membreDepot.save(any(MembreGroupe.class))).thenAnswer(appel -> appel.getArgument(0));

        MembreGroupeReponse reponse = service.ajouterMembre(10L, 5L, RoleGroupe.FORMATEUR);

        assertThat(reponse.utilisateurId()).isEqualTo(5L);
        assertThat(reponse.role()).isEqualTo(RoleGroupe.FORMATEUR);
        assertThat(reponse.enLigne()).isFalse();
        assertThat(reponse.dateAdhesion()).isEqualTo(LocalDateTime.of(2026, 12, 30, 10, 0));
    }

    @Test
    void refuseDAjouterUnCompteSuspendu() {
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(fullStack));
        when(utilisateurDepot.findById(5L))
                .thenReturn(Optional.of(utilisateur(5, Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF)));

        assertThatThrownBy(() -> service.ajouterMembre(10L, 5L, RoleGroupe.MEMBRE))
                .isInstanceOf(RequeteInvalideException.class);
        verify(membreDepot, never()).save(any());
    }

    @Test
    void refuseDAjouterDeuxFoisLaMemePersonne() {
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(fullStack));
        when(utilisateurDepot.findById(5L))
                .thenReturn(Optional.of(utilisateur(5, Role.PARTICIPANT, StatutCompte.ACTIF)));
        when(membreDepot.existsById(new MembreGroupeId(10L, 5L))).thenReturn(true);

        assertThatThrownBy(() -> service.ajouterMembre(10L, 5L, RoleGroupe.MEMBRE))
                .isInstanceOf(ConflitException.class);
        verify(membreDepot, never()).save(any());
    }

    @Test
    void ajoutDUnUtilisateurInconnuRenvoie404() {
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(fullStack));
        when(utilisateurDepot.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.ajouterMembre(10L, 99L, RoleGroupe.MEMBRE))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Utilisateur introuvable.");
    }

    @Test
    void changerLeRoleDUnNonMembreRenvoie404() {
        when(groupeDepot.existsById(10L)).thenReturn(true);
        when(membreDepot.findById(new MembreGroupeId(10L, 5L))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changerRole(10L, 5L, RoleGroupe.MODERATEUR))
                .isInstanceOf(RessourceIntrouvableException.class);
    }

    // ------------------------------------------------------------- lecture

    @Test
    void unParticipantNonMembreRecoit404SurLeDetail() {
        Utilisateur intrus = utilisateur(7, Role.PARTICIPANT, StatutCompte.ACTIF);
        when(groupeDepot.trouverAvecFormation(10L)).thenReturn(Optional.of(fullStack));
        when(membreDepot.findById(new MembreGroupeId(10L, 7L))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(intrus, 10L))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Groupe introuvable.");
    }

    @Test
    void lAdministrateurNonMembreVoitLeDetailSansRole() {
        Utilisateur admin = utilisateur(1, Role.ADMIN, StatutCompte.ACTIF);
        Utilisateur formateur = utilisateur(8, Role.PARTICIPANT, StatutCompte.ACTIF);
        formateur.setDerniereActivite(LocalDateTime.of(2026, 12, 30, 9, 59));
        when(groupeDepot.trouverAvecFormation(10L)).thenReturn(Optional.of(fullStack));
        when(membreDepot.findById(new MembreGroupeId(10L, 1L))).thenReturn(Optional.empty());
        when(membreDepot.compter(anyCollection(), any())).thenReturn(List.of());
        when(membreDepot.encadrement(10L, true)).thenReturn(List.of(
                new MembreGroupe(fullStack, formateur, RoleGroupe.FORMATEUR, LocalDateTime.of(2026, 2, 1, 8, 0))));

        GroupeDetailReponse detail = service.detail(admin, 10L);

        assertThat(detail.monRole()).isNull();
        assertThat(detail.nombreMembres()).isZero();
        assertThat(detail.encadrement()).singleElement()
                .satisfies(membre -> {
                    assertThat(membre.role()).isEqualTo(RoleGroupe.FORMATEUR);
                    assertThat(membre.enLigne()).isTrue();
                    assertThat(membre.statutCompte()).isEqualTo(StatutCompte.ACTIF);
                });
    }

    @Test
    void unParticipantNeVoitQueLesComptesActifsEtPasLeurStatut() {
        Utilisateur awa = utilisateur(5, Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur moussa = utilisateur(6, Role.PARTICIPANT, StatutCompte.ACTIF);
        when(groupeDepot.existsById(10L)).thenReturn(true);
        when(membreDepot.findById(new MembreGroupeId(10L, 5L)))
                .thenReturn(Optional.of(new MembreGroupe(fullStack, awa, RoleGroupe.MEMBRE, LocalDateTime.now())));
        when(membreDepot.membres(eq(10L), eq(false), isNull(), eq(false), any(), any()))
                .thenReturn(new PageImpl<>(List.of(
                        new MembreGroupe(fullStack, moussa, RoleGroupe.MEMBRE, LocalDateTime.now()))));

        var page = service.membres(awa, 10L, null, false, Pageable.ofSize(20));

        assertThat(page.getContent()).singleElement()
                .satisfies(membre -> assertThat(membre.statutCompte()).isNull());
    }

    @Test
    void lAdministrateurVoitTousLesComptesAvecLeurStatutJamaisEnLigneSiNonActif() {
        Utilisateur admin = utilisateur(1, Role.ADMIN, StatutCompte.ACTIF);
        Utilisateur suspendu = utilisateur(6, Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        suspendu.setDerniereActivite(LocalDateTime.of(2026, 12, 30, 9, 59));
        when(groupeDepot.existsById(10L)).thenReturn(true);
        when(membreDepot.findById(new MembreGroupeId(10L, 1L))).thenReturn(Optional.empty());
        when(membreDepot.membres(eq(10L), eq(true), isNull(), eq(false), any(), any()))
                .thenReturn(new PageImpl<>(List.of(
                        new MembreGroupe(fullStack, suspendu, RoleGroupe.MEMBRE, LocalDateTime.now()))));

        var page = service.membres(admin, 10L, null, false, Pageable.ofSize(20));

        assertThat(page.getContent()).singleElement().satisfies(membre -> {
            assertThat(membre.statutCompte()).isEqualTo(StatutCompte.SUSPENDU_INACTIF);
            assertThat(membre.enLigne()).isFalse();
        });
    }

    @Test
    void lesMembresDUnGroupeInconnuRenvoient404() {
        when(groupeDepot.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> service.membres(utilisateur(1, Role.ADMIN, StatutCompte.ACTIF), 99L, null,
                false, Pageable.unpaged()))
                .isInstanceOf(RessourceIntrouvableException.class);
    }
}
