package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.RoleAffiche;
import com.odc.backend.entite.TypeConversation;

/**
 * Une conversation de la liste. Privée : l'autre personne et son statut en
 * ligne (formationId, nombreMembres et nombreEnLigne valent null). Groupe : la
 * formation, le nombre de membres et le nombre en ligne (autre et enLigne
 * valent null). Sans message, extrait et dateDernierMessage valent null.
 * Lot 14 : pour une conversation privée, le rôle affiché de l'autre personne et
 * son libellé (null pour un groupe).
 */
public record ConversationReponse(Long id, TypeConversation type, String titre, PersonneReponse autre,
        Boolean enLigne, Long formationId, Long nombreMembres, Long nombreEnLigne, String extrait,
        LocalDateTime dateDernierMessage, long nonLus, RoleAffiche roleAffiche, String libelleRole) {
}
