package com.odc.backend.entite;

/**
 * Type de notification : offres (US 05) et messagerie (V5 : nouveau message,
 * demande de contact reçue ou acceptée).
 */
public enum TypeNotification {
    NOUVELLE_OFFRE, RAPPEL, NOUVEAU_MESSAGE, DEMANDE_CONTACT, DEMANDE_ACCEPTEE,
    /** V15 : commentaire sur ma publication, ou réponse à mon commentaire. */
    COMMENTAIRE,
    /** V15 : on m'a mentionné dans une publication ou un commentaire. */
    MENTION,
    /** V15 : nouvel événement ouvert aux inscriptions. */
    NOUVEL_EVENEMENT,
    /** V15 : rappel, 24 h avant le début d'un événement où je suis inscrit. */
    RAPPEL_EVENEMENT,
    /** V15 : mon inscription est confirmée (avec le lien Visio). */
    INSCRIPTION_EVENEMENT,
    /** V15 : date, heure, format, lieu ou lien Visio d'un événement où je suis inscrit ont changé. */
    EVENEMENT_MODIFIE,
    /** V15 : un événement où j'étais inscrit est annulé. */
    EVENEMENT_ANNULE,
    /** V15 : nouvelle publication dans un de mes groupes (ou annonce de l'ODC). */
    NOUVELLE_PUBLICATION,
    /** V15 : mon signalement a été traité. */
    SIGNALEMENT_TRAITE,
    /** V16 : ma demande pour rejoindre un groupe est acceptée. */
    ADHESION_ACCEPTEE,
    /** V16 : ma demande pour rejoindre un groupe est refusée (avec le motif s'il y en a un). */
    ADHESION_REFUSEE
}
