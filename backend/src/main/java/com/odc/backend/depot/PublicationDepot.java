package com.odc.backend.depot;

import java.util.List;
import java.util.Optional;

import java.time.LocalDateTime;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Publication;

/**
 * Accès aux publications (V11). Règle de visibilité, écrite une seule fois
 * (VISIBLE) : une publication sans groupe est visible par tous ; une publication
 * de groupe, par les membres du groupe ; l'administrateur voit tout.
 */
public interface PublicationDepot extends JpaRepository<Publication, Long> {

    String VISIBLE = " (:admin = true or g is null or exists (select 1 from MembreGroupe m "
            + "where m.id.groupeId = g.id and m.id.utilisateurId = :utilisateurId)) ";

    String FILTRES = " and (:groupeId is null or g.id = :groupeId)"
            + " and (:categorieId is null or p.categorie.id = :categorieId) ";

    /** Nombre de publications visibles par catégorie. */
    interface NombreParCategorie {
        Long getCategorieId();

        long getNombre();
    }

    /** Fil : publications visibles, la plus récente d'abord. */
    @EntityGraph(attributePaths = { "auteur", "categorie", "groupe" })
    @Query(value = "select p from Publication p left join p.groupe g where" + VISIBLE + FILTRES
            + "order by p.dateCreation desc, p.id desc",
            countQuery = "select count(p) from Publication p left join p.groupe g where" + VISIBLE + FILTRES)
    Page<Publication> fil(@Param("utilisateurId") Long utilisateurId, @Param("admin") boolean admin,
            @Param("groupeId") Long groupeId, @Param("categorieId") Long categorieId, Pageable pageable);

    @Query("select p.categorie.id as categorieId, count(p) as nombre from Publication p left join p.groupe g where"
            + VISIBLE + " and (:groupeId is null or g.id = :groupeId) group by p.categorie.id")
    List<NombreParCategorie> compter(@Param("utilisateurId") Long utilisateurId, @Param("admin") boolean admin,
            @Param("groupeId") Long groupeId);

    /** Une publication visible par cet utilisateur. */
    @EntityGraph(attributePaths = { "auteur", "categorie", "groupe" })
    @Query("select p from Publication p left join p.groupe g where p.id = :id and" + VISIBLE)
    Optional<Publication> trouverVisible(@Param("id") Long id, @Param("utilisateurId") Long utilisateurId,
            @Param("admin") boolean admin);

    /** Publications d'un membre visibles par cet utilisateur, la plus récente d'abord (contributions). */
    @EntityGraph(attributePaths = { "auteur", "categorie", "groupe" })
    @Query(value = "select p from Publication p left join p.groupe g where p.auteur.id = :auteurId and" + VISIBLE
            + "order by p.dateCreation desc, p.id desc",
            countQuery = "select count(p) from Publication p left join p.groupe g where p.auteur.id = :auteurId and"
                    + VISIBLE)
    Page<Publication> contributions(@Param("auteurId") Long auteurId, @Param("utilisateurId") Long utilisateurId,
            @Param("admin") boolean admin, Pageable pageable);

    /** Nombre de publications d'un membre visibles par cet utilisateur (profil public). */
    @Query("select count(p) from Publication p left join p.groupe g where p.auteur.id = :auteurId and" + VISIBLE)
    long compterContributions(@Param("auteurId") Long auteurId, @Param("utilisateurId") Long utilisateurId,
            @Param("admin") boolean admin);

    /** Mes publications enregistrées que je vois encore, la dernière enregistrée d'abord. */
    @EntityGraph(attributePaths = { "auteur", "categorie", "groupe" })
    @Query(value = "select p from Publication p left join p.groupe g, PublicationEnregistree e "
            + "where e.id.publicationId = p.id and e.id.utilisateurId = :utilisateurId and" + VISIBLE
            + "order by e.dateEnregistrement desc, p.id desc",
            countQuery = "select count(p) from Publication p left join p.groupe g, PublicationEnregistree e "
                    + "where e.id.publicationId = p.id and e.id.utilisateurId = :utilisateurId and" + VISIBLE)
    Page<Publication> enregistrees(@Param("utilisateurId") Long utilisateurId, @Param("admin") boolean admin,
            Pageable pageable);

    /** Publications visibles dont le sondage est encore ouvert, la plus récente d'abord. */
    @EntityGraph(attributePaths = { "auteur", "categorie", "groupe" })
    @Query("select p from Publication p left join p.groupe g where" + VISIBLE
            + "and (:groupeId is null or g.id = :groupeId) and exists (select 1 from Sondage s "
            + "where s.publicationId = p.id and s.dateFin > :maintenant) order by p.dateCreation desc, p.id desc")
    List<Publication> sondagesEnCours(@Param("utilisateurId") Long utilisateurId, @Param("admin") boolean admin,
            @Param("groupeId") Long groupeId, @Param("maintenant") LocalDateTime maintenant, Limit limite);

    /**
     * Supprime une publication en base ; la base supprime aussi tout ce qui en
     * dépend (commentaires, j'aime, signets, sondage, votes, mentions : ON DELETE CASCADE).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Publication p where p.id = :id")
    int supprimerAvecDependances(@Param("id") Long id);

    boolean existsByCategorieId(Long categorieId);

    boolean existsByGroupeId(Long groupeId);
}
