package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleAffiche;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/** Règle du rôle affiché de l'annuaire (lot 11). */
class ServiceAnnuaireRoleAfficheTest {

    private final Groupe groupe = new Groupe(new Formation("Développement web"), "Full Stack 2026", null,
            LocalDateTime.now());

    private static Utilisateur compte(Role role) {
        return new Utilisateur("Traoré", "Awa", "awa@exemple.com", role, StatutCompte.ACTIF);
    }

    private List<MembreGroupe> roles(Utilisateur u, RoleGroupe... roles) {
        return java.util.Arrays.stream(roles).map(r -> new MembreGroupe(groupe, u, r, LocalDateTime.now())).toList();
    }

    @Test
    void unAdministrateurEstToujoursAdministrateur() {
        Utilisateur admin = compte(Role.ADMIN);
        assertThat(ServiceAnnuaire.roleAffiche(admin, roles(admin, RoleGroupe.FORMATEUR_REFERENT)))
                .isEqualTo(RoleAffiche.ADMINISTRATEUR);
    }

    @Test
    void unParticipantPrendSonPlusHautRoleDansSesGroupes() {
        Utilisateur awa = compte(Role.PARTICIPANT);
        assertThat(ServiceAnnuaire.roleAffiche(awa, roles(awa, RoleGroupe.INTERVENANT, RoleGroupe.MODERATEUR)))
                .isEqualTo(RoleAffiche.MODERATEUR);
        assertThat(ServiceAnnuaire.roleAffiche(awa, roles(awa, RoleGroupe.MODERATEUR, RoleGroupe.FORMATEUR)))
                .isEqualTo(RoleAffiche.FORMATEUR);
        assertThat(ServiceAnnuaire.roleAffiche(awa, roles(awa, RoleGroupe.FORMATEUR, RoleGroupe.FORMATEUR_REFERENT)))
                .isEqualTo(RoleAffiche.FORMATEUR_REFERENT);
        assertThat(ServiceAnnuaire.roleAffiche(awa, roles(awa, RoleGroupe.MEMBRE))).isEqualTo(RoleAffiche.PARTICIPANT);
        assertThat(ServiceAnnuaire.roleAffiche(awa, List.of())).isEqualTo(RoleAffiche.PARTICIPANT);
        assertThat(RoleAffiche.FORMATEUR_REFERENT.getLibelle()).isEqualTo("Formateur référent");
    }
}
