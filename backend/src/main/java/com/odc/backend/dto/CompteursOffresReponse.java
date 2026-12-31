package com.odc.backend.dto;

/**
 * Nombre d'offres par type (GET /offres/compteurs), avec les mêmes filtres que la
 * liste (formation, mot-clé, statut, mes formations) : « Toutes 24 · Stages 9… ».
 */
public record CompteursOffresReponse(long tous, long stage, long emploi, long formation, long autre) {
}
