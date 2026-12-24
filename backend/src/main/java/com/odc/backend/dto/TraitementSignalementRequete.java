package com.odc.backend.dto;

/** Corps de PATCH /signalements/{id} : supprimerMessage=true supprime aussi le message signalé (absent = false). */
public record TraitementSignalementRequete(Boolean supprimerMessage) {
}
