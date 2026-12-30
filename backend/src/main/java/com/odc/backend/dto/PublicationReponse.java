package com.odc.backend.dto;

import java.time.LocalDateTime;

/**
 * Une publication. Dans le fil, texte est un extrait de 300 caractères au plus
 * (texteTronque vrai s'il est coupé) ; dans le détail, le texte complet.
 * image et lien ne sont jamais remplis ensemble.
 */
public record PublicationReponse(Long id, AuteurReponse auteur, CategoriePublicationReponse categorie,
        GroupeCourtReponse groupe, String titre, String texte, boolean texteTronque, String lien,
        ImagePublicationReponse image, long nombreJaime, long nombreCommentaires, boolean jaime,
        boolean enregistree, boolean peutModifier, boolean peutSupprimer, LocalDateTime dateCreation,
        LocalDateTime dateModification) {
}
