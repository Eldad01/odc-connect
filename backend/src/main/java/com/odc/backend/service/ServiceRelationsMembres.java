package com.odc.backend.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.DemandeContactDepot;
import com.odc.backend.depot.MembreDepot;
import com.odc.backend.dto.RelationMembre;
import com.odc.backend.entite.DemandeContact;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.entite.Utilisateur;

/**
 * Relations entre deux comptes de la messagerie : même formation validée,
 * contact accepté, demande en attente. Sert à l'annuaire, aux demandes de
 * contact et au droit d'écrire.
 */
@Service
public class ServiceRelationsMembres {

    private final MembreDepot membreDepot;
    private final DemandeContactDepot demandeDepot;

    public ServiceRelationsMembres(MembreDepot membreDepot, DemandeContactDepot demandeDepot) {
        this.membreDepot = membreDepot;
        this.demandeDepot = demandeDepot;
    }

    /** Vrai si ce sont deux participants qui ont validé une même formation. */
    @Transactional(readOnly = true)
    public boolean ontUneFormationCommune(Utilisateur un, Utilisateur autre) {
        return membreDepot.ontUneFormationValideeCommune(un.getId(), autre.getId());
    }

    /**
     * Droit d'écrire : même formation validée, demande de contact acceptée entre
     * les deux, ou l'un des deux est ADMIN.
     */
    @Transactional(readOnly = true)
    public boolean peutEcrire(Utilisateur un, Utilisateur autre) {
        if (un.getId().equals(autre.getId())) {
            return false;
        }
        if (un.getRole() == Role.ADMIN || autre.getRole() == Role.ADMIN || ontUneFormationCommune(un, autre)) {
            return true;
        }
        return demandeDepot.entre(un.getId(), autre.getId()).stream()
                .anyMatch(demande -> demande.getStatut() == StatutDemande.ACCEPTEE);
    }

    /** Relation de « moi » avec « autre », dans l'ordre de priorité de {@link RelationMembre}. */
    @Transactional(readOnly = true)
    public RelationMembre relation(Utilisateur moi, Utilisateur autre) {
        if (moi.getId().equals(autre.getId())) {
            return RelationMembre.MOI;
        }
        if (moi.getRole() == Role.ADMIN || autre.getRole() == Role.ADMIN) {
            return RelationMembre.ADMIN;
        }
        if (ontUneFormationCommune(moi, autre)) {
            return RelationMembre.MEME_FORMATION;
        }
        List<DemandeContact> demandes = demandeDepot.entre(moi.getId(), autre.getId());
        if (demandes.stream().anyMatch(d -> d.getStatut() == StatutDemande.ACCEPTEE)) {
            return RelationMembre.CONTACT;
        }
        for (DemandeContact demande : demandes) {
            if (demande.getStatut() == StatutDemande.EN_ATTENTE) {
                return demande.getDemandeur().getId().equals(moi.getId()) ? RelationMembre.DEMANDE_ENVOYEE
                        : RelationMembre.DEMANDE_RECUE;
            }
        }
        return RelationMembre.AUCUNE;
    }
}
