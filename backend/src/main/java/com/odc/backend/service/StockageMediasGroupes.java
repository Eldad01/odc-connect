package com.odc.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.entite.TypeImage;
import com.odc.backend.exception.RequeteInvalideException;

/**
 * Images des groupes (V19) : bannière et photos de la galerie, dans
 * app.groupes.dossier. Mêmes contrôles que les images des publications : 5 Mo au
 * plus, type reconnu sur le contenu (JPG, PNG ou WebP), nom aléatoire sur le disque.
 */
@Component
public class StockageMediasGroupes {

    public static final long TAILLE_MAX = 5L * 1024 * 1024; // 5 Mo (contrainte de la migration V19)

    /** Image enregistrée sur le disque. */
    public record ImageStockee(String nomOrigine, TypeImage type, long taille, String emplacement) {
    }

    private final DossierFichiers dossier;

    public StockageMediasGroupes(@Value("${app.groupes.dossier:./donnees/groupes}") String dossier) {
        this.dossier = new DossierFichiers(dossier);
    }

    /** Vérifie puis enregistre l'image ; 400 si elle est vide, dépasse 5 Mo ou n'est ni JPG, ni PNG, ni WebP. */
    public ImageStockee stocker(MultipartFile fichier) {
        byte[] contenu = DossierFichiers.lire(fichier, TAILLE_MAX, "L'image est vide.",
                "L'image ne doit pas dépasser 5 Mo.");
        TypeImage type = StockageImagesPublications.detecterType(contenu);
        if (type == null) {
            throw new RequeteInvalideException("L'image doit être au format JPG, PNG ou WebP.");
        }
        String emplacement = dossier.ecrire(contenu, type.name().toLowerCase());
        return new ImageStockee(nomOrigine(fichier.getOriginalFilename()), type, contenu.length, emplacement);
    }

    public Resource charger(String emplacement) {
        return dossier.charger(emplacement, "L'image est introuvable.");
    }

    public void supprimerApresCommit(String emplacement) {
        dossier.supprimerApresCommit(emplacement);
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
