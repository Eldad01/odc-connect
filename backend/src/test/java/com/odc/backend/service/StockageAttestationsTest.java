package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.entite.TypeFichier;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.StockageAttestations.FichierStocke;

/** Verification du contenu et stockage disque des attestations (US 10, RG 13). */
class StockageAttestationsTest {

    private static final byte[] ENTETE_PDF = "%PDF-1.7\n".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] ENTETE_PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };
    private static final byte[] ENTETE_JPG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 };

    @TempDir
    Path dossier;

    @Test
    void enregistreUnPdfSousUnNomAleatoireDifferantDuNomEnvoye() throws Exception {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        byte[] contenu = avecEntete(ENTETE_PDF, 1024);
        MultipartFile fichier = new MockMultipartFile("fichier", "C:\\fakepath\\mon attestation.pdf",
                "application/pdf", contenu);

        FichierStocke stocke = stockage.stocker(fichier);

        assertThat(stocke.type()).isEqualTo(TypeFichier.PDF);
        assertThat(stocke.taille()).isEqualTo(1024);
        assertThat(stocke.nomOrigine()).isEqualTo("mon attestation.pdf");
        assertThat(stocke.emplacement()).endsWith(".pdf").doesNotContain("attestation");
        Path cible = dossier.resolve(stocke.emplacement());
        assertThat(cible).exists();
        assertThat(Files.readAllBytes(cible)).isEqualTo(contenu);
    }

    @Test
    void accepteLesSignaturesPngEtJpg() {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());

        FichierStocke png = stockage.stocker(new MockMultipartFile("fichier", "photo.png",
                "image/png", avecEntete(ENTETE_PNG, 64)));
        FichierStocke jpg = stockage.stocker(new MockMultipartFile("fichier", "photo.jpg",
                "image/jpeg", avecEntete(ENTETE_JPG, 64)));

        assertThat(png.type()).isEqualTo(TypeFichier.PNG);
        assertThat(png.emplacement()).endsWith(".png");
        assertThat(jpg.type()).isEqualTo(TypeFichier.JPG);
        assertThat(jpg.emplacement()).endsWith(".jpg");
    }

    @Test
    void detecteLeTypeSurLeContenuMemeSiLExtensionMent() {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        byte[] contenu = avecEntete(ENTETE_PNG, 32);

        FichierStocke stocke = stockage.stocker(new MockMultipartFile("fichier", "attestation.pdf",
                "application/pdf", contenu));

        assertThat(stocke.type()).isEqualTo(TypeFichier.PNG);
        assertThat(stocke.nomOrigine()).isEqualTo("attestation.pdf");
        assertThat(stocke.emplacement()).endsWith(".png");
    }

    @Test
    void refuseUnFauxPdfDontLeContenuNEstPasReconnu() {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        MultipartFile fichier = new MockMultipartFile("fichier", "attestation.pdf", "application/pdf",
                "ceci n'est pas un pdf".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> stockage.stocker(fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier doit être une attestation PDF, JPG ou PNG.");
        assertThat(dossier).isEmptyDirectory();
    }

    @Test
    void refuseUnFichierVide() {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        MultipartFile vide = new MockMultipartFile("fichier", "attestation.pdf", "application/pdf", new byte[0]);

        assertThatThrownBy(() -> stockage.stocker(vide))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier est vide.");
    }

    @Test
    void laLimiteDesAttestationsEstDeDixMo() {
        assertThat(StockageAttestations.TAILLE_MAX).isEqualTo(10L * 1024 * 1024);
    }

    @Test
    void refuseUnFichierDePlusDeDixMo() {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        byte[] tropGros = avecEntete(ENTETE_PDF, (int) StockageAttestations.TAILLE_MAX + 1);
        MultipartFile fichier = new MockMultipartFile("fichier", "attestation.pdf", "application/pdf", tropGros);

        assertThatThrownBy(() -> stockage.stocker(fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier ne doit pas dépasser 10 Mo.");
        assertThat(dossier).isEmptyDirectory();
    }

    @Test
    void accepteUnFichierDeDixMoExactement() {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        byte[] limite = avecEntete(ENTETE_PDF, (int) StockageAttestations.TAILLE_MAX);
        MultipartFile fichier = new MockMultipartFile("fichier", "attestation.pdf", "application/pdf", limite);

        FichierStocke stocke = stockage.stocker(fichier);

        assertThat(stocke.taille()).isEqualTo(StockageAttestations.TAILLE_MAX);
        assertThat(dossier.resolve(stocke.emplacement())).exists();
    }

    @Test
    void supprimeLeFichierImmediatement() {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        FichierStocke stocke = stockage.stocker(new MockMultipartFile("fichier", "attestation.pdf",
                "application/pdf", avecEntete(ENTETE_PDF, 32)));

        stockage.supprimerImmediatement(stocke.emplacement());

        assertThat(dossier.resolve(stocke.emplacement())).doesNotExist();
    }

    @Test
    void supprimeLeFichierApresCommitEtPasAvant() throws Exception {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        FichierStocke stocke = stockage.stocker(new MockMultipartFile("fichier", "attestation.pdf",
                "application/pdf", avecEntete(ENTETE_PDF, 32)));
        Path cible = dossier.resolve(stocke.emplacement());

        TransactionSynchronizationManager.initSynchronization();
        try {
            stockage.supprimerApresCommit(stocke.emplacement());
            assertThat(cible).exists();

            List<TransactionSynchronization> synchronisations = new ArrayList<>(
                    TransactionSynchronizationManager.getSynchronizations());
            synchronisations.forEach(TransactionSynchronization::afterCommit);
            assertThat(cible).doesNotExist();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void supprimeToutDeSuiteHorsTransaction() {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        FichierStocke stocke = stockage.stocker(new MockMultipartFile("fichier", "attestation.pdf",
                "application/pdf", avecEntete(ENTETE_PDF, 32)));

        stockage.supprimerApresCommit(stocke.emplacement());

        assertThat(dossier.resolve(stocke.emplacement())).doesNotExist();
    }

    @Test
    void ignoreUnEmplacementQuiSortiraitDuDossier() throws Exception {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        Path voisin = dossier.resolveSibling("fichier-voisin-" + System.nanoTime() + ".txt");
        Files.writeString(voisin, "a conserver");

        stockage.supprimerImmediatement("../" + voisin.getFileName());

        assertThat(voisin).exists();
        Files.deleteIfExists(voisin);
    }

    @Test
    void chargeUnFichierDejaEnregistre() throws Exception {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        byte[] contenu = avecEntete(ENTETE_PDF, 128);
        FichierStocke stocke = stockage.stocker(new MockMultipartFile("fichier", "attestation.pdf",
                "application/pdf", contenu));

        Resource fichier = stockage.charger(stocke.emplacement());

        assertThat(fichier.exists()).isTrue();
        assertThat(fichier.contentLength()).isEqualTo(contenu.length);
        assertThat(fichier.getContentAsByteArray()).isEqualTo(contenu);
    }

    @Test
    void chargerRefuseUnEmplacementVideAbsentOuQuiSortDuDossier() throws Exception {
        StockageAttestations stockage = new StockageAttestations(dossier.toString());
        Path voisin = dossier.resolveSibling("fichier-voisin-" + System.nanoTime() + ".pdf");
        Files.writeString(voisin, "%PDF-1.7");
        try {
            assertThatThrownBy(() -> stockage.charger(null))
                    .isInstanceOf(RessourceIntrouvableException.class)
                    .hasMessage("Le fichier de l'attestation est introuvable.");
            assertThatThrownBy(() -> stockage.charger("  "))
                    .isInstanceOf(RessourceIntrouvableException.class)
                    .hasMessage("Le fichier de l'attestation est introuvable.");
            assertThatThrownBy(() -> stockage.charger("fichier-absent.pdf"))
                    .isInstanceOf(RessourceIntrouvableException.class)
                    .hasMessage("Le fichier de l'attestation est introuvable.");
            assertThatThrownBy(() -> stockage.charger("../" + voisin.getFileName()))
                    .isInstanceOf(RessourceIntrouvableException.class)
                    .hasMessage("Le fichier de l'attestation est introuvable.");
        } finally {
            Files.deleteIfExists(voisin);
        }
    }

    private static byte[] avecEntete(byte[] entete, int taille) {
        byte[] contenu = new byte[taille];
        System.arraycopy(entete, 0, contenu, 0, Math.min(entete.length, taille));
        return contenu;
    }
}
