package com.odc.backend.service;

import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ProfilReponse;
import com.odc.backend.dto.ProfilRequete;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Mon profil : bio, ville, pays et téléphone (V8). Le téléphone n'est jamais
 * renvoyé en clair ni écrit dans les journaux.
 */
@Service
public class ServiceProfil {

    /** Chiffres seulement, « + » facultatif au début, 8 à 15 chiffres. */
    private static final Pattern TELEPHONE = Pattern.compile("^\\+?[0-9]{8,15}$");

    private static final Logger journal = LoggerFactory.getLogger(ServiceProfil.class);

    private final UtilisateurDepot utilisateurDepot;

    public ServiceProfil(UtilisateurDepot utilisateurDepot) {
        this.utilisateurDepot = utilisateurDepot;
    }

    @Transactional(readOnly = true)
    public ProfilReponse lire(Utilisateur moi) {
        return versReponse(charger(moi));
    }

    /** Seuls les champs envoyés changent ; une chaîne vide efface le champ. */
    @Transactional
    public ProfilReponse modifier(Utilisateur moi, ProfilRequete requete) {
        Utilisateur utilisateur = charger(moi);
        if (requete.bio() != null) {
            utilisateur.setBio(texte(requete.bio()));
        }
        if (requete.ville() != null) {
            utilisateur.setVille(texte(requete.ville()));
        }
        if (requete.pays() != null) {
            utilisateur.setPays(texte(requete.pays()));
        }
        if (requete.telephone() != null) {
            String telephone = normaliserTelephone(requete.telephone());
            if (telephone != null && utilisateurDepot.existsByTelephoneAndIdNot(telephone, utilisateur.getId())) {
                throw new ConflitException("Ce numéro de téléphone est déjà utilisé.");
            }
            utilisateur.setTelephone(telephone);
        }
        journal.info("Profil modifié : utilisateur id {}", utilisateur.getId());
        return versReponse(utilisateur);
    }

    /**
     * Téléphone sans espaces ; null si vide (le champ est effacé). 400 si ce
     * ne sont pas 8 à 15 chiffres, avec un « + » facultatif au début.
     */
    static String normaliserTelephone(String saisi) {
        String telephone = saisi.replaceAll("\\s", "");
        if (telephone.isEmpty()) {
            return null;
        }
        if (!TELEPHONE.matcher(telephone).matches()) {
            throw new RequeteInvalideException(
                    "Le téléphone doit contenir 8 à 15 chiffres, avec un « + » facultatif au début.");
        }
        return telephone;
    }

    /** « 77 •• •• 67 » : les 2 premiers et les 2 derniers chiffres, sans le « + » ; null sans téléphone. */
    static String masquer(String telephone) {
        if (telephone == null) {
            return null;
        }
        String chiffres = telephone.startsWith("+") ? telephone.substring(1) : telephone;
        return chiffres.substring(0, 2) + " •• •• " + chiffres.substring(chiffres.length() - 2);
    }

    private Utilisateur charger(Utilisateur moi) {
        return utilisateurDepot.findById(moi.getId())
                .orElseThrow(() -> new RessourceIntrouvableException("Utilisateur connecté introuvable."));
    }

    private static String texte(String valeur) {
        String nettoye = valeur.trim();
        return nettoye.isEmpty() ? null : nettoye;
    }

    private static ProfilReponse versReponse(Utilisateur utilisateur) {
        return new ProfilReponse(utilisateur.getId(), utilisateur.getNom(), utilisateur.getPrenom(),
                utilisateur.getEmail(), utilisateur.getRole(), utilisateur.getBio(), utilisateur.getVille(),
                utilisateur.getPays(), masquer(utilisateur.getTelephone()));
    }
}
