package com.odc.backend.dto;

/**
 * Un groupe que l'on peut demander à rejoindre (GET /groupes/a-rejoindre) :
 * rien d'autre que son intitulé, sa formation et son nombre de membres actifs.
 * demandeEnAttente : vrai si j'ai déjà une demande en attente pour ce groupe.
 */
public record GroupeARejoindreReponse(Long id, String intitule, FormationReponse formation, long nombreMembres,
        boolean demandeEnAttente) {
}
