package com.odc.backend.dto;

import com.odc.backend.entite.TypeImage;

/** Image d'une publication : l'adresse à charger avec le jeton (GET /publications/{id}/image) et son type. */
public record ImagePublicationReponse(String url, TypeImage type) {
}
