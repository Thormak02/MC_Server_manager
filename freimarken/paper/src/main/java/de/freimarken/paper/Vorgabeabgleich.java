package de.freimarken.paper;

import de.freimarken.kern.Angelwerte;
import de.freimarken.kern.Aufgabenwerte;
import de.freimarken.kern.Erzwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Lotteriewerte;
import de.freimarken.kern.Muenzwerte;
import de.freimarken.kern.Punktwerte;
import de.freimarken.kern.Rangwerte;
import de.freimarken.kern.Verdienstwerte;
import de.freimarken.kern.Werkzeugwerte;
import de.freimarken.kern.Wettbewerbswerte;
import de.freimarken.kern.Wolkenwerte;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Welche Schluessel der ausgelieferten Vorgabe in der config.yml des Betreibers fehlen
 * [09.12.2026, F7] - EINE Hinweiszeile beim Start und beim Neuladen. Nur ein Hinweis: Es
 * gilt still die Vorgabe, geschrieben wird nichts (eine vorhandene Datei schreibt
 * saveDefaultConfig nie um).
 *
 * <p>Gezaehlt werden Blatt-Schluessel der Vorgabe, gefragt mit {@code isSet} - das sieht
 * die Vorgabe nicht, {@code contains} saehe sie und faende nie etwas. Nicht gezaehlt wird:
 * <ul>
 *   <li>was ein Leser Blatt fuer Blatt selbst meldet (Kosmetikposten, der ganze Stall),</li>
 *   <li>ein ganzer Abschnitt, dessen Fehlen sein Leser selbst meldet [F8] - sonst stuende
 *       derselbe Abschnitt zweimal im Bericht,</li>
 *   <li>die Bauseite, die der Installer schreibt (Welt, Rolle, Tafel, Theke ...),</li>
 *   <li>ein ganzer benannter Eintrag (Rang, Figur, Laden, Haus ...), der fehlt - den hat
 *       der Betreiber bewusst gestrichen. Fehlt ein Blatt in einem VORHANDENEN Eintrag,
 *       zaehlt es.</li>
 * </ul>
 * Fehlt ein Abschnitt ohne eigenen Hinweis ganz, steht er EINMAL als {@code abschnitt.*}
 * da, nicht jedes Blatt einzeln [F8].
 */
final class Vorgabeabgleich {

    /** Hoechstens so viele Namen in der Zeile, der Rest als Zahl. */
    static final int HOECHSTENS = 10;

    /** Blatt fuer Blatt selbst gemeldet: Kosmetikliste.fehlende, die Zeilen der Stallliste. */
    static final List<String> JE_BLATT = List.of(
            Kosmetikwerte.PFAD_POSTEN,
            Stallliste.PFAD);

    /**
     * Pfade, deren Leser es selbst melden, wenn der GANZE Abschnitt (oder die Liste) in der
     * Datei fehlt (fehltText oder "fehlt in der config.yml", gefragt mit
     * {@code contains(pfad, true)}). Fehlt einer ganz, zaehlt der Abgleich ihn gar nicht;
     * fehlt nur ein Blatt in einem vorhandenen Abschnitt, schon.
     * Kosmetikposten und Stall melden auch ganz fehlend selbst, stehen aber unter JE_BLATT.
     * Ein {@code *} steht fuer genau einen Namen [F10].
     */
    static final List<String> EIGENER_HINWEIS = List.of(
            "angeln", Angelwerte.PFAD_FAENGE,
            Auftragsliste.PFAD,
            Bankfachliste.PFAD,
            Bundesprojektliste.PFAD, Bundesprojektliste.PFAD_KNOEPFE,
            Bundesprojektliste.PFAD_MEILENSTEINE, Bundesprojektliste.PFAD_TITEL,
            Fundliste.PFAD,
            Gedenkliste.PFAD,
            Hausliste.PFAD,
            Jagdliste.PFAD,
            "lotterie", Lotteriewerte.PFAD_GEWINNE,
            Mitgliedschaftsliste.PFAD, Mitgliedschaftsliste.PFAD_STUFEN,
            Muenzwerte.PFAD_KATALOG,
            Rangwerte.PFAD_LEITER,
            Rennliste.PFAD, Rennliste.PFAD_FLUG, Rennliste.PFAD_PFERD, Rennliste.PFAD_PLAN,
            Schmiedeliste.PFAD, Schmiedeliste.PFAD_GRAVUR, Schmiedeliste.PFAD_VERZIERUNG,
            Schmiedeliste.PFAD_AUFSCHLAEGE,
            Verdienstwerte.PFAD_INSELBONUS,
            Wappenliste.PFAD,
            Werkzeugwerte.PFAD,
            "wettbewerb", Wettbewerbswerte.PFAD_VERTEILUNG, Wettbewerbswerte.PFAD_PUNKTE,
            Aufgabenwerte.PFAD_LISTE, Erzwerte.PFAD_TABELLE, Punktwerte.PFAD_TABELLE,
            Wolkenwerte.PFAD_BIOME, Wolkenwerte.PFAD_STARTTRUHE,
            // [F10, gemessen in BahnF10Test; * = genau ein Name]
            "fundstuecke.alle", "jagd.belohnung.*", "rennen.belohnung.*.*",
            "muenzhaus.kosmetik", "verdienst.minderung.stundenmenge",
            "freistaedte.ausbau.stufen", "freistaedte.ausbau.schmuck-ab-stufe",
            "bericht.warenkorb", "weltregeln.welten", "blockbuch.welten",
            "spezialwerkzeuge.wuenschelrute");

    /**
     * Blaetter, die ihr Leser EINZELN selbst meldet ("steht nicht in deiner config.yml" oder
     * in seiner Sammelzeile "N von M Zeilen ... fehlen") [09.12.2026, F10] - der Abgleich
     * zaehlt sie nie, sonst stuende derselbe Schluessel zweimal im Bericht. Ein Eintrag ist
     * ein Blatt oder ein Abschnitt, dessen Blaetter ALLE so gemeldet werden; ein {@code *}
     * steht fuer genau einen Namen. Gemessen, nicht vermutet: BahnF10Test entfernt jedes
     * Blatt der Jar-config einzeln, laesst alle Leser laufen und haelt die Liste in beiden
     * Richtungen (kein Doppel uebrig, kein Eintrag ohne meldenden Leser). Kommentar = Leser.
     */
    static final List<String> BLATT_GEMELDET = List.of(
            // Angelliste
            "angeln.an",
            // Auftragsliste [A10] - die zwei Geldwerte liest Wirtschaftsliste.betrag still
            "auftraege.abnahme-tage", "auftraege.an", "auftraege.gebuehr-prozent",
            "auftraege.hoechstens-offen-je-spieler",
            "auftraege.laufzeit-tage",
            // Bankfachliste
            "bankfach.an", "bankfach.groessen.*.reihen", "bankfach.hoechstens-je-spieler",
            "bankfach.mindestlaufzeit-tage", "bankfach.raeumung-nach-wochen",
            // Berichtsliste
            "bericht.mindestens-konten",
            // Berufsstufenliste
            "berufsstufen.an", "berufsstufen.stufen.*.lohn-prozent",
            "berufsstufen.werte.*.abklingzeit", "berufsstufen.werte.*.dauer",
            "berufsstufen.werte.*.hoechstens", "berufsstufen.werte.*.je-tick",
            "berufsstufen.werte.*.ketten-lohn-prozent", "berufsstufen.werte.*.radius",
            "berufsstufen.werte.*.reichweite", "berufsstufen.werte.*.stufen",
            "berufsstufen.werte.ganzer-stamm.mindest-blaetter",
            "berufsstufen.werte.geruest.lebenszeit",
            "berufsstufen.werte.geruest.rueckgabe-beim-abbau",
            "berufsstufen.werte.geruest.sanfter-fall", "berufsstufen.werte.geruest.stapel",
            "berufsstufen.werte.glueckskoeder", "berufsstufen.werte.*.eile",
            "berufsstufen.werte.grubenlicht.nachtsicht",
            "berufsstufen.werte.lockruf.tempo-prozent", "berufsstufen.werte.*.chance-prozent",
            "berufsstufen.werte.saubere-beute.erfahrung-prozent",
            "berufsstufen.werte.schnellbiss", "berufsstufen.werte.tiefseefang.im-wettbewerb",
            // Blockbuchliste
            "blockbuch.aufbewahrung-tage", "blockbuch.benutzbare-bloecke",
            "blockbuch.je-aufraeumen", "blockbuch.reichweite", "blockbuch.rueckweg",
            "blockbuch.taten", "blockbuch.zeilen-je-abfrage",
            // Bonusliste
            "tagesbonus",
            // Bundesprojektliste
            "bundesprojekte.an", "bundesprojekte.hoechstens-offen", "bundesprojekte.tafel",
            "bundesprojekte.welt",
            // Freistadtliste
            "freistaedte.auflage", "freistaedte.buergerrechte",
            "freistaedte.erstattung-prozent", "freistaedte.gruendungspreis",
            "freistaedte.hoechstzahl", "freistaedte.hoechstzellen", "freistaedte.ladengebuehr",
            "freistaedte.verfall", "freistaedte.verkaufsgebuehr-prozent", "freistaedte.welt",
            // Fundliste
            "fundstuecke.welt",
            // Gedenkliste [D11]
            "gedenken.an", "gedenken.erstatten-bei-ablehnung",
            "gedenken.erstatten-bei-entfernung",
            // Handelsliste
            "spielerhandel",
            // Hausliste
            "hausmiete.an", "hausmiete.ausfaelle-bis-raeumung", "hausmiete.hoechstens-gaeste",
            "hausmiete.hoechstens-je-spieler", "hausmiete.innenausbau",
            "hausmiete.kaution-wochen", "hausmiete.namensschild-laenge",
            "hausmiete.rueckbau-je-tick",
            // Inselliste
            "inseln",
            // Jagdliste
            "jagd.an", "jagd.stationen-je-woche", "jagd.tafel", "jagd.tipp-nach-minuten",
            "jagd.umland-mindestens", "jagd.welt", "jagd.zeitlimit-minuten",
            // Kalenderliste
            "kalender",
            // Kosmetikliste
            "muenzhaus.kosmetik.*.welten", "muenzhaus.kosmetik.reitspur.reittiere",
            // Ladenliste
            "laeden.welt",
            // Lotterieliste
            "lotterie.an",
            // Marktliste
            "bundesmarkt",
            // Messliste
            "messstelle",
            // Mietliste
            "laeden.ausfaelle-bis-raeumung", "laeden.kaution", "laeden.lizenz",
            "laeden.mietdauer-tage", "laeden.miete-je-tag",
            // Muenzliste
            "muenzhaus.an",
            // Ratsherrliste [E13]
            "ratsherr",
            // Reisekostenliste
            "heimat", "reisekosten",
            // Rennliste
            "rennen.bootsrennen.tage", "rennen.bootsrennen.verteilung-prozent",
            "rennen.pferd.eigen-bonus-hoechstens", "rennen.pferd.eigen-bonus-je-stufe",
            "rennen.welt",
            // Schmiedeliste
            "schmied.an", "schmied.gravur.hoechstlaenge", "schmied.radius", "schmied.welt",
            // Shopliste
            "handel",
            // Truhenliste
            "freie-truhe.entnahme-je-tag", "freie-truhe.verbotene-gegenstaende",
            "freie-truhe.truhen",
            // Umbenennliste
            "umbenennen",
            // Verdienstliste
            "verdienst.minderung.boden-prozent", "verdienst.minderung.faktor-prozent",
            "verdienst.minderung.stufe", "verdienst.minderung.voll-bis", "verdienst.saatgut",
            "verdienst.spawngruende", "verdienst.tagesdeckel",
            // Wappenliste
            "wappen",
            // Wechselliste
            "wechsel",
            // Weltregelliste
            "weltregeln.regeln",
            // Werbeliste
            "werbung",
            // Werkzeugliste
            "spezialwerkzeuge.an", "spezialwerkzeuge.arten.*.abnutzung-je-nutzung",
            "spezialwerkzeuge.arten.*.haltbarkeit", "spezialwerkzeuge.laterne",
            "spezialwerkzeuge.sammelbeutel", "spezialwerkzeuge.vermesserstab",
            "spezialwerkzeuge.wuenschelrute.hoechstens-bloecke",
            "spezialwerkzeuge.wuenschelrute.pause", "spezialwerkzeuge.wuenschelrute.radius",
            // Wettbewerbsliste
            "wettbewerb.an", "wettbewerb.beginn", "wettbewerb.tage",
            // Wirtschaftsliste
            "berufe.hoechstens-grundberufe", "berufe.hoechstens-spezialisierungen",
            "berufe.sperrfrist-stunden", "berufe.wechselgebuehr", "hinweise", "kasse",
            "parzellen", "wirtschaft.parzelle", "zeit",
            // Wolkenliste
            "wolken.*.an", "wolken.biomwechsel", "wolken.erze.grund-prozent",
            "wolken.erze.hoechst-prozent", "wolken.erze.je-stufe-prozent", "wolken.erze.marken",
            "wolken.hoechstzahl", "wolken.preis", "wolken.punkte.abklingzeit-sekunden",
            "wolken.punkte.chunks-je-takt", "wolken.welt");

    /** Die Bauseite, wie sie der Manager unter bauseite und gesperrt (bauort) fuehrt. */
    static final List<String> BAUSEITE = List.of(
            "werbung.aushang.welt", "werbung.aushang.ort",
            "bundesprojekte.aushang", "bundesprojekte.spendenstock",
            "jagd.aushang", "jagd.startknopf",
            "schmied.theke", "schmied.tafel",
            "bankfach.schalter",
            "berufsstufen.meisterbuch", "berufsstufen.aushang",
            "wappen.welt", "wappen.rolle", "wappen.tafel",
            "hausmiete.welt", "hausmiete.haeuser",
            "stall.welt", "stall.theke", "stall.tafel", "stall.boxen", "stall.auslauf",
            "bankfach.welt", "bankfach.tafel",
            "auftraege.welt", "auftraege.brett", "auftraege.tafel",
            "mitgliedschaft.stiftertafel",
            "gedenken.welt", "gedenken.tafeln", "gedenken.sockel");

    /** Abschnitte aus benannten Eintraegen - fehlt ein ganzer Eintrag, zaehlt er nicht. */
    static final List<String> SAMMLUNGEN = List.of(
            "raenge.leiter", "bauten.haeuser", "bauten.torhaeuser", "fundstuecke.stufen",
            "muenzhaus.katalog", "berufe.liste", "verdienst.loehne", "freistaedte.ausbau.stufen",
            "lotterie.gewinne", "wolken.erze.tabelle", "wolken.aufgaben.liste",
            "laeden.einheiten", "schmied.verzierung.muster", "spezialwerkzeuge.arten",
            "bankfach.groessen", "berufsstufen.faehigkeiten", "berufsstufen.werte", "welten",
            "berufsstufen.stufen",
            "team.rollen", "hausmiete.stufen", "figuren");

    private Vorgabeabgleich() {
    }

    /**
     * Die Hinweiszeile, oder leer, wenn nichts fehlt. {@code datei} traegt die Vorgabe als
     * {@code getDefaults()} (so liest das Plugin seine config.yml); ohne Vorgabe: leer.
     * NIE die laufende Konfiguration: Ihre Leser legen beim Lesen Abschnitte an, und der
     * Abgleich zaehlte danach anders (gemessen F11: 100 statt 19 Zeilen) - die Datei frisch
     * laden; BahnF11Test C haelt die Aufrufer.
     */
    static Optional<String> zeile(Configuration datei) {
        List<String> fehlen = fehlende(datei);
        if (fehlen.isEmpty()) {
            return Optional.empty();
        }
        int gezeigt = Math.min(HOECHSTENS, fehlen.size());
        StringBuilder s = new StringBuilder("Die Vorgabe kennt ").append(fehlen.size())
                .append(fehlen.size() == 1 ? " Schluessel, der" : " Schluessel, die")
                .append(" in deiner config.yml ").append(fehlen.size() == 1 ? "fehlt" : "fehlen")
                .append(" (es gilt die Vorgabe): ")
                .append(String.join(", ", fehlen.subList(0, gezeigt)));
        if (fehlen.size() > gezeigt) {
            s.append(" (+").append(fehlen.size() - gezeigt).append(" weitere)");
        }
        return Optional.of(s.toString());
    }

    /**
     * Die fehlenden Blatt-Schluessel in der Reihenfolge der Vorgabe; ein ganz fehlender
     * Abschnitt einmal als {@code abschnitt.*} (der kuerzeste fehlende Vorfahr).
     */
    static List<String> fehlende(Configuration datei) {
        Configuration vorgabe = datei.getDefaults();
        Set<String> fehlen = new LinkedHashSet<>();
        Map<String, Boolean> gemerkt = new HashMap<>();
        if (vorgabe == null) {
            return new ArrayList<>(fehlen);
        }
        for (String pfad : vorgabe.getKeys(true)) {
            if (vorgabe.isConfigurationSection(pfad) || unterEinem(pfad, JE_BLATT)
                    || unterEinem(pfad, BAUSEITE) || unterMuster(pfad, BLATT_GEMELDET)
                    || eintragGestrichen(datei, pfad) || hinweisSchonDa(datei, pfad)) {
                continue;
            }
            if (fehlt(datei, pfad)) {
                fehlen.add(ganzFehlend(datei, pfad, gemerkt));
            }
        }
        return new ArrayList<>(fehlen);
    }

    /**
     * Ob sein Leser den Pfad schon meldet: er IST ein EIGENER_HINWEIS-Pfad (gefragt wird nur,
     * wenn er fehlt) oder liegt unter einem, der in der Datei ganz fehlt.
     */
    private static boolean hinweisSchonDa(Configuration datei, String pfad) {
        for (String abschnitt : EIGENER_HINWEIS) {
            int n = teile(abschnitt);
            if (!passt(abschnitt, pfad)) {
                continue;
            }
            if (teile(pfad) == n || eigener(datei, vorne(pfad, n)) == null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Der kuerzeste Vorfahr, der in der Datei fehlt, als {@code vorfahr.*}; sonst der Pfad.
     * Ein Vorfahr, unter dem ein Leser selbst etwas meldet, wird nicht zusammengefasst
     * [F10] - sein {@code .*} nennte den gemeldeten Schluessel ein zweites Mal.
     */
    private static String ganzFehlend(Configuration datei, String pfad,
            Map<String, Boolean> gemerkt) {
        int punkt = pfad.indexOf('.');
        while (punkt >= 0) {
            String vorfahr = pfad.substring(0, punkt);
            if (eigener(datei, vorfahr) == null
                    && !meldetDarunter(datei.getDefaults(), vorfahr, gemerkt)) {
                return vorfahr + ".*";
            }
            punkt = pfad.indexOf('.', punkt + 1);
        }
        return pfad;
    }

    /**
     * Ob der Pfad in der Datei selbst fehlt - {@code isSet} sieht die Vorgabe nicht. Ein Lesen
     * durch einen fehlenden Abschnitt legt in dieser Bukkit-Fassung nichts an (gemessen
     * 09.12.2026; BahnF7Test legtNichtsAn haelt es).
     */
    private static boolean fehlt(Configuration datei, String pfad) {
        return !datei.isSet(pfad);
    }

    /** Ob der Pfad unter einem benannten Eintrag liegt, den die Datei nicht hat. */
    private static boolean eintragGestrichen(Configuration datei, String pfad) {
        for (String sammlung : SAMMLUNGEN) {
            if (!pfad.startsWith(sammlung + ".")) {
                continue;
            }
            String rest = pfad.substring(sammlung.length() + 1);
            int punkt = rest.indexOf('.');
            String eintrag = sammlung + "." + (punkt < 0 ? rest : rest.substring(0, punkt));
            if (punkt >= 0 && eigener(datei, eintrag) == null) {
                return true;
            }
        }
        return false;
    }

    /** Der Abschnitt so, wie die Datei ihn hat - Schritt fuer Schritt, ohne die Vorgabe. */
    private static ConfigurationSection eigener(ConfigurationSection wurzel, String pfad) {
        ConfigurationSection hier = wurzel;
        for (String teil : pfad.split("\\.")) {
            Object wert = hier.get(teil, null);
            if (!(wert instanceof ConfigurationSection naechster)) {
                return null;
            }
            hier = naechster;
        }
        return hier;
    }

    /** Ob unter {@code abschnitt} der Vorgabe ein Schluessel liegt, den ein Leser selbst meldet. */
    private static boolean meldetDarunter(Configuration vorgabe, String abschnitt,
            Map<String, Boolean> gemerkt) {
        return gemerkt.computeIfAbsent(abschnitt, a -> meldetDarunter(vorgabe, a));
    }

    private static boolean meldetDarunter(Configuration vorgabe, String abschnitt) {
        ConfigurationSection block = vorgabe.getConfigurationSection(abschnitt);
        if (block == null) {
            return false;
        }
        for (String rest : block.getKeys(true)) {
            String pfad = abschnitt + "." + rest;
            if (unterMuster(pfad, BLATT_GEMELDET) || unterEinem(pfad, JE_BLATT)) {
                return true;
            }
            for (String eigen : EIGENER_HINWEIS) {
                if (passt(eigen, pfad) && teile(pfad) == teile(eigen)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Ob {@code pfad} unter einem der Muster liegt (oder eines ist); {@code *} = ein Name. */
    static boolean unterMuster(String pfad, List<String> muster) {
        for (String m : muster) {
            if (passt(m, pfad)) {
                return true;
            }
        }
        return false;
    }

    /** Ob die ersten Teile von {@code pfad} zum Muster passen ({@code *} = genau ein Name). */
    static boolean passt(String muster, String pfad) {
        String[] m = muster.split("\\.");
        String[] p = pfad.split("\\.");
        if (p.length < m.length) {
            return false;
        }
        for (int i = 0; i < m.length; i++) {
            if (!m[i].equals("*") && !m[i].equals(p[i])) {
                return false;
            }
        }
        return true;
    }

    /** Wie viele Namen der Pfad hat ({@code a.b.c} = 3). */
    private static int teile(String pfad) {
        return pfad.length() - pfad.replace(".", "").length() + 1;
    }

    /** Die ersten {@code teile} Teile von {@code pfad}. */
    private static String vorne(String pfad, int teile) {
        String[] p = pfad.split("\\.");
        return String.join(".", java.util.Arrays.copyOf(p, teile));
    }

    private static boolean unterEinem(String pfad, List<String> anfaenge) {
        for (String anfang : anfaenge) {
            if (pfad.equals(anfang) || pfad.startsWith(anfang + ".")) {
                return true;
            }
        }
        return false;
    }
}
