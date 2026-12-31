package com.odc.backend.entite;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Clé de inscription_evenement : une inscription par événement et par personne. */
@Embeddable
public class InscriptionEvenementId implements Serializable {

    @Column(name = "evenement_id")
    private Long evenementId;

    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    protected InscriptionEvenementId() {
        // constructeur exigé par JPA
    }

    public InscriptionEvenementId(Long evenementId, Long utilisateurId) {
        this.evenementId = evenementId;
        this.utilisateurId = utilisateurId;
    }

    public Long getEvenementId() {
        return evenementId;
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof InscriptionEvenementId cle
                && Objects.equals(evenementId, cle.evenementId)
                && Objects.equals(utilisateurId, cle.utilisateurId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(evenementId, utilisateurId);
    }
}
