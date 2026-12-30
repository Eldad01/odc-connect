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

import com.odc.backend.entite.TypeImage;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Stockage des images des publications (V11), hors de la base, avec les mêmes
 * contrôles que les attestations : 5 Mo au plus, type reconnu sur le contenu
 * (JPG, PNG ou WebP), nom aléatoire sur le disque.
 */
@Component
public class StockageImagesPublications {

    public static final long TAILLE_MAX = 5L * 1024 * 1024; // 5 Mo (contrainte de la migration V11)

    private static final byte[] SIGNATURE_PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };
    private static final byte[] SIGNATURE_JPG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
    private static final byte[] SIGNATURE_RIFF = { 0x52, 0x49, 0x46, 0x46 }; // « RIFF »
    private static final byte[] SIGNATURE_WEBP = { 0x57, 0x45, 0x42, 0x50 }; // « WEBP », à l'octet 8
    private static final Logger journal = LoggerFactory.getLogger(StockageImagesPublications.class);

    /** Image enregistrée sur le disque. */
    public record ImageStockee(String nomOrigine, TypeImage type, long taille, String emplacement) {
    }

    private final Path dossier;

    public StockageImagesPublications(@Value("${app.publications.dossier:./donnees/publications}") String dossier) {
        this.dossier = Paths.get(dossier).toAbsolutePath().normalize();
    }

    /**
     * Vérifie puis enregistre l'image sous un nom aléatoire. 400 si elle est vide,
     * dépasse 5 Mo ou n'est ni JPG, ni PNG, ni WebP. Si la transaction en cours est
     * annulée, le fichier est effacé.
     */
    public ImageStockee stocker(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw new RequeteInvalideException("L'image est vide.");
        }
        if (fichier.getSize() > TAILLE_MAX) {
            throw new RequeteInvalideException("L'image ne doit pas dépasser 5 Mo.");
        }
        byte[] contenu;
        try {
            contenu = fichier.getBytes();
        } catch (IOException e) {
            throw new RequeteInvalideException("L'image est illisible.");
        }
        if (contenu.length > TAILLE_MAX) {
            throw new RequeteInvalideException("L'image ne doit pas dépasser 5 Mo.");
        }
        TypeImage type = detecterType(contenu);
        if (type == null) {
            throw new RequeteInvalideException("L'image doit être au format JPG, PNG ou WebP.");
        }
        String emplacement = UUID.randomUUID() + "." + type.name().toLowerCase();
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier)) {
            throw new IllegalStateException("Chemin d'image invalide.");
        }
        try {
            Files.createDirectories(dossier);
            Files.write(cible, contenu);
        } catch (IOException e) {
            throw new IllegalStateException("Impossible d'enregistrer l'image sur le disque.", e);
        }
        supprimerSiAnnulation(emplacement);
        return new ImageStockee(nomOrigine(fichier.getOriginalFilename()), type, contenu.length, emplacement);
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

    /** Retrouve le fichier d'une image enregistrée ; 404 s'il n'existe plus. */
    public Resource charger(String emplacement) {
        if (emplacement == null || emplacement.isBlank()) {
            throw new RessourceIntrouvableException("Cette publication n'a pas d'image.");
        }
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier) || cible.equals(dossier)
                || !Files.isRegularFile(cible) || !Files.isReadable(cible)) {
            journal.warn("Image de publication introuvable ou emplacement invalide");
            throw new RessourceIntrouvableException("L'image de la publication est introuvable.");
        }
        return new FileSystemResource(cible);
    }

    void supprimerImmediatement(String emplacement) {
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier)) {
            journal.warn("Suppression refusée : emplacement d'image invalide");
            return;
        }
        try {
            Files.deleteIfExists(cible);
        } catch (IOException e) {
            journal.warn("Impossible de supprimer l'image {}", emplacement, e);
        }
    }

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

    static TypeImage detecterType(byte[] contenu) {
        if (commencePar(contenu, SIGNATURE_PNG, 0)) {
            return TypeImage.PNG;
        }
        if (commencePar(contenu, SIGNATURE_JPG, 0)) {
            return TypeImage.JPG;
        }
        if (commencePar(contenu, SIGNATURE_RIFF, 0) && commencePar(contenu, SIGNATURE_WEBP, 8)) {
            return TypeImage.WEBP;
        }
        return null;
    }

    private static boolean commencePar(byte[] contenu, byte[] signature, int decalage) {
        if (contenu.length < decalage + signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (contenu[decalage + i] != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static String nomOrigine(String nom) {
        String nettoye = nom == null ? "" : nom.replace('\\', '/');
        nettoye = nettoye.substring(nettoye.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (nettoye.isEmpty() || ".".equals(nettoye) || "..".equals(nettoye)) {
            return "image";
        }
        return nettoye.length() > 255 ? nettoye.substring(0, 255) : nettoye;
    }
}
