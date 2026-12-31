package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.TypeRessource;

/**
 * Détail d'une ressource. pdfUrl : l'adresse à charger avec le jeton (PDF
 * seulement). ressourcesLiees : les autres ressources du même module ;
 * formateurReferent : le formateur référent du groupe, ou null.
 */
public record RessourceDetailReponse(Long id, Long groupeId, Long moduleId, String moduleTitre, TypeRessource type,
        String titre, String description, String url, Integer dureeMinutes, Integer pages, String pdfUrl,
        String etat, LocalDateTime dateAjout, List<RessourceResumeReponse> ressourcesLiees,
        RessourceResumeReponse ressourceSuivante, PersonneReponse formateurReferent) {
}
