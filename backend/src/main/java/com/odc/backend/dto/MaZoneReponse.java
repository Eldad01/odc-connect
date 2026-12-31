package com.odc.backend.dto;

/**
 * Encadré carte de l'accueil (D01) : ma zone (« ville, pays » de mon profil, ou
 * null) et le nombre de membres que je vois dans la même ville (règle MEME_VILLE
 * de « Près de vous »).
 */
public record MaZoneReponse(String zone, long nombre, boolean partageActif) {
}
