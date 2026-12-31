package com.odc.backend.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.MembreDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot.CompteursGroupe;
import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.FormationReponse;
import com.odc.backend.dto.GroupeCommunReponse;
import com.odc.backend.dto.MembreDetailReponse;
import com.odc.backend.dto.MembreReponse;
import com.odc.backend.entite.Role;
import com.odc.backend.dto.CompteursMembresReponse;
import com.odc.backend.entite.CategorieMembre;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.RoleAffiche;
import com.odc.backend.entite.TriMembres;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Annuaire des membres actifs et profil public (jamais d'adresse e-mail). */
@Service
public class ServiceAnnuaire {

    private final MembreDepot membreDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final ServiceActivite serviceActivite;
    private final ServiceRelationsMembres serviceRelations;
    private final MembreGroupeDepot membreGroupeDepot;
    private final PublicationDepot publicationDepot;

    public ServiceAnnuaire(MembreDepot membreDepot, UtilisateurDepot utilisateurDepot,
            ServiceActivite serviceActivite, ServiceRelationsMembres serviceRelations,
            MembreGroupeDepot membreGroupeDepot, PublicationDepot publicationDepot) {
        this.publicationDepot = publicationDepot;
        this.membreDepot = membreDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.serviceActivite = serviceActivite;
        this.serviceRelations = serviceRelations;
        this.membreGroupeDepot = membreGroupeDepot;
    }

    /**
     * Membres actifs, triés par nom puis prénom. Filtres facultatifs : formation
     * validée, en ligne, rôle, début du nom ou du prénom (sans tenir compte des
     * majuscules).
     */
    @Transactional(readOnly = true)
    public Page<MembreReponse> lister(Long formationId, boolean enLigne, Role role, String nom, Pageable pageable) {
        return lister(formationId, enLigne, role, nom, null, TriMembres.NOM, pageable);
    }

    /**
     * Lot 11 : en plus, la catégorie (une seule par personne) et le tri (NOM par
     * défaut, ou ACTIVITE). Chaque membre a son rôle affiché et ses promotions,
     * lus en une requête groupée pour toute la page.
     */
    @Transactional(readOnly = true)
    public Page<MembreReponse> lister(Long formationId, boolean enLigne, Role role, String nom,
            CategorieMembre categorie, TriMembres tri, Pageable pageable) {
        String prefixe = nom == null ? "" : echapperLike(nom.trim().toLowerCase(Locale.ROOT));
        Page<Utilisateur> membres = membreDepot.chercher(role == null ? "" : role.name(), prefixe + "%", enLigne,
                serviceActivite.seuilEnLigne(), formationId == null ? 0 : formationId, categorie,
                tri == null ? TriMembres.NOM : tri, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        List<Long> ids = membres.getContent().stream().map(Utilisateur::getId).toList();
        Map<Long, List<FormationReponse>> formations = formationsValidees(ids);
        Map<Long, List<MembreGroupe>> adhesions = ids.isEmpty() ? Map.of()
                : membreGroupeDepot.adhesionsDe(ids).stream()
                        .collect(Collectors.groupingBy(m -> m.getId().getUtilisateurId()));
        return membres.map(membre -> {
            List<MembreGroupe> siennes = adhesions.getOrDefault(membre.getId(), List.of());
            RoleAffiche roleAffiche = roleAffiche(membre, siennes);
            return new MembreReponse(membre.getId(), membre.getNom(), membre.getPrenom(), membre.getRole(),
                    formations.getOrDefault(membre.getId(), List.of()),
                    serviceActivite.estEnLigne(membre.getDerniereActivite()),
                    serviceActivite.inactifDepuis(membre.getDerniereActivite()), roleAffiche,
                    roleAffiche.getLibelle(), siennes.stream().map(m -> m.getGroupe().getIntitule()).toList());
        });
    }

    /** Compteurs de l'annuaire, sur la même base que GET /membres (comptes ACTIF, même filtre de formation). */
    @Transactional(readOnly = true)
    public CompteursMembresReponse compteurs(Long formationId) {
        long[] c = membreDepot.compter(serviceActivite.seuilEnLigne(), formationId == null ? 0 : formationId);
        return new CompteursMembresReponse(c[0], c[1], c[2], c[3], c[4]);
    }

    /** Rôle affiché de ces personnes, en une requête groupée (contacts de la messagerie, lot 14). */
    @Transactional(readOnly = true)
    public Map<Long, RoleAffiche> rolesAffiches(List<Utilisateur> personnes) {
        if (personnes.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<MembreGroupe>> adhesions = membreGroupeDepot
                .adhesionsDe(personnes.stream().map(Utilisateur::getId).distinct().toList()).stream()
                .collect(Collectors.groupingBy(m -> m.getId().getUtilisateurId()));
        Map<Long, RoleAffiche> resultat = new HashMap<>();
        for (Utilisateur personne : personnes) {
            resultat.put(personne.getId(), roleAffiche(personne, adhesions.getOrDefault(personne.getId(), List.of())));
        }
        return resultat;
    }

    /**
     * Administrateur pour un compte ADMIN ; sinon le plus haut rôle dans ses
     * groupes (Formateur référent, Formateur, Modérateur, Intervenant) ; sinon
     * Participant.
     */
    static RoleAffiche roleAffiche(Utilisateur membre, List<MembreGroupe> adhesions) {
        if (membre.getRole() == Role.ADMIN) {
            return RoleAffiche.ADMINISTRATEUR;
        }
        return adhesions.stream().map(m -> RoleAffiche.depuis(m.getRole())).min(Comparator.naturalOrder())
                .orElse(RoleAffiche.PARTICIPANT);
    }

    /** Profil public d'un membre actif et sa relation avec l'utilisateur connecté ; 404 sinon. */
    @Transactional(readOnly = true)
    public MembreDetailReponse profil(Utilisateur moi, Long id) {
        Utilisateur membre = membreActif(id);
        List<FormationReponse> formations = formationsValidees(List.of(membre.getId()))
                .getOrDefault(membre.getId(), List.of());
        // Lot 14 : rôle affiché, contributions que je vois, nombre de groupes du membre
        List<MembreGroupe> siennes = membreGroupeDepot.adhesionsDe(List.of(membre.getId()));
        RoleAffiche roleAffiche = roleAffiche(membre, siennes);
        long contributions = publicationDepot.compterContributions(membre.getId(), moi.getId(),
                moi.getRole() == Role.ADMIN);
        return new MembreDetailReponse(membre.getId(), membre.getNom(), membre.getPrenom(), membre.getRole(),
                formations, serviceActivite.estEnLigne(membre.getDerniereActivite()),
                serviceActivite.inactifDepuis(membre.getDerniereActivite()),
                membre.getDateCreation(), serviceRelations.relation(moi, membre),
                membre.getBio(), membre.getVille(), membre.getPays(), groupesCommuns(moi, membre),
                roleAffiche, roleAffiche.getLibelle(), contributions, siennes.size());
    }

    /**
     * Groupes dont nous sommes tous les deux membres, avec le rôle de l'autre ;
     * vide sur son propre profil. Les deux comptes sont ACTIF (vérifié avant).
     */
    private List<GroupeCommunReponse> groupesCommuns(Utilisateur moi, Utilisateur membre) {
        if (moi.getId().equals(membre.getId())) {
            return List.of();
        }
        List<MembreGroupe> communs = membreGroupeDepot.enCommun(moi.getId(), membre.getId());
        if (communs.isEmpty()) {
            return List.of();
        }
        // Nombre de membres actifs de chaque groupe commun, en une requête groupée
        Map<Long, Long> nombres = membreGroupeDepot
                .compter(communs.stream().map(m -> m.getGroupe().getId()).toList(), serviceActivite.seuilEnLigne())
                .stream().collect(Collectors.toMap(CompteursGroupe::getGroupeId, CompteursGroupe::getNombreMembres));
        return communs.stream()
                .map(adhesion -> new GroupeCommunReponse(adhesion.getGroupe().getId(),
                        adhesion.getGroupe().getIntitule(), adhesion.getRole(),
                        nombres.getOrDefault(adhesion.getGroupe().getId(), 0L)))
                .toList();
    }

    /** Un compte ACTIF de cet identifiant ; 404 s'il n'existe pas ou n'est pas actif. */
    @Transactional(readOnly = true)
    public Utilisateur membreActif(Long id) {
        return utilisateurDepot.findById(id)
                .filter(utilisateur -> utilisateur.getStatut() == StatutCompte.ACTIF)
                .orElseThrow(() -> new RessourceIntrouvableException("Membre introuvable."));
    }

    private Map<Long, List<FormationReponse>> formationsValidees(List<Long> ids) {
        Map<Long, List<FormationReponse>> resultat = new HashMap<>();
        if (ids.isEmpty()) {
            return resultat;
        }
        for (Object[] ligne : membreDepot.formationsValidees(ids)) {
            Long utilisateurId = ((Number) ligne[0]).longValue();
            resultat.computeIfAbsent(utilisateurId, cle -> new ArrayList<>())
                    .add(new FormationReponse(((Number) ligne[1]).longValue(), (String) ligne[2]));
        }
        return resultat;
    }

    /** Les caractères % et _ cherchés tels quels, pas comme jokers de LIKE. */
    private static String echapperLike(String texte) {
        return texte.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
