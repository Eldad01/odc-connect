package com.odc.backend.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.dto.LigneParticipantRefusee;
import com.odc.backend.dto.LigneParticipantValide;
import com.odc.backend.dto.ResultatLectureParticipants;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.exception.RequeteInvalideException;

/**
 * Lecture et contrôle d'un fichier d'importation de participants (US 01, tâche 2).
 * Accepte un CSV UTF-8 (séparateur ; ou ,) ou un XLSX, de 5 Mo au maximum dans les deux cas
 * (le XLSX est lu entièrement en mémoire : la limite protège le serveur), avec une ligne d'en-tête
 * nom;prenom;email;formation;statut. Aucune donnée n'est enregistrée en base :
 * la classe renvoie les lignes valides et le rapport des lignes refusées.
 */
@Component
public class LecteurFichierParticipants {

    static final long TAILLE_MAX_OCTETS = 5L * 1024 * 1024;
    private static final List<String> ENTETES_ATTENDUES =
            List.of("nom", "prenom", "email", "formation", "statut");
    private static final String MESSAGE_ENTETE =
            "L'en-tête du fichier doit être : nom;prenom;email;formation;statut.";
    private static final Pattern EMAIL_VALIDE = Pattern.compile(
            "^[A-Za-z0-9._%+-]+@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+[A-Za-z]{2,}$");

    private final FormationDepot formationDepot;

    public LecteurFichierParticipants(FormationDepot formationDepot) {
        this.formationDepot = formationDepot;
    }

    /**
     * Lit et contrôle le fichier. Lève une RequeteInvalideException (400) si le
     * fichier est vide, trop gros, d'un autre format ou si l'en-tête est faux.
     */
    public ResultatLectureParticipants lire(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw new RequeteInvalideException("Le fichier est vide.");
        }
        if (fichier.getSize() > TAILLE_MAX_OCTETS) {
            throw new RequeteInvalideException("Le fichier ne doit pas dépasser 5 Mo.");
        }

        String nomFichier = fichier.getOriginalFilename();
        String nomMinuscule = nomFichier == null ? "" : nomFichier.toLowerCase(Locale.ROOT);
        List<LigneBrute> lignes;
        if (nomMinuscule.endsWith(".csv")) {
            lignes = lireCsv(fichier);
        } else if (nomMinuscule.endsWith(".xlsx")) {
            lignes = lireXlsx(fichier);
        } else {
            throw new RequeteInvalideException("Le fichier doit être au format CSV ou XLSX.");
        }

        return controler(lignes);
    }

    private List<LigneBrute> lireCsv(MultipartFile fichier) {
        String contenu;
        try {
            contenu = new String(fichier.getBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RequeteInvalideException("Le fichier CSV est illisible.");
        }
        if (contenu.isBlank()) {
            throw new RequeteInvalideException("Le fichier est vide.");
        }

        String premiereLigne = contenu.lines().findFirst().orElse("");
        char separateur = choisirSeparateur(premiereLigne);
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(separateur)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .get();

        try (CSVParser lecteur = CSVParser.parse(new StringReader(contenu), format)) {
            verifierEntete(lecteur.getHeaderNames());
            List<LigneBrute> lignes = new ArrayList<>();
            for (CSVRecord enregistrement : lecteur) {
                List<String> cellules = new ArrayList<>();
                for (int i = 0; i < enregistrement.size(); i++) {
                    cellules.add(enregistrement.get(i));
                }
                lignes.add(new LigneBrute((int) enregistrement.getRecordNumber() + 1, cellules));
            }
            return lignes;
        } catch (RequeteInvalideException e) {
            throw e;
        } catch (IOException | UncheckedIOException | IllegalArgumentException e) {
            throw new RequeteInvalideException("Le fichier CSV est illisible.");
        }
    }

    private List<LigneBrute> lireXlsx(MultipartFile fichier) {
        try (InputStream flux = fichier.getInputStream(); Workbook classeur = WorkbookFactory.create(flux)) {
            if (classeur.getNumberOfSheets() == 0) {
                throw new RequeteInvalideException("Le fichier est vide.");
            }
            Sheet feuille = classeur.getSheetAt(0);
            DataFormatter formateur = new DataFormatter(Locale.ROOT);
            FormulaEvaluator evaluateur = classeur.getCreationHelper().createFormulaEvaluator();

            Row ligneEntete = feuille.getRow(0);
            List<String> entetes = ligneEntete == null ? List.of() : lireCellules(ligneEntete, formateur, evaluateur);
            if (entetes.stream().allMatch(String::isBlank)) {
                throw new RequeteInvalideException("Le fichier est vide.");
            }
            verifierEntete(entetes);

            List<LigneBrute> lignes = new ArrayList<>();
            for (int i = 1; i <= feuille.getLastRowNum(); i++) {
                Row ligne = feuille.getRow(i);
                if (ligne == null) {
                    continue;
                }
                List<String> cellules = lireCellules(ligne, formateur, evaluateur);
                if (cellules.stream().allMatch(String::isBlank)) {
                    continue;
                }
                lignes.add(new LigneBrute(i + 1, cellules));
            }
            return lignes;
        } catch (RequeteInvalideException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new RequeteInvalideException("Le fichier XLSX est illisible ou corrompu.");
        }
    }

    private List<String> lireCellules(Row ligne, DataFormatter formateur, FormulaEvaluator evaluateur) {
        List<String> cellules = new ArrayList<>();
        int dernier = Math.max(ligne.getLastCellNum(), 0);
        for (int i = 0; i < dernier; i++) {
            Cell cellule = ligne.getCell(i, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            cellules.add(cellule == null ? "" : formateur.formatCellValue(cellule, evaluateur));
        }
        while (!cellules.isEmpty() && cellules.getLast().isBlank()) {
            cellules.removeLast();
        }
        return cellules;
    }

    private char choisirSeparateur(String premiereLigne) {
        long pointsVirgules = premiereLigne.chars().filter(c -> c == ';').count();
        long virgules = premiereLigne.chars().filter(c -> c == ',').count();
        return pointsVirgules >= virgules ? ';' : ',';
    }

    private void verifierEntete(List<String> entetes) {
        List<String> normalisees = entetes.stream()
                .map(LecteurFichierParticipants::nettoyer)
                .map(valeur -> valeur.toLowerCase(Locale.ROOT))
                .toList();
        if (!normalisees.equals(ENTETES_ATTENDUES)) {
            throw new RequeteInvalideException(MESSAGE_ENTETE);
        }
    }

    private ResultatLectureParticipants controler(List<LigneBrute> lignesBrutes) {
        if (lignesBrutes.isEmpty()) {
            return new ResultatLectureParticipants(List.of(), List.of());
        }
        // Une seule requête pour connaître toutes les formations (pas de requête dans une boucle).
        Set<String> formations = formationDepot.findAllByOrderByIntituleAsc().stream()
                .map(Formation::getIntitule)
                .collect(Collectors.toSet());

        List<LigneParticipantValide> valides = new ArrayList<>();
        List<LigneParticipantRefusee> refusees = new ArrayList<>();
        Map<String, Integer> premieresOccurrences = new HashMap<>();

        for (LigneBrute ligne : lignesBrutes) {
            List<String> motifs = new ArrayList<>();
            List<String> cellules = ligne.cellules();

            boolean tropDeColonnes = cellules.size() > 5 && cellules.subList(5, cellules.size()).stream()
                    .anyMatch(cellule -> !nettoyer(cellule).isEmpty());
            if (tropDeColonnes) {
                motifs.add("La ligne contient trop de colonnes.");
            }

            String nom = valeur(cellules, 0);
            String prenom = valeur(cellules, 1);
            String email = valeur(cellules, 2);
            String formation = valeur(cellules, 3);
            String statutTexte = valeur(cellules, 4);

            List<String> champsVides = new ArrayList<>();
            if (nom.isEmpty()) {
                champsVides.add("nom");
            }
            if (prenom.isEmpty()) {
                champsVides.add("prenom");
            }
            if (email.isEmpty()) {
                champsVides.add("email");
            }
            if (formation.isEmpty()) {
                champsVides.add("formation");
            }
            if (statutTexte.isEmpty()) {
                champsVides.add("statut");
            }
            if (!champsVides.isEmpty()) {
                motifs.add("Champs vides : " + String.join(", ", champsVides) + ".");
            }

            String emailNettoye = email.toLowerCase(Locale.ROOT);
            if (!email.isEmpty() && (email.length() > 255 || !EMAIL_VALIDE.matcher(email).matches())) {
                motifs.add("Adresse e-mail invalide.");
            }
            if (!email.isEmpty()) {
                Integer premiereLigne = premieresOccurrences.putIfAbsent(emailNettoye, ligne.numeroLigne());
                if (premiereLigne != null) {
                    motifs.add("Doublon dans le fichier : l'e-mail figure déjà à la ligne " + premiereLigne + ".");
                }
            }
            if (!formation.isEmpty() && !formations.contains(formation)) {
                motifs.add("Formation inconnue : " + formation + ".");
            }

            StatutParcours statut = null;
            if (!statutTexte.isEmpty()) {
                try {
                    statut = StatutParcours.valueOf(statutTexte.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    motifs.add("Statut inconnu : " + statutTexte
                            + " (attendu EN_COURS, TERMINEE ou ABANDONNEE).");
                }
            }

            if (motifs.isEmpty()) {
                valides.add(new LigneParticipantValide(ligne.numeroLigne(), nom, prenom, emailNettoye, formation, statut));
            } else {
                refusees.add(new LigneParticipantRefusee(ligne.numeroLigne(), String.join(" ", motifs)));
            }
        }

        return new ResultatLectureParticipants(valides, refusees);
    }

    private static String valeur(List<String> cellules, int index) {
        return index < cellules.size() ? nettoyer(cellules.get(index)) : "";
    }

    private static String nettoyer(String valeur) {
        if (valeur == null) {
            return "";
        }
        String resultat = valeur;
        while (!resultat.isEmpty() && resultat.charAt(0) == '\uFEFF') {
            resultat = resultat.substring(1);
        }
        return resultat.trim();
    }

    private record LigneBrute(int numeroLigne, List<String> cellules) {
    }
}
