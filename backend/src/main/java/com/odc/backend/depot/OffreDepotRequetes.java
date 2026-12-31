package com.odc.backend.depot;

import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TriOffres;
import com.odc.backend.entite.TypeOffre;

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
    default Page<Offre> rechercher(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations, Pageable pageable) {
        return rechercher(formationId, motCle, statut, participantMesFormations, null, pageable);
    }

    /** Même recherche, avec en plus un filtre par type d'offre (null : tous les types). */
    default Page<Offre> rechercher(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations, TypeOffre type, Pageable pageable) {
        return rechercher(formationId, motCle, statut, participantMesFormations, type, TriOffres.RECENTES, pageable);
    }

    /** Même recherche, avec en plus le tri (null : RECENTES). */
    Page<Offre> rechercher(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations, TypeOffre type, TriOffres tri, Pageable pageable);

    /** Nombre d'offres par type, avec les mêmes filtres que la recherche (sauf le type). */
    Map<TypeOffre, Long> compterParType(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations);

    /** Charge des offres avec leurs formations ciblées en une seule requête. */
    List<Offre> trouverAvecFormations(List<Long> ids);
}
