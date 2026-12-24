package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.dto.LigneParticipantRefusee;
import com.odc.backend.dto.LigneParticipantValide;
import com.odc.backend.dto.ResultatLectureParticipants;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.exception.RequeteInvalideException;

/** Lecture et contrôle des fichiers d'importation de participants (US 01, tâche 2). */
@ExtendWith(MockitoExtension.class)
class LecteurFichierParticipantsTest {

    @Mock
    private FormationDepot formationDepot;

    private LecteurFichierParticipants lecteur;

    @BeforeEach
    void creerLecteur() {
        lecteur = new LecteurFichierParticipants(formationDepot);
    }

    @Test
    void litUnCsvAvecPointVirguleEtBomUtf8() {
        formationsConnues();
        String contenu = "\uFEFFnom;prenom;email;formation;statut\r\n"
                + "Kaboré;Awa;Awa@Exemple.COM;Développement web;terminee\r\n"
                + "Traoré;Moussa;moussa@exemple.com;Data analyst;EN_COURS\r\n";

        ResultatLectureParticipants resultat = lecteur.lire(fichierCsv("participants.csv", contenu));

        assertThat(resultat.lignesRefusees()).isEmpty();
        assertThat(resultat.lignesValides()).hasSize(2);
        LigneParticipantValide awa = resultat.lignesValides().get(0);
        assertThat(awa.ligne()).isEqualTo(2);
        assertThat(awa.nom()).isEqualTo("Kaboré");
        assertThat(awa.prenom()).isEqualTo("Awa");
        assertThat(awa.email()).isEqualTo("awa@exemple.com");
        assertThat(awa.formation()).isEqualTo("Développement web");
        assertThat(awa.statut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(resultat.lignesValides().get(1).ligne()).isEqualTo(3);
        assertThat(resultat.lignesValides().get(1).statut()).isEqualTo(StatutParcours.EN_COURS);

        verify(formationDepot, times(1)).findAllByOrderByIntituleAsc();
        verifyNoMoreInteractions(formationDepot);
    }

    @Test
    void litUnCsvAvecVirgule() {
        formationsConnues();
        String contenu = "nom,prenom,email,formation,statut\n"
                + "Sawadogo,Fatou,fatou@exemple.com,Design graphique,ABANDONNEE\n";

        ResultatLectureParticipants resultat = lecteur.lire(fichierCsv("participants.csv", contenu));

        assertThat(resultat.lignesRefusees()).isEmpty();
        assertThat(resultat.lignesValides()).singleElement().satisfies(ligne ->
                assertThat(ligne.statut()).isEqualTo(StatutParcours.ABANDONNEE));
        verifyNoMoreInteractions(formationDepot);
    }

    @Test
    void retourneUnResultatVidePourUnCsvQuiNeContientQueLEnTete() {
        String contenu = "nom;prenom;email;formation;statut\n";

        ResultatLectureParticipants resultat = lecteur.lire(fichierCsv("participants.csv", contenu));

        assertThat(resultat.lignesValides()).isEmpty();
        assertThat(resultat.lignesRefusees()).isEmpty();
        verifyNoInteractions(formationDepot);
    }

    @Test
    void refuseUnFichierVide() {
        MultipartFile fichier = new MockMultipartFile("fichier", "participants.csv", "text/csv", new byte[0]);

        assertThatThrownBy(() -> lecteur.lire(fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier est vide.");
        verifyNoInteractions(formationDepot);
    }

    @Test
    void litUnCsvProcheDeCinqMoAvecBeaucoupDeLignesSansErreurMemoireEtRapidement() {
        when(formationDepot.findAllByOrderByIntituleAsc())
                .thenReturn(List.of(new Formation("Développement web")));
        StringBuilder contenu = new StringBuilder("nom;prenom;email;formation;statut\n");
        // Chaque ligne contient un « é » (2 octets en UTF-8) : 5 000 000 caractères
        // donnent donc un fichier d'environ 5 075 000 octets, proche de 5 Mo.
        int tailleCible = 5_000_000;
        int nombreLignes = 0;
        while (contenu.length() < tailleCible) {
            nombreLignes++;
            contenu.append("Nom").append(nombreLignes)
                    .append(";Prenom").append(nombreLignes)
                    .append(";participant").append(nombreLignes).append("@exemple.com;Développement web;EN_COURS\n");
        }
        byte[] octets = contenu.toString().getBytes(StandardCharsets.UTF_8);
        assertThat(octets.length)
                .as("taille du fichier CSV (octets)")
                .isBetween(5_000_000, 5 * 1024 * 1024);

        long debut = System.nanoTime();
        ResultatLectureParticipants resultat = lecteur.lire(
                new MockMultipartFile("fichier", "gros-import.csv", "text/csv", octets));
        long dureeMs = (System.nanoTime() - debut) / 1_000_000;

        assertThat(resultat.lignesValides()).hasSize(nombreLignes);
        assertThat(resultat.lignesRefusees()).isEmpty();
        assertThat(dureeMs)
                .as("durée de lecture de %d lignes (ms)", nombreLignes)
                .isLessThan(10_000L);
        verify(formationDepot, times(1)).findAllByOrderByIntituleAsc();
    }

    @Test
    void accepteUnFichierDeCinqMoExactement() {
        when(formationDepot.findAllByOrderByIntituleAsc()).thenReturn(List.of(new Formation("Data analyst")));
        long limite = LecteurFichierParticipants.TAILLE_MAX_OCTETS;
        assertThat(limite).isEqualTo(5L * 1024 * 1024);
        StringBuilder contenu = new StringBuilder("nom;prenom;email;formation;statut\n");
        int nombreLignes = 0;
        while (contenu.length() < limite - 200) {
            nombreLignes++;
            contenu.append("Nom").append(nombreLignes).append(";Prenom").append(nombreLignes)
                    .append(";p").append(nombreLignes).append("@exemple.com;Data analyst;EN_COURS\n");
        }
        // dernière ligne complétée pour que le fichier fasse exactement 5 Mo (caractères ASCII)
        String fin = ";Derniere;derniere@exemple.com;Data analyst;EN_COURS\n";
        contenu.append("N".repeat((int) (limite - contenu.length() - fin.length()))).append(fin);
        nombreLignes++;
        byte[] octets = contenu.toString().getBytes(StandardCharsets.UTF_8);
        assertThat(octets.length).isEqualTo(limite);

        ResultatLectureParticipants resultat = lecteur.lire(
                new MockMultipartFile("fichier", "limite.csv", "text/csv", octets));

        assertThat(resultat.lignesValides()).hasSize(nombreLignes);
        assertThat(resultat.lignesRefusees()).isEmpty();
    }

    @Test
    void refuseUnFichierDePlusDeCinqMo() {
        byte[] tropGrand = new byte[(int) LecteurFichierParticipants.TAILLE_MAX_OCTETS + 1];
        MultipartFile fichier = new MockMultipartFile("fichier", "participants.csv", "text/csv", tropGrand);

        assertThatThrownBy(() -> lecteur.lire(fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier ne doit pas dépasser 5 Mo.");
        verifyNoInteractions(formationDepot);
    }

    @Test
    void refuseUnFormatQuiNEstNiCsvNiXlsx() {
        MultipartFile fichier = new MockMultipartFile("fichier", "participants.pdf", "application/pdf",
                "contenu".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> lecteur.lire(fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier doit être au format CSV ou XLSX.");
        verifyNoInteractions(formationDepot);
    }

    @Test
    void refuseUnMauvaisEnteteCsv() {
        String contenu = "nom;prenom;email;formation\n"
                + "Kaboré;Awa;awa@exemple.com;Développement web\n";

        assertThatThrownBy(() -> lecteur.lire(fichierCsv("participants.csv", contenu)))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("L'en-tête du fichier doit être : nom;prenom;email;formation;statut.");
        verifyNoInteractions(formationDepot);
    }

    @Test
    void refuseUnMauvaisEnteteXlsx() throws IOException {
        byte[] contenu = classeurXlsx(new String[][] {
                { "nom", "prenom", "email", "formation" },
                { "Kaboré", "Awa", "awa@exemple.com", "Développement web" }
        });

        assertThatThrownBy(() -> lecteur.lire(fichierXlsx(contenu)))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("L'en-tête du fichier doit être : nom;prenom;email;formation;statut.");
        verifyNoInteractions(formationDepot);
    }

    @Test
    void refuseUnXlsxIllisible() {
        MultipartFile fichier = new MockMultipartFile("fichier", "participants.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "ce n'est pas un classeur".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> lecteur.lire(fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier XLSX est illisible ou corrompu.");
        verifyNoInteractions(formationDepot);
    }

    @Test
    void refuseLesLignesEnErreurEtDonneLeurNumeroEtLeurMotif() {
        formationsConnues();
        String contenu = "nom;prenom;email;formation;statut\n"
                + "Kaboré;Awa;awa@exemple.com;Développement web;TERMINEE\n"
                + ";Moussa;moussa@exemple.com;Data analyst;EN_COURS\n"
                + "Traoré;Fatou;pas-un-email;Data analyst;EN_COURS\n"
                + "Sawadogo;Issa;issa@exemple.com;Formation inconnue;EN_COURS\n"
                + "Ouédraogo;Awa;awa2@exemple.com;Data analyst;TERMINE\n"
                + "Kaboré;Awa;AWA@EXEMPLE.COM;Développement web;TERMINEE\n"
                + "Zongo;Paul;paul@exemple.com;Data analyst;EN_COURS;colonne en trop\n";

        ResultatLectureParticipants resultat = lecteur.lire(fichierCsv("participants.csv", contenu));

        assertThat(resultat.lignesValides()).extracting(LigneParticipantValide::email)
                .containsExactly("awa@exemple.com");
        assertThat(resultat.lignesRefusees()).extracting(LigneParticipantRefusee::ligne)
                .containsExactly(3, 4, 5, 6, 7, 8);
        assertThat(resultat.lignesRefusees()).extracting(LigneParticipantRefusee::motif)
                .containsExactly(
                        "Champs vides : nom.",
                        "Adresse e-mail invalide.",
                        "Formation inconnue : Formation inconnue.",
                        "Statut inconnu : TERMINE (attendu EN_COURS, TERMINEE ou ABANDONNEE).",
                        "Doublon dans le fichier : l'e-mail figure déjà à la ligne 2.",
                        "La ligne contient trop de colonnes.");
        verify(formationDepot, times(1)).findAllByOrderByIntituleAsc();
        verifyNoMoreInteractions(formationDepot);
    }

    @Test
    void litUnXlsxValideEtSignaleLesLignesEnErreur() throws IOException {
        formationsConnues();
        byte[] contenu = classeurXlsx(new String[][] {
                { "nom", "prenom", "email", "formation", "statut" },
                { "Kaboré", "Awa", "awa@exemple.com", "Développement web", "terminee" },
                { "Traoré", "Moussa", "moussa@exemple.com", "Data analyst", "inconnu" }
        });

        ResultatLectureParticipants resultat = lecteur.lire(fichierXlsx(contenu));

        assertThat(resultat.lignesValides()).singleElement().satisfies(ligne -> {
            assertThat(ligne.ligne()).isEqualTo(2);
            assertThat(ligne.nom()).isEqualTo("Kaboré");
            assertThat(ligne.prenom()).isEqualTo("Awa");
            assertThat(ligne.email()).isEqualTo("awa@exemple.com");
            assertThat(ligne.formation()).isEqualTo("Développement web");
            assertThat(ligne.statut()).isEqualTo(StatutParcours.TERMINEE);
        });
        assertThat(resultat.lignesRefusees()).containsExactly(new LigneParticipantRefusee(
                3, "Statut inconnu : inconnu (attendu EN_COURS, TERMINEE ou ABANDONNEE)."));
        verifyNoMoreInteractions(formationDepot);
    }

    private void formationsConnues() {
        when(formationDepot.findAllByOrderByIntituleAsc()).thenReturn(List.of(
                new Formation("Data analyst"),
                new Formation("Développement web"),
                new Formation("Design graphique")));
    }

    private MultipartFile fichierCsv(String nom, String contenu) {
        return new MockMultipartFile("fichier", nom, "text/csv", contenu.getBytes(StandardCharsets.UTF_8));
    }

    private MultipartFile fichierXlsx(byte[] contenu) {
        return new MockMultipartFile("fichier", "participants.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", contenu);
    }

    private byte[] classeurXlsx(String[][] lignes) throws IOException {
        try (XSSFWorkbook classeur = new XSSFWorkbook(); ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
            Sheet feuille = classeur.createSheet("Participants");
            for (int i = 0; i < lignes.length; i++) {
                Row ligne = feuille.createRow(i);
                for (int j = 0; j < lignes[i].length; j++) {
                    ligne.createCell(j).setCellValue(lignes[i][j]);
                }
            }
            classeur.write(sortie);
            return sortie.toByteArray();
        }
    }
}
