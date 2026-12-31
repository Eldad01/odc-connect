package com.odc.backend.service;

/**
 * Publié après une modification qui compte pour les inscrits : date, heure,
 * format, lieu ou lien Visio. Une correction du titre, de la description ou du
 * déroulé ne publie rien. Écouté par EcouteurNotificationsCommunaute
 * (EVENEMENT_MODIFIE pour les inscrits, sauf l'auteur de la modification).
 */
public record EvenementModifie(Long evenementId, Long auteurId) {
}
