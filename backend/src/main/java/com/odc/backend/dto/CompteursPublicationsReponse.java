package com.odc.backend.dto;

import java.util.List;

/** Nombre de publications visibles : au total (« Tout 24 ») et par catégorie (dans l'ordre des catégories). */
public record CompteursPublicationsReponse(long total, List<CompteCategorie> parCategorie) {

    public record CompteCategorie(Long categorieId, String libelle, long nombre) {
    }
}
