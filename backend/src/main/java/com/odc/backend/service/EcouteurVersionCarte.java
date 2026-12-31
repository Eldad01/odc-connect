package com.odc.backend.service;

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
import com.odc.backend.entite.DemandeContact;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Utilisateur;

import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;

/**
 * Augmente la version de la carte ({@link VersionCarte}) quand JPA enregistre un
 * changement qui peut modifier ce qu'un membre voit sur la carte, APRÈS la
 * validation de sa transaction (jamais pour une transaction annulée) :
 * <ul>
 * <li>compte modifié ou supprimé (statut, ville, pays, niveau de précision) ;</li>
 * <li>conversation privée créée (les contacts de la visibilité CONTACTS), demande
 * de contact ;</li>
 * <li>membre de groupe ajouté, retiré ou changé de rôle, groupe supprimé (filtre
 * par groupe) ;</li>
 * <li>parcours ou période changés, formation supprimée (filtre « Ma formation »).</li>
 * </ul>
 * Les changements du partage lui-même sont signalés par ServicePositions : une
 * position renvoyée chaque minute sans que son point arrondi change ne doit pas
 * changer la version. Aucun service des autres modules n'a besoin d'être modifié.
 */
@Component
public class EcouteurVersionCarte implements PostCommitInsertEventListener, PostCommitUpdateEventListener,
        PostCommitDeleteEventListener {

    private final EntityManagerFactory entityManagerFactory;
    private final VersionCarte version;

    public EcouteurVersionCarte(EntityManagerFactory entityManagerFactory, VersionCarte version) {
        this.entityManagerFactory = entityManagerFactory;
        this.version = version;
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
        return concerne(persister.getMappedClass());
    }

    private static boolean concerne(Class<?> classe) {
        return classe == Utilisateur.class || classe == Conversation.class || classe == DemandeContact.class
                || classe == MembreGroupe.class || classe == Groupe.class || classe == Parcours.class
                || classe == PeriodeParcours.class || classe == Formation.class;
    }

    @Override
    public void onPostInsert(PostInsertEvent evenement) {
        changement(evenement.getEntity());
    }

    @Override
    public void onPostUpdate(PostUpdateEvent evenement) {
        changement(evenement.getEntity());
    }

    @Override
    public void onPostDelete(PostDeleteEvent evenement) {
        changement(evenement.getEntity());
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

    private void changement(Object entite) {
        if (entite instanceof Conversation conversation && !conversation.estPrivee()) {
            return; // une conversation de groupe ne change pas les contacts
        }
        if (concerne(org.hibernate.Hibernate.getClass(entite))) {
            version.modifieeMaintenant();
        }
    }
}
