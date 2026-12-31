package com.odc.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.exception.RequeteInvalideException;

/**
 * Fichiers PDF joints aux publications (V19), dans le même dossier que leurs
 * images (app.publications.dossier) : 10 Mo au plus, type vérifié sur le contenu
 * (signature « %PDF- »), nom aléatoire sur le disque, nom d'origine nettoyé.
 */
@Component
public class StockagePdfPublications {

    public static final long TAILLE_MAX = 10L * 1024 * 1024; // 10 Mo (contrainte de la migration V19)

    private static final byte[] SIGNATURE_PDF = { 0x25, 0x50, 0x44, 0x46, 0x2D };

    /** PDF enregistré sur le disque. */
    public record PdfStocke(String nomOrigine, long taille, String emplacement) {
    }

    private final DossierFichiers dossier;

    public StockagePdfPublications(@Value("${app.publications.dossier:./donnees/publications}") String dossier) {
        this.dossier = new DossierFichiers(dossier);
    }

    /** Vérifie puis enregistre le PDF ; 400 s'il est vide, dépasse 10 Mo ou n'est pas un PDF. */
    public PdfStocke stocker(MultipartFile fichier) {
        byte[] contenu = DossierFichiers.lire(fichier, TAILLE_MAX, "Le fichier PDF est vide.",
                "Le fichier ne doit pas dépasser 10 Mo.");
        if (!commencePar(contenu, SIGNATURE_PDF)) {
            throw new RequeteInvalideException("Le fichier joint doit être un PDF.");
        }
        String emplacement = dossier.ecrire(contenu, "pdf");
        return new PdfStocke(nomOrigine(fichier.getOriginalFilename()), contenu.length, emplacement);
    }

    public Resource charger(String emplacement) {
        return dossier.charger(emplacement, "Le fichier de la publication est introuvable.");
    }

    public void supprimerApresCommit(String emplacement) {
        dossier.supprimerApresCommit(emplacement);
    }

    /** Nom d'origine sans chemin, sans caractères de contrôle ni guillemets, 255 caractères au plus. */
    static String nomOrigine(String nom) {
        String nettoye = nom == null ? "" : nom.replace('\\', '/');
        nettoye = nettoye.substring(nettoye.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (nettoye.isEmpty() || ".".equals(nettoye) || "..".equals(nettoye)) {
            return "document.pdf";
        }
        return nettoye.length() > 255 ? nettoye.substring(0, 255) : nettoye;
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
}
