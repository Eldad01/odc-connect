package com.odc.backend.depot;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.PhotoGroupe;

/** Galerie de photos des groupes (V19). */
public interface PhotoGroupeDepot extends JpaRepository<PhotoGroupe, Long> {

    /** Photos d'un groupe, la plus récente d'abord, avec la personne qui l'a ajoutée. */
    @EntityGraph(attributePaths = "ajouteePar")
    @Query("select p from PhotoGroupe p where p.groupe.id = :groupeId order by p.dateAjout desc, p.id desc")
    List<PhotoGroupe> duGroupe(@Param("groupeId") Long groupeId);

    long countByGroupeId(Long groupeId);

    /** Emplacements des fichiers des photos d'un groupe (pour les effacer avec lui). */
    @Query("select p.emplacement from PhotoGroupe p where p.groupe.id = :groupeId")
    List<String> emplacements(@Param("groupeId") Long groupeId);
}
