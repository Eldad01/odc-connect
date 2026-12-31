package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Un commentaire. Un commentaire principal supprimé qui a des réponses garde sa
 * place : supprime vaut true et texte vaut null. reponses : pour un commentaire
 * principal, ses 3 réponses les plus récentes (les autres : GET /commentaires/{id}/reponses).
 */
public record CommentaireReponse(Long id, Long publicationId, Long parentId, AuteurReponse auteur, String texte,
        boolean supprime, List<PersonneReponse> mentions, long nombreJaime, boolean jaime, boolean peutSupprimer,
        LocalDateTime dateCreation, long nombreReponses, List<CommentaireReponse> reponses) {
}
