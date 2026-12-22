package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Parcours;

/**
 * Accès à la table parcours. Chacun y ajoute les requêtes dont il a besoin pour
 * sa partie.
 */
public interface ParcoursDepot extends JpaRepository<Parcours, Long> {

    /** Vrai si ce participant a déjà un parcours dans cette formation (RG 17). */
    boolean existsByParticipantIdAndFormationId(Long participantId, Long formationId);

    /** Parcours d'un participant dans une formation, s'il existe deja. */
    Optional<Parcours> findByParticipantIdAndFormationId(Long participantId, Long formationId);

    /**
     * Parcours d'un participant avec sa formation deja chargee, par ordre
     * alphabetique de formation (profil du participant, US 10).
     */
    @Query(value = """
            select p from Parcours p
            join fetch p.formation
            where p.participant.id = :participantId
            order by p.formation.intitule asc, p.id asc
            """, countQuery = """
            select count(p) from Parcours p
            where p.participant.id = :participantId
            """)
    Page<Parcours> trouverParParticipant(@Param("participantId") Long participantId, Pageable pageable);

    /**
     * Parcours des participants d'un lot, avec leur participant et leur formation
     * déjà chargés (une seule requête pour l'importation).
     */
    @Query("""
            select p from Parcours p
            join fetch p.participant
            join fetch p.formation
            where p.participant.id in :participantIds
            """)
    List<Parcours> findAllByParticipantIds(@Param("participantIds") Collection<Long> participantIds);
}
