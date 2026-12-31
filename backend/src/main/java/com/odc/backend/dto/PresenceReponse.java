package com.odc.backend.dto;

import java.util.List;

/**
 * GET /communaute/presence : nombre de comptes actifs en ligne (moins de 2
 * minutes), nombre de comptes actifs, et 5 membres en ligne pour les avatars
 * (les plus récemment actifs, sans l'utilisateur connecté). Ni e-mail ni date.
 */
public record PresenceReponse(long nombreEnLigne, long nombreActifs, List<PersonneReponse> enLigne) {
}
