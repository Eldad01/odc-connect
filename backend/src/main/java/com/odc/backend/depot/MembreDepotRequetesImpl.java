package com.odc.backend.depot;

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

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public Page<Utilisateur> chercher(String role, String prefixe, boolean enLigne, LocalDateTime seuilEnLigne,
            long formationId, Pageable pageable) {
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
        String depuis = " FROM utilisateur u WHERE " + String.join(" AND ", conditions);
        String sql = parNom
                ? "WITH trouves AS MATERIALIZED (SELECT u.*" + depuis + ") SELECT u.* FROM trouves u" + TRI
                : "SELECT u.*" + depuis + TRI;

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
