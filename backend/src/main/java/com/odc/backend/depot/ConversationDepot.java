package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Conversation;

/**
 * Accès à la table conversation (messagerie, V5). Une conversation privée est
 * visible par ses deux personnes ; un groupe par les membres de sa formation
 * (règle commune de {@link RegleMembres}). Les groupes sont créés une seule fois :
 * au démarrage pour les formations existantes et à la création d'une formation.
 */
public interface ConversationDepot extends JpaRepository<Conversation, Long> {

    /** Plafond du nombre de non lus compté par conversation (l'interface affiche « 99+ »). */
    int PLAFOND_NON_LUS = 100;

    /**
     * Condition SQL : la conversation c est accessible à l'utilisateur :utilisateurId
     * (ses conversations privées, et les groupes de SES formations quand
     * :groupes est vrai, c'est-à-dire app.messagerie.groupes-actives).
     */
    String ACCES = "((c.type = 'PRIVEE' AND (c.utilisateur_a_id = :utilisateurId OR c.utilisateur_b_id = :utilisateurId))"
            + " OR (:groupes = TRUE AND c.type = 'GROUPE' AND c.formation_id IN " + RegleMembres.FORMATIONS_DU_MEMBRE + "))";

    /**
     * Conversations accessibles [id, date_creation], en trois parties qui suivent
     * chacune un index : privées où il est la personne A, privées où il est la
     * personne B, groupes de ses formations (seulement si :groupes est vrai).
     */
    String ACCESSIBLES = " (SELECT c.id, c.date_creation FROM conversation c"
            + " WHERE c.type = 'PRIVEE' AND c.utilisateur_a_id = :utilisateurId"
            + " UNION ALL SELECT c.id, c.date_creation FROM conversation c"
            + " WHERE c.type = 'PRIVEE' AND c.utilisateur_b_id = :utilisateurId"
            + " UNION ALL SELECT c.id, c.date_creation FROM conversation c"
            + " WHERE :groupes = TRUE AND c.type = 'GROUPE' AND c.formation_id IN " + RegleMembres.FORMATIONS_DU_MEMBRE + ") ";

    /**
     * Nombre de messages non lus de la conversation a.id, plafonné à
     * {@link #PLAFOND_NON_LUS} : envoyés par un autre, non supprimés, après la
     * dernière lecture. La sous-requête limitée suit l'index (conversation_id, id)
     * et ne lit jamais plus de 100 messages.
     */
    String NON_LUS_PLAFONNES = "(SELECT count(*) FROM (SELECT 1 FROM message m WHERE m.conversation_id = a.id"
            + " AND m.id > COALESCE((SELECT l.dernier_message_lu_id FROM lecture_conversation l"
            + " WHERE l.conversation_id = a.id AND l.utilisateur_id = :utilisateurId), 0)"
            + " AND m.expediteur_id <> :utilisateurId AND m.supprime_le IS NULL"
            + " ORDER BY m.id LIMIT " + PLAFOND_NON_LUS + ") non_lus)";

    /**
     * Crée, en une seule requête, le groupe de chaque formation qui n'en a pas
     * encore (au démarrage). Sûre si deux requêtes arrivent en même temps :
     * l'unicité de formation_id et ON CONFLICT empêchent tout doublon.
     */
    @Modifying
    @Query(value = "INSERT INTO conversation (type, formation_id, date_creation)"
            + " SELECT 'GROUPE', fm.id, CURRENT_TIMESTAMP FROM formation fm"
            + " WHERE NOT EXISTS (SELECT 1 FROM conversation c WHERE c.formation_id = fm.id)"
            + " ON CONFLICT (formation_id) DO NOTHING", nativeQuery = true)
    int creerGroupesManquants();

    /** Crée le groupe de cette formation s'il n'existe pas encore (à la création d'une formation). */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO conversation (type, formation_id, date_creation)"
            + " SELECT 'GROUPE', fm.id, CURRENT_TIMESTAMP FROM formation fm"
            + " WHERE fm.id = :formationId"
            + " AND NOT EXISTS (SELECT 1 FROM conversation c WHERE c.formation_id = fm.id)"
            + " ON CONFLICT (formation_id) DO NOTHING", nativeQuery = true)
    int creerGroupe(@Param("formationId") Long formationId);

    /**
     * Identifiants des conversations accessibles, le message le plus récent
     * d'abord. Le dernier message est celui d'identifiant le plus grand (lu par
     * l'index, une ligne par conversation).
     */
    @Query(value = "SELECT a.id FROM" + ACCESSIBLES + "a"
            + " ORDER BY COALESCE((SELECT m.date_envoi FROM message m WHERE m.conversation_id = a.id"
            + " ORDER BY m.id DESC LIMIT 1), a.date_creation) DESC, a.id DESC",
            countQuery = "SELECT count(*) FROM" + ACCESSIBLES + "a", nativeQuery = true)
    Page<Long> idsAccessibles(@Param("utilisateurId") Long utilisateurId, @Param("groupes") boolean groupes,
            Pageable pageable);

    /** Identifiants de toutes ses conversations accessibles (profil de messagerie, sans tri). */
    @Query(value = "SELECT a.id FROM" + ACCESSIBLES + "a", nativeQuery = true)
    List<Long> tousIdsAccessibles(@Param("utilisateurId") Long utilisateurId, @Param("groupes") boolean groupes);

    /** Vrai si la conversation existe et est accessible à cet utilisateur (lecture ciblée par la clé). */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM conversation c WHERE c.id = :conversationId AND " + ACCES + ")",
            nativeQuery = true)
    boolean estAccessible(@Param("conversationId") Long conversationId, @Param("utilisateurId") Long utilisateurId,
            @Param("groupes") boolean groupes);

    @EntityGraph(attributePaths = {"formation", "utilisateurA", "utilisateurB"})
    List<Conversation> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = {"formation", "utilisateurA", "utilisateurB"})
    Optional<Conversation> findByUtilisateurAIdAndUtilisateurBId(Long utilisateurAId, Long utilisateurBId);

    /** Lignes [formationId, nombre de membres, nombre de membres en ligne] de ces groupes. */
    @Query(value = RegleMembres.MEMBRES_DES_FORMATIONS, nativeQuery = true)
    List<Object[]> membresDesGroupes(@Param("formationIds") Collection<Long> formationIds,
            @Param("seuilEnLigne") LocalDateTime seuilEnLigne);

    /** Total des messages non lus de l'utilisateur, plafonné à 100 par conversation. */
    @Query(value = "SELECT COALESCE(sum(" + NON_LUS_PLAFONNES + "), 0) FROM" + ACCESSIBLES + "a", nativeQuery = true)
    long nombreNonLus(@Param("utilisateurId") Long utilisateurId, @Param("groupes") boolean groupes);

    /** Lignes [conversationId, nombre de non lus plafonné à 100] pour ces conversations. */
    @Query(value = "SELECT a.id, " + NON_LUS_PLAFONNES + " FROM conversation a WHERE a.id IN (:conversationIds)",
            nativeQuery = true)
    List<Object[]> nonLusParConversation(@Param("utilisateurId") Long utilisateurId,
            @Param("conversationIds") Collection<Long> conversationIds);
}
