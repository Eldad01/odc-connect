package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ParticipantCreationRequete;
import com.odc.backend.dto.VerificationPeriodeRequete;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.EcritureLotsParticipants;
import com.odc.backend.service.ServiceComptesParticipants;
import com.odc.backend.service.ServiceEmailProvisoire;
import com.odc.backend.service.ServiceMotDePasse;
import com.odc.backend.service.ServiceNotification;
import com.odc.backend.service.ServiceParticipant;
import com.odc.backend.service.ServiceVerificationPeriodes;

/**
 * Lot 11 ter, avec de vraies transactions validées ou annulées : chacun des 8
 * envois d'e-mail part seulement après la validation, en arrière-plan, avec des
 * données lues avant la validation ; une action annulée n'envoie rien.
 * <p>
 * Le vrai service provisoire est observé : chaque envoi relit, dans le fil
 * d'arrière-plan, tout ce que ServiceEmailReel utilise (adresse, prénom, offre,
 * formation…). Une donnée non chargée provoquerait une erreur de chargement,
 * relevée dans {@code erreurs}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@AncienComportement // lot 13 : groupes de messagerie et e-mails d'offres activés
class EmailsApresValidationTest {

    private static final String PREFIXE = "av.";
    private static final String CHEF = "av.chef@exemple.com";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager gestionnaire;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private ParcoursDepot parcoursDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private com.odc.backend.depot.PeriodeParcoursDepot periodeDepot;
    @Autowired
    private com.odc.backend.service.ServiceEmail serviceEmail;
    @Autowired
    private ServiceParticipant serviceParticipant;
    @Autowired
    private ServiceComptesParticipants serviceComptes;
    @Autowired
    private ServiceMotDePasse serviceMotDePasse;
    @Autowired
    private ServiceNotification serviceNotification;
    @Autowired
    private ServiceVerificationPeriodes serviceVerification;

    @MockitoSpyBean
    private ServiceEmailProvisoire envoi;
    @MockitoSpyBean
    private EcritureLotsParticipants ecriture;

    private final Queue<String> lus = new ConcurrentLinkedQueue<>();
    private final Queue<Throwable> erreurs = new ConcurrentLinkedQueue<>();
    private Thread filDuTest;
    private Utilisateur chef;
    private Formation formation;

    @BeforeEach
    void preparer() {
        nettoyer();
        filDuTest = Thread.currentThread();
        chef = utilisateurDepot.save(new Utilisateur("Admin", "Chef", CHEF, Role.ADMIN, StatutCompte.ACTIF));
        formation = formationDepot.save(new Formation("AV Développement web"));
        Answer<Object> lecture = this::lireEtEnvoyer;
        doAnswer(lecture).when(envoi).envoyerInvitation(any(), any());
        doAnswer(lecture).when(envoi).envoyerReinitialisationParAdministrateur(any(), any());
        doAnswer(lecture).when(envoi).envoyerMotDePasseOublie(any(), any());
        doAnswer(lecture).when(envoi).envoyerNouvelleOffre(any(), any());
        doAnswer(lecture).when(envoi).envoyerRappel(any(), any());
        doAnswer(lecture).when(envoi).reponseVerification(any(), any());
    }

    @AfterEach
    void nettoyer() {
        String comptes = "(SELECT id FROM utilisateur WHERE email LIKE 'av.%')";
        jdbc.update("DELETE FROM notification WHERE participant_id IN " + comptes
                + " OR offre_id IN (SELECT id FROM offre WHERE titre LIKE 'AV %')");
        jdbc.update("DELETE FROM periode_parcours WHERE parcours_id IN (SELECT id FROM parcours "
                + "WHERE participant_id IN " + comptes + ")");
        jdbc.update("DELETE FROM parcours WHERE participant_id IN " + comptes);
        jdbc.update("DELETE FROM offre_formation WHERE offre_id IN (SELECT id FROM offre WHERE titre LIKE 'AV %')");
        jdbc.update("DELETE FROM offre WHERE titre LIKE 'AV %'");
        jdbc.update("DELETE FROM journal_admin WHERE admin_id IN " + comptes);
        jdbc.update("DELETE FROM utilisateur WHERE email LIKE 'av.%'");
        jdbc.update("DELETE FROM formation WHERE intitule LIKE 'AV %'");
    }

    // ------------------------------------------------------------ les 8 envois

    @Test
    void inscriptionDUnParticipant() throws Exception {
        dansUneTransaction(false, () -> serviceParticipant.inscrire(new ParticipantCreationRequete("Kaboré", "Awa",
                "av.annule@exemple.com", formation.getId(), StatutParcours.TERMINEE)));
        dansUneTransaction(true, () -> serviceParticipant.inscrire(new ParticipantCreationRequete("Kaboré", "Awa",
                "av.awa@exemple.com", formation.getId(), StatutParcours.TERMINEE)));

        envoiUnique("envoyerInvitation|av.awa@exemple.com|Awa|http://");
        aucunEnvoi("av.annule@exemple.com");
    }

    @Test
    void renvoiDInvitation() throws Exception {
        Utilisateur awa = compte("awa", StatutCompte.INVITATION_ENVOYEE);

        dansUneTransaction(false, () -> serviceComptes.renvoyerInvitation(awa.getId()));
        aucunEnvoi("av.awa@exemple.com");
        dansUneTransaction(true, () -> serviceComptes.renvoyerInvitation(awa.getId()));

        envoiUnique("envoyerInvitation|av.awa@exemple.com|Awa|http://");
    }

    @Test
    void reinitialisationParLAdministrateur() throws Exception {
        Utilisateur awa = compte("awa", StatutCompte.ACTIF);

        dansUneTransaction(false, () -> serviceComptes.reinitialiserMotDePasse(awa.getId()));
        aucunEnvoi("av.awa@exemple.com");
        dansUneTransaction(true, () -> serviceComptes.reinitialiserMotDePasse(awa.getId()));

        envoiUnique("envoyerReinitialisationParAdministrateur|av.awa@exemple.com|Awa|http://");
    }

    @Test
    void motDePasseOublie() throws Exception {
        compte("awa", StatutCompte.ACTIF);

        dansUneTransaction(false, () -> serviceMotDePasse.demanderReinitialisation("av.awa@exemple.com"));
        aucunEnvoi("av.awa@exemple.com");
        dansUneTransaction(true, () -> serviceMotDePasse.demanderReinitialisation("av.awa@exemple.com"));

        envoiUnique("envoyerMotDePasseOublie|av.awa@exemple.com|Awa|http://");
    }

    @Test
    void nouvelleOffre() throws Exception {
        Utilisateur awa = compte("awa", StatutCompte.ACTIF);
        periode(awa, true);
        Offre offre = offre("AV Stage Java", null);

        dansUneTransaction(false, () -> serviceNotification.notifierNouvelleOffre(offre.getId()));
        aucunEnvoi("av.awa@exemple.com");
        dansUneTransaction(true, () -> serviceNotification.notifierNouvelleOffre(offre.getId()));

        envoiUnique("envoyerNouvelleOffre|av.awa@exemple.com|Awa|AV Stage Java|Orange");
    }

    @Test
    void rappelDOffre() throws Exception {
        Utilisateur awa = compte("awa", StatutCompte.ACTIF);
        periode(awa, true);
        offre("AV Stage Kotlin", LocalDateTime.now().plusHours(10));

        dansUneTransaction(false, () -> serviceNotification.envoyerRappels(LocalDateTime.now()));
        aucunEnvoi("av.awa@exemple.com");
        dansUneTransaction(true, () -> serviceNotification.envoyerRappels(LocalDateTime.now()));

        envoiUnique("envoyerRappel|av.awa@exemple.com|Awa|AV Stage Kotlin|Orange");
    }

    @Test
    void resultatDeVerificationAvecUneFormationNonChargeeAuDepart() throws Exception {
        Utilisateur awa = compte("awa", StatutCompte.ACTIF);
        Long periodeId = periode(awa, false);
        Principal admin = () -> CHEF;

        dansUneTransaction(false, () -> serviceVerification.verifier(admin, periodeId,
                new VerificationPeriodeRequete(StatutVerification.VALIDE, null)));
        aucunEnvoi("av.awa@exemple.com");
        dansUneTransaction(true, () -> serviceVerification.verifier(admin, periodeId,
                new VerificationPeriodeRequete(StatutVerification.REFUSE, "Attestation illisible.")));

        envoiUnique("reponseVerification|av.awa@exemple.com|Awa|AV Développement web|REFUSE|Attestation illisible.|"
                + "2024-01-01");
    }

    @Test
    void desDonneesNonChargeesAuDepartSontLuesAvantLaValidation() throws Exception {
        Utilisateur awa = compte("awa", StatutCompte.ACTIF);
        Long periodeId = periode(awa, false);

        dansUneTransaction(true, () -> {
            Utilisateur nonCharge = utilisateurDepot.getReferenceById(awa.getId());
            PeriodeParcours periode = periodeDepot.findById(periodeId).orElseThrow();
            assertThat(org.hibernate.Hibernate.isInitialized(nonCharge)).isFalse();
            assertThat(org.hibernate.Hibernate.isInitialized(periode.getParcours())).isFalse();
            serviceEmail.envoyerInvitation(nonCharge, "http://lien");
            serviceEmail.reponseVerification(nonCharge, periode);
        });

        envoiUnique("envoyerInvitation|av.awa@exemple.com|Awa|http://lien");
        envoiUnique("reponseVerification|av.awa@exemple.com|Awa|AV Développement web|EN_ATTENTE");
    }

    // ------------------------------------------------------------ importation

    @Test
    void importationReussieUnEMailParInscritEtLaReponseNAttendPasLesEnvois() throws Exception {
        CountDownLatch liberation = new CountDownLatch(1);
        doAnswer(appel -> {
            Object resultat = lireEtEnvoyer(appel);
            liberation.await(30, TimeUnit.SECONDS);
            return resultat;
        }).when(envoi).envoyerInvitation(any(), any());

        long debut = System.nanoTime();
        importer(450).andExpect(status().isOk());
        long dureeMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - debut);
        int envoyesALaReponse = envoyes("envoyerInvitation|av.imp").size();
        liberation.countDown();

        assertThat(dureeMs).isLessThan(20_000);
        assertThat(envoyesALaReponse).isLessThan(450);
        attendre(() -> envoyes("envoyerInvitation|av.imp").size() == 450);
        assertThat(envoyes("envoyerInvitation|av.imp")).doesNotHaveDuplicates();
        assertThat(erreurs).isEmpty();
    }

    @Test
    void importationAnnuleeAuTroisiemeLotAucunEMail() throws Exception {
        doCallRealMethod().doCallRealMethod().doThrow(new IllegalStateException("Panne au 3e lot"))
                .when(ecriture).insererParcoursEtPeriodes(anyList());

        importer(450).andExpect(status().isInternalServerError());

        Thread.sleep(1500);
        assertThat(lus).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM utilisateur WHERE email LIKE 'av.imp%'", Long.class))
                .isZero();
    }

    // ------------------------------------------------------------ panne d'envoi

    @Test
    void unePanneDEnvoiApresLaValidationNAnnulePasLAction() throws Exception {
        doAnswer(appel -> {
            lireEtEnvoyer(appel);
            throw new IllegalStateException("SMTP en panne");
        }).when(envoi).envoyerInvitation(any(), any());

        dansUneTransaction(true, () -> serviceParticipant.inscrire(new ParticipantCreationRequete("Kaboré", "Awa",
                "av.awa@exemple.com", formation.getId(), StatutParcours.TERMINEE)));

        envoiUnique("envoyerInvitation|av.awa@exemple.com|Awa|http://");
        assertThat(utilisateurDepot.findByEmailIgnoreCase("av.awa@exemple.com")).isPresent();
    }

    // ------------------------------------------------------------ outils

    /**
     * Relève, dans le fil d'arrière-plan, tout ce que le vrai service Gmail lit,
     * vérifie qu'on est hors transaction et dans un autre fil, puis appelle la
     * vraie méthode (journal provisoire).
     */
    private Object lireEtEnvoyer(InvocationOnMock appel) throws Throwable {
        try {
            if (Thread.currentThread() == filDuTest) {
                throw new AssertionError("Envoi dans le fil de la requête, pas en arrière-plan");
            }
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError("Envoi pendant une transaction, pas après la validation");
            }
            // Laisse à la transaction le temps de se fermer complètement : toute donnée
            // non chargée avant la validation provoquerait alors une erreur de chargement.
            Thread.sleep(100);
            List<String> valeurs = new ArrayList<>();
            valeurs.add(appel.getMethod().getName());
            for (Object argument : appel.getArguments()) {
                if (argument instanceof Utilisateur utilisateur) {
                    valeurs.add(utilisateur.getEmail());
                    valeurs.add(utilisateur.getPrenom());
                } else if (argument instanceof Offre offre) {
                    valeurs.add(offre.getTitre());
                    valeurs.add(offre.getOrganisation());
                } else if (argument instanceof PeriodeParcours periode) {
                    valeurs.add(periode.getParcours().getFormation().getIntitule());
                    valeurs.add(String.valueOf(periode.getVerification()));
                    valeurs.add(String.valueOf(periode.getMotifRefus()));
                    valeurs.add(String.valueOf(periode.getDateDebut()));
                } else {
                    valeurs.add(String.valueOf(argument));
                }
            }
            lus.add(String.join("|", valeurs));
        } catch (Throwable erreur) {
            erreurs.add(erreur);
            throw erreur;
        }
        return appel.callRealMethod();
    }

    private void dansUneTransaction(boolean valider, Runnable action) {
        new TransactionTemplate(gestionnaire).executeWithoutResult(statut -> {
            action.run();
            if (!valider) {
                statut.setRollbackOnly();
            }
        });
    }

    private void envoiUnique(String debut) throws InterruptedException {
        attendre(() -> !envoyes(debut).isEmpty() || !erreurs.isEmpty());
        Thread.sleep(300);
        assertThat(erreurs).isEmpty();
        assertThat(envoyes(debut)).hasSize(1);
    }

    private void aucunEnvoi(String email) throws InterruptedException {
        Thread.sleep(1000);
        assertThat(lus).noneMatch(ligne -> ligne.contains(email));
    }

    private List<String> envoyes(String debut) {
        return lus.stream().filter(ligne -> ligne.startsWith(debut)).toList();
    }

    private static void attendre(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long fin = System.currentTimeMillis() + 30_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > fin) {
                throw new AssertionError("Délai dépassé en attendant les e-mails");
            }
            Thread.sleep(50);
        }
    }

    private org.springframework.test.web.servlet.ResultActions importer(int lignes) throws Exception {
        StringBuilder csv = new StringBuilder("nom;prenom;email;formation;statut\n");
        for (int i = 1; i <= lignes; i++) {
            csv.append("Nom;Prenom").append(i).append(";av.imp").append(i).append("@exemple.com;")
                    .append(formation.getIntitule()).append(";TERMINEE\n");
        }
        return mockMvc.perform(multipart("/participants/importation")
                .file(new MockMultipartFile("fichier", "participants.csv", "text/csv",
                        csv.toString().getBytes(StandardCharsets.UTF_8)))
                .with(jwt().jwt(jeton -> jeton.subject(CHEF).claim("role", "ADMIN"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private Utilisateur compte(String prenom, StatutCompte statut) {
        String nom = Character.toUpperCase(prenom.charAt(0)) + prenom.substring(1);
        return utilisateurDepot.save(new Utilisateur("Kaboré", nom, PREFIXE + prenom + "@exemple.com",
                Role.PARTICIPANT, statut));
    }

    private Long periode(Utilisateur participant, boolean validee) {
        Parcours parcours = new Parcours(participant, formation);
        PeriodeParcours periode = parcours.ajouterPeriode(StatutParcours.TERMINEE, LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 6, 30), true);
        if (validee) {
            periode.valider();
        }
        parcoursDepot.save(parcours);
        return jdbc.queryForObject("SELECT pp.id FROM periode_parcours pp JOIN parcours p ON p.id = pp.parcours_id "
                + "WHERE p.participant_id = ?", Long.class, participant.getId());
    }

    private Offre offre(String titre, LocalDateTime dateLimite) {
        Offre offre = new Offre(titre, "Orange", "STAGE", "Description", "Java", "rh@exemple.com", chef);
        offre.setDateLimite(dateLimite);
        offre.getFormations().add(formation);
        return offreDepot.saveAndFlush(offre);
    }
}
