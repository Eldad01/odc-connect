package com.odc.backend.service;

import org.hibernate.Hibernate;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostCommitDeleteEventListener;
import org.hibernate.event.spi.PostCommitInsertEventListener;
import org.hibernate.event.spi.PostCommitUpdateEventListener;
import org.hibernate.event.spi.PostDeleteEvent;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;

import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Message;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Utilisateur;

import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;

/**
 * Tient à jour les versions de la messagerie ({@link VersionsMessagerie}) à
 * partir des changements enregistrés par JPA, APRÈS la validation de leur
 * transaction (jamais pour une transaction annulée). Ainsi aucun service des
 * autres modules n'a besoin d'être modifié :
 * <ul>
 * <li>message envoyé, épinglé ou supprimé : version de sa conversation ;</li>
 * <li>notification créée, lue ou supprimée : version de son destinataire ;</li>
 * <li>compte modifié, conversation privée créée, parcours ou période changés :
 * profil de messagerie de la personne effacé ;</li>
 * <li>formation créée ou supprimée, offre supprimée (ses notifications partent
 * avec elle) : changement général.</li>
 * </ul>
 * Les mises à jour groupées (requêtes « update ... where ») ne passent pas par
 * ici : les services de la messagerie les signalent eux-mêmes.
 */
@Component
public class EcouteurVersionsMessagerie implements PostCommitInsertEventListener, PostCommitUpdateEventListener,
        PostCommitDeleteEventListener {

    private final EntityManagerFactory entityManagerFactory;
    private final VersionsMessagerie versions;

    public EcouteurVersionsMessagerie(EntityManagerFactory entityManagerFactory, VersionsMessagerie versions) {
        this.entityManagerFactory = entityManagerFactory;
        this.versions = versions;
    }

    @PostConstruct
    void inscrire() {
        EventListenerRegistry registre = entityManagerFactory.unwrap(SessionFactoryImplementor.class)
                .getEventListenerRegistry();
        registre.appendListeners(EventType.POST_COMMIT_INSERT, this);
        registre.appendListeners(EventType.POST_COMMIT_UPDATE, this);
        registre.appendListeners(EventType.POST_COMMIT_DELETE, this);
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        Class<?> classe = persister.getMappedClass();
        return classe == Message.class || classe == Notification.class || classe == Utilisateur.class
                || classe == Conversation.class || classe == Parcours.class || classe == PeriodeParcours.class
                || classe == Formation.class || classe == Offre.class;
    }

    @Override
    public void onPostInsert(PostInsertEvent evenement) {
        changement(evenement.getEntity(), false);
    }

    @Override
    public void onPostUpdate(PostUpdateEvent evenement) {
        changement(evenement.getEntity(), false);
    }

    @Override
    public void onPostDelete(PostDeleteEvent evenement) {
        changement(evenement.getEntity(), true);
    }

    @Override
    public void onPostInsertCommitFailed(PostInsertEvent evenement) {
        // Transaction annulée : rien n'a changé.
    }

    @Override
    public void onPostUpdateCommitFailed(PostUpdateEvent evenement) {
        // Transaction annulée : rien n'a changé.
    }

    @Override
    public void onPostDeleteCommitFailed(PostDeleteEvent evenement) {
        // Transaction annulée : rien n'a changé.
    }

    private void changement(Object entite, boolean suppression) {
        switch (entite) {
            case Message message -> versions.conversationModifieeMaintenant(message.getConversation().getId());
            case Notification notification ->
                versions.utilisateurModifieMaintenant(notification.getParticipant().getId());
            case Utilisateur utilisateur -> versions.appartenanceModifieeMaintenant(utilisateur.getId());
            case Conversation conversation -> {
                if (conversation.estPrivee()) {
                    versions.appartenanceModifieeMaintenant(conversation.getUtilisateurA().getId());
                    versions.appartenanceModifieeMaintenant(conversation.getUtilisateurB().getId());
                } else {
                    versions.changementGeneralMaintenant();
                }
            }
            case Parcours parcours -> versions.appartenanceModifieeMaintenant(parcours.getParticipant().getId());
            case PeriodeParcours periode -> {
                Parcours parcours = periode.getParcours();
                if (parcours != null && Hibernate.isInitialized(parcours)) {
                    versions.appartenanceModifieeMaintenant(parcours.getParticipant().getId());
                } else {
                    versions.changementGeneralMaintenant();
                }
            }
            case Formation _ -> versions.changementGeneralMaintenant();
            case Offre _ -> {
                if (suppression) {
                    versions.changementGeneralMaintenant();
                }
            }
            default -> {
                // Autres entités : sans effet sur la messagerie.
            }
        }
    }
}
