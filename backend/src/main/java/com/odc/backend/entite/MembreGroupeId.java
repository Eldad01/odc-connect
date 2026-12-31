package com.odc.backend.entite;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Clé de membre_groupe : une ligne par groupe et par personne. */
@Embeddable
public class MembreGroupeId implements Serializable {

    @Column(name = "groupe_id")
    private Long groupeId;

    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    protected MembreGroupeId() {
        // constructeur exigé par JPA
    }

    public MembreGroupeId(Long groupeId, Long utilisateurId) {
        this.groupeId = groupeId;
        this.utilisateurId = utilisateurId;
    }

    public Long getGroupeId() {
        return groupeId;
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof MembreGroupeId cle
                && Objects.equals(groupeId, cle.groupeId)
                && Objects.equals(utilisateurId, cle.utilisateurId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(groupeId, utilisateurId);
    }
}
