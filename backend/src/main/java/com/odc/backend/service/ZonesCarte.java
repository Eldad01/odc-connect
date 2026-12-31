package com.odc.backend.service;

import com.odc.backend.entite.NiveauPosition;

/**
 * Libellé de zone affiché sur la carte, selon le niveau de précision choisi par
 * le membre (lot 12) ; la ville du profil n'apparaît jamais au niveau PAYS ou
 * CONTINENT :
 * <ul>
 * <li>QUARTIER, VILLE : « ville, pays » du profil (lot 2), ou seulement la ville
 * ou le pays s'il manque l'un des deux ;</li>
 * <li>PAYS : le pays du profil ;</li>
 * <li>CONTINENT : le continent du point arrondi, approximatif ;</li>
 * </ul>
 * et null si rien n'est connu.
 */
public final class ZonesCarte {

    private ZonesCarte() {
    }

    /** Libellé de zone pour ce niveau, à partir du profil et du point déjà arrondi. */
    public static String libelle(NiveauPosition niveau, String ville, String pays, Double latitude,
            Double longitude) {
        String laVille = texte(ville);
        String lePays = texte(pays);
        return switch (niveau) {
            case QUARTIER, VILLE -> {
                if (laVille != null && lePays != null) {
                    yield laVille + ", " + lePays;
                }
                yield laVille != null ? laVille : lePays;
            }
            case PAYS -> lePays;
            case CONTINENT -> latitude == null || longitude == null ? null : continent(latitude, longitude);
        };
    }

    /**
     * Continent approximatif d'un point, par grandes zones de latitude et de
     * longitude ; null en plein océan. Suffisant pour un point arrondi à 10°.
     */
    public static String continent(double latitude, double longitude) {
        if (latitude < -60) {
            return "Antarctique";
        }
        if ((longitude >= 110 && latitude < -10) || (longitude <= -120 && latitude < 0)) {
            return "Océanie";
        }
        if (longitude >= -170 && longitude <= -50 && latitude >= 13) {
            return "Amérique du Nord";
        }
        if (longitude > -50 && longitude <= -10 && latitude >= 60) {
            return "Amérique du Nord"; // Groenland
        }
        if (longitude >= -120 && longitude <= -30 && latitude < 13) {
            return "Amérique du Sud";
        }
        if (longitude >= -25 && longitude <= 45 && latitude >= 36) {
            return "Europe";
        }
        if (longitude >= 35 && longitude <= 180 && latitude >= 12) {
            return "Asie";
        }
        if (longitude >= -20 && longitude < 55 && latitude >= -36 && latitude < 36) {
            return "Afrique";
        }
        if (longitude >= 55 && latitude >= -10) {
            return "Asie";
        }
        return null;
    }

    private static String texte(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.strip();
    }
}
