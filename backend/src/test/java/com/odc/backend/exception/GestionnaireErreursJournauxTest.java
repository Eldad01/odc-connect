package com.odc.backend.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

/**
 * Un doublon refusé par la base ne doit jamais écrire la valeur refusée
 * (adresse e-mail, téléphone) dans les journaux : seulement le nom de la
 * contrainte.
 */
@ExtendWith(OutputCaptureExtension.class)
class GestionnaireErreursJournauxTest {

    private static final String MESSAGE_POSTGRESQL = "ERREUR: la valeur d'une clé dupliquée rompt la contrainte"
            + " unique « ux_utilisateur_telephone »\n  Détail : La clé « (telephone)=(+22670123456) » existe déjà."
            + " Clé « (email)=(awa@exemple.com) ».";

    private final GestionnaireErreurs gestionnaire = new GestionnaireErreurs();

    @Test
    void leJournalDonneLaContrainteSansLaValeurRefusee(CapturedOutput journaux) {
        DataIntegrityViolationException erreur = new DataIntegrityViolationException("doublon",
                new ConstraintViolationException("doublon", new SQLException(MESSAGE_POSTGRESQL),
                        "ux_utilisateur_telephone"));

        var reponse = gestionnaire.conflitBase(erreur);

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(journaux.getOut()).contains("ux_utilisateur_telephone")
                .doesNotContain("+22670123456").doesNotContain("awa@exemple.com");
    }

    @Test
    void sansNomDeContrainteLeJournalDonneSeulementLeTypeDErreur(CapturedOutput journaux) {
        DataIntegrityViolationException erreur = new DataIntegrityViolationException("doublon",
                new SQLException(MESSAGE_POSTGRESQL));

        gestionnaire.conflitBase(erreur);

        assertThat(journaux.getOut()).contains("SQLException")
                .doesNotContain("+22670123456").doesNotContain("awa@exemple.com");
    }
}
