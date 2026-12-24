package com.odc.backend.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.odc.backend.entite.StatutParcours;

/**
 * Enregistrement groupé des lignes d'un lot d'importation (US 01, tâche 3).
 * Une seule requête SQL par lot et par table, avec des paramètres liés :
 * indispensable pour traiter 200 lignes en moins de cinq secondes.
 */
@Component
public class EcritureLotsParticipants {

    private final JdbcTemplate jdbcTemplate;

    public EcritureLotsParticipants(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Compte participant à créer dans la table utilisateur. */
    public record NouveauCompte(String nom, String prenom, String email) {
    }

    /** Parcours et première période validée à créer pour un participant. */
    public record NouveauParcours(Long participantId, Long formationId, StatutParcours statut) {
    }

    /** Insère tous les nouveaux comptes du lot en une requête. */
    public void insererUtilisateurs(List<NouveauCompte> comptes) {
        if (comptes.isEmpty()) {
            return;
        }
        StringBuilder sql = new StringBuilder(
                "INSERT INTO utilisateur (nom, prenom, email, role, statut) VALUES ");
        for (int i = 0; i < comptes.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("(?, ?, ?, 'PARTICIPANT', 'INVITATION_ENVOYEE')");
        }
        jdbcTemplate.update(sql.toString(), ps -> {
            int index = 1;
            for (NouveauCompte compte : comptes) {
                ps.setString(index++, compte.nom());
                ps.setString(index++, compte.prenom());
                ps.setString(index++, compte.email());
            }
        });
    }

    /**
     * Insère les parcours et leur première période validée en une seule requête
     * (les dates restent vides, RG 02).
     */
    public void insererParcoursEtPeriodes(List<NouveauParcours> parcours) {
        if (parcours.isEmpty()) {
            return;
        }
        StringBuilder sql = new StringBuilder(
                "WITH demandes(participant_id, formation_id, statut) AS (VALUES ");
        for (int i = 0; i < parcours.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("(CAST(? AS BIGINT), CAST(? AS BIGINT), CAST(? AS VARCHAR))");
        }
        sql.append("""
                ), parcours_crees AS (
                    INSERT INTO parcours (participant_id, formation_id)
                    SELECT participant_id, formation_id FROM demandes
                    RETURNING id, participant_id, formation_id
                )
                INSERT INTO periode_parcours (parcours_id, statut, verification)
                SELECT pc.id, d.statut, 'VALIDE'
                FROM parcours_crees pc
                JOIN demandes d ON d.participant_id = pc.participant_id
                    AND d.formation_id = pc.formation_id
                """);
        jdbcTemplate.update(sql.toString(), ps -> {
            int index = 1;
            for (NouveauParcours nouveau : parcours) {
                ps.setLong(index++, nouveau.participantId());
                ps.setLong(index++, nouveau.formationId());
                ps.setString(index++, nouveau.statut().name());
            }
        });
    }
}
