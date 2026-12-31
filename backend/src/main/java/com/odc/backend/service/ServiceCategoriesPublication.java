package com.odc.backend.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.dto.CategoriePublicationReponse;
import com.odc.backend.dto.CategoriePublicationRequete;
import com.odc.backend.entite.CategoriePublication;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/** Catégories des publications (V11) : liste pour tous, gestion par l'administrateur. */
@Service
public class ServiceCategoriesPublication {

    private static final Logger journal = LoggerFactory.getLogger(ServiceCategoriesPublication.class);

    private final CategoriePublicationDepot categorieDepot;
    private final PublicationDepot publicationDepot;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceCategoriesPublication(CategoriePublicationDepot categorieDepot, PublicationDepot publicationDepot,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.categorieDepot = categorieDepot;
        this.publicationDepot = publicationDepot;
    }

    /** Toutes les catégories, dans leur ordre d'affichage. */
    @Transactional(readOnly = true)
    public List<CategoriePublicationReponse> lister() {
        return categorieDepot.findAllByOrderByOrdreAscIdAsc().stream().map(ServiceCategoriesPublication::versReponse)
                .toList();
    }

    @Transactional
    public CategoriePublicationReponse creer(CategoriePublicationRequete requete) {
        String libelle = requete.libelle().trim();
        if (categorieDepot.existsByLibelleIgnoreCase(libelle)) {
            throw new ConflitException("La catégorie « " + libelle + " » existe déjà.");
        }
        int ordre = requete.ordre() != null ? requete.ordre() : categorieDepot.findAllByOrderByOrdreAscIdAsc().stream()
                .mapToInt(CategoriePublication::getOrdre).max().orElse(0) + 1;
        CategoriePublication categorie = categorieDepot.save(new CategoriePublication(libelle, ordre,
                Boolean.TRUE.equals(requete.reserveeAdmin())));
        journal.info("Catégorie de publication créée : id {}", categorie.getId());
        serviceJournal.tracer(ActionAdmin.CATEGORIE_CREEE, TypeCibleJournal.CATEGORIE_PUBLICATION, categorie.getId());
        return versReponse(categorie);
    }

    /** Renommage, ordre et réservation ; un champ absent (ordre, reserveeAdmin) ne change pas. */
    @Transactional
    public CategoriePublicationReponse modifier(Long id, CategoriePublicationRequete requete) {
        CategoriePublication categorie = trouver(id);
        String libelle = requete.libelle().trim();
        if (categorieDepot.existsByLibelleIgnoreCaseAndIdNot(libelle, id)) {
            throw new ConflitException("La catégorie « " + libelle + " » existe déjà.");
        }
        categorie.setLibelle(libelle);
        if (requete.ordre() != null) {
            categorie.setOrdre(requete.ordre());
        }
        if (requete.reserveeAdmin() != null) {
            categorie.setReserveeAdmin(requete.reserveeAdmin());
        }
        serviceJournal.tracer(ActionAdmin.CATEGORIE_MODIFIEE, TypeCibleJournal.CATEGORIE_PUBLICATION, id);
        return versReponse(categorie);
    }

    /** Suppression refusée (409) si des publications utilisent la catégorie. */
    @Transactional
    public void supprimer(Long id) {
        CategoriePublication categorie = trouver(id);
        if (publicationDepot.existsByCategorieId(id)) {
            throw new ConflitException("Impossible de supprimer cette catégorie : des publications l'utilisent.");
        }
        categorieDepot.delete(categorie);
        journal.info("Catégorie de publication supprimée : id {}", id);
        serviceJournal.tracer(ActionAdmin.CATEGORIE_SUPPRIMEE, TypeCibleJournal.CATEGORIE_PUBLICATION, id);
    }

    private CategoriePublication trouver(Long id) {
        return categorieDepot.findById(id)
                .orElseThrow(() -> new RessourceIntrouvableException("Catégorie introuvable."));
    }

    private static CategoriePublicationReponse versReponse(CategoriePublication categorie) {
        return new CategoriePublicationReponse(categorie.getId(), categorie.getLibelle(), categorie.getOrdre(),
                categorie.isReserveeAdmin());
    }
}
