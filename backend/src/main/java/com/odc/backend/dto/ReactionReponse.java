package com.odc.backend.dto;

/** État du « j'aime » après un ajout ou un retrait. */
public record ReactionReponse(boolean jaime, long nombreJaime) {
}
