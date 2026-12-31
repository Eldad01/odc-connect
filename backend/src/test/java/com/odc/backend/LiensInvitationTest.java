package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

import jakarta.servlet.http.Cookie;

/**
 * Liens d'invitation (V14) : jeton jamais en clair, états 404/410, inscription
 * publique (contrôles, doublons, connexion automatique), rejoindre un groupe,
 * droits de l'administrateur et limite par adresse IP.
 */
@ExtendWith(OutputCaptureExtension.class)
class LiensInvitationTest extends BaseMessagerieTest {

    private static final AtomicInteger PROCHAINE_IP = new AtomicInteger(1);

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;

    // ------------------------------------------------------------ outils

    /** Une adresse IP différente pour chaque requête publique, pour ne pas toucher la limite par IP. */
    private static RequestPostProcessor nouvelleIp() {
        int n = PROCHAINE_IP.getAndIncrement();
        return ip("198.51." + (n / 250) + "." + (n % 250 + 1));
    }

    private static RequestPostProcessor ip(String adresse) {
        return requete -> {
            requete.setRemoteAddr(adresse);
            return requete;
        };
    }

    private Groupe groupe() {
        return groupeDepot.saveAndFlush(new Groupe(formation("Développement web LI"), "Full Stack 2026 LI", null,
                LocalDateTime.now()));
    }

    /** Crée un lien et renvoie son jeton, lu dans l'adresse renvoyée une seule fois. */
    private String lien(Utilisateur admin, Groupe groupe, String extra) throws Exception {
        String reponse = mockMvc.perform(post("/invitations/liens").with(connecte(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"groupeId\":" + groupe.getId() + ",\"statutFormation\":\"TERMINEE\",\"type\":\"CAMPAGNE\","
                        + "\"dureeJours\":7" + (extra.isEmpty() ? "" : "," + extra) + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String url = com.jayway.jsonpath.JsonPath.read(reponse, "$.url");
        assertThat(url).startsWith("http://localhost:4200/inscription#jeton=");
        return url.substring(url.indexOf("#jeton=") + 7);
    }

    private ResultActions verifier(String jeton) throws Exception {
        return mockMvc.perform(post("/invitations/verification").with(nouvelleIp())
                .contentType(MediaType.APPLICATION_JSON).content("{\"jeton\":\"" + jeton + "\"}"));
    }

    private ResultActions inscrire(String jeton, String email, String telephone, String motDePasse, boolean charte)
            throws Exception {
        return mockMvc.perform(post("/invitations/inscription").with(nouvelleIp())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"" + jeton + "\",\"prenom\":\"Awa\",\"nom\":\"Traoré\",\"email\":\"" + email
                        + "\",\"telephone\":\"" + telephone + "\",\"motDePasse\":\"" + motDePasse
                        + "\",\"charteAcceptee\":" + charte + "}"));
    }

    // ---------------------------------------------------------------- jeton

    @Test
    void leJetonNEstJamaisEnClairNiEnBaseNiDansLesJournaux(CapturedOutput sortie) throws Exception {
        Utilisateur admin = admin("Admin");
        Groupe groupe = groupe();
        String jeton = lien(admin, groupe, "");
        assertThat(jeton).hasSizeGreaterThanOrEqualTo(43); // 32 octets en Base64 URL : 256 bits

        verifier(jeton).andExpect(status().isOk());
        inscrire(jeton, "awa.li@exemple.com", "+22670111111", "motdepasse", true).andExpect(status().isCreated());
        synchroniser();

        List<Map<String, Object>> lignes = jdbc.queryForList("SELECT * FROM lien_invitation");
        assertThat(lignes).hasSize(1);
        assertThat(lignes.get(0).values()).noneMatch(valeur -> valeur != null && valeur.toString().contains(jeton));
        assertThat(lignes.get(0).get("suffixe")).isEqualTo(jeton.substring(jeton.length() - 3));
        mockMvc.perform(get("/invitations/liens").with(connecte(admin)))
                .andExpect(jsonPath("$.content[0].suffixe").value(jeton.substring(jeton.length() - 3)))
                .andExpect(jsonPath("$.content[0].url").doesNotExist());
        assertThat(sortie.getAll()).doesNotContain(jeton);
    }

    // ---------------------------------------------------------- vérification

    @Test
    void laVerificationDonneLeGroupeEtLeTempsRestant() throws Exception {
        Groupe groupe = groupe();
        String jeton = lien(admin("Admin"), groupe, "\"emailInvite\":\"Invite@Exemple.com\"");

        verifier(jeton)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupe.intitule").value("Full Stack 2026 LI"))
                .andExpect(jsonPath("$.formation.intitule").value("Développement web LI"))
                .andExpect(jsonPath("$.statutFormation").value("TERMINEE"))
                .andExpect(jsonPath("$.emailImpose").value("invite@exemple.com"))
                .andExpect(jsonPath("$.secondesRestantes").value(org.hamcrest.Matchers.greaterThan(6 * 24 * 3600)));
        verifier("jeton-inconnu").andExpect(status().isNotFound());
    }

    @Test
    void unLienExpireRevoqueOuEpuiseRepond410() throws Exception {
        Utilisateur admin = admin("Admin");
        Groupe groupe = groupe();
        String expire = lien(admin, groupe, "");
        String revoque = lien(admin, groupe, "");
        String epuise = lien(admin, groupe, "\"utilisationsMax\":1");
        jdbc.update("UPDATE lien_invitation SET date_expiration = ? WHERE suffixe = ?",
                LocalDateTime.now().minusMinutes(1), expire.substring(expire.length() - 3));
        Long idRevoque = jdbc.queryForObject("SELECT id FROM lien_invitation WHERE suffixe = ?", Long.class,
                revoque.substring(revoque.length() - 3));
        mockMvc.perform(post("/invitations/liens/{id}/revocation", idRevoque).with(connecte(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etat").value("REVOQUE"));
        inscrire(epuise, "premier@exemple.com", "+22670222222", "motdepasse", true).andExpect(status().isCreated());
        synchroniser();

        verifier(expire).andExpect(status().isGone()).andExpect(jsonPath("$.message").value("Ce lien d'invitation a expiré."));
        verifier(revoque).andExpect(status().isGone())
                .andExpect(jsonPath("$.message").value("Ce lien d'invitation a été révoqué."));
        verifier(epuise).andExpect(status().isGone());
        inscrire(epuise, "second@exemple.com", "+22670333333", "motdepasse", true).andExpect(status().isGone());
        mockMvc.perform(get("/invitations/liens").param("etat", "EPUISE").with(connecte(admin)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].utilisations").value(1))
                .andExpect(jsonPath("$.content[0].utilisationsMax").value(1));
        mockMvc.perform(get("/invitations/liens").param("etat", "ACTIF").with(connecte(admin)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    // ------------------------------------------------------------ inscription

    @Test
    void lInscriptionCreeUnCompteMembreAvecSaFormationEtConnecteLaPersonne() throws Exception {
        Groupe groupe = groupe();
        String jeton = lien(admin("Admin"), groupe, "");

        MvcResult resultat = inscrire(jeton, "Awa.Nouvelle@Exemple.com", "+226 70 44 44 44", "motdepasse", true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.jetonAcces").exists())
                .andExpect(cookie().exists("jeton_renouvellement"))
                .andExpect(cookie().httpOnly("jeton_renouvellement", true))
                // Lot 14 : session courte, comme « Se souvenir de moi » décoché (cookie de session)
                .andExpect(cookie().maxAge("jeton_renouvellement", -1))
                .andReturn();
        synchroniser();

        Utilisateur compte = utilisateurDepot.findByEmailIgnoreCase("awa.nouvelle@exemple.com").orElseThrow();
        assertThat(compte.getStatut()).isEqualTo(StatutCompte.ACTIF);
        assertThat(compte.getTelephone()).isEqualTo("+22670444444");
        assertThat(compte.getDateAcceptationCharte()).isNotNull();
        assertThat(compte.getLienInvitationId()).isNotNull();
        assertThat(membreDepot.findById(new MembreGroupeId(groupe.getId(), compte.getId())))
                .get().extracting(m -> m.getRole()).isEqualTo(RoleGroupe.MEMBRE);
        assertThat(jdbc.queryForObject("SELECT pp.verification || ':' || pp.statut FROM periode_parcours pp "
                + "JOIN parcours p ON p.id = pp.parcours_id WHERE p.participant_id = ?", String.class, compte.getId()))
                .isEqualTo("VALIDE:TERMINEE");
        assertThat(jdbc.queryForObject("SELECT utilisations FROM lien_invitation", Integer.class)).isEqualTo(1);

        // La session marche : le cookie renouvelle le jeton, et le compte voit sa formation validée
        Cookie cookie = resultat.getResponse().getCookie("jeton_renouvellement");
        mockMvc.perform(post("/auth/renouvellement").cookie(cookie)).andExpect(status().isOk());
        mockMvc.perform(get("/membres/{id}", compte.getId()).with(connecte(compte)))
                .andExpect(jsonPath("$.formationsValidees[0].intitule").value("Développement web LI"));
    }

    @Test
    void lesChampsDeLInscriptionSontControles() throws Exception {
        Utilisateur existant = participant("Moussa");
        existant.setTelephone("+22670555555");
        utilisateurDepot.saveAndFlush(existant);
        Groupe groupe = groupe();
        Utilisateur admin = admin("Admin");
        String jeton = lien(admin, groupe, "");
        String reserve = lien(admin, groupe, "\"emailInvite\":\"invite@exemple.com\"");

        inscrire(jeton, "neuf@exemple.com", "+22670666666", "motdepasse", false)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Vous devez accepter la charte de la communauté."));
        inscrire(jeton, "neuf@exemple.com", "", "motdepasse", true).andExpect(status().isBadRequest());
        inscrire(jeton, "neuf@exemple.com", "77-12", "motdepasse", true).andExpect(status().isBadRequest());
        inscrire(jeton, "neuf@exemple.com", "+22670666666", "court", true).andExpect(status().isBadRequest());
        inscrire(jeton, "MOUSSA@exemple.com", "+22670666666", "motdepasse", true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Un compte existe déjà avec cette adresse : connectez-vous."));
        inscrire(jeton, "neuf@exemple.com", "+226 70 55 55 55", "motdepasse", true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Ce numéro de téléphone est déjà utilisé."));
        inscrire(reserve, "autre@exemple.com", "+22670666666", "motdepasse", true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ce lien d'invitation est réservé à une autre adresse e-mail."));
        inscrire(reserve, "Invite@exemple.com", "+22670666666", "motdepasse", true).andExpect(status().isCreated());
        synchroniser();
        assertThat(jdbc.queryForObject("SELECT sum(utilisations) FROM lien_invitation", Integer.class)).isEqualTo(1);
    }

    // ---------------------------------------------------------- rejoindre

    @Test
    void unMembreExistantRejointLeGroupeSansDoublon() throws Exception {
        Utilisateur admin = admin("Admin");
        Groupe groupe = groupe();
        Utilisateur awa = participant("Awa");
        String jeton = lien(admin, groupe, "");
        String reserve = lien(admin, groupe, "\"emailInvite\":\"quelquun@exemple.com\"");

        mockMvc.perform(post("/invitations/rejoindre").contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"" + jeton + "\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/invitations/rejoindre").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"" + reserve + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/invitations/rejoindre").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"" + jeton + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupe.intitule").value("Full Stack 2026 LI"))
                .andExpect(jsonPath("$.dejaMembre").value(false));
        mockMvc.perform(post("/invitations/rejoindre").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"" + jeton + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dejaMembre").value(true));
        synchroniser();
        assertThat(membreDepot.existsById(new MembreGroupeId(groupe.getId(), awa.getId()))).isTrue();
        assertThat(jdbc.queryForObject("SELECT sum(utilisations) FROM lien_invitation", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM parcours WHERE participant_id = ?", Long.class,
                awa.getId())).isEqualTo(1);
    }

    // ------------------------------------------------------------- admin

    @Test
    void seulLAdministrateurGereLesLiensEtIndividuelVautUnParDefaut() throws Exception {
        Utilisateur admin = admin("Admin");
        Utilisateur awa = participant("Awa");
        Groupe groupe = groupe();
        String corps = "{\"groupeId\":" + groupe.getId() + ",\"statutFormation\":\"EN_COURS\",\"type\":\"INDIVIDUEL\","
                + "\"dureeJours\":3}";

        mockMvc.perform(post("/invitations/liens").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content(corps)).andExpect(status().isForbidden());
        mockMvc.perform(get("/invitations/liens").with(connecte(awa))).andExpect(status().isForbidden());
        mockMvc.perform(post("/invitations/liens/1/revocation").with(connecte(awa))).andExpect(status().isForbidden());

        mockMvc.perform(post("/invitations/liens").with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(corps))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lien.utilisationsMax").value(1))
                .andExpect(jsonPath("$.lien.etat").value("ACTIF"))
                .andExpect(jsonPath("$.lien.creePar.email").doesNotExist());
        mockMvc.perform(post("/invitations/liens").with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(corps.replace("}", ",\"utilisationsMax\":10}")))
                .andExpect(jsonPath("$.lien.utilisationsMax").value(10));
        mockMvc.perform(post("/invitations/liens").with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(corps.replace("\"dureeJours\":3", "\"dureeJours\":31")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/invitations/liens").with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(corps.replace("\"groupeId\":" + groupe.getId(), "\"groupeId\":999999")))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------- limite par adresse

    @Test
    void auDelaDeVingtRequetesParMinuteLaMemeAdresseRecoit429() throws Exception {
        String adresse = "203.0.113.77";
        for (int i = 0; i < 20; i++) {
            mockMvc.perform(post("/invitations/verification").with(ip(adresse)).header("X-Real-IP", "10.9.9." + i)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"jeton\":\"inconnu\"}"))
                    .andExpect(status().isNotFound());
        }
        // Un X-Real-IP envoyé de l'extérieur est ignoré : c'est l'adresse de connexion qui compte
        mockMvc.perform(post("/invitations/verification").with(ip(adresse)).header("X-Real-IP", "10.9.9.99")
                .contentType(MediaType.APPLICATION_JSON).content("{\"jeton\":\"inconnu\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value(429));
    }

    @Test
    void derriereNotreNginxChaqueVisiteurALaSienne() throws Exception {
        String proxy = "172.18.0.5"; // réseau Docker de nginx
        for (int i = 0; i < 25; i++) {
            mockMvc.perform(post("/invitations/verification").with(ip(proxy)).header("X-Real-IP", "192.0.2." + (i + 1))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"jeton\":\"inconnu\"}"))
                    .andExpect(status().isNotFound());
        }
    }
}
