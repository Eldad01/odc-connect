package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.PublicationEnregistree;
import com.odc.backend.entite.PublicationUtilisateurId;

/** Publications enregistrées (signets, V11). L'ajout est idempotent : jamais de doublon. */
public interface PublicationEnregistreeDepot
        extends JpaRepository<PublicationEnregistree, PublicationUtilisateurId> {

    @Modifying
    @Query(value = "INSERT INTO publication_enregistree (publication_id, utilisateur_id) "
            + "VALUES (:publicationId, :utilisateurId) ON CONFLICT DO NOTHING", nativeQuery = true)
    int ajouter(@Param("publicationId") Long publicationId, @Param("utilisateurId") Long utilisateurId);

    @Modifying
    @Query("delete from PublicationEnregistree e where e.id.publicationId = :publicationId "
            + "and e.id.utilisateurId = :utilisateurId")
    int retirer(@Param("publicationId") Long publicationId, @Param("utilisateurId") Long utilisateurId);

    @Query("select e.id.publicationId from PublicationEnregistree e "
            + "where e.id.utilisateurId = :utilisateurId and e.id.publicationId in :publicationIds")
    List<Long> mesEnregistrements(@Param("utilisateurId") Long utilisateurId,
            @Param("publicationIds") Collection<Long> publicationIds);
}
