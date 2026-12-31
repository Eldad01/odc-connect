package com.odc.backend.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Un dossier de fichiers sur le disque (lot 14), avec les mêmes règles que les
 * autres stockages : nom aléatoire, chemin toujours à l'intérieur du dossier,
 * fichier effacé si la transaction est annulée, et effacement d'un ancien fichier
 * seulement après la validation.
 */
class DossierFichiers {

    private static final Logger journal = LoggerFactory.getLogger(DossierFichiers.class);

    private final Path dossier;

    DossierFichiers(String dossier) {
        this.dossier = Paths.get(dossier).toAbsolutePath().normalize();
    }

    /** Écrit le contenu sous un nom aléatoire ; renvoie ce nom (l'emplacement). */
    String ecrire(byte[] contenu, String extension) {
        String emplacement = UUID.randomUUID() + "." + extension;
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier)) {
            throw new IllegalStateException("Chemin de fichier invalide.");
        }
        try {
            Files.createDirectories(dossier);
            Files.write(cible, contenu);
        } catch (IOException e) {
            throw new IllegalStateException("Impossible d'enregistrer le fichier sur le disque.", e);
        }
        supprimerSiAnnulation(emplacement);
        return emplacement;
    }

    /** Le fichier enregistré ; 404 avec ce message s'il n'existe plus. */
    Resource charger(String emplacement, String messageIntrouvable) {
        if (emplacement == null || emplacement.isBlank()) {
            throw new RessourceIntrouvableException(messageIntrouvable);
        }
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier) || cible.equals(dossier)
                || !Files.isRegularFile(cible) || !Files.isReadable(cible)) {
            journal.warn("Fichier introuvable ou emplacement invalide");
            throw new RessourceIntrouvableException(messageIntrouvable);
        }
        return new FileSystemResource(cible);
    }

    /** Efface le fichier après la validation de la transaction (tout de suite hors transaction). */
    void supprimerApresCommit(String emplacement) {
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

    void supprimerImmediatement(String emplacement) {
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier) || cible.equals(dossier)) {
            journal.warn("Suppression refusée : emplacement de fichier invalide");
            return;
        }
        try {
            Files.deleteIfExists(cible);
        } catch (IOException e) {
            journal.warn("Impossible de supprimer le fichier {}", emplacement, e);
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

    /** Lit le fichier envoyé ; 400 s'il est vide, trop lourd ou illisible. */
    static byte[] lire(MultipartFile fichier, long tailleMax, String vide,
            String tropLourd) {
        if (fichier == null || fichier.isEmpty()) {
            throw new RequeteInvalideException(vide);
        }
        if (fichier.getSize() > tailleMax) {
            throw new RequeteInvalideException(tropLourd);
        }
        byte[] contenu;
        try {
            contenu = fichier.getBytes();
        } catch (IOException e) {
            throw new RequeteInvalideException("Le fichier est illisible.");
        }
        if (contenu.length > tailleMax) {
            throw new RequeteInvalideException(tropLourd);
        }
        return contenu;
    }
}
