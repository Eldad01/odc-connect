package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.ParcoursGroupe;

/** Parcours Classroom des groupes (V13). */
public interface ParcoursGroupeDepot extends JpaRepository<ParcoursGroupe, Long> {

    /** Supprime le parcours ; la base supprime ses modules, ressources et la progression (ON DELETE CASCADE). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ParcoursGroupe p where p.groupeId = :groupeId")
    int supprimerAvecContenu(@Param("groupeId") Long groupeId);
}
