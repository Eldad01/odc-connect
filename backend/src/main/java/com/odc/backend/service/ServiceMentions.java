package com.odc.backend.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.MentionDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.PersonneReponse;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RequeteInvalideException;

/**
 * Mentions dans les publications et les commentaires (V12). Personnes acceptées :
 * pour une publication de groupe, les membres actifs du groupe et les
 * administrateurs actifs ; pour une publication de toute la communauté, tout
 * compte actif. Les doublons et l'auteur lui-même sont retirés.
 */
@Service
public class ServiceMentions {

    private final MentionDepot mentionDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final MembreGroupeDepot membreGroupeDepot;
    private final ApplicationEventPublisher evenements;

    public ServiceMentions(MentionDepot mentionDepot, UtilisateurDepot utilisateurDepot,
            MembreGroupeDepot membreGroupeDepot, ApplicationEventPublisher evenements) {
        this.mentionDepot = mentionDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.membreGroupeDepot = membreGroupeDepot;
        this.evenements = evenements;
    }

    /** Identifiants mentionnables, sans doublon ni l'auteur ; 400 si une personne ne peut pas l'être ici. */
    public Set<Long> valider(Utilisateur auteur, Publication publication, List<Long> mentions) {
        Set<Long> ids = new LinkedHashSet<>();
        if (mentions != null) {
            for (Long id : mentions) {
                if (id != null && !id.equals(auteur.getId())) {
                    ids.add(id);
                }
            }
        }
        if (ids.isEmpty()) {
            return ids;
        }
        List<Utilisateur> personnes = utilisateurDepot.findAllById(ids);
        boolean toutesActives = personnes.size() == ids.size()
                && personnes.stream().allMatch(p -> p.getStatut() == StatutCompte.ACTIF);
        if (toutesActives && publication.getGroupe() != null) {
            Long groupeId = publication.getGroupe().getId();
            Set<Long> membres = membreGroupeDepot.adhesionsDe(Set.of(groupeId), ids).stream()
                    .map(m -> m.getId().getUtilisateurId()).collect(Collectors.toSet());
            toutesActives = personnes.stream().allMatch(p -> p.getRole() == Role.ADMIN || membres.contains(p.getId()));
        }
        if (!toutesActives) {
            throw new RequeteInvalideException("Une ou plusieurs personnes mentionnées ne peuvent pas l'être ici.");
        }
        return ids;
    }

    /** Remplace les mentions d'une publication ; publie MentionAjoutee pour les nouvelles seulement. */
    public void remplacerDansPublication(Utilisateur auteur, Publication publication, Set<Long> mentions) {
        Set<Long> avant = new HashSet<>(mentionDepot.mentionnesDansPublication(publication.getId()));
        mentionDepot.retirerDePublicationSauf(publication.getId(), mentions.isEmpty() ? Set.of(-1L) : mentions);
        for (Long id : mentions) {
            if (!avant.contains(id)) {
                mentionDepot.mentionnerDansPublication(publication.getId(), id);
                evenements.publishEvent(new MentionAjoutee(id, auteur.getId(), publication.getId(), null));
            }
        }
    }

    /** Enregistre les mentions d'un nouveau commentaire et publie MentionAjoutee pour chacune. */
    public void ajouterDansCommentaire(Utilisateur auteur, Long publicationId, Long commentaireId, Set<Long> mentions) {
        for (Long id : mentions) {
            mentionDepot.mentionnerDansCommentaire(commentaireId, id);
            evenements.publishEvent(new MentionAjoutee(id, auteur.getId(), publicationId, commentaireId));
        }
    }

    public Map<Long, List<PersonneReponse>> dansPublications(List<Long> publicationIds) {
        return regrouper(mentionDepot.dansPublications(publicationIds));
    }

    public Map<Long, List<PersonneReponse>> dansCommentaires(List<Long> commentaireIds) {
        return regrouper(mentionDepot.dansCommentaires(commentaireIds));
    }

    private static Map<Long, List<PersonneReponse>> regrouper(List<MentionDepot.Mention> mentions) {
        return mentions.stream().collect(Collectors.groupingBy(MentionDepot.Mention::getElementId,
                Collectors.mapping(m -> new PersonneReponse(m.getId(), m.getNom(), m.getPrenom()),
                        Collectors.toCollection(ArrayList::new))));
    }
}
