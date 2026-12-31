package com.odc.backend.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.MessageConvertisseur;
import com.odc.backend.convertisseur.PersonneConvertisseur;
import com.odc.backend.depot.ConversationDepot;
import com.odc.backend.depot.MessageDepot;
import com.odc.backend.dto.ConversationReponse;
import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.Message;
import com.odc.backend.entite.RoleAffiche;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Conversations de la messagerie : privées (entre deux personnes qui ont le
 * droit de s'écrire) et groupes (un par formation, créé au démarrage pour les
 * formations existantes et à la création d'une formation ; membres calculés par
 * la règle commune).
 * <p>
 * Lot 13 : les conversations de groupe sont désactivées en v1 (le prototype ne
 * prévoit que des messages privés). Tant que app.messagerie.groupes-actives est
 * faux (valeur par défaut) : aucun groupe n'est créé, et ceux qui existent déjà
 * en base sont absents de la liste, des non-lus, de l'état et de « tout lire »,
 * et inaccessibles (404). Aucune donnée n'est supprimée.
 */
@Service
public class ServiceConversations {

    private static final Logger journal = LoggerFactory.getLogger(ServiceConversations.class);

    /** Message renvoyé quand deux personnes n'ont pas encore le droit de s'écrire. */
    public static final String DEMANDE_NECESSAIRE = "Envoyez d'abord une demande de contact.";

    /** Longueur maximale de l'extrait du dernier message. */
    static final int LONGUEUR_EXTRAIT = 100;

    private final ConversationDepot conversationDepot;
    private final MessageDepot messageDepot;
    private final ServiceAnnuaire serviceAnnuaire;
    private final ServiceRelationsMembres serviceRelations;
    private final ServiceActivite serviceActivite;
    private final boolean groupesActives;

    public ServiceConversations(ConversationDepot conversationDepot, MessageDepot messageDepot,
            ServiceAnnuaire serviceAnnuaire, ServiceRelationsMembres serviceRelations,
            ServiceActivite serviceActivite,
            @Value("${app.messagerie.groupes-actives:false}") boolean groupesActives) {
        this.conversationDepot = conversationDepot;
        this.messageDepot = messageDepot;
        this.serviceAnnuaire = serviceAnnuaire;
        this.serviceRelations = serviceRelations;
        this.serviceActivite = serviceActivite;
        this.groupesActives = groupesActives;
    }

    /** Vrai si les conversations de groupe sont activées (app.messagerie.groupes-actives). */
    public boolean groupesActives() {
        return groupesActives;
    }

    /** Résultat de l'ouverture d'une conversation privée : creee vaut true si elle vient d'être créée. */
    public record ConversationOuverte(ConversationReponse conversation, boolean creee) {
    }

    /**
     * Renvoie la conversation privée avec cette personne, ou la crée : 400 avec
     * soi-même, 404 si la personne n'existe pas ou n'est pas active, 403 si les
     * deux n'ont pas le droit de s'écrire.
     */
    @Transactional
    public ConversationOuverte ouvrirPrivee(Utilisateur moi, Long utilisateurId) {
        if (moi.getId().equals(utilisateurId)) {
            throw new RequeteInvalideException("Vous ne pouvez pas ouvrir une conversation avec vous-même.");
        }
        Utilisateur autre = serviceAnnuaire.membreActif(utilisateurId);
        if (!serviceRelations.peutEcrire(moi, autre)) {
            throw new AccesRefuseException(DEMANDE_NECESSAIRE);
        }
        Long a = Math.min(moi.getId(), autre.getId());
        Long b = Math.max(moi.getId(), autre.getId());
        boolean creee = false;
        Conversation conversation = conversationDepot.findByUtilisateurAIdAndUtilisateurBId(a, b).orElse(null);
        if (conversation == null) {
            conversation = conversationDepot.save(Conversation.privee(moi, autre));
            creee = true;
        }
        return new ConversationOuverte(details(moi, List.of(conversation.getId())).get(0), creee);
    }

    /**
     * Au démarrage : crée en une requête le groupe de chaque formation qui n'en a
     * pas encore (formations créées avant la messagerie, ou importées en base).
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void creerGroupesManquants() {
        if (!groupesActives) {
            return;
        }
        int nombre = conversationDepot.creerGroupesManquants();
        if (nombre > 0) {
            journal.info("{} groupe(s) de formation créé(s) au démarrage", nombre);
        }
    }

    /** Crée le groupe d'une nouvelle formation (appelé par ServiceFormation) ; rien si les groupes sont désactivés. */
    @Transactional
    public void creerGroupe(Long formationId) {
        if (!groupesActives) {
            return;
        }
        conversationDepot.creerGroupe(formationId);
    }

    /**
     * Conversations privées de l'utilisateur et groupes dont il est membre, le
     * message le plus récent d'abord.
     */
    @Transactional(readOnly = true)
    public Page<ConversationReponse> lister(Utilisateur moi, Pageable pageable) {
        Page<Long> ids = conversationDepot.idsAccessibles(moi.getId(), groupesActives,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return new PageImpl<>(details(moi, ids.getContent()), ids.getPageable(), ids.getTotalElements());
    }

    /** Total des messages non lus (badge). */
    @Transactional(readOnly = true)
    public long nombreNonLus(Utilisateur moi) {
        return conversationDepot.nombreNonLus(moi.getId(), groupesActives);
    }

    /** La conversation si l'utilisateur en est membre ; 404 sinon (on ne révèle pas qu'elle existe). */
    @Transactional(readOnly = true)
    public Conversation accessible(Utilisateur moi, Long conversationId) {
        if (conversationId == null || !conversationDepot.estAccessible(conversationId, moi.getId(), groupesActives)) {
            throw new RessourceIntrouvableException("Conversation introuvable.");
        }
        return conversationDepot.findByIdIn(List.of(conversationId)).get(0);
    }

    /** Nombre de membres actuels d'un groupe. */
    @Transactional(readOnly = true)
    public long nombreMembres(Conversation groupe) {
        return conversationDepot.membresDesGroupes(List.of(groupe.getFormation().getId()),
                serviceActivite.seuilEnLigne()).stream()
                .mapToLong(ligne -> ((Number) ligne[1]).longValue())
                .findFirst().orElse(0);
    }

    /** Détails de ces conversations, dans le même ordre, en quelques requêtes (aucune par conversation). */
    private List<ConversationReponse> details(Utilisateur moi, List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, Conversation> conversations = conversationDepot.findByIdIn(ids).stream()
                .collect(Collectors.toMap(Conversation::getId, Function.identity()));
        Map<Long, Message> derniers = messageDepot.derniersMessages(ids).stream()
                .collect(Collectors.toMap(message -> message.getConversation().getId(), Function.identity()));
        Map<Long, Long> nonLus = new HashMap<>();
        for (Object[] ligne : conversationDepot.nonLusParConversation(moi.getId(), ids)) {
            nonLus.put(((Number) ligne[0]).longValue(), ((Number) ligne[1]).longValue());
        }
        List<Long> formationIds = conversations.values().stream()
                .filter(conversation -> !conversation.estPrivee())
                .map(conversation -> conversation.getFormation().getId())
                .toList();
        Map<Long, long[]> membres = new HashMap<>();
        if (!formationIds.isEmpty()) {
            for (Object[] ligne : conversationDepot.membresDesGroupes(formationIds, serviceActivite.seuilEnLigne())) {
                membres.put(((Number) ligne[0]).longValue(),
                        new long[] { ((Number) ligne[1]).longValue(), ((Number) ligne[2]).longValue() });
            }
        }
        // Rôle affiché des contacts des conversations privées, en une requête groupée
        Map<Long, RoleAffiche> roles = serviceAnnuaire.rolesAffiches(conversations.values().stream()
                .filter(Conversation::estPrivee).map(conversation -> conversation.autre(moi.getId())).toList());
        List<ConversationReponse> resultat = new ArrayList<>();
        for (Long id : ids) {
            Conversation conversation = conversations.get(id);
            Message dernier = derniers.get(id);
            String extrait = dernier == null ? null : extrait(MessageConvertisseur.texte(dernier));
            long nombreNonLus = nonLus.getOrDefault(id, 0L);
            if (conversation.estPrivee()) {
                Utilisateur autre = conversation.autre(moi.getId());
                RoleAffiche role = roles.get(autre.getId());
                resultat.add(new ConversationReponse(id, conversation.getType(),
                        autre.getPrenom() + " " + autre.getNom(), PersonneConvertisseur.versReponse(autre),
                        serviceActivite.estEnLigne(autre.getDerniereActivite()), null, null, null, extrait,
                        dernier == null ? null : dernier.getDateEnvoi(), nombreNonLus, role,
                        role == null ? null : role.getLibelle()));
            } else {
                long[] compte = membres.getOrDefault(conversation.getFormation().getId(), new long[] { 0, 0 });
                resultat.add(new ConversationReponse(id, conversation.getType(),
                        conversation.getFormation().getIntitule(), null, null, conversation.getFormation().getId(),
                        compte[0], compte[1], extrait, dernier == null ? null : dernier.getDateEnvoi(),
                        nombreNonLus, null, null));
            }
        }
        return resultat;
    }

    private static String extrait(String texte) {
        return texte.length() <= LONGUEUR_EXTRAIT ? texte : texte.substring(0, LONGUEUR_EXTRAIT - 1) + "…";
    }
}
