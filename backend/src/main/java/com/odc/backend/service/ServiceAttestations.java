package com.odc.backend.service;

import java.io.IOException;
import java.security.Principal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.AttestationDepot;
import com.odc.backend.depot.PeriodeParcoursDepot;
import com.odc.backend.entite.Attestation;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.TypeFichier;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Téléchargement protégé des attestations (US 10, RG 15) : seule le
 * propriétaire de la période ou un administrateur peut obtenir le fichier.
 * Le nom d'origine est nettoyé avant d'être remis dans l'en-tête HTTP, et le
 * fichier est lu dans le dossier de stockage configuré.
 */
@Service
public class ServiceAttestations {

    private static final Logger journal = LoggerFactory.getLogger(ServiceAttestations.class);

    /** Fichier prêt à être envoyé au client par le contrôleur. */
    public record TelechargementAttestation(Resource fichier, String nomFichier,
            MediaType typeContenu, long taille) {
    }

    private final ServiceUtilisateurConnecte serviceUtilisateurConnecte;
    private final PeriodeParcoursDepot periodeParcoursDepot;
    private final AttestationDepot attestationDepot;
    private final StockageAttestations stockageAttestations;

    public ServiceAttestations(ServiceUtilisateurConnecte serviceUtilisateurConnecte,
            PeriodeParcoursDepot periodeParcoursDepot,
            AttestationDepot attestationDepot,
            StockageAttestations stockageAttestations) {
        this.serviceUtilisateurConnecte = serviceUtilisateurConnecte;
        this.periodeParcoursDepot = periodeParcoursDepot;
        this.attestationDepot = attestationDepot;
        this.stockageAttestations = stockageAttestations;
    }

    /**
     * Prépare le téléchargement de l'attestation d'une période. 404 si la
     * période, l'attestation ou le fichier n'existe pas ; 403 si l'utilisateur
     * connecté n'est ni le propriétaire de la période ni un administrateur.
     */
    @Transactional(readOnly = true)
    public TelechargementAttestation telecharger(Principal principal, Long periodeId) {
        Utilisateur utilisateur = serviceUtilisateurConnecte.utilisateur(principal);
        if (periodeId == null) {
            throw new RequeteInvalideException("L'identifiant de la période est obligatoire.");
        }
        PeriodeParcours periode = periodeParcoursDepot.findByIdAvecParcours(periodeId)
                .orElseThrow(() -> new RessourceIntrouvableException("Période introuvable."));
        boolean proprietaire = periode.getParcours().getParticipant().getId().equals(utilisateur.getId());
        if (utilisateur.getRole() != Role.ADMIN && !proprietaire) {
            throw new AccesRefuseException(
                    "Accès refusé : vous n'êtes pas autorisé à consulter cette attestation.");
        }

        Attestation attestation = attestationDepot.findByPeriodeId(periodeId)
                .orElseThrow(() -> new RessourceIntrouvableException("Attestation introuvable."));
        Resource fichier = stockageAttestations.charger(attestation.getEmplacement());
        long taille;
        try {
            taille = fichier.contentLength();
        } catch (IOException e) {
            throw new RessourceIntrouvableException("Le fichier de l'attestation est introuvable.");
        }
        journal.info("Attestation de la periode id {} telechargee par l'utilisateur id {}",
                periodeId, utilisateur.getId());
        return new TelechargementAttestation(fichier, nomTelechargement(attestation),
                typeContenu(attestation.getTypeFichier()), taille);
    }

    /**
     * Nettoie le nom d'origine pour l'en-tête de téléchargement : retire un
     * éventuel chemin, les caractères de contrôle et les guillemets.
     */
    static String nomTelechargement(Attestation attestation) {
        String nom = attestation.getNomOrigine();
        if (nom != null) {
            nom = nom.replace('\\', '/');
            nom = nom.substring(nom.lastIndexOf('/') + 1);
            nom = nom.replaceAll("[\\p{Cntrl}\"]", "").strip();
        }
        if (nom == null || nom.isEmpty() || ".".equals(nom) || "..".equals(nom)) {
            nom = "attestation." + extension(attestation.getTypeFichier());
        }
        return nom;
    }

    private static MediaType typeContenu(TypeFichier type) {
        return switch (type) {
            case PDF -> MediaType.APPLICATION_PDF;
            case JPG -> MediaType.IMAGE_JPEG;
            case PNG -> MediaType.IMAGE_PNG;
        };
    }

    private static String extension(TypeFichier type) {
        return switch (type) {
            case PDF -> "pdf";
            case JPG -> "jpg";
            case PNG -> "png";
        };
    }
}
