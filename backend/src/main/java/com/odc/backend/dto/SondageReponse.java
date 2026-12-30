package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Sondage d'une publication. Les résultats par option (votes, pourcentage) ne
 * sont visibles qu'après avoir voté, une fois le sondage fermé, ou pour l'auteur
 * et l'administrateur (resultatsVisibles) ; nombreVotes est toujours donné.
 */
public record SondageReponse(String question, List<OptionSondageReponse> options, long nombreVotes,
        LocalDateTime dateFin, boolean ouvert, Long monVote, boolean resultatsVisibles) {
}
