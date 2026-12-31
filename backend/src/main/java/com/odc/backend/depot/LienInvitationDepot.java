package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.LienInvitation;

import jakarta.persistence.LockModeType;

/** Liens d'invitation (V14). On les retrouve par l'empreinte du jeton, jamais par le jeton. */
public interface LienInvitationDepot extends JpaRepository<LienInvitation, Long> {

    @EntityGraph(attributePaths = { "groupe", "groupe.formation" })
    Optional<LienInvitation> findByJetonHache(String jetonHache);

    /** Le lien verrouillé jusqu'à la fin de la transaction : le quota ne peut pas être dépassé. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LienInvitation l where l.jetonHache = :jetonHache")
    Optional<LienInvitation> verrouiller(@Param("jetonHache") String jetonHache);

    /** Liens les plus récents d'abord, filtrés par état (null : tous). */
    @EntityGraph(attributePaths = { "groupe", "groupe.formation", "creePar" })
    @Query(value = "select l from LienInvitation l where :etat is null"
            + " or (:etat = 'REVOQUE' and l.revoqueLe is not null)"
            + " or (:etat = 'EXPIRE' and l.revoqueLe is null and l.dateExpiration <= :maintenant)"
            + " or (:etat = 'EPUISE' and l.revoqueLe is null and l.dateExpiration > :maintenant"
            + "     and l.utilisationsMax is not null and l.utilisations >= l.utilisationsMax)"
            + " or (:etat = 'ACTIF' and l.revoqueLe is null and l.dateExpiration > :maintenant"
            + "     and (l.utilisationsMax is null or l.utilisations < l.utilisationsMax))"
            + " order by l.dateCreation desc, l.id desc",
            countQuery = "select count(l) from LienInvitation l where :etat is null"
                    + " or (:etat = 'REVOQUE' and l.revoqueLe is not null)"
                    + " or (:etat = 'EXPIRE' and l.revoqueLe is null and l.dateExpiration <= :maintenant)"
                    + " or (:etat = 'EPUISE' and l.revoqueLe is null and l.dateExpiration > :maintenant"
                    + "     and l.utilisationsMax is not null and l.utilisations >= l.utilisationsMax)"
                    + " or (:etat = 'ACTIF' and l.revoqueLe is null and l.dateExpiration > :maintenant"
                    + "     and (l.utilisationsMax is null or l.utilisations < l.utilisationsMax))")
    Page<LienInvitation> lister(@Param("etat") String etat, @Param("maintenant") LocalDateTime maintenant,
            Pageable pageable);
}
