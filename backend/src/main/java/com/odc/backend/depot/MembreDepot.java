package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Utilisateur;

/**
 * Requêtes de l'annuaire et des groupes de la messagerie, fondées sur la règle
 * commune de {@link RegleMembres}. Les filtres absents sont passés sous forme de
 * valeurs neutres (chaîne vide, 0, false) pour éviter les paramètres null.
 */
public interface MembreDepot extends Repository<Utilisateur, Long> {

    String CONDITIONS_ANNUAIRE = """
            FROM utilisateur u
            WHERE u.statut = 'ACTIF'
              AND (:role = '' OR u.role = :role)
              AND (lower(u.nom) LIKE :prefixe OR lower(u.prenom) LIKE :prefixe)
              AND (:enLigne = FALSE OR u.derniere_activite > :seuilEnLigne)
              AND (:formationId = 0 OR EXISTS (SELECT 1 FROM formation fm
                                               WHERE fm.id = :formationId AND """ + RegleMembres.FORMATION_VALIDEE + "))";

    /** Annuaire : comptes actifs filtrés, triés par nom puis prénom. */
    @Query(value = "SELECT u.* " + CONDITIONS_ANNUAIRE + " ORDER BY lower(u.nom), lower(u.prenom), u.id",
            countQuery = "SELECT count(*) " + CONDITIONS_ANNUAIRE, nativeQuery = true)
    Page<Utilisateur> chercher(@Param("role") String role, @Param("prefixe") String prefixe,
            @Param("enLigne") boolean enLigne, @Param("seuilEnLigne") LocalDateTime seuilEnLigne,
            @Param("formationId") long formationId, Pageable pageable);

    /** Lignes [utilisateurId, formationId, intitule] des formations validées par ces comptes. */
    @Query(value = "SELECT u.id, fm.id AS formation_id, fm.intitule FROM utilisateur u JOIN formation fm ON "
            + RegleMembres.FORMATION_VALIDEE + " WHERE u.id IN (:ids) ORDER BY fm.intitule", nativeQuery = true)
    List<Object[]> formationsValidees(@Param("ids") Collection<Long> ids);

    /** Vrai si ces deux participants ont validé au moins une même formation. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM formation fm WHERE (SELECT count(*) FROM utilisateur u"
            + " WHERE u.id IN (:un, :autre) AND u.role = 'PARTICIPANT' AND " + RegleMembres.FORMATION_VALIDEE
            + ") = 2)", nativeQuery = true)
    boolean ontUneFormationValideeCommune(@Param("un") Long un, @Param("autre") Long autre);
}
