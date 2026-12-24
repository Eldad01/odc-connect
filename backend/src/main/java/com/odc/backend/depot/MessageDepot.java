package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Message;

/** Accès à la table message (messagerie, V5). */
public interface MessageDepot extends JpaRepository<Message, Long> {

    /** Les 30 derniers messages, du plus récent au plus ancien. */
    @EntityGraph(attributePaths = "expediteur")
    List<Message> findTop30ByConversationIdOrderByIdDesc(Long conversationId);

    /** Les 30 messages qui précèdent celui donné (historique), du plus récent au plus ancien. */
    @EntityGraph(attributePaths = "expediteur")
    List<Message> findTop30ByConversationIdAndIdLessThanOrderByIdDesc(Long conversationId, Long avant);

    /** Les nouveaux messages après celui donné, du plus ancien au plus récent (100 au plus). */
    @EntityGraph(attributePaths = "expediteur")
    List<Message> findTop100ByConversationIdAndIdGreaterThanOrderByIdAsc(Long conversationId, Long apres);

    /** Messages épinglés et non supprimés d'une conversation, dans l'ordre d'envoi. */
    @EntityGraph(attributePaths = "expediteur")
    List<Message> findByConversationIdAndEpingleTrueAndSupprimeLeIsNullOrderByIdAsc(Long conversationId);

    /** Le dernier message de chacune de ces conversations. */
    @Query("""
            select m from Message m join fetch m.expediteur
            where m.id in (select max(m2.id) from Message m2 where m2.conversation.id in :conversationIds
                           group by m2.conversation.id)
            """)
    List<Message> derniersMessages(@Param("conversationIds") Collection<Long> conversationIds);
}
