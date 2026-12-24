package com.odc.backend.depot;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Signalement;
import com.odc.backend.entite.StatutSignalement;

/** Accès à la table signalement (V5). */
public interface SignalementDepot extends JpaRepository<Signalement, Long> {

    boolean existsByAuteurIdAndMessageIdAndStatut(Long auteurId, Long messageId, StatutSignalement statut);

    boolean existsByAuteurIdAndMembreIdAndStatut(Long auteurId, Long membreId, StatutSignalement statut);

    /** Signalements (d'un statut, ou tous) : les ouverts d'abord, du plus ancien au plus récent. */
    @EntityGraph(attributePaths = {"auteur", "message", "message.expediteur", "membre", "traitePar"})
    @Query(value = """
            select s from Signalement s where (:statut is null or s.statut = :statut)
            order by case when s.statut = com.odc.backend.entite.StatutSignalement.OUVERT then 0 else 1 end,
                     s.dateSignalement asc, s.id asc
            """, countQuery = "select count(s) from Signalement s where (:statut is null or s.statut = :statut)")
    Page<Signalement> lister(@Param("statut") StatutSignalement statut, Pageable pageable);
}
