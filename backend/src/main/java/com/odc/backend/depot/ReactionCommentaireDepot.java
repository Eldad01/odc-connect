package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.CommentaireUtilisateurId;
import com.odc.backend.entite.ReactionCommentaire;

/** « J'aime » des commentaires (V12). L'ajout est idempotent : jamais de doublon. */
public interface ReactionCommentaireDepot extends JpaRepository<ReactionCommentaire, CommentaireUtilisateurId> {

    @Modifying
    @Query(value = "INSERT INTO reaction_commentaire (commentaire_id, utilisateur_id) "
            + "VALUES (:commentaireId, :utilisateurId) ON CONFLICT DO NOTHING", nativeQuery = true)
    int ajouter(@Param("commentaireId") Long commentaireId, @Param("utilisateurId") Long utilisateurId);

    @Modifying
    @Query("delete from ReactionCommentaire r where r.id.commentaireId = :commentaireId "
            + "and r.id.utilisateurId = :utilisateurId")
    int retirer(@Param("commentaireId") Long commentaireId, @Param("utilisateurId") Long utilisateurId);

    long countByIdCommentaireId(Long commentaireId);

    @Query("select r.id.commentaireId as cle, count(r) as nombre from ReactionCommentaire r "
            + "where r.id.commentaireId in :ids group by r.id.commentaireId")
    List<CommentaireDepot.NombreParCle> compter(@Param("ids") Collection<Long> ids);

    @Query("select r.id.commentaireId from ReactionCommentaire r "
            + "where r.id.utilisateurId = :utilisateurId and r.id.commentaireId in :ids")
    List<Long> mesReactions(@Param("utilisateurId") Long utilisateurId, @Param("ids") Collection<Long> ids);
}
