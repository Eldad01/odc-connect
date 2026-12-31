package com.odc.backend.dto;

import com.odc.backend.entite.TypeImage;

/**
 * Une image d'un groupe (bannière) : adresse à charger avec le jeton, et son type.
 * L'adresse contient la version de l'image (?v=…) : une nouvelle bannière a une
 * nouvelle adresse, le navigateur ne garde donc jamais l'ancienne en cache.
 */
public record ImageGroupeReponse(String url, TypeImage type) {
}
