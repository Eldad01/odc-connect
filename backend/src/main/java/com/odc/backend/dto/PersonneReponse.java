package com.odc.backend.dto;

/** Une personne, sans son adresse e-mail : identifiant, nom et prénom. */
public record PersonneReponse(Long id, String nom, String prenom) {
}
