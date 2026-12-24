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
 * (règle commune de {@link RegleMembres}).
 */
public interface ConversationDepot extends JpaRepository<Conversation, Long> {

    /** Condition SQL : la conversation c est accessible à l'utilisateur :utilisateurId. */
    String ACCES = "((c.type = 'PRIVEE' AND (c.utilisateur_a_id = :utilisateurId OR c.utilisateur_b_id = :utilisateurId))"
            + " OR (c.type = 'GROUPE' AND EXISTS (SELECT 1 FROM utilisateur u JOIN formation fm ON fm.id = c.formation_id"
            + " WHERE u.id = :utilisateurId AND " + RegleMembres.MEMBRE_DU_GROUPE + ")))";

    /** Messages non lus : envoyés par un autre, non supprimés, après la dernière lecture. */
    String NON_LUS = " FROM message m JOIN conversation c ON c.id = m.conversation_id"
            + " LEFT JOIN lecture_conversation l ON l.conversation_id = c.id AND l.utilisateur_id = :utilisateurId"
            + " WHERE m.expediteur_id <> :utilisateurId AND m.supprime_le IS NULL"
            + " AND m.id > COALESCE(l.dernier_message_lu_id, 0) AND ";

    /**
     * Crée les conversations de groupe qui manquent pour les formations dont
     * l'utilisateur est membre (un seul groupe par formation).
     */
    @Modifying
    @Query(value = "INSERT INTO conversation (type, formation_id, date_creation)"
            + " SELECT 'GROUPE', fm.id, CURRENT_TIMESTAMP FROM formation fm JOIN utilisateur u ON u.id = :utilisateurId"
            + " WHERE " + RegleMembres.MEMBRE_DU_GROUPE + " ON CONFLICT (formation_id) DO NOTHING", nativeQuery = true)
    int creerGroupesManquants(@Param("utilisateurId") Long utilisateurId);

    /** Identifiants des conversations accessibles, le message le plus récent d'abord. */
    @Query(value = "SELECT c.id FROM conversation c WHERE " + ACCES
            + " ORDER BY COALESCE((SELECT max(m.date_envoi) FROM message m WHERE m.conversation_id = c.id),"
            + " c.date_creation) DESC, c.id DESC",
            countQuery = "SELECT count(*) FROM conversation c WHERE " + ACCES, nativeQuery = true)
    Page<Long> idsAccessibles(@Param("utilisateurId") Long utilisateurId, Pageable pageable);

    /** Vrai si la conversation existe et est accessible à cet utilisateur. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM conversation c WHERE c.id = :conversationId AND " + ACCES + ")",
            nativeQuery = true)
    boolean estAccessible(@Param("conversationId") Long conversationId, @Param("utilisateurId") Long utilisateurId);

    @EntityGraph(attributePaths = {"formation", "utilisateurA", "utilisateurB"})
    List<Conversation> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = {"formation", "utilisateurA", "utilisateurB"})
    Optional<Conversation> findByUtilisateurAIdAndUtilisateurBId(Long utilisateurAId, Long utilisateurBId);

    /** Lignes [formationId, nombre de membres, nombre de membres en ligne] de ces groupes. */
    @Query(value = "SELECT fm.id, count(u.id), count(u.id) FILTER (WHERE u.derniere_activite > :seuilEnLigne)"
            + " FROM formation fm JOIN utilisateur u ON " + RegleMembres.MEMBRE_DU_GROUPE
            + " WHERE fm.id IN (:formationIds) GROUP BY fm.id", nativeQuery = true)
    List<Object[]> membresDesGroupes(@Param("formationIds") Collection<Long> formationIds,
            @Param("seuilEnLigne") LocalDateTime seuilEnLigne);

    /** Total des messages non lus de l'utilisateur dans toutes ses conversations. */
    @Query(value = "SELECT count(*)" + NON_LUS + ACCES, nativeQuery = true)
    long nombreNonLus(@Param("utilisateurId") Long utilisateurId);

    /** Lignes [conversationId, nombre de non lus] pour ces conversations. */
    @Query(value = "SELECT c.id, count(*)" + NON_LUS + " c.id IN (:conversationIds) GROUP BY c.id",
            nativeQuery = true)
    List<Object[]> nonLusParConversation(@Param("utilisateurId") Long utilisateurId,
            @Param("conversationIds") Collection<Long> conversationIds);
}
