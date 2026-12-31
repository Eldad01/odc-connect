package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.DemandeAdhesionConvertisseur;
import com.odc.backend.convertisseur.FormationConvertisseur;
import com.odc.backend.depot.DemandeAdhesionDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.DemandeAdhesionReponse;
import com.odc.backend.dto.GroupeARejoindreReponse;
import com.odc.backend.entite.DemandeAdhesion;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Demandes d'adhésion à un groupe : un participant ACTIF demande, un
 * administrateur accepte (la personne devient MEMBRE) ou refuse. Accepter ne
 * crée aucune formation validée (seul un lien d'invitation le fait).
 */
@Service
public class ServiceAdhesions {

    private static final Logger journal = LoggerFactory.getLogger(ServiceAdhesions.class);

    /** Délai avant de pouvoir redemander après un refus. */
    static final int JOURS_AVANT_NOUVELLE_DEMANDE = 30;

    static final int LONGUEUR_MAX_TEXTE = 500;

    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final DemandeAdhesionDepot demandeDepot;
    private final GroupeDepot groupeDepot;
    private final MembreGroupeDepot membreDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceAdhesions(DemandeAdhesionDepot demandeDepot, GroupeDepot groupeDepot,
            MembreGroupeDepot membreDepot, UtilisateurDepot utilisateurDepot, ApplicationEventPublisher evenements,
            Clock horloge,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.demandeDepot = demandeDepot;
        this.groupeDepot = groupeDepot;
        this.membreDepot = membreDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.evenements = evenements;
        this.horloge = horloge;
    }

    /** Groupes dont je ne suis pas membre, avec leur nombre de membres actifs et ma demande en attente éventuelle. */
    @Transactional(readOnly = true)
    public Page<GroupeARejoindreReponse> aRejoindre(Utilisateur moi, Long formationId, Pageable pageable) {
        Page<Groupe> groupes = groupeDepot.aRejoindre(moi.getId(), formationId,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        List<Long> ids = groupes.map(Groupe::getId).getContent();
        if (ids.isEmpty()) {
            return groupes.map(g -> (GroupeARejoindreReponse) null);
        }
        Map<Long, Long> nombres = membreDepot.compter(ids, LocalDateTime.now(horloge)).stream()
                .collect(Collectors.toMap(MembreGroupeDepot.CompteursGroupe::getGroupeId,
                        MembreGroupeDepot.CompteursGroupe::getNombreMembres));
        Set<Long> enAttente = new HashSet<>(demandeDepot.groupesEnAttente(moi.getId(), ids));
        return groupes.map(g -> new GroupeARejoindreReponse(g.getId(), g.getIntitule(),
                FormationConvertisseur.versReponse(g.getFormation()), nombres.getOrDefault(g.getId(), 0L),
                enAttente.contains(g.getId())));
    }

    /**
     * Demande à rejoindre un groupe ; 404 si le groupe n'existe pas ; 409 si
     * déjà membre, si une demande est en attente, ou si la dernière a été refusée
     * il y a moins de 30 jours.
     */
    @Transactional
    public DemandeAdhesionReponse demander(Utilisateur moi, Long groupeId, String message) {
        Groupe groupe = groupeDepot.trouverAvecFormation(groupeId)
                .orElseThrow(() -> new RessourceIntrouvableException("Groupe introuvable."));
        if (membreDepot.existsById(new MembreGroupeId(groupeId, moi.getId()))) {
            throw new ConflitException("Vous êtes déjà membre de ce groupe.");
        }
        if (demandeDepot.existsByGroupeIdAndDemandeurIdAndStatut(groupeId, moi.getId(), StatutDemande.EN_ATTENTE)) {
            throw new ConflitException("Vous avez déjà une demande en attente pour ce groupe.");
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        LocalDateTime refus = demandeDepot.dernierRefus(groupeId, moi.getId());
        if (refus != null && refus.plusDays(JOURS_AVANT_NOUVELLE_DEMANDE).isAfter(maintenant)) {
            throw new ConflitException("Votre dernière demande a été refusée : vous pourrez en envoyer une nouvelle à partir du "
                    + refus.plusDays(JOURS_AVANT_NOUVELLE_DEMANDE).format(FORMAT_DATE) + ".");
        }
        DemandeAdhesion demande = demandeDepot.save(new DemandeAdhesion(groupe,
                utilisateurDepot.getReferenceById(moi.getId()), texte(message), maintenant));
        journal.info("Demande d'adhésion envoyée : groupe id {}, demande id {}", groupeId, demande.getId());
        return DemandeAdhesionConvertisseur.versReponse(demandeDepot.trouver(demande.getId()).orElseThrow());
    }

    /** ADMIN : demandes d'un statut (ou toutes), en attente d'abord, la plus ancienne en premier. */
    @Transactional(readOnly = true)
    public Page<DemandeAdhesionReponse> lister(StatutDemande statut, Pageable pageable) {
        return demandeDepot.lister(statut, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()))
                .map(DemandeAdhesionConvertisseur::versReponse);
    }

    /**
     * ADMIN : accepte (la personne devient MEMBRE du groupe, sans doublon) ou
     * refuse (motif facultatif). 400 si la décision est EN_ATTENTE ; 409 si la
     * demande est déjà traitée, ou si le compte n'est plus ACTIF pour une
     * acceptation.
     */
    @Transactional
    public DemandeAdhesionReponse traiter(Utilisateur admin, Long demandeId, StatutDemande decision, String motif) {
        if (decision == null || decision == StatutDemande.EN_ATTENTE) {
            throw new RequeteInvalideException("La décision doit être ACCEPTEE ou REFUSEE.");
        }
        DemandeAdhesion demande = demandeDepot.trouver(demandeId)
                .orElseThrow(() -> new RessourceIntrouvableException("Demande introuvable."));
        if (demande.getStatut() != StatutDemande.EN_ATTENTE) {
            throw new ConflitException("Cette demande a déjà été traitée.");
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Utilisateur demandeur = demande.getDemandeur();
        if (decision == StatutDemande.ACCEPTEE) {
            if (demandeur.getStatut() != StatutCompte.ACTIF) {
                throw new ConflitException("Ce compte n'est plus actif : la demande ne peut pas être acceptée.");
            }
            MembreGroupeId cle = new MembreGroupeId(demande.getGroupe().getId(), demandeur.getId());
            if (!membreDepot.existsById(cle)) {
                membreDepot.save(new MembreGroupe(demande.getGroupe(), demandeur, RoleGroupe.MEMBRE, maintenant));
            }
        }
        demande.traiter(decision, decision == StatutDemande.REFUSEE ? texte(motif) : null,
                utilisateurDepot.getReferenceById(admin.getId()), maintenant);
        evenements.publishEvent(new DemandeAdhesionTraitee(demande.getId(), demandeur.getId(), admin.getId(),
                decision == StatutDemande.ACCEPTEE));
        journal.info("Demande d'adhésion {} : id {}, groupe id {}", decision, demandeId, demande.getGroupe().getId());
        serviceJournal.tracer(decision == StatutDemande.ACCEPTEE ? ActionAdmin.ADHESION_ACCEPTEE
                : ActionAdmin.ADHESION_REFUSEE, TypeCibleJournal.DEMANDE_ADHESION, demandeId,
                Map.of("groupeId", demande.getGroupe().getId()));
        return DemandeAdhesionConvertisseur.versReponse(demande);
    }

    /** Texte facultatif : espaces retirés, vide devient null. */
    private static String texte(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        String texte = valeur.strip();
        if (texte.length() > LONGUEUR_MAX_TEXTE) {
            throw new RequeteInvalideException("Le texte ne doit pas dépasser " + LONGUEUR_MAX_TEXTE + " caractères.");
        }
        return texte;
    }
}
