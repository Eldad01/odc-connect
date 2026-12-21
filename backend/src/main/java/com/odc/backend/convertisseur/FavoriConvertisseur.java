package com.odc.backend.convertisseur;

import java.time.LocalDateTime;

import com.odc.backend.dto.FavoriReponse;
import com.odc.backend.entite.Favori;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;

/** Passe de l'entité Favori au DTO renvoyé par l'API. */
public final class FavoriConvertisseur {

    private FavoriConvertisseur() {
    }

    public static FavoriReponse versReponse(Favori favori) {
        Offre offre = favori.getOffre();
        return new FavoriReponse(offre.getId(), offre.getTitre(), offre.getOrganisation(), offre.getDateLimite(),
                statutAffiche(offre), favori.getDateAjout());
    }

    /**
     * Une offre encore ACTIVE dont la date limite est passée est affichée EXPIREE
     * (RG 06).
     */
    private static StatutOffre statutAffiche(Offre offre) {
        if (offre.getStatut() == StatutOffre.ACTIVE && offre.getDateLimite() != null
                && offre.getDateLimite().isBefore(LocalDateTime.now())) {
            return StatutOffre.EXPIREE;
        }
        return offre.getStatut();
    }
}