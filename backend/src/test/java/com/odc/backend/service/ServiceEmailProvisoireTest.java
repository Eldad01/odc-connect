package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/** Journaux de la version provisoire des e-mails : ni adresse en clair, ni jeton par défaut. */
@ExtendWith(OutputCaptureExtension.class)
class ServiceEmailProvisoireTest {

    private static final String EMAIL = "awa.kabore@exemple.com";
    private static final String JETON = "JetonSecret123456789";
    private static final String LIEN = "http://localhost:4200/activation?token=" + JETON;

    private final Utilisateur awa = new Utilisateur("Kaboré", "Awa", EMAIL, Role.PARTICIPANT, StatutCompte.ACTIF);

    @Test
    void parDefautNiAdresseEnClairNiLienNiJeton(CapturedOutput sortie) {
        tousLesEnvois(new ServiceEmailProvisoire(false));

        assertThat(sortie.getAll()).contains("[E-MAIL PROVISOIRE] Invitation pour a***@exemple.com")
                .contains("Reinitialisation (administrateur) pour a***@exemple.com")
                .contains("Mot de passe oublie pour a***@exemple.com")
                .contains("Nouvelle offre 7 pour a***@exemple.com")
                .contains("Rappel pour l'offre 7 pour a***@exemple.com")
                .contains("Verification de la periode 9")
                .doesNotContain(EMAIL).doesNotContain(JETON).doesNotContain("token=");
    }

    @Test
    void avecLeReglageDeDeveloppementLeLienApparaitMaisPasLAdresse(CapturedOutput sortie) {
        tousLesEnvois(new ServiceEmailProvisoire(true));

        assertThat(sortie.getAll()).contains("Invitation pour a***@exemple.com : " + LIEN)
                .contains("Mot de passe oublie pour a***@exemple.com : " + LIEN)
                .doesNotContain(EMAIL);
    }

    @Test
    void masquerGardeLaPremiereLettreEtLeDomaine() {
        assertThat(ServiceEmailProvisoire.masquer("eldad@gmail.com")).isEqualTo("e***@gmail.com");
        assertThat(ServiceEmailProvisoire.masquer("pas-une-adresse")).isEqualTo("***");
        assertThat(ServiceEmailProvisoire.masquer(null)).isEqualTo("(adresse vide)");
    }

    private void tousLesEnvois(ServiceEmailProvisoire service) {
        Offre offre = new Offre("Stage", "Orange", "STAGE", "Description", "Java", "rh@exemple.com", awa);
        ReflectionTestUtils.setField(offre, "id", 7L);
        PeriodeParcours periode = org.mockito.Mockito.mock(PeriodeParcours.class);
        org.mockito.Mockito.when(periode.getId()).thenReturn(9L);
        service.envoyerInvitation(awa, LIEN);
        service.envoyerReinitialisationParAdministrateur(awa, LIEN);
        service.envoyerMotDePasseOublie(awa, LIEN);
        service.envoyerNouvelleOffre(awa, offre);
        service.envoyerRappel(awa, offre);
        service.reponseVerification(awa, periode);
    }
}
