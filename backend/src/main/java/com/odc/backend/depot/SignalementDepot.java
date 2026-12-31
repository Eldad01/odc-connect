package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;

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

    /** Seuil de signalements ouverts d'auteurs différents sur une même cible pour être prioritaire. */
    int SEUIL_PRIORITE = 3;

    /**
     * Signalement « s » prioritaire : ouvert, et motif grave (HARCELEMENT,
     * CONTENU_ILLEGAL : voir CategorieSignalement.isGrave) ou au moins 3
     * signalements ouverts d'auteurs différents sur la même cible.
     */
    String PRIORITAIRE = " (s.statut = 'OUVERT' AND (s.categorie IN ('HARCELEMENT', 'CONTENU_ILLEGAL') "
            + "OR (SELECT count(DISTINCT o.auteur_id) FROM signalement o WHERE o.statut = 'OUVERT' "
            + "AND (o.message_id = s.message_id OR o.membre_id = s.membre_id)) >= 3)) ";

    String FILTRE_STATUT = " WHERE (CAST(:statut AS VARCHAR) IS NULL OR s.statut = CAST(:statut AS VARCHAR)) ";

    /** Identifiants des signalements : prioritaires d'abord, puis les ouverts, du plus ancien au plus récent. */
    @Query(nativeQuery = true, value = "SELECT s.id FROM signalement s" + FILTRE_STATUT
            + "ORDER BY" + PRIORITAIRE + "DESC, CASE WHEN s.statut = 'OUVERT' THEN 0 ELSE 1 END, "
            + "s.date_signalement, s.id",
            countQuery = "SELECT count(*) FROM signalement s" + FILTRE_STATUT)
    Page<Long> listerIdentifiants(@Param("statut") String statut, Pageable pageable);

    /** Parmi ces signalements, ceux qui sont prioritaires. */
    @Query(nativeQuery = true, value = "SELECT s.id FROM signalement s WHERE s.id IN (:ids) AND" + PRIORITAIRE)
    List<Long> prioritaires(@Param("ids") Collection<Long> ids);

    @EntityGraph(attributePaths = {"auteur", "message", "message.expediteur", "message.conversation", "membre",
            "traitePar"})
    List<Signalement> findByIdIn(Collection<Long> ids);

    /** Les signalements ouverts les plus récents (tableau de bord). */
    @EntityGraph(attributePaths = {"auteur", "message", "message.expediteur", "message.conversation", "membre"})
    List<Signalement> findTop2ByStatutOrderByDateSignalementDescIdDesc(StatutSignalement statut);
}
