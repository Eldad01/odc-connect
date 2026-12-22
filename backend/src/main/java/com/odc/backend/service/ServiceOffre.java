package com.odc.backend.service;

import java.net.URI;
import java.security.Principal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.OffreConvertisseur;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.OffreModificationPartielleRequete;
import com.odc.backend.dto.OffreReponse;
import com.odc.backend.dto.OffreRequete;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Logique de publication et de gestion des offres (US 04). */
@Service
public class ServiceOffre {

    private static final Pattern FORMAT_COURRIEL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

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

    @Transactional
    public OffreReponse creer(OffreRequete requete, Principal principal) {
        validerContact(requete.contactCandidature());
        Set<Formation> formations = trouverFormations(requete.formationsIds());
        Utilisateur auteur = utilisateurConnecte(principal);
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

    @Transactional
    public OffreReponse remplacer(Long id, OffreRequete requete) {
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

    @Transactional
    public OffreReponse modifierPartiellement(Long id, OffreModificationPartielleRequete requete) {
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

    @Transactional
    public OffreReponse cloturer(Long id) {
        Offre offre = trouverOffre(id);
        offre.setStatut(StatutOffre.CLOTUREE);
        return OffreConvertisseur.versReponse(offreDepot.save(offre));
    }

    @Transactional
    public void supprimer(Long id) {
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

    private Utilisateur utilisateurConnecte(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new RessourceIntrouvableException("Administrateur connecté introuvable.");
        }
        return utilisateurDepot.findByEmailIgnoreCase(principal.getName())
                .orElseThrow(() -> new RessourceIntrouvableException("Administrateur connecté introuvable."));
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
