package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Crée les notifications de la communauté (lot 9) : commentaires, mentions,
 * publications, événements et signalements.
 * <ul>
 * <li>Chaque méthode est UNE requête SQL « INSERT … SELECT » : les destinataires
 * (comptes ACTIF, qui voient l'élément, préférence activée, jamais l'auteur de
 * l'action) sont choisis par la base, sans boucle, même pour tous les comptes.</li>
 * <li>Chaque méthode a sa propre transaction (REQUIRES_NEW) : appelée après la
 * validation de l'action, une erreur ici n'annule jamais l'action.</li>
 * <li>Les badges (/messagerie/etat) des destinataires sont mis à jour après la
 * validation (VersionsMessagerie).</li>
 * </ul>
 * Préférences absentes (pas de ligne parametres_notification, par exemple un
 * administrateur) : valeurs par défaut (tout activé, sauf les nouvelles
 * publications de mes groupes).
 */
@Service
public class ServiceNotificationsCommunaute {

    private static final Logger journal = LoggerFactory.getLogger(ServiceNotificationsCommunaute.class);

    private static final String COLONNES = """
            INSERT INTO notification (participant_id, type, date_envoi, lue, utilisateur_lie_id, groupe_id,
                                      publication_id, commentaire_id, evenement_id, signalement_id, titre)
            """;

    /** Membre du groupe de la publication (ou publication pour toute la communauté). */
    private static final String MEMBRE_DU_GROUPE_DE_P = " " + """
            (p.groupe_id IS NULL OR EXISTS (SELECT 1 FROM membre_groupe mg
                                            WHERE mg.groupe_id = p.groupe_id AND mg.utilisateur_id = u.id))""";

    /** Voit la publication : membre de son groupe, administrateur, ou publication pour toute la communauté. */
    private static final String VOIT_P = " " + """
            (u.role = 'ADMIN' OR """ + MEMBRE_DU_GROUPE_DE_P + ")";

    private final NamedParameterJdbcTemplate jdbc;
    private final VersionsMessagerie versions;
    private final Clock horloge;

    public ServiceNotificationsCommunaute(NamedParameterJdbcTemplate jdbc, VersionsMessagerie versions,
            Clock horloge) {
        this.jdbc = jdbc;
        this.versions = versions;
        this.horloge = horloge;
    }

    /**
     * Valeur d'une préférence du destinataire « u », ou sa valeur par défaut.
     * Les morceaux de SQL ajoutés commencent par un espace : un bloc de texte
     * Java retire l'espace qui termine une ligne.
     */
    private static String preference(String colonne, boolean parDefaut) {
        return " COALESCE((SELECT pn." + colonne + " FROM parametres_notification pn WHERE pn.participant_id = u.id), "
                + parDefaut + ")";
    }

    // ------------------------------------------------------------ publications

    /**
     * NOUVELLE_PUBLICATION pour les membres ACTIF du groupe (tous les comptes
     * ACTIF pour une publication de toute la communauté) qui ont activé la
     * préférence ; une annonce de l'ODC (catégorie réservée à l'admin) est
     * notifiée même si elle est coupée.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int publicationCreee(PublicationCreee evenement) {
        return inserer("NOUVELLE_PUBLICATION", COLONNES + """
                SELECT u.id, 'NOUVELLE_PUBLICATION', :maintenant, FALSE, p.auteur_id, p.groupe_id, p.id,
                       NULL, NULL, NULL, NULL
                FROM publication p
                JOIN categorie_publication c ON c.id = p.categorie_id
                JOIN utilisateur u ON u.statut = 'ACTIF' AND u.id <> p.auteur_id
                WHERE p.id = :publicationId
                  AND """ + MEMBRE_DU_GROUPE_DE_P + """
                  AND (c.reservee_admin OR """ + preference("publications_groupes", false) + """
                  )
                RETURNING participant_id
                """, Map.of("publicationId", evenement.publicationId()));
    }

    /**
     * COMMENTAIRE pour l'auteur de la publication et, pour une réponse, l'auteur du
     * commentaire principal ; une seule notification par personne. Une personne
     * mentionnée dans ce commentaire reçoit MENTION à la place.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int commentaireAjoute(CommentaireAjoute evenement) {
        return inserer("COMMENTAIRE", COLONNES + """
                SELECT u.id, 'COMMENTAIRE', :maintenant, FALSE, c.auteur_id, p.groupe_id, p.id, c.id,
                       NULL, NULL, NULL
                FROM commentaire c
                JOIN publication p ON p.id = c.publication_id
                JOIN utilisateur u ON u.id = p.auteur_id
                                   OR u.id = (SELECT pc.auteur_id FROM commentaire pc WHERE pc.id = c.parent_id)
                WHERE c.id = :commentaireId
                  AND u.id <> c.auteur_id
                  AND u.statut = 'ACTIF'
                  AND """ + VOIT_P + """
                  AND NOT EXISTS (SELECT 1 FROM mention_commentaire mc
                                  WHERE mc.commentaire_id = c.id AND mc.utilisateur_id = u.id)
                  AND """ + preference("commentaires", true) + """
                RETURNING participant_id
                """, Map.of("commentaireId", evenement.commentaireId()));
    }

    /** MENTION pour la personne mentionnée, si elle voit la publication. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int mentionAjoutee(MentionAjoutee evenement) {
        MapSqlParameterSource parametres = new MapSqlParameterSource()
                .addValue("publicationId", evenement.publicationId())
                .addValue("utilisateurId", evenement.utilisateurId())
                .addValue("auteurId", evenement.auteurId())
                .addValue("commentaireId", evenement.commentaireId());
        return inserer("MENTION", COLONNES + """
                SELECT u.id, 'MENTION', :maintenant, FALSE, :auteurId, p.groupe_id, p.id,
                       CAST(:commentaireId AS BIGINT), NULL, NULL, NULL
                FROM publication p
                JOIN utilisateur u ON u.id = :utilisateurId
                WHERE p.id = :publicationId
                  AND u.id <> :auteurId
                  AND u.statut = 'ACTIF'
                  AND """ + VOIT_P + """
                  AND """ + preference("mentions", true) + """
                RETURNING participant_id
                """, parametres);
    }

    // ------------------------------------------------------------- événements

    /** NOUVEL_EVENEMENT pour ceux qui voient l'événement (membres du groupe, ou tous). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int evenementCree(EvenementCree evenement) {
        return inserer("NOUVEL_EVENEMENT", COLONNES + """
                SELECT u.id, 'NOUVEL_EVENEMENT', :maintenant, FALSE, e.organisateur_id, e.groupe_id, NULL, NULL,
                       e.id, NULL, e.titre
                FROM evenement e
                JOIN utilisateur u ON u.statut = 'ACTIF' AND u.id <> :auteurId
                WHERE e.id = :evenementId
                  AND (e.groupe_id IS NULL OR EXISTS (SELECT 1 FROM membre_groupe mg
                                                      WHERE mg.groupe_id = e.groupe_id AND mg.utilisateur_id = u.id))
                  AND """ + preference("evenements", true) + """
                RETURNING participant_id
                """, Map.of("evenementId", evenement.evenementId(), "auteurId", evenement.auteurId()));
    }

    /** INSCRIPTION_EVENEMENT pour l'inscrit : confirmation, avec le lien Visio dans la réponse. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int inscriptionConfirmee(InscriptionEvenementConfirmee evenement) {
        return inserer("INSCRIPTION_EVENEMENT", COLONNES + """
                SELECT u.id, 'INSCRIPTION_EVENEMENT', :maintenant, FALSE, e.organisateur_id, e.groupe_id, NULL,
                       NULL, e.id, NULL, e.titre
                FROM evenement e
                JOIN inscription_evenement ie ON ie.evenement_id = e.id AND ie.utilisateur_id = :utilisateurId
                JOIN utilisateur u ON u.id = ie.utilisateur_id AND u.statut = 'ACTIF'
                WHERE e.id = :evenementId
                RETURNING participant_id
                """, Map.of("evenementId", evenement.evenementId(), "utilisateurId", evenement.utilisateurId()));
    }

    /** EVENEMENT_MODIFIE pour les inscrits, sauf l'auteur de la modification. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int evenementModifie(EvenementModifie evenement) {
        return inserer("EVENEMENT_MODIFIE", COLONNES + """
                SELECT u.id, 'EVENEMENT_MODIFIE', :maintenant, FALSE, :auteurId, e.groupe_id, NULL, NULL,
                       e.id, NULL, e.titre
                FROM evenement e
                JOIN inscription_evenement ie ON ie.evenement_id = e.id
                JOIN utilisateur u ON u.id = ie.utilisateur_id AND u.statut = 'ACTIF' AND u.id <> :auteurId
                WHERE e.id = :evenementId
                RETURNING participant_id
                """, Map.of("evenementId", evenement.evenementId(), "auteurId", evenement.auteurId()));
    }

    /** EVENEMENT_ANNULE pour les anciens inscrits ; l'événement n'existe plus : son titre est copié. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int evenementSupprime(EvenementSupprime evenement) {
        if (evenement.inscritsIds().isEmpty()) {
            return 0;
        }
        MapSqlParameterSource parametres = new MapSqlParameterSource()
                .addValue("inscrits", evenement.inscritsIds())
                .addValue("auteurId", evenement.auteurId())
                .addValue("groupeId", evenement.groupeId())
                .addValue("titre", evenement.titre());
        return inserer("EVENEMENT_ANNULE", COLONNES + """
                SELECT u.id, 'EVENEMENT_ANNULE', :maintenant, FALSE, :auteurId,
                       (SELECT g.id FROM groupe g WHERE g.id = CAST(:groupeId AS BIGINT)), NULL, NULL, NULL, NULL,
                       CAST(:titre AS VARCHAR)
                FROM utilisateur u
                WHERE u.id IN (:inscrits) AND u.statut = 'ACTIF' AND u.id <> :auteurId
                RETURNING participant_id
                """, parametres);
    }

    /**
     * RAPPEL_EVENEMENT : inscrits d'un événement qui commence dans moins de 24 h,
     * pas encore rappelés. Une seule requête marque les inscriptions et crée les
     * notifications : un rappel n'est jamais envoyé deux fois. Le rappel est
     * marqué même si la préférence « événements » est coupée.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int envoyerRappelsEvenements(LocalDateTime maintenant) {
        MapSqlParameterSource parametres = new MapSqlParameterSource()
                .addValue("maintenant", maintenant)
                .addValue("limite", maintenant.plusHours(ServiceEvenements.HEURES_AVANT_RAPPEL));
        List<Long> destinataires = jdbc.queryForList("""
                WITH a_rappeler AS (
                    UPDATE inscription_evenement ie SET rappel_envoye_le = :maintenant
                    FROM evenement e
                    WHERE e.id = ie.evenement_id AND ie.rappel_envoye_le IS NULL
                      AND e.debut > :maintenant AND e.debut <= :limite
                    RETURNING ie.evenement_id, ie.utilisateur_id
                )
                """ + COLONNES + """
                SELECT u.id, 'RAPPEL_EVENEMENT', :maintenant, FALSE, e.organisateur_id, e.groupe_id, NULL, NULL,
                       e.id, NULL, e.titre
                FROM a_rappeler r
                JOIN evenement e ON e.id = r.evenement_id
                JOIN utilisateur u ON u.id = r.utilisateur_id AND u.statut = 'ACTIF'
                WHERE """ + preference("evenements", true) + """
                RETURNING participant_id
                """, parametres, Long.class);
        return signaler("RAPPEL_EVENEMENT", destinataires);
    }

    // ------------------------------------------------------------ signalements

    /** SIGNALEMENT_TRAITE pour l'auteur du signalement (sauf s'il l'a traité lui-même). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int signalementTraite(SignalementTraite evenement) {
        return inserer("SIGNALEMENT_TRAITE", COLONNES + """
                SELECT u.id, 'SIGNALEMENT_TRAITE', :maintenant, FALSE, :adminId, NULL, NULL, NULL, NULL, s.id, NULL
                FROM signalement s
                JOIN utilisateur u ON u.id = s.auteur_id AND u.statut = 'ACTIF' AND u.id <> :adminId
                WHERE s.id = :signalementId
                RETURNING participant_id
                """, Map.of("signalementId", evenement.signalementId(), "adminId", evenement.adminId()));
    }

    // ------------------------------------------------------------- adhésions

    /**
     * ADHESION_ACCEPTEE ou ADHESION_REFUSEE pour le demandeur (compte ACTIF,
     * jamais l'administrateur lui-même) ; toujours envoyée, sans préférence.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int adhesionTraitee(DemandeAdhesionTraitee evenement) {
        String type = evenement.acceptee() ? "ADHESION_ACCEPTEE" : "ADHESION_REFUSEE";
        return inserer(type, """
                INSERT INTO notification (participant_id, type, date_envoi, lue, utilisateur_lie_id, groupe_id,
                                          demande_adhesion_id)
                SELECT u.id, :type, :maintenant, FALSE, :adminId, d.groupe_id, d.id
                FROM demande_adhesion d
                JOIN utilisateur u ON u.id = d.utilisateur_id AND u.statut = 'ACTIF' AND u.id <> :adminId
                WHERE d.id = :demandeId
                RETURNING participant_id
                """, Map.of("type", type, "demandeId", evenement.demandeId(), "adminId", evenement.adminId()));
    }

    // ------------------------------------------------------------------ outils

    private int inserer(String type, String sql, Map<String, ?> valeurs) {
        return inserer(type, sql, new MapSqlParameterSource(valeurs));
    }

    private int inserer(String type, String sql, MapSqlParameterSource parametres) {
        parametres.addValue("maintenant", LocalDateTime.now(horloge));
        List<Long> destinataires = jdbc.queryForList(sql, parametres, Long.class);
        return signaler(type, destinataires);
    }

    /** Badges des destinataires mis à jour après la validation ; journal sans donnée personnelle. */
    private int signaler(String type, List<Long> destinataires) {
        if (!destinataires.isEmpty()) {
            versions.utilisateursModifies(destinataires);
            journal.info("Notifications {} créées : {}", type, destinataires.size());
        }
        return destinataires.size();
    }
}
