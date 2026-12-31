package com.odc.backend.dto;

/**
 * GET /membres/compteurs. Chaque personne est dans une seule catégorie :
 * tous = membres + moderateurs + administrateurs. enLigne n'est pas une
 * catégorie : il chevauche les trois autres.
 */
public record CompteursMembresReponse(long tous, long membres, long moderateurs, long administrateurs,
        long enLigne) {
}
