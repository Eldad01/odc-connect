package com.odc.backend.service;

import java.security.Principal;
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

import com.odc.backend.convertisseur.PeriodeVerificationConvertisseur;
import com.odc.backend.depot.PeriodeParcoursDepot;
import com.odc.backend.dto.PeriodeVerificationReponse;
import com.odc.backend.dto.VerificationPeriodeRequete;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Vérification par l'administrateur des périodes déclarées par les participants
 * (US 10, RG 13, RG 14). Il consulte la file des périodes à vérifier (avec
 * l'historique des périodes déjà validées de chaque parcours), puis valide ou
 * refuse une période. Le participant reçoit un e-mail via
 * ServiceEmail.reponseVerification, appelé dans la transaction après la
 * décision.
 */
@Service
public class ServiceVerificationPeriodes {

    private static final Logger journal = LoggerFactory.getLogger(ServiceVerificationPeriodes.class);
    static final int TAILLE_MAX_PAGE = 100;
    static final int LONGUEUR_MAX_MOTIF = 500;

    private final ServiceUtilisateurConnecte serviceUtilisateurConnecte;
    private final PeriodeParcoursDepot periodeParcoursDepot;
    private final ServiceEmail serviceEmail;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceVerificationPeriodes(ServiceUtilisateurConnecte serviceUtilisateurConnecte,
            PeriodeParcoursDepot periodeParcoursDepot,
            ServiceEmail serviceEmail,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.serviceUtilisateurConnecte = serviceUtilisateurConnecte;
        this.periodeParcoursDepot = periodeParcoursDepot;
        this.serviceEmail = serviceEmail;
    }

    /**
     * Liste paginée des périodes (20 par défaut, 100 au maximum), réservée à
     * l'administrateur. Le filtre verification est facultatif. Pour chaque
     * période, indique s'il s'agit d'un nouveau parcours ou d'une nouvelle
     * période d'une formation déjà validée, avec les périodes déjà validées. Les
     * historiques de toute la page sont chargés en une seule requête.
     */
    @Transactional(readOnly = true)
    public Page<PeriodeVerificationReponse> lister(Principal principal,
            StatutVerification verification, Pageable pageable) {
        serviceUtilisateurConnecte.administrateur(principal);
        Pageable pageableLimite = pageable;
        if (pageable.isPaged() && pageable.getPageSize() > TAILLE_MAX_PAGE) {
            pageableLimite = PageRequest.of(pageable.getPageNumber(), TAILLE_MAX_PAGE, pageable.getSort());
        }
        Page<PeriodeParcours> page = verification == null
                ? periodeParcoursDepot.trouverToutesPourVerification(pageableLimite)
                : periodeParcoursDepot.trouverPourVerification(verification, pageableLimite);

        List<Long> parcoursIds = page.getContent().stream()
                .map(periode -> periode.getParcours().getId())
                .distinct()
                .toList();
        Map<Long, List<PeriodeParcours>> valideesParParcours = parcoursIds.isEmpty()
                ? Map.of()
                : periodeParcoursDepot
                        .findAllByParcoursIdsAndVerification(parcoursIds, StatutVerification.VALIDE).stream()
                        .collect(Collectors.groupingBy(
                                periode -> periode.getParcours().getId(),
                                LinkedHashMap::new,
                                Collectors.toList()));
        return page.map(periode -> PeriodeVerificationConvertisseur.versReponse(periode,
                valideesParParcours.getOrDefault(periode.getParcours().getId(), List.of())));
    }

    /**
     * Valide ou refuse une période EN_ATTENTE. Le motif est obligatoire en cas
     * de refus. Une période déjà vérifiée renvoie 409. L'e-mail au participant
     * part dans la même transaction, après la décision.
     */
    @Transactional
    public PeriodeVerificationReponse verifier(Principal principal, Long periodeId,
            VerificationPeriodeRequete requete) {
        Utilisateur administrateur = serviceUtilisateurConnecte.administrateur(principal);
        if (periodeId == null) {
            throw new RequeteInvalideException("L'identifiant de la période est obligatoire.");
        }
        DecisionVerification decision = validerRequete(requete);

        PeriodeParcours periode = periodeParcoursDepot.findByIdAvecParcours(periodeId)
                .orElseThrow(() -> new RessourceIntrouvableException("Période introuvable."));
        if (periode.getVerification() != StatutVerification.EN_ATTENTE) {
            throw new ConflitException("Cette période a déjà été vérifiée.");
        }

        if (decision.statut() == StatutVerification.VALIDE) {
            periode.valider();
        } else {
            periode.refuser(decision.motifRefus());
        }
        periodeParcoursDepot.saveAndFlush(periode);

        Utilisateur participant = periode.getParcours().getParticipant();
        serviceEmail.reponseVerification(participant, periode);
        journal.info("Periode id {} verifiee : {} par l'administrateur id {}",
                periodeId, decision.statut(), administrateur.getId());
        serviceJournal.tracer(decision.statut() == StatutVerification.VALIDE ? ActionAdmin.PERIODE_VALIDEE
                : ActionAdmin.PERIODE_REFUSEE, TypeCibleJournal.PERIODE, periodeId);

        List<PeriodeParcours> validees = periodeParcoursDepot.findAllByParcoursIdsAndVerification(
                List.of(periode.getParcours().getId()), StatutVerification.VALIDE);
        return PeriodeVerificationConvertisseur.versReponse(periode, validees);
    }

    private record DecisionVerification(StatutVerification statut, String motifRefus) {
    }

    private static DecisionVerification validerRequete(VerificationPeriodeRequete requete) {
        if (requete == null || requete.verification() == null) {
            throw new RequeteInvalideException("La vérification est obligatoire.");
        }
        StatutVerification statut = requete.verification();
        if (statut != StatutVerification.VALIDE && statut != StatutVerification.REFUSE) {
            throw new RequeteInvalideException("La décision doit être VALIDE ou REFUSE.");
        }
        String motif = requete.motifRefus() == null ? null : requete.motifRefus().strip();
        if (statut == StatutVerification.REFUSE) {
            if (motif == null || motif.isBlank()) {
                throw new RequeteInvalideException("Le motif du refus est obligatoire.");
            }
            if (motif.length() > LONGUEUR_MAX_MOTIF) {
                throw new RequeteInvalideException(
                        "Le motif du refus ne doit pas dépasser 500 caractères.");
            }
            return new DecisionVerification(statut, motif);
        }
        return new DecisionVerification(statut, null);
    }
}
