package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.InscriptionEvenement;
import com.odc.backend.entite.InscriptionEvenementId;

/** Accès aux inscriptions aux événements (V10). */
public interface InscriptionEvenementDepot extends JpaRepository<InscriptionEvenement, InscriptionEvenementId> {

    /** Nombre d'inscrits par événement. */
    interface NombreInscrits {
        Long getEvenementId();

        long getNombre();
    }

    /** Nombres d'inscrits de plusieurs événements, en une seule requête groupée. */
    @Query("select i.id.evenementId as evenementId, count(i) as nombre from InscriptionEvenement i "
            + "where i.id.evenementId in :evenementIds group by i.id.evenementId")
    List<NombreInscrits> compter(@Param("evenementIds") Collection<Long> evenementIds);

    long countByIdEvenementId(Long evenementId);

    /** Parmi ces événements, ceux où cet utilisateur est inscrit. */
    @Query("select i.id.evenementId from InscriptionEvenement i "
            + "where i.id.utilisateurId = :utilisateurId and i.id.evenementId in :evenementIds")
    List<Long> mesInscriptions(@Param("utilisateurId") Long utilisateurId,
            @Param("evenementIds") Collection<Long> evenementIds);

    /** Identifiants des inscrits d'un événement (pour les prévenir plus tard). */
    @Query("select i.id.utilisateurId from InscriptionEvenement i where i.id.evenementId = :evenementId")
    List<Long> inscrits(@Param("evenementId") Long evenementId);

    /**
     * Après un changement d'heure : le rappel est de nouveau à envoyer, sauf pour
     * une inscription faite moins de 24 h avant le nouveau début (seuil = début
     * moins 24 h), qui reste marquée « rappelée ».
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE inscription_evenement
            SET rappel_envoye_le = CASE WHEN date_inscription >= :seuil THEN date_inscription END
            WHERE evenement_id = :evenementId
            """, nativeQuery = true)
    int reprogrammerRappels(@Param("evenementId") Long evenementId, @Param("seuil") LocalDateTime seuil);
}
