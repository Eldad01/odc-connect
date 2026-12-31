package com.odc.backend.dto;

import java.util.List;

import com.odc.backend.entite.NiveauPosition;
import com.odc.backend.entite.VisibilitePosition;

/**
 * Réglages de la carte (D15, M14), pour GET et PATCH /positions/reglages.
 * active = false : partage désactivé, visibilite vaut null et destinataires est vide.
 * ceQueVoientLesAutres : le niveau et la zone qu'afficheraient les autres membres.
 */
public record ReglagesPositionReponse(boolean active, NiveauPosition niveau, VisibilitePosition visibilite,
        List<PersonneReponse> destinataires, ApercuPositionReponse ceQueVoientLesAutres) {
}
