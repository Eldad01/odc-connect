package com.odc.backend.securite;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Adresse IP du visiteur. L'en-tête X-Real-IP (posé par notre nginx avec
 * $remote_addr) n'est lu que si la requête vient d'un proxy de confiance (le
 * réseau Docker de nginx) ; sinon c'est l'adresse de connexion. La première
 * valeur de X-Forwarded-For, que le visiteur peut inventer, n'est jamais utilisée.
 */
public class AdresseClient {

    private final List<Plage> proxysDeConfiance = new ArrayList<>();

    public AdresseClient(@Value("${app.securite.proxys-de-confiance:172.16.0.0/12}") String plages) {
        for (String plage : plages.split(",")) {
            if (!plage.isBlank()) {
                proxysDeConfiance.add(Plage.lire(plage.trim()));
            }
        }
    }

    public String de(HttpServletRequest requete) {
        String connexion = requete.getRemoteAddr();
        String realIp = requete.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank() && estDeConfiance(connexion)) {
            return realIp.trim();
        }
        return connexion;
    }

    boolean estDeConfiance(String adresse) {
        try {
            byte[] octets = InetAddress.getByName(adresse).getAddress();
            return proxysDeConfiance.stream().anyMatch(plage -> plage.contient(octets));
        } catch (UnknownHostException | IllegalArgumentException e) {
            return false;
        }
    }

    /** Une plage d'adresses en notation CIDR (ex. 172.16.0.0/12). */
    private record Plage(byte[] reseau, int bits) {

        static Plage lire(String cidr) {
            String[] parties = cidr.split("/");
            try {
                byte[] reseau = InetAddress.getByName(parties[0]).getAddress();
                int bits = parties.length > 1 ? Integer.parseInt(parties[1]) : reseau.length * 8;
                return new Plage(reseau, bits);
            } catch (UnknownHostException | NumberFormatException e) {
                throw new IllegalArgumentException("Plage d'adresses invalide : " + cidr, e);
            }
        }

        boolean contient(byte[] adresse) {
            if (adresse.length != reseau.length) {
                return false;
            }
            int restants = bits;
            for (int i = 0; i < reseau.length && restants > 0; i++) {
                int masque = restants >= 8 ? 0xFF : (0xFF << (8 - restants)) & 0xFF;
                if ((adresse[i] & masque) != (reseau[i] & masque)) {
                    return false;
                }
                restants -= 8;
            }
            return true;
        }
    }
}
