package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.dto.ChecklistReponse;
import com.odc.backend.dto.EtapeAccueilReponse;
import com.odc.backend.dto.PersonneReponse;
import com.odc.backend.dto.PresenceReponse;
import com.odc.backend.entite.EtapeAccueil;
import com.odc.backend.entite.Utilisateur;

/**
 * Accueil (lot 11) : checklist « Commencez ici » et présence « En ligne
 * maintenant ». Règles de la checklist :
 * <ul>
 * <li>PROFIL : bio, ville et pays renseignés (le téléphone, privé, n'est pas exigé) ;</li>
 * <li>PRESENTATION : au moins une publication, dans n'importe quelle catégorie ;</li>
 * <li>CARTE : la carte des membres a été ouverte (PUT /accueil/carte-visitee) ;</li>
 * <li>EVENEMENT : au moins une inscription à un événement.</li>
 * </ul>
 */
@Service
public class ServiceAccueil {

    /** Nombre d'avatars de « En ligne maintenant ». */
    static final int NOMBRE_AVATARS = 5;

    private static final String ETAPES = """
            SELECT u.bio IS NOT NULL AND u.ville IS NOT NULL AND u.pays IS NOT NULL AS profil,
                   EXISTS (SELECT 1 FROM publication p WHERE p.auteur_id = u.id) AS presentation,
                   u.carte_visitee_le IS NOT NULL AS carte,
                   EXISTS (SELECT 1 FROM inscription_evenement i WHERE i.utilisateur_id = u.id) AS evenement
            FROM utilisateur u WHERE u.id = :id
            """;

    private static final String COMPTEURS = """
            SELECT count(*) AS actifs, count(*) FILTER (WHERE derniere_activite > :seuil) AS en_ligne
            FROM utilisateur WHERE statut = 'ACTIF'
            """;

    /** Les plus récemment actifs, puis nom, prénom et id : un ordre stable. */
    private static final String AVATARS = """
            SELECT id, nom, prenom FROM utilisateur
            WHERE statut = 'ACTIF' AND derniere_activite > :seuil AND id <> :moi
            ORDER BY derniere_activite DESC, lower(nom), lower(prenom), id
            LIMIT :limite
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final ServiceActivite serviceActivite;
    private final Clock horloge;

    public ServiceAccueil(NamedParameterJdbcTemplate jdbc, ServiceActivite serviceActivite, Clock horloge) {
        this.jdbc = jdbc;
        this.serviceActivite = serviceActivite;
        this.horloge = horloge;
    }

    /** Les 4 étapes, calculées en une requête. */
    @Transactional(readOnly = true)
    public ChecklistReponse checklist(Utilisateur moi) {
        Map<String, Object> ligne = jdbc.queryForMap(ETAPES, Map.of("id", moi.getId()));
        List<EtapeAccueilReponse> etapes = new ArrayList<>();
        for (EtapeAccueil etape : EtapeAccueil.values()) {
            etapes.add(new EtapeAccueilReponse(etape, etape.getLibelle(),
                    Boolean.TRUE.equals(ligne.get(etape.name().toLowerCase()))));
        }
        int terminees = (int) etapes.stream().filter(EtapeAccueilReponse::terminee).count();
        EtapeAccueilReponse prochaine = etapes.stream().filter(e -> !e.terminee()).findFirst().orElse(null);
        return new ChecklistReponse(etapes, terminees, etapes.size(), prochaine);
    }

    /** Note la première visite de la carte ; sans effet si elle est déjà notée. */
    @Transactional
    public void carteVisitee(Utilisateur moi) {
        jdbc.update("UPDATE utilisateur SET carte_visitee_le = :maintenant WHERE id = :id AND carte_visitee_le IS NULL",
                new MapSqlParameterSource("id", moi.getId()).addValue("maintenant", LocalDateTime.now(horloge)));
    }

    /** « En ligne maintenant » : mêmes règles que l'annuaire (comptes ACTIF, moins de 2 minutes). */
    @Transactional(readOnly = true)
    public PresenceReponse presence(Utilisateur moi) {
        MapSqlParameterSource parametres = new MapSqlParameterSource("seuil", serviceActivite.seuilEnLigne())
                .addValue("moi", moi.getId()).addValue("limite", NOMBRE_AVATARS);
        long[] compteurs = jdbc.queryForObject(COMPTEURS, parametres,
                (ligne, n) -> new long[] { ligne.getLong("en_ligne"), ligne.getLong("actifs") });
        List<PersonneReponse> avatars = jdbc.query(AVATARS, parametres, (ligne, n) -> new PersonneReponse(
                ligne.getLong("id"), ligne.getString("nom"), ligne.getString("prenom")));
        return new PresenceReponse(compteurs[0], compteurs[1], avatars);
    }
}
