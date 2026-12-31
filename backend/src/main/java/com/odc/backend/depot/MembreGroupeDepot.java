package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.RoleGroupe;

/** Accès aux membres des groupes et à leur rôle (V7). */
public interface MembreGroupeDepot extends JpaRepository<MembreGroupe, MembreGroupeId> {

    /** Ordre d'affichage : l'encadrement d'abord, puis les membres, chacun par nom. */
    String ORDRE = " order by case m.role"
            + " when com.odc.backend.entite.RoleGroupe.FORMATEUR_REFERENT then 0"
            + " when com.odc.backend.entite.RoleGroupe.FORMATEUR then 1"
            + " when com.odc.backend.entite.RoleGroupe.INTERVENANT then 2"
            + " when com.odc.backend.entite.RoleGroupe.MODERATEUR then 3"
            + " else 4 end, lower(u.nom), lower(u.prenom), u.id";

    /** Comptes ACTIF seulement, sauf si tousStatuts (vue de l'administrateur). */
    String FILTRES = " where m.id.groupeId = :groupeId"
            + " and (:tousStatuts = true or u.statut = com.odc.backend.entite.StatutCompte.ACTIF)"
            + " and (:role is null or m.role = :role)"
            + " and (:enLigne = false or (u.derniereActivite > :seuil"
            + " and u.statut = com.odc.backend.entite.StatutCompte.ACTIF))";

    /** Nombres de membres et de membres en ligne de chaque groupe. */
    interface CompteursGroupe {
        Long getGroupeId();

        long getNombreMembres();

        long getNombreEnLigne();
    }

    /** Vrai si le groupe a au moins un membre (suppression du groupe). */
    boolean existsByIdGroupeId(Long groupeId);

    /** Compteurs de plusieurs groupes en une seule requête groupée ; seuls les comptes ACTIF comptent. */
    @Query("select m.id.groupeId as groupeId, count(m) as nombreMembres, "
            + "coalesce(sum(case when u.derniereActivite > :seuil then 1 else 0 end), 0) as nombreEnLigne "
            + "from MembreGroupe m join m.utilisateur u "
            + "where m.id.groupeId in :groupeIds and u.statut = com.odc.backend.entite.StatutCompte.ACTIF "
            + "group by m.id.groupeId")
    List<CompteursGroupe> compter(@Param("groupeIds") Collection<Long> groupeIds,
            @Param("seuil") LocalDateTime seuil);

    /** Les adhésions de cet utilisateur parmi ces groupes (pour « mon rôle »). */
    @Query("select m from MembreGroupe m where m.id.utilisateurId = :utilisateurId and m.id.groupeId in :groupeIds")
    List<MembreGroupe> adhesions(@Param("utilisateurId") Long utilisateurId,
            @Param("groupeIds") Collection<Long> groupeIds);

    /** Membres d'un groupe, filtrés par rôle et par statut en ligne (filtres facultatifs). */
    @Query(value = "select m from MembreGroupe m join fetch m.utilisateur u" + FILTRES + ORDRE,
            countQuery = "select count(m) from MembreGroupe m join m.utilisateur u" + FILTRES)
    Page<MembreGroupe> membres(@Param("groupeId") Long groupeId, @Param("tousStatuts") boolean tousStatuts,
            @Param("role") RoleGroupe role,
            @Param("enLigne") boolean enLigne, @Param("seuil") LocalDateTime seuil, Pageable pageable);

    /**
     * Groupes communs à deux personnes : l'adhésion de l'autre personne dans
     * chaque groupe dont nous sommes tous les deux membres, par intitulé.
     */
    @Query("select autre from MembreGroupe moi, MembreGroupe autre join fetch autre.groupe g "
            + "where moi.id.groupeId = autre.id.groupeId and moi.id.utilisateurId = :moiId "
            + "and autre.id.utilisateurId = :autreId order by lower(g.intitule), g.id")
    List<MembreGroupe> enCommun(@Param("moiId") Long moiId, @Param("autreId") Long autreId);

    /** Adhésions de ces personnes dans ces groupes (rôle des auteurs affiché dans le fil). */
    @Query("select m from MembreGroupe m where m.id.groupeId in :groupeIds and m.id.utilisateurId in :utilisateurIds")
    List<MembreGroupe> adhesionsDe(@Param("groupeIds") Collection<Long> groupeIds,
            @Param("utilisateurIds") Collection<Long> utilisateurIds);

    /** Encadrement d'un groupe : tous les rôles sauf MEMBRE ; comptes ACTIF seulement, sauf si tousStatuts. */
    @Query("select m from MembreGroupe m join fetch m.utilisateur u where m.id.groupeId = :groupeId "
            + "and (:tousStatuts = true or u.statut = com.odc.backend.entite.StatutCompte.ACTIF) "
            + "and m.role <> com.odc.backend.entite.RoleGroupe.MEMBRE" + ORDRE)
    List<MembreGroupe> encadrement(@Param("groupeId") Long groupeId, @Param("tousStatuts") boolean tousStatuts);

    /** Adhésions de ces personnes, avec leur groupe, par intitulé (rôle affiché et promotions de l'annuaire). */
    @Query("select m from MembreGroupe m join fetch m.groupe g where m.id.utilisateurId in :utilisateurIds "
            + "order by lower(g.intitule), g.id")
    List<MembreGroupe> adhesionsDe(@Param("utilisateurIds") Collection<Long> utilisateurIds);
}
