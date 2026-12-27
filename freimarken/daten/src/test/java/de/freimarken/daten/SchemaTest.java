package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Zusagen ueber das Schema, die der QUELLTEXT hergibt - nicht das Verhalten.
 *
 * <p>Dieselbe Bauart wie {@code GrenzeTest} im Spielmodul und aus demselben Grund: Ein
 * Schemaschritt hat ZWEI Pflichtstellen, und die zweite wird vergessen. Die erste ist die
 * Tabelle in {@code SCHRITTE}; sie faellt sofort auf, denn ohne sie scheitert jede
 * Abfrage. Die zweite ist eine {@code DELETE}-Zeile in {@link Datenbank#leereAlles()},
 * und ihr Fehlen faellt NICHT auf: Jede Probe laeuft, nur wandern Zeilen von einer Probe
 * in die naechste. Das Ergebnis ist ein Fehlschlag, der von der REIHENFOLGE der Proben
 * abhaengt - die unangenehmste Sorte, weil sie einzeln gruen sind.
 *
 * <p>Geprueft wird am Quelltext und nicht an der laufenden Datenbank: Diese Probe soll
 * auch ohne Zugangsdaten etwas sagen. Die Fassung mit Datenbank gaebe dieselbe Antwort
 * erst, nachdem jemand sie mit Zeilen gefuellt hat, und dann waere sie selbst die Probe,
 * die aufraeumen muss.
 */
@DisplayName("Schema")
class SchemaTest {

    private static final String UNTERPFAD = "src/main/java/de/freimarken/daten";

    /**
     * Die Tabelle, die mit Absicht NICHT geleert wird.
     *
     * <p>{@code schema_stand} haelt, welche Schritte erledigt sind. Wer sie leert, laesst
     * {@code migriere()} beim naechsten Lauf jeden Schritt erneut versuchen - und die
     * ersten drei tragen kein {@code IF NOT EXISTS}, also waere die Folge ein harter
     * Fehler mitten in einer Probenreihe.
     */
    private static final Set<String> NICHT_LEEREN = Set.of("schema_stand");

    /**
     * Je Schemaschritt eine Pruefsumme - MASCHINELL aus einem absichtlich roten Lauf
     * und nicht abgeschrieben.
     *
     * <p>Angehaengt wird unten, nie dazwischen, genau wie bei den Schritten selbst.
     * Warum es diese Liste gibt, steht in {@link #schritteSindUnveraenderlich}.
     */
    private static final int[] PRUEFSUMMEN = {
        -1492321989, // Schritt 1
        -1843925192, // Schritt 2
        -2030805759, // Schritt 3
        -1819239078, // Schritt 4
        -306895694, // Schritt 5
        1152151801, // Schritt 6
        -1670142385, // Schritt 7
        -1763604121, // Schritt 8
        470625965, // Schritt 9
        1364407328, // Schritt 10
        1271430570, // Schritt 11
        -670762847, // Schritt 12
        -673074704, // Schritt 13
        741949855, // Schritt 14
        1795794151, // Schritt 15
        -1684371841, // Schritt 16
        -1321860805, // Schritt 17
        175182761, // Schritt 18
        -1457172908, // Schritt 19
        1133214650, // Schritt 20 - Tabelle grundstuecke
        -373186840, // Schritt 21 - Tabelle grundstuecke_mitbauer
        -1682304398, // Schritt 22 - Spalte angebotspreis
        1916876671, // Schritt 23 - Tabelle freistadt_rechte
        1062071338, // Schritt 24 - Spalte parzellen.kasse
        -956832920, // Schritt 25 - Kontonummern fuer die bestehenden Staedte
        411330449, // Schritt 26 - Spalte parzellen.regeln
        -316665461, // Schritt 27 - Spalte parzellen.besucht
        -888342932, // Schritt 28 - die Art wolke im ENUM
        2021794635, // Schritt 29 - Tabelle wolkeninsel
        464971643, // Schritt 30 - Tabelle wolke_herausforderung
        -1066266029, // Schritt 31 - Tabelle raenge
        704178029, // Schritt 32 - Tabelle goldkassen
        -816915537, // Schritt 33 - Tabelle goldbuchungen
        -160592889, // Schritt 34 - Tabelle anmeldungen
        -418319750, // Schritt 35 - Tabelle rundgang
        1227759879, // Schritt 36 - Tabelle lotterie_lose
        -1991130253, // Schritt 37 - Tabelle wettbewerb_punkte
        -812230402, // Schritt 38 - Tabelle wettbewerb_lauf
        737655663, // Schritt 39 - Tabelle team
        1212480773, // Schritt 40 - Tabelle meldungen
        492034302, // Schritt 41 - Tabelle strafen
        // Der Rueckweg [26.11.2026]: zwei Spalten an blockbuch, zwei Schritte.
        // Getrennt, weil ein Schemaschritt entweder ganz oder gar nicht laeuft.
        1271553219, // Schritt 42 - blockbuch.vorzustand
        1531590179, // Schritt 43 - blockbuch.zurueckgenommen
        1664804064, // Schritt 44 - Tabelle spielernamen [Schritt 17]
        -1485982947, // Schritt 45 - Tabelle verknuepfcodes [Schritt 17]
        1945686063, // Schritt 46 - Tabelle freischaltungen [Plan 12b.7]
        1375073220, // Schritt 47 - Tabelle gutscheine [Plan 12b.7]
        674140238, // Schritt 48 - Tabelle kosmetik_besitz [Plan 15 Zeile 18a]
        1704384352, // Schritt 49 - Tabelle kosmetik_auswahl [Plan 15 Zeile 18a]
        1042824086, // Schritt 50 - Tabelle termine [Plan 15 Zeile 15]
        118829485, // Schritt 51 - Tabelle termin_preise
        -1278101492, // Schritt 52 - Tabelle termin_anmeldungen
        -1024651820, // Schritt 53 - Tabelle chronik
        1495657902, // Schritt 54 - Tabelle wirtschaft_woche
        1551032013, // Schritt 55 - Tabelle wirtschaft_gruppe
        -1879198338, // Schritt 56 - Tabelle wirtschaft_preis
        -837506674, // Schritt 57 - Tabelle fundstuecke [05.12.2026]
        1103645470, // Schritt 58 - Tabelle rennen_bestzeit [05.12.2026]
        -1173311680, // Schritt 59 - Tabelle rennen_wochenzeit
        -402907091, // Schritt 60 - Tabelle rennen_erstes_ziel
        393658857, // Schritt 61 - Tabelle rennen_wochenpreis
        850222630, // Schritt 62 - Tabelle rennen_anmeldung
        -1169137481, // Schritt 63 - Tabelle rennen_lauf
        -391689235, // Schritt 64 - Tabelle jagd_woche [06.12.2026]
        637273534, // Schritt 65 - Tabelle jagd_lauf
        1603245983, // Schritt 66 - Tabelle jagd_zahlung
        -400130160, // Schritt 67 - Tabelle steuer_woche [06.12.2026]
        965953463, // Schritt 68 - Tabelle steuer_schuld
        1711588061, // Schritt 69 - Tabelle heimat_punkte [07.12.2026]
        -2049286346, // Schritt 70 - Tabelle heimat_plaetze
        1532592860, // Schritt 71 - Tabelle freistadt_ausbau [07.12.2026, C1]
        1423922170, // Schritt 72 - freistadt_ausbau.gebuehr_prozent [07.12.2026]
        1501000061, // Schritt 73 - Tabelle bundesprojekte [07.12.2026, B2]
        1024161846, // Schritt 74 - Tabelle bundesprojekt_spenden
        1457760389, // Schritt 75 - Tabelle verzierung_frei [07.12.2026, E4]
        -663292252, // Schritt 76 - Tabelle bankfaecher [07.12.2026, C3]
        -968098482, // Schritt 77 - Tabelle bankfach_schuld [07.12.2026, C3-Restschuld]
        -1473519485, // Schritt 78 - Tabelle werbung [07.12.2026, C4]
        267847494, // Schritt 79 - ladenmiete.name [08.12.2026, J7]
        -1511097280, // Schritt 80 - Tabelle berufsstufen [08.12.2026, E2, J1]
        1443944791, // Schritt 81 - Tabelle namensmerker [08.12.2026, J7-Rest]
        -1358887712, // Schritt 82 - Nachtrag namensmerker aus Laden- und Inselnamen
        1926226571, // Schritt 83 - Tabelle werkzeuge [08.12.2026, E3, J5a]
        1408194586, // Schritt 84 - Tabelle hausmiete [08.12.2026, D1]
        -1365053371, // Schritt 85 - Tabelle hausmiete_gaeste
        -618983393, // Schritt 86 - Tabelle haus_schuld
        1454118239, // Schritt 87 - Tabelle mitgliedsrechte [08.12.2026, Teil 8 M1]
        -2020839929, // Schritt 88 - Tabelle mitgliedsbelege
        330590508, // Schritt 89 - Tabelle wappen [08.12.2026, E6, J6]
        115711259, // Schritt 90 - Tabelle pferde [08.12.2026, C3]
        59614552, // Schritt 91 - Tabelle auftraege [09.12.2026, A8, S4]
        -339776519, // Schritt 92 - Tabelle auftrag_lieferungen
        -1246707428, // Schritt 93 - Tabelle haus_rueckbau [09.12.2026, B8]
        939785194, // Schritt 94 - Tabelle haus_hinweise
        1349087106, // Schritt 95 - haus_rueckbau.mieter [09.12.2026, B9]
        -441106589, // Schritt 96 - rennen_bestzeit.pferd_stufe [09.12.2026, C10]
        -1350984475, // Schritt 97 - rennen_wochenzeit.pferd_stufe
        -310641817, // Schritt 98 - mitglied_einstellung
        1811387371, // Schritt 99 - Tabelle gedenken [09.12.2026, D11, S6] (in Bahn D Position 98)
        -1310297698, // Schritt 100 - freistadt_ausbau.ratsherr_* [09.12.2026, E15]
        -986074336, // Schritt 101 - gedenken.grund [09.12.2026, D16]
        104486925, // Schritt 102 - Tabelle stadtfeste [09.12.2026, E17, S7]
        -393348486, // Schritt 103 - gedenken.stifter_gemeldet [09.12.2026, D22]
        -1933426049, // Schritt 104 - gedenken.nie_gebaut [10.12.2026, D27]
        570455821, // Schritt 105 - Tabelle kosmetik_vorrat [10.12.2026, A28]
        1818050561, // Schritt 106 - Tabelle vorrat_schalter [10.12.2026, A33]
        398541460, // Schritt 107 - stadtfeste.besitzer_hinweis [10.12.2026, Abschluss 34]
        1934654231, // Schritt 108 - Tabelle drossel_zeit [11.12.2026, A37]
        357280601, // Schritt 109 - Tabelle buendnis_mitglied [11.12.2026, A39]
        // BAHN-A-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        790023710, // Schritt 110 - Tabelle ehe samt Scheidungsvermerk [11.12.2026, B39]
        // BAHN-B-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        1348157843, // Schritt 111 - Tabelle fertigkeiten [11.12.2026, C39] (in Bahn C Position 109)
        // BAHN-C-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -118003857, // Schritt 112 - Tabelle adresskonten [11.12.2026, D40, Merge 40]
        // BAHN-D-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -256569823, // Schritt 113 - Tabelle drachenflug_frei [11.12.2026, E40, Merge 40]
        // BAHN-E-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -838448206, // Schritt 114 - Tabelle truhenbuch [12.12.2026, G42, Merge 42]
        // BAHN-G-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -1829412406, // Schritt 115 - Tabelle buendnis_einladung [12.12.2026, J42, Merge 42]
        1323909662, // Schritt 116 - Tabelle fertigkeit_kurve [12.12.2026, J42 Nacharbeit, Merge 42]
        -1816150965, // Schritt 117 - Spalte blockbuch.schild [12.12.2026, A43 Nacharbeit]
        // BAHN-J-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        1507780453, // Schritt 118 - Tabelle auktionen [12.12.2026, H44, Merge 45] (Bahnnummer 119)
        // BAHN-H44-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -1172184662, // Schritt 119 - Tabelle shop_meldung [13.12.2026, K44 Nacharbeit, Merge 45] (Bahnnummer 122)
        // BAHN-K44-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -163279756, // Schritt 120 - Tabelle gegner_abklingzeit [12.12.2026, Q45, Merge 45] (Bahnnummer 127)
        1391628508, // Schritt 121 - Tabelle gegner_kampf [Q45, Merge 45] (Bahnnummer 127a)
        811080316, // Schritt 122 - Tabelle gegner_anteil [Q45, Merge 45] (Bahnnummer 127b)
        // BAHN-Q45-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        1009524615, // Schritt 123 - Tabelle hochwald_sicherung [13.12.2026, V45, Merge 45] (Bahnnummer 132)
        // BAHN-V45-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -408020358, // Schritt 124 - Tabelle gegner_wochenpreis [13.12.2026, B48]
        // BAHN-B48-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -2051394041, // Schritt 125 - Tabelle stadt_hinweise [13.12.2026, N48; Merge 48: 125]
        // BAHN-N48-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -1826487871, // Schritt 126 - Weltname der Grundstuecksstadt [12.12.2026, U44, Merge 45 + Q45/V45-Spalten; Merge 48: 124 -> 126] (Bahnnummer 126)
        // BAHN-U-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -37937968, // Schritt 127 - Tabellen ki_fragen und ki_hinweis [19.12.2026, R56 Bahn J56, Entwurf KI 10.2]
        // BAHN-J56-PRUEFSUMMEN: neue Eintraege direkt UEBER dieser Zeile
        -1347227642, // Schritt 128 - Tabelle geschenk_gruesse [24.12.2026]
        1488578697, // Schritt 129 - Tabelle fehlerberichte [27.12.2026]
    };

    private static String datenbanktext() {
        Path hier = Path.of("").toAbsolutePath();
        for (Path kandidat = hier; kandidat != null; kandidat = kandidat.getParent()) {
            for (Path versuch : new Path[] {
                    kandidat.resolve(UNTERPFAD),
                    kandidat.resolve("daten").resolve(UNTERPFAD)}) {
                Path datei = versuch.resolve("Datenbank.java");
                if (Files.isRegularFile(datei)) {
                    try {
                        return Files.readString(datei);
                    } catch (IOException fehler) {
                        throw new AssertionError("Datenbank.java nicht lesbar: " + datei,
                                fehler);
                    }
                }
            }
        }
        throw new AssertionError("Datenbank.java nicht gefunden - gesucht ab " + hier);
    }

    @Test
    @DisplayName("Jede Tabelle des Schemas wird von leereAlles() auch GELEERT")
    void jedeTabelleWirdGeleert() {
        // DIE ZWEITE PFLICHTSTELLE EINES SCHEMASCHRITTES, und sie ist die, die vergessen
        // wird. Ohne sie wandern Zeilen von einer Probe in die naechste; bei einer
        // Tabelle mit eindeutigem Schluessel ist die Folge nicht nur ein falscher Stand,
        // sondern ein harter Wurf beim naechsten Anlegen. Beim Blockbuch ist sie
        // besonders heimtueckisch: Seine Proben zaehlen, was eine Abfrage MIT GRENZE
        // zurueckgibt, und fremde Zeilen am selben Ort schieben die eigenen aus der
        // Antwort heraus.
        //
        // DIE LISTE KOMMT AUS DEM QUELLTEXT: Eine von Hand gepflegte bliebe bei der
        // naechsten Tabelle stehen, und dann ist genau die neue ungeleert.
        String text = datenbanktext();

        var angelegt = new TreeSet<String>();
        Matcher sucher = Pattern
                .compile("CREATE TABLE (?:IF NOT EXISTS )?([a-z_]+) \\(")
                .matcher(text);
        while (sucher.find()) {
            angelegt.add(sucher.group(1));
        }
        assertFalse(angelegt.isEmpty(),
                "keine einzige CREATE TABLE gefunden - dann prueft diese Probe nichts");
        assertTrue(angelegt.size() > 5,
                "nur " + angelegt.size() + " Tabellen gefunden (" + angelegt + ") - das"
                        + " Muster passt offenbar nicht mehr auf den Quelltext, und eine"
                        + " Probe, die nur die Haelfte sieht, ist schlimmer als keine");

        var geleert = new TreeSet<String>();
        Matcher loescher = Pattern.compile("DELETE FROM ([a-z_]+)").matcher(text);
        while (loescher.find()) {
            geleert.add(loescher.group(1));
        }

        var vergessen = new TreeSet<>(angelegt);
        vergessen.removeAll(geleert);
        vergessen.removeAll(NICHT_LEEREN);
        assertEquals(Set.of(), vergessen,
                "diese Tabellen legt das Schema an, aber leereAlles() leert sie nicht."
                        + " Keine Probe wird davon rot - Zeilen wandern nur von einer"
                        + " Probe in die naechste, und der Fehlschlag haengt dann an"
                        + " ihrer REIHENFOLGE: " + vergessen);
    }

    @Test
    @DisplayName("leereAlles() leert keine Tabelle, die es nicht gibt")
    void keinLeerenInsLeere() {
        // Die andere Richtung, und sie faengt den Vertipper: Ein DELETE FROM blockbuchh
        // laesst jede Probe scheitern, die leereAlles() ruft - aber nur, wenn eine
        // Datenbank da ist. Ohne Zugangsdaten sind jene Proben uebersprungen, und dann
        // bliebe der Fehler bis zum naechsten Lauf auf einer echten Datenbank liegen.
        String text = datenbanktext();

        var angelegt = new TreeSet<String>();
        Matcher sucher = Pattern
                .compile("CREATE TABLE (?:IF NOT EXISTS )?([a-z_]+) \\(")
                .matcher(text);
        while (sucher.find()) {
            angelegt.add(sucher.group(1));
        }

        var geleert = new TreeSet<String>();
        Matcher loescher = Pattern.compile("DELETE FROM ([a-z_]+)").matcher(text);
        while (loescher.find()) {
            geleert.add(loescher.group(1));
        }
        assertFalse(geleert.isEmpty(),
                "kein einziges DELETE FROM gefunden - dann prueft diese Probe nichts");

        var unbekannt = new TreeSet<>(geleert);
        unbekannt.removeAll(angelegt);
        assertEquals(Set.of(), unbekannt,
                "leereAlles() leert Tabellen, die das Schema nie anlegt - vermutlich ein"
                        + " Vertipper. Sichtbar wird er nur auf einer echten Datenbank,"
                        + " und dort reisst er jede Probe mit: " + unbekannt);
    }

    @Test
    @DisplayName("Ein gelaufener Schemaschritt ist UNVERAENDERLICH")
    void schritteSindUnveraenderlich() {
        // DER FUND VOM 10.11.2026, und er ist eine stille Falle: migriere() fuehrt nur
        // Schritte ab dem gespeicherten Stand aus. Wer einen BESTEHENDEN Schritt
        // aendert, aendert an einer laufenden Datenbank nichts - die Tabelle steht
        // dort, wie sie am ersten Tag angelegt wurde. Auf einer frischen Datenbank
        // wirkt dieselbe Aenderung sofort, und die Probendatenbank ist beim ersten
        // Lauf frisch. Die Folge: Die Proben sagen etwas ueber ein Schema, das auf
        // keinem laufenden Server steht.
        //
        // Gemessen: Eine Einspritzung, die ON DELETE CASCADE aus dem Schritt der
        // Freigabetabelle entfernte, lief vollstaendig gruen durch - 2615 Proben, keine
        // rot. Nicht weil die Regel ungeprueft war, sondern weil die Aenderung die
        // Datenbank nie erreichte.
        //
        // Darum eine Pruefsumme je Schritt. Wer einen Schritt aendert, wird hier rot
        // und liest, was stattdessen zu tun ist: einen NEUEN Schritt anhaengen. Wer
        // einen anhaengt, fuegt eine Zeile zu - und zwar genau EINE, unten.
        //
        // Gehasht wird mit zusammengezogenem Leerraum: Eine Umformatierung aendert das
        // SQL nicht und soll darum nicht rot werden. Jedes geaenderte WORT wird es.
        // Erst ALLE fehlenden sammeln und dann einmal klagen: Wer zwei Schritte
        // anhaengt, soll beide Zeilen bekommen und nicht zweimal bauen muessen.
        if (Datenbank.SCHRITTE.size() > PRUEFSUMMEN.length) {
            StringBuilder fehlende = new StringBuilder();
            for (int nummer = PRUEFSUMMEN.length + 1;
                    nummer <= Datenbank.SCHRITTE.size(); nummer++) {
                fehlende.append(System.lineSeparator())
                        .append("        ").append(summe(nummer))
                        .append(", // Schritt ").append(nummer);
            }
            throw new AssertionError("Fuer "
                    + (Datenbank.SCHRITTE.size() - PRUEFSUMMEN.length)
                    + " Schemaschritt(e) fehlt die Pruefsumme. Diese Zeilen gehoeren"
                    + " unten in SchemaTest.PRUEFSUMMEN:" + fehlende);
        }
        for (int nummer = 1; nummer <= Datenbank.SCHRITTE.size(); nummer++) {
            assertEquals(PRUEFSUMMEN[nummer - 1], summe(nummer),
                    "Schemaschritt " + nummer + " ist GEAENDERT worden. Das wirkt auf"
                            + " keiner laufenden Datenbank: migriere() fuehrt nur"
                            + " Schritte ab dem gespeicherten Stand aus, und dieser ist"
                            + " dort erledigt. Wer eine Spalte, einen Schluessel oder"
                            + " eine Regel braucht, haengt einen NEUEN Schritt an"
                            + " (ALTER TABLE ... IF NOT EXISTS). Ist die Aenderung"
                            + " trotzdem gewollt - etwa ein Schritt, der noch auf keinem"
                            + " Server lief -, dann gehoert die neue Zahl hierher.");
        }
        assertEquals(Datenbank.SCHRITTE.size(), PRUEFSUMMEN.length,
                "mehr Pruefsummen als Schritte: Ein Schritt ist ENTFERNT worden, und"
                        + " damit verschieben sich alle Nummern danach. Eine bestehende"
                        + " Datenbank haelt die alten Nummern fuer erledigt und"
                        + " ueberspringt dann die falschen Schritte.");
    }

    /** Der Schritttext mit zusammengezogenem Leerraum - so, wie gehasht wird. */
    private static int summe(int nummer) {
        return Datenbank.SCHRITTE.get(nummer - 1)
                .replaceAll("\\s+", " ").trim().hashCode();
    }

    @Test
    @DisplayName("Jeder Schemaschritt ab dem vierten traegt IF NOT EXISTS")
    void neueSchritteSindWiederholbar() {
        // Ein Schritt muss einen zweiten Lauf ueberleben: Zwei Server auf derselben
        // Datenbank, ein abgebrochener Start, eine Probenreihe neben dem Betrieb - dann
        // laeuft migriere() ein zweites Mal. Die ersten Schritte stammen aus der Zeit
        // davor und bleiben, wie sie sind; ab dem vierten ist es Pflicht.
        //
        // Gezaehlt und nicht benannt: Die Zahl der alten Schritte ist fest, die der
        // neuen waechst.
        String text = datenbanktext();
        int ohne = 0;
        Matcher sucher = Pattern.compile("CREATE TABLE ([a-z_]+) \\(").matcher(text);
        while (sucher.find()) {
            ohne++;
        }
        assertEquals(3, ohne,
                "genau drei Schemaschritte duerfen ohne IF NOT EXISTS stehen - die aus"
                        + " der Zeit vor dieser Regel. Ein neuer ohne es scheitert beim"
                        + " zweiten Lauf von migriere(), und das trifft zwei Server auf"
                        + " derselben Datenbank oder einen abgebrochenen Start.");
    }
}
