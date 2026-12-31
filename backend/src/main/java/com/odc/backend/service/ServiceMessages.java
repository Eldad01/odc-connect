package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.MessageConvertisseur;
import com.odc.backend.depot.LectureConversationDepot;
import com.odc.backend.depot.MessageDepot;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.LectureReponse;
import com.odc.backend.dto.MessageConversationReponse;
import com.odc.backend.dto.ParametresMessagerieReponse;
import com.odc.backend.dto.StatutLecture;
import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.Message;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Messages d'une conversation : lecture (par pages de 30, historique, nouveaux
 * messages), envoi, position de lecture, confirmations de lecture et
 * modération par l'ADMIN. Le contenu des messages n'est jamais écrit dans les
 * journaux.
 */
@Service
public class ServiceMessages {

    /** Longueur maximale d'un message, après suppression des espaces autour. */
    static final int LONGUEUR_MAX = 2000;

    private final ServiceConversations serviceConversations;
    private final ServiceRelationsMembres serviceRelations;
    private final MessageDepot messageDepot;
    private final LectureConversationDepot lectureDepot;
    private final NotificationDepot notificationDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final VersionsMessagerie versions;
    private final ParametresNotificationDepot parametresDepot;
    private final Clock horloge;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceMessages(ServiceConversations serviceConversations, ServiceRelationsMembres serviceRelations,
            MessageDepot messageDepot, LectureConversationDepot lectureDepot, NotificationDepot notificationDepot,
            UtilisateurDepot utilisateurDepot, VersionsMessagerie versions, Clock horloge,
            ParametresNotificationDepot parametresDepot,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.serviceConversations = serviceConversations;
        this.serviceRelations = serviceRelations;
        this.messageDepot = messageDepot;
        this.lectureDepot = lectureDepot;
        this.notificationDepot = notificationDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.versions = versions;
        this.horloge = horloge;
        this.parametresDepot = parametresDepot;
    }

    /**
     * Messages du plus ancien au plus récent. Sans paramètre : les 30 derniers ;
     * avant : les 30 qui précèdent ce message ; apres : les nouveaux messages
     * (100 au plus). 404 si la conversation n'est pas accessible.
     */
    @Transactional(readOnly = true)
    public List<MessageConversationReponse> lister(Utilisateur moi, Long conversationId, Long avant, Long apres) {
        if (avant != null && apres != null) {
            throw new RequeteInvalideException("Utilisez avant ou apres, pas les deux.");
        }
        Conversation conversation = serviceConversations.accessible(moi, conversationId);
        List<Message> messages;
        if (apres != null) {
            messages = messageDepot.findTop100ByConversationIdAndIdGreaterThanOrderByIdAsc(conversationId, apres);
        } else {
            messages = new ArrayList<>(avant != null
                    ? messageDepot.findTop30ByConversationIdAndIdLessThanOrderByIdDesc(conversationId, avant)
                    : messageDepot.findTop30ByConversationIdOrderByIdDesc(conversationId));
            Collections.reverse(messages);
        }
        return messages.stream().map(convertisseur(moi, conversation)).toList();
    }

    /**
     * Envoie un message (1 à 2000 caractères après suppression des espaces
     * autour). Conversation privée : il faut toujours avoir le droit d'écrire à
     * l'autre, qui reçoit une seule notification NOUVEAU_MESSAGE non lue par
     * conversation. Groupe : pas de notification.
     */
    @Transactional
    public MessageConversationReponse envoyer(Utilisateur moi, Long conversationId, String contenu) {
        String texte = contenu == null ? "" : contenu.strip();
        if (texte.isEmpty() || texte.length() > LONGUEUR_MAX) {
            throw new RequeteInvalideException("Le message doit contenir entre 1 et " + LONGUEUR_MAX + " caractères.");
        }
        Conversation conversation = serviceConversations.accessible(moi, conversationId);
        Utilisateur destinataire = null;
        if (conversation.estPrivee()) {
            destinataire = conversation.autre(moi.getId());
            if (destinataire.getStatut() != StatutCompte.ACTIF) {
                throw new AccesRefuseException("Ce membre n'est plus actif : vous ne pouvez plus lui écrire.");
            }
            if (!serviceRelations.peutEcrire(moi, destinataire)) {
                throw new AccesRefuseException(ServiceConversations.DEMANDE_NECESSAIRE);
            }
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Message message = messageDepot.save(new Message(conversation, utilisateurDepot.getReferenceById(moi.getId()),
                texte));
        // Son propre message est lu : il ne compte jamais dans ses non lus.
        lectureDepot.lireJusqua(conversationId, moi.getId(), message.getId(), maintenant);
        if (destinataire != null) {
            notifierNouveauMessage(destinataire, moi, conversation, maintenant);
        }
        return convertisseur(moi, conversation).apply(message);
    }

    /**
     * Enregistre que l'utilisateur a lu jusqu'à ce message (jamais en arrière)
     * et marque lues ses notifications de la conversation. 404 si le message
     * n'appartient pas à la conversation.
     */
    @Transactional
    public LectureReponse lire(Utilisateur moi, Long conversationId, Long dernierMessageId) {
        serviceConversations.accessible(moi, conversationId);
        Message message = messageDepot.findById(dernierMessageId)
                .filter(trouve -> trouve.getConversation().getId().equals(conversationId))
                .orElseThrow(() -> new RessourceIntrouvableException("Message introuvable dans cette conversation."));
        lectureDepot.lireJusqua(conversationId, moi.getId(), message.getId(), LocalDateTime.now(horloge));
        notificationDepot.marquerConversationLue(moi.getId(), conversationId);
        // Ses non-lus et les confirmations de lecture des autres changent (requêtes groupées : à signaler).
        versions.conversationsModifiees(List.of(conversationId));
        return new LectureReponse(conversationId, lectureDepot.dernierLu(conversationId, moi.getId()));
    }

    /**
     * « Tout marquer comme lu » (lot 14) : toutes ses conversations (privées, et
     * groupes s'ils sont activés) sont lues jusqu'au dernier message, et ses notifications de
     * messagerie sont marquées lues. Renvoie le nombre de conversations concernées.
     */
    @Transactional
    public long toutLire(Utilisateur moi) {
        int conversations = lectureDepot.toutLire(moi.getId(), serviceConversations.groupesActives(),
                LocalDateTime.now(horloge));
        notificationDepot.marquerConversationsLues(moi.getId());
        // Ses non-lus et les confirmations de lecture des autres changent dans ses conversations.
        versions.conversationsModifiees(versions.profil(moi.getId()).conversations());
        versions.utilisateurModifie(moi.getId());
        return conversations;
    }

    /** Messages épinglés d'une conversation (membres seulement) ; 404 si les groupes sont désactivés. */
    @Transactional(readOnly = true)
    public List<MessageConversationReponse> epingles(Utilisateur moi, Long conversationId) {
        if (!serviceConversations.groupesActives()) {
            throw new RessourceIntrouvableException("Conversation introuvable.");
        }
        Conversation conversation = serviceConversations.accessible(moi, conversationId);
        return messageDepot.findByConversationIdAndEpingleTrueAndSupprimeLeIsNullOrderByIdAsc(conversationId)
                .stream().map(convertisseur(moi, conversation)).toList();
    }

    /** ADMIN : épingle ou détache un message de groupe ; 400 pour un message privé, 409 s'il est supprimé. */
    @Transactional
    public MessageConversationReponse epingler(Utilisateur admin, Long messageId, boolean epingle) {
        if (!serviceConversations.groupesActives()) {
            // Épingler ne concerne que les groupes : sans groupes, la route n'existe pas (lot 13).
            throw new RessourceIntrouvableException("Message introuvable.");
        }
        Message message = messageAccessible(admin, messageId);
        Conversation conversation = serviceConversations.accessible(admin, message.getConversation().getId());
        if (conversation.estPrivee()) {
            throw new RequeteInvalideException("Seuls les messages de groupe peuvent être épinglés.");
        }
        if (message.estSupprime()) {
            throw new ConflitException("Un message supprimé ne peut pas être épinglé.");
        }
        message.setEpingle(epingle);
        return convertisseur(admin, conversation).apply(message);
    }

    /** ADMIN : marque un message supprimé (son contenu n'est plus jamais renvoyé). */
    @Transactional
    public void supprimer(Utilisateur admin, Long messageId) {
        Message message = messageAccessible(admin, messageId);
        message.supprimer(utilisateurDepot.getReferenceById(admin.getId()), LocalDateTime.now(horloge));
        message.setEpingle(false);
        serviceJournal.tracer(ActionAdmin.MESSAGE_SUPPRIME, TypeCibleJournal.MESSAGE, messageId);
    }

    @Transactional(readOnly = true)
    public ParametresMessagerieReponse parametres(Utilisateur moi) {
        return new ParametresMessagerieReponse(moi.isConfirmationLecture());
    }

    /** Active ou désactive ses confirmations de lecture (réciproque, comme sur WhatsApp). */
    @Transactional
    public ParametresMessagerieReponse modifierParametres(Utilisateur moi, boolean confirmationLecture) {
        Utilisateur utilisateur = utilisateurDepot.findById(moi.getId())
                .orElseThrow(() -> new RessourceIntrouvableException("Utilisateur connecté introuvable."));
        utilisateur.setConfirmationLecture(confirmationLecture);
        // Les confirmations de lecture affichées changent dans toutes ses conversations.
        versions.conversationsModifiees(versions.profil(moi.getId()).conversations());
        return new ParametresMessagerieReponse(confirmationLecture);
    }

    /** Le message, si sa conversation est accessible à l'utilisateur ; 404 sinon. */
    private Message messageAccessible(Utilisateur utilisateur, Long messageId) {
        Message message = messageDepot.findById(messageId)
                .orElseThrow(() -> new RessourceIntrouvableException("Message introuvable."));
        try {
            serviceConversations.accessible(utilisateur, message.getConversation().getId());
        } catch (RessourceIntrouvableException e) {
            throw new RessourceIntrouvableException("Message introuvable.");
        }
        return message;
    }

    /**
     * Une seule notification NOUVEAU_MESSAGE non lue par conversation et par
     * destinataire ; aucune s'il a coupé la préférence « messages privés » (le
     * nombre de messages non lus de la messagerie, lui, ne change pas).
     */
    private void notifierNouveauMessage(Utilisateur destinataire, Utilisateur expediteur, Conversation conversation,
            LocalDateTime maintenant) {
        boolean messagesPrives = parametresDepot.findById(destinataire.getId())
                .map(ParametresNotification::isMessagesPrives).orElse(true);
        if (!messagesPrives) {
            return;
        }
        Notification notification = notificationDepot.findFirstByParticipantIdAndConversationIdAndTypeAndLueFalse(
                destinataire.getId(), conversation.getId(), TypeNotification.NOUVEAU_MESSAGE).orElse(null);
        if (notification == null) {
            notification = new Notification(destinataire, TypeNotification.NOUVEAU_MESSAGE,
                    utilisateurDepot.getReferenceById(expediteur.getId()), conversation);
        } else {
            notification.setUtilisateurLie(utilisateurDepot.getReferenceById(expediteur.getId()));
        }
        notification.setDateEnvoi(maintenant);
        notificationDepot.save(notification);
    }

    /**
     * Prépare la conversion des messages avec leurs confirmations de lecture.
     * Réciprocité : si l'utilisateur connecté a désactivé ses confirmations, il
     * n'en voit aucune ; une personne qui les a désactivées n'est jamais comptée
     * comme ayant lu.
     */
    private Function<Message, MessageConversationReponse> convertisseur(Utilisateur moi, Conversation conversation) {
        if (!moi.isConfirmationLecture()) {
            return message -> MessageConvertisseur.versReponse(message, moi.getId(), null, null, null);
        }
        if (conversation.estPrivee()) {
            Utilisateur autre = conversation.autre(moi.getId());
            Long luParAutre = autre.isConfirmationLecture()
                    ? lectureDepot.dernierLu(conversation.getId(), autre.getId())
                    : null;
            return message -> {
                if (!estDe(message, moi)) {
                    return MessageConvertisseur.versReponse(message, moi.getId(), null, null, null);
                }
                StatutLecture statut = luParAutre != null && luParAutre >= message.getId() ? StatutLecture.LU
                        : StatutLecture.ENVOYE;
                return MessageConvertisseur.versReponse(message, moi.getId(), statut, null, null);
            };
        }
        List<Long> lectures = lectureDepot.lecteursDuGroupe(conversation.getId()).stream()
                .filter(ligne -> ((Number) ligne[0]).longValue() != moi.getId())
                .map(ligne -> ((Number) ligne[1]).longValue())
                .toList();
        int totalMembres = (int) Math.max(0, serviceConversations.nombreMembres(conversation) - 1);
        return message -> {
            if (!estDe(message, moi)) {
                return MessageConvertisseur.versReponse(message, moi.getId(), null, null, null);
            }
            int luPar = (int) lectures.stream().filter(dernierLu -> dernierLu >= message.getId()).count();
            return MessageConvertisseur.versReponse(message, moi.getId(), null, luPar, totalMembres);
        };
    }

    private static boolean estDe(Message message, Utilisateur utilisateur) {
        return message.getExpediteur().getId().equals(utilisateur.getId());
    }
}
