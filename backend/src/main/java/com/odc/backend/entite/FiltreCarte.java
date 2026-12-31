package com.odc.backend.entite;

/** Filtres de la carte des membres (GET /positions?filtre=). */
public enum FiltreCarte {
    /** Toutes les positions que je peux voir. */
    TOUS,
    /** Seulement les membres en ligne (actifs dans les 2 dernières minutes). */
    EN_LIGNE,
    /** Les membres qui ont validé au moins une de mes formations. */
    MA_FORMATION,
    /** Les membres de ma ville (même ville et même pays dans le profil). */
    MA_VILLE
}
