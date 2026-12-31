package com.odc.backend.entite;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Ressource marquée « terminée » par un membre (V13) : une ligne par membre et par ressource. */
@Entity
@Table(name = "ressource_terminee")
public class RessourceTerminee {

    /** Clé : la ressource et le membre. */
    @Embeddable
    public static class Cle implements Serializable {

        @Column(name = "ressource_id")
        private Long ressourceId;

        @Column(name = "utilisateur_id")
        private Long utilisateurId;

        protected Cle() {
            // constructeur exigé par JPA
        }

        public Long getRessourceId() {
            return ressourceId;
        }

        public Long getUtilisateurId() {
            return utilisateurId;
        }

        @Override
        public boolean equals(Object autre) {
            return autre instanceof Cle cle && Objects.equals(ressourceId, cle.ressourceId)
                    && Objects.equals(utilisateurId, cle.utilisateurId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(ressourceId, utilisateurId);
        }
    }

    @EmbeddedId
    private Cle id;

    @Column(name = "date_terminee", nullable = false, insertable = false, updatable = false)
    private LocalDateTime dateTerminee;

    protected RessourceTerminee() {
        // constructeur exigé par JPA
    }

    public Cle getId() {
        return id;
    }

    public LocalDateTime getDateTerminee() {
        return dateTerminee;
    }
}
