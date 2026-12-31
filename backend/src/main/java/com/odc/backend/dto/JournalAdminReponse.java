package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.Map;

import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Une ligne du journal des administrateurs. admin vaut null si le compte a été
 * supprimé ; nomAdmin vaut alors « Compte supprimé ». detail : nombres,
 * booléens et codes seulement.
 */
public record JournalAdminReponse(Long id, PersonneReponse admin, String nomAdmin, ActionAdmin action,
        TypeCibleJournal typeCible, Long cibleId, LocalDateTime date, Map<String, Object> detail) {
}
