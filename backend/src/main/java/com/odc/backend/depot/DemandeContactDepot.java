package com.odc.backend.depot;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.DemandeContact;

/** Accès à la table demande_contact (V5). */
public interface DemandeContactDepot extends JpaRepository<DemandeContact, Long> {

    /** Les demandes entre ces deux personnes, dans un sens ou dans l'autre (deux au plus). */
    @Query("""
            select d from DemandeContact d
            where (d.demandeur.id = :un and d.destinataire.id = :autre)
               or (d.demandeur.id = :autre and d.destinataire.id = :un)
            """)
    List<DemandeContact> entre(@Param("un") Long un, @Param("autre") Long autre);
}
