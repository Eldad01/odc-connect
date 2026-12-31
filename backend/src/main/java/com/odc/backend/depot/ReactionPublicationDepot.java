package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.PublicationUtilisateurId;
import com.odc.backend.entite.ReactionPublication;

/** « J'aime » des publications (V11). L'ajout est idempotent : jamais de doublon. */
public interface ReactionPublicationDepot extends JpaRepository<ReactionPublication, PublicationUtilisateurId> {

    interface NombreParPublication {
        Long getPublicationId();

        long getNombre();
    }

    /** Ajoute le « j'aime » s'il n'existe pas encore (même si deux requêtes arrivent ensemble). */
    @Modifying
    @Query(value = "INSERT INTO reaction_publication (publication_id, utilisateur_id) VALUES (:publicationId, :utilisateurId) "
            + "ON CONFLICT DO NOTHING", nativeQuery = true)
    int ajouter(@Param("publicationId") Long publicationId, @Param("utilisateurId") Long utilisateurId);

    @Modifying
    @Query("delete from ReactionPublication r where r.id.publicationId = :publicationId "
            + "and r.id.utilisateurId = :utilisateurId")
    int retirer(@Param("publicationId") Long publicationId, @Param("utilisateurId") Long utilisateurId);

    long countByIdPublicationId(Long publicationId);

    @Query("select r.id.publicationId as publicationId, count(r) as nombre from ReactionPublication r "
            + "where r.id.publicationId in :publicationIds group by r.id.publicationId")
    List<NombreParPublication> compter(@Param("publicationIds") Collection<Long> publicationIds);

    @Query("select r.id.publicationId from ReactionPublication r "
            + "where r.id.utilisateurId = :utilisateurId and r.id.publicationId in :publicationIds")
    List<Long> mesReactions(@Param("utilisateurId") Long utilisateurId,
            @Param("publicationIds") Collection<Long> publicationIds);
}
