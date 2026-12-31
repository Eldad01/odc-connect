package com.odc.backend.dto;

import java.time.LocalDateTime;

/** Événement concerné par une notification. id et debut valent null une fois l'événement annulé (supprimé). */
public record EvenementNotificationReponse(Long id, String titre, LocalDateTime debut) {
}
