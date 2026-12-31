package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.LectureConversation;
import com.odc.backend.entite.LectureConversationId;

/** Accès à la table lecture_conversation : jusqu'où chacun a lu (V5). */
public interface LectureConversationDepot extends JpaRepository<LectureConversation, LectureConversationId> {

    /**
     * Enregistre la lecture jusqu'à ce message ; la position ne recule jamais
     * (une lecture plus ancienne que celle enregistrée ne change rien).
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO lecture_conversation (conversation_id, utilisateur_id, dernier_message_lu_id, date_lecture)
            VALUES (:conversationId, :utilisateurId, :messageId, :maintenant)
            ON CONFLICT (conversation_id, utilisateur_id) DO UPDATE
            SET dernier_message_lu_id = EXCLUDED.dernier_message_lu_id, date_lecture = EXCLUDED.date_lecture
            WHERE lecture_conversation.dernier_message_lu_id IS NULL
               OR lecture_conversation.dernier_message_lu_id < EXCLUDED.dernier_message_lu_id
            """, nativeQuery = true)
    int lireJusqua(@Param("conversationId") Long conversationId, @Param("utilisateurId") Long utilisateurId,
            @Param("messageId") Long messageId, @Param("maintenant") LocalDateTime maintenant);

    /**
     * « Tout marquer comme lu » (lot 14) : dans toutes ses conversations accessibles
     * qui ont au moins un message, la lecture avance jusqu'au dernier message, en une
     * seule requête (jamais en arrière). Renvoie le nombre de conversations dont la
     * lecture a avancé.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO lecture_conversation (conversation_id, utilisateur_id, dernier_message_lu_id, date_lecture)"
            + " SELECT a.id, :utilisateurId, (SELECT max(m.id) FROM message m WHERE m.conversation_id = a.id), :maintenant"
            + " FROM" + ConversationDepot.ACCESSIBLES + "a"
            + " WHERE EXISTS (SELECT 1 FROM message m WHERE m.conversation_id = a.id)"
            + " ON CONFLICT (conversation_id, utilisateur_id) DO UPDATE"
            + " SET dernier_message_lu_id = EXCLUDED.dernier_message_lu_id, date_lecture = EXCLUDED.date_lecture"
            + " WHERE lecture_conversation.dernier_message_lu_id IS NULL"
            + " OR lecture_conversation.dernier_message_lu_id < EXCLUDED.dernier_message_lu_id", nativeQuery = true)
    int toutLire(@Param("utilisateurId") Long utilisateurId, @Param("groupes") boolean groupes,
            @Param("maintenant") LocalDateTime maintenant);

    /** Dernier message lu par cet utilisateur dans cette conversation (null s'il n'a rien lu). */
    @Query(value = "SELECT max(dernier_message_lu_id) FROM lecture_conversation"
            + " WHERE conversation_id = :conversationId AND utilisateur_id = :utilisateurId", nativeQuery = true)
    Long dernierLu(@Param("conversationId") Long conversationId, @Param("utilisateurId") Long utilisateurId);

    /**
     * Lignes [utilisateurId, dernier message lu] des membres actuels d'un groupe
     * qui ont laissé la confirmation de lecture activée.
     */
    @Query(value = "SELECT u.id, l.dernier_message_lu_id FROM lecture_conversation l"
            + " JOIN utilisateur u ON u.id = l.utilisateur_id"
            + " JOIN conversation c ON c.id = l.conversation_id"
            + " JOIN formation fm ON fm.id = c.formation_id"
            + " WHERE l.conversation_id = :conversationId AND u.confirmation_lecture = TRUE"
            + " AND l.dernier_message_lu_id IS NOT NULL AND " + RegleMembres.MEMBRE_DU_GROUPE, nativeQuery = true)
    List<Object[]> lecteursDuGroupe(@Param("conversationId") Long conversationId);
}
