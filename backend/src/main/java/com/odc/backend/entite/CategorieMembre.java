package com.odc.backend.entite;

/**
 * Catégorie de l'annuaire (lot 11), une seule par personne : ADMINISTRATEURS
 * (compte ADMIN), MODERATEURS (participant qui a au moins un rôle autre que
 * MEMBRE dans un groupe), MEMBRES (les autres participants).
 */
public enum CategorieMembre {
    MEMBRES, MODERATEURS, ADMINISTRATEURS
}
