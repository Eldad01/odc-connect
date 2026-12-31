package com.odc.backend.depot;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.ModuleClassroom;

/** Modules Classroom (V13). */
public interface ModuleClassroomDepot extends JpaRepository<ModuleClassroom, Long> {

    List<ModuleClassroom> findByGroupeIdOrderByOrdreAscIdAsc(Long groupeId);

    @Query("select coalesce(max(m.ordre), -1) from ModuleClassroom m where m.groupeId = :groupeId")
    int dernierOrdre(@Param("groupeId") Long groupeId);

    /** Supprime le module ; la base supprime ses ressources et la progression (ON DELETE CASCADE). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ModuleClassroom m where m.id = :id")
    int supprimerAvecContenu(@Param("id") Long id);
}
