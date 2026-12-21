package com.odc.backend.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.CandidatureConvertisseur;
import com.odc.backend.depot.CandidatureDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.CandidatureReponse;
import com.odc.backend.entite.Candidature;
import com.odc.backend.entite.CandidatureId;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Suivi des candidatures « J'ai candidaté » (US 11, RG 16) ; le dépôt se fait
 * hors de la plateforme.
 */
@Service
public class ServiceCandidature {

    private final CandidatureDepot candidatureDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final OffreDepot offreDepot;

    public ServiceCandidature(CandidatureDepot candidatureDepot, UtilisateurDepot utilisateurDepot,
            OffreDepot offreDepot) {
        this.candidatureDepot = candidatureDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.offreDepot = offreDepot;
    }

    /**
     * « Mes candidatures » : seulement celles du participant, la plus récente
     * d'abord.
     */
    @Transactional(readOnly = true)
    public Page<CandidatureReponse> lister(Long participantId, Pageable pageable) {
        return candidatureDepot.findByParticipantIdOrderByDateCandidatureDesc(participantId, pageable)
                .map(CandidatureConvertisseur::versReponse);
    }

    /**
     * Bouton « J'ai candidaté » : une seule candidature par offre (RG 16), sinon
     * 409.
     */
    @Transactional
    public CandidatureReponse declarer(Long participantId, Long offreId) {
        if (candidatureDepot.existsById(new CandidatureId(participantId, offreId))) {
            throw new ConflitException("Vous avez déjà noté une candidature pour cette offre.");
        }
        Utilisateur participant = utilisateurDepot.findById(participantId)
                .orElseThrow(() -> new RessourceIntrouvableException("Participant introuvable."));
        Offre offre = offreDepot.findById(offreId)
                .orElseThrow(() -> new RessourceIntrouvableException("Offre introuvable."));
        return CandidatureConvertisseur.versReponse(candidatureDepot.save(new Candidature(participant, offre)));
    }

    /** Annule une candidature notée ; rien ne se passe si elle n'existait pas. */
    @Transactional
    public void annuler(Long participantId, Long offreId) {
        candidatureDepot.deleteById(new CandidatureId(participantId, offreId));
    }
}