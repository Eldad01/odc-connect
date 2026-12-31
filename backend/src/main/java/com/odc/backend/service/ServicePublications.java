package com.odc.backend.service;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.CommentaireDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.depot.PublicationDepot.NombreParCategorie;
import com.odc.backend.depot.PublicationEnregistreeDepot;
import com.odc.backend.depot.ReactionPublicationDepot;
import com.odc.backend.depot.ReactionPublicationDepot.NombreParPublication;
import com.odc.backend.convertisseur.PersonneConvertisseur;
import com.odc.backend.dto.AuteurReponse;
import com.odc.backend.dto.CategoriePublicationReponse;
import com.odc.backend.dto.CompteursPublicationsReponse;
import com.odc.backend.dto.ContributionsReponse;
import com.odc.backend.dto.DernierCommentaireReponse;
import com.odc.backend.dto.FichierPublicationReponse;
import com.odc.backend.dto.VideoReponse;
import com.odc.backend.dto.GroupeCourtReponse;
import com.odc.backend.dto.ImagePublicationReponse;
import com.odc.backend.dto.PersonneReponse;
import com.odc.backend.dto.PublicationReponse;
import com.odc.backend.dto.PublicationRequete;
import com.odc.backend.dto.ReactionReponse;
import com.odc.backend.dto.SondageReponse;
import com.odc.backend.entite.CategoriePublication;
import com.odc.backend.entite.Commentaire;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.TypeImage;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Fil de la communauté, étape A (V11) : publications, j'aime, signets,
 * compteurs et contributions.
 * <ul>
 * <li>Visibilité (PublicationDepot.VISIBLE) : sans groupe, tout le monde ; d'un
 * groupe, ses membres ; l'administrateur voit tout. Invisible : 404.</li>
 * <li>Publier : dans un groupe dont on est membre (l'administrateur, dans tout
 * groupe) ; pour toute la communauté et dans une catégorie réservée : administrateur.</li>
 * <li>Supprimer : l'auteur, l'administrateur, ou un modérateur ou formateur du groupe.</li>
 * </ul>
 */
@Service
public class ServicePublications {

    static final String PUBLICATION_INTROUVABLE = "Publication introuvable.";
    static final int LONGUEUR_EXTRAIT = 300;
    /** Longueur de l'extrait du dernier commentaire affiché dans le fil. */
    static final int LONGUEUR_EXTRAIT_COMMENTAIRE = 150;
    static final int LIMITE_CONTRIBUTIONS_MAX = 10;

    /** Rôles de groupe qui peuvent supprimer les publications des autres membres. */
    private static final Set<RoleGroupe> ROLES_MODERATION =
            Set.of(RoleGroupe.MODERATEUR, RoleGroupe.FORMATEUR, RoleGroupe.FORMATEUR_REFERENT);

    private static final Logger journal = LoggerFactory.getLogger(ServicePublications.class);

    private final PublicationDepot publicationDepot;
    private final CategoriePublicationDepot categorieDepot;
    private final ReactionPublicationDepot reactionDepot;
    private final PublicationEnregistreeDepot enregistrementDepot;
    private final GroupeDepot groupeDepot;
    private final MembreGroupeDepot membreGroupeDepot;
    private final ServiceAnnuaire serviceAnnuaire;
    private final StockageImagesPublications stockageImages;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;
    private final CommentaireDepot commentaireDepot;
    private final ServiceMentions serviceMentions;
    private final ServiceSondages serviceSondages;
    private final ServiceJournalAdmin serviceJournal;
    private final StockagePdfPublications stockagePdf;

    /** Image à envoyer : le fichier, son type, sa taille et son ETag (change à chaque nouvelle image). */
    public record ImageTelechargee(Resource fichier, TypeImage type, long taille, String etag) {
    }

    /** PDF d'une publication à télécharger, avec son nom d'origine et son ETag. */
    public record FichierTelecharge(Resource fichier, String nomOrigine, long taille, String etag) {
    }

    public ServicePublications(PublicationDepot publicationDepot, CategoriePublicationDepot categorieDepot,
            ReactionPublicationDepot reactionDepot, PublicationEnregistreeDepot enregistrementDepot,
            GroupeDepot groupeDepot, MembreGroupeDepot membreGroupeDepot, ServiceAnnuaire serviceAnnuaire,
            StockageImagesPublications stockageImages, ApplicationEventPublisher evenements, Clock horloge,
            CommentaireDepot commentaireDepot, ServiceMentions serviceMentions, ServiceSondages serviceSondages,
            ServiceJournalAdmin serviceJournal, StockagePdfPublications stockagePdf) {
        this.stockagePdf = stockagePdf;
        this.serviceJournal = serviceJournal;
        this.publicationDepot = publicationDepot;
        this.categorieDepot = categorieDepot;
        this.reactionDepot = reactionDepot;
        this.enregistrementDepot = enregistrementDepot;
        this.groupeDepot = groupeDepot;
        this.membreGroupeDepot = membreGroupeDepot;
        this.serviceAnnuaire = serviceAnnuaire;
        this.stockageImages = stockageImages;
        this.evenements = evenements;
        this.horloge = horloge;
        this.commentaireDepot = commentaireDepot;
        this.serviceMentions = serviceMentions;
        this.serviceSondages = serviceSondages;
    }

    // ---------------------------------------------------------------- lecture

    /** Fil : sans groupe, mes groupes et toute la communauté ; la plus récente d'abord. */
    @Transactional(readOnly = true)
    public Page<PublicationReponse> fil(Utilisateur moi, Long groupeId, Long categorieId, Pageable pageable) {
        verifierGroupeVisible(moi, groupeId);
        Page<Publication> page = publicationDepot.fil(moi.getId(), estAdmin(moi), groupeId, categorieId,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        List<PublicationReponse> contenu = versReponses(moi, page.getContent(), true);
        return page.map(publication -> contenu.get(page.getContent().indexOf(publication)));
    }

    /** Nombre de publications visibles, au total et par catégorie. */
    @Transactional(readOnly = true)
    public CompteursPublicationsReponse compteurs(Utilisateur moi, Long groupeId) {
        verifierGroupeVisible(moi, groupeId);
        Map<Long, Long> nombres = publicationDepot.compter(moi.getId(), estAdmin(moi), groupeId).stream()
                .collect(Collectors.toMap(NombreParCategorie::getCategorieId, NombreParCategorie::getNombre));
        List<CompteursPublicationsReponse.CompteCategorie> parCategorie = categorieDepot
                .findAllByOrderByOrdreAscIdAsc().stream()
                .map(categorie -> new CompteursPublicationsReponse.CompteCategorie(categorie.getId(),
                        categorie.getLibelle(), nombres.getOrDefault(categorie.getId(), 0L)))
                .toList();
        long total = nombres.values().stream().mapToLong(Long::longValue).sum();
        return new CompteursPublicationsReponse(total, parCategorie);
    }

    @Transactional(readOnly = true)
    public PublicationReponse detail(Utilisateur moi, Long id) {
        return versReponses(moi, List.of(visible(moi, id)), false).get(0);
    }

    /** Mes publications enregistrées que je vois encore. */
    @Transactional(readOnly = true)
    public Page<PublicationReponse> enregistrees(Utilisateur moi, Pageable pageable) {
        Page<Publication> page = publicationDepot.enregistrees(moi.getId(), estAdmin(moi),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        List<PublicationReponse> contenu = versReponses(moi, page.getContent(), true);
        return page.map(publication -> contenu.get(page.getContent().indexOf(publication)));
    }

    /** Contributions d'un membre actif visibles par moi : leur nombre et les dernières. */
    @Transactional(readOnly = true)
    public ContributionsReponse contributions(Utilisateur moi, Long membreId, int limite) {
        if (limite < 1 || limite > LIMITE_CONTRIBUTIONS_MAX) {
            throw new RequeteInvalideException("La limite doit être comprise entre 1 et 10.");
        }
        serviceAnnuaire.membreActif(membreId);
        Page<Publication> page = publicationDepot.contributions(membreId, moi.getId(), estAdmin(moi),
                PageRequest.of(0, limite));
        return new ContributionsReponse(page.getTotalElements(), versReponses(moi, page.getContent(), true));
    }

    /** Image d'une publication visible ; 404 si la publication est invisible ou sans image. */
    @Transactional(readOnly = true)
    public ImageTelechargee image(Utilisateur moi, Long id) {
        Publication publication = visible(moi, id);
        if (!publication.aUneImage()) {
            throw new RessourceIntrouvableException("Cette publication n'a pas d'image.");
        }
        return new ImageTelechargee(stockageImages.charger(publication.getImageEmplacement()),
                publication.getImageType(), publication.getImageTaille(), etagImage(publication));
    }

    /** PDF d'une publication visible ; 404 si la publication est invisible ou sans fichier. */
    @Transactional(readOnly = true)
    public FichierTelecharge fichier(Utilisateur moi, Long id) {
        Publication publication = visible(moi, id);
        if (!publication.aUnFichier()) {
            throw new RessourceIntrouvableException("Cette publication n'a pas de fichier.");
        }
        return new FichierTelecharge(stockagePdf.charger(publication.getFichierEmplacement()),
                publication.getFichierNomOrigine(), publication.getFichierTaille(),
                sansExtension(publication.getFichierEmplacement()));
    }

    /** « Sondage de la semaine » : la publication visible la plus récente dont le sondage est ouvert. */
    @Transactional(readOnly = true)
    public Optional<PublicationReponse> sondageEnCours(Utilisateur moi, Long groupeId) {
        verifierGroupeVisible(moi, groupeId);
        return publicationDepot.sondagesEnCours(moi.getId(), estAdmin(moi), groupeId, maintenant(), Limit.of(1))
                .stream().findFirst().map(publication -> versReponses(moi, List.of(publication), true).get(0));
    }

    // ---------------------------------------------------------------- écriture

    @Transactional
    public PublicationReponse creer(Utilisateur moi, PublicationRequete requete, MultipartFile image) {
        return creer(moi, requete, image, null);
    }

    /** Création avec, en plus, un fichier PDF facultatif (lot 14). */
    @Transactional
    public PublicationReponse creer(Utilisateur moi, PublicationRequete requete, MultipartFile image,
            MultipartFile fichier) {
        Groupe groupe = groupePourPublier(moi, requete.groupeId());
        Publication publication = new Publication(moi, groupe, maintenant());
        appliquer(moi, publication, requete);
        boolean avecImage = image != null && !image.isEmpty();
        boolean avecFichier = fichier != null && !fichier.isEmpty();
        int piecesJointes = (avecImage ? 1 : 0) + (publication.getLien() != null ? 1 : 0)
                + (requete.sondage() != null ? 1 : 0) + (publication.getVideoUrl() != null ? 1 : 0)
                + (avecFichier ? 1 : 0);
        if (piecesJointes > 1) {
            throw new RequeteInvalideException(MESSAGE_UNE_PIECE_JOINTE);
        }
        List<String> options = requete.sondage() == null ? null : serviceSondages.valider(requete.sondage());
        Set<Long> mentions = serviceMentions.valider(moi, publication, requete.mentions());
        if (avecImage) {
            attacher(publication, image);
        }
        if (avecFichier) {
            attacherFichier(publication, fichier);
        }
        publicationDepot.save(publication);
        if (options != null) {
            serviceSondages.creer(publication, requete.sondage(), options);
        }
        serviceMentions.remplacerDansPublication(moi, publication, mentions);
        evenements.publishEvent(new PublicationCreee(publication.getId(), moi.getId(),
                groupe == null ? null : groupe.getId()));
        journal.info("Publication créée : id {} (auteur id {})", publication.getId(), moi.getId());
        return versReponses(moi, List.of(publication), false).get(0);
    }

    /**
     * Modification par l'auteur : titre, texte, catégorie, lien et image (le groupe
     * ne change pas). Une nouvelle image remplace l'ancienne ; retirerImage l'enlève.
     */
    @Transactional
    public PublicationReponse modifier(Utilisateur moi, Long id, PublicationRequete requete, MultipartFile image) {
        return modifier(moi, id, requete, image, null);
    }

    /**
     * Modification avec, en plus (lot 14), la vidéo (remplacée comme le lien) et le
     * fichier PDF : un nouveau fichier remplace l'ancien, retirerFichier l'enlève.
     */
    @Transactional
    public PublicationReponse modifier(Utilisateur moi, Long id, PublicationRequete requete, MultipartFile image,
            MultipartFile fichier) {
        Publication publication = visible(moi, id);
        if (!publication.getAuteur().getId().equals(moi.getId())) {
            throw new AccesRefuseException("Seul l'auteur peut modifier cette publication.");
        }
        appliquer(moi, publication, requete);
        String ancienneImage = publication.getImageEmplacement();
        boolean nouvelleImage = image != null && !image.isEmpty();
        if (nouvelleImage || Boolean.TRUE.equals(requete.retirerImage())) {
            publication.retirerImage();
        }
        String ancienFichier = publication.getFichierEmplacement();
        boolean nouveauFichier = fichier != null && !fichier.isEmpty();
        if (nouveauFichier || Boolean.TRUE.equals(requete.retirerFichier())) {
            publication.retirerFichier();
        }
        boolean sondage = serviceSondages.existe(id);
        int piecesJointes = (publication.getLien() != null ? 1 : 0) + (nouvelleImage || publication.aUneImage() ? 1 : 0)
                + (sondage ? 1 : 0) + (publication.getVideoUrl() != null ? 1 : 0)
                + (nouveauFichier || publication.aUnFichier() ? 1 : 0);
        if (piecesJointes > 1) {
            throw new RequeteInvalideException(MESSAGE_UNE_PIECE_JOINTE);
        }
        if (requete.mentions() != null) {
            serviceMentions.remplacerDansPublication(moi, publication,
                    serviceMentions.valider(moi, publication, requete.mentions()));
        }
        if (nouvelleImage) {
            attacher(publication, image);
        }
        if (nouveauFichier) {
            attacherFichier(publication, fichier);
        }
        if (ancienneImage != null && !ancienneImage.equals(publication.getImageEmplacement())) {
            stockageImages.supprimerApresCommit(ancienneImage);
        }
        if (ancienFichier != null && !ancienFichier.equals(publication.getFichierEmplacement())) {
            stockagePdf.supprimerApresCommit(ancienFichier);
        }
        publication.setDateModification(maintenant());
        journal.info("Publication modifiée : id {}", id);
        return versReponses(moi, List.of(publication), false).get(0);
    }

    /** Suppression par l'auteur, l'administrateur, ou un modérateur ou formateur du groupe. */
    @Transactional
    public void supprimer(Utilisateur moi, Long id) {
        Publication publication = visible(moi, id);
        RoleGroupe monRole = publication.getGroupe() == null ? null
                : membreGroupeDepot.findById(new MembreGroupeId(publication.getGroupe().getId(), moi.getId()))
                        .map(MembreGroupe::getRole).orElse(null);
        if (!peutSupprimer(moi, publication, monRole)) {
            throw new AccesRefuseException("Vous ne pouvez pas supprimer cette publication.");
        }
        String image = publication.getImageEmplacement();
        String fichier = publication.getFichierEmplacement();
        Long auteurId = publication.getAuteur().getId();
        publicationDepot.supprimerAvecDependances(id);
        stockageImages.supprimerApresCommit(image);
        stockagePdf.supprimerApresCommit(fichier);
        journal.info("Publication supprimée : id {} (par l'utilisateur id {})", id, moi.getId());
        if (!auteurId.equals(moi.getId())) { // seulement le contenu d'un autre (rien si ce n'est pas un admin)
            serviceJournal.tracer(ActionAdmin.PUBLICATION_SUPPRIMEE, TypeCibleJournal.PUBLICATION, id);
        }
    }

    /** « J'aime » ; répété, il ne crée pas de doublon. */
    @Transactional
    public ReactionReponse aimer(Utilisateur moi, Long id) {
        visible(moi, id);
        reactionDepot.ajouter(id, moi.getId());
        return new ReactionReponse(true, reactionDepot.countByIdPublicationId(id));
    }

    @Transactional
    public ReactionReponse nePlusAimer(Utilisateur moi, Long id) {
        visible(moi, id);
        reactionDepot.retirer(id, moi.getId());
        return new ReactionReponse(false, reactionDepot.countByIdPublicationId(id));
    }

    /** Signet ; répété, il ne crée pas de doublon. */
    @Transactional
    public void enregistrer(Utilisateur moi, Long id) {
        visible(moi, id);
        enregistrementDepot.ajouter(id, moi.getId());
    }

    @Transactional
    public void retirerEnregistrement(Utilisateur moi, Long id) {
        visible(moi, id);
        enregistrementDepot.retirer(id, moi.getId());
    }

    // ---------------------------------------------------------------- règles

    private static final String MESSAGE_UNE_PIECE_JOINTE =
            "Une publication a une seule pièce jointe : une image, un lien, un sondage, une vidéo ou un fichier.";

    /**
     * Groupe où publier : sans groupe, administrateur seulement (403) ; un groupe
     * dont je ne suis pas membre m'est invisible (404), sauf pour l'administrateur.
     */
    private Groupe groupePourPublier(Utilisateur moi, Long groupeId) {
        if (groupeId == null) {
            if (!estAdmin(moi)) {
                throw new AccesRefuseException("Seul un administrateur peut publier pour toute la communauté.");
            }
            return null;
        }
        Groupe groupe = groupeDepot.findById(groupeId)
                .orElseThrow(() -> new RessourceIntrouvableException("Groupe introuvable."));
        if (!estAdmin(moi) && !membreGroupeDepot.existsById(new MembreGroupeId(groupeId, moi.getId()))) {
            throw new RessourceIntrouvableException("Groupe introuvable.");
        }
        return groupe;
    }

    private void appliquer(Utilisateur moi, Publication publication, PublicationRequete requete) {
        CategoriePublication categorie = categorieDepot.findById(requete.categorieId())
                .orElseThrow(() -> new RessourceIntrouvableException("Catégorie introuvable."));
        if (categorie.isReserveeAdmin() && !estAdmin(moi)) {
            throw new AccesRefuseException("La catégorie « " + categorie.getLibelle()
                    + " » est réservée aux administrateurs.");
        }
        String lien = texte(requete.lien());
        if (lien != null && !estUnLienHttps(lien)) {
            throw new RequeteInvalideException("Le lien doit être une adresse https valide.");
        }
        String video = texte(requete.videoUrl());
        if (video != null && !estUnLienHttps(video)) {
            throw new RequeteInvalideException("Le lien de la vidéo doit être une adresse https valide.");
        }
        if (video == null && requete.videoDureeMinutes() != null) {
            throw new RequeteInvalideException("La durée de la vidéo demande un lien de vidéo.");
        }
        publication.setCategorie(categorie);
        publication.setTitre(texte(requete.titre()));
        publication.setTexte(requete.texte().trim());
        publication.setLien(lien);
        publication.definirVideo(video, requete.videoDureeMinutes());
    }

    private void attacherFichier(Publication publication, MultipartFile fichier) {
        StockagePdfPublications.PdfStocke stocke = stockagePdf.stocker(fichier);
        publication.attacherFichier(stocke.nomOrigine(), stocke.taille(), stocke.emplacement());
    }

    private void attacher(Publication publication, MultipartFile image) {
        StockageImagesPublications.ImageStockee stockee = stockageImages.stocker(image);
        publication.attacherImage(stockee.nomOrigine(), stockee.type(), stockee.taille(), stockee.emplacement());
    }

    /** Règle de suppression, partagée avec les commentaires : auteur, administrateur, modérateur ou formateur. */
    static boolean peutModerer(Utilisateur moi, Long auteurId, RoleGroupe monRole) {
        return estAdmin(moi) || auteurId.equals(moi.getId())
                || (monRole != null && ROLES_MODERATION.contains(monRole));
    }

    private static boolean peutSupprimer(Utilisateur moi, Publication publication, RoleGroupe monRole) {
        return estAdmin(moi) || publication.getAuteur().getId().equals(moi.getId())
                || (monRole != null && ROLES_MODERATION.contains(monRole));
    }

    /** Une publication visible par moi ; 404 sinon (utilisé aussi par les commentaires). */
    Publication visible(Utilisateur moi, Long id) {
        return publicationDepot.trouverVisible(id, moi.getId(), estAdmin(moi))
                .orElseThrow(() -> new RessourceIntrouvableException(PUBLICATION_INTROUVABLE));
    }

    /** Filtre par groupe : il doit exister et être le mien (ou je suis administrateur) ; 404 sinon. */
    private void verifierGroupeVisible(Utilisateur moi, Long groupeId) {
        if (groupeId == null) {
            return;
        }
        boolean accessible = estAdmin(moi) ? groupeDepot.existsById(groupeId)
                : membreGroupeDepot.existsById(new MembreGroupeId(groupeId, moi.getId()));
        if (!accessible) {
            throw new RessourceIntrouvableException("Groupe introuvable.");
        }
    }

    // ---------------------------------------------------------------- réponses

    /**
     * Réponses d'une liste de publications : compteurs, mes j'aime et signets,
     * rôles des auteurs et les miens dans les groupes, en quelques requêtes groupées.
     */
    private List<PublicationReponse> versReponses(Utilisateur moi, List<Publication> publications, boolean extrait) {
        if (publications.isEmpty()) {
            return List.of();
        }
        List<Long> ids = publications.stream().map(Publication::getId).toList();
        Map<Long, Long> jaime = reactionDepot.compter(ids).stream()
                .collect(Collectors.toMap(NombreParPublication::getPublicationId, NombreParPublication::getNombre));
        Set<Long> mesJaime = new HashSet<>(reactionDepot.mesReactions(moi.getId(), ids));
        Set<Long> mesSignets = new HashSet<>(enregistrementDepot.mesEnregistrements(moi.getId(), ids));
        Map<Long, Long> commentaires = commentaireDepot.compterParPublication(ids).stream()
                .collect(Collectors.toMap(CommentaireDepot.NombreParCle::getCle, CommentaireDepot.NombreParCle::getNombre));
        Map<Long, List<PersonneReponse>> mentions = serviceMentions.dansPublications(ids);
        Map<Long, DernierCommentaireReponse> derniersCommentaires = derniersCommentaires(ids);
        Map<Long, SondageReponse> sondages = serviceSondages.reponses(moi, publications);
        Set<Long> groupeIds = publications.stream().filter(p -> p.getGroupe() != null)
                .map(p -> p.getGroupe().getId()).collect(Collectors.toSet());
        Set<Long> personnes = publications.stream().map(p -> p.getAuteur().getId()).collect(Collectors.toSet());
        personnes.add(moi.getId());
        Map<MembreGroupeId, RoleGroupe> roles = groupeIds.isEmpty() ? Map.of()
                : membreGroupeDepot.adhesionsDe(groupeIds, personnes).stream()
                        .collect(Collectors.toMap(MembreGroupe::getId, MembreGroupe::getRole));
        return publications.stream().map(publication -> {
            Long groupeId = publication.getGroupe() == null ? null : publication.getGroupe().getId();
            Utilisateur auteur = publication.getAuteur();
            RoleGroupe roleAuteur = groupeId == null ? null : roles.get(new MembreGroupeId(groupeId, auteur.getId()));
            RoleGroupe monRole = groupeId == null ? null : roles.get(new MembreGroupeId(groupeId, moi.getId()));
            String texte = publication.getTexte();
            boolean tronque = extrait && texte.length() > LONGUEUR_EXTRAIT;
            CategoriePublication categorie = publication.getCategorie();
            return new PublicationReponse(publication.getId(),
                    new AuteurReponse(auteur.getId(), auteur.getNom(), auteur.getPrenom(), auteur.getRole(),
                            roleAuteur),
                    new CategoriePublicationReponse(categorie.getId(), categorie.getLibelle(), categorie.getOrdre(),
                            categorie.isReserveeAdmin()),
                    groupeId == null ? null : new GroupeCourtReponse(groupeId, publication.getGroupe().getIntitule()),
                    publication.getTitre(), tronque ? texte.substring(0, LONGUEUR_EXTRAIT).strip() : texte, tronque,
                    publication.getLien(),
                    publication.aUneImage()
                            ? new ImagePublicationReponse("/publications/" + publication.getId() + "/image",
                                    publication.getImageType())
                            : null,
                    jaime.getOrDefault(publication.getId(), 0L), commentaires.getOrDefault(publication.getId(), 0L),
                    mesJaime.contains(publication.getId()),
                    mesSignets.contains(publication.getId()), auteur.getId().equals(moi.getId()),
                    peutSupprimer(moi, publication, monRole), publication.getDateCreation(),
                    publication.getDateModification(), sondages.get(publication.getId()),
                    mentions.getOrDefault(publication.getId(), List.of()),
                    derniersCommentaires.get(publication.getId()),
                    publication.getVideoUrl() == null ? null
                            : new VideoReponse(publication.getVideoUrl(), publication.getVideoDureeMinutes()),
                    publication.aUnFichier()
                            ? new FichierPublicationReponse("/publications/" + publication.getId() + "/fichier",
                                    publication.getFichierNomOrigine(), publication.getFichierTaille())
                            : null);
        }).toList();
    }

    /** Dernier commentaire de chaque publication, en deux requêtes pour toute la page. */
    private Map<Long, DernierCommentaireReponse> derniersCommentaires(List<Long> publicationIds) {
        List<Long> ids = commentaireDepot.derniersParPublication(publicationIds);
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, DernierCommentaireReponse> resultat = new HashMap<>();
        for (Commentaire commentaire : commentaireDepot.avecAuteur(ids)) {
            String texte = commentaire.getTexte();
            String extrait = texte.length() <= LONGUEUR_EXTRAIT_COMMENTAIRE ? texte
                    : texte.substring(0, LONGUEUR_EXTRAIT_COMMENTAIRE - 1).strip() + "…";
            resultat.put(commentaire.getPublication().getId(), new DernierCommentaireReponse(commentaire.getId(),
                    PersonneConvertisseur.versReponse(commentaire.getAuteur()), extrait,
                    commentaire.getDateCreation()));
        }
        return resultat;
    }

    /** ETag de l'image : son nom aléatoire sur le disque, qui change à chaque nouvelle image. */
    static String etagImage(Publication publication) {
        return sansExtension(publication.getImageEmplacement());
    }

    /** ETag d'un fichier : son nom aléatoire sur le disque, sans extension (il change à chaque nouveau fichier). */
    static String sansExtension(String emplacement) {
        int point = emplacement.lastIndexOf('.');
        return point > 0 ? emplacement.substring(0, point) : emplacement;
    }

    private static boolean estAdmin(Utilisateur utilisateur) {
        return utilisateur.getRole() == Role.ADMIN;
    }

    private static boolean estUnLienHttps(String valeur) {
        try {
            URI lien = URI.create(valeur);
            return "https".equalsIgnoreCase(lien.getScheme()) && lien.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String texte(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }

    private LocalDateTime maintenant() {
        return LocalDateTime.now(horloge);
    }
}
