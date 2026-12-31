package com.odc.backend.dto;

import com.odc.backend.entite.RoleGroupe;

/**
 * Vidéo de présentation d'un groupe : lien https, durée en minutes (ou null) et
 * auteur, sans e-mail, avec son rôle dans le groupe. auteur et roleAuteur valent
 * null s'il n'y a pas d'auteur (ou s'il a quitté le groupe).
 */
public record VideoGroupeReponse(String url, Integer dureeMinutes, PersonneReponse auteur, RoleGroupe roleAuteur) {
}
