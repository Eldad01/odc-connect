package com.odc.backend.convertisseur;

import java.util.List;

import com.odc.backend.dto.GroupeDetailReponse;
import com.odc.backend.dto.GroupeReponse;
import com.odc.backend.dto.MembreGroupeReponse;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Utilisateur;

/** Passe des entités Groupe et MembreGroupe aux DTO renvoyés par l'API (jamais d'e-mail). */
public final class GroupeConvertisseur {

    private GroupeConvertisseur() {
    }

    public static GroupeReponse versReponse(Groupe groupe, long nombreMembres, long nombreEnLigne,
            RoleGroupe monRole) {
        return new GroupeReponse(groupe.getId(), groupe.getIntitule(),
                FormationConvertisseur.versReponse(groupe.getFormation()), nombreMembres, nombreEnLigne, monRole);
    }

    public static GroupeDetailReponse versDetail(Groupe groupe, long nombreMembres, long nombreEnLigne,
            RoleGroupe monRole, List<MembreGroupeReponse> encadrement) {
        return new GroupeDetailReponse(groupe.getId(), groupe.getIntitule(),
                FormationConvertisseur.versReponse(groupe.getFormation()), groupe.getDescription(),
                groupe.getDateCreation(), nombreMembres, nombreEnLigne, monRole, encadrement);
    }

    /** avecStatut : vrai pour l'administrateur, qui voit le statut du compte. */
    public static MembreGroupeReponse versMembre(MembreGroupe membre, boolean enLigne, boolean avecStatut) {
        Utilisateur utilisateur = membre.getUtilisateur();
        return new MembreGroupeReponse(utilisateur.getId(), utilisateur.getNom(), utilisateur.getPrenom(),
                membre.getRole(), enLigne, membre.getDateAdhesion(), avecStatut ? utilisateur.getStatut() : null);
    }
}
