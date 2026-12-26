package com.odc.backend.controleur;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Comparaison de If-None-Match avec un ETag. */
class EtagsTest {

    @Test
    void reconnaitLETagAvecOuSansGuillemetsEtPrefixeFaible() {
        assertThat(Etags.correspond("\"abc-12\"", "abc-12")).isTrue();
        assertThat(Etags.correspond("abc-12", "abc-12")).isTrue();
        assertThat(Etags.correspond("W/\"abc-12\"", "abc-12")).isTrue();
        assertThat(Etags.correspond("\"x\", \"abc-12\"", "abc-12")).isTrue();
        assertThat(Etags.correspond("*", "abc-12")).isTrue();
    }

    @Test
    void refuseUneAutreValeurOuUnEnTeteAbsent() {
        assertThat(Etags.correspond("\"abc-13\"", "abc-12")).isFalse();
        assertThat(Etags.correspond("\"abc-1\"", "abc-12")).isFalse();
        assertThat(Etags.correspond(null, "abc-12")).isFalse();
        assertThat(Etags.correspond("  ", "abc-12")).isFalse();
    }

    @Test
    void laReponse304PorteLETagSansCorps() {
        var reponse = Etags.pasModifie("abc-12");
        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(reponse.getHeaders().getETag()).isEqualTo("\"abc-12\"");
        assertThat(reponse.getBody()).isNull();
    }
}
