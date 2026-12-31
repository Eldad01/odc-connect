package com.odc.backend.dto;

import java.util.List;

import com.odc.backend.entite.NiveauPosition;
import com.odc.backend.entite.VisibilitePosition;

/**
 * Corps de PATCH /positions/reglages : seuls les champs envoyés changent.
 * active = false efface le partage et la position ; active = true l'active
 * (visibilité TOUS par défaut). visibilite et destinataires demandent un partage
 * actif ; destinataires seulement avec CHOISIS.
 */
public record ReglagesPositionRequete(Boolean active, NiveauPosition niveau, VisibilitePosition visibilite,
        List<Long> destinataires) {
}
