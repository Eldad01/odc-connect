package com.odc.backend.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.PersonneConvertisseur;
import com.odc.backend.depot.CarteDepot;
import com.odc.backend.depot.CarteDepot.LigneCarte;
import com.odc.backend.depot.CarteDepot.Repere;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.PartagePositionDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ApercuPositionReponse;
import com.odc.backend.dto.DureeInactivite;
import com.odc.backend.dto.MaZoneReponse;
import com.odc.backend.dto.PartagePositionReponse;
import com.odc.backend.dto.PartagePositionRequete;
import com.odc.backend.dto.PositionMembreReponse;
import com.odc.backend.dto.PresDeMoiReponse;
import com.odc.backend.dto.ReglagesPositionReponse;
import com.odc.backend.dto.ReglagesPositionRequete;
import com.odc.backend.dto.UniteInactivite;
import com.odc.backend.entite.FiltreCarte;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.NiveauPosition;
import com.odc.backend.entite.PartagePosition;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.entite.VisibilitePosition;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Partage de position et carte des membres (V5, lot 12).
 * <ul>
 * <li>Sans partage (pas de ligne), le membre est en mode fantôme : c'est le cas
 * par défaut, y compris pour les comptes existants (V20). Désactiver efface la
 * position. Seule la dernière position est gardée (aucun historique).</li>
 * <li>Chaque point reçu est arrondi au niveau choisi par le membre
 * ({@link NiveauPosition}) : la position exacte n'est jamais enregistrée, et
 * aucune position n'est écrite dans les journaux.</li>
 * <li>Les autres voient le point arrondi, le niveau, une zone selon le niveau
 * ({@link ZonesCarte}) et l'âge de la position, jamais une date exacte.</li>
 * <li>La visibilité (TOUS par défaut, CONTACTS, CHOISIS) est celle de V5 ; la
 * durée n'existe plus : un partage reste actif jusqu'à ce qu'on le désactive.</li>
 * </ul>
 */
@Service
public class ServicePositions {

    /** Nombre maximal de membres dans « Près de vous ». */
    public static final int LIMITE_PROCHES_MAX = 20;

    private static final String AUCUN_PARTAGE = "Aucun partage de position actif : activez d'abord le partage.";

    private final PartagePositionDepot partageDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final CarteDepot carteDepot;
    private final GroupeDepot groupeDepot;
    private final MembreGroupeDepot membreDepot;
    private final ServiceActivite serviceActivite;
    private final VersionCarte versionCarte;
    private final Clock horloge;

    public ServicePositions(PartagePositionDepot partageDepot, UtilisateurDepot utilisateurDepot,
            CarteDepot carteDepot, GroupeDepot groupeDepot, MembreGroupeDepot membreDepot,
            ServiceActivite serviceActivite, VersionCarte versionCarte, Clock horloge) {
        this.partageDepot = partageDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.carteDepot = carteDepot;
        this.groupeDepot = groupeDepot;
        this.membreDepot = membreDepot;
        this.serviceActivite = serviceActivite;
        this.versionCarte = versionCarte;
        this.horloge = horloge;
    }

    // ---------------------------------------------------------------- mon partage

    /**
     * PUT /positions/moi (gardé pour la compatibilité) : active ou modifie le
     * partage. CHOISIS exige au moins un destinataire actif (et pas soi-même) ;
     * les autres visibilités n'en acceptent aucun. La durée et confirmeTous sont
     * ignorés.
     */
    @Transactional
    public PartagePositionReponse regler(Utilisateur moi, PartagePositionRequete requete) {
        PartagePosition partage = activer(moi, requete.visibilite(), requete.destinataires());
        return versReponse(moi, partage);
    }

    /** Met à jour la dernière position, arrondie à mon niveau ; 409 si aucun partage n'est actif. */
    @Transactional
    public PartagePositionReponse placer(Utilisateur moi, double latitude, double longitude, Integer precision) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        PartagePosition partage = partageActif(moi.getId(), maintenant)
                .orElseThrow(() -> new ConflitException(AUCUN_PARTAGE));
        if (partage.placer(latitude, longitude, moi.getNiveauPosition(), maintenant)) {
            versionCarte.modifiee();
        }
        return versReponse(moi, partage);
    }

    /** Mon partage actuel, ou le mode fantôme. */
    @Transactional(readOnly = true)
    public PartagePositionReponse lire(Utilisateur moi) {
        return partageActif(moi.getId(), LocalDateTime.now(horloge))
                .map(partage -> versReponse(moi, partage))
                .orElse(PartagePositionReponse.modeFantome(moi.getNiveauPosition(), zone(moi, null)));
    }

    /** Arrête le partage et efface la position (aucun historique). */
    @Transactional
    public void arreter(Utilisateur moi) {
        partageDepot.findById(moi.getId()).ifPresent(partage -> {
            partageDepot.delete(partage);
            versionCarte.modifiee();
        });
    }

    // ---------------------------------------------------------------- réglages (D15, M14)

    @Transactional(readOnly = true)
    public ReglagesPositionReponse reglages(Utilisateur moi) {
        return versReglages(moi, partageActif(moi.getId(), LocalDateTime.now(horloge)).orElse(null));
    }

    /**
     * PATCH /positions/reglages : seuls les champs envoyés changent.
     * <ul>
     * <li>niveau : toujours enregistré ; un point déjà connu est ré-arrondi (niveau
     * moins précis) ou effacé jusqu'au prochain envoi (niveau plus précis) ;</li>
     * <li>active = false : le partage et la position sont effacés ;</li>
     * <li>active = true : le partage est activé (TOUS par défaut) ;</li>
     * <li>visibilite, destinataires : demandent un partage actif (409 sinon).</li>
     * </ul>
     */
    @Transactional
    public ReglagesPositionReponse modifierReglages(Utilisateur connecte, ReglagesPositionRequete requete) {
        Utilisateur moi = utilisateurDepot.findById(connecte.getId())
                .orElseThrow(() -> new RessourceIntrouvableException("Utilisateur introuvable."));
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        if (Boolean.FALSE.equals(requete.active())
                && (requete.visibilite() != null || requete.destinataires() != null)) {
            throw new RequeteInvalideException(
                    "La visibilité et les destinataires ne servent qu'avec un partage activé.");
        }
        if (requete.niveau() != null && requete.niveau() != moi.getNiveauPosition()) {
            NiveauPosition ancien = moi.getNiveauPosition();
            moi.setNiveauPosition(requete.niveau());
            partageActif(moi.getId(), maintenant).ifPresent(partage -> partage.changerDeNiveau(ancien,
                    requete.niveau()));
            // Le compte modifié augmente aussi la version (EcouteurVersionCarte).
            versionCarte.modifiee();
        }
        PartagePosition partage = partageActif(moi.getId(), maintenant).orElse(null);
        if (Boolean.FALSE.equals(requete.active())) {
            if (partage != null) {
                partageDepot.delete(partage);
                versionCarte.modifiee();
            }
            return versReglages(moi, null);
        }
        if (requete.visibilite() != null || requete.destinataires() != null) {
            if (partage == null && !Boolean.TRUE.equals(requete.active())) {
                throw new ConflitException(AUCUN_PARTAGE);
            }
            VisibilitePosition visibilite = requete.visibilite() != null ? requete.visibilite()
                    : partage != null ? partage.getVisibilite() : VisibilitePosition.TOUS;
            List<Long> destinataires = requete.destinataires() != null ? requete.destinataires()
                    : visibilite == VisibilitePosition.CHOISIS && partage != null
                            ? List.copyOf(partage.getDestinataires()) : null;
            partage = activer(moi, visibilite, destinataires);
        } else if (Boolean.TRUE.equals(requete.active()) && partage == null) {
            partage = activer(moi, VisibilitePosition.TOUS, null);
        }
        return versReglages(moi, partage);
    }

    // ---------------------------------------------------------------- carte

    /**
     * Positions que je peux voir (GET /positions), avec un filtre et, si demandé,
     * seulement les membres d'un groupe (404 si je n'en suis pas membre, sauf
     * l'administrateur). L'administrateur n'a sinon aucun droit particulier.
     */
    @Transactional(readOnly = true)
    public Page<PositionMembreReponse> visibles(Utilisateur moi, FiltreCarte filtre, Long groupeId,
            Pageable pageable) {
        if (groupeId != null) {
            verifierGroupe(moi, groupeId);
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        return carteDepot.visibles(moi.getId(), maintenant, serviceActivite.seuilEnLigne(),
                filtre == null ? FiltreCarte.TOUS : filtre, groupeId, repere(moi, null), page)
                .map(ligne -> versPosition(ligne, maintenant));
    }

    /** « Près de vous » (D05) : MEME_VILLE, puis MEME_REGION, puis MEME_PAYS, jamais la distance. */
    @Transactional(readOnly = true)
    public List<PresDeMoiReponse> presDeMoi(Utilisateur moi, int limite) {
        if (limite < 1 || limite > LIMITE_PROCHES_MAX) {
            throw new RequeteInvalideException("La limite doit être comprise entre 1 et " + LIMITE_PROCHES_MAX + ".");
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Repere repere = repere(moi, partageActif(moi.getId(), maintenant).orElse(null));
        return carteDepot.proches(moi.getId(), maintenant, repere, limite).stream()
                .map(proche -> {
                    LigneCarte ligne = proche.membre();
                    return new PresDeMoiReponse(ligne.id(), ligne.nom(), ligne.prenom(), ligne.niveau(),
                            zone(ligne), proche.proximite(), serviceActivite.estEnLigne(ligne.derniereActivite()));
                })
                .toList();
    }

    /**
     * Encadré de l'accueil (D01) : ma zone selon mon niveau, et le nombre de membres
     * que je vois dans cette zone (même ville, même pays ou même continent).
     */
    @Transactional(readOnly = true)
    public MaZoneReponse maZone(Utilisateur moi) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        PartagePosition partage = partageActif(moi.getId(), maintenant).orElse(null);
        String zone = zone(moi, partage);
        long nombre = 0;
        if (zone != null) {
            nombre = switch (moi.getNiveauPosition()) {
                case QUARTIER, VILLE -> carteDepot.compterProches(moi.getId(), maintenant, repere(moi, partage), 1);
                case PAYS -> carteDepot.compterProches(moi.getId(), maintenant, repere(moi, null), 3);
                case CONTINENT -> carteDepot.points(moi.getId(), maintenant).stream()
                        .filter(point -> zone.equals(ZonesCarte.continent(point[0], point[1])))
                        .count();
            };
        }
        return new MaZoneReponse(zone, nombre, partage != null);
    }

    /** Tâche planifiée : supprime les partages expirés (d'avant le lot 12) ; renvoie leur nombre. */
    @Transactional
    public int supprimerPartagesExpires() {
        int nombre = partageDepot.supprimerExpires(LocalDateTime.now(horloge));
        if (nombre > 0) {
            versionCarte.modifiee();
        }
        return nombre;
    }

    // ---------------------------------------------------------------- règles

    /**
     * Active le partage s'il ne l'est pas, avec cette visibilité. CHOISIS exige au
     * moins un destinataire actif, autre que moi ; les autres n'en acceptent aucun.
     */
    private PartagePosition activer(Utilisateur moi, VisibilitePosition visibilite, Collection<Long> demandes) {
        List<Long> liste = demandes == null ? List.of() : List.copyOf(demandes.stream()
                .map(id -> id == null ? -1L : id).toList());
        if (visibilite == VisibilitePosition.CHOISIS && liste.isEmpty()) {
            throw new RequeteInvalideException("Choisissez au moins un destinataire pour la visibilité CHOISIS.");
        }
        if (visibilite != VisibilitePosition.CHOISIS && !liste.isEmpty()) {
            throw new RequeteInvalideException("Les destinataires ne servent qu'avec la visibilité CHOISIS.");
        }
        Set<Long> destinataires = new LinkedHashSet<>(liste);
        if (destinataires.contains(-1L) || destinataires.contains(moi.getId())) {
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
            // Un ancien partage expiré n'est pas prolongé : on repart de zéro, sans l'ancienne position.
            partageDepot.delete(partage);
            partageDepot.flush();
            partage = null;
        }
        if (partage == null) {
            partage = new PartagePosition(moi.getId(), maintenant);
        }
        partage.regler(visibilite, destinataires, null);
        versionCarte.modifiee();
        return partageDepot.save(partage);
    }

    private java.util.Optional<PartagePosition> partageActif(Long utilisateurId, LocalDateTime maintenant) {
        return partageDepot.findById(utilisateurId).filter(partage -> !partage.estExpire(maintenant));
    }

    private void verifierGroupe(Utilisateur moi, Long groupeId) {
        boolean visible = groupeDepot.existsById(groupeId) && (moi.getRole() == Role.ADMIN
                || membreDepot.existsById(new MembreGroupeId(groupeId, moi.getId())));
        if (!visible) {
            throw new RessourceIntrouvableException("Groupe introuvable.");
        }
    }

    /** Ce qui me situe : mon profil, et mon point s'il permet une distance (QUARTIER ou VILLE). */
    private static Repere repere(Utilisateur moi, PartagePosition partage) {
        boolean avecPoint = partage != null && partage.getLatitude() != null
                && moi.getNiveauPosition().montreLaVille();
        return Repere.de(moi.getVille(), moi.getPays(), avecPoint ? partage.getLatitude() : null,
                avecPoint ? partage.getLongitude() : null);
    }

    private static String zone(Utilisateur moi, PartagePosition partage) {
        return ZonesCarte.libelle(moi.getNiveauPosition(), moi.getVille(), moi.getPays(),
                partage == null ? null : partage.getLatitude(), partage == null ? null : partage.getLongitude());
    }

    private static String zone(LigneCarte ligne) {
        return ZonesCarte.libelle(ligne.niveau(), ligne.ville(), ligne.pays(), ligne.latitude(), ligne.longitude());
    }

    private PositionMembreReponse versPosition(LigneCarte ligne, LocalDateTime maintenant) {
        return new PositionMembreReponse(ligne.id(), ligne.nom(), ligne.prenom(), ligne.latitude(),
                ligne.longitude(), ligne.niveau(), zone(ligne), serviceActivite.estEnLigne(ligne.derniereActivite()),
                depuis(ligne.datePosition(), maintenant));
    }

    /** Âge de la position, arrondi vers le bas : minutes sous 1 h, heures sous 24 h, jours au-delà. */
    static DureeInactivite depuis(LocalDateTime datePosition, LocalDateTime maintenant) {
        if (datePosition == null) {
            return null;
        }
        Duration ecoule = Duration.between(datePosition, maintenant);
        if (ecoule.isNegative()) {
            ecoule = Duration.ZERO;
        }
        if (ecoule.compareTo(Duration.ofHours(1)) < 0) {
            return new DureeInactivite(ecoule.toMinutes(), UniteInactivite.MINUTES);
        }
        if (ecoule.compareTo(Duration.ofDays(1)) < 0) {
            return new DureeInactivite(ecoule.toHours(), UniteInactivite.HEURES);
        }
        return new DureeInactivite(ecoule.toDays(), UniteInactivite.JOURS);
    }

    private List<com.odc.backend.dto.PersonneReponse> destinataires(PartagePosition partage) {
        if (partage == null || partage.getDestinataires().isEmpty()) {
            return List.of();
        }
        return utilisateurDepot.findAllById(partage.getDestinataires()).stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Utilisateur::getId))
                .map(PersonneConvertisseur::versReponse)
                .toList();
    }

    private PartagePositionReponse versReponse(Utilisateur moi, PartagePosition partage) {
        return new PartagePositionReponse(true, partage.getVisibilite(), destinataires(partage),
                partage.getDateDebut(), partage.getDateFin(), partage.getLatitude(), partage.getLongitude(),
                partage.getPrecisionMetres(), partage.getDatePosition(), moi.getNiveauPosition(), zone(moi, partage));
    }

    private ReglagesPositionReponse versReglages(Utilisateur moi, PartagePosition partage) {
        return new ReglagesPositionReponse(partage != null, moi.getNiveauPosition(),
                partage == null ? null : partage.getVisibilite(), destinataires(partage),
                new ApercuPositionReponse(moi.getNiveauPosition(), zone(moi, partage)));
    }
}
