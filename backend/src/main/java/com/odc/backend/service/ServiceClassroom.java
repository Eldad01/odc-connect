package com.odc.backend.service;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.ModuleClassroomDepot;
import com.odc.backend.depot.ParcoursGroupeDepot;
import com.odc.backend.depot.RessourceDepot;
import com.odc.backend.depot.RessourceTermineeDepot;
import com.odc.backend.dto.ClassroomReponse;
import com.odc.backend.dto.ModuleReponse;
import com.odc.backend.dto.ModuleRequete;
import com.odc.backend.dto.ParcoursRequete;
import com.odc.backend.dto.PersonneReponse;
import com.odc.backend.dto.ProgressionReponse;
import com.odc.backend.dto.RessourceDetailReponse;
import com.odc.backend.dto.RessourceRequete;
import com.odc.backend.dto.RessourceResumeReponse;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.ModuleClassroom;
import com.odc.backend.entite.ParcoursGroupe;
import com.odc.backend.entite.Ressource;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.TypeRessource;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Classroom d'un groupe (V13) : parcours, modules, ressources et progression.
 * <ul>
 * <li>Voir : les membres du groupe et l'administrateur (404 sinon).</li>
 * <li>Gérer : l'administrateur et un FORMATEUR ou FORMATEUR_REFERENT du groupe
 * (403 pour les autres membres).</li>
 * <li>États des modules, dans l'ordre : TERMINE (tout terminé), EN_COURS (le
 * premier module non terminé), A_VENIR (les suivants, et un module vide).</li>
 * </ul>
 */
@Service
public class ServiceClassroom {

    static final String TERMINE = "TERMINE";
    static final String EN_COURS = "EN_COURS";
    static final String A_VENIR = "A_VENIR";
    static final String A_VOIR = "A_VOIR";
    static final int LIMITE_RECENTES_MAX = 10;
    static final String RESSOURCE_INTROUVABLE = "Ressource introuvable.";

    private static final Set<RoleGroupe> ROLES_GESTION = Set.of(RoleGroupe.FORMATEUR, RoleGroupe.FORMATEUR_REFERENT);
    private static final Logger journal = LoggerFactory.getLogger(ServiceClassroom.class);

    private final ParcoursGroupeDepot parcoursDepot;
    private final ModuleClassroomDepot moduleDepot;
    private final RessourceDepot ressourceDepot;
    private final RessourceTermineeDepot termineeDepot;
    private final GroupeDepot groupeDepot;
    private final MembreGroupeDepot membreGroupeDepot;
    private final StockageClassroom stockage;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;
    private final ServiceJournalAdmin serviceJournal;

    /** PDF à envoyer : le fichier, son nom, sa taille et son ETag (change à chaque nouveau fichier). */
    public record PdfTelecharge(Resource fichier, String nomFichier, long taille, String etag) {
    }

    public ServiceClassroom(ParcoursGroupeDepot parcoursDepot, ModuleClassroomDepot moduleDepot,
            RessourceDepot ressourceDepot, RessourceTermineeDepot termineeDepot, GroupeDepot groupeDepot,
            MembreGroupeDepot membreGroupeDepot, StockageClassroom stockage, ApplicationEventPublisher evenements,
            Clock horloge,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.parcoursDepot = parcoursDepot;
        this.moduleDepot = moduleDepot;
        this.ressourceDepot = ressourceDepot;
        this.termineeDepot = termineeDepot;
        this.groupeDepot = groupeDepot;
        this.membreGroupeDepot = membreGroupeDepot;
        this.stockage = stockage;
        this.evenements = evenements;
        this.horloge = horloge;
    }

    // ---------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public ClassroomReponse classroom(Utilisateur moi, Long groupeId) {
        verifierLecture(moi, groupeId);
        return construire(moi, groupeId);
    }

    @Transactional(readOnly = true)
    public RessourceDetailReponse detail(Utilisateur moi, Long id) {
        Ressource ressource = trouverRessource(id);
        Long groupeId = ressource.getModule().getGroupeId();
        verifierLecture(moi, groupeId, RESSOURCE_INTROUVABLE);
        List<Ressource> toutes = ressourceDepot.duGroupe(groupeId);
        Set<Long> terminees = new HashSet<>(termineeDepot.terminees(moi.getId(), groupeId));
        int position = -1;
        for (int i = 0; i < toutes.size(); i++) {
            if (toutes.get(i).getId().equals(id)) {
                position = i;
            }
        }
        Ressource suivante = position >= 0 && position + 1 < toutes.size() ? toutes.get(position + 1) : null;
        List<RessourceResumeReponse> liees = toutes.stream()
                .filter(r -> r.getModule().getId().equals(ressource.getModule().getId()) && !r.getId().equals(id))
                .map(r -> resume(r, terminees)).toList();
        PersonneReponse referent = membreGroupeDepot.encadrement(groupeId, false).stream()
                .filter(m -> m.getRole() == RoleGroupe.FORMATEUR_REFERENT).findFirst()
                .map(m -> new PersonneReponse(m.getUtilisateur().getId(), m.getUtilisateur().getNom(),
                        m.getUtilisateur().getPrenom()))
                .orElse(null);
        return new RessourceDetailReponse(id, groupeId, ressource.getModule().getId(), ressource.getModule().getTitre(),
                ressource.getType(), ressource.getTitre(), ressource.getDescription(), ressource.getUrl(),
                ressource.getDureeMinutes(), ressource.getPages(),
                ressource.aUnPdf() ? "/ressources/" + id + "/pdf" : null,
                terminees.contains(id) ? TERMINE : A_VOIR, ressource.getDateAjout(), liees,
                suivante == null ? null : resume(suivante, terminees), referent);
    }

    /** Dernières ressources ajoutées (« Ajoutée il y a 2 jours »). */
    @Transactional(readOnly = true)
    public List<RessourceResumeReponse> recentes(Utilisateur moi, Long groupeId, int limite) {
        if (limite < 1 || limite > LIMITE_RECENTES_MAX) {
            throw new RequeteInvalideException("La limite doit être comprise entre 1 et 10.");
        }
        verifierLecture(moi, groupeId);
        Set<Long> terminees = new HashSet<>(termineeDepot.terminees(moi.getId(), groupeId));
        return ressourceDepot.recentes(groupeId, Limit.of(limite)).stream().map(r -> resume(r, terminees)).toList();
    }

    @Transactional(readOnly = true)
    public PdfTelecharge pdf(Utilisateur moi, Long id) {
        Ressource ressource = trouverRessource(id);
        verifierLecture(moi, ressource.getModule().getGroupeId(), RESSOURCE_INTROUVABLE);
        if (!ressource.aUnPdf()) {
            throw new RessourceIntrouvableException("Cette ressource n'a pas de PDF.");
        }
        String emplacement = ressource.getPdfEmplacement();
        return new PdfTelecharge(stockage.charger(emplacement), ressource.getPdfNomOrigine(), ressource.getPdfTaille(),
                emplacement.substring(0, emplacement.lastIndexOf('.')));
    }

    // ------------------------------------------------------------ progression

    /** « Marquer comme terminé » ; répété, il ne crée pas de doublon. Renvoie ma progression dans le parcours. */
    @Transactional
    public ProgressionReponse terminer(Utilisateur moi, Long id) {
        Ressource ressource = trouverRessource(id);
        Long groupeId = ressource.getModule().getGroupeId();
        verifierLecture(moi, groupeId, RESSOURCE_INTROUVABLE);
        termineeDepot.marquer(id, moi.getId());
        return progression(moi, groupeId);
    }

    @Transactional
    public ProgressionReponse annulerTerminee(Utilisateur moi, Long id) {
        Ressource ressource = trouverRessource(id);
        Long groupeId = ressource.getModule().getGroupeId();
        verifierLecture(moi, groupeId, RESSOURCE_INTROUVABLE);
        termineeDepot.annuler(id, moi.getId());
        return progression(moi, groupeId);
    }

    // ---------------------------------------------------------------- gestion

    /** Crée ou modifie le parcours du groupe. */
    @Transactional
    public ClassroomReponse definirParcours(Utilisateur moi, Long groupeId, ParcoursRequete requete) {
        verifierGestion(moi, groupeId);
        ParcoursGroupe parcours = parcoursDepot.findById(groupeId)
                .orElseGet(() -> new ParcoursGroupe(groupeId, requete.titre().trim(), null, maintenant()));
        parcours.setTitre(requete.titre().trim());
        parcours.setDescription(texte(requete.description()));
        parcoursDepot.save(parcours);
        return construire(moi, groupeId);
    }

    /** Supprime le parcours, ses modules, ses ressources, leurs fichiers (après validation) et la progression. */
    @Transactional
    public void supprimerParcours(Utilisateur moi, Long groupeId) {
        verifierGestion(moi, groupeId);
        if (!parcoursDepot.existsById(groupeId)) {
            throw new RessourceIntrouvableException("Ce groupe n'a pas de parcours Classroom.");
        }
        List<String> fichiers = ressourceDepot.fichiersDuGroupe(groupeId);
        parcoursDepot.supprimerAvecContenu(groupeId);
        fichiers.forEach(stockage::supprimerApresCommit);
        journal.info("Parcours Classroom supprimé : groupe {} ({} fichiers)", groupeId, fichiers.size());
        serviceJournal.tracer(ActionAdmin.PARCOURS_SUPPRIME, TypeCibleJournal.GROUPE, groupeId,
                Map.of("fichiers", fichiers.size()));
    }

    /** Ajoute un module à la fin ; crée le parcours s'il manque (titre : l'intitulé du groupe). */
    @Transactional
    public ModuleReponse ajouterModule(Utilisateur moi, Long groupeId, ModuleRequete requete) {
        Groupe groupe = verifierGestion(moi, groupeId);
        if (!parcoursDepot.existsById(groupeId)) {
            parcoursDepot.saveAndFlush(new ParcoursGroupe(groupeId, groupe.getIntitule(), null, maintenant()));
        }
        ModuleClassroom module = moduleDepot.save(new ModuleClassroom(groupeId, moduleDepot.dernierOrdre(groupeId) + 1,
                requete.titre().trim()));
        return new ModuleReponse(module.getId(), module.getOrdre(), module.getTitre(), A_VENIR, 0, 0, List.of());
    }

    @Transactional
    public ModuleReponse renommerModule(Utilisateur moi, Long moduleId, ModuleRequete requete) {
        ModuleClassroom module = trouverModule(moduleId);
        verifierGestion(moi, module.getGroupeId());
        module.setTitre(requete.titre().trim());
        return construire(moi, module.getGroupeId()).modules().stream()
                .filter(m -> m.id().equals(moduleId)).findFirst().orElseThrow();
    }

    /** Supprime le module, ses ressources, leurs fichiers (après validation) et la progression. */
    @Transactional
    public void supprimerModule(Utilisateur moi, Long moduleId) {
        ModuleClassroom module = trouverModule(moduleId);
        verifierGestion(moi, module.getGroupeId());
        List<String> fichiers = ressourceDepot.fichiersDuModule(moduleId);
        moduleDepot.supprimerAvecContenu(moduleId);
        fichiers.forEach(stockage::supprimerApresCommit);
    }

    /** Nouvel ordre des modules : la liste doit contenir exactement tous les modules du parcours. */
    @Transactional
    public ClassroomReponse ordonnerModules(Utilisateur moi, Long groupeId, List<Long> ids) {
        verifierGestion(moi, groupeId);
        List<ModuleClassroom> modules = moduleDepot.findByGroupeIdOrderByOrdreAscIdAsc(groupeId);
        Map<Long, ModuleClassroom> parId = new LinkedHashMap<>();
        modules.forEach(m -> parId.put(m.getId(), m));
        verifierListeComplete(parId.keySet(), ids, "modules");
        for (int i = 0; i < ids.size(); i++) {
            parId.get(ids.get(i)).setOrdre(i);
        }
        moduleDepot.flush();
        return construire(moi, groupeId);
    }

    /** Ajoute une ressource à la fin du module ; un PDF exige son fichier. */
    @Transactional
    public RessourceDetailReponse ajouterRessource(Utilisateur moi, Long moduleId, RessourceRequete requete,
            MultipartFile pdf) {
        ModuleClassroom module = trouverModule(moduleId);
        verifierGestion(moi, module.getGroupeId());
        boolean avecFichier = pdf != null && !pdf.isEmpty();
        if (requete.type() == TypeRessource.PDF && !avecFichier) {
            throw new RequeteInvalideException("Le fichier PDF est obligatoire pour une ressource PDF.");
        }
        Ressource ressource = new Ressource(module, ressourceDepot.dernierOrdre(moduleId) + 1, requete.type(),
                maintenant());
        appliquer(ressource, requete, avecFichier);
        if (avecFichier) {
            StockageClassroom.PdfStocke stocke = stockage.stocker(pdf);
            ressource.attacherPdf(stocke.nomOrigine(), stocke.taille(), stocke.emplacement());
        }
        ressourceDepot.saveAndFlush(ressource);
        evenements.publishEvent(new RessourceAjoutee(ressource.getId(), module.getGroupeId(), moi.getId()));
        journal.info("Ressource ajoutée : id {} (module {})", ressource.getId(), moduleId);
        return detail(moi, ressource.getId());
    }

    /** Modifie une ressource ; le type ne change pas ; un nouveau PDF remplace l'ancien (effacé après validation). */
    @Transactional
    public RessourceDetailReponse modifierRessource(Utilisateur moi, Long id, RessourceRequete requete,
            MultipartFile pdf) {
        Ressource ressource = trouverRessource(id);
        verifierGestion(moi, ressource.getModule().getGroupeId());
        if (requete.type() != ressource.getType()) {
            throw new RequeteInvalideException("Le type d'une ressource ne change pas.");
        }
        boolean avecFichier = pdf != null && !pdf.isEmpty();
        appliquer(ressource, requete, avecFichier);
        if (avecFichier) {
            String ancien = ressource.getPdfEmplacement();
            StockageClassroom.PdfStocke stocke = stockage.stocker(pdf);
            ressource.attacherPdf(stocke.nomOrigine(), stocke.taille(), stocke.emplacement());
            stockage.supprimerApresCommit(ancien);
        }
        ressourceDepot.flush();
        return detail(moi, id);
    }

    /** Supprime la ressource, son fichier (après validation) et la progression qui la concerne. */
    @Transactional
    public void supprimerRessource(Utilisateur moi, Long id) {
        Ressource ressource = trouverRessource(id);
        verifierGestion(moi, ressource.getModule().getGroupeId());
        String fichier = ressource.getPdfEmplacement();
        ressourceDepot.supprimerAvecProgression(id);
        stockage.supprimerApresCommit(fichier);
    }

    /** Nouvel ordre des ressources d'un module : la liste doit contenir exactement toutes ses ressources. */
    @Transactional
    public ClassroomReponse ordonnerRessources(Utilisateur moi, Long moduleId, List<Long> ids) {
        ModuleClassroom module = trouverModule(moduleId);
        verifierGestion(moi, module.getGroupeId());
        Map<Long, Ressource> parId = new LinkedHashMap<>();
        ressourceDepot.duModule(moduleId).forEach(r -> parId.put(r.getId(), r));
        verifierListeComplete(parId.keySet(), ids, "ressources du module");
        for (int i = 0; i < ids.size(); i++) {
            parId.get(ids.get(i)).setOrdre(i);
        }
        ressourceDepot.flush();
        return construire(moi, module.getGroupeId());
    }

    // ------------------------------------------------------- états et calculs

    /** Un module et ses ressources, pour le calcul des états. */
    record ModuleEtRessources(ModuleClassroom module, List<Ressource> ressources) {
    }

    /**
     * États des modules dans l'ordre : TERMINE si toutes ses ressources sont
     * terminées (et qu'il en a) ; le premier module non terminé est EN_COURS ; les
     * suivants, et un module vide, sont A_VENIR.
     */
    static List<String> etats(List<ModuleEtRessources> modules, Set<Long> terminees) {
        List<String> etats = new ArrayList<>();
        boolean enCoursDonne = false;
        for (ModuleEtRessources m : modules) {
            boolean vide = m.ressources().isEmpty();
            boolean fini = !vide && m.ressources().stream().allMatch(r -> terminees.contains(r.getId()));
            if (fini) {
                etats.add(TERMINE);
            } else if (!vide && !enCoursDonne) {
                etats.add(EN_COURS);
                enCoursDonne = true;
            } else {
                etats.add(A_VENIR);
            }
        }
        return etats;
    }

    /** Prochaine ressource : la première non terminée, dans l'ordre des modules puis des ressources. */
    static Ressource prochaine(List<ModuleEtRessources> modules, Set<Long> terminees) {
        return modules.stream().flatMap(m -> m.ressources().stream())
                .filter(r -> !terminees.contains(r.getId())).findFirst().orElse(null);
    }

    static int pourcentage(long terminees, long total) {
        return total == 0 ? 0 : (int) Math.round(terminees * 100.0 / total);
    }

    private ClassroomReponse construire(Utilisateur moi, Long groupeId) {
        ParcoursGroupe parcours = parcoursDepot.findById(groupeId).orElse(null);
        List<ModuleEtRessources> modules = modulesEtRessources(groupeId);
        Set<Long> terminees = new HashSet<>(termineeDepot.terminees(moi.getId(), groupeId));
        List<String> etats = etats(modules, terminees);
        List<ModuleReponse> reponses = new ArrayList<>();
        long total = 0;
        long faites = 0;
        for (int i = 0; i < modules.size(); i++) {
            ModuleEtRessources m = modules.get(i);
            long faitesModule = m.ressources().stream().filter(r -> terminees.contains(r.getId())).count();
            total += m.ressources().size();
            faites += faitesModule;
            reponses.add(new ModuleReponse(m.module().getId(), m.module().getOrdre(), m.module().getTitre(), etats.get(i),
                    faitesModule, m.ressources().size(),
                    m.ressources().stream().map(r -> resume(r, terminees)).toList()));
        }
        Ressource prochaine = prochaine(modules, terminees);
        return new ClassroomReponse(groupeId,
                parcours == null ? null : new ClassroomReponse.Parcours(parcours.getTitre(), parcours.getDescription()),
                new ProgressionReponse(faites, total, pourcentage(faites, total)),
                prochaine == null ? null : resume(prochaine, terminees), reponses);
    }

    private ProgressionReponse progression(Utilisateur moi, Long groupeId) {
        return construire(moi, groupeId).progression();
    }

    /** Modules du parcours avec leurs ressources, en deux requêtes. */
    private List<ModuleEtRessources> modulesEtRessources(Long groupeId) {
        Map<Long, List<Ressource>> parModule = new LinkedHashMap<>();
        for (Ressource ressource : ressourceDepot.duGroupe(groupeId)) {
            parModule.computeIfAbsent(ressource.getModule().getId(), cle -> new ArrayList<>()).add(ressource);
        }
        return moduleDepot.findByGroupeIdOrderByOrdreAscIdAsc(groupeId).stream()
                .map(m -> new ModuleEtRessources(m, parModule.getOrDefault(m.getId(), List.of()))).toList();
    }

    private static RessourceResumeReponse resume(Ressource ressource, Set<Long> terminees) {
        return new RessourceResumeReponse(ressource.getId(), ressource.getModule().getId(), ressource.getType(),
                ressource.getTitre(), ressource.getDureeMinutes(), ressource.getPages(),
                terminees.contains(ressource.getId()) ? TERMINE : A_VOIR, ressource.getDateAjout());
    }

    // ---------------------------------------------------------------- règles

    private void appliquer(Ressource ressource, RessourceRequete requete, boolean avecFichier) {
        String url = texte(requete.url());
        if (requete.type() == TypeRessource.PDF) {
            if (url != null) {
                throw new RequeteInvalideException("Une ressource PDF n'a pas d'adresse : envoyez le fichier.");
            }
        } else {
            if (avecFichier) {
                throw new RequeteInvalideException("Seule une ressource PDF a un fichier.");
            }
            if (url == null || !estUnLienHttps(url)) {
                throw new RequeteInvalideException("L'adresse doit être un lien https valide.");
            }
        }
        ressource.setTitre(requete.titre().trim());
        ressource.setDescription(texte(requete.description()));
        ressource.setUrl(requete.type() == TypeRessource.PDF ? null : url);
        ressource.setDureeMinutes(requete.type() == TypeRessource.VIDEO ? requete.dureeMinutes() : null);
        ressource.setPages(requete.type() == TypeRessource.PDF ? requete.pages() : null);
    }

    private static void verifierListeComplete(Set<Long> existants, List<Long> ids, String quoi) {
        if (ids.size() != existants.size() || !new HashSet<>(ids).equals(existants)) {
            throw new RequeteInvalideException("La liste doit contenir exactement tous les " + quoi + ", une fois chacun.");
        }
    }

    /** Lecture : membre du groupe ou administrateur ; 404 sinon (on ne révèle pas le groupe). */
    private Groupe verifierLecture(Utilisateur moi, Long groupeId) {
        return verifierLecture(moi, groupeId, "Groupe introuvable.");
    }

    /** Même règle ; message du 404 identique à celui d'un élément qui n'existe pas. */
    private Groupe verifierLecture(Utilisateur moi, Long groupeId, String messageIntrouvable) {
        Groupe groupe = groupeDepot.findById(groupeId)
                .orElseThrow(() -> new RessourceIntrouvableException(messageIntrouvable));
        if (moi.getRole() != Role.ADMIN && !membreGroupeDepot.existsById(new MembreGroupeId(groupeId, moi.getId()))) {
            throw new RessourceIntrouvableException(messageIntrouvable);
        }
        return groupe;
    }

    /** Gestion : administrateur, ou formateur (référent) du groupe ; 403 pour un autre membre. */
    private Groupe verifierGestion(Utilisateur moi, Long groupeId) {
        Groupe groupe = verifierLecture(moi, groupeId);
        if (moi.getRole() == Role.ADMIN) {
            return groupe;
        }
        RoleGroupe role = membreGroupeDepot.findById(new MembreGroupeId(groupeId, moi.getId()))
                .map(MembreGroupe::getRole).orElse(null);
        if (!ROLES_GESTION.contains(role)) {
            throw new AccesRefuseException("Seuls l'administrateur et les formateurs du groupe gèrent le Classroom.");
        }
        return groupe;
    }

    private Ressource trouverRessource(Long id) {
        return ressourceDepot.trouver(id).orElseThrow(() -> new RessourceIntrouvableException(RESSOURCE_INTROUVABLE));
    }

    private ModuleClassroom trouverModule(Long id) {
        return moduleDepot.findById(id).orElseThrow(() -> new RessourceIntrouvableException("Module introuvable."));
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
