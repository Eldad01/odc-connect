package com.odc.backend.depot;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.CategoriePublication;

/** Accès aux catégories des publications (V11). */
public interface CategoriePublicationDepot extends JpaRepository<CategoriePublication, Long> {

    List<CategoriePublication> findAllByOrderByOrdreAscIdAsc();

    boolean existsByLibelleIgnoreCase(String libelle);

    boolean existsByLibelleIgnoreCaseAndIdNot(String libelle, Long id);
}
