package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Abholstueck;
import de.freimarken.kern.Auktionshaus;
import de.freimarken.kern.Bankfach;
import de.freimarken.kern.Bankfachbuch;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F13 [09.12.2026, Pruefer 11 Befund 1 und 3]: der Anschluss der lesenden Verbindung im
 * Plugin und die Liste der Nebenfaeden. Die Verbindungsproben selbst stehen in daten
 * ({@code NebenfadenLeseBahnF13Test}, F13-1 bis F13-5).
 */
@DisplayName("Bahn F13: Nebenfaeden und die Datenbank - Anschluss und Liste")
class BahnF13Test {

    private static String plugintext() {
        return Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
    }

    @Test
    @DisplayName("F13-6 - Anschluss: der Hauptfaden wird direkt nach dem Bau der Datenbank und"
            + " vor migriere gesetzt; beendeBahnB ruft shutdownNow in beiden Zweigen")
    void anschluss() {
        String text = plugintext();
        Matcher bau = Pattern.compile("new\\s+Datenbank\\s*\\(").matcher(text);
        int baustellen = 0;
        while (bau.find()) {
            baustellen++;
        }
        assertEquals(1, baustellen, "genau ein Bau der Datenbank im Plugin");
        // Ohne Kommentare gelesen: eine Nennung im Kommentar zaehlt nicht.
        assertTrue(Pattern.compile("datenbank\\s*=\\s*new\\s+Datenbank\\s*\\([^;]*\\);\\s*"
                        + "datenbank\\.setzeHauptfaden\\(Thread\\.currentThread\\(\\)\\);\\s*"
                        // [L44] Schemafrist und Lesewiederholung duerfen vor migriere stehen.
                        + "(?:datenbank\\.setze(?:Schemafrist|Lesewiederholung)\\([^;]*\\);\\s*)*"
                        + "datenbank\\.migriere\\(\\);").matcher(text).find(),
                "setzeHauptfaden fehlt direkt nach new Datenbank - dann lesen die"
                        + " Strafwachen wieder ueber die gemeinsame Verbindung");
        int anfang = text.indexOf("private void beendeBahnB()");
        assertTrue(anfang >= 0, "beendeBahnB fehlt");
        String rumpf = text.substring(anfang, text.indexOf("\n    }\n", anfang));
        assertEquals(2, rumpf.split("ausbauSchreiber\\.shutdownNow\\(\\);", -1).length - 1,
                "shutdownNow nach Fristablauf UND nach Unterbrechung");
        assertTrue(rumpf.indexOf("ausbauSchreiber.shutdownNow()")
                        > rumpf.indexOf("ausbauSchreiber.awaitTermination("),
                "shutdownNow erst nach dem Warten");
    }

    /**
     * Die Nebenfaeden des Plugins, je Datei mit ihrem Weg - Stand 09.12.2026. Ein neuer
     * Eintrag macht diese Tafel rot: Dann ist zu pruefen, ob er eine Ablage fragt. Lesen geht
     * dort ueber die lesende Verbindung (Datenbank.verbindung tut das von selbst), schreiben
     * nur in einem Zug oder ueber die Schreibverbindung - eine Transaktion auf der lesenden
     * schliesst ihr der naechste Leser unter der Hand.
     */
    private static final Map<String, String> NEBENFAEDEN = Map.ofEntries(
            // Liest die Strafen - der Fall aus Pruefer 11 Befund 1, jetzt ueber die lesende.
            Map.entry("Strafwache.java", "AsyncChatEvent AsyncPlayerPreLoginEvent"),
            // Nur der Kosmetikstand im Arbeitsspeicher.
            Map.entry("Chatwache.java", "AsyncChatEvent"),
            // Nur der Text der Zeile.
            Map.entry("Gutscheinwache.java", "AsyncChatEvent"),
            // Liest nur den Umschalter; die Zeile geht per runTask an den Hauptfaden [A39].
            Map.entry("BuendnisBefehle.java", "AsyncChatEvent"),
            // Gibt die Meldung per runTask an den Hauptfaden.
            Map.entry("Messwache.java", "AsyncChatEvent"),
            // Gibt das Merken per hauptfaden.spaeter an den Hauptfaden.
            Map.entry("Namenswache.java", "AsyncPlayerPreLoginEvent"),
            // [D40] Nur der Text der Zeile; der Hinweis ans Team geht per runTask.
            Map.entry("Adresswache.java", "AsyncChatEvent"),
            // [D40] Hasht nur (keine Ablage); Merken und Lesen per runTask im Hauptfaden.
            Map.entry("Zweitkontenwache.java", "AsyncPlayerPreLoginEvent"),
            // Setzt nur den Erscheinungspunkt.
            Map.entry("Ankunftswache.java", "AsyncPlayerSpawnLocationEvent"),
            // BlueMap-Marker aus einem fertigen Stand; keine Ablage.
            Map.entry("Stadtkarte.java", "runTaskAsynchronously"),
            // Liest Feste und Stadtschmuck ueber die lesende; Ergebnis per runTask [C27].
            Map.entry("Platzfeuerwerk.java", "runTaskAsynchronously"),
            // Fragt die Zweitkonten je Kampfteilnehmer einmal [Q45 G4]; Ergebnis per runTask.
            Map.entry("Gegnerwache.java", "runTaskAsynchronously"),
            // Der Rueckbau-Journal-Schreibfaden: nur ueber die Schreibverbindung. Dazu
            // [K44 Nacharbeit] die Shopmeldung (runTaskAsynchronously): liest ueber die
            // lesende, schreibt ueber die Schreibverbindung (MariaShopmeldungen), sendet per
            // runTask im Hauptfaden.
            Map.entry("FreimarkenPlugin.java", "Executors Thread runTaskAsynchronously"),
            // [H49] Der Spielzeit-Zwischenstand: EIN Faden, schreibt nur ueber die eigene
            // Spielzeitverbindung (MariaSpielzeit.nebenfaden), liest keine Ablage.
            Map.entry("Spielzeitnebenzug.java", "Executors Thread"));

    @Test
    @DisplayName("F13-7 - Tafel der Nebenfaeden: jede Datei mit Async-Ereignis, Async-Takt oder"
            + " eigenem Faden steht mit ihrem Weg in der Liste, und keine mehr")
    void tafelDerNebenfaeden() {
        Pattern weg = Pattern.compile("\\b(Async[A-Za-z]+Event|runTaskAsynchronously"
                + "|getAsyncScheduler|Executors|new\\s+Thread)\\b");
        Map<String, String> gefunden = new TreeMap<>();
        for (Path datei : Quellen.alle()) {
            Matcher m = weg.matcher(Quellen.text(datei));
            TreeSet<String> wege = new TreeSet<>();
            while (m.find()) {
                String was = m.group(1);
                wege.add(was.startsWith("new") ? "Thread" : was);
            }
            if (!wege.isEmpty()) {
                gefunden.put(datei.getFileName().toString(), String.join(" ", wege));
            }
        }
        assertEquals(new TreeMap<>(NEBENFAEDEN), gefunden,
                "ein neuer oder veraenderter Nebenfaden - pruefen, ob er eine Ablage fragt");
    }

    // --- F13-8 / F13-9: die Bereiche des Abholfachs [Bahn F14, 09.12.2026] ---------------

    /**
     * Die Argumente des Aufrufs, dessen oeffnende Klammer bei {@code auf} steht - nur die
     * oberste Ebene, Leerraum zusammengezogen. Zeichenketten werden uebersprungen.
     */
    static List<String> argumente(String text, int auf) {
        List<String> teile = new ArrayList<>();
        StringBuilder jetzt = new StringBuilder();
        int tiefe = 0;
        boolean imText = false;
        for (int i = auf; i < text.length(); i++) {
            char c = text.charAt(i);
            if (imText) {
                jetzt.append(c);
                if (c == '\\' && i + 1 < text.length()) {
                    jetzt.append(text.charAt(++i));
                } else if (c == '"') {
                    imText = false;
                }
                continue;
            }
            if (c == '"') {
                imText = true;
            } else if (c == '(' || c == '[' || c == '{') {
                tiefe++;
                if (tiefe == 1) {
                    continue;
                }
            } else if (c == ')' || c == ']' || c == '}') {
                tiefe--;
                if (tiefe == 0) {
                    String letztes = jetzt.toString().replaceAll("\\s+", " ").trim();
                    if (!letztes.isEmpty() || !teile.isEmpty()) {
                        teile.add(letztes);
                    }
                    return teile;
                }
            } else if (c == ',' && tiefe == 1) {
                teile.add(jetzt.toString().replaceAll("\\s+", " ").trim());
                jetzt.setLength(0);
                continue;
            }
            jetzt.append(c);
        }
        throw new AssertionError("Aufruf ohne schliessende Klammer ab Stelle " + auf);
    }

    /** Die Namen, unter denen eine Datei ein Abholfach haelt (Feld, Parameter, Variable). */
    private static final Pattern FACHNAME = Pattern.compile(
            "\\b(?:Abholablage|SpeicherAbholfach|MariaAbholfach)\\s+(\\w+)\\s*[;,)=]");

    /**
     * Jede Legestelle ins Abholfach im ganzen Projekt, als "Datei | Herkunftsausdruck" -
     * aus dem Quelltext geerntet, nicht abgeschrieben.
     */
    static List<String> legestellen() {
        List<String> stellen = new ArrayList<>();
        for (Path datei : Quellen.alleDateien()) {
            String text = Quellen.text(datei);
            TreeSet<String> namen = new TreeSet<>();
            Matcher name = FACHNAME.matcher(text);
            while (name.find()) {
                namen.add(name.group(1));
            }
            for (String fach : namen) {
                Matcher ruf = Pattern.compile("\\b" + Pattern.quote(fach)
                        + "\\s*\\.\\s*lege\\s*\\(").matcher(text);
                while (ruf.find()) {
                    List<String> teile = argumente(text, ruf.end() - 1);
                    assertEquals(4, teile.size(), datei.getFileName() + ": lege mit "
                            + teile + " - Empfaenger, Herkunft, Zeit, Stapel erwartet");
                    stellen.add(datei.getFileName() + " | " + teile.get(1));
                }
            }
        }
        stellen.sort(null);
        return stellen;
    }

    /** Ein Abholstueck mit dieser Herkunft - fuer die Frage nach dem Bereich. */
    private static Abholstueck stueck(String herkunft) {
        return new Abholstueck(1L, UUID.randomUUID(), herkunft, Instant.EPOCH,
                new Abholgut("Probe", "inhalt"));
    }

    /** Die Herkunft eines Ladens, wie Mietlauf sie baut - aus dem Quelltext gelesen. */
    private static String ladenherkunft() {
        Matcher m = Pattern.compile("String\\s+herkunft\\s*=\\s*\"([^\"]*)\"\\s*\\+")
                .matcher(Quellen.text(Quellen.ordner().resolve("Mietlauf.java")));
        assertTrue(m.find(), "Mietlauf baut die Ladenherkunft nicht mehr als Wort + Einheit");
        String wort = m.group(1);
        assertTrue(!m.find(), "Mietlauf baut die Herkunft zweimal - welche gilt?");
        return wort + "halle-1";
    }

    /**
     * Die Bereichstafel: jede Legestelle mit ihrem Bereich und einer Beispielherkunft, wie
     * der Code sie baut. BANKFACH gibt nur der Kaemmerer heraus, ALLGEMEIN nur
     * {@code /laden abholfach}; WIE_VORHER legt ein Stueck mit seiner alten Herkunft zurueck.
     * Bankfach (Kuendigen, Raeumen) und Hausrat (Rueckbau) gehoeren zum Kaemmerer.
     */
    private static List<String[]> bereichstafel() {
        Bankfach fach = new Bankfach(1L, UUID.randomUUID(), 7, "klein", 9, 10L,
                LocalDate.of(2026, 12, 9), 0, "", 0L, Instant.EPOCH, null);
        return List.of(
                new String[] {"Abholbuch.java | stueck.herkunft()", "WIE_VORHER", null},
                new String[] {"Auftragmenue.java | HERKUNFT + a.id()", "ALLGEMEIN",
                        Auftragmenue.HERKUNFT + 7},
                new String[] {"Auftragmenue.java | HERKUNFT + nr", "ALLGEMEIN",
                        Auftragmenue.HERKUNFT + 7},
                // H44: die Auktion legt Gewinn, Rueckgabe ohne Gebot und Rueckzug - alles
                // im allgemeinen Bereich (/laden abholfach, Hinweis beim Beitritt).
                new String[] {"Auktionshaus.java | HERKUNFT_GEWONNEN", "ALLGEMEIN",
                        Auktionshaus.HERKUNFT_GEWONNEN},
                new String[] {"Auktionshaus.java | HERKUNFT_GEWONNEN", "ALLGEMEIN",
                        Auktionshaus.HERKUNFT_GEWONNEN},
                // H44 Behebung: nach Ungewiss beim Einstellen, Zeile gesperrt nicht da.
                new String[] {"Auktionshaus.java | HERKUNFT_NICHT_EINGESTELLT", "ALLGEMEIN",
                        Auktionshaus.HERKUNFT_NICHT_EINGESTELLT},
                new String[] {"Auktionshaus.java | HERKUNFT_ZURUECK", "ALLGEMEIN",
                        Auktionshaus.HERKUNFT_ZURUECK},
                new String[] {"Auktionshaus.java | HERKUNFT_ZURUECKGEZOGEN", "ALLGEMEIN",
                        Auktionshaus.HERKUNFT_ZURUECKGEZOGEN},
                new String[] {"Bankfachbuch.java | herkunft(f)", "BANKFACH",
                        Bankfachbuch.herkunft(fach)},
                new String[] {"Bankfachbuch.java | herkunft(f)", "BANKFACH",
                        Bankfachbuch.herkunft(fach)},
                // I42 Nacharbeit: die Kuendigung legt die Ladentruhe ("Laden <einheit>").
                new String[] {"Mietbuch.java | herkunft", "ALLGEMEIN", "Laden halle-1"},
                new String[] {"Mietlauf.java | herkunft", "ALLGEMEIN", ladenherkunft()},
                new String[] {"Rueckbau.java | Bankfachbuch.herkunftHausrat(haus)", "BANKFACH",
                        Bankfachbuch.herkunftHausrat("haus-1")},
                // I42: Shopabbau legt beim Mietende ("Laden <einheit>", wie Mietlauf) und
                // beim Besitzwechsel (Shops Dritter) - beides holt man mit /laden abholfach.
                new String[] {"Shopabbau.java | herkunft", "ALLGEMEIN", "Laden halle-1"},
                // Q45 G4: Bossbeute, die nicht passte, und ein Lockmittel aus dem Vorlauf.
                new String[] {"FreimarkenPlugin.java | \"gegner\"", "ALLGEMEIN", "gegner"},
                // [R49b F49c] Die Wither-Erstattung nach einem Absturz (Gegnerwerk.baue).
                new String[] {"FreimarkenPlugin.java | \"gegner\"", "ALLGEMEIN", "gegner"});
    }

    @Test
    @DisplayName("F13-8 - Bereichstafel: jede Legestelle ins Abholfach steht mit Herkunft und"
            + " Bereich in der Tafel, und ihr Beispiel landet genau in diesem Bereich")
    void bereichstafelDesAbholfachs() {
        List<String[]> tafel = bereichstafel();
        List<String> erwartet = new ArrayList<>();
        for (String[] zeile : tafel) {
            erwartet.add(zeile[0]);
        }
        erwartet.sort(null);
        assertEquals(erwartet, legestellen(), "eine neue oder veraenderte Legestelle ins"
                + " Abholfach - ihren Bereich (Kaemmerer oder /laden abholfach) eintragen");
        for (String[] zeile : tafel) {
            if ("WIE_VORHER".equals(zeile[1])) {
                continue;
            }
            Abholstueck probe = stueck(zeile[2]);
            boolean kaemmerer = "BANKFACH".equals(zeile[1]);
            assertEquals(kaemmerer, Abholbuch.BANKFACH.test(probe),
                    zeile[0] + " (\"" + zeile[2] + "\") liegt nicht im Bereich " + zeile[1]);
            assertEquals(!kaemmerer, Abholbuch.ALLGEMEIN.test(probe),
                    zeile[0] + " (\"" + zeile[2] + "\") liegt nicht im Bereich " + zeile[1]);
        }
    }

    /** Wer im Paper-Modul ein Abholbuch fragt, und mit welchem Bereich. */
    private static final Map<String, String> ABHOLWEGE = Map.of(
            "BankfachBefehle.java hole", "BANKFACH",
            "LadenBefehle.java hole", "ALLGEMEIN",
            "LadenBefehle.java stand", "ALLGEMEIN",
            // B14 [F14 Befund 2]: der Beitritt nennt auch die Kaemmerer-Ware (BANKFACH).
            "Mietwache.java stand", "ALLGEMEIN BANKFACH");

    /** Der Bereich, den eine Kurzform des Abholbuchs (ohne Bereich) einsetzt. */
    private static String vorgabe(String abholbuch, String kopf) {
        Matcher m = Pattern.compile(kopf + "\\s*\\{\\s*return\\s+\\w+\\([^;]*,\\s*(\\w+)\\);")
                .matcher(abholbuch);
        assertTrue(m.find(), "Kurzform fehlt im Abholbuch: " + kopf);
        return m.group(1);
    }

    @Test
    @DisplayName("F13-9 - Anschluss der Bereiche: /laden abholfach und der Beitrittshinweis"
            + " fragen nur ALLGEMEIN, der Kaemmerer nur BANKFACH")
    void anschlussDerBereiche() {
        String abholbuch = Quellen.text(Quellen.ordner().resolve("Abholbuch.java"));
        Map<String, String> kurz = Map.of(
                "hole", vorgabe(abholbuch, "Griff\\s+hole\\(UUID\\s+wer,\\s*Zusteller\\s+"
                        + "zusteller,\\s*int\\s+plaetze\\)"),
                "stand", vorgabe(abholbuch, "int\\s+stand\\(UUID\\s+wer\\)"));
        Pattern buchname = Pattern.compile("\\bAbholbuch\\s+(\\w+)\\s*[;,)=]");
        Map<String, String> gefunden = new TreeMap<>();
        for (Path datei : Quellen.alle()) {
            String text = Quellen.text(datei);
            TreeSet<String> namen = new TreeSet<>();
            Matcher name = buchname.matcher(text);
            while (name.find()) {
                namen.add(name.group(1));
            }
            for (String buch : namen) {
                Matcher ruf = Pattern.compile("\\b" + Pattern.quote(buch)
                        + "\\s*\\.\\s*(hole|stand)\\s*\\(").matcher(text);
                while (ruf.find()) {
                    String methode = ruf.group(1);
                    List<String> teile = argumente(text, ruf.end() - 1);
                    int ohneBereich = "hole".equals(methode) ? 3 : 1;
                    String bereich = teile.size() == ohneBereich ? kurz.get(methode)
                            : teile.get(teile.size() - 1).replaceFirst("^Abholbuch\\.", "");
                    gefunden.merge(datei.getFileName() + " " + methode, bereich,
                            (alt, neu) -> alt + " " + neu);
                }
            }
        }
        assertEquals(new TreeMap<>(ABHOLWEGE), gefunden,
                "ein Weg ins Abholfach fragt einen anderen Bereich als die Tafel");
        assertTrue(Pattern.compile("Commands\\.literal\\(\"abholfach\"\\)\\s*"
                        + "\\.executes\\(this::holeAb\\)")
                        .matcher(Quellen.text(Quellen.ordner().resolve("LadenBefehle.java")))
                        .find(),
                "/laden abholfach haengt nicht mehr an LadenBefehle.holeAb");
        String orte = Quellen.text(Quellen.ordner().resolve("Ortsmenues.java"));
        int abholen = orte.indexOf("Figurmenue.KF_ABHOLEN.equals(seite)");
        assertTrue(abholen >= 0, "die Abholseite des Kaemmerers fehlt");
        assertTrue(orte.indexOf("bf.holeAb(wer)", abholen) > abholen,
                "der Kaemmerer gibt die Bankfach-Ware nicht mehr ueber BankfachBefehle.holeAb");
    }
}
