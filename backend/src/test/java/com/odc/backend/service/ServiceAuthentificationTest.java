package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ConnexionRequete;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.CompteBloqueException;
import com.odc.backend.exception.ConnexionRefuseeException;
import com.odc.backend.exception.LienExpireException;
import com.odc.backend.securite.ServiceJetonAcces;
import com.odc.backend.service.ServiceAuthentification.SessionOuverte;

/** Tests unitaires de la connexion, du renouvellement, de la déconnexion (tâche 3) et du blocage (tâche 6). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ServiceAuthentificationTest {

    /** Heure de départ des tests : le 1er décembre 2026 à 10 h ; l'horloge s'avance à la main. */
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 1, 10, 0);

    private final HorlogeReglable horloge = new HorlogeReglable(Instant.parse("2026-12-01T10:00:00Z"));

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
    /** Les transactions courtes de la connexion n'ont pas de base ici : gestionnaire simulé. */
    @Mock
    private PlatformTransactionManager gestionnaireTransactions;

    private ServiceAuthentification service;

    @BeforeEach
    void preparer() {
        when(encodeur.encode(anyString())).thenReturn("empreinte-factice");
        when(encodeur.matches("BonMotDePasse1", "empreinte-awa")).thenReturn(true);
        when(serviceJetonAcces.creer(any())).thenReturn("jeton-acces");
        when(serviceJeton.creerJeton(any(), any())).thenReturn("jeton-renouvellement");
        service = new ServiceAuthentification(utilisateurDepot, encodeur, serviceJeton, serviceJetonAcces,
                serviceUtilisateurConnecte, horloge, gestionnaireTransactions);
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

    // ---------- Blocage après 5 échecs en 15 minutes (tâche 6, migration V3) ----------

    @Test
    void cinqEchecsEnMoinsDe15MinutesBloquentLeCompte() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        ConnexionRequete mauvaise = new ConnexionRequete("awa@exemple.com", "Faux12345");

        for (int i = 1; i <= 4; i++) {
            assertThatThrownBy(() -> service.connecter(mauvaise)).isInstanceOf(ConnexionRefuseeException.class);
            horloge.avancer(Duration.ofMinutes(3));
        }
        // 5e échec 12 minutes après le premier
        assertThatThrownBy(() -> service.connecter(mauvaise)).isInstanceOf(CompteBloqueException.class);

        assertThat(awa.getBloqueJusqua()).isEqualTo(MAINTENANT.plusMinutes(12 + 15));
        assertThat(awa.getNombreEchecs()).isZero();
        assertThat(awa.getDatePremierEchec()).isNull();
    }

    @Test
    void quatreEchecsPuisUnCinquiemePlusDe15MinutesApresLePremierNeBloquentPas() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        ConnexionRequete mauvaise = new ConnexionRequete("awa@exemple.com", "Faux12345");
        for (int i = 1; i <= 4; i++) {
            assertThatThrownBy(() -> service.connecter(mauvaise)).isInstanceOf(ConnexionRefuseeException.class);
        }
        assertThat(awa.getDatePremierEchec()).isEqualTo(MAINTENANT);

        horloge.avancer(Duration.ofMinutes(15).plusSeconds(1));
        assertThatThrownBy(() -> service.connecter(mauvaise)).isInstanceOf(ConnexionRefuseeException.class);

        // Nouvelle série : le compteur repart à 1 à partir de maintenant
        assertThat(awa.getBloqueJusqua()).isNull();
        assertThat(awa.getNombreEchecs()).isEqualTo(1);
        assertThat(awa.getDatePremierEchec()).isEqualTo(MAINTENANT.plusMinutes(15).plusSeconds(1));
    }

    @Test
    void laConnexionRedevientPossibleALaFinDuBlocage() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        ConnexionRequete mauvaise = new ConnexionRequete("awa@exemple.com", "Faux12345");
        ConnexionRequete bonne = new ConnexionRequete("awa@exemple.com", "BonMotDePasse1");
        for (int i = 1; i <= 4; i++) {
            assertThatThrownBy(() -> service.connecter(mauvaise)).isInstanceOf(ConnexionRefuseeException.class);
        }
        assertThatThrownBy(() -> service.connecter(mauvaise)).isInstanceOf(CompteBloqueException.class);

        horloge.avancer(Duration.ofMinutes(14));
        assertThatThrownBy(() -> service.connecter(bonne)).isInstanceOf(CompteBloqueException.class);

        horloge.avancer(Duration.ofMinutes(1).plusSeconds(1));
        assertThat(service.connecter(bonne).acces().jetonAcces()).isEqualTo("jeton-acces");
        assertThat(awa.getBloqueJusqua()).isNull();
        assertThat(awa.getNombreEchecs()).isZero();
        assertThat(awa.getDatePremierEchec()).isNull();
    }

    @Test
    void auCinquiemeEchecLeCompteEstBloque15Minutes() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        ConnexionRequete mauvaise = new ConnexionRequete("awa@exemple.com", "Faux12345");

        for (int i = 1; i <= 4; i++) {
            assertThatThrownBy(() -> service.connecter(mauvaise)).isInstanceOf(ConnexionRefuseeException.class);
        }
        assertThat(awa.getNombreEchecs()).isEqualTo(4);
        assertThat(awa.getBloqueJusqua()).isNull();

        assertThatThrownBy(() -> service.connecter(mauvaise))
                .isInstanceOf(CompteBloqueException.class)
                .hasMessage(ServiceAuthentification.MESSAGE_COMPTE_BLOQUE);
        assertThat(awa.getBloqueJusqua()).isEqualTo(MAINTENANT.plusMinutes(15));
    }

    @Test
    void pendantLeBlocageMemeLeBonMotDePasseEstRefuseSansLeVerifier() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        awa.setBloqueJusqua(MAINTENANT.plusMinutes(10));

        assertThatThrownBy(() -> service.connecter(new ConnexionRequete("awa@exemple.com", "BonMotDePasse1")))
                .isInstanceOf(CompteBloqueException.class)
                .hasMessage(ServiceAuthentification.MESSAGE_COMPTE_BLOQUE);
        verify(encodeur, never()).matches("BonMotDePasse1", "empreinte-awa");
    }

    @Test
    void apres15MinutesLaConnexionRedevientPossibleEtRemetLeCompteurAZero() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        awa.setBloqueJusqua(MAINTENANT.minusSeconds(1));
        awa.setNombreEchecs(2);

        service.connecter(new ConnexionRequete("awa@exemple.com", "BonMotDePasse1"));

        assertThat(awa.getNombreEchecs()).isZero();
        assertThat(awa.getBloqueJusqua()).isNull();
    }

    @Test
    void uneConnexionReussieRemetLeCompteurEtLaDateAZero() {
        Utilisateur awa = compte(StatutCompte.ACTIF, "empreinte-awa");
        awa.setNombreEchecs(3);
        awa.setDatePremierEchec(MAINTENANT.minusMinutes(2));

        service.connecter(new ConnexionRequete("awa@exemple.com", "BonMotDePasse1"));

        assertThat(awa.getNombreEchecs()).isZero();
        assertThat(awa.getDatePremierEchec()).isNull();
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
        // Relecture verrouillée de la seconde transaction (connexion réussie ou échec compté)
        when(utilisateurDepot.trouverPourMiseAJour(any())).thenReturn(Optional.of(awa));
        return awa;
    }
}
