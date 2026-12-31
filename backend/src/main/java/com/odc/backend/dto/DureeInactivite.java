package com.odc.backend.dto;

/**
 * Depuis combien de temps un membre n'a pas été actif, arrondi vers le bas
 * (par exemple 3 HEURES). Remplace la date exacte de dernière activité, qui
 * n'est jamais renvoyée.
 */
public record DureeInactivite(long valeur, UniteInactivite unite) {
}
