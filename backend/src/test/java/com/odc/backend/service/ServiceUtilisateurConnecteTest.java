package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;

import java.security.Principal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Resolution de l'utilisateur connecte et controle du role ADMIN (US 10, tache 5). */
@ExtendWith(MockitoExtension.class)
class ServiceUtilisateurConnecteTest {

    @Mock
    private UtilisateurDepot utilisateurDepot;

    private ServiceUtilisateurConnecte service;
    private final Principal principalAdmin = () -> "admin@odc.bf";
    private final Principal principalAwa = () -> "awa@exemple.com";

    @BeforeEach
    void creerService() {
        service = new ServiceUtilisateurConnecte(utilisateurDepot);
    }

    @Test
    void administrateurConnecteEstRenvoye() {
        Utilisateur admin = new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF);
        when(utilisateurDepot.findByEmailIgnoreCase("admin@odc.bf")).thenReturn(Optional.of(admin));

        assertThat(service.administrateur(principalAdmin)).isSameAs(admin);
    }

    @Test
    void participantRefusePourUneActionAdministrateurRenvoie403() {
        Utilisateur awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(awa));

        Throwable erreur = catchThrowable(() -> service.administrateur(principalAwa));

        assertThat(erreur)
                .isInstanceOf(AccesRefuseException.class)
                .hasMessage("Accès refusé : cette action est réservée à un administrateur.");
        assertThat(((AccesRefuseException) erreur).getStatut()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void administrateurAbsentOuInconnuRenvoie404() {
        assertThatThrownBy(() -> service.administrateur(null))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Administrateur connecté introuvable.");
        assertThatThrownBy(() -> service.administrateur(() -> "  "))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Administrateur connecté introuvable.");

        when(utilisateurDepot.findByEmailIgnoreCase("inconnu@exemple.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.administrateur(() -> "inconnu@exemple.com"))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Administrateur connecté introuvable.");
    }

    @Test
    void utilisateurQuelconqueEstRenvoyeSansControleDeRole() {
        Utilisateur awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(awa));

        assertThat(service.utilisateur(principalAwa)).isSameAs(awa);
    }

    @Test
    void utilisateurAbsentOuInconnuRenvoie404() {
        assertThatThrownBy(() -> service.utilisateur(null))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Utilisateur connecté introuvable.");
        assertThatThrownBy(() -> service.utilisateur(() -> "  "))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Utilisateur connecté introuvable.");

        when(utilisateurDepot.findByEmailIgnoreCase("inconnu@exemple.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.utilisateur(() -> "inconnu@exemple.com"))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Utilisateur connecté introuvable.");
    }
}
