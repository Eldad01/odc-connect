package com.odc.backend.entite;

import java.util.Set;

/** Filtre « categorie » du centre de notifications (GET /notifications?categorie=). */
public enum CategorieNotification {
    COMMENTAIRES(Set.of(TypeNotification.COMMENTAIRE)),
    MENTIONS(Set.of(TypeNotification.MENTION)),
    MESSAGES(Set.of(TypeNotification.NOUVEAU_MESSAGE, TypeNotification.DEMANDE_CONTACT,
            TypeNotification.DEMANDE_ACCEPTEE)),
    EVENEMENTS(Set.of(TypeNotification.NOUVEL_EVENEMENT, TypeNotification.RAPPEL_EVENEMENT,
            TypeNotification.INSCRIPTION_EVENEMENT, TypeNotification.EVENEMENT_MODIFIE,
            TypeNotification.EVENEMENT_ANNULE));

    private final Set<TypeNotification> types;

    CategorieNotification(Set<TypeNotification> types) {
        this.types = types;
    }

    public Set<TypeNotification> types() {
        return types;
    }
}
