package com.odc.backend.dto;

/**
 * Réponse à la création d'un lien : le lien complet (avec le jeton) n'est donné
 * qu'ici, une seule fois ; il ne peut plus être relu ensuite.
 */
public record LienInvitationCreeReponse(String url, LienInvitationReponse lien) {
}
