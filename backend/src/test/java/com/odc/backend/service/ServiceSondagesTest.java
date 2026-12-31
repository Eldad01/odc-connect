package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.depot.SondageDepot;
import com.odc.backend.dto.SondageReponse;
import com.odc.backend.dto.SondageRequete;
import com.odc.backend.entite.OptionSondage;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.Sondage;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RequeteInvalideException;

/** Règles des sondages : durée, options distinctes, résultats cachés avant de voter, pourcentages. */
@ExtendWith(MockitoExtension.class)
class ServiceSondagesTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 10, 10, 0);

    @Mock
    private SondageDepot sondageDepot;
    @Mock
    private PublicationDepot publicationDepot;

    private ServiceSondages service;
    private Utilisateur awa;
    private Utilisateur auteur;

    @BeforeEach
    void creerService() {
        service = new ServiceSondages(sondageDepot, publicationDepot,
                Clock.fixed(Instant.parse("2027-01-10T10:00:00Z"), ZoneOffset.UTC));
        awa = utilisateur(5);
        auteur = utilisateur(6);
    }

    private static Utilisateur utilisateur(long id) {
        Utilisateur utilisateur = new Utilisateur("Nom", "Prenom", id + "@exemple.com", Role.PARTICIPANT,
                StatutCompte.ACTIF);
        ReflectionTestUtils.setField(utilisateur, "id", id);
        return utilisateur;
    }

    @Test
    void refuseUneDureeAutreQue3714Jours() {
        assertThatThrownBy(() -> service.valider(new SondageRequete("Q", List.of("A", "B"), 10)))
                .isInstanceOf(RequeteInvalideException.class);
        assertThat(service.valider(new SondageRequete("Q", List.of(" A ", "B"), 14))).containsExactly("A", "B");
    }

    @Test
    void refuseDesOptionsIdentiques() {
        assertThatThrownBy(() -> service.valider(new SondageRequete("Q", List.of("Java", " JAVA"), 3)))
                .hasMessage("Les options du sondage doivent être différentes.");
    }

    @Test
    void cacheLesResultatsAvantDeVoterPuisLesArrondit() {
        Publication publication = new Publication(auteur, null, MAINTENANT);
        ReflectionTestUtils.setField(publication, "id", 30L);
        Sondage sondage = new Sondage(30L, "Q", 7, MAINTENANT, List.of("A", "B", "C"));
        long numero = 1;
        for (OptionSondage option : sondage.getOptions()) {
            ReflectionTestUtils.setField(option, "id", numero++);
        }
        when(sondageDepot.avecOptions(any())).thenReturn(List.of(sondage));
        when(sondageDepot.compterVotes(any())).thenReturn(List.of(votes(1L, 1), votes(2L, 1), votes(3L, 1)));
        when(sondageDepot.mesVotes(anyLong(), any())).thenReturn(List.of());

        SondageReponse avantVote = service.reponses(awa, List.of(publication)).get(30L);
        assertThat(avantVote.resultatsVisibles()).isFalse();
        assertThat(avantVote.nombreVotes()).isEqualTo(3);
        assertThat(avantVote.options()).allSatisfy(option -> assertThat(option.pourcentage()).isNull());

        SondageReponse pourLAuteur = service.reponses(auteur, List.of(publication)).get(30L);
        assertThat(pourLAuteur.options()).extracting(o -> o.pourcentage()).containsExactly(33, 33, 33);
    }

    private static SondageDepot.VotesParOption votes(Long optionId, long nombre) {
        return new SondageDepot.VotesParOption() {
            @Override
            public Long getOptionId() {
                return optionId;
            }

            @Override
            public long getNombre() {
                return nombre;
            }
        };
    }
}
