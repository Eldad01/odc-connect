package com.odc.backend.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.FavoriConvertisseur;
import com.odc.backend.depot.FavoriDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.FavoriReponse;
import com.odc.backend.entite.Favori;
import com.odc.backend.entite.FavoriId;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Offres favorites d'un participant (US 08, RG 11). */
@Service
public class ServiceFavori {

    private final FavoriDepot favoriDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final OffreDepot offreDepot;

    public ServiceFavori(FavoriDepot favoriDepot, UtilisateurDepot utilisateurDepot, OffreDepot offreDepot) {
        this.favoriDepot = favoriDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.offreDepot = offreDepot;
    }

    /** « Mes favoris » : seulement ceux du participant, le plus récent d'abord. */
    @Transactional(readOnly = true)
    public Page<FavoriReponse> lister(Long participantId, Pageable pageable) {
        return favoriDepot.findByParticipantIdOrderByDateAjoutDesc(participantId, pageable)
                .map(FavoriConvertisseur::versReponse);
    }

    /** Ajoute une offre aux favoris en un clic ; 409 si elle y est déjà. */
    @Transactional
    public FavoriReponse ajouter(Long participantId, Long offreId) {
        if (favoriDepot.existsById(new FavoriId(participantId, offreId))) {
            throw new ConflitException("Cette offre est déjà dans vos favoris.");
        }
        Utilisateur participant = utilisateurDepot.findById(participantId)
                .orElseThrow(() -> new RessourceIntrouvableException("Participant introuvable."));
        Offre offre = offreDepot.findById(offreId)
                .orElseThrow(() -> new RessourceIntrouvableException("Offre introuvable."));
        return FavoriConvertisseur.versReponse(favoriDepot.save(new Favori(participant, offre)));
    }

    /** Retire une offre des favoris ; rien ne se passe si elle n'y était pas. */
    @Transactional
    public void retirer(Long participantId, Long offreId) {
        favoriDepot.deleteById(new FavoriId(participantId, offreId));
    }
}