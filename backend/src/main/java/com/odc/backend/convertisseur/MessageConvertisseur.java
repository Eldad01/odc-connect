package com.odc.backend.convertisseur;

import com.odc.backend.dto.MessageConversationReponse;
import com.odc.backend.dto.StatutLecture;
import com.odc.backend.entite.Message;

/** Passe d'un message au DTO renvoyé par l'API ; le contenu d'un message supprimé n'est jamais renvoyé. */
public final class MessageConvertisseur {

    /** Texte affiché à la place d'un message supprimé. */
    public static final String MESSAGE_SUPPRIME = "Ce message a été supprimé";

    private MessageConvertisseur() {
    }

    public static MessageConversationReponse versReponse(Message message, Long moiId, StatutLecture statutLecture,
            Integer luPar, Integer totalMembres) {
        return new MessageConversationReponse(message.getId(), message.getConversation().getId(),
                PersonneConvertisseur.versReponse(message.getExpediteur()),
                message.getExpediteur().getId().equals(moiId), texte(message), message.estSupprime(),
                message.isEpingle(), message.getDateEnvoi(), statutLecture, luPar, totalMembres);
    }

    /** Le contenu du message, ou « Ce message a été supprimé ». */
    public static String texte(Message message) {
        return message.estSupprime() ? MESSAGE_SUPPRIME : message.getContenu();
    }
}
