package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Accès à la table utilisateur. Chacun y ajoute les requêtes dont il a besoin
 * pour sa partie.
 */
public interface UtilisateurDepot extends JpaRepository<Utilisateur, Long>, JpaSpecificationExecutor<Utilisateur> {

    /**
     * Participants à prévenir d'une nouvelle offre (US 05, RG 07, RG 14) : comptes
     * actifs, avec au moins
     * une période validée dans une formation ciblée, notifications non coupées, pas
     * encore notifiés.
     */
    @Query(value = """
            SELECT u.* FROM utilisateur u
            WHERE u.role = 'PARTICIPANT' AND u.statut = 'ACTIF'
              AND EXISTS (SELECT 1 FROM parcours p
                          JOIN periode_parcours pp ON pp.parcours_id = p.id AND pp.verification = 'VALIDE'
                          JOIN offre_formation ofo ON ofo.formation_id = p.formation_id
                          WHERE p.participant_id = u.id AND ofo.offre_id = :offreId)
              AND NOT EXISTS (SELECT 1 FROM parametres_notification pn
                              WHERE pn.participant_id = u.id AND pn.notifications_actives = FALSE)
              AND NOT EXISTS (SELECT 1 FROM notification n
                              WHERE n.participant_id = u.id AND n.offre_id = :offreId AND n.type = 'NOUVELLE_OFFRE')
            """, nativeQuery = true)
    List<Utilisateur> trouverDestinatairesNouvelleOffre(@Param("offreId") Long offreId);

    /**
     * Compte de cette adresse, sans tenir compte des majuscules. Écrit avec
     * lower(...) (et non upper(...) comme le ferait IgnoreCase) pour utiliser
     * l'index idx_utilisateur_email_minuscules (V6) : appelée à chaque requête.
     */
    @Query("select u from Utilisateur u where lower(u.email) = lower(:email)")
    Optional<Utilisateur> findByEmailIgnoreCase(@Param("email") String email);

    /**
     * Relit un compte en le verrouillant (SELECT ... FOR UPDATE) jusqu'à la fin de
     * la transaction : deux connexions simultanées sur le même compte enregistrent
     * leur résultat l'une après l'autre, et deux échecs comptent bien pour deux.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Utilisateur u where u.id = :id")
    Optional<Utilisateur> trouverPourMiseAJour(@Param("id") Long id);

    /** Vrai si ce téléphone appartient déjà à un autre compte (profil, V8). */
    boolean existsByTelephoneAndIdNot(String telephone, Long id);

    /** Vrai si un compte a cette adresse, sans tenir compte des majuscules (même index). */
    @Query("select count(u) > 0 from Utilisateur u where lower(u.email) = lower(:email)")
    boolean existsByEmailIgnoreCase(@Param("email") String email);

    /** Vrai s'il existe au moins un compte de ce rôle (premier administrateur au démarrage). */
    boolean existsByRole(Role role);

    /**
     * Comptes existants pour une liste d'adresses (déjà en minuscules), en une
     * seule requête (importation par lots).
     */
    /** Statut du compte (profil de messagerie), sans charger tout l'utilisateur. */
    @Query("select u.statut from Utilisateur u where u.id = :id")
    Optional<StatutCompte> statutDe(@Param("id") Long id);

    @Query("select u from Utilisateur u where lower(u.email) in :emails")
    List<Utilisateur> findAllByEmails(@Param("emails") Collection<String> emails);

    /**
     * Statut « en ligne » : note l'activité d'un compte actif, au plus une fois
     * par minute (rien n'est écrit si la dernière activité est plus récente que
     * le seuil). Renvoie le nombre de lignes modifiées (0 ou 1).
     */
    @Transactional
    @Modifying(flushAutomatically = true)
    @Query("""
            update Utilisateur u set u.derniereActivite = :maintenant
            where lower(u.email) = lower(:email) and u.statut = com.odc.backend.entite.StatutCompte.ACTIF
              and (u.derniereActivite is null or u.derniereActivite < :seuil)
            """)
    int enregistrerActivite(@Param("email") String email, @Param("maintenant") LocalDateTime maintenant,
            @Param("seuil") LocalDateTime seuil);
}
