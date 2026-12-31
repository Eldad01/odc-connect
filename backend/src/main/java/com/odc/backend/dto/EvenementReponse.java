package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.FormatEvenement;
import com.odc.backend.entite.TypeEvenement;

/**
 * Un événement dans une liste (vue du mois, « à venir »). groupe vaut null pour
 * un événement de toute la communauté ; placesRestantes vaut null si les places
 * sont illimitées. inscriptionOuverte est faux si l'événement a commencé ou est complet.
 * Lot 14 : l'organisateur (nom, rôle du compte et rôle dans le groupe), comme dans le détail.
 */
public record EvenementReponse(Long id, String titre, TypeEvenement type, FormatEvenement format,
        LocalDateTime debut, LocalDateTime fin, String lieu, GroupeCourtReponse groupe,
        long nombreInscrits, Integer placesRestantes, boolean complet, boolean enCours,
        boolean inscriptionOuverte, boolean inscrit, OrganisateurReponse organisateur) {
}
