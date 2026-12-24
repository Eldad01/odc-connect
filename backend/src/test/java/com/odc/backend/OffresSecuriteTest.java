package com.odc.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Vérifie la vraie chaîne de filtres Spring Security (contrairement aux tests
 * fonctionnels qui la désactivent). Documente aussi l'intégration attendue de la
 * configuration JWT d'Isabelle : CSRF doit être désactivé pour une API stateless.
 */
@SpringBootTest(properties = {
        "spring.security.user.name=admin-test",
        "spring.security.user.password=motdepasse-test",
        "spring.security.user.roles=ADMIN"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OffresSecuriteTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void refuseToutAccesAnonymeAuxOffres() throws Exception {
        mockMvc.perform(get("/offres").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/offres/1").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void accepteUneLectureAuthentifieeAvecLaChaineDeFiltresActive() throws Exception {
        mockMvc.perform(get("/offres").header("Authorization", authentificationBasic())
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    void refuseUneEcritureSansJetonCsrfAvecLaChaineParDefaut() throws Exception {
        mockMvc.perform(post("/offres").header("Authorization", authentificationBasic())
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    private String authentificationBasic() {
        String encode = Base64.getEncoder().encodeToString(
                "admin-test:motdepasse-test".getBytes(StandardCharsets.UTF_8));
        return "Basic " + encode;
    }
}
