package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.FormatEvenement;
import com.odc.backend.entite.TypeEvenement;

/**
 * Détail d'un événement. lienVisio n'est renvoyé qu'aux inscrits et à
 * l'administrateur (null sinon) ; lienVisioDisponibleApresInscription est vrai
 * pour un événement en ligne que l'utilisateur n'a pas encore rejoint.
 */
public record EvenementDetailReponse(Long id, String titre, String description, TypeEvenement type,
        FormatEvenement format, LocalDateTime debut, LocalDateTime fin, String lieu, GroupeCourtReponse groupe,
        Integer places, long nombreInscrits, Integer placesRestantes, boolean complet, boolean enCours,
        boolean inscriptionOuverte, boolean inscrit, String lienVisio, boolean lienVisioDisponibleApresInscription,
        OrganisateurReponse organisateur, List<EtapeDerouleReponse> deroule, LocalDateTime dateCreation) {
}
