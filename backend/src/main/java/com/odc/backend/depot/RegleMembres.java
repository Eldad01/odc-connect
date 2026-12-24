package com.odc.backend.depot;

/**
 * Règle commune de la messagerie, écrite à un seul endroit et reprise par les
 * requêtes SQL des dépôts : un membre du groupe d'une formation est un
 * participant ACTIF qui a, pour cette formation, au moins une période VALIDE ;
 * les ADMIN (actifs) sont membres de tous les groupes.
 * <p>
 * Alias attendus dans la requête qui utilise ces morceaux : {@code u} pour la
 * table utilisateur et {@code fm} pour la table formation.
 */
public final class RegleMembres {

    /** Le compte u a au moins une période VALIDE dans la formation fm. */
    // Entouré d'espaces : le morceau peut être collé directement après un AND.
    public static final String FORMATION_VALIDEE = " " + """
            EXISTS (SELECT 1 FROM parcours p_regle
                    JOIN periode_parcours pp_regle
                      ON pp_regle.parcours_id = p_regle.id AND pp_regle.verification = 'VALIDE'
                    WHERE p_regle.participant_id = u.id AND p_regle.formation_id = fm.id)""" + " ";

    /** Le compte u est membre du groupe de la formation fm. */
    public static final String MEMBRE_DU_GROUPE = "(u.statut = 'ACTIF' AND (u.role = 'ADMIN' OR (u.role = 'PARTICIPANT' AND "
            + FORMATION_VALIDEE + ")))";

    private RegleMembres() {
    }
}
