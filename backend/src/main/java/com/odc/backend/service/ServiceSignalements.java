package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;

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
import com.odc.backend.entite.Message;
import com.odc.backend.entite.Signalement;
import com.odc.backend.entite.StatutSignalement;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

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

    public ServiceSignalements(SignalementDepot signalementDepot, MessageDepot messageDepot,
            UtilisateurDepot utilisateurDepot, ServiceConversations serviceConversations,
            ServiceAnnuaire serviceAnnuaire, Clock horloge, ApplicationEventPublisher evenements) {
        this.signalementDepot = signalementDepot;
        this.messageDepot = messageDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.serviceConversations = serviceConversations;
        this.serviceAnnuaire = serviceAnnuaire;
        this.horloge = horloge;
        this.evenements = evenements;
    }

    /**
     * Signale un message ou un membre : exactement une cible, jamais soi-même ;
     * le message doit être visible par l'auteur (404 sinon) ; 409 si l'auteur a
     * déjà un signalement ouvert sur la même cible.
     */
    @Transactional
    public SignalementReponse signaler(Utilisateur auteur, Long messageId, Long membreId, String motif) {
        if ((messageId == null) == (membreId == null)) {
            throw new RequeteInvalideException("Indiquez soit un message (messageId), soit un membre (membreId).");
        }
        String texte = motif == null ? "" : motif.strip();
        if (texte.isEmpty() || texte.length() > LONGUEUR_MAX_MOTIF) {
            throw new RequeteInvalideException(
                    "Le motif doit contenir entre 1 et " + LONGUEUR_MAX_MOTIF + " caractères.");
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
                utilisateurDepot.getReferenceById(auteur.getId()), message, membre, texte,
                LocalDateTime.now(horloge)));
        return SignalementConvertisseur.versReponse(signalement);
    }

    /** ADMIN : signalements d'un statut (ou tous), les ouverts d'abord, du plus ancien au plus récent. */
    @Transactional(readOnly = true)
    public Page<SignalementReponse> lister(StatutSignalement statut, Pageable pageable) {
        return signalementDepot.lister(statut, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()))
                .map(SignalementConvertisseur::versReponse);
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
