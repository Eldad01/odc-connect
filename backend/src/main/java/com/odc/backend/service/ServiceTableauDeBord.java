package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.DemandeAdhesionConvertisseur;
import com.odc.backend.convertisseur.SignalementConvertisseur;
import com.odc.backend.depot.DemandeAdhesionDepot;
import com.odc.backend.depot.SignalementDepot;
import com.odc.backend.dto.DemandeAdhesionReponse;
import com.odc.backend.dto.SignalementReponse;
import com.odc.backend.dto.TableauDeBordReponse;
import com.odc.backend.entite.Signalement;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.entite.StatutSignalement;

/**
 * Tableau de bord de l'administrateur, en quatre requêtes : tous les
 * compteurs en une seule, puis les demandes, les signalements et leur priorité.
 * Les statistiques de GET /statistiques ne changent pas.
 */
@Service
public class ServiceTableauDeBord {

    /** Un membre est inactif s'il n'a eu aucune activité (ou, jamais actif, créé) depuis 6 mois. */
    static final int MOIS_INACTIVITE = 6;

    private static final String COMPTEURS = """
            SELECT
              (SELECT count(*) FROM demande_adhesion WHERE statut = 'EN_ATTENTE') AS demandes,
              (SELECT count(*) FROM signalement WHERE statut = 'OUVERT') AS signalements,
              (SELECT count(*) FROM signalement s WHERE""" + SignalementDepot.PRIORITAIRE + """
            ) AS prioritaires,
              (SELECT count(*) FROM utilisateur WHERE statut = 'ACTIF') AS actifs,
              (SELECT count(*) FROM utilisateur WHERE statut = 'ACTIF' AND derniere_activite > :seuilEnLigne) AS en_ligne,
              (SELECT count(*) FROM utilisateur WHERE statut = 'ACTIF'
                 AND COALESCE(derniere_activite, date_creation) < :seuilInactif) AS inactifs,
              (SELECT count(*) FROM evenement WHERE fin > :maintenant AND debut < :moisSuivant) AS evenements
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final DemandeAdhesionDepot demandeDepot;
    private final SignalementDepot signalementDepot;
    private final Clock horloge;

    public ServiceTableauDeBord(NamedParameterJdbcTemplate jdbc, DemandeAdhesionDepot demandeDepot,
            SignalementDepot signalementDepot, Clock horloge) {
        this.jdbc = jdbc;
        this.demandeDepot = demandeDepot;
        this.signalementDepot = signalementDepot;
        this.horloge = horloge;
    }

    @Transactional(readOnly = true)
    public TableauDeBordReponse tableauDeBord() {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        MapSqlParameterSource parametres = new MapSqlParameterSource()
                .addValue("maintenant", maintenant)
                .addValue("seuilEnLigne", maintenant.minus(ServiceActivite.DUREE_EN_LIGNE))
                .addValue("seuilInactif", maintenant.minusMonths(MOIS_INACTIVITE))
                .addValue("moisSuivant", maintenant.toLocalDate().with(TemporalAdjusters.firstDayOfNextMonth())
                        .atStartOfDay());
        long[] c = jdbc.queryForObject(COMPTEURS, parametres, (ligne, n) -> new long[] {
                ligne.getLong("demandes"), ligne.getLong("signalements"), ligne.getLong("prioritaires"),
                ligne.getLong("actifs"), ligne.getLong("en_ligne"), ligne.getLong("inactifs"),
                ligne.getLong("evenements") });
        List<DemandeAdhesionReponse> demandes = demandeDepot
                .findTop4ByStatutOrderByDateDemandeAscIdAsc(StatutDemande.EN_ATTENTE).stream()
                .map(DemandeAdhesionConvertisseur::versReponse).toList();
        List<Signalement> recents = signalementDepot
                .findTop2ByStatutOrderByDateSignalementDescIdDesc(StatutSignalement.OUVERT);
        Set<Long> prioritaires = recents.isEmpty() ? Set.of()
                : new HashSet<>(signalementDepot.prioritaires(recents.stream().map(Signalement::getId).toList()));
        List<SignalementReponse> signalements = recents.stream()
                .map(s -> SignalementConvertisseur.versReponse(s, prioritaires.contains(s.getId()))).toList();
        return new TableauDeBordReponse(c[0], c[1], c[2], c[3], c[4], c[5], c[6], demandes, signalements);
    }
}
