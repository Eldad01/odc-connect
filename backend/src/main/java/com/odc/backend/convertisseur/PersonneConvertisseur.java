package com.odc.backend.convertisseur;

import com.odc.backend.dto.PersonneReponse;
import com.odc.backend.entite.Utilisateur;

/** Passe d'un utilisateur à sa version publique, sans adresse e-mail. */
public final class PersonneConvertisseur {

    private PersonneConvertisseur() {
    }

    public static PersonneReponse versReponse(Utilisateur utilisateur) {
        return utilisateur == null ? null
                : new PersonneReponse(utilisateur.getId(), utilisateur.getNom(), utilisateur.getPrenom());
    }
}
