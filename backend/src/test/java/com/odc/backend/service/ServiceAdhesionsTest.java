package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.DemandeAdhesionDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.DemandeAdhesion;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;

@ExtendWith(MockitoExtension.class)
class ServiceAdhesionsTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 30, 10, 0);

    @Mock
    private DemandeAdhesionDepot demandeDepot;
    @Mock
    private GroupeDepot groupeDepot;
    @Mock
    private MembreGroupeDepot membreDepot;
    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private ApplicationEventPublisher evenements;

    private ServiceAdhesions service;
    private Groupe groupe;
    private Utilisateur awa;
    private Utilisateur admin;

    @BeforeEach
    void creerService() {
        Clock horloge = Clock.fixed(Instant.parse("2026-12-30T10:00:00Z"), ZoneOffset.UTC);
        service = new ServiceAdhesions(demandeDepot, groupeDepot, membreDepot, utilisateurDepot, evenements, horloge, org.mockito.Mockito.mock(ServiceJournalAdmin.class));
        Formation web = new Formation("Développement web");
        ReflectionTestUtils.setField(web, "id", 3L);
        groupe = new Groupe(web, "Full Stack 2026", null, MAINTENANT.minusMonths(1));
        ReflectionTestUtils.setField(groupe, "id", 10L);
        awa = utilisateur(1L, Role.PARTICIPANT);
        admin = utilisateur(2L, Role.ADMIN);
    }

    private static Utilisateur utilisateur(long id, Role role) {
        Utilisateur utilisateur = new Utilisateur("Traoré", "Awa", "awa" + id + "@exemple.com", role, StatutCompte.ACTIF);
        ReflectionTestUtils.setField(utilisateur, "id", id);
        return utilisateur;
    }

    private DemandeAdhesion demande() {
        DemandeAdhesion demande = new DemandeAdhesion(groupe, awa, null, MAINTENANT.minusDays(1));
        ReflectionTestUtils.setField(demande, "id", 50L);
        when(demandeDepot.trouver(50L)).thenReturn(Optional.of(demande));
        return demande;
    }

    @Test
    void unRefusDeVingtNeufJoursBloqueEncoreMaisPasUnRefusDeTrenteJours() {
        when(groupeDepot.trouverAvecFormation(10L)).thenReturn(Optional.of(groupe));
        when(demandeDepot.dernierRefus(10L, 1L)).thenReturn(MAINTENANT.minusDays(29));

        assertThatThrownBy(() -> service.demander(awa, 10L, null)).isInstanceOf(ConflitException.class)
                .hasMessage("Votre dernière demande a été refusée : vous pourrez en envoyer une nouvelle à partir du 31/12/2026.");

        when(demandeDepot.dernierRefus(10L, 1L)).thenReturn(MAINTENANT.minusDays(30));
        when(demandeDepot.save(any(DemandeAdhesion.class))).thenAnswer(appel -> {
            DemandeAdhesion d = appel.getArgument(0);
            ReflectionTestUtils.setField(d, "id", 51L);
            when(demandeDepot.trouver(51L)).thenReturn(Optional.of(d));
            return d;
        });
        when(utilisateurDepot.getReferenceById(1L)).thenReturn(awa);
        assertThat(service.demander(awa, 10L, "   ").message()).isNull();
    }

    @Test
    void accepterAjouteUnMembreEtPublieLEvenement() {
        DemandeAdhesion demande = demande();
        when(utilisateurDepot.getReferenceById(2L)).thenReturn(admin);

        service.traiter(admin, 50L, StatutDemande.ACCEPTEE, "ignoré");

        ArgumentCaptor<MembreGroupe> membre = ArgumentCaptor.forClass(MembreGroupe.class);
        verify(membreDepot).save(membre.capture());
        assertThat(membre.getValue().getRole()).isEqualTo(RoleGroupe.MEMBRE);
        assertThat(demande.getMotifRefus()).isNull();
        assertThat(demande.getDateTraitement()).isEqualTo(MAINTENANT);
        verify(evenements).publishEvent(new DemandeAdhesionTraitee(50L, 1L, 2L, true));
    }

    @Test
    void accepterQuelquUnDejaMembreNeCreePasDeDoublon() {
        demande();
        when(membreDepot.existsById(new MembreGroupeId(10L, 1L))).thenReturn(true);
        when(utilisateurDepot.getReferenceById(2L)).thenReturn(admin);

        assertThat(service.traiter(admin, 50L, StatutDemande.ACCEPTEE, null).statut()).isEqualTo(StatutDemande.ACCEPTEE);
        verify(membreDepot, never()).save(any());
    }

    @Test
    void refuserGardeLeMotifSansAjouterAuGroupe() {
        DemandeAdhesion demande = demande();
        when(utilisateurDepot.getReferenceById(2L)).thenReturn(admin);

        service.traiter(admin, 50L, StatutDemande.REFUSEE, "  Promotion complète ");

        assertThat(demande.getMotifRefus()).isEqualTo("Promotion complète");
        verify(membreDepot, never()).save(any());
        verify(evenements).publishEvent(new DemandeAdhesionTraitee(50L, 1L, 2L, false));
    }
}
