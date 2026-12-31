package com.odc.backend.depot;

import com.odc.backend.entite.CategorieMembre;
import com.odc.backend.entite.TriMembres;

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

    /**
     * Lot 11 : comme ci-dessus, plus la catégorie (null : toutes) et le tri
     * (NOM, ou ACTIVITE : le plus récemment actif d'abord, puis nom, prénom et id).
     */
    Page<Utilisateur> chercher(String role, String prefixe, boolean enLigne, LocalDateTime seuilEnLigne,
            long formationId, CategorieMembre categorie, TriMembres tri, Pageable pageable);

    /**
     * Compteurs de l'annuaire sur la même base que {@link #chercher} (comptes
     * ACTIF, même filtre de formation) : [tous, membres, modérateurs,
     * administrateurs, en ligne], en une requête.
     */
    long[] compter(LocalDateTime seuilEnLigne, long formationId);
}
