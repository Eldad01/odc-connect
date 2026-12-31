package com.odc.backend.convertisseur;

import java.util.List;

import com.odc.backend.dto.GroupeDetailReponse;
import com.odc.backend.dto.ImageGroupeReponse;
import com.odc.backend.dto.VideoGroupeReponse;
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
        return versDetail(groupe, nombreMembres, nombreEnLigne, monRole, encadrement, null);
    }

    /** Détail avec les médias du groupe (lot 14) ; medias null : aucun média. */
    public static GroupeDetailReponse versDetail(Groupe groupe, long nombreMembres, long nombreEnLigne,
            RoleGroupe monRole, List<MembreGroupeReponse> encadrement, MediasGroupe medias) {
        MediasGroupe m = medias == null ? MediasGroupe.AUCUN : medias;
        return new GroupeDetailReponse(groupe.getId(), groupe.getIntitule(),
                FormationConvertisseur.versReponse(groupe.getFormation()), groupe.getDescription(),
                groupe.getDateCreation(), nombreMembres, nombreEnLigne, monRole, encadrement, m.banniere(),
                m.video(), m.nombrePhotos(), m.nombreRessources());
    }

    /** Médias d'un groupe pour son détail : bannière, vidéo, nombre de photos et de ressources. */
    public record MediasGroupe(ImageGroupeReponse banniere, VideoGroupeReponse video, long nombrePhotos,
            long nombreRessources) {

        public static final MediasGroupe AUCUN = new MediasGroupe(null, null, 0, 0);
    }

    /** avecStatut : vrai pour l'administrateur, qui voit le statut du compte. */
    public static MembreGroupeReponse versMembre(MembreGroupe membre, boolean enLigne, boolean avecStatut) {
        Utilisateur utilisateur = membre.getUtilisateur();
        return new MembreGroupeReponse(utilisateur.getId(), utilisateur.getNom(), utilisateur.getPrenom(),
                membre.getRole(), enLigne, membre.getDateAdhesion(), avecStatut ? utilisateur.getStatut() : null);
    }
}
