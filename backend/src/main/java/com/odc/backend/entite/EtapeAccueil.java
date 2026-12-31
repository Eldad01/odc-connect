package com.odc.backend.entite;

/** Étapes de la checklist d'accueil (lot 11), dans l'ordre où elles sont proposées. */
public enum EtapeAccueil {
    PROFIL("Compléter mon profil"),
    PRESENTATION("Me présenter à la communauté"),
    CARTE("Explorer la carte des membres"),
    EVENEMENT("Participer à un événement");

    private final String libelle;

    EtapeAccueil(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
