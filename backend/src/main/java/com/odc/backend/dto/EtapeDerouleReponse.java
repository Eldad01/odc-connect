package com.odc.backend.dto;

import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

/** Une étape du déroulé d'un événement. */
public record EtapeDerouleReponse(@JsonFormat(pattern = "HH:mm") LocalTime heure, String titre, String texte) {
}
