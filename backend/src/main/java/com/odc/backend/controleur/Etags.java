package com.odc.backend.controleur;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Comparaison de l'en-tête If-None-Match avec un ETag, et réponse 304. */
final class Etags {

    private Etags() {
    }

    /**
     * Vrai si l'en-tête If-None-Match (une ou plusieurs valeurs séparées par des
     * virgules, avec ou sans guillemets et préfixe W/) contient cet ETag, ou « * ».
     */
    static boolean correspond(String siDifferent, String etag) {
        if (siDifferent == null || siDifferent.isBlank() || etag == null) {
            return false;
        }
        for (String valeur : siDifferent.split(",")) {
            String nettoyee = valeur.strip();
            if (nettoyee.equals("*")) {
                return true;
            }
            if (nettoyee.startsWith("W/")) {
                nettoyee = nettoyee.substring(2);
            }
            if (nettoyee.length() >= 2 && nettoyee.startsWith("\"") && nettoyee.endsWith("\"")) {
                nettoyee = nettoyee.substring(1, nettoyee.length() - 1);
            }
            if (nettoyee.equals(etag)) {
                return true;
            }
        }
        return false;
    }

    /** Réponse 304 « rien de nouveau », sans corps, avec l'ETag. */
    static <T> ResponseEntity<T> pasModifie(String etag) {
        return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).build();
    }
}
