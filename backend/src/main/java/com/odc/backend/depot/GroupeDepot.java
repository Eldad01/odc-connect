package com.odc.backend.depot;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Groupe;

/** Accès aux groupes (promotions d'une formation, V7). */
public interface GroupeDepot extends JpaRepository<Groupe, Long> {

    boolean existsByIntituleIgnoreCase(String intitule);

    boolean existsByIntituleIgnoreCaseAndIdNot(String intitule, Long id);

    /** Vrai si au moins un groupe est rattaché à cette formation (suppression de la formation). */
    boolean existsByFormationId(Long formationId);

    /** Un groupe et sa formation, en une requête. */
    @Query("select g from Groupe g join fetch g.formation where g.id = :id")
    Optional<Groupe> trouverAvecFormation(@Param("id") Long id);

    /** Tous les groupes, par intitulé (vue de l'administrateur). */
    @Query(value = "select g from Groupe g join fetch g.formation order by lower(g.intitule), g.id",
            countQuery = "select count(g) from Groupe g")
    Page<Groupe> listerTous(Pageable pageable);

    /** Les groupes dont cet utilisateur est membre, par intitulé. */
    @Query(value = "select g from MembreGroupe m join m.groupe g join fetch g.formation "
            + "where m.id.utilisateurId = :utilisateurId order by lower(g.intitule), g.id",
            countQuery = "select count(m) from MembreGroupe m where m.id.utilisateurId = :utilisateurId")
    Page<Groupe> listerDe(@Param("utilisateurId") Long utilisateurId, Pageable pageable);

    /** Groupes dont cette personne n'est pas membre (d'une formation, ou tous), par intitulé. */
    @Query(value = "select g from Groupe g join fetch g.formation f where (:formationId is null or f.id = :formationId) "
            + "and not exists (select 1 from MembreGroupe m where m.id.groupeId = g.id "
            + "and m.id.utilisateurId = :utilisateurId) order by lower(g.intitule), g.id",
            countQuery = "select count(g) from Groupe g where (:formationId is null or g.formation.id = :formationId) "
            + "and not exists (select 1 from MembreGroupe m where m.id.groupeId = g.id "
            + "and m.id.utilisateurId = :utilisateurId)")
    Page<Groupe> aRejoindre(@Param("utilisateurId") Long utilisateurId, @Param("formationId") Long formationId,
            Pageable pageable);
}
