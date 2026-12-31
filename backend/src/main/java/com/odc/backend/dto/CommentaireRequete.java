package com.odc.backend.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Nouveau commentaire. parentId : le commentaire auquel il répond (une réponse à
 * une réponse est rangée sous le commentaire principal). mentions : identifiants
 * des personnes mentionnées (20 au plus).
 */
public record CommentaireRequete(

        @NotBlank(message = "Le commentaire ne peut pas être vide.")
        @Size(max = 2000, message = "Le commentaire ne doit pas dépasser 2 000 caractères.")
        String texte,

        Long parentId,

        @Size(max = 20, message = "20 mentions au plus.")
        List<Long> mentions) {
}
