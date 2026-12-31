package com.odc.backend.entite;

/**
 * Tri de la liste des offres : RECENTES (par défaut, la plus récente d'abord) ou
 * DATE_LIMITE (la date limite la plus proche d'abord ; offres sans date limite à la fin).
 */
public enum TriOffres {
    RECENTES, DATE_LIMITE
}
