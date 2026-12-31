package com.odc.backend.entite;

/**
 * Type d'un lien d'invitation (V14) : une étiquette pour l'affichage et le filtre.
 * Un lien INDIVIDUEL sert une seule fois par défaut, si l'administrateur ne
 * précise rien.
 */
public enum TypeLienInvitation {
    INDIVIDUEL,
    CAMPAGNE,
    RECRUTEMENT
}
