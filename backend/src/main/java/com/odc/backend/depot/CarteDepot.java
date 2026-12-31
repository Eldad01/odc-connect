package com.odc.backend.depot;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.dto.Proximite;
import com.odc.backend.entite.FiltreCarte;
import com.odc.backend.entite.NiveauPosition;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

/**
 * Requêtes SQL paramétrées de la carte des membres (lot 12). Toutes partent des
 * partages de position (quelques milliers au plus), jamais de tous les comptes.
 * <p>
 * Règle de visibilité (V5, inchangée) : compte ACTIF, partage non expiré avec un
 * point, pas le mien, et visibilité TOUS, ou CHOISIS dont je suis destinataire,
 * ou CONTACTS si nous avons une conversation privée. L'administrateur n'a aucun
 * droit particulier.
 * <p>
 * La ville et le pays du profil d'un membre ne servent (filtre « Ma ville »,
 * « Près de vous », « Ma zone ») que si son niveau les montre : la ville au niveau
 * QUARTIER ou VILLE, le pays sauf au niveau CONTINENT. Sinon, ces filtres
 * révéleraient ce qu'il a choisi de cacher.
 */
@Repository
public class CarteDepot {

    /** Rayon moyen de la Terre, en kilomètres. */
    private static final double RAYON_TERRE_KM = 6371;
    /** Distance maximale pour MEME_VILLE (km). */
    public static final double DISTANCE_VILLE_KM = 20;
    /** Distance maximale pour MEME_REGION (km). */
    public static final double DISTANCE_REGION_KM = 150;

    private static final String VISIBLE = """
             FROM partage_position pa
             JOIN utilisateur u ON u.id = pa.utilisateur_id
             WHERE u.statut = 'ACTIF' AND pa.utilisateur_id <> :moi AND pa.latitude IS NOT NULL
               AND (pa.date_fin IS NULL OR pa.date_fin > :maintenant)
               AND (pa.visibilite = 'TOUS'
                    OR (pa.visibilite = 'CHOISIS' AND EXISTS (SELECT 1 FROM partage_position_destinataire d
                          WHERE d.utilisateur_id = pa.utilisateur_id AND d.destinataire_id = :moi))
                    OR (pa.visibilite = 'CONTACTS' AND EXISTS (SELECT 1 FROM conversation c
                          WHERE c.type = 'PRIVEE'
                            AND ((c.utilisateur_a_id = pa.utilisateur_id AND c.utilisateur_b_id = :moi)
                              OR (c.utilisateur_b_id = pa.utilisateur_id AND c.utilisateur_a_id = :moi)))))
            """;

    private static final String COLONNES = "SELECT u.id, u.nom, u.prenom, pa.latitude, pa.longitude,"
            + " u.niveau_position, u.ville, u.pays, u.derniere_activite, pa.date_position";

    /** Le compte u a validé au moins une formation que :moi a aussi validée (règle de la messagerie). */
    private static final String MEME_FORMATION = """
             AND EXISTS (SELECT 1 FROM parcours p1
                   WHERE p1.participant_id = u.id
                     AND EXISTS (SELECT 1 FROM periode_parcours v1 WHERE v1.parcours_id = p1.id
                                   AND v1.verification = 'VALIDE')
                     AND p1.formation_id IN (SELECT p2.formation_id FROM parcours p2
                           WHERE p2.participant_id = :moi
                             AND EXISTS (SELECT 1 FROM periode_parcours v2 WHERE v2.parcours_id = p2.id
                                           AND v2.verification = 'VALIDE')))
            """;

    /** Une ligne de la carte, telle que lue en base (point déjà arrondi). */
    public record LigneCarte(Long id, String nom, String prenom, Double latitude, Double longitude,
            NiveauPosition niveau, String ville, String pays, LocalDateTime derniereActivite,
            LocalDateTime datePosition) {
    }

    /** Une ligne de « Près de vous », avec sa catégorie. */
    public record LigneProche(LigneCarte membre, Proximite proximite) {
    }

    /**
     * Ce qui sert à me situer : ma ville et mon pays (déjà en minuscules, sans
     * espaces autour, ou null), et mon point arrondi s'il permet une distance
     * (partage actif au niveau QUARTIER ou VILLE), sinon null.
     */
    public record Repere(String ville, String pays, Double latitude, Double longitude) {

        public static Repere de(String ville, String pays, Double latitude, Double longitude) {
            return new Repere(normaliser(ville), normaliser(pays), latitude, longitude);
        }

        boolean avecPoint() {
            return latitude != null && longitude != null;
        }
    }

    @PersistenceContext
    private EntityManager entityManager;

    /** Positions que :moi peut voir, avec un filtre et, si demandé, seulement les membres d'un groupe. */
    @Transactional(readOnly = true)
    public Page<LigneCarte> visibles(Long moi, LocalDateTime maintenant, LocalDateTime seuilEnLigne,
            FiltreCarte filtre, Long groupeId, Repere repere, Pageable pageable) {
        Map<String, Object> parametres = new LinkedHashMap<>();
        parametres.put("moi", moi);
        parametres.put("maintenant", maintenant);
        StringBuilder conditions = new StringBuilder(VISIBLE);
        switch (filtre) {
            case EN_LIGNE -> {
                conditions.append(" AND u.derniere_activite > :seuil");
                parametres.put("seuil", seuilEnLigne);
            }
            case MA_FORMATION -> conditions.append(MEME_FORMATION);
            case MA_VILLE -> conditions.append(" AND ").append(memeVille(repere, parametres));
            case TOUS -> {
                // aucune condition de plus
            }
        }
        if (groupeId != null) {
            conditions.append(" AND EXISTS (SELECT 1 FROM membre_groupe mg WHERE mg.groupe_id = :groupe"
                    + " AND mg.utilisateur_id = u.id)");
            parametres.put("groupe", groupeId);
        }
        Query page = entityManager.createNativeQuery(COLONNES + conditions
                + " ORDER BY lower(u.nom), lower(u.prenom), u.id");
        parametres.forEach(page::setParameter);
        page.setFirstResult((int) pageable.getOffset());
        page.setMaxResults(pageable.getPageSize());
        List<LigneCarte> lignes = lignes(page.getResultList());
        return PageableExecutionUtils.getPage(lignes, pageable, () -> {
            Query compte = entityManager.createNativeQuery("SELECT count(*)" + conditions);
            parametres.forEach(compte::setParameter);
            return ((Number) compte.getSingleResult()).longValue();
        });
    }

    /**
     * « Près de vous » : les membres visibles les plus proches, MEME_VILLE d'abord,
     * puis MEME_REGION, puis MEME_PAYS (les autres ne sont pas renvoyés), puis par
     * distance et par nom. La distance n'est jamais renvoyée.
     */
    @Transactional(readOnly = true)
    public List<LigneProche> proches(Long moi, LocalDateTime maintenant, Repere repere, int limite) {
        Map<String, Object> parametres = new LinkedHashMap<>();
        String sql = "SELECT * FROM (" + COLONNES + ", " + rang(repere, parametres) + " AS rang, "
                + distance(repere) + " AS distance" + VISIBLE + ") t WHERE t.rang < 4"
                + " ORDER BY t.rang, t.distance NULLS LAST, lower(t.nom), lower(t.prenom), t.id";
        parametres.put("moi", moi);
        parametres.put("maintenant", maintenant);
        Query requete = entityManager.createNativeQuery(sql);
        parametres.forEach(requete::setParameter);
        requete.setMaxResults(limite);
        List<LigneProche> proches = new ArrayList<>();
        for (Object resultat : requete.getResultList()) {
            Object[] ligne = (Object[]) resultat;
            proches.add(new LigneProche(ligne(ligne), Proximite.values()[((Number) ligne[10]).intValue() - 1]));
        }
        return proches;
    }

    /** Nombre de membres visibles de rang 1 à rangMaximum (1 : MEME_VILLE ; 3 : jusqu'à MEME_PAYS). */
    @Transactional(readOnly = true)
    public long compterProches(Long moi, LocalDateTime maintenant, Repere repere, int rangMaximum) {
        Map<String, Object> parametres = new LinkedHashMap<>();
        String sql = "SELECT count(*) FROM (SELECT " + rang(repere, parametres) + " AS rang" + VISIBLE
                + ") t WHERE t.rang <= :rangMaximum";
        parametres.put("moi", moi);
        parametres.put("maintenant", maintenant);
        parametres.put("rangMaximum", rangMaximum);
        Query requete = entityManager.createNativeQuery(sql);
        parametres.forEach(requete::setParameter);
        return ((Number) requete.getSingleResult()).longValue();
    }

    /** Points de toutes les positions visibles (pour compter un continent). */
    @Transactional(readOnly = true)
    public List<double[]> points(Long moi, LocalDateTime maintenant) {
        Query requete = entityManager.createNativeQuery("SELECT pa.latitude, pa.longitude" + VISIBLE);
        requete.setParameter("moi", moi);
        requete.setParameter("maintenant", maintenant);
        List<double[]> points = new ArrayList<>();
        for (Object resultat : requete.getResultList()) {
            Object[] ligne = (Object[]) resultat;
            points.add(new double[] { ((Number) ligne[0]).doubleValue(), ((Number) ligne[1]).doubleValue() });
        }
        return points;
    }

    // ---------------------------------------------------------------- morceaux de SQL

    /** Même ville et même pays que moi, d'après le profil, si le membre montre sa ville. */
    private static String memeVille(Repere repere, Map<String, Object> parametres) {
        if (repere.ville() == null) {
            return "FALSE";
        }
        parametres.put("maVille", repere.ville());
        String condition = "(u.niveau_position IN ('QUARTIER', 'VILLE') AND lower(btrim(u.ville)) = :maVille";
        if (repere.pays() != null) {
            parametres.put("monPays", repere.pays());
            condition += " AND lower(btrim(u.pays)) = :monPays";
        }
        return condition + ")";
    }

    /** Rang de proximité : 1 MEME_VILLE, 2 MEME_REGION, 3 MEME_PAYS, 4 ailleurs. */
    private static String rang(Repere repere, Map<String, Object> parametres) {
        String ville = memeVille(repere, parametres);
        String pays = "FALSE";
        if (repere.pays() != null) {
            parametres.put("monPays", repere.pays());
            pays = "(u.niveau_position <> 'CONTINENT' AND lower(btrim(u.pays)) = :monPays)";
        }
        StringBuilder sql = new StringBuilder("CASE WHEN ").append(ville).append(" THEN 1");
        if (repere.avecPoint()) {
            parametres.put("lat", repere.latitude());
            parametres.put("lon", repere.longitude());
            String mesurable = "u.niveau_position IN ('QUARTIER', 'VILLE')";
            sql.append(" WHEN ").append(mesurable).append(" AND ").append(km()).append(" <= ")
                    .append(DISTANCE_VILLE_KM).append(" THEN 1")
                    .append(" WHEN ").append(mesurable).append(" AND ").append(km()).append(" <= ")
                    .append(DISTANCE_REGION_KM).append(" THEN 2");
        }
        return sql.append(" WHEN ").append(pays).append(" THEN 3 ELSE 4 END").toString();
    }

    /** Distance (km) servant au tri, ou NULL si elle n'a pas de sens. */
    private static String distance(Repere repere) {
        if (!repere.avecPoint()) {
            return "CAST(NULL AS DOUBLE PRECISION)";
        }
        return "CASE WHEN u.niveau_position IN ('QUARTIER', 'VILLE') THEN " + km() + " END";
    }

    /** Distance du grand cercle (formule de haversine) entre mon point et celui du membre. */
    private static String km() {
        return "(2 * " + RAYON_TERRE_KM + " * asin(least(1, sqrt(power(sin(radians(pa.latitude - :lat) / 2), 2)"
                + " + cos(radians(:lat)) * cos(radians(pa.latitude))"
                + " * power(sin(radians(pa.longitude - :lon) / 2), 2)))))";
    }

    // ---------------------------------------------------------------- lecture des lignes

    private static List<LigneCarte> lignes(List<?> resultats) {
        List<LigneCarte> lignes = new ArrayList<>(resultats.size());
        for (Object resultat : resultats) {
            lignes.add(ligne((Object[]) resultat));
        }
        return lignes;
    }

    private static LigneCarte ligne(Object[] ligne) {
        return new LigneCarte(((Number) ligne[0]).longValue(), (String) ligne[1], (String) ligne[2],
                ((Number) ligne[3]).doubleValue(), ((Number) ligne[4]).doubleValue(),
                NiveauPosition.valueOf((String) ligne[5]), (String) ligne[6], (String) ligne[7], date(ligne[8]),
                date(ligne[9]));
    }

    private static LocalDateTime date(Object valeur) {
        if (valeur instanceof Timestamp horodatage) {
            return horodatage.toLocalDateTime();
        }
        return (LocalDateTime) valeur;
    }

    private static String normaliser(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.strip().toLowerCase(Locale.ROOT);
    }
}
