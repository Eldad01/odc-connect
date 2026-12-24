package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.DemandeContactConvertisseur;
import com.odc.backend.depot.DemandeContactDepot;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.dto.DemandeContactReponse;
import com.odc.backend.entite.DemandeContact;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Demandes de contact entre participants. Aucune demande n'est nécessaire
 * entre deux participants d'une même formation validée, ni avec un ADMIN.
 */
@Service
public class ServiceDemandesContact {

    private final DemandeContactDepot demandeDepot;
    private final NotificationDepot notificationDepot;
    private final ServiceAnnuaire serviceAnnuaire;
    private final ServiceRelationsMembres serviceRelations;
    private final Clock horloge;

    public ServiceDemandesContact(DemandeContactDepot demandeDepot, NotificationDepot notificationDepot,
            ServiceAnnuaire serviceAnnuaire, ServiceRelationsMembres serviceRelations, Clock horloge) {
        this.demandeDepot = demandeDepot;
        this.notificationDepot = notificationDepot;
        this.serviceAnnuaire = serviceAnnuaire;
        this.serviceRelations = serviceRelations;
        this.horloge = horloge;
    }

    /**
     * Envoie une demande : 400 à soi-même, à un ADMIN ou dans la même formation ;
     * 404 si le destinataire n'existe pas ou n'est pas actif ; 409 si une demande
     * en attente ou acceptée existe déjà dans un sens ou dans l'autre. Une demande
     * refusée est renvoyée (elle repasse EN_ATTENTE). Le destinataire est notifié.
     */
    @Transactional
    public DemandeContactReponse envoyer(Utilisateur demandeur, Long destinataireId) {
        if (demandeur.getId().equals(destinataireId)) {
            throw new RequeteInvalideException("Vous ne pouvez pas vous envoyer une demande de contact.");
        }
        Utilisateur destinataire = serviceAnnuaire.membreActif(destinataireId);
        if (destinataire.getRole() == Role.ADMIN) {
            throw new RequeteInvalideException(
                    "Pas besoin de demande : vous pouvez écrire directement à un administrateur.");
        }
        if (serviceRelations.ontUneFormationCommune(demandeur, destinataire)) {
            throw new RequeteInvalideException(
                    "Pas besoin de demande : vous avez une formation en commun, écrivez-lui directement.");
        }
        List<DemandeContact> existantes = demandeDepot.entre(demandeur.getId(), destinataire.getId());
        for (DemandeContact existante : existantes) {
            if (existante.getStatut() == StatutDemande.ACCEPTEE) {
                throw new ConflitException("Vous êtes déjà en contact avec ce membre.");
            }
            if (existante.getStatut() == StatutDemande.EN_ATTENTE) {
                throw new ConflitException("Une demande de contact est déjà en attente entre vous et ce membre.");
            }
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        DemandeContact demande = existantes.stream()
                .filter(existante -> existante.getDemandeur().getId().equals(demandeur.getId()))
                .findFirst()
                .orElse(null);
        if (demande == null) {
            demande = demandeDepot.save(new DemandeContact(demandeur, destinataire, maintenant));
        } else {
            demande.renvoyer(maintenant);
        }
        notificationDepot.save(new Notification(destinataire, TypeNotification.DEMANDE_CONTACT, demandeur, null));
        return DemandeContactConvertisseur.versReponse(demande);
    }

    /** Demandes reçues ou envoyées, celles en attente d'abord. */
    @Transactional(readOnly = true)
    public Page<DemandeContactReponse> lister(Utilisateur utilisateur, String sens, Pageable pageable) {
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        Page<DemandeContact> demandes = switch (sens == null ? "recues" : sens) {
            case "recues" -> demandeDepot.recues(utilisateur.getId(), page);
            case "envoyees" -> demandeDepot.envoyees(utilisateur.getId(), page);
            default -> throw new RequeteInvalideException("Le paramètre sens doit valoir recues ou envoyees.");
        };
        return demandes.map(DemandeContactConvertisseur::versReponse);
    }

    /**
     * Accepte ou refuse une demande reçue : 404 si elle n'existe pas ou ne le
     * concerne pas, 403 pour le demandeur, 409 si elle n'est plus en attente.
     * Si elle est acceptée, le demandeur est notifié.
     */
    @Transactional
    public DemandeContactReponse repondre(Utilisateur utilisateur, Long demandeId, StatutDemande decision) {
        if (decision != StatutDemande.ACCEPTEE && decision != StatutDemande.REFUSEE) {
            throw new RequeteInvalideException("La décision doit valoir ACCEPTEE ou REFUSEE.");
        }
        DemandeContact demande = demandeDepot.findById(demandeId)
                .filter(trouvee -> trouvee.getDemandeur().getId().equals(utilisateur.getId())
                        || trouvee.getDestinataire().getId().equals(utilisateur.getId()))
                .orElseThrow(() -> new RessourceIntrouvableException("Demande de contact introuvable."));
        if (!demande.getDestinataire().getId().equals(utilisateur.getId())) {
            throw new AccesRefuseException("Seul le destinataire peut répondre à cette demande.");
        }
        if (demande.getStatut() != StatutDemande.EN_ATTENTE) {
            throw new ConflitException("Cette demande a déjà reçu une réponse.");
        }
        demande.repondre(decision, LocalDateTime.now(horloge));
        if (decision == StatutDemande.ACCEPTEE) {
            notificationDepot.save(new Notification(demande.getDemandeur(), TypeNotification.DEMANDE_ACCEPTEE,
                    utilisateur, null));
        }
        return DemandeContactConvertisseur.versReponse(demande);
    }
}
