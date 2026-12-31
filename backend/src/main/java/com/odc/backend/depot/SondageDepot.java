package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Sondage;

/** Sondages des publications et leurs votes (V12). */
public interface SondageDepot extends JpaRepository<Sondage, Long> {

    interface VotesParOption {
        Long getOptionId();

        long getNombre();
    }

    interface MonVote {
        Long getPublicationId();

        Long getOptionId();
    }

    @EntityGraph(attributePaths = "options")
    @Query("select s from Sondage s where s.publicationId in :publicationIds")
    List<Sondage> avecOptions(@Param("publicationIds") Collection<Long> publicationIds);

    @Query("select v.optionId as optionId, count(v) as nombre from VoteSondage v "
            + "where v.id.publicationId in :publicationIds group by v.optionId")
    List<VotesParOption> compterVotes(@Param("publicationIds") Collection<Long> publicationIds);

    @Query("select v.id.publicationId as publicationId, v.optionId as optionId from VoteSondage v "
            + "where v.id.utilisateurId = :utilisateurId and v.id.publicationId in :publicationIds")
    List<MonVote> mesVotes(@Param("utilisateurId") Long utilisateurId,
            @Param("publicationIds") Collection<Long> publicationIds);

    /** Vote, ou change de vote : une seule ligne par membre (même si deux requêtes arrivent ensemble). */
    @Modifying
    @Query(value = "INSERT INTO vote_sondage (publication_id, utilisateur_id, option_id) "
            + "VALUES (:publicationId, :utilisateurId, :optionId) ON CONFLICT (publication_id, utilisateur_id) "
            + "DO UPDATE SET option_id = EXCLUDED.option_id, date_vote = CURRENT_TIMESTAMP", nativeQuery = true)
    int voter(@Param("publicationId") Long publicationId, @Param("utilisateurId") Long utilisateurId,
            @Param("optionId") Long optionId);
}
