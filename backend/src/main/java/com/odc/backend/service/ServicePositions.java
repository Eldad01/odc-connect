package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.PersonneConvertisseur;
import com.odc.backend.depot.PartagePositionDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.PartagePositionReponse;
import com.odc.backend.dto.PartagePositionRequete;
import com.odc.backend.dto.PositionMembreReponse;
import com.odc.backend.entite.PartagePosition;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.entite.VisibilitePosition;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Partage de position. Sans partage, l'utilisateur est en mode fantôme : sa
 * position n'est connue de personne. Seule la dernière position est gardée
 * (aucun historique) et elle n'est jamais écrite dans les journaux.
 */
@Service
public class ServicePositions {

    /** Avertissement renvoyé (400) quand TOUS est demandé sans confirmation. */
    public static final String AVERTISSEMENT_TOUS = "Attention : avec TOUS, chaque membre connecté verra votre "
            + "position. Confirmez en envoyant confirmeTous=true.";

    private final PartagePositionDepot partageDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final Clock horloge;

    public ServicePositions(PartagePositionDepot partageDepot, UtilisateurDepot utilisateurDepot, Clock horloge) {
        this.partageDepot = partageDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.horloge = horloge;
    }

    /**
     * Active ou modifie le partage. CHOISIS exige au moins un destinataire actif
     * (et pas soi-même) ; les autres visibilités n'en acceptent aucun ; TOUS
     * exige confirmeTous=true. La fin vaut maintenant + durée, ou rien pour
     * ILLIMITEE.
     */
    @Transactional
    public PartagePositionReponse regler(Utilisateur moi, PartagePositionRequete requete) {
        List<Long> demandes = requete.destinataires() == null ? List.of() : requete.destinataires();
        if (requete.visibilite() == VisibilitePosition.TOUS && !Boolean.TRUE.equals(requete.confirmeTous())) {
            throw new RequeteInvalideException(AVERTISSEMENT_TOUS);
        }
        if (requete.visibilite() == VisibilitePosition.CHOISIS && demandes.isEmpty()) {
            throw new RequeteInvalideException("Choisissez au moins un destinataire pour la visibilité CHOISIS.");
        }
        if (requete.visibilite() != VisibilitePosition.CHOISIS && !demandes.isEmpty()) {
            throw new RequeteInvalideException("Les destinataires ne servent qu'avec la visibilité CHOISIS.");
        }
        Set<Long> destinataires = new LinkedHashSet<>(demandes);
        if (destinataires.contains(null) || destinataires.contains(moi.getId())) {
            throw new RequeteInvalideException("Les destinataires doivent être d'autres membres.");
        }
        long actifs = utilisateurDepot.findAllById(destinataires).stream()
                .filter(utilisateur -> utilisateur.getStatut() == StatutCompte.ACTIF)
                .count();
        if (actifs != destinataires.size()) {
            throw new RessourceIntrouvableException("Un des destinataires est introuvable.");
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        PartagePosition partage = partageDepot.findById(moi.getId()).orElse(null);
        if (partage != null && partage.estExpire(maintenant)) {
            // Un partage expiré n'est pas prolongé : on repart de zéro, sans l'ancienne position.
            partageDepot.delete(partage);
            partageDepot.flush();
            partage = null;
        }
        if (partage == null) {
            partage = new PartagePosition(moi.getId(), maintenant);
        }
        LocalDateTime dateFin = requete.duree().getDuree() == null ? null : maintenant.plus(requete.duree().getDuree());
        partage.regler(requete.visibilite(), destinataires, dateFin);
        return versReponse(partageDepot.save(partage));
    }

    /** Met à jour la dernière position ; 409 si aucun partage n'est actif. */
    @Transactional
    public PartagePositionReponse placer(Utilisateur moi, double latitude, double longitude, Integer precision) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        PartagePosition partage = partageDepot.findById(moi.getId())
                .filter(trouve -> !trouve.estExpire(maintenant))
                .orElseThrow(() -> new ConflitException(
                        "Aucun partage de position actif : activez d'abord le partage."));
        partage.placer(latitude, longitude, precision, maintenant);
        return versReponse(partage);
    }

    /** Mon partage actuel, ou le mode fantôme. */
    @Transactional(readOnly = true)
    public PartagePositionReponse lire(Utilisateur moi) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        return partageDepot.findById(moi.getId())
                .filter(partage -> !partage.estExpire(maintenant))
                .map(this::versReponse)
                .orElse(PartagePositionReponse.modeFantome());
    }

    /** Arrête le partage et efface la position (aucun historique). */
    @Transactional
    public void arreter(Utilisateur moi) {
        partageDepot.findById(moi.getId()).ifPresent(partageDepot::delete);
    }

    /** Positions visibles par l'utilisateur connecté (l'ADMIN n'a aucun droit particulier). */
    @Transactional(readOnly = true)
    public Page<PositionMembreReponse> visibles(Utilisateur moi, Pageable pageable) {
        return partageDepot.visiblesPar(moi.getId(), LocalDateTime.now(horloge),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    /** Tâche planifiée : supprime les partages expirés ; renvoie leur nombre. */
    @Transactional
    public int supprimerPartagesExpires() {
        return partageDepot.supprimerExpires(LocalDateTime.now(horloge));
    }

    private PartagePositionReponse versReponse(PartagePosition partage) {
        List<Utilisateur> destinataires = partage.getDestinataires().isEmpty() ? List.of()
                : utilisateurDepot.findAllById(partage.getDestinataires());
        return new PartagePositionReponse(true, partage.getVisibilite(),
                destinataires.stream()
                        .sorted(Comparator.comparing(Utilisateur::getId))
                        .map(PersonneConvertisseur::versReponse)
                        .toList(),
                partage.getDateDebut(), partage.getDateFin(), partage.getLatitude(), partage.getLongitude(),
                partage.getPrecisionMetres(), partage.getDatePosition());
    }
}
