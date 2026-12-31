package com.odc.backend.service;

import java.net.URI;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.Map;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.configuration.ConfigurationCacheOffres;
import com.odc.backend.convertisseur.OffreConvertisseur;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.dto.OffreModificationPartielleRequete;
import com.odc.backend.dto.OffreReponse;
import com.odc.backend.dto.OffreRequete;
import com.odc.backend.dto.OffreResumeReponse;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TriOffres;
import com.odc.backend.dto.CompteursOffresReponse;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/** Logique de consultation, publication et gestion des offres (US 02 à US 06). */
@Service
public class ServiceOffre {

    private static final Pattern FORMAT_COURRIEL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final int LONGUEUR_MAX_MOT_CLE = 100;
    static final String MESSAGE_MOYEN_OBLIGATOIRE =
            "Un moyen de candidature est obligatoire : un PDF, un lien (https) ou un e-mail.";
    private static final String MESSAGE_CONTACT_INVALIDE =
            "Le contact de candidature doit être un e-mail ou un lien https valide.";

    private final OffreDepot offreDepot;
    private final FormationDepot formationDepot;
    private final ServiceUtilisateurConnecte utilisateurConnecte;
    private final ApplicationEventPublisher evenementPublisher;
    private final CompteurConsultations compteurConsultations;
    private final StockagePdfOffres stockagePdf;
    private final ServiceJournalAdmin serviceJournal;

    /** PDF téléchargé : le fichier, son nom d'origine et sa taille. */
    public record TelechargementPdf(Resource fichier, String nomFichier, long taille) {
    }

    public ServiceOffre(OffreDepot offreDepot, FormationDepot formationDepot,
            ServiceUtilisateurConnecte utilisateurConnecte, ApplicationEventPublisher evenementPublisher,
            CompteurConsultations compteurConsultations, StockagePdfOffres stockagePdf,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.offreDepot = offreDepot;
        this.formationDepot = formationDepot;
        this.utilisateurConnecte = utilisateurConnecte;
        this.evenementPublisher = evenementPublisher;
        this.compteurConsultations = compteurConsultations;
        this.stockagePdf = stockagePdf;
    }

    /**
     * Liste paginée des offres (US 02, US 03, US 06), mise en cache 30 s au plus.
     * Une liste qui est la même pour tous (sans « mes formations » ni filtre de
     * statut) est partagée par tous les utilisateurs. Avec « mes formations » ou
     * un statut (réservé à l'ADMIN), la clé contient l'e-mail de l'utilisateur
     * connecté : les résultats de deux comptes ne sont jamais mélangés, et la
     * vérification du rôle n'est jamais sautée.
     */
    @Transactional(readOnly = true)
    public Page<OffreResumeReponse> lister(Principal principal, Long formationId, String motCle, StatutOffre statut,
            boolean mesFormations, TypeOffre type, Pageable pageable) {
        return lister(principal, formationId, motCle, statut, mesFormations, type, TriOffres.RECENTES, pageable);
    }

    /**
     * Même liste, avec le tri (lot 14) : RECENTES (par défaut) ou DATE_LIMITE. Le
     * tri fait partie de la clé du cache.
     */
    @Cacheable(value = ConfigurationCacheOffres.CACHE_OFFRES,
            key = "#formationId + '|' + #motCle + '|' + #statut + '|' + #mesFormations + '|' + #type + '|' "
                    + "+ #pageable.pageNumber + '|' + #pageable.pageSize + '|' + #pageable.sort + '|' "
                    + "+ ((#mesFormations or #statut != null) ? (#principal == null ? '' : #principal.name) : '*')"
                    + "+ '|' + (#tri == null ? 'RECENTES' : #tri)")
    @Transactional(readOnly = true)
    public Page<OffreResumeReponse> lister(Principal principal, Long formationId, String motCle, StatutOffre statut,
            boolean mesFormations, TypeOffre type, TriOffres tri, Pageable pageable) {
        Long participantId = verifierFiltres(principal, motCle, statut, mesFormations);
        Page<Offre> offres = tri == TriOffres.DATE_LIMITE
                ? offreDepot.rechercher(formationId, motCle, statut, participantId, type, tri, pageable)
                : offreDepot.rechercher(formationId, motCle, statut, participantId, type, pageable);
        return offres.map(OffreConvertisseur::versResume);
    }

    /**
     * Nombre d'offres par type (lot 14), avec les mêmes filtres et les mêmes droits
     * que la liste ; mis en cache comme elle (30 s au plus, vidé à chaque publication).
     */
    @Cacheable(value = ConfigurationCacheOffres.CACHE_OFFRES,
            key = "'compteurs|' + #formationId + '|' + #motCle + '|' + #statut + '|' + #mesFormations + '|' "
                    + "+ ((#mesFormations or #statut != null) ? (#principal == null ? '' : #principal.name) : '*')")
    @Transactional(readOnly = true)
    public CompteursOffresReponse compteurs(Principal principal, Long formationId, String motCle, StatutOffre statut,
            boolean mesFormations) {
        Long participantId = verifierFiltres(principal, motCle, statut, mesFormations);
        Map<TypeOffre, Long> parType = offreDepot.compterParType(formationId, motCle, statut, participantId);
        long tous = parType.values().stream().mapToLong(Long::longValue).sum();
        return new CompteursOffresReponse(tous, parType.get(TypeOffre.STAGE), parType.get(TypeOffre.EMPLOI),
                parType.get(TypeOffre.FORMATION), parType.get(TypeOffre.AUTRE));
    }

    /** Contrôles communs à la liste et aux compteurs ; renvoie le participant de « mes formations », ou null. */
    private Long verifierFiltres(Principal principal, String motCle, StatutOffre statut, boolean mesFormations) {
        if (motCle != null && motCle.trim().length() > LONGUEUR_MAX_MOT_CLE) {
            throw new RequeteInvalideException("Le mot-clé ne doit pas dépasser 100 caractères.");
        }
        Long participantId = null;
        if (statut != null) {
            utilisateurConnecte.administrateur(principal);
        }
        if (mesFormations) {
            participantId = utilisateurConnecte.participant(principal).getId();
        }
        return participantId;
    }

    /**
     * Détail complet d'une offre et une consultation de plus (US 02). La
     * consultation est comptée en mémoire et écrite par lot (CompteurConsultations).
     */
    @Transactional(readOnly = true)
    public OffreReponse consulter(Long id) {
        Offre offre = offreDepot.trouverAvecFormationsParId(id)
                .orElseThrow(() -> new RessourceIntrouvableException("Offre introuvable."));
        compteurConsultations.ajouter(id);
        return OffreConvertisseur.versReponse(offre);
    }

    /** Publication d'une offre sans PDF (le PDF peut être ajouté ensuite). */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse creer(Principal principal, OffreRequete requete) {
        return publier(principal, requete, null);
    }

    /**
     * Publication d'une offre, avec un PDF facultatif. Il faut au moins un moyen
     * de candidater (PDF, lien ou e-mail). Si le PDF est refusé, l'offre n'est
     * pas créée (le fichier déjà écrit est effacé avec l'annulation).
     */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse creer(Principal principal, OffreRequete requete, MultipartFile pdf) {
        return publier(principal, requete, pdf);
    }

    private OffreReponse publier(Principal principal, OffreRequete requete, MultipartFile pdf) {
        boolean avecPdf = pdf != null && !pdf.isEmpty();
        Set<Formation> formations = trouverFormations(requete.formationsIds());
        Utilisateur auteur = utilisateurConnecte.administrateur(principal);
        Offre offre = new Offre(
                requete.titre().trim(),
                requete.organisation().trim(),
                requete.typeContrat(),
                requete.description().trim(),
                requete.competencesRequises().trim(),
                null,
                auteur);
        offre.setDateLimite(requete.dateLimite());
        offre.setFormations(formations);
        appliquerChamps(offre, requete);
        if (!avecPdf && !offre.aUnMoyenDeCandidature()) {
            throw new RequeteInvalideException(MESSAGE_MOYEN_OBLIGATOIRE);
        }
        if (avecPdf) {
            StockagePdfOffres.PdfStocke stocke = stockagePdf.stocker(pdf);
            offre.attacherPdf(stocke.nomOrigine(), stocke.taille(), stocke.emplacement());
        }
        Offre creee = offreDepot.save(offre);
        evenementPublisher.publishEvent(new OffrePublieeEvenement(creee.getId()));
        serviceJournal.tracer(ActionAdmin.OFFRE_PUBLIEE, TypeCibleJournal.OFFRE, creee.getId(),
                Map.of("formations", formations.size(), "pdf", avecPdf));
        return OffreConvertisseur.versReponse(creee);
    }

    /** Remplace toute l'offre ; le PDF déjà attaché compte comme moyen de candidature. */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse remplacer(Principal principal, Long id, OffreRequete requete) {
        utilisateurConnecte.administrateur(principal);
        Offre offre = trouverOffre(id);
        offre.setTitre(requete.titre().trim());
        offre.setOrganisation(requete.organisation().trim());
        offre.setTypeContrat(requete.typeContrat());
        offre.setDescription(requete.description().trim());
        offre.setCompetencesRequises(requete.competencesRequises().trim());
        offre.setDateLimite(requete.dateLimite());
        offre.setFormations(trouverFormations(requete.formationsIds()));
        offre.setLienSite(null);
        offre.setEmailContact(null);
        appliquerChamps(offre, requete);
        if (!offre.aUnMoyenDeCandidature()) {
            throw new RequeteInvalideException(MESSAGE_MOYEN_OBLIGATOIRE);
        }
        serviceJournal.tracer(ActionAdmin.OFFRE_MODIFIEE, TypeCibleJournal.OFFRE, id);
        return OffreConvertisseur.versReponse(offreDepot.save(offre));
    }

    /**
     * Modifie seulement les champs envoyés. Pour lieu, duree, lienSite et
     * emailContact, une chaîne vide efface le champ. Le dernier moyen de
     * candidature ne peut pas être retiré (400).
     */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse modifierPartiellement(Principal principal, Long id,
            OffreModificationPartielleRequete requete) {
        utilisateurConnecte.administrateur(principal);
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
        if (requete.dateLimite() != null) {
            offre.setDateLimite(requete.dateLimite());
        }
        if (requete.formationsIds() != null) {
            offre.setFormations(trouverFormations(requete.formationsIds()));
        }
        if (requete.lieu() != null) {
            offre.setLieu(texteFacultatif(requete.lieu()));
        }
        if (requete.duree() != null) {
            offre.setDuree(texteFacultatif(requete.duree()));
        }
        if (requete.contrat() != null) {
            offre.setContrat(requete.contrat());
        }
        if (requete.missions() != null) {
            offre.setMissions(missions(requete.missions()));
        }
        if (requete.lienSite() != null) {
            offre.setLienSite(lienSite(requete.lienSite()));
        }
        if (requete.emailContact() != null) {
            offre.setEmailContact(emailContact(requete.emailContact()));
        }
        if (requete.contactCandidature() != null) {
            rangerAncienContact(offre, requete.contactCandidature());
        }
        if (!offre.aUnMoyenDeCandidature()) {
            throw new RequeteInvalideException(
                    "Impossible de retirer le dernier moyen de candidature : gardez un PDF, un lien ou un e-mail.");
        }
        serviceJournal.tracer(ActionAdmin.OFFRE_MODIFIEE, TypeCibleJournal.OFFRE, id);
        return OffreConvertisseur.versReponse(offreDepot.save(offre));
    }

    /** Clôture manuelle : statut CLOTUREE et date de clôture. */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse cloturer(Principal principal, Long id) {
        utilisateurConnecte.administrateur(principal);
        Offre offre = trouverOffre(id);
        offre.cloturer(LocalDateTime.now());
        serviceJournal.tracer(ActionAdmin.OFFRE_CLOTUREE, TypeCibleJournal.OFFRE, id);
        return OffreConvertisseur.versReponse(offreDepot.save(offre));
    }

    /** Supprime l'offre ; son PDF est effacé du disque après la validation. */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public void supprimer(Principal principal, Long id) {
        utilisateurConnecte.administrateur(principal);
        Offre offre = trouverOffre(id);
        String pdf = offre.getPdfEmplacement();
        offreDepot.delete(offre);
        stockagePdf.supprimerApresCommit(pdf);
        serviceJournal.tracer(ActionAdmin.OFFRE_SUPPRIMEE, TypeCibleJournal.OFFRE, id);
    }

    /** Ajoute ou remplace le PDF de l'offre (ADMIN) ; l'ancien fichier est effacé après la validation. */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public OffreReponse ajouterPdf(Principal principal, Long id, MultipartFile fichier) {
        utilisateurConnecte.administrateur(principal);
        Offre offre = trouverOffre(id);
        String ancien = offre.getPdfEmplacement();
        StockagePdfOffres.PdfStocke stocke = stockagePdf.stocker(fichier);
        offre.attacherPdf(stocke.nomOrigine(), stocke.taille(), stocke.emplacement());
        stockagePdf.supprimerApresCommit(ancien);
        return OffreConvertisseur.versReponse(offreDepot.save(offre));
    }

    /** Retire le PDF (ADMIN) ; 404 sans PDF, 409 si c'est le seul moyen de candidater. */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Transactional
    public void supprimerPdf(Principal principal, Long id) {
        utilisateurConnecte.administrateur(principal);
        Offre offre = trouverOffre(id);
        if (!offre.aUnPdf()) {
            throw new RessourceIntrouvableException("Cette offre n'a pas de PDF.");
        }
        if (offre.getLienSite() == null && offre.getEmailContact() == null) {
            throw new ConflitException("Impossible de supprimer le PDF : c'est le seul moyen de candidater. "
                    + "Ajoutez d'abord un lien ou un e-mail.");
        }
        String emplacement = offre.getPdfEmplacement();
        offre.retirerPdf();
        offreDepot.save(offre);
        stockagePdf.supprimerApresCommit(emplacement);
    }

    /** PDF de l'offre pour tout utilisateur connecté ; 404 si l'offre ou le PDF n'existe pas. */
    @Transactional(readOnly = true)
    public TelechargementPdf telechargerPdf(Long id) {
        Offre offre = trouverOffre(id);
        if (!offre.aUnPdf()) {
            throw new RessourceIntrouvableException("Cette offre n'a pas de PDF.");
        }
        return new TelechargementPdf(stockagePdf.charger(offre.getPdfEmplacement()), offre.getPdfNomOrigine(),
                offre.getPdfTaille());
    }

    /** Champs ajoutés par V9 et contact, communs à la création et au remplacement. */
    private void appliquerChamps(Offre offre, OffreRequete requete) {
        offre.setLieu(texteFacultatif(requete.lieu()));
        offre.setDuree(texteFacultatif(requete.duree()));
        offre.setContrat(requete.contrat());
        offre.setMissions(requete.missions() == null ? List.of() : missions(requete.missions()));
        if (requete.lienSite() != null) {
            offre.setLienSite(lienSite(requete.lienSite()));
        }
        if (requete.emailContact() != null) {
            offre.setEmailContact(emailContact(requete.emailContact()));
        }
        if (offre.getLienSite() == null && offre.getEmailContact() == null && requete.contactCandidature() != null) {
            rangerAncienContact(offre, requete.contactCandidature());
        }
    }

    /** Ancienne forme : e-mail s'il contient « @ », sinon lien https. */
    private void rangerAncienContact(Offre offre, String contact) {
        if (contact.isBlank()) {
            return;
        }
        String valeur = contact.trim();
        if (valeur.contains("@")) {
            if (!FORMAT_COURRIEL.matcher(valeur).matches()) {
                throw new RequeteInvalideException(MESSAGE_CONTACT_INVALIDE);
            }
            offre.setEmailContact(valeur);
        } else {
            if (!estUnLienHttps(valeur)) {
                throw new RequeteInvalideException(MESSAGE_CONTACT_INVALIDE);
            }
            offre.setLienSite(valeur);
        }
    }

    /** Lien https avec un nom de domaine ; null si vide. */
    private static String lienSite(String lien) {
        String valeur = texteFacultatif(lien);
        if (valeur != null && !estUnLienHttps(valeur)) {
            throw new RequeteInvalideException("Le lien du site doit être une adresse https valide.");
        }
        return valeur;
    }

    private static String emailContact(String email) {
        String valeur = texteFacultatif(email);
        if (valeur != null && !FORMAT_COURRIEL.matcher(valeur).matches()) {
            throw new RequeteInvalideException("L'e-mail de contact n'est pas valide.");
        }
        return valeur;
    }

    private static boolean estUnLienHttps(String valeur) {
        try {
            URI lien = URI.create(valeur);
            return "https".equalsIgnoreCase(lien.getScheme()) && lien.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Missions sans espaces autour ; les phrases vides sont retirées. */
    private static List<String> missions(List<String> missions) {
        List<String> nettoyees = new ArrayList<>();
        for (String mission : missions) {
            if (mission != null && !mission.isBlank()) {
                nettoyees.add(mission.trim());
            }
        }
        return nettoyees;
    }

    /** Texte sans espaces autour ; vide devient null. */
    private static String texteFacultatif(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        return valeur.trim();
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

    private String texteNonVide(String valeur, String message) {
        if (valeur.isBlank()) {
            throw new RequeteInvalideException(message);
        }
        return valeur.trim();
    }
}
