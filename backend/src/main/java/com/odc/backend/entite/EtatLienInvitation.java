package com.odc.backend.entite;

/** État d'un lien d'invitation, calculé : révoqué, puis expiré, puis épuisé, sinon actif. */
public enum EtatLienInvitation {
    ACTIF,
    EXPIRE,
    REVOQUE,
    EPUISE
}
