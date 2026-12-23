package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.security.Principal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ConnexionRequete;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConnexionRefuseeException;
import com.odc.backend.exception.LienExpireException;
import com.odc.backend.securite.ServiceJetonAcces;
import com.odc.backend.service.ServiceAuthentification.SessionOuverte;

/** Tests unitaires de la connexion, du renouvellement et de la déconnexion (tâche 3). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ServiceAuthentificationTest {

    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private PasswordEncoder encodeur;
    @Mock
    private ServiceJeton serviceJeton;
    @Mock
    private ServiceJetonAcces serviceJetonAcces;
    @Mock
    private ServiceUtilisateurConnecte serviceUtilisateurConnecte;

    private ServiceAuthentification service;

    @BeforeEach
    void preparer() {
        when(encodeur.encode(anyString())).thenReturn("empreinte-factice");
        when(encodeur.matches("BonMotDePasse1", "empreinte-awa")).thenReturn(true);
        when(serviceJetonAcces.creer(any())).thenReturn("jeton-acces");
        when(serviceJeton.creerJeton(any(), any())).thenReturn("jeton-renouvellement");
        service = new ServiceAuthentification(utilisateurDepot, encodeur, serviceJeton, serviceJetonAcces,
                serviceUtilisateurConnecte);
    }

    // ---------- Connexion ----------

    @Test
    void unCompteActifAvecLeBonMotDePasseObtientSesDeuxJetons() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");

        SessionOuverte session = service.connecter(new ConnexionRequete(" AWA@exemple.com ", "BonMotDePasse1"));

        assertThat(session.acces().jetonAcces()).isEqualTo("jeton-acces");
        assertThat(session.acces().typeJeton()).isEqualTo("Bearer");
        assertThat(session.acces().expireDans()).isEqualTo(900);
        assertThat(session.acces().role()).isEqualTo(Role.PARTICIPANT);
        assertThat(session.jetonRenouvellement()).isEqualTo("jeton-renouvellement");
        verify(serviceJeton).creerJeton(awa, TypeJeton.RAFRAICHISSEMENT);
    }

    @Test
    void unMauvaisMotDePasseEtUneAdresseInconnueOntLeMemeMessage() {
        compte(StatutCompte.ACTIF, "empreinte-awa");

        assertThatThrownBy(() -> service.connecter(new ConnexionRequete("awa@exemple.com", "Faux12345")))
                .isInstanceOf(ConnexionRefuseeException.class)
                .hasMessage(ServiceAuthentification.MESSAGE_IDENTIFIANTS);
        assertThatThrownBy(() -> service.connecter(new ConnexionRequete("inconnu@exemple.com", "BonMotDePasse1")))
                .isInstanceOf(ConnexionRefuseeException.class)
                .hasMessage(ServiceAuthentification.MESSAGE_IDENTIFIANTS);
        // L'adresse inconnue est quand même vérifiée avec BCrypt (même temps de réponse)
        verify(encodeur).matches("BonMotDePasse1", "empreinte-factice");
    }

    @Test
    void unCompteSuspenduNePeutPasSeConnecter() {
        compte(StatutCompte.SUSPENDU_INACTIF, "empreinte-awa");

        assertThatThrownBy(() -> service.connecter(new ConnexionRequete("awa@exemple.com", "BonMotDePasse1")))
                .isInstanceOf(AccesRefuseException.class);
        verify(serviceJeton, never()).creerJeton(any(), any());
    }

    @Test
    void unCompteEnAttenteDActivationNAPasDeMotDePasse() {
        compte(StatutCompte.INVITATION_ENVOYEE, null);

        assertThatThrownBy(() -> service.connecter(new ConnexionRequete("awa@exemple.com", "BonMotDePasse1")))
                .isInstanceOf(ConnexionRefuseeException.class)
                .hasMessage(ServiceAuthentification.MESSAGE_IDENTIFIANTS);
    }

    // ---------- Renouvellement ----------

    @Test
    void leRenouvellementConsommeLAncienJetonEtEnDonneUnNouveau() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        when(serviceJeton.consommerJeton("ancien", TypeJeton.RAFRAICHISSEMENT)).thenReturn(awa);

        SessionOuverte session = service.renouveler("ancien");

        assertThat(session.acces().jetonAcces()).isEqualTo("jeton-acces");
        assertThat(session.jetonRenouvellement()).isEqualTo("jeton-renouvellement");
        verify(serviceJeton).consommerJeton("ancien", TypeJeton.RAFRAICHISSEMENT);
    }

    @Test
    void sansCookieLeRenouvellementDonne401() {
        assertThatThrownBy(() -> service.renouveler(null))
                .isInstanceOf(ConnexionRefuseeException.class)
                .hasMessage(ServiceAuthentification.MESSAGE_SESSION);
    }

    @Test
    void unJetonDeRenouvellementExpireDonne401() {
        when(serviceJeton.consommerJeton("vieux", TypeJeton.RAFRAICHISSEMENT))
                .thenThrow(new LienExpireException("expiré"));

        assertThatThrownBy(() -> service.renouveler("vieux"))
                .isInstanceOf(ConnexionRefuseeException.class)
                .hasMessage(ServiceAuthentification.MESSAGE_SESSION);
    }

    @Test
    void unCompteSuspenduNePeutPlusRenouvelerSaSession() {
        Utilisateur awa = compte(StatutCompte.SUSPENDU_INACTIF, "empreinte-awa");
        when(serviceJeton.consommerJeton("ancien", TypeJeton.RAFRAICHISSEMENT)).thenReturn(awa);

        assertThatThrownBy(() -> service.renouveler("ancien"))
                .isInstanceOf(ConnexionRefuseeException.class);
    }

    // ---------- Déconnexion ----------

    @Test
    void laDeconnexionInvalideLesJetonsDeRenouvellement() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        Principal principal = () -> "awa@exemple.com";
        when(serviceUtilisateurConnecte.utilisateur(principal)).thenReturn(awa);

        service.deconnecter(principal);

        verify(serviceJeton).invaliderJetons(awa, TypeJeton.RAFRAICHISSEMENT);
    }

    private Utilisateur compte(StatutCompte statut, String empreinte) {
        Utilisateur awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, statut);
        awa.setMotDePasse(empreinte);
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(awa));
        when(utilisateurDepot.findByEmailIgnoreCase("AWA@exemple.com")).thenReturn(Optional.of(awa));
        return awa;
    }
}
