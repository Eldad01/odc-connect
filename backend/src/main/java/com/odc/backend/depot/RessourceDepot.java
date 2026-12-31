package com.odc.backend.depot;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Ressource;

/** Ressources Classroom (V13). */
public interface RessourceDepot extends JpaRepository<Ressource, Long> {

    /** Toutes les ressources d'un groupe, dans l'ordre des modules puis des ressources. */
    @Query("select r from Ressource r join fetch r.module m where m.groupeId = :groupeId "
            + "order by m.ordre, m.id, r.ordre, r.id")
    List<Ressource> duGroupe(@Param("groupeId") Long groupeId);

    @Query("select r from Ressource r join fetch r.module m where m.id = :moduleId order by r.ordre, r.id")
    List<Ressource> duModule(@Param("moduleId") Long moduleId);

    /** Dernières ressources ajoutées au parcours d'un groupe. */
    @Query("select r from Ressource r join fetch r.module m where m.groupeId = :groupeId "
            + "order by r.dateAjout desc, r.id desc")
    List<Ressource> recentes(@Param("groupeId") Long groupeId, Limit limite);

    @Query("select r from Ressource r join fetch r.module where r.id = :id")
    Optional<Ressource> trouver(@Param("id") Long id);

    @Query("select coalesce(max(r.ordre), -1) from Ressource r where r.module.id = :moduleId")
    int dernierOrdre(@Param("moduleId") Long moduleId);

    /** Fichiers PDF d'un groupe ou d'un module, à effacer avec eux. */
    @Query("select r.pdfEmplacement from Ressource r where r.module.groupeId = :groupeId and r.pdfEmplacement is not null")
    List<String> fichiersDuGroupe(@Param("groupeId") Long groupeId);

    @Query("select r.pdfEmplacement from Ressource r where r.module.id = :moduleId and r.pdfEmplacement is not null")
    List<String> fichiersDuModule(@Param("moduleId") Long moduleId);

    /** Supprime la ressource ; la base supprime la progression qui la concerne (ON DELETE CASCADE). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Ressource r where r.id = :id")
    int supprimerAvecProgression(@Param("id") Long id);
}
