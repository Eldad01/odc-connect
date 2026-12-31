package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.entite.ModuleClassroom;
import com.odc.backend.entite.Ressource;
import com.odc.backend.entite.TypeRessource;
import com.odc.backend.service.ServiceClassroom.ModuleEtRessources;

/** Règles du Classroom : états des modules, prochaine ressource et pourcentage. */
class ServiceClassroomTest {

    private static long prochainId = 1;

    private static ModuleEtRessources module(int ressources) {
        ModuleClassroom module = new ModuleClassroom(1L, 0, "Module");
        ReflectionTestUtils.setField(module, "id", prochainId++);
        List<Ressource> liste = new java.util.ArrayList<>();
        for (int i = 0; i < ressources; i++) {
            Ressource ressource = new Ressource(module, i, TypeRessource.LIEN, LocalDateTime.now());
            ReflectionTestUtils.setField(ressource, "id", prochainId++);
            liste.add(ressource);
        }
        return new ModuleEtRessources(module, liste);
    }

    private static Set<Long> ids(ModuleEtRessources... modules) {
        Set<Long> ids = new java.util.HashSet<>();
        for (ModuleEtRessources m : modules) {
            m.ressources().forEach(r -> ids.add(r.getId()));
        }
        return ids;
    }

    @Test
    void lePremierModuleNonTermineEstEnCoursLesSuivantsAVenir() {
        ModuleEtRessources fini = module(2);
        ModuleEtRessources entame = module(2);
        ModuleEtRessources suivant = module(1);
        ModuleEtRessources vide = module(0);
        Set<Long> terminees = ids(fini);
        terminees.add(entame.ressources().get(0).getId());

        assertThat(ServiceClassroom.etats(List.of(fini, entame, suivant, vide), terminees))
                .containsExactly("TERMINE", "EN_COURS", "A_VENIR", "A_VENIR");
        assertThat(ServiceClassroom.prochaine(List.of(fini, entame, suivant, vide), terminees))
                .isSameAs(entame.ressources().get(1));
    }

    @Test
    void unModuleAZeroPourcentEstEnCoursSIlEstLePremierNonTermine() {
        ModuleEtRessources premier = module(3);
        ModuleEtRessources second = module(1);

        assertThat(ServiceClassroom.etats(List.of(premier, second), Set.of()))
                .containsExactly("EN_COURS", "A_VENIR");
    }

    @Test
    void toutEstTermineEtIlNYAPlusDeProchaineRessource() {
        ModuleEtRessources un = module(1);
        ModuleEtRessources deux = module(2);

        assertThat(ServiceClassroom.etats(List.of(un, deux), ids(un, deux))).containsExactly("TERMINE", "TERMINE");
        assertThat(ServiceClassroom.prochaine(List.of(un, deux), ids(un, deux))).isNull();
    }

    @Test
    void lePourcentageEstArrondi() {
        assertThat(ServiceClassroom.pourcentage(8, 20)).isEqualTo(40);
        assertThat(ServiceClassroom.pourcentage(1, 3)).isEqualTo(33);
        assertThat(ServiceClassroom.pourcentage(2, 3)).isEqualTo(67);
        assertThat(ServiceClassroom.pourcentage(0, 0)).isZero();
    }
}
