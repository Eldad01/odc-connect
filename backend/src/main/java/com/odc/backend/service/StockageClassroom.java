package com.odc.backend.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Stockage des PDF du Classroom (V13), hors de la base, avec les mêmes contrôles
 * que les attestations : 10 Mo au plus, type vérifié sur le contenu (signature
 * « %PDF- »), nom aléatoire sur le disque, nom d'origine nettoyé.
 */
@Component
public class StockageClassroom {

    public static final long TAILLE_MAX = 10L * 1024 * 1024; // 10 Mo (contrainte de la migration V13)

    private static final byte[] SIGNATURE_PDF = { 0x25, 0x50, 0x44, 0x46, 0x2D };
    private static final Logger journal = LoggerFactory.getLogger(StockageClassroom.class);

    /** PDF enregistré sur le disque. */
    public record PdfStocke(String nomOrigine, long taille, String emplacement) {
    }

    private final Path dossier;

    public StockageClassroom(@Value("${app.classroom.dossier:./donnees/classroom}") String dossier) {
        this.dossier = Paths.get(dossier).toAbsolutePath().normalize();
    }

    /**
     * Vérifie puis enregistre le PDF sous un nom aléatoire. 400 si le fichier est
     * vide, dépasse 10 Mo ou n'est pas un PDF. Si la transaction en cours est
     * annulée, le fichier est effacé.
     */
    public PdfStocke stocker(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw new RequeteInvalideException("Le fichier PDF est vide.");
        }
        if (fichier.getSize() > TAILLE_MAX) {
            throw new RequeteInvalideException("Le PDF ne doit pas dépasser 10 Mo.");
        }
        byte[] contenu;
        try {
            contenu = fichier.getBytes();
        } catch (IOException e) {
            throw new RequeteInvalideException("Le fichier PDF est illisible.");
        }
        if (contenu.length > TAILLE_MAX) {
            throw new RequeteInvalideException("Le PDF ne doit pas dépasser 10 Mo.");
        }
        if (!estUnPdf(contenu)) {
            throw new RequeteInvalideException("Le fichier de la ressource doit être un PDF.");
        }
        String emplacement = UUID.randomUUID() + ".pdf";
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier)) {
            throw new IllegalStateException("Chemin de PDF invalide.");
        }
        try {
            Files.createDirectories(dossier);
            Files.write(cible, contenu);
        } catch (IOException e) {
            throw new IllegalStateException("Impossible d'enregistrer le PDF de la ressource sur le disque.", e);
        }
        supprimerSiAnnulation(emplacement);
        return new PdfStocke(nomOrigine(fichier.getOriginalFilename()), contenu.length, emplacement);
    }

    /** Efface le fichier après la validation de la transaction (tout de suite hors transaction). */
    public void supprimerApresCommit(String emplacement) {
        if (emplacement == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    supprimerImmediatement(emplacement);
                }
            });
        } else {
            supprimerImmediatement(emplacement);
        }
    }

    /** Retrouve le fichier d'un PDF enregistré ; 404 s'il n'existe plus. */
    public Resource charger(String emplacement) {
        if (emplacement == null || emplacement.isBlank()) {
            throw new RessourceIntrouvableException("Cette ressource n'a pas de PDF.");
        }
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier) || cible.equals(dossier)
                || !Files.isRegularFile(cible) || !Files.isReadable(cible)) {
            journal.warn("PDF de ressource introuvable ou emplacement invalide");
            throw new RessourceIntrouvableException("Le PDF de la ressource est introuvable.");
        }
        return new FileSystemResource(cible);
    }

    void supprimerImmediatement(String emplacement) {
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier)) {
            journal.warn("Suppression refusée : emplacement de PDF invalide");
            return;
        }
        try {
            Files.deleteIfExists(cible);
        } catch (IOException e) {
            journal.warn("Impossible de supprimer le PDF de ressource {}", emplacement, e);
        }
    }

    /** Si la transaction est annulée (ressource refusée), le fichier écrit n'a plus de raison d'exister. */
    private void supprimerSiAnnulation(String emplacement) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int statut) {
                if (statut != STATUS_COMMITTED) {
                    supprimerImmediatement(emplacement);
                }
            }
        });
    }

    private static boolean estUnPdf(byte[] contenu) {
        if (contenu.length < SIGNATURE_PDF.length) {
            return false;
        }
        for (int i = 0; i < SIGNATURE_PDF.length; i++) {
            if (contenu[i] != SIGNATURE_PDF[i]) {
                return false;
            }
        }
        return true;
    }

    /** Nom d'origine sans chemin, sans caractères de contrôle ni guillemets, 255 caractères au plus. */
    static String nomOrigine(String nom) {
        String nettoye = nom == null ? "" : nom.replace('\\', '/');
        nettoye = nettoye.substring(nettoye.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (nettoye.isEmpty() || ".".equals(nettoye) || "..".equals(nettoye)) {
            return "ressource.pdf";
        }
        return nettoye.length() > 255 ? nettoye.substring(0, 255) : nettoye;
    }
}
