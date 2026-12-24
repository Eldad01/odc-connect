package com.odc.backend.dto;

import java.time.LocalDateTime;

/**
 * Un message d'une conversation. Un message supprimé garde sa place mais son
 * contenu est remplacé par « Ce message a été supprimé ». Les confirmations
 * de lecture ne concernent que les messages de l'utilisateur connecté (moi =
 * true) : statutLecture pour une conversation privée, luPar et totalMembres
 * pour un groupe ; elles valent null sinon, ou si l'utilisateur connecté a
 * désactivé ses confirmations.
 */
public record MessageConversationReponse(Long id, Long conversationId, PersonneReponse expediteur, boolean moi,
        String contenu, boolean supprime, boolean epingle, LocalDateTime dateEnvoi, StatutLecture statutLecture,
        Integer luPar, Integer totalMembres) {
}
