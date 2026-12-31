package com.odc.backend.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.LienInvitationDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.FormationReponse;
import com.odc.backend.dto.GroupeCourtReponse;
import com.odc.backend.dto.InscriptionInvitationRequete;
import com.odc.backend.dto.LienInvitationCreeReponse;
import com.odc.backend.dto.LienInvitationReponse;
import com.odc.backend.dto.LienInvitationRequete;
import com.odc.backend.dto.PersonneReponse;
import com.odc.backend.dto.RejoindreGroupeReponse;
import com.odc.backend.dto.VerificationInvitationReponse;
import com.odc.backend.entite.EtatLienInvitation;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.LienInvitation;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeLienInvitation;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.LienExpireException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.ServiceAuthentification.SessionOuverte;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Liens d'invitation (V14) : un second chemin d'inscription, à côté de
 * l'invitation par e-mail (qui ne change pas).
 * <ul>
 * <li>Le jeton (32 octets aléatoires) n'est jamais gardé ni écrit dans les
 * journaux : seulement son empreinte SHA-256 et ses 3 derniers caractères.</li>
 * <li>L'inscription crée un compte ACTIF, l'ajoute au groupe (MEMBRE), lui donne
 * une période VALIDE dans la formation du groupe, compte une utilisation et
 * ouvre la session. Le lien est verrouillé en base : le quota n'est jamais dépassé.</li>
 * <li>Le mot de passe est haché hors transaction (aucune connexion à la base
 * n'est tenue pendant BCrypt), comme pour la connexion.</li>
 * </ul>
 */
@Service
public class ServiceInvitations {

    static final String LIEN_INCONNU = "Lien d'invitation introuvable.";
    static final String EMAIL_DEJA_PRIS = "Un compte existe déjà avec cette adresse : connectez-vous.";
    static final String TELEPHONE_DEJA_PRIS = "Ce numéro de téléphone est déjà utilisé.";

    private static final Logger journal = LoggerFactory.getLogger(ServiceInvitations.class);

    private final LienInvitationDepot lienDepot;
    private final GroupeDepot groupeDepot;
    private final MembreGroupeDepot membreGroupeDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final ParcoursDepot parcoursDepot;
    private final ParametresNotificationDepot parametresDepot;
    private final PasswordEncoder encodeurMotDePasse;
    private final ServiceAuthentification serviceAuthentification;
    private final LiensFrontend liensFrontend;
    private final Clock horloge;
    private final TransactionTemplate transaction;
    private final SecureRandom aleatoire = new SecureRandom();
    private final ServiceJournalAdmin serviceJournal;

    public ServiceInvitations(LienInvitationDepot lienDepot, GroupeDepot groupeDepot,
            MembreGroupeDepot membreGroupeDepot, UtilisateurDepot utilisateurDepot, ParcoursDepot parcoursDepot,
            ParametresNotificationDepot parametresDepot, PasswordEncoder encodeurMotDePasse,
            ServiceAuthentification serviceAuthentification, LiensFrontend liensFrontend, Clock horloge,
            PlatformTransactionManager gestionnaireTransactions,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.lienDepot = lienDepot;
        this.groupeDepot = groupeDepot;
        this.membreGroupeDepot = membreGroupeDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.parcoursDepot = parcoursDepot;
        this.parametresDepot = parametresDepot;
        this.encodeurMotDePasse = encodeurMotDePasse;
        this.serviceAuthentification = serviceAuthentification;
        this.liensFrontend = liensFrontend;
        this.horloge = horloge;
        this.transaction = new TransactionTemplate(gestionnaireTransactions);
    }

    // ------------------------------------------------------------ administrateur

    /** Détail du journal pour un lien créé : jamais l'e-mail ni le jeton (« emailImpose » dit seulement s'il y en a un). */
    private static Map<String, Object> detailLien(Long groupeId, TypeLienInvitation type, Integer utilisationsMax,
            Integer dureeJours, boolean emailImpose) {
        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("groupeId", groupeId);
        detail.put("type", type);
        detail.put("utilisationsMax", utilisationsMax);
        detail.put("dureeJours", dureeJours);
        detail.put("emailImpose", emailImpose);
        return detail;
    }

    /** Crée un lien ; la réponse donne le lien complet une seule fois. */
    @Transactional
    public LienInvitationCreeReponse creer(Utilisateur admin, LienInvitationRequete requete) {
        Groupe groupe = groupeDepot.findById(requete.groupeId())
                .orElseThrow(() -> new RessourceIntrouvableException("Groupe introuvable."));
        Integer utilisationsMax = requete.utilisationsMax();
        if (utilisationsMax == null && requete.type() == TypeLienInvitation.INDIVIDUEL) {
            utilisationsMax = 1;
        }
        String jeton = nouveauJeton();
        LocalDateTime maintenant = maintenant();
        String email = requete.emailInvite() == null || requete.emailInvite().isBlank() ? null
                : requete.emailInvite().trim().toLowerCase(Locale.ROOT);
        LienInvitation lien = lienDepot.save(new LienInvitation(empreinte(jeton), jeton.substring(jeton.length() - 3),
                groupe, requete.statutFormation(), requete.type(), maintenant.plusDays(requete.dureeJours()),
                utilisationsMax, email, admin, maintenant));
        journal.info("Lien d'invitation créé : id {} (groupe {})", lien.getId(), groupe.getId());
        serviceJournal.tracer(ActionAdmin.LIEN_CREE, TypeCibleJournal.LIEN_INVITATION, lien.getId(), detailLien(groupe.getId(),
                requete.type(), utilisationsMax, requete.dureeJours(), email != null));
        return new LienInvitationCreeReponse(liensFrontend.inscription(jeton), versReponse(lien));
    }

    @Transactional(readOnly = true)
    public Page<LienInvitationReponse> lister(EtatLienInvitation etat, Pageable pageable) {
        return lienDepot.lister(etat == null ? null : etat.name(), maintenant(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())).map(this::versReponse);
    }

    /** Révoque le lien ; sans effet s'il l'est déjà. */
    @Transactional
    public LienInvitationReponse revoquer(Long id) {
        LienInvitation lien = lienDepot.findById(id)
                .orElseThrow(() -> new RessourceIntrouvableException(LIEN_INCONNU));
        lien.revoquer(maintenant());
        journal.info("Lien d'invitation révoqué : id {}", id);
        serviceJournal.tracer(ActionAdmin.LIEN_REVOQUE, TypeCibleJournal.LIEN_INVITATION, id);
        return versReponse(lien);
    }

    // ------------------------------------------------------------------ public

    /** Ce que montre la page d'inscription ; 404 si le jeton est inconnu, 410 s'il n'est plus utilisable. */
    @Transactional(readOnly = true)
    public VerificationInvitationReponse verifier(String jeton) {
        LienInvitation lien = lienDepot.findByJetonHache(empreinte(jeton))
                .orElseThrow(() -> new RessourceIntrouvableException(LIEN_INCONNU));
        LocalDateTime maintenant = maintenant();
        exigerActif(lien, maintenant);
        Groupe groupe = lien.getGroupe();
        Formation formation = groupe.getFormation();
        return new VerificationInvitationReponse(new GroupeCourtReponse(groupe.getId(), groupe.getIntitule()),
                new FormationReponse(formation.getId(), formation.getIntitule()), lien.getStatutFormation(),
                lien.getEmailInvite(), lien.getDateExpiration(),
                Math.max(0, Duration.between(maintenant, lien.getDateExpiration()).toSeconds()));
    }

    /**
     * Inscription par lien : compte ACTIF, groupe (MEMBRE), période VALIDE, une
     * utilisation comptée, puis session ouverte comme une connexion.
     */
    public SessionOuverte inscrire(InscriptionInvitationRequete requete) {
        if (!Boolean.TRUE.equals(requete.charteAcceptee())) {
            throw new RequeteInvalideException("Vous devez accepter la charte de la communauté.");
        }
        String email = requete.email().trim().toLowerCase(Locale.ROOT);
        String telephone = ServiceProfil.normaliserTelephone(requete.telephone());
        if (telephone == null) {
            throw new RequeteInvalideException("Le téléphone est obligatoire.");
        }
        String empreinte = empreinte(requete.jeton());
        // 1. Contrôles rapides avant BCrypt (lecture seule), puis BCrypt hors de toute transaction
        transaction.execute(statut -> {
            LienInvitation lien = lienDepot.findByJetonHache(empreinte)
                    .orElseThrow(() -> new RessourceIntrouvableException(LIEN_INCONNU));
            controlerInscription(lien, email, telephone);
            return null;
        });
        String motDePasseHache = encodeurMotDePasse.encode(requete.motDePasse());
        // 2. Transaction courte : lien verrouillé et revérifié, compte créé, session ouverte
        return transaction.execute(statut -> {
            LienInvitation lien = lienDepot.verrouiller(empreinte)
                    .orElseThrow(() -> new RessourceIntrouvableException(LIEN_INCONNU));
            controlerInscription(lien, email, telephone);
            Utilisateur compte = new Utilisateur(requete.nom().trim(), requete.prenom().trim(), email, Role.PARTICIPANT,
                    StatutCompte.ACTIF);
            compte.setMotDePasse(motDePasseHache);
            compte.setTelephone(telephone);
            compte.setDateAcceptationCharte(maintenant());
            compte.setLienInvitationId(lien.getId());
            utilisateurDepot.saveAndFlush(compte);
            parametresDepot.save(new ParametresNotification(compte));
            rattacher(compte, lien);
            journal.info("Inscription par lien d'invitation : utilisateur id {} (lien {})", compte.getId(), lien.getId());
            return serviceAuthentification.ouvrirSessionApresInscription(compte.getId());
        });
    }

    // ---------------------------------------------------------------- connecté

    /** Un compte existant rejoint le groupe du lien ; déjà membre : 200 sans doublon ni utilisation comptée. */
    @Transactional
    public RejoindreGroupeReponse rejoindre(Utilisateur moi, String jeton) {
        LienInvitation lien = lienDepot.verrouiller(empreinte(jeton))
                .orElseThrow(() -> new RessourceIntrouvableException(LIEN_INCONNU));
        Groupe groupe = lien.getGroupe();
        GroupeCourtReponse groupeReponse = new GroupeCourtReponse(groupe.getId(), groupe.getIntitule());
        if (membreGroupeDepot.existsById(new MembreGroupeId(groupe.getId(), moi.getId()))) {
            return new RejoindreGroupeReponse(groupeReponse, true);
        }
        exigerActif(lien, maintenant());
        if (lien.getEmailInvite() != null && !lien.getEmailInvite().equalsIgnoreCase(moi.getEmail())) {
            throw new AccesRefuseException("Ce lien d'invitation est réservé à une autre adresse e-mail.");
        }
        Utilisateur compte = utilisateurDepot.findById(moi.getId())
                .orElseThrow(() -> new RessourceIntrouvableException("Utilisateur connecté introuvable."));
        rattacher(compte, lien);
        journal.info("Groupe rejoint par lien d'invitation : utilisateur id {} (lien {})", moi.getId(), lien.getId());
        return new RejoindreGroupeReponse(groupeReponse, false);
    }

    // ---------------------------------------------------------------- règles

    private void controlerInscription(LienInvitation lien, String email, String telephone) {
        exigerActif(lien, maintenant());
        if (lien.getEmailInvite() != null && !lien.getEmailInvite().equalsIgnoreCase(email)) {
            throw new RequeteInvalideException("Ce lien d'invitation est réservé à une autre adresse e-mail.");
        }
        if (utilisateurDepot.existsByEmailIgnoreCase(email)) {
            throw new ConflitException(EMAIL_DEJA_PRIS);
        }
        if (utilisateurDepot.existsByTelephoneAndIdNot(telephone, -1L)) {
            throw new ConflitException(TELEPHONE_DEJA_PRIS);
        }
    }

    /**
     * Rattache le compte au groupe du lien (MEMBRE), lui donne une période VALIDE
     * dans la formation du groupe s'il n'y a pas encore de parcours (participant
     * seulement), et compte une utilisation du lien (verrouillé).
     */
    private void rattacher(Utilisateur compte, LienInvitation lien) {
        Groupe groupe = lien.getGroupe();
        membreGroupeDepot.save(new MembreGroupe(groupe, compte, RoleGroupe.MEMBRE, maintenant()));
        Formation formation = groupe.getFormation();
        if (compte.getRole() == Role.PARTICIPANT
                && !parcoursDepot.existsByParticipantIdAndFormationId(compte.getId(), formation.getId())) {
            Parcours parcours = new Parcours(compte, formation);
            PeriodeParcours periode = parcours.ajouterPeriode(lien.getStatutFormation(), null, null, false);
            periode.valider();
            parcoursDepot.save(parcours);
        }
        lien.compterUneUtilisation();
    }

    /** 410 si le lien est expiré, révoqué ou épuisé. */
    private static void exigerActif(LienInvitation lien, LocalDateTime maintenant) {
        switch (lien.etat(maintenant)) {
            case REVOQUE -> throw new LienExpireException("Ce lien d'invitation a été révoqué.");
            case EXPIRE -> throw new LienExpireException("Ce lien d'invitation a expiré.");
            case EPUISE -> throw new LienExpireException("Ce lien d'invitation a déjà servi le nombre de fois prévu.");
            case ACTIF -> {
                // utilisable
            }
        }
    }

    private LienInvitationReponse versReponse(LienInvitation lien) {
        Groupe groupe = lien.getGroupe();
        Formation formation = groupe.getFormation();
        Utilisateur createur = lien.getCreePar();
        return new LienInvitationReponse(lien.getId(), lien.getSuffixe(),
                new GroupeCourtReponse(groupe.getId(), groupe.getIntitule()),
                new FormationReponse(formation.getId(), formation.getIntitule()), lien.getStatutFormation(),
                lien.getType(), lien.getUtilisations(), lien.getUtilisationsMax(), lien.getDateExpiration(),
                lien.etat(maintenant()), lien.getEmailInvite(),
                new PersonneReponse(createur.getId(), createur.getNom(), createur.getPrenom()), lien.getDateCreation(),
                lien.getRevoqueLe());
    }

    /** Jeton de 32 octets aléatoires (256 bits), en Base64 URL. */
    private String nouveauJeton() {
        byte[] octets = new byte[32];
        aleatoire.nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }

    /** Empreinte SHA-256 du jeton, en 64 caractères hexadécimaux. */
    static String empreinte(String jeton) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha.digest(jeton.trim().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }

    private LocalDateTime maintenant() {
        return LocalDateTime.now(horloge);
    }
}
