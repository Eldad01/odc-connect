package com.odc.backend.dto;

/** Ma progression dans un parcours : « 8 ressources sur 20 », « 40 % ». */
public record ProgressionReponse(long terminees, long total, int pourcentage) {
}
