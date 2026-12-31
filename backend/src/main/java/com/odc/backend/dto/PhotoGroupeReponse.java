package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.TypeImage;

/** Une photo de la galerie d'un groupe : adresse de l'image (avec le jeton), légende, date et auteur de l'ajout. */
public record PhotoGroupeReponse(Long id, String url, TypeImage type, String legende, LocalDateTime dateAjout,
        PersonneReponse ajouteePar) {
}
