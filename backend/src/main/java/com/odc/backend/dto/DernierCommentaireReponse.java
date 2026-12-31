package com.odc.backend.dto;

import java.time.LocalDateTime;

/**
 * Le commentaire le plus récent d'une publication, affiché sous elle dans le fil
 * (lot 14) : auteur (sans e-mail), extrait de 150 caractères au plus et date.
 * Un commentaire gardé « supprimé » n'est jamais choisi.
 */
public record DernierCommentaireReponse(Long id, PersonneReponse auteur, String extrait,
        LocalDateTime dateCreation) {
}
