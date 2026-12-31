package com.odc.backend.dto;

import com.odc.backend.entite.NiveauPosition;

/**
 * Position d'un membre visible sur la carte (GET /positions), sans adresse e-mail
 * et sans date exacte (lot 12) :
 * <ul>
 * <li>latitude, longitude : le point déjà arrondi au niveau choisi par le membre ;</li>
 * <li>niveau : le frontend limite le zoom à ce niveau ;</li>
 * <li>zone : « ville, pays » (QUARTIER, VILLE), « pays » (PAYS) ou le continent
 * (CONTINENT), ou null ;</li>
 * <li>depuis : âge de la position, arrondi vers le bas (0 MINUTES = à l'instant).</li>
 * </ul>
 */
public record PositionMembreReponse(Long id, String nom, String prenom, Double latitude, Double longitude,
        NiveauPosition niveau, String zone, boolean enLigne, DureeInactivite depuis) {
}
