package com.odc.backend;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.test.context.TestPropertySource;

/**
 * Lot 13 : fait tourner une classe de tests avec les fonctions hors du prototype
 * v1 activées (conversations de groupe de la messagerie, e-mails « nouvelle
 * offre » et « rappel d'offre »). Elles sont désactivées par défaut ; ces tests
 * vérifient que l'ancien comportement marche toujours quand on les active. Les
 * classes qui portent cette annotation partagent le même contexte Spring.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@TestPropertySource(properties = { "app.messagerie.groupes-actives=true",
        "app.email.notifications-communaute=true" })
public @interface AncienComportement {
}
