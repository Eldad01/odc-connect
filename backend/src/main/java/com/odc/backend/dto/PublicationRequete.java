package com.odc.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Création ou modification d'une publication. groupeId vide : toute la
 * communauté (administrateur seulement) ; il est ignoré en modification (le
 * groupe ne change pas). Une seule pièce jointe : une image ou un lien (https).
 * retirerImage (modification) enlève l'image actuelle.
 */
public record PublicationRequete(

        @NotNull(message = "La catégorie est obligatoire.")
        Long categorieId,

        Long groupeId,

        @Size(max = 150, message = "Le titre ne doit pas dépasser 150 caractères.")
        String titre,

        @NotBlank(message = "Le texte est obligatoire.")
        @Size(max = 5000, message = "Le texte ne doit pas dépasser 5 000 caractères.")
        String texte,

        @Size(max = 500, message = "Le lien ne doit pas dépasser 500 caractères.")
        String lien,

        Boolean retirerImage) {
}
