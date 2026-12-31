package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TriOffres;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.exception.RequeteInvalideException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

/** Implémentation SQL paramétrée de {@link OffreDepotRequetes}. */
@Repository
public class OffreDepotRequetesImpl implements OffreDepotRequetes {

    /** Au-delà de ce décalage, la page demandée est refusée (protection anti-abus). */
    public static final long OFFSET_MAX = 100_000L;

    /** Expression exacte de l'index GIN idx_offre_recherche créé par V1 (US 06). */
    private static final String RECHERCHE_PLEIN_TEXTE =
            "to_tsvector('fr_sans_accent', o.titre || ' ' || o.organisation || ' ' || o.description) "
                    + "@@ plainto_tsquery('fr_sans_accent', :motCle)";

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * SQL exact de sélection des identifiants, partagé avec le test
     * {@code EXPLAIN ANALYZE} pour que le plan vérifié soit celui de la production.
     */
    public static String construireSqlIdentifiants(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations) {
        return construireSqlIdentifiants(formationId, motCle, statut, participantMesFormations, null);
    }

    public static String construireSqlIdentifiants(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations, TypeOffre type) {
        return construireSqlIdentifiants(formationId, motCle, statut, participantMesFormations, type,
                TriOffres.RECENTES);
    }

    /**
     * DATE_LIMITE : la date limite la plus proche d'abord, les offres sans date
     * limite à la fin ; à égalité, la plus récente d'abord (ordre stable).
     */
    public static String construireSqlIdentifiants(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations, TypeOffre type, TriOffres tri) {
        String ordre = tri == TriOffres.DATE_LIMITE
                ? " ORDER BY o.date_limite ASC NULLS LAST, o.date_publication DESC, o.id DESC"
                : " ORDER BY o.date_publication DESC, o.id DESC";
        return "SELECT o.id" + construireOu(formationId, motCle, statut, participantMesFormations, type) + ordre;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Offre> rechercher(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations, TypeOffre type, TriOffres tri, Pageable pageable) {
        long decalage = pageable.getOffset();
        if (decalage > OFFSET_MAX) {
            throw new RequeteInvalideException("Le numéro de page demandé est trop grand.");
        }
        LocalDateTime maintenant = LocalDateTime.now();

        Query compte = entityManager.createNativeQuery(
                "SELECT COUNT(*)" + construireOu(formationId, motCle, statut, participantMesFormations, type));
        parametrer(compte, maintenant, formationId, motCle, statut, participantMesFormations, type);
        long total = ((Number) compte.getSingleResult()).longValue();

        Query identifiants = entityManager.createNativeQuery(
                construireSqlIdentifiants(formationId, motCle, statut, participantMesFormations, type, tri));
        parametrer(identifiants, maintenant, formationId, motCle, statut, participantMesFormations, type);
        identifiants.setFirstResult((int) decalage);
        identifiants.setMaxResults(pageable.getPageSize());
        List<Long> ids = identifiants.getResultList().stream()
                .map(resultat -> ((Number) resultat).longValue())
                .toList();

        if (ids.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, total);
        }
        List<Offre> offres = trouverAvecFormations(ids);
        if (tri == TriOffres.DATE_LIMITE) {
            // trouverAvecFormations trie par date de publication : on reprend l'ordre des identifiants
            Map<Long, Integer> rang = new HashMap<>();
            for (int i = 0; i < ids.size(); i++) {
                rang.put(ids.get(i), i);
            }
            offres = offres.stream().sorted(Comparator.comparing(offre -> rang.get(offre.getId()))).toList();
        }
        return new PageImpl<>(offres, pageable, total);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<TypeOffre, Long> compterParType(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations) {
        Query requete = entityManager.createNativeQuery("SELECT o.type_contrat, COUNT(*)"
                + construireOu(formationId, motCle, statut, participantMesFormations, null)
                + " GROUP BY o.type_contrat");
        parametrer(requete, LocalDateTime.now(), formationId, motCle, statut, participantMesFormations, null);
        Map<TypeOffre, Long> resultat = new EnumMap<>(TypeOffre.class);
        for (TypeOffre type : TypeOffre.values()) {
            resultat.put(type, 0L);
        }
        for (Object ligne : requete.getResultList()) {
            Object[] colonnes = (Object[]) ligne;
            resultat.put(TypeOffre.valueOf((String) colonnes[0]), ((Number) colonnes[1]).longValue());
        }
        return resultat;
    }

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<Offre> trouverAvecFormations(List<Long> ids) {
        return entityManager.createQuery(
                "select distinct o from Offre o left join fetch o.formations "
                        + "where o.id in :ids order by o.datePublication desc, o.id desc",
                Offre.class)
                .setParameter("ids", ids)
                .getResultList();
    }

    private static String construireOu(Long formationId, String motCle, StatutOffre statut,
            Long participantMesFormations, TypeOffre type) {
        List<String> conditions = new ArrayList<>();
        if (statut == null) {
            // RG 06 : seules les offres ouvertes, même avant la tâche d'expiration.
            conditions.add("o.statut = 'ACTIVE'");
            conditions.add("(o.date_limite IS NULL OR o.date_limite > :maintenant)");
        } else {
            conditions.add("o.statut = :statut");
        }
        if (formationId != null) {
            conditions.add("EXISTS (SELECT 1 FROM offre_formation ofm "
                    + "WHERE ofm.offre_id = o.id AND ofm.formation_id = :formationId)");
        }
        if (participantMesFormations != null) {
            // RG 14 : au moins une période VALIDE dans un parcours de ce participant.
            conditions.add("EXISTS (SELECT 1 FROM offre_formation ofm "
                    + "JOIN parcours p ON p.formation_id = ofm.formation_id "
                    + "JOIN periode_parcours pp ON pp.parcours_id = p.id "
                    + "WHERE ofm.offre_id = o.id AND p.participant_id = :participantId "
                    + "AND pp.verification = 'VALIDE')");
        }
        if (motCle != null && !motCle.isBlank()) {
            conditions.add(RECHERCHE_PLEIN_TEXTE);
        }
        if (type != null) {
            conditions.add("o.type_contrat = :type");
        }
        return " FROM offre o WHERE " + String.join(" AND ", conditions);
    }

    private void parametrer(Query requete, LocalDateTime maintenant, Long formationId, String motCle,
            StatutOffre statut, Long participantMesFormations, TypeOffre type) {
        if (statut == null) {
            requete.setParameter("maintenant", maintenant);
        } else {
            requete.setParameter("statut", statut.name());
        }
        if (formationId != null) {
            requete.setParameter("formationId", formationId);
        }
        if (participantMesFormations != null) {
            requete.setParameter("participantId", participantMesFormations);
        }
        if (motCle != null && !motCle.isBlank()) {
            requete.setParameter("motCle", motCle.trim());
        }
        if (type != null) {
            requete.setParameter("type", type.name());
        }
    }
}
