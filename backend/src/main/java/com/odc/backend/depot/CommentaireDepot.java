package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Commentaire;

/** Accès aux commentaires des publications (V12). */
public interface CommentaireDepot extends JpaRepository<Commentaire, Long> {

    interface NombreParCle {
        Long getCle();

        long getNombre();
    }

    /** Commentaires principaux d'une publication, le plus récent d'abord. */
    @EntityGraph(attributePaths = "auteur")
    @Query(value = "select c from Commentaire c where c.publication.id = :publicationId and c.parent is null "
            + "order by c.dateCreation desc, c.id desc",
            countQuery = "select count(c) from Commentaire c where c.publication.id = :publicationId "
                    + "and c.parent is null")
    Page<Commentaire> principaux(@Param("publicationId") Long publicationId, Pageable pageable);

    /** Commentaires principaux d'une publication, le plus ancien d'abord (tri ANCIENS). */
    @EntityGraph(attributePaths = "auteur")
    @Query(value = "select c from Commentaire c where c.publication.id = :publicationId and c.parent is null "
            + "order by c.dateCreation asc, c.id asc",
            countQuery = "select count(c) from Commentaire c where c.publication.id = :publicationId "
                    + "and c.parent is null")
    Page<Commentaire> principauxAnciens(@Param("publicationId") Long publicationId, Pageable pageable);

    /** Commentaires principaux, le plus de « j'aime » d'abord, puis le plus récent (tri POPULAIRES). */
    @EntityGraph(attributePaths = "auteur")
    @Query(value = "select c from Commentaire c where c.publication.id = :publicationId and c.parent is null "
            + "order by (select count(r) from ReactionCommentaire r where r.id.commentaireId = c.id) desc, "
            + "c.dateCreation desc, c.id desc",
            countQuery = "select count(c) from Commentaire c where c.publication.id = :publicationId "
                    + "and c.parent is null")
    Page<Commentaire> principauxPopulaires(@Param("publicationId") Long publicationId, Pageable pageable);

    /** Réponses d'un commentaire, la plus récente d'abord. */
    @EntityGraph(attributePaths = "auteur")
    @Query(value = "select c from Commentaire c where c.parent.id = :parentId order by c.dateCreation desc, c.id desc",
            countQuery = "select count(c) from Commentaire c where c.parent.id = :parentId")
    Page<Commentaire> reponses(@Param("parentId") Long parentId, Pageable pageable);

    /** Identifiants des 3 réponses les plus récentes de chacun de ces commentaires, en une requête. */
    @Query(value = "SELECT id FROM (SELECT c.id, row_number() OVER (PARTITION BY c.parent_id "
            + "ORDER BY c.date_creation DESC, c.id DESC) AS rang FROM commentaire c "
            + "WHERE c.parent_id IN (:parentIds)) r WHERE r.rang <= 3", nativeQuery = true)
    List<Long> dernieresReponses(@Param("parentIds") Collection<Long> parentIds);

    /**
     * Identifiant du commentaire le plus récent (non supprimé, principal ou réponse)
     * de chacune de ces publications, en une requête (dernier commentaire du fil).
     */
    @Query(value = "SELECT DISTINCT ON (c.publication_id) c.id FROM commentaire c "
            + "WHERE c.publication_id IN (:publicationIds) AND c.supprime_le IS NULL "
            + "ORDER BY c.publication_id, c.date_creation DESC, c.id DESC", nativeQuery = true)
    List<Long> derniersParPublication(@Param("publicationIds") Collection<Long> publicationIds);

    @EntityGraph(attributePaths = "auteur")
    @Query("select c from Commentaire c where c.id in :ids order by c.dateCreation desc, c.id desc")
    List<Commentaire> avecAuteur(@Param("ids") Collection<Long> ids);

    @EntityGraph(attributePaths = { "auteur", "publication" })
    @Query("select c from Commentaire c where c.id = :id")
    Optional<Commentaire> trouver(@Param("id") Long id);

    /** Nombre de réponses de chaque commentaire. */
    @Query("select c.parent.id as cle, count(c) as nombre from Commentaire c where c.parent.id in :parentIds "
            + "group by c.parent.id")
    List<NombreParCle> compterReponses(@Param("parentIds") Collection<Long> parentIds);

    /** Nombre de commentaires de chaque publication ; un commentaire gardé « supprimé » ne compte pas. */
    @Query("select c.publication.id as cle, count(c) as nombre from Commentaire c "
            + "where c.publication.id in :publicationIds and c.supprimeLe is null group by c.publication.id")
    List<NombreParCle> compterParPublication(@Param("publicationIds") Collection<Long> publicationIds);

    long countByParentId(Long parentId);
}
