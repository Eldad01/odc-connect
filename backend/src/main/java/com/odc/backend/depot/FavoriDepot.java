package com.odc.backend.depot;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Favori;
import com.odc.backend.entite.FavoriId;

/**
 * Accès à la table favori. Chacun y ajoute les requêtes dont il a besoin pour
 * sa partie.
 */
public interface FavoriDepot extends JpaRepository<Favori, FavoriId> {

    /**
     * « Mes favoris » d'un participant, le plus récent d'abord ; l'offre est
     * chargée en même temps.
     */
    @EntityGraph(attributePaths = "offre")
    Page<Favori> findByParticipantIdOrderByDateAjoutDesc(Long participantId, Pageable pageable);
}