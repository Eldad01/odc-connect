package com.odc.backend.dto;

/**
 * Relation entre l'utilisateur connecté et un membre de l'annuaire. Le front
 * s'en sert pour proposer « Écrire » (MOI exclu : ADMIN, MEME_FORMATION,
 * CONTACT) ou « Demander le contact » (AUCUNE).
 */
public enum RelationMembre {
    /** C'est son propre profil. */
    MOI,
    /** L'un des deux est administrateur : pas de demande nécessaire. */
    ADMIN,
    /** Deux participants qui ont validé une même formation. */
    MEME_FORMATION,
    /** Une demande de contact a été acceptée. */
    CONTACT,
    /** Une demande envoyée par l'utilisateur connecté attend une réponse. */
    DEMANDE_ENVOYEE,
    /** Une demande reçue par l'utilisateur connecté attend sa réponse. */
    DEMANDE_RECUE,
    /** Aucune des relations précédentes. */
    AUCUNE
}
