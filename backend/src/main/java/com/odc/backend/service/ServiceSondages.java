package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.depot.SondageDepot;
import com.odc.backend.dto.OptionSondageReponse;
import com.odc.backend.dto.SondageReponse;
import com.odc.backend.dto.SondageRequete;
import com.odc.backend.entite.OptionSondage;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.Sondage;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Sondages des publications (V12) : création, vote (un par membre, modifiable
 * tant que le sondage est ouvert) et résultats. Les résultats par option ne sont
 * montrés qu'après avoir voté, une fois le sondage fermé, à l'auteur et à l'administrateur.
 */
@Service
public class ServiceSondages {

    static final Set<Integer> DUREES = Set.of(3, 7, 14);

    private final SondageDepot sondageDepot;
    private final PublicationDepot publicationDepot;
    private final Clock horloge;

    public ServiceSondages(SondageDepot sondageDepot, PublicationDepot publicationDepot, Clock horloge) {
        this.sondageDepot = sondageDepot;
        this.publicationDepot = publicationDepot;
        this.horloge = horloge;
    }

    /** Vérifie la demande : durée 3, 7 ou 14 jours, options distinctes. Renvoie les libellés nettoyés. */
    public List<String> valider(SondageRequete requete) {
        if (!DUREES.contains(requete.dureeJours())) {
            throw new RequeteInvalideException("La durée du sondage doit être de 3, 7 ou 14 jours.");
        }
        Set<String> vus = new LinkedHashSet<>();
        List<String> libelles = requete.options().stream().map(String::trim).toList();
        for (String libelle : libelles) {
            if (!vus.add(libelle.toLowerCase())) {
                throw new RequeteInvalideException("Les options du sondage doivent être différentes.");
            }
        }
        return libelles;
    }

    public void creer(Publication publication, SondageRequete requete, List<String> libelles) {
        sondageDepot.save(new Sondage(publication.getId(), requete.question().trim(), requete.dureeJours(),
                publication.getDateCreation(), libelles));
    }

    public boolean existe(Long publicationId) {
        return sondageDepot.existsById(publicationId);
    }

    /** Vote ou change de vote ; 404 sans sondage, 409 s'il est fermé, 400 si l'option n'est pas la sienne. */
    @Transactional
    public SondageReponse voter(Utilisateur moi, Long publicationId, Long optionId) {
        Publication publication = publicationDepot.trouverVisible(publicationId, moi.getId(), estAdmin(moi))
                .orElseThrow(() -> new RessourceIntrouvableException(ServicePublications.PUBLICATION_INTROUVABLE));
        Sondage sondage = sondageDepot.avecOptions(List.of(publicationId)).stream().findFirst()
                .orElseThrow(() -> new RessourceIntrouvableException("Cette publication n'a pas de sondage."));
        if (!sondage.estOuvert(maintenant())) {
            throw new ConflitException("Le sondage est fermé.");
        }
        boolean optionDuSondage = sondage.getOptions().stream().anyMatch(o -> o.getId().equals(optionId));
        if (!optionDuSondage) {
            throw new RequeteInvalideException("Cette option n'appartient pas au sondage.");
        }
        sondageDepot.voter(publicationId, moi.getId(), optionId);
        return reponses(moi, List.of(publication)).get(publicationId);
    }

    /** Sondages de ces publications (celles qui en ont), en trois requêtes groupées. */
    @Transactional(readOnly = true)
    public Map<Long, SondageReponse> reponses(Utilisateur moi, List<Publication> publications) {
        List<Long> ids = publications.stream().map(Publication::getId).toList();
        List<Sondage> sondages = sondageDepot.avecOptions(ids);
        if (sondages.isEmpty()) {
            return Map.of();
        }
        List<Long> avecSondage = sondages.stream().map(Sondage::getPublicationId).toList();
        Map<Long, Long> votes = sondageDepot.compterVotes(avecSondage).stream()
                .collect(Collectors.toMap(SondageDepot.VotesParOption::getOptionId,
                        SondageDepot.VotesParOption::getNombre));
        Map<Long, Long> mesVotes = sondageDepot.mesVotes(moi.getId(), avecSondage).stream()
                .collect(Collectors.toMap(SondageDepot.MonVote::getPublicationId, SondageDepot.MonVote::getOptionId));
        Map<Long, Long> auteurs = publications.stream()
                .collect(Collectors.toMap(Publication::getId, p -> p.getAuteur().getId()));
        LocalDateTime maintenant = maintenant();
        Map<Long, SondageReponse> reponses = new HashMap<>();
        for (Sondage sondage : sondages) {
            Long publicationId = sondage.getPublicationId();
            long total = sondage.getOptions().stream().mapToLong(o -> votes.getOrDefault(o.getId(), 0L)).sum();
            Long monVote = mesVotes.get(publicationId);
            boolean ouvert = sondage.estOuvert(maintenant);
            boolean visibles = monVote != null || !ouvert || estAdmin(moi)
                    || moi.getId().equals(auteurs.get(publicationId));
            List<OptionSondageReponse> options = sondage.getOptions().stream()
                    .map(option -> option(option, votes.getOrDefault(option.getId(), 0L), total, visibles))
                    .toList();
            reponses.put(publicationId, new SondageReponse(sondage.getQuestion(), options, total,
                    sondage.getDateFin(), ouvert, monVote, visibles));
        }
        return reponses;
    }

    private static OptionSondageReponse option(OptionSondage option, long votes, long total, boolean visibles) {
        if (!visibles) {
            return new OptionSondageReponse(option.getId(), option.getLibelle(), null, null);
        }
        int pourcentage = total == 0 ? 0 : (int) Math.round(votes * 100.0 / total);
        return new OptionSondageReponse(option.getId(), option.getLibelle(), votes, pourcentage);
    }

    private static boolean estAdmin(Utilisateur utilisateur) {
        return utilisateur.getRole() == Role.ADMIN;
    }

    private LocalDateTime maintenant() {
        return LocalDateTime.now(horloge);
    }
}
