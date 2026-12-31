package com.odc.backend.entite;

/**
 * Motif d'un signalement (V16), choisi dans une liste ; un texte libre peut
 * s'ajouter (obligatoire pour AUTRE). Un motif grave rend le signalement
 * prioritaire.
 */
public enum CategorieSignalement {
    PROPOS_DEPLACES("Propos déplacés", false),
    HARCELEMENT("Harcèlement", true),
    FAUX_PROFIL("Faux profil", false),
    SPAM("Spam ou publicité", false),
    CONTENU_ILLEGAL("Contenu illégal ou dangereux", true),
    AUTRE("Autre", false);

    private final String libelle;
    private final boolean grave;

    CategorieSignalement(String libelle, boolean grave) {
        this.libelle = libelle;
        this.grave = grave;
    }

    public String getLibelle() {
        return libelle;
    }

    public boolean isGrave() {
        return grave;
    }
}
