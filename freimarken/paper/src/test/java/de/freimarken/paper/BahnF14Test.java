package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F14 [09.12.2026]: die zweite Haelfte der Nebenfaden-Tafel. F13-7 haelt die Async-
 * Ereignisse, Async-Takte und eigenen Faeden; hier stehen die Rueckrufe, deren Faden nicht
 * im eigenen Code entschieden wird - Fortsetzungen eines Futures und Brigadier-Vorschlaege.
 */
@DisplayName("Bahn F14: Nebenfaeden - Fortsetzungen und Vorschlaege")
class BahnF14Test {

    /** Das Urteil zu einer Datei: was sie tut, auf welchem Faden, ob sie eine Ablage fragt. */
    private record Urteil(String wege, String hauptfaden, String db) {
    }

    /**
     * Brigadier-Vorschlaege: Paper beantwortet die Vorschlagsanfrage zuerst mit dem
     * AsyncTabCompleteEvent (Netzfaden); bleibt es unbeantwortet, laufen die Vorschlaege des
     * Baums auf dem Hauptfaden. Im Plugin hoert niemand auf das Ereignis (F13-7 saehe es).
     * Am Probeserver nicht gemessen.
     */
    private static final String VORSCHLAG = "ja laut Paper, ungemessen";

    /** Kein Future: eine eigene Methode, die zufaellig so heisst. */
    private static final String KEIN_FUTURE = "kein Future";

    private static Map.Entry<String, Urteil> v(String datei, int anzahl, String db) {
        return Map.entry(datei, new Urteil("suggests*" + anzahl, VORSCHLAG, db));
    }

    /** Stand 09.12.2026, je Datei mit Urteil. Ein neuer Eintrag macht die Tafel rot. */
    private static final Map<String, Urteil> RUECKRUFE = Map.ofEntries(
            // Vorgenerierung.stand haengt an getChunkAtAsync (laut Paper auf dem Hauptfaden
            // vollendet); die Meldung geht zusaetzlich per runTask, die Sammelzeile nur ins
            // Protokoll.
            Map.entry("FreimarkenPlugin.java", new Urteil("thenAccept",
                    "ja laut Paper, Meldung per runTask", "nein")),
            Map.entry("Vorgenerierung.java", new Urteil("thenApply",
                    "ja laut Paper, nur Rechnung", "nein")),
            // Die Erstattung ueber die Reisekasse laeuft im Rueckruf von teleportAsync; C14
            // leitet ihn per isPrimaryThread oder runTask in den Hauptfaden (31qu-13/14).
            // [R61b] getChunkAtAsync: laut Paper auf dem Hauptfaden erfuellt.
            Map.entry("Chunkbereit.java", new Urteil("whenComplete",
                    "ja - Paper erfuellt getChunkAtAsync auf dem Hauptfaden",
                    "ja - Weitreise fragt die Hochwald-Sicherung, auf dem Hauptfaden")),
            Map.entry("Reise.java", new Urteil("whenComplete",
                    "ja (umgeleitet)", "ja (Reisekasse erstatte)")),
            Map.entry("Handelsvollzug.java", new Urteil("handle", KEIN_FUTURE, "-")),
            Map.entry("Shophandel.java", new Urteil("handle", KEIN_FUTURE, "-")),
            Map.entry("Shopklick.java", new Urteil("handle", KEIN_FUTURE, "-")),
            v("AnfragenBefehle.java", 1, "nein (Spieler online)"),
            v("BankfachBefehle.java", 1, "nein (Werte)"),
            v("BerufeBefehle.java", 2, "nein (Verzeichnis)"),
            v("BlockBefehle.java", 1, "nein (Spieler online)"),
            v("BuendnisBefehle.java", 6, "nein (Verzeichnis, Einladungen im Speicher)"),
            v("BundBefehle.java", 1, "nein (Altfurtzweig)"),
            v("FreistadtBefehle.java", 2, "nein (Tat)"),
            v("HandelBefehle.java", 1, "nein (Spieler online)"),
            v("HausBefehle.java", 4, "nein (Verzeichnis)"),
            v("HeimatBefehle.java", 4, "nein (Namenspeicher, Spieler online)"),
            v("HilfeBefehle.java", 2, "nein (Werte)"),
            v("LadenBefehle.java", 1, "nein (Verzeichnis)"),
            v("MarktBefehle.java", 1, "nein (Shops im Zwischenspeicher)"),
            v("MeldungBefehle.java", 1, "ja (Meldebuch.vorschlagsnummern, LIMIT 20)"),
            v("ParzellenBefehle.java", 4, "ja (Zwischenspeicher vor MariaLager)"),
            v("PortalBefehle.java", 2, "nein (Lage, Torbuch)"),
            v("RennBefehle.java", 1, "nein (Verzeichnis)"),
            v("RueckrollBefehle.java", 1, "nein (Weltnamen)"),
            v("SchmiedBefehle.java", 3, "nein (Werkzeugart)"),
            v("ShopBefehle.java", 2, "ja (Shopablage anDemSchild)"),
            v("SpendenBefehle.java", 4, "nein (Schluessel)"),
            v("SpielzeitBefehle.java", 1, "nein (Spieler online)"),
            v("StrafBefehle.java", 3, "nein (Kreis, Dauern)"),
            v("TeamBefehle.java", 1, "nein (Werte)"),
            v("TerminBefehle.java", 1, "nein (Spieler online)"),
            v("WarpBefehle.java", 2, "nein (Verzeichnisse)"),
            v("WegBefehle.java", 1, "nein (Fuehrung)"),
            v("WolkeBefehle.java", 4, "ja (Inselbuch, Wolkenablage)"));

    /** Fortsetzungen eines Futures und spaete/wiederholte Async-Takte, die F13-7 nicht sieht. */
    private static final Pattern RUECKRUF = Pattern.compile(
            "\\.((?:thenAccept|thenApply|thenRun|thenCompose|thenCombine|whenComplete|handle"
                    + "|exceptionally)(?:Async)?)\\s*\\(|\\b(runTask(?:Later|Timer)"
                    + "Asynchronously)\\b");

    private static final Pattern VORSCHLAEGE = Pattern.compile("\\.suggests\\s*\\(");

    /** Je Datei des Paper-Moduls: ihre Rueckrufe und die Zahl ihrer Vorschlagsgeber. */
    static Map<String, String> ernte(Iterable<Path> dateien) {
        Map<String, String> gefunden = new TreeMap<>();
        for (Path datei : dateien) {
            String text = Quellen.text(datei);
            TreeSet<String> wege = new TreeSet<>();
            Matcher m = RUECKRUF.matcher(text);
            while (m.find()) {
                wege.add(m.group(1) != null ? m.group(1) : m.group(2));
            }
            int vorschlaege = 0;
            Matcher s = VORSCHLAEGE.matcher(text);
            while (s.find()) {
                vorschlaege++;
            }
            if (vorschlaege > 0) {
                wege.add("suggests*" + vorschlaege);
            }
            if (!wege.isEmpty()) {
                gefunden.put(datei.getFileName().toString(), String.join(" ", wege));
            }
        }
        return gefunden;
    }

    @Test
    @DisplayName("F14-1 - Nebenfaden-Tafel, zweite Haelfte: jede Datei mit Future-Fortsetzung"
            + " oder Brigadier-Vorschlag steht mit Urteil (Hauptfaden, Ablage) in der Liste")
    void fortsetzungenUndVorschlaege() {
        assertFalse(Quellen.alle().isEmpty(), "keine Quelldateien gefunden");
        Map<String, String> erwartet = new TreeMap<>();
        RUECKRUFE.forEach((datei, urteil) -> erwartet.put(datei, urteil.wege()));
        assertEquals(erwartet, ernte(Quellen.alle()),
                "ein neuer oder veraenderter Rueckruf - Faden und Ablage beurteilen und"
                        + " eintragen");
        RUECKRUFE.forEach((datei, urteil) -> {
            assertFalse(urteil.hauptfaden().isBlank(), datei + ": Urteil zum Faden fehlt");
            assertFalse(urteil.db().isBlank(), datei + ": Urteil zur Ablage fehlt");
            assertTrue(!urteil.db().startsWith("ja") || !urteil.hauptfaden().startsWith("nein"),
                    datei + ": fragt eine Ablage auf einem Nebenfaden - ueber die lesende"
                            + " Verbindung oder per runTask leiten");
        });
    }
}
