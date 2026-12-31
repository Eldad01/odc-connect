package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.GroupeConvertisseur;
import com.odc.backend.depot.EvenementDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.ParcoursGroupeDepot;
import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.depot.MembreGroupeDepot.CompteursGroupe;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.GroupeDetailReponse;
import com.odc.backend.dto.GroupeReponse;
import com.odc.backend.dto.GroupeRequete;
import com.odc.backend.dto.MembreGroupeReponse;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Groupes : promotions d'une formation et rôle de chaque membre (V7).
 * <ul>
 * <li>Un participant ne voit que les groupes dont il est membre (404 sinon) ;
 * l'administrateur les voit tous.</li>
 * <li>Seul l'administrateur crée, modifie et supprime les groupes et leurs membres.</li>
 * <li>Seuls les comptes ACTIF comptent dans les nombres de membres et en ligne ;
 * un participant ne voit que les membres ACTIF, l'administrateur les voit tous,
 * avec le statut de leur compte.</li>
 * <li>Les réponses ne contiennent ni adresse e-mail ni date de dernière activité,
 * seulement « en ligne » (actif depuis moins de 2 minutes, règle de ServiceActivite).</li>
 * </ul>
 */
@Service
public class ServiceGroupes {

    static final String GROUPE_INTROUVABLE = "Groupe introuvable.";

    private static final Logger journal = LoggerFactory.getLogger(ServiceGroupes.class);

    private final GroupeDepot groupeDepot;
    private final MembreGroupeDepot membreDepot;
    private final FormationDepot formationDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final ServiceActivite serviceActivite;
    private final Clock horloge;
    private final EvenementDepot evenementDepot;
    private final PublicationDepot publicationDepot;
    private final ParcoursGroupeDepot parcoursGroupeDepot;
    private final ServiceJournalAdmin serviceJournal;
    private final ServiceMediasGroupes serviceMedias;

    public ServiceGroupes(GroupeDepot groupeDepot, MembreGroupeDepot membreDepot, FormationDepot formationDepot,
            UtilisateurDepot utilisateurDepot, ServiceActivite serviceActivite, Clock horloge,
            EvenementDepot evenementDepot, PublicationDepot publicationDepot,
            ParcoursGroupeDepot parcoursGroupeDepot,
            ServiceJournalAdmin serviceJournal, ServiceMediasGroupes serviceMedias) {
        this.serviceMedias = serviceMedias;
        this.serviceJournal = serviceJournal;
        this.groupeDepot = groupeDepot;
        this.membreDepot = membreDepot;
        this.formationDepot = formationDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.serviceActivite = serviceActivite;
        this.horloge = horloge;
        this.evenementDepot = evenementDepot;
        this.publicationDepot = publicationDepot;
        this.parcoursGroupeDepot = parcoursGroupeDepot;
    }

    // ---------------------------------------------------------------- lecture

    /** Mes groupes ; tous les groupes pour l'administrateur. Compteurs en une seule requête. */
    @Transactional(readOnly = true)
    public Page<GroupeReponse> lister(Utilisateur moi, Pageable pageable) {
        Page<Groupe> groupes = estAdmin(moi) ? groupeDepot.listerTous(pageable)
                : groupeDepot.listerDe(moi.getId(), pageable);
        if (groupes.isEmpty()) {
            return groupes.map(groupe -> GroupeConvertisseur.versReponse(groupe, 0, 0, null));
        }
        List<Long> ids = groupes.map(Groupe::getId).getContent();
        Map<Long, CompteursGroupe> compteurs = membreDepot.compter(ids, serviceActivite.seuilEnLigne()).stream()
                .collect(Collectors.toMap(CompteursGroupe::getGroupeId, Function.identity()));
        Map<Long, RoleGroupe> mesRoles = membreDepot.adhesions(moi.getId(), ids).stream()
                .collect(Collectors.toMap(m -> m.getId().getGroupeId(), MembreGroupe::getRole));
        return groupes.map(groupe -> {
            CompteursGroupe c = compteurs.get(groupe.getId());
            return GroupeConvertisseur.versReponse(groupe, c == null ? 0 : c.getNombreMembres(),
                    c == null ? 0 : c.getNombreEnLigne(), mesRoles.get(groupe.getId()));
        });
    }

    /** Détail d'un groupe, avec son encadrement (tous les rôles sauf MEMBRE). */
    @Transactional(readOnly = true)
    public GroupeDetailReponse detail(Utilisateur moi, Long groupeId) {
        Groupe groupe = groupeAvecFormation(groupeId);
        RoleGroupe monRole = verifierAcces(moi, groupeId);
        List<CompteursGroupe> compteurs = membreDepot.compter(List.of(groupeId), serviceActivite.seuilEnLigne());
        long nombreMembres = compteurs.isEmpty() ? 0 : compteurs.get(0).getNombreMembres();
        long nombreEnLigne = compteurs.isEmpty() ? 0 : compteurs.get(0).getNombreEnLigne();
        boolean admin = estAdmin(moi);
        List<MembreGroupeReponse> encadrement = membreDepot.encadrement(groupeId, admin).stream()
                .map(membre -> versReponse(membre, admin))
                .toList();
        return GroupeConvertisseur.versDetail(groupe, nombreMembres, nombreEnLigne, monRole, encadrement,
                serviceMedias.infos(groupe));
    }

    /** Membres d'un groupe, paginés ; filtres facultatifs par rôle et « en ligne ». */
    @Transactional(readOnly = true)
    public Page<MembreGroupeReponse> membres(Utilisateur moi, Long groupeId, RoleGroupe role, boolean enLigne,
            Pageable pageable) {
        if (!groupeDepot.existsById(groupeId)) {
            throw new RessourceIntrouvableException(GROUPE_INTROUVABLE);
        }
        verifierAcces(moi, groupeId);
        boolean admin = estAdmin(moi);
        return membreDepot.membres(groupeId, admin, role, enLigne, serviceActivite.seuilEnLigne(), pageable)
                .map(membre -> versReponse(membre, admin));
    }

    // ------------------------------------------------------ administration

    @Transactional
    public GroupeDetailReponse creer(GroupeRequete requete) {
        Formation formation = formation(requete.formationId());
        String intitule = requete.intitule().trim();
        if (groupeDepot.existsByIntituleIgnoreCase(intitule)) {
            throw new ConflitException("Le groupe « " + intitule + " » existe déjà.");
        }
        Groupe groupe = groupeDepot.save(new Groupe(formation, intitule, description(requete.description()),
                LocalDateTime.now(horloge)));
        journal.info("Groupe créé : id {} (formation {})", groupe.getId(), formation.getId());
        serviceJournal.tracer(ActionAdmin.GROUPE_CREE, TypeCibleJournal.GROUPE, groupe.getId());
        return GroupeConvertisseur.versDetail(groupe, 0, 0, null, List.of());
    }

    @Transactional
    public GroupeDetailReponse modifier(Utilisateur admin, Long groupeId, GroupeRequete requete) {
        Groupe groupe = groupeAvecFormation(groupeId);
        Formation formation = formation(requete.formationId());
        String intitule = requete.intitule().trim();
        if (groupeDepot.existsByIntituleIgnoreCaseAndIdNot(intitule, groupeId)) {
            throw new ConflitException("Le groupe « " + intitule + " » existe déjà.");
        }
        groupe.modifier(formation, intitule, description(requete.description()));
        journal.info("Groupe modifié : id {}", groupeId);
        serviceJournal.tracer(ActionAdmin.GROUPE_MODIFIE, TypeCibleJournal.GROUPE, groupeId);
        return detail(admin, groupeId);
    }

    @Transactional
    public void supprimer(Long groupeId) {
        Groupe groupe = groupeDepot.findById(groupeId)
                .orElseThrow(() -> new RessourceIntrouvableException(GROUPE_INTROUVABLE));
        if (membreDepot.existsByIdGroupeId(groupeId)) {
            throw new ConflitException("Impossible de supprimer ce groupe : il a encore des membres.");
        }
        if (evenementDepot.existsByGroupeId(groupeId)) {
            throw new ConflitException("Impossible de supprimer ce groupe : des événements y sont rattachés.");
        }
        if (publicationDepot.existsByGroupeId(groupeId)) {
            throw new ConflitException("Impossible de supprimer ce groupe : des publications y sont rattachées.");
        }
        if (parcoursGroupeDepot.existsById(groupeId)) {
            throw new ConflitException(
                    "Impossible de supprimer ce groupe : supprimez d'abord son parcours Classroom.");
        }
        // Bannière et photos effacées du disque après la validation (lot 14)
        serviceMedias.effacerFichiersApresSuppression(groupe);
        groupeDepot.delete(groupe);
        journal.info("Groupe supprimé : id {}", groupeId);
        serviceJournal.tracer(ActionAdmin.GROUPE_SUPPRIME, TypeCibleJournal.GROUPE, groupeId);
    }

    /**
     * Ajoute une personne au groupe. Tout compte non suspendu (participant ou
     * administrateur, actif ou en attente d'activation) peut être ajouté.
     */
    @Transactional
    public MembreGroupeReponse ajouterMembre(Long groupeId, Long utilisateurId, RoleGroupe role) {
        Groupe groupe = groupeDepot.findById(groupeId)
                .orElseThrow(() -> new RessourceIntrouvableException(GROUPE_INTROUVABLE));
        Utilisateur utilisateur = utilisateurDepot.findById(utilisateurId)
                .orElseThrow(() -> new RessourceIntrouvableException("Utilisateur introuvable."));
        if (utilisateur.getStatut() == StatutCompte.SUSPENDU_INACTIF) {
            throw new RequeteInvalideException("Un compte suspendu ne peut pas être ajouté à un groupe.");
        }
        if (membreDepot.existsById(new MembreGroupeId(groupeId, utilisateurId))) {
            throw new ConflitException("Cette personne est déjà membre du groupe.");
        }
        MembreGroupe membre = membreDepot.save(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now(horloge)));
        journal.info("Membre ajouté au groupe {} : utilisateur id {} ({})", groupeId, utilisateurId, role);
        serviceJournal.tracer(ActionAdmin.MEMBRE_AJOUTE, TypeCibleJournal.UTILISATEUR, utilisateurId,
                Map.of("groupeId", groupeId, "role", role));
        return versReponse(membre, true);
    }

    @Transactional
    public MembreGroupeReponse changerRole(Long groupeId, Long utilisateurId, RoleGroupe role) {
        MembreGroupe membre = adhesion(groupeId, utilisateurId);
        membre.setRole(role);
        journal.info("Rôle changé dans le groupe {} : utilisateur id {} ({})", groupeId, utilisateurId, role);
        serviceJournal.tracer(ActionAdmin.ROLE_MODIFIE, TypeCibleJournal.UTILISATEUR, utilisateurId,
                Map.of("groupeId", groupeId, "role", role));
        return versReponse(membre, true);
    }

    @Transactional
    public void retirerMembre(Long groupeId, Long utilisateurId) {
        membreDepot.delete(adhesion(groupeId, utilisateurId));
        // S'il était l'auteur de la vidéo de présentation, l'auteur devient vide (lot 14)
        groupeDepot.retirerAuteurVideo(groupeId, utilisateurId);
        journal.info("Membre retiré du groupe {} : utilisateur id {}", groupeId, utilisateurId);
        serviceJournal.tracer(ActionAdmin.MEMBRE_RETIRE, TypeCibleJournal.UTILISATEUR, utilisateurId,
                Map.of("groupeId", groupeId));
    }

    // ---------------------------------------------------------------- outils

    /**
     * Règle d'accès : l'administrateur voit tout ; un participant doit être membre,
     * sinon 404 (on ne révèle pas que le groupe existe). Renvoie mon rôle (null si
     * je ne suis pas membre).
     */
    private RoleGroupe verifierAcces(Utilisateur moi, Long groupeId) {
        RoleGroupe monRole = membreDepot.findById(new MembreGroupeId(groupeId, moi.getId()))
                .map(MembreGroupe::getRole)
                .orElse(null);
        if (monRole == null && !estAdmin(moi)) {
            throw new RessourceIntrouvableException(GROUPE_INTROUVABLE);
        }
        return monRole;
    }

    private static boolean estAdmin(Utilisateur utilisateur) {
        return utilisateur.getRole() == Role.ADMIN;
    }

    /** Un compte qui n'est pas ACTIF n'est jamais affiché « en ligne ». */
    private MembreGroupeReponse versReponse(MembreGroupe membre, boolean avecStatut) {
        Utilisateur utilisateur = membre.getUtilisateur();
        boolean enLigne = utilisateur.getStatut() == StatutCompte.ACTIF
                && serviceActivite.estEnLigne(utilisateur.getDerniereActivite());
        return GroupeConvertisseur.versMembre(membre, enLigne, avecStatut);
    }

    private Groupe groupeAvecFormation(Long groupeId) {
        return groupeDepot.trouverAvecFormation(groupeId)
                .orElseThrow(() -> new RessourceIntrouvableException(GROUPE_INTROUVABLE));
    }

    private MembreGroupe adhesion(Long groupeId, Long utilisateurId) {
        if (!groupeDepot.existsById(groupeId)) {
            throw new RessourceIntrouvableException(GROUPE_INTROUVABLE);
        }
        return membreDepot.findById(new MembreGroupeId(groupeId, utilisateurId))
                .orElseThrow(() -> new RessourceIntrouvableException("Cette personne n'est pas membre du groupe."));
    }

    private Formation formation(Long formationId) {
        return formationDepot.findById(formationId)
                .orElseThrow(() -> new RessourceIntrouvableException("Formation introuvable."));
    }

    /** Description sans espaces autour ; vide devient null. */
    private static String description(String description) {
        return description == null || description.isBlank() ? null : description.trim();
    }
}
