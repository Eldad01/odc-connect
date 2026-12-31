package com.odc.backend.controleur;

import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.ConversationPriveeRequete;
import com.odc.backend.dto.ConversationReponse;
import com.odc.backend.dto.EtatMessagerieReponse;
import com.odc.backend.dto.LectureReponse;
import com.odc.backend.dto.LectureRequete;
import com.odc.backend.dto.MessageConversationReponse;
import com.odc.backend.dto.MessageRequete;
import com.odc.backend.dto.NombreReponse;
import com.odc.backend.dto.ParametresMessagerieReponse;
import com.odc.backend.dto.ParametresMessagerieRequete;
import com.odc.backend.service.ServiceConversations;
import com.odc.backend.service.ServiceConversations.ConversationOuverte;
import com.odc.backend.service.ServiceEtatMessagerie;
import com.odc.backend.service.ServiceMessages;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import com.odc.backend.entite.Utilisateur;

import jakarta.validation.Valid;

/**
 * Messagerie de tout utilisateur connecté (ADMIN et PARTICIPANT) :
 * conversations privées et de groupe, messages, lecture et réglages.
 */
@RestController
@RequestMapping("/messagerie")
public class ControleurMessagerie {

    private final ServiceConversations serviceConversations;
    private final ServiceMessages serviceMessages;
    private final ServiceEtatMessagerie serviceEtat;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurMessagerie(ServiceConversations serviceConversations, ServiceMessages serviceMessages,
            ServiceEtatMessagerie serviceEtat, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceConversations = serviceConversations;
        this.serviceMessages = serviceMessages;
        this.serviceEtat = serviceEtat;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /**
     * État de la messagerie (version, messages non lus, notifications non lues),
     * à interroger toutes les 30 s avec If-None-Match : 304 sans requête à la
     * base quand rien n'a changé.
     */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/etat")
    public ResponseEntity<EtatMessagerieReponse> etat(Principal principal,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String siDifferent) {
        Long id = ServiceUtilisateurConnecte.identifiantDuJeton(principal);
        if (id != null && siDifferent != null) {
            Optional<String> etag = serviceEtat.etagEtat(id);
            if (etag.isPresent() && Etags.correspond(siDifferent, etag.get())) {
                return Etags.pasModifie(etag.get());
            }
        }
        EtatMessagerieReponse etat = serviceEtat.etat(utilisateurConnecte.actif(principal));
        if (Etags.correspond(siDifferent, etat.version())) {
            return Etags.pasModifie(etat.version());
        }
        return ResponseEntity.ok().eTag(etat.version()).body(etat);
    }

    /** Renvoie la conversation privée avec cette personne (200) ou la crée (201). */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/conversations/privees")
    public ResponseEntity<ConversationReponse> ouvrirPrivee(Principal principal,
            @Valid @RequestBody ConversationPriveeRequete requete) {
        ConversationOuverte ouverte = serviceConversations.ouvrirPrivee(utilisateurConnecte.actif(principal),
                requete.utilisateurId());
        if (ouverte.creee()) {
            return ResponseEntity.created(URI.create("/messagerie/conversations/" + ouverte.conversation().id()))
                    .body(ouverte.conversation());
        }
        return ResponseEntity.ok(ouverte.conversation());
    }

    /** Ses conversations privées et ses groupes, le message le plus récent d'abord. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/conversations")
    public Page<ConversationReponse> lister(Principal principal, @PageableDefault(size = 20) Pageable pageable) {
        return serviceConversations.lister(utilisateurConnecte.actif(principal), pageable);
    }

    /** Total des messages non lus (badge). */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/non-lus")
    public NombreReponse nombreNonLus(Principal principal) {
        return new NombreReponse(serviceConversations.nombreNonLus(utilisateurConnecte.actif(principal)));
    }

    /**
     * Messages : les 30 derniers, ou avant={id} (historique), ou apres={id}
     * (nouveaux messages). Avec apres, la réponse porte un ETag : avec
     * If-None-Match, 304 sans requête à la base quand rien n'a changé.
     */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<List<MessageConversationReponse>> messages(Principal principal, @PathVariable Long id,
            @RequestParam(required = false) Long avant, @RequestParam(required = false) Long apres,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String siDifferent) {
        boolean nouveaux = apres != null && avant == null;
        Long utilisateurId = ServiceUtilisateurConnecte.identifiantDuJeton(principal);
        if (nouveaux && utilisateurId != null && siDifferent != null) {
            Optional<String> etag = serviceEtat.etagNouveauxMessages(utilisateurId, id, apres);
            if (etag.isPresent() && Etags.correspond(siDifferent, etag.get())) {
                return Etags.pasModifie(etag.get());
            }
        }
        Utilisateur moi = utilisateurConnecte.actif(principal);
        // ETag calculé AVANT la lecture : un message arrivé entre-temps changera la version.
        String etag = nouveaux ? serviceEtat.etagMessages(moi.getId(), id, apres) : null;
        List<MessageConversationReponse> messages = serviceMessages.lister(moi, id, avant, apres);
        return etag == null ? ResponseEntity.ok(messages) : ResponseEntity.ok().eTag(etag).body(messages);
    }

    /** Envoie un message ; 201. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/conversations/{id}/messages")
    public ResponseEntity<MessageConversationReponse> envoyer(Principal principal, @PathVariable Long id,
            @Valid @RequestBody MessageRequete requete) {
        MessageConversationReponse message = serviceMessages.envoyer(utilisateurConnecte.actif(principal), id,
                requete.contenu());
        return ResponseEntity.status(HttpStatus.CREATED).body(message);
    }

    /** Enregistre jusqu'où l'utilisateur a lu (jamais en arrière). */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/conversations/{id}/lecture")
    public LectureReponse lire(Principal principal, @PathVariable Long id,
            @Valid @RequestBody LectureRequete requete) {
        return serviceMessages.lire(utilisateurConnecte.actif(principal), id, requete.dernierMessageId());
    }

    /** « Tout marquer comme lu » : toutes ses conversations ; renvoie le nombre de conversations lues. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/tout-lire")
    public NombreReponse toutLire(Principal principal) {
        return new NombreReponse(serviceMessages.toutLire(utilisateurConnecte.actif(principal)));
    }

    /** Messages épinglés de la conversation. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/conversations/{id}/epingles")
    public List<MessageConversationReponse> epingles(Principal principal, @PathVariable Long id) {
        return serviceMessages.epingles(utilisateurConnecte.actif(principal), id);
    }

    /** Ses réglages de messagerie. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/parametres")
    public ParametresMessagerieReponse parametres(Principal principal) {
        return serviceMessages.parametres(utilisateurConnecte.actif(principal));
    }

    /** Active ou désactive ses confirmations de lecture. */
    @PreAuthorize("isAuthenticated()")
    @PatchMapping("/parametres")
    public ParametresMessagerieReponse modifierParametres(Principal principal,
            @Valid @RequestBody ParametresMessagerieRequete requete) {
        return serviceMessages.modifierParametres(utilisateurConnecte.actif(principal),
                requete.confirmationLecture());
    }
}
