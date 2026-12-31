package com.odc.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Données reçues pour se connecter (POST /auth/connexion).
 * seSouvenirDeMoi est facultatif : absent ou true, session de 7 jours (comportement
 * d'origine) ; false, session courte de 12 heures dans un cookie de session.
 */
public record ConnexionRequete(

        @NotBlank(message = "L'adresse e-mail est obligatoire.")
        @Email(message = "L'adresse e-mail n'est pas valide.")
        String email,

        @NotBlank(message = "Le mot de passe est obligatoire.")
        String motDePasse,

        Boolean seSouvenirDeMoi) {

    /** Sans choix « Se souvenir de moi » : session de 7 jours, comme avant. */
    public ConnexionRequete(String email, String motDePasse) {
        this(email, motDePasse, null);
    }
}
