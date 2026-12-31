package com.odc.backend.entite;

import java.math.BigDecimal;

/**
 * Niveau de précision de la position partagée (V20), choisi par chaque membre.
 * Le serveur ramène tout point reçu sur une grille dont le pas dépend du niveau :
 * la position exacte n'est jamais enregistrée. Les niveaux vont du plus précis au
 * moins précis ; chaque grille est une subdivision exacte de la suivante.
 */
public enum NiveauPosition {

    /** Grille de 0,01° : environ 1 km. */
    QUARTIER("0.01"),
    /** Grille de 0,1° : environ 11 km (niveau par défaut). */
    VILLE("0.1"),
    /** Grille de 1° : environ 110 km. */
    PAYS("1"),
    /** Grille de 10° : environ 1 100 km. */
    CONTINENT("10");

    private final BigDecimal pas;

    NiveauPosition(String pas) {
        this.pas = new BigDecimal(pas);
    }

    /** Pas de la grille, en degrés. */
    public double pas() {
        return pas.doubleValue();
    }

    /**
     * Arrondit une coordonnée (latitude ou longitude) au point de grille le plus
     * proche. Le calcul passe par BigDecimal : 12.37 donne 12.4 au niveau VILLE, et
     * non 12.399999999. Les pas divisent 90 et 180 : le résultat reste dans les bornes.
     */
    public double arrondir(double coordonnee) {
        long cases = Math.round(coordonnee / pas.doubleValue());
        return BigDecimal.valueOf(cases).multiply(pas).doubleValue();
    }

    /** Vrai si ce niveau est plus précis que l'autre (QUARTIER est le plus précis). */
    public boolean plusPrecisQue(NiveauPosition autre) {
        return ordinal() < autre.ordinal();
    }

    /** Vrai pour QUARTIER et VILLE : la ville du profil peut être montrée et la distance a un sens. */
    public boolean montreLaVille() {
        return this == QUARTIER || this == VILLE;
    }
}
