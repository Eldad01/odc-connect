package com.odc.backend.entite;

/**
 * Type de notification : offres (US 05) et messagerie (V5 : nouveau message,
 * demande de contact reçue ou acceptée).
 */
public enum TypeNotification {
    NOUVELLE_OFFRE, RAPPEL, NOUVEAU_MESSAGE, DEMANDE_CONTACT, DEMANDE_ACCEPTEE
}
