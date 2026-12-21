package com.odc.backend.convertisseur;

import com.odc.backend.dto.FavoriReponse;
import com.odc.backend.entite.Favori;
import com.odc.backend.entite.Offre;

/** Passe de l'entité Favori au DTO renvoyé par l'API. */
public final class FavoriConvertisseur {

    private FavoriConvertisseur() {
    }

    public static FavoriReponse versReponse(Favori favori) {
        Offre offre = favori.getOffre();
        return new FavoriReponse(offre.getId(), offre.getTitre(), offre.getOrganisation(), offre.getDateLimite(),
                StatutAffiche.de(offre), favori.getDateAjout());
    }
}