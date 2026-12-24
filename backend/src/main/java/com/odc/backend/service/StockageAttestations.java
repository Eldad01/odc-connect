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

import com.odc.backend.entite.TypeFichier;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Stockage des attestations sur le disque (US 10, RG 13, RG 15).
 * Le type est verifie sur la signature des premiers octets du fichier, pas
 * seulement sur l'extension, et le fichier est range sous un nom aleatoire
 * (jamais le nom envoye par le participant).
 */
@Component
public class StockageAttestations {

    private static final Logger journal = LoggerFactory.getLogger(StockageAttestations.class);
    public static final long TAILLE_MAX = 10L * 1024 * 1024; // 10 Mo (contrainte de la migration V4)

    private static final byte[] SIGNATURE_PDF = { 0x25, 0x50, 0x44, 0x46, 0x2D };
    private static final byte[] SIGNATURE_PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };
    private static final byte[] SIGNATURE_JPG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };

    /** Informations d'une attestation une fois le fichier ecrit sur le disque. */
    public record FichierStocke(String nomOrigine, TypeFichier type, long taille, String emplacement) {
    }

    private final Path dossier;

    public StockageAttestations(@Value("${app.attestations.dossier:./donnees/attestations}") String dossier) {
        this.dossier = Paths.get(dossier).toAbsolutePath().normalize();
    }

    /**
     * Verifie puis enregistre le fichier sous un nom aleatoire. Leve une
     * RequeteInvalideException (400) si le fichier est vide, trop gros ou n'est
     * ni PDF, ni JPG, ni PNG.
     */
    public FichierStocke stocker(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw new RequeteInvalideException("Le fichier est vide.");
        }
        if (fichier.getSize() > TAILLE_MAX) {
            throw new RequeteInvalideException("Le fichier ne doit pas dépasser 10 Mo.");
        }
        byte[] contenu;
        try {
            contenu = fichier.getBytes();
        } catch (IOException e) {
            throw new RequeteInvalideException("Le fichier de l'attestation est illisible.");
        }
        if (contenu.length > TAILLE_MAX) {
            throw new RequeteInvalideException("Le fichier ne doit pas dépasser 10 Mo.");
        }

        TypeFichier type = detecterType(contenu);
        if (type == null) {
            throw new RequeteInvalideException("Le fichier doit être une attestation PDF, JPG ou PNG.");
        }
        String emplacement = UUID.randomUUID() + "." + extension(type);
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier)) {
            throw new IllegalStateException("Chemin d'attestation invalide.");
        }
        try {
            Files.createDirectories(dossier);
            Files.write(cible, contenu);
        } catch (IOException e) {
            throw new IllegalStateException("Impossible d'enregistrer l'attestation sur le disque.", e);
        }
        return new FichierStocke(nomOrigine(fichier.getOriginalFilename()), type, contenu.length, emplacement);
    }

    /**
     * Supprime le fichier apres la validation de la transaction (pour rester
     * coherent avec la base si elle est annulee). Hors transaction, supprime tout
     * de suite.
     */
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

    /** Supprime le fichier tout de suite, par exemple si l'enregistrement en base echoue. */
    public void supprimerImmediatement(String emplacement) {
        if (emplacement == null) {
            return;
        }
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier)) {
            journal.warn("Suppression refusee : emplacement d'attestation invalide");
            return;
        }
        try {
            Files.deleteIfExists(cible);
        } catch (IOException e) {
            journal.warn("Impossible de supprimer le fichier d'attestation {}", emplacement, e);
        }
    }

    /**
     * Retrouve le fichier d'une attestation deja enregistree, pour un
     * telechargement protege (RG 15). Verifie que l'emplacement reste dans le
     * dossier des attestations et que le fichier existe encore. Leve une
     * RessourceIntrouvableException (404) sinon.
     */
    public Resource charger(String emplacement) {
        if (emplacement == null || emplacement.isBlank()) {
            journal.warn("Fichier d'attestation introuvable : emplacement vide");
            throw new RessourceIntrouvableException("Le fichier de l'attestation est introuvable.");
        }
        Path cible = dossier.resolve(emplacement).normalize();
        if (!cible.startsWith(dossier) || cible.equals(dossier)
                || !Files.isRegularFile(cible) || !Files.isReadable(cible)) {
            journal.warn("Fichier d'attestation introuvable ou emplacement invalide");
            throw new RessourceIntrouvableException("Le fichier de l'attestation est introuvable.");
        }
        return new FileSystemResource(cible);
    }

    private static TypeFichier detecterType(byte[] contenu) {
        if (commencePar(contenu, SIGNATURE_PDF)) {
            return TypeFichier.PDF;
        }
        if (commencePar(contenu, SIGNATURE_PNG)) {
            return TypeFichier.PNG;
        }
        if (commencePar(contenu, SIGNATURE_JPG)) {
            return TypeFichier.JPG;
        }
        return null;
    }

    private static boolean commencePar(byte[] contenu, byte[] signature) {
        if (contenu.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (contenu[i] != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static String extension(TypeFichier type) {
        return switch (type) {
            case PDF -> "pdf";
            case JPG -> "jpg";
            case PNG -> "png";
        };
    }

    private static String nomOrigine(String nom) {
        if (nom == null) {
            return "attestation";
        }
        String nettoye = nom.replace('\\', '/');
        nettoye = nettoye.substring(nettoye.lastIndexOf('/') + 1).trim();
        if (nettoye.isEmpty()) {
            return "attestation";
        }
        return nettoye.length() > 255 ? nettoye.substring(0, 255) : nettoye;
    }
}
