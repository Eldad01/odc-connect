package com.odc.backend.securite;

import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Crée le premier administrateur au démarrage de l'API, s'il n'existe encore
 * aucun compte ADMIN (sinon personne ne pourrait inscrire les participants).
 * <ul>
 * <li>Les informations viennent des variables ADMIN_EMAIL, ADMIN_PRENOM, ADMIN_NOM
 * et ADMIN_MOT_DE_PASSE (propriétés app.admin.*), vides par défaut.</li>
 * <li>Si un administrateur existe déjà, rien n'est fait.</li>
 * <li>S'il manque une information, un avertissement est écrit dans les journaux
 * et l'API démarre quand même.</li>
 * <li>Le mot de passe (8 caractères au moins) est haché avec BCrypt coût 12 et
 * n'est jamais écrit dans les journaux.</li>
 * </ul>
 */
@Component
public class CreationPremierAdministrateur implements ApplicationRunner {

    private static final Logger journal = LoggerFactory.getLogger(CreationPremierAdministrateur.class);

    private static final int LONGUEUR_MINIMUM = 8;

    private final UtilisateurDepot utilisateurDepot;
    private final PasswordEncoder encodeurMotDePasse;
    private final String email;
    private final String prenom;
    private final String nom;
    private final String motDePasse;

    public CreationPremierAdministrateur(UtilisateurDepot utilisateurDepot,
            PasswordEncoder encodeurMotDePasse,
            @Value("${app.admin.email:}") String email,
            @Value("${app.admin.prenom:}") String prenom,
            @Value("${app.admin.nom:}") String nom,
            @Value("${app.admin.mot-de-passe:}") String motDePasse) {
        this.utilisateurDepot = utilisateurDepot;
        this.encodeurMotDePasse = encodeurMotDePasse;
        this.email = email;
        this.prenom = prenom;
        this.nom = nom;
        this.motDePasse = motDePasse;
    }

    /**
     * Pas de @Transactional : chaque lecture et l'enregistrement ont leur propre
     * transaction courte, et le calcul BCrypt se fait entre les deux, sans tenir
     * de connexion à la base.
     */
    @Override
    public void run(ApplicationArguments arguments) {
        creerSiAucunAdministrateur();
    }

    /** Renvoie vrai si l'administrateur a été créé. */
    boolean creerSiAucunAdministrateur() {
        if (utilisateurDepot.existsByRole(Role.ADMIN)) {
            return false;
        }
        if (estVide(email) || estVide(prenom) || estVide(nom) || estVide(motDePasse)) {
            journal.warn("Aucun administrateur n'existe. Renseignez ADMIN_EMAIL, ADMIN_PRENOM, ADMIN_NOM "
                    + "et ADMIN_MOT_DE_PASSE (8 caractères au moins), puis redémarrez l'API pour le créer.");
            return false;
        }
        if (motDePasse.length() < LONGUEUR_MINIMUM) {
            journal.warn("Premier administrateur non créé : ADMIN_MOT_DE_PASSE doit contenir "
                    + "au moins {} caractères.", LONGUEUR_MINIMUM);
            return false;
        }
        String adresse = email.trim().toLowerCase(Locale.ROOT);
        if (!adresse.contains("@")) {
            journal.warn("Premier administrateur non créé : ADMIN_EMAIL n'est pas une adresse e-mail valide.");
            return false;
        }
        if (utilisateurDepot.existsByEmailIgnoreCase(adresse)) {
            journal.warn("Premier administrateur non créé : ADMIN_EMAIL est déjà utilisée par un autre compte.");
            return false;
        }

        // BCrypt hors de toute transaction
        String empreinte = encodeurMotDePasse.encode(motDePasse);
        Utilisateur administrateur = new Utilisateur(nom.trim(), prenom.trim(), adresse, Role.ADMIN,
                StatutCompte.ACTIF);
        administrateur.setMotDePasse(empreinte);
        utilisateurDepot.save(administrateur);
        journal.info("Premier administrateur créé : utilisateur id {}", administrateur.getId());
        return true;
    }

    private static boolean estVide(String valeur) {
        return valeur == null || valeur.isBlank();
    }
}
