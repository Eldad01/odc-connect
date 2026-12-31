package com.odc.backend.entite;

/**
 * Rôle affiché dans l'annuaire (lot 11) : Administrateur pour un compte ADMIN,
 * sinon le plus haut rôle de la personne dans ses groupes (dans l'ordre de
 * cette énumération), sinon Participant.
 */
public enum RoleAffiche {
    ADMINISTRATEUR("Administrateur"),
    FORMATEUR_REFERENT("Formateur référent"),
    FORMATEUR("Formateur"),
    MODERATEUR("Modérateur"),
    INTERVENANT("Intervenant"),
    PARTICIPANT("Participant");

    private final String libelle;

    RoleAffiche(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }

    /** Rôle affiché pour un rôle dans un groupe (MEMBRE : Participant). */
    public static RoleAffiche depuis(RoleGroupe role) {
        return switch (role) {
            case FORMATEUR_REFERENT -> FORMATEUR_REFERENT;
            case FORMATEUR -> FORMATEUR;
            case MODERATEUR -> MODERATEUR;
            case INTERVENANT -> INTERVENANT;
            case MEMBRE -> PARTICIPANT;
        };
    }
}
