package com.odc.backend.dto;

/** Réponse à « rejoindre par un lien » : le groupe, et vrai si j'en étais déjà membre (rien n'a changé). */
public record RejoindreGroupeReponse(GroupeCourtReponse groupe, boolean dejaMembre) {
}
