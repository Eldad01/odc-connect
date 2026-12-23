package com.odc.backend.securite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/** Tests unitaires de la création du premier administrateur au démarrage. */
@ExtendWith({ MockitoExtension.class, OutputCaptureExtension.class })
class CreationPremierAdministrateurTest {

    private static final String MOT_DE_PASSE = "SecretAdmin2026";

    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private PasswordEncoder encodeur;

    @Test
    void creeUnAdministrateurActifQuandAucunNExiste(CapturedOutput journaux) {
        when(utilisateurDepot.existsByRole(Role.ADMIN)).thenReturn(false);
        when(encodeur.encode(MOT_DE_PASSE)).thenReturn("$2a$12$empreinte");

        boolean cree = creation(" Admin@ODC.bf ", "Fatou", "Sawadogo", MOT_DE_PASSE).creerSiAucunAdministrateur();

        assertThat(cree).isTrue();
        ArgumentCaptor<Utilisateur> capture = ArgumentCaptor.forClass(Utilisateur.class);
        verify(utilisateurDepot).save(capture.capture());
        Utilisateur admin = capture.getValue();
        assertThat(admin.getEmail()).isEqualTo("admin@odc.bf");
        assertThat(admin.getPrenom()).isEqualTo("Fatou");
        assertThat(admin.getNom()).isEqualTo("Sawadogo");
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getStatut()).isEqualTo(StatutCompte.ACTIF);
        assertThat(admin.getMotDePasse()).isEqualTo("$2a$12$empreinte");
        assertThat(journaux.getAll()).contains("Premier administrateur créé").doesNotContain(MOT_DE_PASSE);
    }

    @Test
    void neFaitRienQuandUnAdministrateurExisteDeja() {
        when(utilisateurDepot.existsByRole(Role.ADMIN)).thenReturn(true);

        boolean cree = creation("admin@odc.bf", "Fatou", "Sawadogo", MOT_DE_PASSE).creerSiAucunAdministrateur();

        assertThat(cree).isFalse();
        verify(utilisateurDepot, never()).save(any());
        verify(encodeur, never()).encode(any());
    }

    @Test
    void variablesVidesDonnentUnAvertissementSansCreation(CapturedOutput journaux) {
        when(utilisateurDepot.existsByRole(Role.ADMIN)).thenReturn(false);

        boolean cree = creation("", "", "", "").creerSiAucunAdministrateur();

        assertThat(cree).isFalse();
        verify(utilisateurDepot, never()).save(any());
        assertThat(journaux.getAll()).contains("WARN").contains("Aucun administrateur n'existe")
                .contains("ADMIN_EMAIL");
    }

    @Test
    void unMotDePasseDeMoinsDe8CaracteresEstRefuse(CapturedOutput journaux) {
        when(utilisateurDepot.existsByRole(Role.ADMIN)).thenReturn(false);

        boolean cree = creation("admin@odc.bf", "Fatou", "Sawadogo", "Court1").creerSiAucunAdministrateur();

        assertThat(cree).isFalse();
        verify(utilisateurDepot, never()).save(any());
        assertThat(journaux.getAll()).contains("au moins 8 caractères").doesNotContain("Court1");
    }

    @Test
    void uneAdresseDejaUtiliseeParUnParticipantEstRefusee() {
        when(utilisateurDepot.existsByRole(Role.ADMIN)).thenReturn(false);
        when(utilisateurDepot.existsByEmailIgnoreCase("awa@exemple.com")).thenReturn(true);

        boolean cree = creation("awa@exemple.com", "Awa", "Kaboré", MOT_DE_PASSE).creerSiAucunAdministrateur();

        assertThat(cree).isFalse();
        verify(utilisateurDepot, never()).save(any());
    }

    private CreationPremierAdministrateur creation(String email, String prenom, String nom, String motDePasse) {
        return new CreationPremierAdministrateur(utilisateurDepot, encodeur, email, prenom, nom, motDePasse);
    }
}
