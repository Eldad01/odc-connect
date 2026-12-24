package com.odc.backend.depot;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.DemandeContact;

/** Accès à la table demande_contact (V5). */
public interface DemandeContactDepot extends JpaRepository<DemandeContact, Long> {

    /** Les demandes entre ces deux personnes, dans un sens ou dans l'autre (deux au plus). */
    @Query("""
            select d from DemandeContact d
            where (d.demandeur.id = :un and d.destinataire.id = :autre)
               or (d.demandeur.id = :autre and d.destinataire.id = :un)
            """)
    List<DemandeContact> entre(@Param("un") Long un, @Param("autre") Long autre);

    /** La demande envoyée par ce demandeur à ce destinataire, s'il y en a une. */
    Optional<DemandeContact> findByDemandeurIdAndDestinataireId(Long demandeurId, Long destinataireId);

    /** Demandes reçues : celles en attente d'abord, puis la plus récente. */
    @EntityGraph(attributePaths = {"demandeur", "destinataire"})
    @Query(value = """
            select d from DemandeContact d where d.destinataire.id = :utilisateurId
            order by case when d.statut = com.odc.backend.entite.StatutDemande.EN_ATTENTE then 0 else 1 end,
                     d.dateDemande desc, d.id desc
            """, countQuery = "select count(d) from DemandeContact d where d.destinataire.id = :utilisateurId")
    Page<DemandeContact> recues(@Param("utilisateurId") Long utilisateurId, Pageable pageable);

    /** Demandes envoyées : celles en attente d'abord, puis la plus récente. */
    @EntityGraph(attributePaths = {"demandeur", "destinataire"})
    @Query(value = """
            select d from DemandeContact d where d.demandeur.id = :utilisateurId
            order by case when d.statut = com.odc.backend.entite.StatutDemande.EN_ATTENTE then 0 else 1 end,
                     d.dateDemande desc, d.id desc
            """, countQuery = "select count(d) from DemandeContact d where d.demandeur.id = :utilisateurId")
    Page<DemandeContact> envoyees(@Param("utilisateurId") Long utilisateurId, Pageable pageable);
}
