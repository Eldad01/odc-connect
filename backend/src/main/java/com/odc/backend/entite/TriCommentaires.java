package com.odc.backend.entite;

/**
 * Tri des commentaires principaux d'une publication : RECENTS (par défaut, le plus
 * récent d'abord), ANCIENS (le plus ancien d'abord) ou POPULAIRES (le plus de
 * « j'aime » d'abord, puis le plus récent). Les réponses restent les plus récentes d'abord.
 */
public enum TriCommentaires {
    RECENTS, ANCIENS, POPULAIRES
}
