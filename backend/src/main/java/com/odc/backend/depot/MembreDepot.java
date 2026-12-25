package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Utilisateur;

/**
 * Requêtes de l'annuaire et des groupes de la messagerie, fondées sur la règle
 * commune de {@link RegleMembres}. La recherche de l'annuaire ({@code chercher})
 * est construite selon les filtres demandés dans {@link MembreDepotRequetesImpl}.
 */
public interface MembreDepot extends Repository<Utilisateur, Long>, MembreDepotRequetes {

    /** Lignes [utilisateurId, formationId, intitule] des formations validées par ces comptes. */
    @Query(value = "SELECT DISTINCT p.participant_id, fm.id AS formation_id, fm.intitule FROM parcours p"
            + " JOIN formation fm ON fm.id = p.formation_id"
            + " WHERE p.participant_id IN (:ids) AND " + RegleMembres.PARCOURS_VALIDE + " ORDER BY fm.intitule",
            nativeQuery = true)
    List<Object[]> formationsValidees(@Param("ids") Collection<Long> ids);

    /** Vrai si ces deux participants ont validé au moins une même formation. */
    @Query(value = "SELECT (SELECT count(*) FROM utilisateur u WHERE u.id IN (:un, :autre) AND u.role = 'PARTICIPANT') = 2"
            + " AND EXISTS (SELECT 1 FROM parcours p WHERE p.participant_id = :un AND " + RegleMembres.PARCOURS_VALIDE
            + " AND p.formation_id IN (SELECT p.formation_id FROM parcours p WHERE p.participant_id = :autre AND "
            + RegleMembres.PARCOURS_VALIDE + "))", nativeQuery = true)
    boolean ontUneFormationValideeCommune(@Param("un") Long un, @Param("autre") Long autre);
}
