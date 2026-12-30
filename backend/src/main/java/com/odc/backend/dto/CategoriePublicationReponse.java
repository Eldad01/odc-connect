package com.odc.backend.dto;

/** Catégorie de publication. */
public record CategoriePublicationReponse(Long id, String libelle, int ordre, boolean reserveeAdmin) {
}
