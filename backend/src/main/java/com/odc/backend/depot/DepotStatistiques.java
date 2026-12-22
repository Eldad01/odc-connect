package com.odc.backend.depot;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutVerification;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import com.odc.backend.entite.StatutVerification;

/**
 * Requêtes de comptage pour les statistiques (US 09).
 * Les calculs sont faits par la base (GROUP BY) pour rester sous 3 secondes.
 */
@Repository
public class DepotStatistiques {

        @PersistenceContext
        private EntityManager entityManager;

        /** Lignes [statut, nombre] des offres. */
        public List<Object[]> compterOffresParStatut() {
                return entityManager.createQuery(
                                "select o.statut, count(o) from Offre o group by o.statut", Object[].class)
                                .getResultList();
        }

        /**
         * Lignes [formationId, intitule, statut, nombre] des participants qui ont au
         * moins une période validée dans la formation (RG 14). Une formation sans
         * participant donne une ligne avec un statut vide et 0.
         */
        public List<Object[]> compterParticipantsParFormationEtStatut() {
                return entityManager.createQuery(
                                "select f.id, f.intitule, u.statut, count(distinct u.id) from Formation f "
                                                + "left join Parcours p on p.formation = f "
                                                + "left join PeriodeParcours pp on pp.parcours = p and pp.verification = :valide "
                                                + "left join Utilisateur u on u = p.participant and pp.id is not null "
                                                + "group by f.id, f.intitule, u.statut "
                                                + "order by f.intitule",
                                Object[].class)
                                .setParameter("valide", StatutVerification.VALIDE)
                                .getResultList();
        }

        /**
         * Lignes [statut, nombre] de tous les comptes participants, chacun compté une
         * seule fois.
         */
        public List<Object[]> compterParticipantsParStatut() {
                return entityManager.createQuery(
                                "select u.statut, count(u) from Utilisateur u where u.role = :role group by u.statut",
                                Object[].class)
                                .setParameter("role", Role.PARTICIPANT)
                                .getResultList();
        }

        /**
         * Lignes [offreId, titre, statut, nombreConsultations, nombreCandidatures],
         * de la plus consultée à la moins consultée.
         */
        public List<Object[]> listerConsultations() {
                return entityManager.createQuery(
                                "select o.id, o.titre, o.statut, o.nombreConsultations, count(c) from Offre o "
                                                + "left join Candidature c on c.offre = o "
                                                + "group by o.id, o.titre, o.statut, o.nombreConsultations, o.datePublication "
                                                + "order by o.nombreConsultations desc, o.datePublication desc",
                                Object[].class)
                                .getResultList();
        }
}
