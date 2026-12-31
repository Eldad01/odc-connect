package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.convertisseur.GroupeConvertisseur.MediasGroupe;
import com.odc.backend.convertisseur.PersonneConvertisseur;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.PhotoGroupeDepot;
import com.odc.backend.dto.ImageGroupeReponse;
import com.odc.backend.dto.PhotoGroupeReponse;
import com.odc.backend.dto.VideoGroupeReponse;
import com.odc.backend.dto.VideoGroupeRequete;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.PhotoGroupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeImage;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Médias d'un groupe (lot 14, V19) : bannière, vidéo de présentation et galerie de photos.
 * <ul>
 * <li>Voir : les membres du groupe et l'administrateur ; 404 pour les autres
 * (on ne révèle pas que le groupe existe).</li>
 * <li>Gérer : l'administrateur et les FORMATEUR ou FORMATEUR_REFERENT du groupe ;
 * 403 pour un autre membre.</li>
 * <li>Images : JPG, PNG ou WebP de 5 Mo au plus, contrôlées sur leur contenu ; 30
 * photos au plus par groupe (vérifié sur le groupe verrouillé).</li>
 * <li>Un fichier remplacé ou supprimé est effacé du disque après la validation.</li>
 * </ul>
 */
@Service
public class ServiceMediasGroupes {

    public static final int PHOTOS_MAX = 30;

    static final Set<RoleGroupe> ROLES_GESTION = Set.of(RoleGroupe.FORMATEUR, RoleGroupe.FORMATEUR_REFERENT);

    private static final String GROUPE_INTROUVABLE = "Groupe introuvable.";
    private static final String PHOTO_INTROUVABLE = "Photo introuvable.";
    private static final Logger journal = LoggerFactory.getLogger(ServiceMediasGroupes.class);

    /** Image à renvoyer, avec son ETag (son nom aléatoire sur le disque, sans extension). */
    public record ImageTelechargee(Resource fichier, TypeImage type, long taille, String etag) {
    }

    private final GroupeDepot groupeDepot;
    private final MembreGroupeDepot membreDepot;
    private final PhotoGroupeDepot photoDepot;
    private final StockageMediasGroupes stockage;
    private final Clock horloge;

    public ServiceMediasGroupes(GroupeDepot groupeDepot, MembreGroupeDepot membreDepot, PhotoGroupeDepot photoDepot,
            StockageMediasGroupes stockage, Clock horloge) {
        this.groupeDepot = groupeDepot;
        this.membreDepot = membreDepot;
        this.photoDepot = photoDepot;
        this.stockage = stockage;
        this.horloge = horloge;
    }

    // ---------------------------------------------------------------- détail du groupe

    /** Bannière, vidéo, nombre de photos et de ressources, pour GET /groupes/{id}. */
    @Transactional(readOnly = true)
    public MediasGroupe infos(Groupe groupe) {
        return new MediasGroupe(banniere(groupe), video(groupe), photoDepot.countByGroupeId(groupe.getId()),
                groupeDepot.nombreRessources(groupe.getId()));
    }

    // ---------------------------------------------------------------- bannière

    @Transactional(readOnly = true)
    public ImageTelechargee banniere(Utilisateur moi, Long groupeId) {
        Groupe groupe = verifierLecture(moi, groupeId);
        if (groupe.getBanniereEmplacement() == null) {
            throw new RessourceIntrouvableException("Ce groupe n'a pas de bannière.");
        }
        return new ImageTelechargee(stockage.charger(groupe.getBanniereEmplacement()), groupe.getBanniereType(),
                groupe.getBanniereTaille(), ServicePublications.sansExtension(groupe.getBanniereEmplacement()));
    }

    /** Nouvelle bannière ; l'ancienne est effacée du disque après la validation. */
    @Transactional
    public ImageGroupeReponse changerBanniere(Utilisateur moi, Long groupeId, MultipartFile image) {
        Groupe groupe = verifierGestion(moi, groupeId);
        StockageMediasGroupes.ImageStockee stockee = stockage.stocker(image);
        String ancienne = groupe.getBanniereEmplacement();
        groupe.attacherBanniere(stockee.nomOrigine(), stockee.type(), stockee.taille(), stockee.emplacement());
        stockage.supprimerApresCommit(ancienne);
        journal.info("Bannière du groupe {} changée (par l'utilisateur id {})", groupeId, moi.getId());
        return banniere(groupe);
    }

    @Transactional
    public void retirerBanniere(Utilisateur moi, Long groupeId) {
        Groupe groupe = verifierGestion(moi, groupeId);
        String ancienne = groupe.getBanniereEmplacement();
        groupe.retirerBanniere();
        stockage.supprimerApresCommit(ancienne);
    }

    // ---------------------------------------------------------------- vidéo

    /**
     * Vidéo de présentation : lien https, durée facultative, auteur facultatif qui
     * doit être un membre du groupe au compte actif (400 sinon).
     */
    @Transactional
    public VideoGroupeReponse definirVideo(Utilisateur moi, Long groupeId, VideoGroupeRequete requete) {
        Groupe groupe = verifierGestion(moi, groupeId);
        String url = requete.url().trim();
        if (!estUnLienHttps(url)) {
            throw new RequeteInvalideException("Le lien de la vidéo doit être une adresse https valide.");
        }
        Utilisateur auteur = null;
        if (requete.auteurId() != null) {
            auteur = membreDepot.findById(new MembreGroupeId(groupeId, requete.auteurId()))
                    .map(MembreGroupe::getUtilisateur)
                    .filter(utilisateur -> utilisateur.getStatut() == StatutCompte.ACTIF)
                    .orElseThrow(() -> new RequeteInvalideException("L'auteur de la vidéo doit être membre du groupe."));
        }
        groupe.definirVideo(url, requete.dureeMinutes(), auteur);
        return video(groupe);
    }

    @Transactional
    public void retirerVideo(Utilisateur moi, Long groupeId) {
        verifierGestion(moi, groupeId).definirVideo(null, null, null);
    }

    // ---------------------------------------------------------------- galerie

    /** Photos de la galerie, la plus récente d'abord (30 au plus). */
    @Transactional(readOnly = true)
    public List<PhotoGroupeReponse> photos(Utilisateur moi, Long groupeId) {
        verifierLecture(moi, groupeId);
        return photoDepot.duGroupe(groupeId).stream().map(ServiceMediasGroupes::versReponse).toList();
    }

    /** Ajoute une photo ; 409 si la galerie a déjà 30 photos (compté sur le groupe verrouillé). */
    @Transactional
    public PhotoGroupeReponse ajouterPhoto(Utilisateur moi, Long groupeId, MultipartFile image, String legende) {
        Groupe groupe = verifierGestion(moi, groupeId);
        String texte = legende(legende);
        if (photoDepot.countByGroupeId(groupeId) >= PHOTOS_MAX) {
            throw new ConflitException("La galerie a déjà " + PHOTOS_MAX
                    + " photos : supprimez-en une avant d'en ajouter une autre.");
        }
        StockageMediasGroupes.ImageStockee stockee = stockage.stocker(image);
        PhotoGroupe photo = photoDepot.save(new PhotoGroupe(groupe, texte, stockee.nomOrigine(), stockee.type(),
                stockee.taille(), stockee.emplacement(), moi, LocalDateTime.now(horloge)));
        return versReponse(photo);
    }

    @Transactional
    public PhotoGroupeReponse modifierLegende(Utilisateur moi, Long groupeId, Long photoId, String legende) {
        verifierGestion(moi, groupeId);
        PhotoGroupe photo = photoDuGroupe(groupeId, photoId);
        photo.setLegende(legende(legende));
        return versReponse(photo);
    }

    /** Supprime une photo ; son fichier est effacé du disque après la validation. */
    @Transactional
    public void supprimerPhoto(Utilisateur moi, Long groupeId, Long photoId) {
        verifierGestion(moi, groupeId);
        PhotoGroupe photo = photoDuGroupe(groupeId, photoId);
        String emplacement = photo.getEmplacement();
        photoDepot.delete(photo);
        stockage.supprimerApresCommit(emplacement);
    }

    @Transactional(readOnly = true)
    public ImageTelechargee photo(Utilisateur moi, Long groupeId, Long photoId) {
        verifierLecture(moi, groupeId);
        PhotoGroupe photo = photoDuGroupe(groupeId, photoId);
        return new ImageTelechargee(stockage.charger(photo.getEmplacement()), photo.getType(), photo.getTaille(),
                ServicePublications.sansExtension(photo.getEmplacement()));
    }

    // ---------------------------------------------------------------- suppression du groupe

    /**
     * Appelée par la suppression d'un groupe, dans sa transaction : la bannière et
     * les photos seront effacées du disque après la validation (les lignes des
     * photos partent avec le groupe, ON DELETE CASCADE). Rien n'est effacé si la
     * suppression est annulée.
     */
    public void effacerFichiersApresSuppression(Groupe groupe) {
        List<String> emplacements = new ArrayList<>(photoDepot.emplacements(groupe.getId()));
        if (groupe.getBanniereEmplacement() != null) {
            emplacements.add(groupe.getBanniereEmplacement());
        }
        emplacements.forEach(stockage::supprimerApresCommit);
    }

    // ---------------------------------------------------------------- règles

    /** Le groupe, si je suis membre ou administrateur ; 404 sinon. */
    private Groupe verifierLecture(Utilisateur moi, Long groupeId) {
        Groupe groupe = groupeDepot.findById(groupeId)
                .orElseThrow(() -> new RessourceIntrouvableException(GROUPE_INTROUVABLE));
        if (moi.getRole() != Role.ADMIN && !membreDepot.existsById(new MembreGroupeId(groupeId, moi.getId()))) {
            throw new RessourceIntrouvableException(GROUPE_INTROUVABLE);
        }
        return groupe;
    }

    /**
     * Le groupe, verrouillé jusqu'à la fin de la transaction, si je peux gérer ses
     * médias (administrateur ou formateur du groupe) ; 404 si je ne le vois pas, 403 sinon.
     */
    private Groupe verifierGestion(Utilisateur moi, Long groupeId) {
        verifierLecture(moi, groupeId);
        if (moi.getRole() != Role.ADMIN) {
            RoleGroupe role = membreDepot.findById(new MembreGroupeId(groupeId, moi.getId()))
                    .map(MembreGroupe::getRole).orElse(null);
            if (!ROLES_GESTION.contains(role)) {
                throw new AccesRefuseException(
                        "Seuls l'administrateur et les formateurs du groupe gèrent ses médias.");
            }
        }
        return groupeDepot.trouverPourMiseAJour(groupeId)
                .orElseThrow(() -> new RessourceIntrouvableException(GROUPE_INTROUVABLE));
    }

    private PhotoGroupe photoDuGroupe(Long groupeId, Long photoId) {
        return photoDepot.findById(photoId)
                .filter(photo -> photo.getGroupe().getId().equals(groupeId))
                .orElseThrow(() -> new RessourceIntrouvableException(PHOTO_INTROUVABLE));
    }

    private static ImageGroupeReponse banniere(Groupe groupe) {
        if (groupe.getBanniereEmplacement() == null) {
            return null;
        }
        return new ImageGroupeReponse("/groupes/" + groupe.getId() + "/banniere?v="
                + ServicePublications.sansExtension(groupe.getBanniereEmplacement()), groupe.getBanniereType());
    }

    /** La vidéo du groupe ; l'auteur n'est affiché que s'il est encore membre du groupe. */
    private VideoGroupeReponse video(Groupe groupe) {
        if (groupe.getVideoUrl() == null) {
            return null;
        }
        Utilisateur auteur = groupe.getVideoAuteur();
        RoleGroupe role = auteur == null ? null
                : membreDepot.findById(new MembreGroupeId(groupe.getId(), auteur.getId()))
                        .map(MembreGroupe::getRole).orElse(null);
        return new VideoGroupeReponse(groupe.getVideoUrl(), groupe.getVideoDureeMinutes(),
                role == null ? null : PersonneConvertisseur.versReponse(auteur), role);
    }

    private static PhotoGroupeReponse versReponse(PhotoGroupe photo) {
        return new PhotoGroupeReponse(photo.getId(),
                "/groupes/" + photo.getGroupe().getId() + "/photos/" + photo.getId() + "/image", photo.getType(),
                photo.getLegende(), photo.getDateAjout(),
                photo.getAjouteePar() == null ? null : PersonneConvertisseur.versReponse(photo.getAjouteePar()));
    }

    /** Légende sans espaces autour ; vide devient null ; 150 caractères au plus. */
    private static String legende(String legende) {
        if (legende == null || legende.isBlank()) {
            return null;
        }
        String texte = legende.strip();
        if (texte.length() > 150) {
            throw new RequeteInvalideException("La légende ne doit pas dépasser 150 caractères.");
        }
        return texte;
    }

    private static boolean estUnLienHttps(String valeur) {
        try {
            java.net.URI uri = new java.net.URI(valeur);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isBlank();
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }
}
