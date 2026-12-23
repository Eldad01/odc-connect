package com.odc.backend.dto;

import com.odc.backend.entite.Role;

/**
 * Réponse de la connexion et du renouvellement. Le jeton de renouvellement
 * n'est pas ici : il est dans un cookie HttpOnly, illisible par JavaScript.
 *
 * @param jetonAcces jeton JWT à envoyer dans l'en-tête Authorization: Bearer ...
 * @param typeJeton  toujours "Bearer"
 * @param expireDans durée de vie du jeton d'accès, en secondes (900 = 15 minutes)
 * @param role       ADMIN ou PARTICIPANT, pour choisir l'espace à afficher
 * @param prenom     prénom de l'utilisateur connecté
 * @param nom        nom de l'utilisateur connecté
 */
public record JetonAccesReponse(
        String jetonAcces,
        String typeJeton,
        long expireDans,
        Role role,
        String prenom,
        String nom) {
}
