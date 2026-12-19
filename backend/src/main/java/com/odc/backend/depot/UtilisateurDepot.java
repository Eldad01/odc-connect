package com.odc.backend.depot;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Utilisateur;

import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Accès à la table utilisateur. Chacun y ajoute les requêtes dont il a besoin
 * pour sa partie.
 */
public interface UtilisateurDepot extends JpaRepository<Utilisateur, Long> {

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

    Optional<Utilisateur> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);
}
