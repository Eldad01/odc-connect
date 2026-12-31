package com.odc.backend.service;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.EvenementDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.InscriptionEvenementDepot;
import com.odc.backend.depot.InscriptionEvenementDepot.NombreInscrits;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.dto.EtapeDerouleReponse;
import com.odc.backend.dto.EtapeDerouleRequete;
import com.odc.backend.dto.EvenementDetailReponse;
import com.odc.backend.dto.EvenementReponse;
import com.odc.backend.dto.EvenementRequete;
import com.odc.backend.dto.GroupeCourtReponse;
import com.odc.backend.dto.OrganisateurReponse;
import com.odc.backend.entite.EtapeDeroule;
import com.odc.backend.entite.Evenement;
import com.odc.backend.entite.FormatEvenement;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.InscriptionEvenement;
import com.odc.backend.entite.InscriptionEvenementId;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Événements (V10) : vue du mois, « à venir », détail, inscriptions et gestion
 * par l'administrateur.
 * <ul>
 * <li>Visibilité (EvenementDepot.VISIBLE) : un événement sans groupe est visible
 * par tous ; un événement de groupe, par ses membres ; l'administrateur voit tout.
 * Un événement invisible répond 404.</li>
 * <li>Le lien Visio n'est renvoyé qu'aux inscrits et à l'administrateur.</li>
 * <li>Notifications (lot 9) : le service publie EvenementCree,
 * InscriptionEvenementConfirmee, EvenementModifie (seulement si la date,
 * l'heure, le format, le lieu ou le lien Visio changent) et EvenementSupprime.</li>
 * <li>Rappel 24 h avant : une inscription faite moins de 24 h avant le début
 * est marquée « rappelée » dès l'inscription ; un changement d'heure applique
 * de nouveau cette règle.</li>
 * </ul>
 */
@Service
public class ServiceEvenements {

    static final String EVENEMENT_INTROUVABLE = "Événement introuvable.";
    static final int LIMITE_MOIS = 500;
    static final int LIMITE_A_VENIR_MAX = 20;
    /** Le rappel part 24 h avant le début. */
    public static final long HEURES_AVANT_RAPPEL = 24;

    private static final Logger journal = LoggerFactory.getLogger(ServiceEvenements.class);

    private final EvenementDepot evenementDepot;
    private final InscriptionEvenementDepot inscriptionDepot;
    private final GroupeDepot groupeDepot;
    private final MembreGroupeDepot membreGroupeDepot;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;
    private final ServiceJournalAdmin serviceJournal;

    /** Résultat d'une inscription : le détail, et vrai si l'inscription vient d'être créée. */
    public record ResultatInscription(EvenementDetailReponse evenement, boolean nouvelle) {
    }

    public ServiceEvenements(EvenementDepot evenementDepot, InscriptionEvenementDepot inscriptionDepot,
            GroupeDepot groupeDepot, MembreGroupeDepot membreGroupeDepot, ApplicationEventPublisher evenements,
            Clock horloge,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.evenementDepot = evenementDepot;
        this.inscriptionDepot = inscriptionDepot;
        this.groupeDepot = groupeDepot;
        this.membreGroupeDepot = membreGroupeDepot;
        this.evenements = evenements;
        this.horloge = horloge;
    }

    // ---------------------------------------------------------------- lecture

    /** Événements visibles qui touchent ce mois (mois en cours par défaut), par date de début. */
    @Transactional(readOnly = true)
    public List<EvenementReponse> duMois(Utilisateur moi, YearMonth mois, Long groupeId) {
        verifierGroupe(moi, groupeId);
        YearMonth periode = mois == null ? YearMonth.now(horloge) : mois;
        List<Evenement> liste = evenementDepot.duMois(moi.getId(), estAdmin(moi), groupeId,
                periode.atDay(1).atStartOfDay(), periode.plusMonths(1).atDay(1).atStartOfDay(),
                Limit.of(LIMITE_MOIS));
        return versListe(moi, liste);
    }

    /** Prochains événements visibles, pas encore finis, le plus proche d'abord. */
    @Transactional(readOnly = true)
    public List<EvenementReponse> aVenir(Utilisateur moi, Long groupeId, int limite) {
        if (limite < 1 || limite > LIMITE_A_VENIR_MAX) {
            throw new RequeteInvalideException("La limite doit être comprise entre 1 et 20.");
        }
        verifierGroupe(moi, groupeId);
        List<Evenement> liste = evenementDepot.aVenir(moi.getId(), estAdmin(moi), groupeId, maintenant(),
                Limit.of(limite));
        return versListe(moi, liste);
    }

    @Transactional(readOnly = true)
    public EvenementDetailReponse detail(Utilisateur moi, Long id) {
        return versDetail(moi, visible(moi, id));
    }

    // ------------------------------------------------------------ inscription

    /**
     * Inscription immédiate. Déjà inscrit : réponse sans erreur ni doublon.
     * 409 si l'événement a commencé ou est complet. L'événement est verrouillé
     * pendant la vérification des places.
     */
    @Transactional
    public ResultatInscription inscrire(Utilisateur moi, Long id) {
        visible(moi, id);
        Evenement evenement = evenementDepot.trouverPourInscription(id)
                .orElseThrow(() -> new RessourceIntrouvableException(EVENEMENT_INTROUVABLE));
        InscriptionEvenementId cle = new InscriptionEvenementId(id, moi.getId());
        if (inscriptionDepot.existsById(cle)) {
            return new ResultatInscription(versDetail(moi, evenement), false);
        }
        if (evenement.aCommence(maintenant())) {
            throw new ConflitException("L'événement a déjà commencé : les inscriptions sont fermées.");
        }
        if (evenement.getPlaces() != null && inscriptionDepot.countByIdEvenementId(id) >= evenement.getPlaces()) {
            throw new ConflitException("L'événement est complet.");
        }
        InscriptionEvenement inscription = new InscriptionEvenement(id, moi.getId(), maintenant());
        if (!evenement.getDebut().minusHours(HEURES_AVANT_RAPPEL).isAfter(maintenant())) {
            // Moins de 24 h avant le début : la confirmation d'inscription suffit, pas de rappel.
            inscription.setRappelEnvoyeLe(maintenant());
        }
        inscriptionDepot.saveAndFlush(inscription);
        evenements.publishEvent(new InscriptionEvenementConfirmee(id, moi.getId()));
        journal.info("Inscription à l'événement {} : utilisateur id {}", id, moi.getId());
        return new ResultatInscription(versDetail(moi, evenement), true);
    }

    /** Désinscription ; sans effet si je n'étais pas inscrit ; 409 une fois l'événement commencé. */
    @Transactional
    public void desinscrire(Utilisateur moi, Long id) {
        Evenement evenement = visible(moi, id);
        InscriptionEvenementId cle = new InscriptionEvenementId(id, moi.getId());
        if (!inscriptionDepot.existsById(cle)) {
            return;
        }
        if (evenement.aCommence(maintenant())) {
            throw new ConflitException("L'événement a déjà commencé : la désinscription n'est plus possible.");
        }
        inscriptionDepot.deleteById(cle);
        journal.info("Désinscription de l'événement {} : utilisateur id {}", id, moi.getId());
    }

    // ---------------------------------------------------------------- gestion

    @Transactional
    public EvenementDetailReponse creer(Utilisateur admin, EvenementRequete requete) {
        Evenement evenement = new Evenement(admin, maintenant());
        appliquer(evenement, requete);
        evenementDepot.save(evenement);
        evenements.publishEvent(new EvenementCree(evenement.getId(), admin.getId()));
        journal.info("Événement créé : id {}", evenement.getId());
        serviceJournal.tracer(ActionAdmin.EVENEMENT_CREE, TypeCibleJournal.EVENEMENT, evenement.getId());
        return versDetail(admin, evenement);
    }

    /** Remplace l'événement ; 409 si les places deviennent inférieures au nombre d'inscrits. */
    @Transactional
    public EvenementDetailReponse modifier(Utilisateur admin, Long id, EvenementRequete requete) {
        Evenement evenement = evenementDepot.trouverPourInscription(id)
                .orElseThrow(() -> new RessourceIntrouvableException(EVENEMENT_INTROUVABLE));
        long inscrits = inscriptionDepot.countByIdEvenementId(id);
        if (requete.places() != null && requete.places() < inscrits) {
            throw new ConflitException("Il y a déjà " + inscrits
                    + " inscrits : le nombre de places ne peut pas être inférieur.");
        }
        LocalDateTime ancienDebut = evenement.getDebut();
        LocalDateTime ancienneFin = evenement.getFin();
        FormatEvenement ancienFormat = evenement.getFormat();
        String ancienLieu = evenement.getLieu();
        String ancienLien = evenement.getLienVisio();
        appliquer(evenement, requete);
        if (!ancienDebut.equals(evenement.getDebut())) {
            // Nouvelle heure : la règle du rappel s'applique de nouveau.
            inscriptionDepot.reprogrammerRappels(id, evenement.getDebut().minusHours(HEURES_AVANT_RAPPEL));
        }
        boolean changementPourLesInscrits = !ancienDebut.equals(evenement.getDebut())
                || !ancienneFin.equals(evenement.getFin()) || ancienFormat != evenement.getFormat()
                || !Objects.equals(ancienLieu, evenement.getLieu())
                || !Objects.equals(ancienLien, evenement.getLienVisio());
        if (changementPourLesInscrits) {
            evenements.publishEvent(new EvenementModifie(id, admin.getId()));
        }
        journal.info("Événement modifié : id {}", id);
        serviceJournal.tracer(ActionAdmin.EVENEMENT_MODIFIE, TypeCibleJournal.EVENEMENT, id);
        return versDetail(admin, evenement);
    }

    /** Supprime l'événement et ses inscriptions ; publie EvenementSupprime avec les inscrits. */
    @Transactional
    public void supprimer(Utilisateur admin, Long id) {
        Evenement evenement = evenementDepot.findById(id)
                .orElseThrow(() -> new RessourceIntrouvableException(EVENEMENT_INTROUVABLE));
        List<Long> inscrits = inscriptionDepot.inscrits(id);
        Long groupeId = evenement.getGroupe() == null ? null : evenement.getGroupe().getId();
        evenementDepot.delete(evenement);
        evenements.publishEvent(new EvenementSupprime(id, evenement.getTitre(), inscrits, groupeId, admin.getId()));
        journal.info("Événement supprimé : id {} ({} inscrits)", id, inscrits.size());
        serviceJournal.tracer(ActionAdmin.EVENEMENT_SUPPRIME, TypeCibleJournal.EVENEMENT, id,
                Map.of("inscrits", inscrits.size()));
    }

    // ---------------------------------------------------------------- outils

    private void appliquer(Evenement evenement, EvenementRequete requete) {
        if (!requete.fin().isAfter(requete.debut())) {
            throw new RequeteInvalideException("La fin de l'événement doit être après son début.");
        }
        String lieu = texte(requete.lieu());
        String lienVisio = texte(requete.lienVisio());
        if (lienVisio != null && !estUnLienHttps(lienVisio)) {
            throw new RequeteInvalideException("Le lien Visio doit être une adresse https valide.");
        }
        if (requete.format() == FormatEvenement.PRESENTIEL && lieu == null) {
            throw new RequeteInvalideException("Le lieu est obligatoire pour un événement en présentiel.");
        }
        if (requete.format() == FormatEvenement.EN_LIGNE && lienVisio == null) {
            throw new RequeteInvalideException("Le lien Visio est obligatoire pour un événement en ligne.");
        }
        Groupe groupe = null;
        if (requete.groupeId() != null) {
            groupe = groupeDepot.findById(requete.groupeId())
                    .orElseThrow(() -> new RessourceIntrouvableException("Groupe introuvable."));
        }
        evenement.setTitre(requete.titre().trim());
        evenement.setDescription(texte(requete.description()));
        evenement.setType(requete.type());
        evenement.setDebut(requete.debut());
        evenement.setFin(requete.fin());
        evenement.setFormat(requete.format());
        evenement.setLieu(lieu);
        evenement.setLienVisio(lienVisio);
        evenement.setPlaces(requete.places());
        evenement.setGroupe(groupe);
        List<EtapeDerouleRequete> etapes = requete.deroule() == null ? List.of() : requete.deroule();
        evenement.setDeroule(etapes.stream()
                .map(etape -> new EtapeDeroule(etape.heure(), etape.titre().trim(), texte(etape.texte())))
                .toList());
    }

    /** Un événement visible par moi ; 404 sinon (on ne révèle pas qu'il existe). */
    private Evenement visible(Utilisateur moi, Long id) {
        return evenementDepot.trouverVisible(id, moi.getId(), estAdmin(moi))
                .orElseThrow(() -> new RessourceIntrouvableException(EVENEMENT_INTROUVABLE));
    }

    /** Filtre par groupe : le groupe doit exister et être le mien (ou je suis administrateur) ; 404 sinon. */
    private void verifierGroupe(Utilisateur moi, Long groupeId) {
        if (groupeId == null) {
            return;
        }
        boolean accessible = estAdmin(moi) ? groupeDepot.existsById(groupeId)
                : membreGroupeDepot.existsById(new MembreGroupeId(groupeId, moi.getId()));
        if (!accessible) {
            throw new RessourceIntrouvableException("Groupe introuvable.");
        }
    }

    private List<EvenementReponse> versListe(Utilisateur moi, List<Evenement> liste) {
        if (liste.isEmpty()) {
            return List.of();
        }
        List<Long> ids = liste.stream().map(Evenement::getId).toList();
        Map<Long, Long> inscrits = inscriptionDepot.compter(ids).stream()
                .collect(Collectors.toMap(NombreInscrits::getEvenementId, NombreInscrits::getNombre));
        Set<Long> mesInscriptions = new HashSet<>(inscriptionDepot.mesInscriptions(moi.getId(), ids));
        // Rôle des organisateurs dans le groupe de leur événement, en une requête pour toute la liste
        Set<MembreGroupeId> cles = liste.stream().filter(evenement -> evenement.getGroupe() != null)
                .map(evenement -> new MembreGroupeId(evenement.getGroupe().getId(),
                        evenement.getOrganisateur().getId()))
                .collect(Collectors.toSet());
        Map<MembreGroupeId, RoleGroupe> roles = cles.isEmpty() ? Map.of()
                : membreGroupeDepot.findAllById(cles).stream()
                        .collect(Collectors.toMap(MembreGroupe::getId, MembreGroupe::getRole));
        LocalDateTime maintenant = maintenant();
        return liste.stream().map(evenement -> {
            long nombre = inscrits.getOrDefault(evenement.getId(), 0L);
            Integer restantes = placesRestantes(evenement, nombre);
            boolean complet = restantes != null && restantes == 0;
            return new EvenementReponse(evenement.getId(), evenement.getTitre(), evenement.getType(),
                    evenement.getFormat(), evenement.getDebut(), evenement.getFin(), evenement.getLieu(),
                    groupe(evenement), nombre, restantes, complet, evenement.estEnCours(maintenant),
                    !evenement.aCommence(maintenant) && !complet, mesInscriptions.contains(evenement.getId()),
                    organisateur(evenement, evenement.getGroupe() == null ? null
                            : roles.get(new MembreGroupeId(evenement.getGroupe().getId(),
                                    evenement.getOrganisateur().getId()))));
        }).toList();
    }

    private EvenementDetailReponse versDetail(Utilisateur moi, Evenement evenement) {
        long nombre = inscriptionDepot.countByIdEvenementId(evenement.getId());
        Integer restantes = placesRestantes(evenement, nombre);
        boolean complet = restantes != null && restantes == 0;
        boolean inscrit = inscriptionDepot.existsById(new InscriptionEvenementId(evenement.getId(), moi.getId()));
        boolean enLigne = evenement.getFormat() == FormatEvenement.EN_LIGNE;
        LocalDateTime maintenant = maintenant();
        return new EvenementDetailReponse(evenement.getId(), evenement.getTitre(), evenement.getDescription(),
                evenement.getType(), evenement.getFormat(), evenement.getDebut(), evenement.getFin(),
                evenement.getLieu(), groupe(evenement), evenement.getPlaces(), nombre, restantes, complet,
                evenement.estEnCours(maintenant), !evenement.aCommence(maintenant) && !complet, inscrit,
                inscrit || estAdmin(moi) ? evenement.getLienVisio() : null,
                enLigne && !inscrit, organisateur(evenement),
                evenement.getDeroule().stream()
                        .map(etape -> new EtapeDerouleReponse(etape.getHeure(), etape.getTitre(), etape.getTexte()))
                        .toList(),
                evenement.getDateCreation());
    }

    /** L'organisateur, avec son rôle dans le groupe de l'événement s'il en est membre. */
    private OrganisateurReponse organisateur(Evenement evenement) {
        Utilisateur organisateur = evenement.getOrganisateur();
        RoleGroupe roleGroupe = evenement.getGroupe() == null ? null
                : membreGroupeDepot.findById(new MembreGroupeId(evenement.getGroupe().getId(), organisateur.getId()))
                        .map(MembreGroupe::getRole)
                        .orElse(null);
        return organisateur(evenement, roleGroupe);
    }

    private static OrganisateurReponse organisateur(Evenement evenement, RoleGroupe roleGroupe) {
        Utilisateur organisateur = evenement.getOrganisateur();
        return new OrganisateurReponse(organisateur.getId(), organisateur.getNom(), organisateur.getPrenom(),
                organisateur.getRole(), roleGroupe);
    }

    private static GroupeCourtReponse groupe(Evenement evenement) {
        Groupe groupe = evenement.getGroupe();
        return groupe == null ? null : new GroupeCourtReponse(groupe.getId(), groupe.getIntitule());
    }

    private static Integer placesRestantes(Evenement evenement, long inscrits) {
        return evenement.getPlaces() == null ? null : (int) Math.max(0, evenement.getPlaces() - inscrits);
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
