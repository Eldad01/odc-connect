package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Evenement;

import jakarta.persistence.LockModeType;

/**
 * Accès aux événements (V10). Règle de visibilité, écrite une seule fois
 * (VISIBLE) : un événement sans groupe est visible par tous ; un événement de
 * groupe, par les membres du groupe ; l'administrateur voit tout.
 */
public interface EvenementDepot extends JpaRepository<Evenement, Long> {

    String VISIBLE = " (:admin = true or g is null or exists (select 1 from MembreGroupe m "
            + "where m.id.groupeId = g.id and m.id.utilisateurId = :utilisateurId)) ";

    String FILTRE_GROUPE = " and (:groupeId is null or g.id = :groupeId) ";

    /** Événements visibles qui touchent la période [debut, fin[, par date de début. */
    @Query("select e from Evenement e left join fetch e.groupe g join fetch e.organisateur org where"
            + VISIBLE + FILTRE_GROUPE
            + "and e.debut < :fin and e.fin > :debut order by e.debut, e.id")
    List<Evenement> duMois(@Param("utilisateurId") Long utilisateurId, @Param("admin") boolean admin,
            @Param("groupeId") Long groupeId, @Param("debut") LocalDateTime debut,
            @Param("fin") LocalDateTime fin, Limit limite);

    /** Événements visibles pas encore finis, le plus proche d'abord. */
    @Query("select e from Evenement e left join fetch e.groupe g join fetch e.organisateur org where"
            + VISIBLE + FILTRE_GROUPE
            + "and e.fin > :maintenant order by e.debut, e.id")
    List<Evenement> aVenir(@Param("utilisateurId") Long utilisateurId, @Param("admin") boolean admin,
            @Param("groupeId") Long groupeId, @Param("maintenant") LocalDateTime maintenant, Limit limite);

    /** Un événement visible par cet utilisateur, avec son groupe et son organisateur. */
    @Query("select e from Evenement e left join fetch e.groupe g join fetch e.organisateur "
            + "where e.id = :id and" + VISIBLE)
    Optional<Evenement> trouverVisible(@Param("id") Long id, @Param("utilisateurId") Long utilisateurId,
            @Param("admin") boolean admin);

    /** L'événement verrouillé jusqu'à la fin de la transaction (dernière place disputée). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Evenement e where e.id = :id")
    Optional<Evenement> trouverPourInscription(@Param("id") Long id);

    /** Vrai si au moins un événement est rattaché à ce groupe (suppression du groupe). */
    boolean existsByGroupeId(Long groupeId);
}
