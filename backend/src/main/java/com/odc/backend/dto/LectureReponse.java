package com.odc.backend.dto;

/** Position de lecture enregistrée (elle ne recule jamais). */
public record LectureReponse(Long conversationId, Long dernierMessageLuId) {
}
