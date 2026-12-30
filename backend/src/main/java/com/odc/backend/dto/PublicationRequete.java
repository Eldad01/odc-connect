package com.odc.backend.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Création ou modification d'une publication. groupeId vide : toute la
 * communauté (administrateur seulement) ; il est ignoré en modification (le
 * groupe ne change pas). Une seule pièce jointe : une image ou un lien (https).
 * retirerImage (modification) enlève l'image actuelle. sondage : seulement à la
 * création, à la place d'une image ou d'un lien. mentions : identifiants des
 * personnes mentionnées (null en modification : inchangées).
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

        Boolean retirerImage,

        @Valid
        SondageRequete sondage,

        @Size(max = 20, message = "20 mentions au plus.")
        List<Long> mentions) {

    /** Forme de l'étape A, sans sondage ni mentions. */
    public PublicationRequete(Long categorieId, Long groupeId, String titre, String texte, String lien,
            Boolean retirerImage) {
        this(categorieId, groupeId, titre, texte, lien, retirerImage, null, null);
    }
}
