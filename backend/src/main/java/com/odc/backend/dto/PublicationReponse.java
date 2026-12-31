package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Une publication. Dans le fil, texte est un extrait de 300 caractères au plus
 * (texteTronque vrai s'il est coupé) ; dans le détail, le texte complet.
 * Une seule pièce jointe : image, lien ou sondage. nombreCommentaires ne compte
 * pas un commentaire gardé « supprimé » (ses réponses, si).
 * Lot 14 : dernierCommentaire, le commentaire le plus récent (null s'il n'y en a pas).
 */
public record PublicationReponse(Long id, AuteurReponse auteur, CategoriePublicationReponse categorie,
        GroupeCourtReponse groupe, String titre, String texte, boolean texteTronque, String lien,
        ImagePublicationReponse image, long nombreJaime, long nombreCommentaires, boolean jaime,
        boolean enregistree, boolean peutModifier, boolean peutSupprimer, LocalDateTime dateCreation,
        LocalDateTime dateModification, SondageReponse sondage, List<PersonneReponse> mentions,
        DernierCommentaireReponse dernierCommentaire) {
}
