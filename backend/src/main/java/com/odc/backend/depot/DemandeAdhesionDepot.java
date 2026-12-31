package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.DemandeAdhesion;
import com.odc.backend.entite.StatutDemande;

/** Accès à la table demande_adhesion (V16). */
public interface DemandeAdhesionDepot extends JpaRepository<DemandeAdhesion, Long> {

    boolean existsByGroupeIdAndDemandeurIdAndStatut(Long groupeId, Long demandeurId, StatutDemande statut);

    /** Date du dernier refus de cette personne pour ce groupe (null s'il n'y en a pas). */
    @Query("select max(d.dateTraitement) from DemandeAdhesion d where d.groupe.id = :groupeId "
            + "and d.demandeur.id = :demandeurId and d.statut = com.odc.backend.entite.StatutDemande.REFUSEE")
    LocalDateTime dernierRefus(@Param("groupeId") Long groupeId, @Param("demandeurId") Long demandeurId);

    /** Parmi ces groupes, ceux où la personne a une demande en attente. */
    @Query("select d.groupe.id from DemandeAdhesion d where d.demandeur.id = :demandeurId "
            + "and d.groupe.id in :groupeIds and d.statut = com.odc.backend.entite.StatutDemande.EN_ATTENTE")
    List<Long> groupesEnAttente(@Param("demandeurId") Long demandeurId,
            @Param("groupeIds") Collection<Long> groupeIds);

    /** Demandes (d'un statut, ou toutes) : en attente d'abord, de la plus ancienne à la plus récente. */
    @EntityGraph(attributePaths = {"demandeur", "groupe", "groupe.formation", "traitePar"})
    @Query(value = """
            select d from DemandeAdhesion d where (:statut is null or d.statut = :statut)
            order by case when d.statut = com.odc.backend.entite.StatutDemande.EN_ATTENTE then 0 else 1 end,
                     d.dateDemande asc, d.id asc
            """, countQuery = "select count(d) from DemandeAdhesion d where (:statut is null or d.statut = :statut)")
    Page<DemandeAdhesion> lister(@Param("statut") StatutDemande statut, Pageable pageable);

    /** Les 4 plus anciennes demandes en attente (tableau de bord). */
    @EntityGraph(attributePaths = {"demandeur", "groupe", "groupe.formation"})
    List<DemandeAdhesion> findTop4ByStatutOrderByDateDemandeAscIdAsc(StatutDemande statut);

    /** Une demande avec ce qu'il faut pour la réponse et le traitement. */
    @EntityGraph(attributePaths = {"demandeur", "groupe", "groupe.formation", "traitePar"})
    @Query("select d from DemandeAdhesion d where d.id = :id")
    java.util.Optional<DemandeAdhesion> trouver(@Param("id") Long id);
}
