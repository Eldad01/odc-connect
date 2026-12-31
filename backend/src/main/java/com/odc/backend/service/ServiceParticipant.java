package com.odc.backend.service;

import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.ParticipantConvertisseur;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ParticipantCreationRequete;
import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

/**
 * Inscription manuelle d'un participant (US 01, RG 02, RG 17).
 * Un nouveau compte est créé au statut INVITATION_ENVOYEE avec un parcours et
 * une première période validée ; une adresse déjà inscrite reçoit seulement un
 * nouveau parcours ; une adresse déjà inscrite dans cette formation est refusée.
 */
@Service
public class ServiceParticipant {

    private static final Logger journal = LoggerFactory.getLogger(ServiceParticipant.class);
    static final int TAILLE_MAX_PAGE = 100;

    private final UtilisateurDepot utilisateurDepot;
    private final FormationDepot formationDepot;
    private final ParcoursDepot parcoursDepot;
    private final ServiceJeton serviceJeton;
    private final ServiceEmail serviceEmail;
    private final LiensFrontend liensFrontend;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceParticipant(UtilisateurDepot utilisateurDepot,
            FormationDepot formationDepot,
            ParcoursDepot parcoursDepot,
            ServiceJeton serviceJeton,
            ServiceEmail serviceEmail,
            LiensFrontend liensFrontend,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.utilisateurDepot = utilisateurDepot;
        this.formationDepot = formationDepot;
        this.parcoursDepot = parcoursDepot;
        this.serviceJeton = serviceJeton;
        this.serviceEmail = serviceEmail;
        this.liensFrontend = liensFrontend;
    }

    /** Résultat de l'inscription : compte créé, ou parcours ajouté à un compte existant. */
    public record ResultatInscription(ParticipantReponse participant, boolean nouveauCompte) {
    }

    /**
     * Liste paginée des participants (20 par défaut, 100 au maximum), avec
     * filtres facultatifs par formation et par statut de compte. Les comptes
     * administrateurs sont exclus.
     */
    @Transactional(readOnly = true)
    public Page<ParticipantReponse> lister(Long formationId, StatutCompte statut, Pageable pageable) {
        Pageable pageableLimite = pageable;
        if (pageable.isPaged() && pageable.getPageSize() > TAILLE_MAX_PAGE) {
            pageableLimite = PageRequest.of(pageable.getPageNumber(), TAILLE_MAX_PAGE, pageable.getSort());
        }
        Specification<Utilisateur> specification = (racine, requete, cb) ->
                cb.equal(racine.get("role"), Role.PARTICIPANT);
        if (statut != null) {
            specification = specification.and((racine, requete, cb) ->
                    cb.equal(racine.get("statut"), statut));
        }
        if (formationId != null) {
            specification = specification.and((racine, requete, cb) -> {
                Subquery<Long> sousRequete = requete.subquery(Long.class);
                Root<Parcours> parcours = sousRequete.from(Parcours.class);
                sousRequete.select(parcours.get("id"))
                        .where(cb.equal(parcours.get("participant"), racine),
                                cb.equal(parcours.get("formation").get("id"), formationId));
                return cb.exists(sousRequete);
            });
        }
        return utilisateurDepot.findAll(specification, pageableLimite)
                .map(ParticipantConvertisseur::versReponse);
    }

    @Transactional
    public ResultatInscription inscrire(ParticipantCreationRequete requete) {
        String email = requete.email().trim().toLowerCase(Locale.ROOT);
        Formation formation = formationDepot.findById(requete.formationId())
                .orElseThrow(() -> new RessourceIntrouvableException("Formation introuvable."));

        return utilisateurDepot.findByEmailIgnoreCase(email)
                .map(existant -> ajouterParcours(existant, formation, requete.statut()))
                .orElseGet(() -> creerCompte(requete, email, formation));
    }

    private ResultatInscription creerCompte(ParticipantCreationRequete requete, String email, Formation formation) {
        Utilisateur participant = utilisateurDepot.save(new Utilisateur(
                requete.nom().trim(),
                requete.prenom().trim(),
                email,
                Role.PARTICIPANT,
                StatutCompte.INVITATION_ENVOYEE));

        enregistrerParcoursValide(participant, formation, requete.statut());

        String jeton = serviceJeton.creerJeton(participant, TypeJeton.ACTIVATION);
        serviceEmail.envoyerInvitation(participant, liensFrontend.activation(jeton));

        journal.info("Participant inscrit : id {}", participant.getId());
        serviceJournal.tracer(ActionAdmin.PARTICIPANT_INSCRIT, TypeCibleJournal.UTILISATEUR, participant.getId(),
                Map.of("formationId", formation.getId(), "compteCree", true));
        return new ResultatInscription(ParticipantConvertisseur.versReponse(participant), true);
    }

    private ResultatInscription ajouterParcours(Utilisateur existant, Formation formation, StatutParcours statut) {
        if (existant.getRole() != Role.PARTICIPANT) {
            throw new ConflitException("Cette adresse e-mail appartient déjà à un compte administrateur.");
        }
        if (parcoursDepot.existsByParticipantIdAndFormationId(existant.getId(), formation.getId())) {
            throw new ConflitException("Ce participant est déjà inscrit dans cette formation.");
        }

        enregistrerParcoursValide(existant, formation, statut);

        journal.info("Parcours ajouté au participant id {} pour la formation id {}", existant.getId(), formation.getId());
        serviceJournal.tracer(ActionAdmin.PARTICIPANT_INSCRIT, TypeCibleJournal.UTILISATEUR, existant.getId(),
                Map.of("formationId", formation.getId(), "compteCree", false));
        return new ResultatInscription(ParticipantConvertisseur.versReponse(existant), false);
    }

    /**
     * Crée le parcours et sa première période, validée d'office (RG 02).
     * Les dates restent vides : l'administrateur ne les fournit pas à l'inscription.
     */
    private void enregistrerParcoursValide(Utilisateur participant, Formation formation, StatutParcours statut) {
        Parcours parcours = new Parcours(participant, formation);
        PeriodeParcours periode = parcours.ajouterPeriode(statut, null, null, false);
        periode.valider();
        parcoursDepot.save(parcours);
    }
}
