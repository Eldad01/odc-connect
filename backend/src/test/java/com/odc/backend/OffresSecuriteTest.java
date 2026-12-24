package com.odc.backend;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Vérifie les droits des endpoints /offres avec la vraie chaîne de filtres JWT
 * (contrairement aux tests fonctionnels qui la désactivent). Le jeton est
 * simulé avec jwt() de spring-security-test : e-mail dans "sub", rôle en autorité.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OffresSecuriteTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void sansJetonLaLectureDesOffresDonne401() throws Exception {
        mockMvc.perform(get("/offres").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(get("/offres/1").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void unParticipantConnecteLitLaListeDesOffres() throws Exception {
        mockMvc.perform(get("/offres").with(participant()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    void unParticipantNePeutPasPublierUneOffre() throws Exception {
        mockMvc.perform(post("/offres").with(participant())
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    private static RequestPostProcessor participant() {
        return jwt().jwt(jeton -> jeton.subject("awa@exemple.com").claim("role", "PARTICIPANT"))
                .authorities(new SimpleGrantedAuthority("ROLE_PARTICIPANT"));
    }
}
