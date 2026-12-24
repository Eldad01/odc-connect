package com.odc.backend.service;

import java.security.Principal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.convertisseur.ParcoursConvertisseur;
import com.odc.backend.depot.AttestationDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.PeriodeParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ParcoursReponse;
import com.odc.backend.dto.PeriodeParcoursReponse;
import com.odc.backend.entite.Attestation;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.StockageAttestations.FichierStocke;

/**
 * Formations suivies par le participant connecte (US 10, RG 13).
 * Il consulte ses parcours et leurs periodes, declare une periode avec une
 * attestation (creee EN_ATTENTE), puis modifie ou supprime ses propres
 * periodes tant qu'elles ne sont pas VALIDE.
 */
@Service
public class ServiceParcours {

    private static final Logger journal = LoggerFactory.getLogger(ServiceParcours.class);
    static final int TAILLE_MAX_PAGE = 100;

    private final UtilisateurDepot utilisateurDepot;
    private final FormationDepot formationDepot;
    private final ParcoursDepot parcoursDepot;
    private final PeriodeParcoursDepot periodeParcoursDepot;
    private final AttestationDepot attestationDepot;
    private final StockageAttestations stockageAttestations;

    public ServiceParcours(UtilisateurDepot utilisateurDepot,
            FormationDepot formationDepot,
            ParcoursDepot parcoursDepot,
            PeriodeParcoursDepot periodeParcoursDepot,
            AttestationDepot attestationDepot,
            StockageAttestations stockageAttestations) {
        this.utilisateurDepot = utilisateurDepot;
        this.formationDepot = formationDepot;
        this.parcoursDepot = parcoursDepot;
        this.periodeParcoursDepot = periodeParcoursDepot;
        this.attestationDepot = attestationDepot;
        this.stockageAttestations = stockageAttestations;
    }

    /**
     * Parcours du participant connecte, avec leur formation et toutes leurs
     * periodes (20 par defaut, 100 au maximum). Les periodes de la page sont
     * chargees en une seule requete.
     */
    @Transactional(readOnly = true)
    public Page<ParcoursReponse> lister(Principal principal, Pageable pageable) {
        Utilisateur participant = participantConnecte(principal);
        Pageable pageableLimite = pageable;
        if (pageable.isPaged() && pageable.getPageSize() > TAILLE_MAX_PAGE) {
            pageableLimite = PageRequest.of(pageable.getPageNumber(), TAILLE_MAX_PAGE, pageable.getSort());
        }
        Page<Parcours> page = parcoursDepot.trouverParParticipant(participant.getId(), pageableLimite);
        List<Long> parcoursIds = page.getContent().stream().map(Parcours::getId).toList();
        Map<Long, List<PeriodeParcours>> periodesParParcours = parcoursIds.isEmpty()
                ? Map.of()
                : periodeParcoursDepot.findAllByParcoursIds(parcoursIds).stream()
                        .collect(Collectors.groupingBy(
                                periode -> periode.getParcours().getId(),
                                LinkedHashMap::new,
                                Collectors.toList()));
        return page.map(parcours -> ParcoursConvertisseur.versReponse(
                parcours, periodesParParcours.getOrDefault(parcours.getId(), List.of())));
    }

    /**
     * Declare une formation suivie avec une attestation PDF, JPG ou PNG de 10 Mo
     * au maximum. Formation nouvelle : cree le parcours et sa premiere periode ;
     * formation deja suivie : ajoute une periode au parcours existant. La periode
     * reste EN_ATTENTE (RG 13). 409 si les dates chevauchent une periode du
     * parcours.
     */
    @Transactional
    public PeriodeParcoursReponse declarer(Principal principal, Long formationId, LocalDate dateDebut,
            LocalDate dateFin, StatutParcours statut, boolean certificatObtenu, MultipartFile fichier) {
        Utilisateur participant = participantConnecte(principal);
        if (formationId == null) {
            throw new RequeteInvalideException("La formation est obligatoire.");
        }
        validerStatutEtDates(statut, dateDebut, dateFin);

        Formation formation = formationDepot.findById(formationId)
                .orElseThrow(() -> new RessourceIntrouvableException("Formation introuvable."));
        Parcours parcours = parcoursDepot
                .findByParticipantIdAndFormationId(participant.getId(), formationId)
                .orElse(null);
        if (parcours != null) {
            verifierChevauchement(parcours, dateDebut, dateFin, null);
        }

        FichierStocke attestation = stockageAttestations.stocker(fichier);
        try {
            if (parcours == null) {
                parcours = new Parcours(participant, formation);
            }
            PeriodeParcours periode = parcours.ajouterPeriode(statut, dateDebut, dateFin, certificatObtenu);
            if (parcours.getId() != null) {
                // Parcours existant : on enregistre la nouvelle periode avant de
                // creer l'attestation qui la reference (FK periode_id).
                periodeParcoursDepot.saveAndFlush(periode);
            }
            parcoursDepot.saveAndFlush(parcours);
            attestationDepot.saveAndFlush(new Attestation(periode, attestation.nomOrigine(),
                    attestation.type(), attestation.taille(), attestation.emplacement()));
            journal.info("Formation declaree par le participant id {} : periode id {} en attente de verification",
                    participant.getId(), periode.getId());
            return ParcoursConvertisseur.versReponse(periode);
        } catch (RuntimeException e) {
            stockageAttestations.supprimerImmediatement(attestation.emplacement());
            throw e;
        }
    }

    /**
     * Modifie une de ses propres periodes en attente ou refusee (une periode
     * VALIDE est refusee en 409). La periode repart EN_ATTENTE. Si un nouveau
     * fichier est fourni, il remplace l'ancienne attestation, qui sera supprimee
     * apres la validation de la transaction.
     */
    @Transactional
    public PeriodeParcoursReponse modifier(Principal principal, Long periodeId, LocalDate dateDebut,
            LocalDate dateFin, StatutParcours statut, boolean certificatObtenu, MultipartFile fichier) {
        Utilisateur participant = participantConnecte(principal);
        PeriodeParcours periode = chargerPeriodeDuParticipant(participant, periodeId);
        if (periode.getVerification() == StatutVerification.VALIDE) {
            throw new ConflitException("Une période validée ne peut pas être modifiée.");
        }
        validerStatutEtDates(statut, dateDebut, dateFin);
        Parcours parcours = periode.getParcours();
        verifierChevauchement(parcours, dateDebut, dateFin, periodeId);

        FichierStocke nouvelleAttestation = aUnFichier(fichier) ? stockageAttestations.stocker(fichier) : null;
        try {
            periode.setDateDebut(dateDebut);
            periode.setDateFin(dateFin);
            periode.setStatut(statut);
            periode.setCertificatObtenu(certificatObtenu);
            periode.remettreEnAttente();

            if (nouvelleAttestation != null) {
                Attestation ancienne = attestationDepot.findByPeriodeId(periodeId).orElse(null);
                String ancienEmplacement = ancienne == null ? null : ancienne.getEmplacement();
                if (ancienne != null) {
                    attestationDepot.delete(ancienne);
                    attestationDepot.flush();
                }
                attestationDepot.saveAndFlush(new Attestation(periode, nouvelleAttestation.nomOrigine(),
                        nouvelleAttestation.type(), nouvelleAttestation.taille(),
                        nouvelleAttestation.emplacement()));
                if (ancienEmplacement != null) {
                    stockageAttestations.supprimerApresCommit(ancienEmplacement);
                }
            }
            parcoursDepot.saveAndFlush(parcours);
            journal.info("Periode id {} modifiee par le participant id {}, remise en attente",
                    periodeId, participant.getId());
            return ParcoursConvertisseur.versReponse(periode);
        } catch (RuntimeException e) {
            if (nouvelleAttestation != null) {
                stockageAttestations.supprimerImmediatement(nouvelleAttestation.emplacement());
            }
            throw e;
        }
    }

    /**
     * Supprime une de ses propres periodes EN_ATTENTE ou REFUSEE (409 si elle
     * est VALIDE). Si c'etait la derniere periode du parcours, le parcours et
     * l'attestation sont supprimes aussi ; le fichier est efface apres la
     * validation de la transaction.
     */
    @Transactional
    public void supprimer(Principal principal, Long periodeId) {
        Utilisateur participant = participantConnecte(principal);
        PeriodeParcours periode = chargerPeriodeDuParticipant(participant, periodeId);
        if (periode.getVerification() == StatutVerification.VALIDE) {
            throw new ConflitException("Une période validée ne peut pas être supprimée.");
        }
        Parcours parcours = periode.getParcours();
        Attestation attestation = attestationDepot.findByPeriodeId(periodeId).orElse(null);
        if (attestation != null) {
            String emplacement = attestation.getEmplacement();
            attestationDepot.delete(attestation);
            attestationDepot.flush();
            stockageAttestations.supprimerApresCommit(emplacement);
        }
        parcours.retirerPeriode(periode);
        if (parcours.getPeriodes().isEmpty()) {
            parcoursDepot.delete(parcours);
        } else {
            parcoursDepot.save(parcours);
        }
        parcoursDepot.flush();
        journal.info("Periode id {} supprimee par le participant id {}", periodeId, participant.getId());
    }

    private Utilisateur participantConnecte(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new RessourceIntrouvableException("Participant connecté introuvable.");
        }
        Utilisateur utilisateur = utilisateurDepot.findByEmailIgnoreCase(principal.getName())
                .orElseThrow(() -> new RessourceIntrouvableException("Participant connecté introuvable."));
        if (utilisateur.getRole() != Role.PARTICIPANT) {
            throw new RessourceIntrouvableException("Participant connecté introuvable.");
        }
        return utilisateur;
    }

    private PeriodeParcours chargerPeriodeDuParticipant(Utilisateur participant, Long periodeId) {
        if (periodeId == null) {
            throw new RequeteInvalideException("L'identifiant de la période est obligatoire.");
        }
        PeriodeParcours periode = periodeParcoursDepot.findByIdAvecParcours(periodeId)
                .orElseThrow(() -> new RessourceIntrouvableException("Période introuvable."));
        if (!periode.getParcours().getParticipant().getId().equals(participant.getId())) {
            throw new RessourceIntrouvableException("Période introuvable.");
        }
        return periode;
    }

    private static void validerStatutEtDates(StatutParcours statut, LocalDate dateDebut, LocalDate dateFin) {
        if (statut == null) {
            throw new RequeteInvalideException("Le statut de la formation est obligatoire.");
        }
        if (dateFin != null && dateDebut == null) {
            throw new RequeteInvalideException(
                    "La date de début est obligatoire quand la date de fin est renseignée.");
        }
        if (dateDebut != null && dateFin != null && dateFin.isBefore(dateDebut)) {
            throw new RequeteInvalideException("La date de fin ne peut pas précéder la date de début.");
        }
    }

    private static void verifierChevauchement(Parcours parcours, LocalDate dateDebut, LocalDate dateFin,
            Long periodeIgnoree) {
        if (dateDebut == null) {
            return;
        }
        for (PeriodeParcours existante : parcours.getPeriodes()) {
            if (periodeIgnoree != null && periodeIgnoree.equals(existante.getId())) {
                continue;
            }
            if (chevauche(dateDebut, dateFin, existante.getDateDebut(), existante.getDateFin())) {
                throw new ConflitException(
                        "Ces dates chevauchent une période existante pour cette formation.");
            }
        }
    }

    /**
     * Deux intervalles se chevauchent si chacun commence avant la fin de l'autre.
     * Une date de fin vide signifie une periode encore ouverte ; une periode sans
     * dates (inscription par l'administrateur) ne peut pas chevaucher.
     */
    private static boolean chevauche(LocalDate debutA, LocalDate finA, LocalDate debutB, LocalDate finB) {
        if (debutA == null || debutB == null) {
            return false;
        }
        boolean commenceAvantLaFinDeLautre = finB == null || !debutA.isAfter(finB);
        boolean lautreCommenceAvantMaFin = finA == null || !debutB.isAfter(finA);
        return commenceAvantLaFinDeLautre && lautreCommenceAvantMaFin;
    }

    private static boolean aUnFichier(MultipartFile fichier) {
        if (fichier == null) {
            return false;
        }
        boolean sansNomNiContenu = fichier.isEmpty()
                && (fichier.getOriginalFilename() == null || fichier.getOriginalFilename().isBlank());
        return !sansNomNiContenu;
    }
}
