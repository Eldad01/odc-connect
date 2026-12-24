package com.odc.backend.service;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.configuration.ConfigurationCacheOffres;
import com.odc.backend.convertisseur.OffreConvertisseur;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.OffreModificationPartielleRequete;
import com.odc.backend.dto.OffreReponse;
import com.odc.backend.dto.OffreRequete;
import com.odc.backend.dto.OffreResumeReponse;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Logique de consultation, publication et gestion des offres (US 02 à US 06). */
@Service
public class ServiceOffre {

    private static final Pattern FORMAT_COURRIEL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final int LONGUEUR_MAX_MOT_CLE = 100;

    private final OffreDepot offreDepot;
    private final FormationDepot formationDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final ApplicationEventPublisher evenementPublisher;

    public ServiceOffre(OffreDepot offreDepot, FormationDepot formationDepot,
            UtilisateurDepot utilisateurDepot, ApplicationEventPublisher evenementPublisher) {
        this.offreDepot = offreDepot;
        this.formationDepot = formationDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.evenementPublisher = evenementPublisher;
    }

    /** Liste paginée des offres (US 02, US 03, US 06), mise en cache 30 s au plus. */
    @Cacheable(value = ConfigurationCacheOffres.CACHE_OFFRES,
            key = "#formationId + '|' + #motCle + '|' + #statut + '|' + #mesFormations + '|' "
                    + "+ #pageable.pageNumber + '|' + #pageable.pageSize + '|' + #pageable.sort + '|' "
                    + "+ T(com.odc.backend.service.ServiceOffre).nomConnecte()")
    @Transactional(readOnly = true)
    public Page<OffreResumeReponse> lister(Long formationId, String motCle, StatutOffre statut,
            boolean mesFormations, Pageable pageable) {
        if (motCle != null && motCle.trim().length() > LONGUEUR_MAX_MOT_CLE) {
            throw new RequeteInvalideException("Le mot-clé ne doit pas dépasser 100 caractères.");
        }
        Long participantId = null;
        if (statut != null) {
            exigerAdministrateur();
        }
        if (mesFormations) {
            Utilisateur utilisateur = utilisateurConnecte();
            if (utilisateur.getRole() != Role.PARTICIPANT) {
                throw new AccesRefuseException("Le filtre « mes formations » est réservé aux participants.");
            }
            participantId = utilisateur.getId();
        }
        return offreDepot.rechercher(formationId, motCle, statut, participantId, pageable)
                .map(OffreConvertisseur::versResume);
    }

    /** Détail complet d'une offre et incrément du compteur de consultations (US 02). */
    @Transactional
    public OffreReponse consulter(Long id) {
        Offre offre = offreDepot.trouverAvecFormationsParId(id)
                .orElseThrow(() -> new RessourceIntrouvableException("Offre introuvable."));
        offreDepot.incrementerConsultations(id);
        return OffreConvertisseur.versReponse(offre);
    }

    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse creer(OffreRequete requete) {
        validerContact(requete.contactCandidature());
        Set<Formation> formations = trouverFormations(requete.formationsIds());
        Utilisateur auteur = exigerAdministrateur();
        Offre offre = new Offre(
                requete.titre().trim(),
                requete.organisation().trim(),
                requete.typeContrat(),
                requete.description().trim(),
                requete.competencesRequises().trim(),
                requete.contactCandidature().trim(),
                auteur);
        offre.setDateLimite(requete.dateLimite());
        offre.setFormations(formations);
        Offre creee = offreDepot.save(offre);
        evenementPublisher.publishEvent(new OffrePublieeEvenement(creee.getId()));
        return OffreConvertisseur.versReponse(creee);
    }

    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse remplacer(Long id, OffreRequete requete) {
        exigerAdministrateur();
        Offre offre = trouverOffre(id);
        validerContact(requete.contactCandidature());
        offre.setTitre(requete.titre().trim());
        offre.setOrganisation(requete.organisation().trim());
        offre.setTypeContrat(requete.typeContrat());
        offre.setDescription(requete.description().trim());
        offre.setCompetencesRequises(requete.competencesRequises().trim());
        offre.setContactCandidature(requete.contactCandidature().trim());
        offre.setDateLimite(requete.dateLimite());
        offre.setFormations(trouverFormations(requete.formationsIds()));
        return OffreConvertisseur.versReponse(offreDepot.save(offre));
    }

    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse modifierPartiellement(Long id, OffreModificationPartielleRequete requete) {
        exigerAdministrateur();
        Offre offre = trouverOffre(id);
        if (requete.titre() != null) {
            offre.setTitre(texteNonVide(requete.titre(), "Le titre ne peut pas être vide."));
        }
        if (requete.organisation() != null) {
            offre.setOrganisation(texteNonVide(requete.organisation(), "L'organisation ne peut pas être vide."));
        }
        if (requete.typeContrat() != null) {
            offre.setTypeContrat(requete.typeContrat());
        }
        if (requete.description() != null) {
            offre.setDescription(texteNonVide(requete.description(), "La description ne peut pas être vide."));
        }
        if (requete.competencesRequises() != null) {
            offre.setCompetencesRequises(
                    texteNonVide(requete.competencesRequises(), "Les compétences requises ne peuvent pas être vides."));
        }
        if (requete.contactCandidature() != null) {
            validerContact(requete.contactCandidature());
            offre.setContactCandidature(requete.contactCandidature().trim());
        }
        if (requete.dateLimite() != null) {
            offre.setDateLimite(requete.dateLimite());
        }
        if (requete.formationsIds() != null) {
            offre.setFormations(trouverFormations(requete.formationsIds()));
        }
        return OffreConvertisseur.versReponse(offreDepot.save(offre));
    }

    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse cloturer(Long id) {
        exigerAdministrateur();
        Offre offre = trouverOffre(id);
        offre.setStatut(StatutOffre.CLOTUREE);
        return OffreConvertisseur.versReponse(offreDepot.save(offre));
    }

    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public void supprimer(Long id) {
        exigerAdministrateur();
        offreDepot.delete(trouverOffre(id));
    }

    private Offre trouverOffre(Long id) {
        return offreDepot.findById(id)
                .orElseThrow(() -> new RessourceIntrouvableException("Offre introuvable."));
    }

    private Set<Formation> trouverFormations(Set<Long> formationsIds) {
        if (formationsIds == null || formationsIds.isEmpty()) {
            throw new RequeteInvalideException("Au moins une formation ciblée est obligatoire.");
        }
        List<Formation> formations = formationDepot.findAllById(formationsIds);
        if (formations.size() != formationsIds.size()) {
            throw new RequeteInvalideException("Une ou plusieurs formations ciblées sont introuvables.");
        }
        return new LinkedHashSet<>(formations);
    }

    /**
     * Source unique d'identité : l'authentification posée par le filtre JWT
     * d'Isabelle dans SecurityContextHolder (e-mail ou id numérique en subject).
     * Utilisée à la fois pour la clé de cache et pour la résolution en base.
     */
    public static String nomConnecte() {
        Authentication authentification = SecurityContextHolder.getContext().getAuthentication();
        return authentification == null || authentification.getName() == null
                ? ""
                : authentification.getName();
    }

    private Utilisateur utilisateurConnecte() {
        String identifiant = nomConnecte();
        if (identifiant.isBlank()) {
            throw new AccesRefuseException("Utilisateur connecté introuvable.");
        }
        return chercherUtilisateur(identifiant)
                .orElseThrow(() -> new AccesRefuseException("Utilisateur connecté introuvable."));
    }

    /** Accepte l'e-mail (sécurité provisoire) ou l'identifiant numérique (JWT futur). */
    private Optional<Utilisateur> chercherUtilisateur(String identifiant) {
        if (identifiant.matches("\\d{1,19}")) {
            try {
                return utilisateurDepot.findById(Long.valueOf(identifiant));
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        return utilisateurDepot.findByEmailIgnoreCase(identifiant);
    }

    private Utilisateur exigerAdministrateur() {
        Utilisateur utilisateur = utilisateurConnecte();
        if (utilisateur.getRole() != Role.ADMIN) {
            throw new AccesRefuseException("Cette action est réservée aux administrateurs.");
        }
        return utilisateur;
    }

    private void validerContact(String contact) {
        if (contact == null || contact.isBlank()) {
            throw new RequeteInvalideException("Un e-mail ou un lien de candidature est obligatoire.");
        }
        String valeur = contact.trim();
        if (FORMAT_COURRIEL.matcher(valeur).matches()) {
            return;
        }
        try {
            URI lien = URI.create(valeur);
            boolean schemaValide = "http".equalsIgnoreCase(lien.getScheme())
                    || "https".equalsIgnoreCase(lien.getScheme());
            if (schemaValide && lien.getHost() != null) {
                return;
            }
        } catch (IllegalArgumentException e) {
            throw new RequeteInvalideException("Le contact de candidature doit être un e-mail ou un lien valide.");
        }
        throw new RequeteInvalideException("Le contact de candidature doit être un e-mail ou un lien valide.");
    }

    private String texteNonVide(String valeur, String message) {
        if (valeur.isBlank()) {
            throw new RequeteInvalideException(message);
        }
        return valeur.trim();
    }
}
