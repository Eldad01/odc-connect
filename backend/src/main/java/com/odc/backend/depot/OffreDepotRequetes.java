package com.odc.backend.depot;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;

/**
 * Requêtes dynamiques de consultation des offres (US 02, US 03, US 06, RG 06,
 * RG 09, RG 14). Les filtres sont faits en base, avec les index de V1.
 */
public interface OffreDepotRequetes {

    /**
     * @param formationId            filtre par formation ciblée, ou null
     * @param motCle                 recherche plein texte, ou null
     * @param statut                 filtre ADMIN sur le statut, ou null pour les
     *                               seules offres ouvertes
     * @param participantMesFormations identifiant du participant pour
     *                               mesFormations=true, ou null
     */
    Page<Offre> rechercher(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations, Pageable pageable);

    /** Charge des offres avec leurs formations ciblées en une seule requête. */
    List<Offre> trouverAvecFormations(List<Long> ids);
}
