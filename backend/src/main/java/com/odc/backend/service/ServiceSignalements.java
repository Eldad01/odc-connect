package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.SignalementConvertisseur;
import com.odc.backend.depot.MessageDepot;
import com.odc.backend.depot.SignalementDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.SignalementReponse;
import com.odc.backend.entite.CategorieSignalement;
import com.odc.backend.entite.Message;
import com.odc.backend.entite.Signalement;
import com.odc.backend.entite.StatutSignalement;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/** Signalements d'un message ou d'un membre, traités par l'ADMIN. */
@Service
public class ServiceSignalements {

    /** Longueur maximale du motif, après suppression des espaces autour. */
    static final int LONGUEUR_MAX_MOTIF = 500;

    private final SignalementDepot signalementDepot;
    private final MessageDepot messageDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final ServiceConversations serviceConversations;
    private final ServiceAnnuaire serviceAnnuaire;
    private final Clock horloge;
    private final ApplicationEventPublisher evenements;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceSignalements(SignalementDepot signalementDepot, MessageDepot messageDepot,
            UtilisateurDepot utilisateurDepot, ServiceConversations serviceConversations,
            ServiceAnnuaire serviceAnnuaire, Clock horloge, ApplicationEventPublisher evenements,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.signalementDepot = signalementDepot;
        this.messageDepot = messageDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.serviceConversations = serviceConversations;
        this.serviceAnnuaire = serviceAnnuaire;
        this.horloge = horloge;
        this.evenements = evenements;
    }

    /** Ancienne forme : motif libre, enregistré comme AUTRE. */
    @Transactional
    public SignalementReponse signaler(Utilisateur auteur, Long messageId, Long membreId, String motif) {
        return signaler(auteur, messageId, membreId, null, null, motif);
    }

    /**
     * Signale un message ou un membre : exactement une cible, jamais soi-même ;
     * le message doit être visible par l'auteur (404 sinon) ; 409 si l'auteur a
     * déjà un signalement ouvert sur la même cible. Motif : une catégorie et un
     * texte facultatif (details, ou l'ancien « motif »), obligatoire pour AUTRE ;
     * sans catégorie, le texte est obligatoire et la catégorie vaut AUTRE.
     */
    @Transactional
    public SignalementReponse signaler(Utilisateur auteur, Long messageId, Long membreId,
            CategorieSignalement categorie, String details, String motif) {
        if ((messageId == null) == (membreId == null)) {
            throw new RequeteInvalideException("Indiquez soit un message (messageId), soit un membre (membreId).");
        }
        String brut = details != null && !details.isBlank() ? details : motif;
        String texte = brut == null ? "" : brut.strip();
        if (texte.length() > LONGUEUR_MAX_MOTIF) {
            throw new RequeteInvalideException(
                    "Le motif doit contenir entre 1 et " + LONGUEUR_MAX_MOTIF + " caractères.");
        }
        CategorieSignalement choisie = categorie == null ? CategorieSignalement.AUTRE : categorie;
        if (texte.isEmpty() && choisie == CategorieSignalement.AUTRE) {
            throw new RequeteInvalideException(categorie == null
                    ? "Le motif doit contenir entre 1 et " + LONGUEUR_MAX_MOTIF + " caractères."
                    : "Précisez le motif quand vous choisissez « Autre ».");
        }
        if (texte.isEmpty()) {
            texte = choisie.getLibelle();
        }
        Message message = null;
        Utilisateur membre = null;
        if (messageId != null) {
            message = messageVisible(auteur, messageId);
            if (message.getExpediteur().getId().equals(auteur.getId())) {
                throw new RequeteInvalideException("Vous ne pouvez pas signaler votre propre message.");
            }
            if (signalementDepot.existsByAuteurIdAndMessageIdAndStatut(auteur.getId(), messageId,
                    StatutSignalement.OUVERT)) {
                throw new ConflitException("Vous avez déjà signalé ce message.");
            }
        } else {
            if (membreId.equals(auteur.getId())) {
                throw new RequeteInvalideException("Vous ne pouvez pas vous signaler vous-même.");
            }
            membre = serviceAnnuaire.membreActif(membreId);
            if (signalementDepot.existsByAuteurIdAndMembreIdAndStatut(auteur.getId(), membreId,
                    StatutSignalement.OUVERT)) {
                throw new ConflitException("Vous avez déjà signalé ce membre.");
            }
        }
        Signalement signalement = signalementDepot.save(new Signalement(
                utilisateurDepot.getReferenceById(auteur.getId()), message, membre, choisie, texte,
                LocalDateTime.now(horloge)));
        boolean prioritaire = !signalementDepot.prioritaires(List.of(signalement.getId())).isEmpty();
        return SignalementConvertisseur.versReponse(signalement, prioritaire);
    }

    /**
     * ADMIN : signalements d'un statut (ou tous) : les prioritaires d'abord, puis
     * les ouverts, du plus ancien au plus récent. Trois requêtes par page.
     */
    @Transactional(readOnly = true)
    public Page<SignalementReponse> lister(StatutSignalement statut, Pageable pageable) {
        Page<Long> ids = signalementDepot.listerIdentifiants(statut == null ? null : statut.name(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        if (ids.isEmpty()) {
            return ids.map(id -> (SignalementReponse) null);
        }
        Map<Long, Signalement> parId = signalementDepot.findByIdIn(ids.getContent()).stream()
                .collect(Collectors.toMap(Signalement::getId, Function.identity()));
        Set<Long> prioritaires = new HashSet<>(signalementDepot.prioritaires(ids.getContent()));
        return ids.map(id -> SignalementConvertisseur.versReponse(parId.get(id), prioritaires.contains(id)));
    }

    /**
     * ADMIN : traite un signalement ouvert (409 s'il est déjà traité) et, si
     * demandé, marque le message signalé supprimé (400 pour un membre).
     */
    @Transactional
    public SignalementReponse traiter(Utilisateur admin, Long signalementId, boolean supprimerMessage) {
        Signalement signalement = signalementDepot.findById(signalementId)
                .orElseThrow(() -> new RessourceIntrouvableException("Signalement introuvable."));
        if (signalement.getStatut() == StatutSignalement.TRAITE) {
            throw new ConflitException("Ce signalement a déjà été traité.");
        }
        if (supprimerMessage && signalement.getMessage() == null) {
            throw new RequeteInvalideException("Ce signalement concerne un membre : il n'y a pas de message à supprimer.");
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Utilisateur moderateur = utilisateurDepot.getReferenceById(admin.getId());
        if (supprimerMessage) {
            signalement.getMessage().supprimer(moderateur, maintenant);
            signalement.getMessage().setEpingle(false);
        }
        signalement.traiter(moderateur, maintenant);
        serviceJournal.tracer(ActionAdmin.SIGNALEMENT_TRAITE, TypeCibleJournal.SIGNALEMENT, signalementId,
                Map.of("supprimerMessage", supprimerMessage));
        evenements.publishEvent(new SignalementTraite(signalement.getId(), signalement.getAuteur().getId(),
                admin.getId()));
        return SignalementConvertisseur.versReponse(signalement);
    }

    private Message messageVisible(Utilisateur auteur, Long messageId) {
        Message message = messageDepot.findById(messageId)
                .orElseThrow(() -> new RessourceIntrouvableException("Message introuvable."));
        try {
            serviceConversations.accessible(auteur, message.getConversation().getId());
        } catch (RessourceIntrouvableException e) {
            throw new RessourceIntrouvableException("Message introuvable.");
        }
        return message;
    }
}
