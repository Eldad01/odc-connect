package com.odc.backend.dto;

/** Le PDF joint à une publication : adresse de téléchargement (avec le jeton), nom d'origine et taille en octets. */
public record FichierPublicationReponse(String url, String nomOrigine, long taille) {
}
