package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.ContratOffre;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeOffre;

/** Résumé d'une offre renvoyé dans la liste paginée (US 02, critère 2), sans description. */
public record OffreResumeReponse(
        Long id,
        String titre,
        TypeOffre typeContrat,
        String organisation,
        LocalDateTime dateLimite,
        LocalDateTime datePublication,
        StatutOffre statut,
        String lieu,
        String duree,
        ContratOffre contrat,
        List<String> missions,
        String lienSite,
        String emailContact,
        boolean pdfDisponible,
        LocalDateTime dateCloture) {
}
