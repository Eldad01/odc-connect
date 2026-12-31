package com.odc.backend.dto;

import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Une étape du déroulé (heure « HH:mm » facultative, titre, texte). */
public record EtapeDerouleRequete(

        @JsonFormat(pattern = "HH:mm")
        LocalTime heure,

        @NotBlank(message = "Le titre d'une étape du déroulé est obligatoire.")
        @Size(max = 150, message = "Le titre d'une étape ne doit pas dépasser 150 caractères.")
        String titre,

        @Size(max = 500, message = "Le texte d'une étape ne doit pas dépasser 500 caractères.")
        String texte) {
}
