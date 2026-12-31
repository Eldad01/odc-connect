package com.odc.backend.dto;

/** Une vidéo hébergée ailleurs (lien https) et sa durée en minutes (null si elle n'est pas donnée). */
public record VideoReponse(String url, Integer dureeMinutes) {
}
