package com.odc.backend.service;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.beans.factory.annotation.Qualifier;

/**
 * Marque le service qui envoie vraiment les e-mails (ServiceEmailReel ou
 * ServiceEmailProvisoire). Les autres classes reçoivent ServiceEmailApresValidation,
 * qui le précède et décale l'envoi après la validation en base.
 */
@Target({ ElementType.TYPE, ElementType.PARAMETER, ElementType.FIELD })
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Qualifier
public @interface EnvoiDirect {
}
