package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.odc.backend.dto.JournalAdminReponse;
import com.odc.backend.dto.PersonneReponse;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

import tools.jackson.databind.json.JsonMapper;

/**
 * Journal des actions des administrateurs (lot 11 bis).
 * <ul>
 * <li>{@link #tracer} est appelé par le service de l'action, dans SA
 * transaction : une action annulée ne laisse aucune trace, une action réussie
 * en laisse toujours une.</li>
 * <li>L'administrateur est celui du jeton (principal.getName() = e-mail, comme
 * ServiceUtilisateurConnecte). Sans administrateur connecté (tâche planifiée,
 * participant, modérateur…), rien n'est écrit et aucune erreur n'est levée.</li>
 * <li>detail n'accepte que des nombres, des booléens et des codes
 * d'énumération : jamais de texte libre, donc ni e-mail, ni motif, ni contenu.</li>
 * </ul>
 */
@Service
public class ServiceJournalAdmin {

    /** Durée de conservation des traces. */
    static final int MOIS_CONSERVATION = 12;

    static final String COMPTE_SUPPRIME = "Compte supprimé";

    private static final Pattern CLE = Pattern.compile("[a-zA-Z]{1,30}");

    /** L'administrateur est retrouvé dans la même requête : une seule écriture, aucune si ce n'est pas un ADMIN. */
    private static final String INSERTION = """
            INSERT INTO journal_admin (admin_id, action, type_cible, cible_id, date_action, detail)
            SELECT u.id, :action, :typeCible, :cibleId, :maintenant, CAST(:detail AS JSONB)
            FROM utilisateur u WHERE lower(u.email) = lower(:email) AND u.role = 'ADMIN'
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper json;
    private final Clock horloge;

    public ServiceJournalAdmin(NamedParameterJdbcTemplate jdbc, JsonMapper json, Clock horloge) {
        this.jdbc = jdbc;
        this.json = json;
        this.horloge = horloge;
    }

    public void tracer(ActionAdmin action, TypeCibleJournal typeCible, Long cibleId) {
        tracer(action, typeCible, cibleId, Map.of());
    }

    /**
     * Trace une action dans la transaction en cours. Sans administrateur
     * connecté : rien. Avec un administrateur mais hors transaction : erreur de
     * programmation (IllegalStateException), pour ne jamais tracer une action
     * qui pourrait ensuite être annulée.
     */
    public void tracer(ActionAdmin action, TypeCibleJournal typeCible, Long cibleId, Map<String, ?> detail) {
        String email = emailConnecte();
        if (email == null) {
            return;
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Le journal des administrateurs s'écrit dans la transaction de l'action.");
        }
        ecrire(email, action, typeCible, cibleId, detail);
    }

    /**
     * Trace écrite dans sa propre transaction, pour une action qui vient
     * d'échouer et dont la transaction sera annulée (importation interrompue).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void tracerHorsAction(ActionAdmin action, TypeCibleJournal typeCible, Long cibleId,
            Map<String, ?> detail) {
        String email = emailConnecte();
        if (email != null) {
            ecrire(email, action, typeCible, cibleId, detail);
        }
    }

    private void ecrire(String email, ActionAdmin action, TypeCibleJournal typeCible, Long cibleId,
            Map<String, ?> detail) {
        jdbc.update(INSERTION, new MapSqlParameterSource()
                .addValue("action", action.name())
                .addValue("typeCible", typeCible.name())
                .addValue("cibleId", cibleId)
                .addValue("maintenant", LocalDateTime.now(horloge))
                .addValue("detail", detailJson(detail))
                .addValue("email", email));
    }

    /** E-mail du compte connecté, ou null s'il n'y en a pas (tâche planifiée, appel anonyme). */
    private static String emailConnecte() {
        Authentication authentification = SecurityContextHolder.getContext().getAuthentication();
        if (authentification == null || !authentification.isAuthenticated() || authentification.getName() == null
                || "anonymousUser".equals(authentification.getName())) {
            return null;
        }
        return authentification.getName();
    }

    /** JSON du détail ; refuse tout ce qui n'est ni nombre, ni booléen, ni code d'énumération. */
    static String detailJson(Map<String, ?> detail) {
        Map<String, Object> propre = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entree : detail.entrySet()) {
            if (!CLE.matcher(entree.getKey()).matches()) {
                throw new IllegalArgumentException("Clé de détail invalide : " + entree.getKey());
            }
            Object valeur = entree.getValue();
            if (valeur instanceof Enum<?> code) {
                propre.put(entree.getKey(), code.name());
            } else if (valeur == null || valeur instanceof Number || valeur instanceof Boolean) {
                propre.put(entree.getKey(), valeur);
            } else {
                throw new IllegalArgumentException("Le détail du journal n'accepte pas de texte libre : "
                        + entree.getKey());
            }
        }
        StringBuilder texte = new StringBuilder("{");
        for (Map.Entry<String, Object> entree : propre.entrySet()) {
            if (texte.length() > 1) {
                texte.append(',');
            }
            Object valeur = entree.getValue();
            texte.append('"').append(entree.getKey()).append("\":");
            texte.append(valeur instanceof String code ? "\"" + code + "\"" : String.valueOf(valeur));
        }
        return texte.append('}').toString();
    }

    // ---------------------------------------------------------------- lecture

    /** ADMIN : traces filtrées, la plus récente d'abord ; du et au sont des dates incluses. */
    @Transactional(readOnly = true)
    public Page<JournalAdminReponse> lister(Long adminId, ActionAdmin action, TypeCibleJournal typeCible,
            LocalDate du, LocalDate au, Pageable pageable) {
        List<String> conditions = new ArrayList<>();
        MapSqlParameterSource parametres = new MapSqlParameterSource();
        if (adminId != null) {
            conditions.add("j.admin_id = :adminId");
            parametres.addValue("adminId", adminId);
        }
        if (action != null) {
            conditions.add("j.action = :action");
            parametres.addValue("action", action.name());
        }
        if (typeCible != null) {
            conditions.add("j.type_cible = :typeCible");
            parametres.addValue("typeCible", typeCible.name());
        }
        if (du != null) {
            conditions.add("j.date_action >= :du");
            parametres.addValue("du", du.atStartOfDay());
        }
        if (au != null) {
            conditions.add("j.date_action < :lendemain");
            parametres.addValue("lendemain", au.plusDays(1).atStartOfDay());
        }
        String filtre = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        PageRequest page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        parametres.addValue("limite", page.getPageSize()).addValue("decalage", page.getOffset());
        List<JournalAdminReponse> lignes = jdbc.query("""
                SELECT j.id, j.admin_id, u.nom, u.prenom, j.action, j.type_cible, j.cible_id, j.date_action,
                       j.detail::text AS detail
                FROM journal_admin j LEFT JOIN utilisateur u ON u.id = j.admin_id""" + filtre
                + " ORDER BY j.date_action DESC, j.id DESC LIMIT :limite OFFSET :decalage", parametres,
                (ligne, n) -> {
                    Long admin = (Long) ligne.getObject("admin_id", Long.class);
                    PersonneReponse personne = admin == null ? null
                            : new PersonneReponse(admin, ligne.getString("nom"), ligne.getString("prenom"));
                    return new JournalAdminReponse(ligne.getLong("id"), personne,
                            personne == null ? COMPTE_SUPPRIME : personne.prenom() + " " + personne.nom(),
                            ActionAdmin.valueOf(ligne.getString("action")),
                            TypeCibleJournal.valueOf(ligne.getString("type_cible")),
                            (Long) ligne.getObject("cible_id", Long.class),
                            ligne.getObject("date_action", LocalDateTime.class), lireDetail(ligne.getString("detail")));
                });
        Long total = jdbc.queryForObject("SELECT count(*) FROM journal_admin j" + filtre, parametres, Long.class);
        return new PageImpl<>(lignes, page, total == null ? 0 : total);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> lireDetail(String texte) {
        return texte == null ? Map.of() : json.readValue(texte, Map.class);
    }

    /** Efface les traces de plus de 12 mois ; renvoie le nombre de lignes effacées. */
    @Transactional
    public int effacerAnciennes() {
        return jdbc.update("DELETE FROM journal_admin WHERE date_action < :limite",
                Map.of("limite", LocalDateTime.now(horloge).minusMonths(MOIS_CONSERVATION)));
    }
}
