package com.odc.backend.dto;

import java.util.List;

/** Contributions d'un membre visibles par moi : leur nombre et les dernières. */
public record ContributionsReponse(long nombre, List<PublicationReponse> dernieres) {
}
