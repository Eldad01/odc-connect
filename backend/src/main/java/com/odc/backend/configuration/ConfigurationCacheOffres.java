package com.odc.backend.configuration;

import java.util.concurrent.TimeUnit;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * Cache de la liste des offres (section 4.1) : 30 secondes au maximum, pour
 * qu'une offre publiée reste visible en moins de 60 secondes.
 */
@Configuration
@EnableCaching
public class ConfigurationCacheOffres {

    public static final String CACHE_OFFRES = "offres";
    public static final long DUREE_CACHE_SECONDES = 30;

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager gestionnaire = new CaffeineCacheManager(CACHE_OFFRES);
        gestionnaire.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(DUREE_CACHE_SECONDES, TimeUnit.SECONDS)
                .maximumSize(500)
                .recordStats());
        return gestionnaire;
    }
}
