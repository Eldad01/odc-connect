package com.odc.backend.dto;

import com.odc.backend.entite.EtapeAccueil;

/** Une étape de la checklist d'accueil et son état. */
public record EtapeAccueilReponse(EtapeAccueil code, String libelle, boolean terminee) {
}
