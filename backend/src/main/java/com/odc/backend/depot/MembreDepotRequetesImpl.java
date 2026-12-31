package com.odc.backend.depot;

import com.odc.backend.entite.CategorieMembre;
import com.odc.backend.entite.TriMembres;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.entite.Utilisateur;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

/**
 * Implémentation SQL paramétrée de {@link MembreDepotRequetes}.
 * <ul>
 * <li>Seuls les filtres demandés sont écrits dans la requête : PostgreSQL choisit
 * l'index adapté à chaque cas (V6).</li>
 * <li>Avec un filtre de nom, les comptes trouvés par les index de préfixe sont
 * d'abord isolés (CTE MATERIALIZED), puis triés : le temps reste court même pour
 * un nom rare en fin d'alphabet.</li>
 * <li>Le nombre total n'est compté que s'il ne se déduit pas de la page reçue
 * (page incomplète : pas de comptage).</li>
 * </ul>
 */
public class MembreDepotRequetesImpl implements MembreDepotRequetes {

    private static final String TRI = " ORDER BY lower(u.nom), lower(u.prenom), u.id";

    /** Tri par activité : critères secondaires fixes pour une pagination stable. */
    private static final String TRI_ACTIVITE = " ORDER BY u.derniere_activite DESC NULLS LAST, lower(u.nom),"
            + " lower(u.prenom), u.id";

    /** Le compte u a au moins un rôle d'encadrement (autre que MEMBRE) dans un groupe. */
    static final String ENCADRANT = " EXISTS (SELECT 1 FROM membre_groupe mg_cat WHERE mg_cat.utilisateur_id = u.id"
            + " AND mg_cat.role <> 'MEMBRE') ";

    private static final String CONDITION_MODERATEURS = "(u.role = 'PARTICIPANT' AND" + ENCADRANT + ")";
    private static final String CONDITION_MEMBRES = "(u.role = 'PARTICIPANT' AND NOT" + ENCADRANT + ")";
    private static final String CONDITION_ADMINISTRATEURS = "u.role = 'ADMIN'";

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public Page<Utilisateur> chercher(String role, String prefixe, boolean enLigne, LocalDateTime seuilEnLigne,
            long formationId, Pageable pageable) {
        return chercher(role, prefixe, enLigne, seuilEnLigne, formationId, null, TriMembres.NOM, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public Page<Utilisateur> chercher(String role, String prefixe, boolean enLigne, LocalDateTime seuilEnLigne,
            long formationId, CategorieMembre categorie, TriMembres tri, Pageable pageable) {
        boolean parRole = role != null && !role.isEmpty();
        boolean parNom = prefixe != null && !prefixe.equals("%");
        boolean parFormation = formationId != 0;

        List<String> conditions = new ArrayList<>();
        conditions.add("u.statut = 'ACTIF'");
        if (parRole) {
            conditions.add("u.role = :role");
        }
        if (parNom) {
            conditions.add("(lower(u.nom) LIKE :prefixe OR lower(u.prenom) LIKE :prefixe)");
        }
        if (enLigne) {
            conditions.add("u.derniere_activite > :seuilEnLigne");
        }
        if (parFormation) {
            conditions.add("u.id IN" + RegleMembres.PARTICIPANTS_DE_LA_FORMATION);
        }
        if (categorie != null) {
            conditions.add(switch (categorie) {
                case MEMBRES -> CONDITION_MEMBRES;
                case MODERATEURS -> CONDITION_MODERATEURS;
                case ADMINISTRATEURS -> CONDITION_ADMINISTRATEURS;
            });
        }
        String ordre = tri == TriMembres.ACTIVITE ? TRI_ACTIVITE : TRI;
        String depuis = " FROM utilisateur u WHERE " + String.join(" AND ", conditions);
        String sql = parNom
                ? "WITH trouves AS MATERIALIZED (SELECT u.*" + depuis + ") SELECT u.* FROM trouves u" + ordre
                : "SELECT u.*" + depuis + ordre;

        Query page = entityManager.createNativeQuery(sql, Utilisateur.class);
        parametrer(page, parRole, role, parNom, prefixe, enLigne, seuilEnLigne, parFormation, formationId);
        page.setFirstResult((int) pageable.getOffset());
        page.setMaxResults(pageable.getPageSize());
        List<Utilisateur> membres = page.getResultList();

        return PageableExecutionUtils.getPage(membres, pageable, () -> {
            Query compte = entityManager.createNativeQuery("SELECT count(*)" + depuis);
            parametrer(compte, parRole, role, parNom, prefixe, enLigne, seuilEnLigne, parFormation, formationId);
            return ((Number) compte.getSingleResult()).longValue();
        });
    }

    @Override
    @Transactional(readOnly = true)
    public long[] compter(LocalDateTime seuilEnLigne, long formationId) {
        boolean parFormation = formationId != 0;
        String sql = "SELECT count(*), count(*) FILTER (WHERE " + CONDITION_MEMBRES + "),"
                + " count(*) FILTER (WHERE " + CONDITION_MODERATEURS + "),"
                + " count(*) FILTER (WHERE " + CONDITION_ADMINISTRATEURS + "),"
                + " count(*) FILTER (WHERE u.derniere_activite > :seuilEnLigne)"
                + " FROM utilisateur u WHERE u.statut = 'ACTIF'"
                + (parFormation ? " AND u.id IN" + RegleMembres.PARTICIPANTS_DE_LA_FORMATION : "");
        Query requete = entityManager.createNativeQuery(sql);
        requete.setParameter("seuilEnLigne", seuilEnLigne);
        if (parFormation) {
            requete.setParameter("formationId", formationId);
        }
        Object[] ligne = (Object[]) requete.getSingleResult();
        long[] compteurs = new long[ligne.length];
        for (int i = 0; i < ligne.length; i++) {
            compteurs[i] = ((Number) ligne[i]).longValue();
        }
        return compteurs;
    }

    private static void parametrer(Query requete, boolean parRole, String role, boolean parNom, String prefixe,
            boolean enLigne, LocalDateTime seuilEnLigne, boolean parFormation, long formationId) {
        if (parRole) {
            requete.setParameter("role", role);
        }
        if (parNom) {
            requete.setParameter("prefixe", prefixe);
        }
        if (enLigne) {
            requete.setParameter("seuilEnLigne", seuilEnLigne);
        }
        if (parFormation) {
            requete.setParameter("formationId", formationId);
        }
    }
}
