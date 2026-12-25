package com.odc.backend.depot;

/**
 * Règle commune de la messagerie, écrite à un seul endroit et reprise par les
 * requêtes SQL des dépôts : un membre du groupe d'une formation est un
 * participant ACTIF qui a, pour cette formation, au moins une période VALIDE ;
 * les ADMIN (actifs) sont membres de tous les groupes.
 * <p>
 * La règle existe sous trois formes, selon le point de départ de la requête :
 * <ul>
 * <li>{@link #MEMBRE_DU_GROUPE} : un compte {@code u} et une formation {@code fm} donnés ;</li>
 * <li>{@link #FORMATIONS_DU_MEMBRE} : les formations d'un compte, en partant de SES parcours
 * (jamais de la liste de tous les utilisateurs) ;</li>
 * <li>{@link #MEMBRES_DES_FORMATIONS} : le nombre de membres de quelques groupes, en partant
 * des parcours de ces formations.</li>
 * </ul>
 */
public final class RegleMembres {

    /** Le compte u a au moins une période VALIDE dans la formation fm (alias u et fm attendus). */
    // Entouré d'espaces : le morceau peut être collé directement après un AND.
    public static final String FORMATION_VALIDEE = " " + """
            EXISTS (SELECT 1 FROM parcours p_regle
                    JOIN periode_parcours pp_regle
                      ON pp_regle.parcours_id = p_regle.id AND pp_regle.verification = 'VALIDE'
                    WHERE p_regle.participant_id = u.id AND p_regle.formation_id = fm.id)""" + " ";

    /** Le compte u est membre du groupe de la formation fm (alias u et fm attendus). */
    public static final String MEMBRE_DU_GROUPE = "(u.statut = 'ACTIF' AND (u.role = 'ADMIN' OR (u.role = 'PARTICIPANT' AND "
            + FORMATION_VALIDEE + ")))";

    /** Le parcours p a au moins une période VALIDE (alias p attendu pour la table parcours). */
    public static final String PARCOURS_VALIDE = " EXISTS (SELECT 1 FROM periode_parcours pp_valide"
            + " WHERE pp_valide.parcours_id = p.id AND pp_valide.verification = 'VALIDE') ";

    /**
     * Sous-requête : identifiants des participants qui ont une période VALIDE dans
     * la formation :formationId, en partant des parcours de cette formation.
     */
    public static final String PARTICIPANTS_DE_LA_FORMATION = " (SELECT p.participant_id FROM parcours p"
            + " WHERE p.formation_id = :formationId AND " + PARCOURS_VALIDE + ") ";

    /**
     * Sous-requête : identifiants des formations dont le compte :utilisateurId est
     * membre du groupe. Un ADMIN actif : toutes les formations. Un participant
     * actif : les formations de SES parcours qui ont une période VALIDE.
     */
    public static final String FORMATIONS_DU_MEMBRE = " " + """
            (SELECT fm_regle.id FROM formation fm_regle
               JOIN utilisateur u_regle ON u_regle.id = :utilisateurId
                AND u_regle.statut = 'ACTIF' AND u_regle.role = 'ADMIN'
             UNION
             SELECT p_regle.formation_id FROM parcours p_regle
               JOIN utilisateur u_regle ON u_regle.id = p_regle.participant_id
                AND u_regle.statut = 'ACTIF' AND u_regle.role = 'PARTICIPANT'
              WHERE p_regle.participant_id = :utilisateurId
                AND EXISTS (SELECT 1 FROM periode_parcours pp_regle
                            WHERE pp_regle.parcours_id = p_regle.id AND pp_regle.verification = 'VALIDE'))""" + " ";

    /**
     * Lignes [formationId, nombre de membres, nombre de membres en ligne] des
     * groupes des formations :formationIds, en une seule requête groupée :
     * les ADMIN actifs (comptés une fois pour tous les groupes) plus les
     * participants actifs qui ont une période VALIDE dans la formation.
     */
    public static final String MEMBRES_DES_FORMATIONS = """
            SELECT fm.id,
                   adm.nombre + COALESCE(par.nombre, 0),
                   adm.en_ligne + COALESCE(par.en_ligne, 0)
            FROM formation fm
            CROSS JOIN (SELECT count(*) AS nombre,
                               count(*) FILTER (WHERE a.derniere_activite > :seuilEnLigne) AS en_ligne
                        FROM utilisateur a WHERE a.role = 'ADMIN' AND a.statut = 'ACTIF') adm
            LEFT JOIN (SELECT p.formation_id, count(*) AS nombre,
                              count(*) FILTER (WHERE u.derniere_activite > :seuilEnLigne) AS en_ligne
                       FROM parcours p
                       JOIN utilisateur u ON u.id = p.participant_id
                        AND u.statut = 'ACTIF' AND u.role = 'PARTICIPANT'
                       WHERE p.formation_id IN (:formationIds)
                         AND EXISTS (SELECT 1 FROM periode_parcours pp
                                     WHERE pp.parcours_id = p.id AND pp.verification = 'VALIDE')
                       GROUP BY p.formation_id) par ON par.formation_id = fm.id
            WHERE fm.id IN (:formationIds)
            """;

    private RegleMembres() {
    }
}
