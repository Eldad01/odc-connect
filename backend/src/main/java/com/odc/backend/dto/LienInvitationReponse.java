package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.EtatLienInvitation;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeLienInvitation;

/** Un lien d'invitation dans la liste de l'administrateur ; le jeton n'y figure jamais (seulement son suffixe). */
public record LienInvitationReponse(Long id, String suffixe, GroupeCourtReponse groupe, FormationReponse formation,
        StatutParcours statutFormation, TypeLienInvitation type, int utilisations, Integer utilisationsMax,
        LocalDateTime dateExpiration, EtatLienInvitation etat, String emailInvite, PersonneReponse creePar,
        LocalDateTime dateCreation, LocalDateTime revoqueLe) {
}
