package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Jeton;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;

/**
 * Accès à la table jeton. Chacun y ajoute les requêtes dont il a besoin pour sa
 * partie.
 */
public interface JetonDepot extends JpaRepository<Jeton, Long> {

    Optional<Jeton> findByValeurHachee(String valeurHachee);

    /**
     * Marque un jeton comme utilisé s'il ne l'est pas encore. Renvoie 0 si une
     * autre requête l'a utilisé juste avant (usage unique garanti par la base).
     */
    @Modifying(flushAutomatically = true)
    @Query("update Jeton j set j.utilise = true where j.id = :id and j.utilise = false")
    int marquerUtilise(@Param("id") Long id);

    /**
     * Nombre de jetons d'un type dont la date d'expiration est après cette date.
     * Pour REINITIALISATION (1 heure), cela compte les demandes de la dernière heure (RG 10).
     */
    long countByUtilisateurAndTypeAndDateExpirationAfter(Utilisateur utilisateur, TypeJeton type,
            LocalDateTime date);

    /** Rend inutilisables, en une requête, tous les jetons d'un type pour cet utilisateur. */
    @Modifying(flushAutomatically = true)
    @Query("update Jeton j set j.utilise = true where j.utilisateur = :utilisateur and j.type = :type and j.utilise = false")
    int invaliderJetons(@Param("utilisateur") Utilisateur utilisateur, @Param("type") TypeJeton type);

    /**
     * Supprime les jetons déjà utilisés ou expirés (nettoyage quotidien, section
     * 3.6).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM jeton WHERE utilise = TRUE OR date_expiration < :maintenant", nativeQuery = true)
    int supprimerJetonsInutilisables(@Param("maintenant") LocalDateTime maintenant);
}