package com.odc.backend.entite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Module du parcours Classroom d'un groupe (V13). */
@Entity
@Table(name = "module_classroom")
public class ModuleClassroom {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Groupe (et donc parcours) du module. */
    @Column(name = "groupe_id", nullable = false, updatable = false)
    private Long groupeId;

    @Column(name = "ordre", nullable = false)
    private int ordre;

    @Column(name = "titre", nullable = false, length = 150)
    private String titre;

    protected ModuleClassroom() {
        // constructeur exigé par JPA
    }

    public ModuleClassroom(Long groupeId, int ordre, String titre) {
        this.groupeId = groupeId;
        this.ordre = ordre;
        this.titre = titre;
    }

    public Long getId() {
        return id;
    }

    public Long getGroupeId() {
        return groupeId;
    }

    public int getOrdre() {
        return ordre;
    }

    public void setOrdre(int ordre) {
        this.ordre = ordre;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }
}
