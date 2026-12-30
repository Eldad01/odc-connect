package com.odc.backend.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.MembreDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.FormationReponse;
import com.odc.backend.dto.GroupeCommunReponse;
import com.odc.backend.dto.MembreDetailReponse;
import com.odc.backend.dto.MembreReponse;
import com.odc.backend.entite.Role;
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

    public ServiceAnnuaire(MembreDepot membreDepot, UtilisateurDepot utilisateurDepot,
            ServiceActivite serviceActivite, ServiceRelationsMembres serviceRelations,
            MembreGroupeDepot membreGroupeDepot) {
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
        String prefixe = nom == null ? "" : echapperLike(nom.trim().toLowerCase(Locale.ROOT));
        Page<Utilisateur> membres = membreDepot.chercher(role == null ? "" : role.name(), prefixe + "%", enLigne,
                serviceActivite.seuilEnLigne(), formationId == null ? 0 : formationId,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        Map<Long, List<FormationReponse>> formations = formationsValidees(
                membres.getContent().stream().map(Utilisateur::getId).toList());
        return membres.map(membre -> new MembreReponse(membre.getId(), membre.getNom(), membre.getPrenom(),
                membre.getRole(), formations.getOrDefault(membre.getId(), List.of()),
                serviceActivite.estEnLigne(membre.getDerniereActivite()),
                serviceActivite.inactifDepuis(membre.getDerniereActivite())));
    }

    /** Profil public d'un membre actif et sa relation avec l'utilisateur connecté ; 404 sinon. */
    @Transactional(readOnly = true)
    public MembreDetailReponse profil(Utilisateur moi, Long id) {
        Utilisateur membre = membreActif(id);
        List<FormationReponse> formations = formationsValidees(List.of(membre.getId()))
                .getOrDefault(membre.getId(), List.of());
        return new MembreDetailReponse(membre.getId(), membre.getNom(), membre.getPrenom(), membre.getRole(),
                formations, serviceActivite.estEnLigne(membre.getDerniereActivite()),
                serviceActivite.inactifDepuis(membre.getDerniereActivite()),
                membre.getDateCreation(), serviceRelations.relation(moi, membre),
                membre.getBio(), membre.getVille(), membre.getPays(), groupesCommuns(moi, membre));
    }

    /**
     * Groupes dont nous sommes tous les deux membres, avec le rôle de l'autre ;
     * vide sur son propre profil. Les deux comptes sont ACTIF (vérifié avant).
     */
    private List<GroupeCommunReponse> groupesCommuns(Utilisateur moi, Utilisateur membre) {
        if (moi.getId().equals(membre.getId())) {
            return List.of();
        }
        return membreGroupeDepot.enCommun(moi.getId(), membre.getId()).stream()
                .map(adhesion -> new GroupeCommunReponse(adhesion.getGroupe().getId(),
                        adhesion.getGroupe().getIntitule(), adhesion.getRole()))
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
