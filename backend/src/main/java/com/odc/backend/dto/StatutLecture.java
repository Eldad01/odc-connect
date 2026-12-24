package com.odc.backend.dto;

/** Confirmation de lecture d'un message privé envoyé par l'utilisateur connecté. */
public enum StatutLecture {
    /** Le message est envoyé ; l'autre ne l'a pas lu (ou ne partage pas ses confirmations). */
    ENVOYE,
    /** L'autre a lu le message. */
    LU
}
