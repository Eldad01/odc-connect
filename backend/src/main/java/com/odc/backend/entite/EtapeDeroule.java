package com.odc.backend.entite;

import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Une étape du déroulé d'un événement (table evenement_deroule, V10). */
@Embeddable
public class EtapeDeroule {

    @Column(name = "heure")
    private LocalTime heure;

    @Column(name = "titre", nullable = false, length = 150)
    private String titre;

    @Column(name = "texte", length = 500)
    private String texte;

    protected EtapeDeroule() {
        // constructeur exigé par JPA
    }

    public EtapeDeroule(LocalTime heure, String titre, String texte) {
        this.heure = heure;
        this.titre = titre;
        this.texte = texte;
    }

    public LocalTime getHeure() {
        return heure;
    }

    public String getTitre() {
        return titre;
    }

    public String getTexte() {
        return texte;
    }
}
