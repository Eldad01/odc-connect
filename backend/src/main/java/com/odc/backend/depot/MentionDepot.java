package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.MentionPublication;
import com.odc.backend.entite.PublicationUtilisateurId;

/** Mentions dans les publications et les commentaires (V12). */
public interface MentionDepot extends JpaRepository<MentionPublication, PublicationUtilisateurId> {

    /** Une mention : l'élément (publication ou commentaire) et la personne mentionnée. */
    interface Mention {
        Long getElementId();

        Long getId();

        String getNom();

        String getPrenom();
    }

    @Query("select m.id.publicationId as elementId, u.id as id, u.nom as nom, u.prenom as prenom "
            + "from MentionPublication m, Utilisateur u where u.id = m.id.utilisateurId "
            + "and m.id.publicationId in :ids order by u.nom, u.prenom")
    List<Mention> dansPublications(@Param("ids") Collection<Long> ids);

    @Query("select m.id.commentaireId as elementId, u.id as id, u.nom as nom, u.prenom as prenom "
            + "from MentionCommentaire m, Utilisateur u where u.id = m.id.utilisateurId "
            + "and m.id.commentaireId in :ids order by u.nom, u.prenom")
    List<Mention> dansCommentaires(@Param("ids") Collection<Long> ids);

    @Query("select m.id.utilisateurId from MentionPublication m where m.id.publicationId = :publicationId")
    List<Long> mentionnesDansPublication(@Param("publicationId") Long publicationId);

    @Modifying
    @Query(value = "INSERT INTO mention_publication (publication_id, utilisateur_id) "
            + "VALUES (:publicationId, :utilisateurId) ON CONFLICT DO NOTHING", nativeQuery = true)
    int mentionnerDansPublication(@Param("publicationId") Long publicationId,
            @Param("utilisateurId") Long utilisateurId);

    @Modifying
    @Query("delete from MentionPublication m where m.id.publicationId = :publicationId "
            + "and m.id.utilisateurId not in :gardes")
    int retirerDePublicationSauf(@Param("publicationId") Long publicationId,
            @Param("gardes") Collection<Long> gardes);

    @Modifying
    @Query(value = "INSERT INTO mention_commentaire (commentaire_id, utilisateur_id) "
            + "VALUES (:commentaireId, :utilisateurId) ON CONFLICT DO NOTHING", nativeQuery = true)
    int mentionnerDansCommentaire(@Param("commentaireId") Long commentaireId,
            @Param("utilisateurId") Long utilisateurId);
}
