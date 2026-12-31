package com.odc.backend.depot;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.RessourceTerminee;

/** Progression Classroom (V13). L'ajout est idempotent : jamais de doublon. */
public interface RessourceTermineeDepot extends JpaRepository<RessourceTerminee, RessourceTerminee.Cle> {

    @Modifying
    @Query(value = "INSERT INTO ressource_terminee (ressource_id, utilisateur_id) VALUES (:ressourceId, :utilisateurId) "
            + "ON CONFLICT DO NOTHING", nativeQuery = true)
    int marquer(@Param("ressourceId") Long ressourceId, @Param("utilisateurId") Long utilisateurId);

    @Modifying
    @Query("delete from RessourceTerminee t where t.id.ressourceId = :ressourceId "
            + "and t.id.utilisateurId = :utilisateurId")
    int annuler(@Param("ressourceId") Long ressourceId, @Param("utilisateurId") Long utilisateurId);

    /** Ressources de ce groupe que ce membre a terminées. */
    @Query("select t.id.ressourceId from RessourceTerminee t, Ressource r where r.id = t.id.ressourceId "
            + "and r.module.groupeId = :groupeId and t.id.utilisateurId = :utilisateurId")
    List<Long> terminees(@Param("utilisateurId") Long utilisateurId, @Param("groupeId") Long groupeId);
}
