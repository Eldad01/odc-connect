package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ProfilReponse;
import com.odc.backend.dto.ProfilRequete;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;

/** Mon profil : modification partielle, téléphone vérifié, unique et masqué. */
@ExtendWith(MockitoExtension.class)
class ServiceProfilTest {

    @Mock
    private UtilisateurDepot utilisateurDepot;

    private ServiceProfil service;
    private Utilisateur awa;

    @BeforeEach
    void creerService() {
        service = new ServiceProfil(utilisateurDepot);
        awa = new Utilisateur("Traoré", "Awa", "awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
        ReflectionTestUtils.setField(awa, "id", 5L);
        awa.setBio("Développeuse web");
        awa.setVille("Ouagadougou");
        awa.setPays("Burkina Faso");
        awa.setTelephone("77123467");
    }

    // ------------------------------------------------------------ masquage

    @Test
    void masqueLesChiffresDuMilieu() {
        assertThat(ServiceProfil.masquer("77123467")).isEqualTo("77 •• •• 67");
    }

    @Test
    void masqueSansCompterLePlus() {
        assertThat(ServiceProfil.masquer("+22670123456")).isEqualTo("22 •• •• 56");
    }

    @Test
    void aucunMasqueSansTelephone() {
        assertThat(ServiceProfil.masquer(null)).isNull();
    }

    // ---------------------------------------------------- format du numéro

    @Test
    void retireLesEspacesDuTelephone() {
        assertThat(ServiceProfil.normaliserTelephone(" +226 70 12 34 56 ")).isEqualTo("+22670123456");
        assertThat(ServiceProfil.normaliserTelephone("77 12 34 67")).isEqualTo("77123467");
    }

    @Test
    void unTelephoneVideEfface() {
        assertThat(ServiceProfil.normaliserTelephone("")).isNull();
        assertThat(ServiceProfil.normaliserTelephone("   ")).isNull();
    }

    @Test
    void refuseUnTelephoneInvalide() {
        for (String invalide : new String[] { "1234567", "1234567890123456", "77a23467", "77+123467", "++7712346" }) {
            assertThatThrownBy(() -> ServiceProfil.normaliserTelephone(invalide))
                    .as(invalide)
                    .isInstanceOf(RequeteInvalideException.class);
        }
        assertThat(ServiceProfil.normaliserTelephone("123456789012345")).isEqualTo("123456789012345");
    }

    // ---------------------------------------------------------- modification

    @Test
    void seulsLesChampsEnvoyesChangentEtUneChaineVideEfface() {
        when(utilisateurDepot.findById(5L)).thenReturn(Optional.of(awa));

        ProfilReponse reponse = service.modifier(awa, new ProfilRequete(null, "  Bobo-Dioulasso ", "", null));

        assertThat(awa.getBio()).isEqualTo("Développeuse web");
        assertThat(awa.getVille()).isEqualTo("Bobo-Dioulasso");
        assertThat(awa.getPays()).isNull();
        assertThat(awa.getTelephone()).isEqualTo("77123467");
        assertThat(reponse.telephoneMasque()).isEqualTo("77 •• •• 67");
    }

    @Test
    void unTelephoneVideEffaceLeNumero() {
        when(utilisateurDepot.findById(5L)).thenReturn(Optional.of(awa));

        ProfilReponse reponse = service.modifier(awa, new ProfilRequete(null, null, null, " "));

        assertThat(awa.getTelephone()).isNull();
        assertThat(reponse.telephoneMasque()).isNull();
    }

    @Test
    void refuseUnNumeroDejaUtiliseParUnAutreCompte() {
        when(utilisateurDepot.findById(5L)).thenReturn(Optional.of(awa));
        when(utilisateurDepot.existsByTelephoneAndIdNot("+22670123456", 5L)).thenReturn(true);

        assertThatThrownBy(() -> service.modifier(awa, new ProfilRequete(null, null, null, "+226 70 12 34 56")))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Ce numéro de téléphone est déjà utilisé.");
        assertThat(awa.getTelephone()).isEqualTo("77123467");
    }

    @Test
    void accepteDeRenvoyerSonPropreNumero() {
        when(utilisateurDepot.findById(5L)).thenReturn(Optional.of(awa));
        when(utilisateurDepot.existsByTelephoneAndIdNot("77123467", 5L)).thenReturn(false);

        ProfilReponse reponse = service.modifier(awa, new ProfilRequete(null, null, null, "77 12 34 67"));

        assertThat(reponse.telephoneMasque()).isEqualTo("77 •• •• 67");
    }
}
