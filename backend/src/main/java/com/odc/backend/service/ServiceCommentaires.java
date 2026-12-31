package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.CommentaireDepot;
import com.odc.backend.depot.CommentaireDepot.NombreParCle;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.ReactionCommentaireDepot;
import com.odc.backend.dto.AuteurReponse;
import com.odc.backend.dto.CommentaireReponse;
import com.odc.backend.dto.CommentaireRequete;
import com.odc.backend.dto.PersonneReponse;
import com.odc.backend.dto.ReactionReponse;
import com.odc.backend.entite.Commentaire;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.TriCommentaires;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Commentaires des publications (V12) : un seul niveau de réponses, j'aime,
 * mentions et suppression. Tout compte qui voit la publication peut commenter.
 * Supprimer : l'auteur, l'administrateur, ou un modérateur ou formateur du groupe.
 * Un commentaire principal qui a des réponses garde sa place, marqué supprimé.
 */
@Service
public class ServiceCommentaires {

    static final String COMMENTAIRE_INTROUVABLE = "Commentaire introuvable.";
    static final int REPONSES_INCLUSES = 3;

    private static final Logger journal = LoggerFactory.getLogger(ServiceCommentaires.class);

    private final CommentaireDepot commentaireDepot;
    private final ReactionCommentaireDepot reactionDepot;
    private final MembreGroupeDepot membreGroupeDepot;
    private final ServicePublications servicePublications;
    private final ServiceMentions serviceMentions;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceCommentaires(CommentaireDepot commentaireDepot, ReactionCommentaireDepot reactionDepot,
            MembreGroupeDepot membreGroupeDepot, ServicePublications servicePublications,
            ServiceMentions serviceMentions, ApplicationEventPublisher evenements, Clock horloge,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.commentaireDepot = commentaireDepot;
        this.reactionDepot = reactionDepot;
        this.membreGroupeDepot = membreGroupeDepot;
        this.servicePublications = servicePublications;
        this.serviceMentions = serviceMentions;
        this.evenements = evenements;
        this.horloge = horloge;
    }

    /** Commentaires principaux, le plus récent d'abord, chacun avec ses 3 réponses les plus récentes. */
    @Transactional(readOnly = true)
    public Page<CommentaireReponse> lister(Utilisateur moi, Long publicationId, Pageable pageable) {
        return lister(moi, publicationId, TriCommentaires.RECENTS, pageable);
    }

    /** Même liste avec le tri (lot 14) : RECENTS (par défaut), ANCIENS ou POPULAIRES. */
    @Transactional(readOnly = true)
    public Page<CommentaireReponse> lister(Utilisateur moi, Long publicationId, TriCommentaires tri,
            Pageable pageable) {
        Publication publication = servicePublications.visible(moi, publicationId);
        PageRequest demande = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        Page<Commentaire> page = switch (tri == null ? TriCommentaires.RECENTS : tri) {
            case ANCIENS -> commentaireDepot.principauxAnciens(publicationId, demande);
            case POPULAIRES -> commentaireDepot.principauxPopulaires(publicationId, demande);
            case RECENTS -> commentaireDepot.principaux(publicationId, demande);
        };
        List<Long> ids = page.getContent().stream().map(Commentaire::getId).toList();
        List<Commentaire> reponses = ids.isEmpty() ? List.of()
                : commentaireDepot.avecAuteur(commentaireDepot.dernieresReponses(ids));
        Map<Long, List<Commentaire>> reponsesParParent = reponses.stream()
                .collect(Collectors.groupingBy(c -> c.getParent().getId()));
        Map<Long, Long> nombreReponses = ids.isEmpty() ? Map.of()
                : commentaireDepot.compterReponses(ids).stream()
                        .collect(Collectors.toMap(NombreParCle::getCle, NombreParCle::getNombre));
        List<Commentaire> tous = new ArrayList<>(page.getContent());
        tous.addAll(reponses);
        Contexte contexte = contexte(moi, publication, tous);
        return page.map(commentaire -> versReponse(contexte, commentaire,
                nombreReponses.getOrDefault(commentaire.getId(), 0L),
                reponsesParParent.getOrDefault(commentaire.getId(), List.of()).stream()
                        .map(reponse -> versReponse(contexte, reponse, 0, List.of())).toList()));
    }

    /** Toutes les réponses d'un commentaire principal, paginées, la plus récente d'abord. */
    @Transactional(readOnly = true)
    public Page<CommentaireReponse> reponses(Utilisateur moi, Long commentaireId, Pageable pageable) {
        Commentaire commentaire = trouver(commentaireId);
        Publication publication = servicePublications.visible(moi, commentaire.getPublication().getId());
        Page<Commentaire> page = commentaireDepot.reponses(commentaireId,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        Contexte contexte = contexte(moi, publication, page.getContent());
        return page.map(reponse -> versReponse(contexte, reponse, 0, List.of()));
    }

    /**
     * Ajoute un commentaire. Une réponse à une réponse est rangée sous le
     * commentaire principal ; 409 si le commentaire principal a été supprimé.
     */
    @Transactional
    public CommentaireReponse ajouter(Utilisateur moi, Long publicationId, CommentaireRequete requete) {
        Publication publication = servicePublications.visible(moi, publicationId);
        Commentaire parent = null;
        if (requete.parentId() != null) {
            parent = commentaireDepot.trouver(requete.parentId())
                    .filter(c -> c.getPublication().getId().equals(publicationId))
                    .orElseThrow(() -> new RessourceIntrouvableException(COMMENTAIRE_INTROUVABLE));
            if (parent.getParent() != null) {
                parent = parent.getParent();
            }
            if (parent.estSupprime()) {
                throw new ConflitException("Ce commentaire a été supprimé : on ne peut plus y répondre.");
            }
        }
        Set<Long> mentions = serviceMentions.valider(moi, publication, requete.mentions());
        Commentaire commentaire = commentaireDepot.saveAndFlush(new Commentaire(publication, moi, parent,
                requete.texte().trim(), LocalDateTime.now(horloge)));
        serviceMentions.ajouterDansCommentaire(moi, publicationId, commentaire.getId(), mentions);
        evenements.publishEvent(new CommentaireAjoute(commentaire.getId(), publicationId, moi.getId(),
                parent == null ? null : parent.getId()));
        journal.info("Commentaire ajouté : id {} (publication {})", commentaire.getId(), publicationId);
        return versReponse(contexte(moi, publication, List.of(commentaire)), commentaire, 0, List.of());
    }

    /**
     * Suppression. Un commentaire principal qui a des réponses est marqué supprimé ;
     * sinon il est effacé. Si la dernière réponse d'un commentaire marqué supprimé
     * disparaît, il est effacé aussi.
     */
    @Transactional
    public void supprimer(Utilisateur moi, Long id) {
        Commentaire commentaire = trouver(id);
        Publication publication = servicePublications.visible(moi, commentaire.getPublication().getId());
        if (commentaire.estSupprime()) {
            return;
        }
        if (!ServicePublications.peutModerer(moi, commentaire.getAuteur().getId(), monRole(moi, publication))) {
            throw new AccesRefuseException("Vous ne pouvez pas supprimer ce commentaire.");
        }
        Commentaire parent = commentaire.getParent();
        if (parent == null && commentaireDepot.countByParentId(id) > 0) {
            commentaire.marquerSupprime(LocalDateTime.now(horloge));
        } else {
            commentaireDepot.delete(commentaire);
            commentaireDepot.flush();
            if (parent != null && parent.estSupprime() && commentaireDepot.countByParentId(parent.getId()) == 0) {
                commentaireDepot.delete(parent);
            }
        }
        journal.info("Commentaire supprimé : id {} (par l'utilisateur id {})", id, moi.getId());
        if (!commentaire.getAuteur().getId().equals(moi.getId())) { // seulement le contenu d'un autre
            serviceJournal.tracer(ActionAdmin.COMMENTAIRE_SUPPRIME, TypeCibleJournal.COMMENTAIRE, id);
        }
    }

    @Transactional
    public ReactionReponse aimer(Utilisateur moi, Long id) {
        Commentaire commentaire = disponible(moi, id);
        reactionDepot.ajouter(commentaire.getId(), moi.getId());
        return new ReactionReponse(true, reactionDepot.countByIdCommentaireId(id));
    }

    @Transactional
    public ReactionReponse nePlusAimer(Utilisateur moi, Long id) {
        Commentaire commentaire = disponible(moi, id);
        reactionDepot.retirer(commentaire.getId(), moi.getId());
        return new ReactionReponse(false, reactionDepot.countByIdCommentaireId(id));
    }

    // ---------------------------------------------------------------- outils

    /** Un commentaire non supprimé d'une publication que je vois ; 404 sinon. */
    private Commentaire disponible(Utilisateur moi, Long id) {
        Commentaire commentaire = trouver(id);
        servicePublications.visible(moi, commentaire.getPublication().getId());
        if (commentaire.estSupprime()) {
            throw new RessourceIntrouvableException(COMMENTAIRE_INTROUVABLE);
        }
        return commentaire;
    }

    private Commentaire trouver(Long id) {
        return commentaireDepot.trouver(id)
                .orElseThrow(() -> new RessourceIntrouvableException(COMMENTAIRE_INTROUVABLE));
    }

    private RoleGroupe monRole(Utilisateur moi, Publication publication) {
        return publication.getGroupe() == null ? null
                : membreGroupeDepot.findById(new MembreGroupeId(publication.getGroupe().getId(), moi.getId()))
                        .map(MembreGroupe::getRole).orElse(null);
    }

    /** Ce qui sert à construire les réponses d'une liste, lu en quelques requêtes groupées. */
    private record Contexte(Utilisateur moi, RoleGroupe monRole, Map<Long, RoleGroupe> rolesAuteurs,
            Map<Long, Long> jaime, Set<Long> mesJaime, Map<Long, List<PersonneReponse>> mentions) {
    }

    private Contexte contexte(Utilisateur moi, Publication publication, List<Commentaire> commentaires) {
        List<Long> ids = commentaires.stream().map(Commentaire::getId).toList();
        Set<Long> personnes = commentaires.stream().map(c -> c.getAuteur().getId()).collect(Collectors.toSet());
        personnes.add(moi.getId());
        Map<Long, RoleGroupe> roles = publication.getGroupe() == null ? Map.of()
                : membreGroupeDepot.adhesionsDe(Set.of(publication.getGroupe().getId()), personnes).stream()
                        .collect(Collectors.toMap(m -> m.getId().getUtilisateurId(), MembreGroupe::getRole));
        if (ids.isEmpty()) {
            return new Contexte(moi, roles.get(moi.getId()), roles, Map.of(), Set.of(), Map.of());
        }
        Map<Long, Long> jaime = reactionDepot.compter(ids).stream()
                .collect(Collectors.toMap(NombreParCle::getCle, NombreParCle::getNombre));
        Set<Long> mesJaime = new HashSet<>(reactionDepot.mesReactions(moi.getId(), ids));
        return new Contexte(moi, roles.get(moi.getId()), roles, jaime, mesJaime, serviceMentions.dansCommentaires(ids));
    }

    private static CommentaireReponse versReponse(Contexte contexte, Commentaire commentaire, long nombreReponses,
            List<CommentaireReponse> reponses) {
        Utilisateur auteur = commentaire.getAuteur();
        boolean supprime = commentaire.estSupprime();
        return new CommentaireReponse(commentaire.getId(), commentaire.getPublication().getId(),
                commentaire.getParent() == null ? null : commentaire.getParent().getId(),
                new AuteurReponse(auteur.getId(), auteur.getNom(), auteur.getPrenom(), auteur.getRole(),
                        contexte.rolesAuteurs().get(auteur.getId())),
                supprime ? null : commentaire.getTexte(), supprime,
                supprime ? List.of() : contexte.mentions().getOrDefault(commentaire.getId(), List.of()),
                contexte.jaime().getOrDefault(commentaire.getId(), 0L),
                contexte.mesJaime().contains(commentaire.getId()),
                !supprime && ServicePublications.peutModerer(contexte.moi(), auteur.getId(), contexte.monRole()),
                commentaire.getDateCreation(), nombreReponses, reponses);
    }
}
