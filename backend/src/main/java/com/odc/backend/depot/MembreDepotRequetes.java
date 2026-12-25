package com.odc.backend.depot;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.odc.backend.entite.Utilisateur;

/**
 * Recherche dynamique de l'annuaire : la requête SQL ne contient que les
 * filtres demandés (voir {@link MembreDepotRequetesImpl}).
 */
public interface MembreDepotRequetes {

    /**
     * Annuaire : comptes actifs filtrés, triés par nom puis prénom. Les filtres
     * absents sont des valeurs neutres : rôle "" (tous), préfixe "%" (tous les
     * noms), enLigne false, formationId 0 (toutes les formations).
     */
    Page<Utilisateur> chercher(String role, String prefixe, boolean enLigne, LocalDateTime seuilEnLigne,
            long formationId, Pageable pageable);
}
