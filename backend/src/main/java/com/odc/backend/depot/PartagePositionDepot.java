package com.odc.backend.depot;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.dto.PositionMembreReponse;
import com.odc.backend.entite.PartagePosition;

/** Accès à la table partage_position ; pas de ligne = mode fantôme (V5). */
public interface PartagePositionDepot extends JpaRepository<PartagePosition, Long> {

    /** Condition JPQL : le partage p, non expiré et avec une position, est visible par :moi. */
    String VISIBLE = """
            from PartagePosition p, Utilisateur u
            where u.id = p.utilisateurId and u.statut = com.odc.backend.entite.StatutCompte.ACTIF
              and p.utilisateurId <> :moi and p.latitude is not null
              and (p.dateFin is null or p.dateFin > :maintenant)
              and (p.visibilite = com.odc.backend.entite.VisibilitePosition.TOUS
                   or (p.visibilite = com.odc.backend.entite.VisibilitePosition.CHOISIS and :moi member of p.destinataires)
                   or (p.visibilite = com.odc.backend.entite.VisibilitePosition.CONTACTS and exists (
                         select 1 from Conversation c where c.type = com.odc.backend.entite.TypeConversation.PRIVEE
                           and ((c.utilisateurA.id = p.utilisateurId and c.utilisateurB.id = :moi)
                             or (c.utilisateurB.id = p.utilisateurId and c.utilisateurA.id = :moi)))))
            """;

    /** Positions que cet utilisateur a le droit de voir, par nom puis prénom. */
    @Query(value = "select new com.odc.backend.dto.PositionMembreReponse(u.id, u.nom, u.prenom, p.latitude,"
            + " p.longitude, p.precisionMetres, p.datePosition) " + VISIBLE + " order by u.nom, u.prenom, u.id",
            countQuery = "select count(p) " + VISIBLE)
    Page<PositionMembreReponse> visiblesPar(@Param("moi") Long moi, @Param("maintenant") LocalDateTime maintenant,
            Pageable pageable);

    /** Supprime les partages expirés (leurs destinataires partent avec, par ON DELETE CASCADE). */
    @Modifying
    @Query(value = "DELETE FROM partage_position WHERE date_fin IS NOT NULL AND date_fin <= :maintenant",
            nativeQuery = true)
    int supprimerExpires(@Param("maintenant") LocalDateTime maintenant);
}
