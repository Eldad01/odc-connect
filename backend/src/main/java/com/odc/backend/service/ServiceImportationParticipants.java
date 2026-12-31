package com.odc.backend.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.LigneParticipantRefusee;
import com.odc.backend.dto.LigneParticipantValide;
import com.odc.backend.dto.ResultatImportationParticipants;
import com.odc.backend.dto.ResultatLectureParticipants;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.EcritureLotsParticipants.NouveauCompte;
import com.odc.backend.service.EcritureLotsParticipants.NouveauParcours;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Importation d'un fichier de participants (US 01, RG 02, RG 17).
 * Utilise le lecteur de la tâche 2, puis enregistre les lignes valides par lots
 * de 200 avec les mêmes règles que l'inscription manuelle. Les comptes
 * existants et leurs parcours sont chargés en une requête par lot (pas de
 * requête dans une boucle) et l'enregistrement est groupé en SQL paramétré
 * (EcritureLotsParticipants). Les invitations partent en arrière-plan via
 * ServiceEmail (version réelle @Async).
 */
@Service
public class ServiceImportationParticipants {

    private static final Logger journal = LoggerFactory.getLogger(ServiceImportationParticipants.class);
    static final int TAILLE_LOT = 200;

    private final LecteurFichierParticipants lecteurFichierParticipants;
    private final FormationDepot formationDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final ParcoursDepot parcoursDepot;
    private final EcritureLotsParticipants ecritureLotsParticipants;
    private final ServiceJeton serviceJeton;
    private final ServiceEmail serviceEmail;
    private final LiensFrontend liensFrontend;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceImportationParticipants(LecteurFichierParticipants lecteurFichierParticipants,
            FormationDepot formationDepot,
            UtilisateurDepot utilisateurDepot,
            ParcoursDepot parcoursDepot,
            EcritureLotsParticipants ecritureLotsParticipants,
            ServiceJeton serviceJeton,
            ServiceEmail serviceEmail,
            LiensFrontend liensFrontend,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.lecteurFichierParticipants = lecteurFichierParticipants;
        this.formationDepot = formationDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.parcoursDepot = parcoursDepot;
        this.ecritureLotsParticipants = ecritureLotsParticipants;
        this.serviceJeton = serviceJeton;
        this.serviceEmail = serviceEmail;
        this.liensFrontend = liensFrontend;
    }

    /**
     * Lit le fichier puis enregistre les lignes valides. Une erreur de fichier
     * (vide, trop gros, mauvais format ou en-tête) lève une
     * RequeteInvalideException (400). Les conflits d'une ligne (formation déjà
     * suivie, compte administrateur) vont dans le rapport des lignes refusées.
     */
    @Transactional
    public ResultatImportationParticipants importer(MultipartFile fichier) {
        ResultatLectureParticipants lecture = lecteurFichierParticipants.lire(fichier);
        List<LigneParticipantValide> valides = lecture.lignesValides();
        List<LigneParticipantRefusee> refusees = new ArrayList<>(lecture.lignesRefusees());

        if (valides.isEmpty()) {
            serviceJournal.tracer(ActionAdmin.PARTICIPANTS_IMPORTES, TypeCibleJournal.IMPORTATION, null,
                    Map.of("inscrits", 0, "parcoursAjoutes", 0, "rejetes", refusees.size()));
            return new ResultatImportationParticipants(0, 0, refusees);
        }

        Map<String, Formation> formations = formationDepot.findAllByOrderByIntituleAsc().stream()
                .collect(Collectors.toMap(Formation::getIntitule, Function.identity()));

        int comptesCrees = 0;
        int parcoursAjoutes = 0;

        int lignesTraitees = 0;
        try {
            for (int debut = 0; debut < valides.size(); debut += TAILLE_LOT) {
                List<LigneParticipantValide> lot = valides.subList(debut, Math.min(debut + TAILLE_LOT, valides.size()));
                List<String> emails = lot.stream().map(LigneParticipantValide::email).toList();

                Map<String, Utilisateur> existantsParEmail = utilisateurDepot.findAllByEmails(emails).stream()
                        .collect(Collectors.toMap(
                                utilisateur -> utilisateur.getEmail().toLowerCase(Locale.ROOT),
                                Function.identity(),
                                (premier, second) -> premier));

                List<Long> idsParticipants = existantsParEmail.values().stream()
                        .filter(utilisateur -> utilisateur.getRole() == Role.PARTICIPANT)
                        .map(Utilisateur::getId)
                        .toList();
                Set<String> parcoursExistants = new HashSet<>();
                if (!idsParticipants.isEmpty()) {
                    parcoursDepot.findAllByParticipantIds(idsParticipants).forEach(parcours ->
                            parcoursExistants.add(cleParcours(parcours.getParticipant().getId(),
                                    parcours.getFormation().getId())));
                }

                List<NouveauParticipant> nouveaux = new ArrayList<>();
                List<NouveauCompte> comptesAInserer = new ArrayList<>();
                List<NouveauParcours> parcoursAInserer = new ArrayList<>();
                int parcoursAjoutesLot = 0;

                for (LigneParticipantValide ligne : lot) {
                    Formation formation = formations.get(ligne.formation());
                    if (formation == null) {
                        refusees.add(new LigneParticipantRefusee(ligne.ligne(),
                                "Formation inconnue : " + ligne.formation() + "."));
                        continue;
                    }

                    Utilisateur existant = existantsParEmail.get(ligne.email());
                    if (existant == null) {
                        nouveaux.add(new NouveauParticipant(ligne, formation));
                        comptesAInserer.add(new NouveauCompte(ligne.nom(), ligne.prenom(), ligne.email()));
                    } else if (existant.getRole() != Role.PARTICIPANT) {
                        refusees.add(new LigneParticipantRefusee(ligne.ligne(),
                                "Cette adresse e-mail appartient déjà à un compte administrateur."));
                    } else if (parcoursExistants.contains(cleParcours(existant.getId(), formation.getId()))) {
                        refusees.add(new LigneParticipantRefusee(ligne.ligne(),
                                "Ce participant est déjà inscrit dans cette formation."));
                    } else {
                        parcoursAInserer.add(new NouveauParcours(existant.getId(), formation.getId(), ligne.statut()));
                        parcoursAjoutesLot++;
                    }
                }

                Map<String, Utilisateur> nouveauxParEmail = Map.of();
                if (!comptesAInserer.isEmpty()) {
                    ecritureLotsParticipants.insererUtilisateurs(comptesAInserer);
                    List<String> emailsNouveaux = nouveaux.stream().map(nouveau -> nouveau.ligne().email()).toList();
                    nouveauxParEmail = utilisateurDepot.findAllByEmails(emailsNouveaux).stream()
                            .collect(Collectors.toMap(
                                    utilisateur -> utilisateur.getEmail().toLowerCase(Locale.ROOT),
                                    Function.identity(),
                                    (premier, second) -> premier));
                    for (NouveauParticipant nouveau : nouveaux) {
                        Utilisateur compte = nouveauxParEmail.get(nouveau.ligne().email());
                        if (compte == null) {
                            throw new IllegalStateException("Un compte importé est introuvable après enregistrement.");
                        }
                        parcoursAInserer.add(new NouveauParcours(compte.getId(), nouveau.formation().getId(),
                                nouveau.ligne().statut()));
                    }
                }

                ecritureLotsParticipants.insererParcoursEtPeriodes(parcoursAInserer);

                for (NouveauParticipant nouveau : nouveaux) {
                    Utilisateur compte = nouveauxParEmail.get(nouveau.ligne().email());
                    String jeton = serviceJeton.creerJeton(compte, TypeJeton.ACTIVATION);
                    serviceEmail.envoyerInvitation(compte, liensFrontend.activation(jeton));
                }

                comptesCrees += nouveaux.size();
                parcoursAjoutes += parcoursAjoutesLot;
                lignesTraitees += lot.size();
            }
        } catch (RuntimeException e) {
            // Tout l'import est annulé : la trace dit où il s'est arrêté, dans sa propre transaction.
            // Si la trace elle-même échoue, l'erreur d'origine reste celle renvoyée.
            try {
                serviceJournal.tracerHorsAction(ActionAdmin.PARTICIPANTS_IMPORT_ANNULE, TypeCibleJournal.IMPORTATION,
                        null, Map.of("lignesTraitees", lignesTraitees, "rejetes", refusees.size()));
            } catch (RuntimeException echecTrace) {
                e.addSuppressed(echecTrace);
                journal.warn("Trace de l'importation annulée impossible à écrire ({})",
                        echecTrace.getClass().getSimpleName());
            }
            throw e;
        }

        refusees.sort(Comparator.comparingInt(LigneParticipantRefusee::ligne));
        journal.info("Importation des participants : {} comptes créés, {} parcours ajoutés, {} lignes refusées",
                comptesCrees, parcoursAjoutes, refusees.size());
        serviceJournal.tracer(ActionAdmin.PARTICIPANTS_IMPORTES, TypeCibleJournal.IMPORTATION, null,
                Map.of("inscrits", comptesCrees, "parcoursAjoutes", parcoursAjoutes, "rejetes", refusees.size()));
        return new ResultatImportationParticipants(comptesCrees, parcoursAjoutes, refusees);
    }

    private static String cleParcours(Long participantId, Long formationId) {
        return participantId + ":" + formationId;
    }

    private record NouveauParticipant(LigneParticipantValide ligne, Formation formation) {
    }
}
