package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Die Pruefmaschine - je eine Probe je Fehlerfall, und jede kann rot werden.
 *
 * <p>Die Unterscheidung, um die es in jeder dieser Proben geht, steht in einem Satz: Ein
 * Mangel, den der Betreiber durch TIPPEN verursacht hat, ist eine KLAGE und blockiert den
 * ganzen Tausch. Ein Unterschied, den ein UPDATE verursacht hat, ist ein BERICHT und faellt
 * JE SCHLUESSEL zurueck. Ohne diese Regel macht ein gewoehnliches Update aus der Datei des
 * Betreibers einen Totalausfall, bei dem er nichts angefasst hat.
 *
 * <p>Fuer die Faelle, deren Schluessel erst ein spaeterer Bauschritt anlegt, laeuft die
 * Probe ueber eine EIGENE Schluesselliste
 * ({@link Sprachliste#ausQuelle(String, Sprachbuch, List)}). Sonst blieben die
 * Fehlerklassen "Umbruchmarke im Handbalken", "halbe Mehrzahl" und "fremder Name, den ein
 * ANDERER Satz kennt" bis zum letzten Bauschritt ungeprueft - und eine gruene Probe, die
 * nichts geprueft hat, ist schlimmer als eine rote.
 */
class SprachlisteTest {

    private static Sprachbuch vorlage() {
        return Sprachprobe.ausDemJar();
    }

    private static String quelle(String... zeilen) {
        return String.join("\n", zeilen) + "\n";
    }

    @Test
    @DisplayName("12 - ein fehlender Schluessel ist ein Bericht und nennt die Zahl")
    void fehlenderSchluesselIstBericht() {
        Sprachbuch vorlage = vorlage();
        var gelesen = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    grund:",
                "      eroeffnung: \"Anfangsguthaben\""), vorlage);

        assertEquals(List.of(), gelesen.klagen(), "ein fehlender Satz ist der NORMALFALL -"
                + " sprache.yml wird absichtlich leer ausgeliefert");
        assertNotNull(gelesen.buch());
        assertTrue(gelesen.bericht().get(0).contains("1 von "
                        + vorlage.saetze().size() + " Saetzen"),
                "der Bericht muss die Zahl nennen, bekommen: " + gelesen.bericht());
        assertEquals("Anfangsguthaben",
                gelesen.buch().wortlaut(MarkSatz.VERLAUF_GRUND_EROEFFNUNG));
        // Jeder andere Satz kommt weiter aus dem Plugin - darum kann keiner verstummen.
        assertEquals(vorlage.wortlaut(MarkSatz.VERLAUF_ZEILE),
                gelesen.buch().wortlaut(MarkSatz.VERLAUF_ZEILE));
    }

    @Test
    @DisplayName("13 - ein ueberzaehliger Schluessel wird genannt, mit aehnlichstem Pfad")
    void ueberzaehligerWirdGenanntMitAehnlichstem() {
        var gelesen = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    zeil: \"<gray>vertippt</gray>\""), vorlage());

        // KEINE Klage, und das ist gegen die scharfe Fassung bewusst entschieden: Laesst
        // ein naechstes Jar einen Satz weg, den der Betreiber vor Monaten geaendert hat,
        // wuerde sonst keine seiner Zeilen mehr uebernommen - ausgeloest vom Update.
        assertEquals(List.of(), gelesen.klagen());
        assertTrue(gelesen.bericht().stream().anyMatch(zeile
                        -> zeile.contains("Zeile 3")
                        && zeile.contains("mark.verlauf.zeil")
                        && zeile.contains("Meintest du mark.verlauf.zeile?")),
                "der aehnlichste Pfad fehlt, bekommen: " + gelesen.bericht());
    }

    @Test
    @DisplayName("14 - ein doppeltes Blatt ist eine Klage mit BEIDEN Zeilennummern")
    void dubletteImBlattIstKlageMitBeidenZeilennummern() {
        var gelesen = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    zeile: \"<gray>{zeit} erste</gray>\"",
                "    zeile: \"<gray>{zeit} zweite</gray>\""), vorlage());

        assertNull(gelesen.buch(), "ein Tippfehler des Betreibers tauscht gar nichts");
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains("mark.verlauf.zeile steht zweimal")
                        && klage.contains("Zeile 3") && klage.contains("Zeile 4")),
                "beide Zeilennummern fehlen, bekommen: " + gelesen.klagen());
    }

    @Test
    @DisplayName("14b - ein doppelter ELTERNKNOTEN ist eine Klage mit beiden Zeilen")
    void dubletteImElternknotenIstKlageMitBeidenZeilennummern() {
        // Der Fall, den ein Leser ueber ConfigurationSection verloren haette, und er ist
        // gemessen: SnakeYAML 2.2 behaelt nur den ZWEITEN Block, kein Blattpfad ist
        // doppelt, und die Pfade des ersten gehen als "fehlt" durch - also als Normalfall.
        // Der Betreiber haette gelesen "1 von 18 Saetzen kommt aus deiner sprache.yml",
        // obwohl zwei darin stehen, und nichts haette ihm den Grund gesagt.
        var gelesen = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    zeile: \"<gray>{zeit} erste</gray>\"",
                "mark:",
                "  verlauf:",
                "    grund:",
                "      eroeffnung: \"Anfangsguthaben\""), vorlage());

        assertNull(gelesen.buch());
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains("mark steht zweimal")
                        && klage.contains("Zeile 1") && klage.contains("Zeile 4")
                        && klage.contains("vom ersten Block gilt NICHTS")),
                "bekommen: " + gelesen.klagen());
    }

    @Test
    @DisplayName("15 - eine Datei, die nicht UTF-8 ist, ist eine Klage und kein Fragezeichen")
    void nichtUtf8IstKlage(@TempDir Path ordner) throws IOException {
        // Windows-1252 schreibt einen Umlaut als EIN Byte - allein ist das kein gueltiges
        // UTF-8. Ohne Wurf stuende beim Spieler ein Ersatzzeichen, und niemand wuesste,
        // woher es kommt.
        ByteArrayOutputStream rohe = new ByteArrayOutputStream();
        rohe.writeBytes("mark:\n  verlauf:\n    grund:\n      eroeffnung: \"Gr"
                .getBytes(StandardCharsets.US_ASCII));
        rohe.write(0xfc);
        rohe.writeBytes("ndung\"\n".getBytes(StandardCharsets.US_ASCII));
        var gelesen = Sprachliste.ausDatei(
                Sprachprobe.mitBytes(ordner, rohe.toByteArray()), vorlage());

        assertNull(gelesen.buch());
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains("nicht UTF-8") && klage.contains("Zeile 4")),
                "bekommen: " + gelesen.klagen());
    }

    @Test
    @DisplayName("16 - ein leerer Wert ist eine Klage")
    void leererWertIstKlage() {
        var leer = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    grund:",
                "      eroeffnung: \"\""), vorlage());
        assertNull(leer.buch());
        assertTrue(leer.klagen().stream().anyMatch(klage
                        -> klage.contains("mark.verlauf.grund.eroeffnung")
                        && klage.contains("ist leer")),
                "bekommen: " + leer.klagen());

        // In die andere Richtung: ein Wert, der nur so aussieht, geht durch.
        var voll = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    grund:",
                "      eroeffnung: \" Startguthaben \""), vorlage());
        assertEquals(List.of(), voll.klagen());
    }

    @Test
    @DisplayName("16b - ein TRENNER darf leer werden, ein Satz und eine Aufschrift nicht")
    void nurEinTrennerDarfLeerSein() {
        // Die Ausnahme zu 16, und sie ist keine Bequemlichkeit, sondern PFLICHT: Der
        // ausgelieferte Trenner der Weltenliste sind ZWEI LEERZEICHEN, und die sind fuer
        // String.isBlank leer. Ohne die Erlaubnis wirft die ausgelieferte Vorlage schon
        // beim Laden, und das reisst JEDE Probe mit, die die Datei anfasst - gemessen.
        //
        // Erlaubt ist sie aber aus einem Grund, der mit dem Messergebnis nichts zu tun
        // hat: Ein Trenner sendet KEINE Chatzeile. Leer stossen zwei Weltnamen
        // aneinander - haesslich, und nichts, wovor eine Klage warnen muesste. Die Klage
        // in 16 begruendet sich ausdruecklich damit, dass ein leerer SATZ eine leere
        // Chatzeile sendet.
        var trennerLeer = Sprachliste.ausQuelle(quelle(
                "warp:",
                "  ziele-trenner: \"\"",
                "  kein-ziel-trenner: \"\""), vorlage());

        assertEquals(List.of(), trennerLeer.klagen());
        assertNotNull(trennerLeer.buch());
        assertEquals("", trennerLeer.buch().wortlaut(ReiseSatz.WARP_ZIELE_TRENNER));
        assertEquals("", trennerLeer.buch().wortlaut(ReiseSatz.WARP_KEIN_ZIEL_TRENNER));

        // Die andere Richtung, und sie macht die Erlaubnis erst zu einer GRENZE: Die
        // Aufschrift von /zurueck ist ebenfalls ein Art.WORT und darf trotzdem nicht leer
        // sein - leer liest ein Spieler "geht es nach  - bis dahin stehen bleiben". Die
        // Erlaubnis haengt also am SCHLUESSEL und nicht an der Art; waere sie an der Art
        // festgemacht, duerfte auch parzelle.gratis leer sein.
        var aufschriftLeer = Sprachliste.ausQuelle(quelle(
                "zurueck:",
                "  letzter-ort: \"\""), vorlage());

        assertNull(aufschriftLeer.buch());
        assertTrue(aufschriftLeer.klagen().stream().anyMatch(klage
                        -> klage.contains("zurueck.letzter-ort")
                        && klage.contains("ist leer")),
                "bekommen: " + aufschriftLeer.klagen());

        // Und ein SATZ desselben Befehls ebenso - sonst sendete /warp eine leere Zeile.
        var satzLeer = Sprachliste.ausQuelle(quelle(
                "warp:",
                "  ziele: \"\""), vorlage());

        assertNull(satzLeer.buch());
        assertTrue(satzLeer.klagen().stream().anyMatch(klage
                        -> klage.contains("warp.ziele") && klage.contains("ist leer")),
                "bekommen: " + satzLeer.klagen());
    }

    @Test
    @DisplayName("17 - ein kaputtes Tag ist eine Klage mit Zeile UND Spalte")
    void kaputtesTagIstKlageMitZeileUndSpalte() {
        var unbekannt = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    zeile: \"<gol>{zeit} {betrag} {grund} {stand}</gol>\""), vorlage());
        assertNull(unbekannt.buch());
        assertTrue(unbekannt.klagen().stream().anyMatch(klage
                        -> klage.contains("Zeile 3") && klage.contains("Spalte 0")
                        && klage.contains("<gol>")
                        && klage.contains("Meintest du <gold>?")),
                "bekommen: " + unbekannt.klagen());

        var offen = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    zeile: \"<gray>{zeit} {betrag} {grund} {stand}\""), vorlage());
        assertNull(offen.buch());
        assertTrue(offen.klagen().stream().anyMatch(klage
                        -> klage.contains("Zeile 3") && klage.contains("Spalte")
                        && klage.contains("geschlossen")),
                "bekommen: " + offen.klagen());
    }

    @Test
    @DisplayName("17e - eine eigene Farbe wirkt, und zwar im BILD")
    void eigeneFarbeWirktImBild() {
        // Die ganze Kette in einer Probe: Zeile in der Datei -> Leser -> Buch -> Halter
        // -> Sprache -> Bild. Faellt irgendwo dazwischen die Palette heraus, ist diese
        // Probe rot - und nur sie: Eine Zeile, die nur den LESER prueft, waere gruen,
        // auch wenn Sprache weiter mit dem ausgelieferten Leser baut.
        var gelesen = Sprachliste.ausQuelle(quelle(
                "farben:",
                "  warnung: \"#ff0000\""), vorlage());

        assertNotNull(gelesen.buch(), "bekommen: " + gelesen.klagen());
        assertEquals(0xff0000, gelesen.buch().farben().wert(Farbtafel.WARNUNG));
        var sprache = new Sprache(new Sprachstand(gelesen.buch()));
        assertTrue(Sprachprobe.bild(sprache.eineZeile(MarktSatz.GESTOERT,
                                Einsatz.keine())).startsWith("&#ff0000"),
                "die eigene Farbe muss im Bild stehen, nicht die ausgelieferte: "
                        + Sprachprobe.bild(sprache.eineZeile(MarktSatz.GESTOERT,
                                Einsatz.keine())));

        // Und die anderen sieben bleiben, wie sie waren - wer eine Farbe setzt, soll
        // nicht sieben andere mitschreiben muessen.
        assertEquals(Farbtafel.VORGABE.wert(Farbtafel.FLIESSTEXT),
                gelesen.buch().farben().wert(Farbtafel.FLIESSTEXT));
    }

    @Test
    @DisplayName("17f - eine Raute OHNE Anfuehrungszeichen ist eine Klage")
    void rauteOhneAnfuehrungszeichenIstKlage() {
        // DIE FALLE, die jeder Betreiber einmal baut: In YAML beginnt eine Raute einen
        // KOMMENTAR. fliesstext: #a5b4bf hat damit gar keinen Wert - und ohne eigene
        // Klage faellt die Zeile still auf die Vorgabe zurueck, waehrend der Betreiber
        // glaubt, er habe die Farbe geaendert.
        var gelesen = Sprachliste.ausQuelle(quelle(
                "farben:",
                "  fliesstext: #a5b4bf"), vorlage());

        assertNull(gelesen.buch(), "eine Klage weist die ganze Datei ab");
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains("fliesstext")
                        && klage.contains("Anfuehrungszeichen")),
                "die Klage muss die Anfuehrungszeichen nennen - das ist die Behebung:"
                        + " bekommen " + gelesen.klagen());
    }

    @Test
    @DisplayName("17g - ein unbrauchbarer Farbwert ist eine Klage, keine stille Vorgabe")
    void unbrauchbarerFarbwertIstKlage() {
        // "#-00001" und "#+12345" sind die zwei, die bis zum 21.11.2026 durchkamen:
        // parseInt nimmt ein Vorzeichen an, und die Zahl lief an der Klage vorbei in
        // den Riegel der Farbtafel - als Wurf, der das Plugin beim Start abschaltet.
        for (String wert : java.util.List.of("rot", "#a5b4b", "#a5b4bff", "a5b4bf",
                "#gggggg", "#-00001", "#+12345")) {
            var gelesen = Sprachliste.ausQuelle(quelle(
                    "farben:",
                    "  kopf: \"" + wert + "\""), vorlage());

            assertNull(gelesen.buch(), wert + " muesste abgewiesen werden");
            assertTrue(gelesen.klagen().stream().anyMatch(klage -> klage.contains("kopf")),
                    wert + ": " + gelesen.klagen());
        }

        // Und die Gegenrichtung: Die richtige Form geht durch. Ohne diese Haelfte waere
        // auch ein Leser gruen, der JEDEN Wert abweist.
        var heil = Sprachliste.ausQuelle(quelle(
                "farben:",
                "  kopf: \"#010203\""), vorlage());
        assertEquals(java.util.List.of(), heil.klagen());
        assertEquals(0x010203, heil.buch().farben().wert(Farbtafel.KOPF));
    }

    @Test
    @DisplayName("17h - eine unbekannte Rolle wirkt nicht und sagt es")
    void unbekannteRolleWirktNicht() {
        // KEINE Klage, sondern ein Bericht: Eine unbekannte Rolle ist ein Rest aus einer
        // vorigen Fassung oder ein Tippfehler. Sie darf die ganze Datei nicht aufhalten -
        // sonst verliert der Betreiber alle seine Saetze wegen einer Farbzeile.
        var gelesen = Sprachliste.ausQuelle(quelle(
                "farben:",
                "  markgold: \"#c6a15b\""), vorlage());

        assertNotNull(gelesen.buch(), "bekommen: " + gelesen.klagen());
        assertEquals(Farbtafel.VORGABE, gelesen.buch().farben(),
                "nichts darf sich geaendert haben");
        assertTrue(gelesen.bericht().stream().anyMatch(zeile
                        -> zeile.contains("markgold") && zeile.contains("wirkt nicht")),
                "bekommen: " + gelesen.bericht());
    }

    @Test
    @DisplayName("17i - eine Farbzeile ist kein Satz ohne Schluessel")
    void farbzeileIstKeinSatzOhneSchluessel() {
        // Vor dem Farbleser waere jede Farbzeile eine Zeile, "die zu keinem Satz dieses
        // Plugins gehoert" - eine Berichtszeile, die dem Betreiber sagt, seine Farbe
        // wirke nicht, waehrend sie wirkt. Der Leser nimmt den Block darum VOR den
        // Saetzen heraus.
        var gelesen = Sprachliste.ausQuelle(quelle(
                "farben:",
                "  geld: \"#010203\""), vorlage());

        assertTrue(gelesen.bericht().stream().noneMatch(zeile
                        -> zeile.contains("gehoert zu keinem Satz")),
                "bekommen: " + gelesen.bericht());
        assertEquals(0x010203, gelesen.buch().farben().wert(Farbtafel.GELD));
    }

    @Test
    @DisplayName("17b - jedes Tag, das der Leser VERSTEHT, wird auch angenommen")
    void jederTagDenDerLeserVerstehtWirdAngenommen() {
        // Zwei Tore mit zwei Wortschaetzen sind ein Fehler fuer sich: Eine Handliste mit
        // zehn Farben haette <dark_blue> abgewiesen - eine Farbe, die das Plugin kennt -,
        // und der Betreiber haette dabei alle seine anderen Aenderungen verloren.
        // Die acht Rollen stehen MIT in der Liste [21.11.2026]: Sie sind der
        // Hauptfall, seit jeder Satz der ausgelieferten Datei sie benutzt - und ein
        // Vorrat, der eine Rolle nicht kennt, wiese die ganze Datei des Betreibers ab.
        List<String> tags = new java.util.ArrayList<>(Farbtafel.ROLLEN);
        tags.addAll(List.of("dark_blue", "light_purple", "#ffaa00", "b", "st"));
        for (String tag : tags) {
            assertTrue(Sprache.VORRAT.has(tag), "der Vorrat kennt <" + tag + "> nicht");
            var gelesen = Sprachliste.ausQuelle(quelle(
                    "mark:",
                    "  verlauf:",
                    "    zeile: \"<" + tag + ">{zeit} {betrag} {grund} {stand}</"
                            + tag + ">\""), vorlage());
            assertEquals(List.of(), gelesen.klagen(), "<" + tag + "> wurde abgewiesen");
        }
        for (String tag : List.of("click:run_command:'/op du'", "hover", "br", "reset",
                "goldd")) {
            var gelesen = Sprachliste.ausQuelle(quelle(
                    "mark:",
                    "  verlauf:",
                    "    zeile: \"<" + tag + ">{zeit} {betrag} {grund} {stand}\""),
                    vorlage());
            assertFalse(gelesen.klagen().isEmpty(), "<" + tag + "> kam durch - mit dem"
                    + " vollen Vorrat erzeugt run_command einen Satz, der im NAMEN DES"
                    + " SPIELERS laeuft");
        }
    }

    @Test
    @DisplayName("18 - ein fremder Name ist Rueckfall JE SCHLUESSEL, nicht fuer alles")
    void fremderNameNirgendsBekanntIstRueckfallJeSchluessel() {
        Sprachbuch vorlage = vorlage();
        var gelesen = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    zeile: \"<gray>{zeit} {quatsch}</gray>\"",
                "    grund:",
                "      eroeffnung: \"Anfangsguthaben\""), vorlage);

        assertEquals(List.of(), gelesen.klagen(), "alle Saetze blockiert - damit entwertet"
                + " ein Update, bei dem er nichts angefasst hat, seine ganze Datei");
        assertNotNull(gelesen.buch());
        assertEquals(vorlage.wortlaut(MarkSatz.VERLAUF_ZEILE),
                gelesen.buch().wortlaut(MarkSatz.VERLAUF_ZEILE),
                "fuer DIESEN Satz gilt wieder der ausgelieferte");
        // Und die anderen wurden uebernommen - das ist die zweite Haelfte der Zusage.
        assertEquals("Anfangsguthaben",
                gelesen.buch().wortlaut(MarkSatz.VERLAUF_GRUND_EROEFFNUNG));
        assertTrue(gelesen.buch().ausDerDatei()
                .contains(MarkSatz.VERLAUF_GRUND_EROEFFNUNG.pfad()));
        assertFalse(gelesen.buch().ausDerDatei().contains(MarkSatz.VERLAUF_ZEILE.pfad()));
        assertTrue(gelesen.bericht().stream().anyMatch(zeile
                        -> zeile.contains("{quatsch}")
                        && zeile.contains("fuer diesen EINEN Satz")),
                "bekommen: " + gelesen.bericht());
    }

    @Test
    @DisplayName("18b - ein fremder Name AUS EINEM ANDEREN Satz ist ebenfalls Rueckfall")
    void fremderNameAusEinemAnderenSatzIstEbenfallsRueckfall() {
        // Der Update-Fall: Gibt ein naechstes Jar dem einen Satz sein {max} nicht mehr,
        // waehrend {max} im anderen weiterlebt, waere die Zeile des Betreibers ploetzlich
        // ein Tippfehler - und keiner seiner Saetze gaelte noch, ausgeloest von einem
        // Update, bei dem er nichts angefasst hat. Der Unterscheider "Tippfehler oder Rest
        // aus der vorigen Fassung" ist ausserdem nicht herstellbar.
        Satz mitMax = Sprachprobe.Probesatz.von("probe.mit-max", Satz.Art.SATZ, "max");
        Satz ohneMax = Sprachprobe.Probesatz.von("probe.ohne-max", Satz.Art.SATZ, "anzahl");
        List<Satz> schluessel = List.of(mitMax, ohneMax);
        Sprachbuch vorlage = Sprachprobe.buch(schluessel,
                "probe.mit-max", "<red>erlaubt sind {max}</red>",
                "probe.ohne-max", "<red>es sind {anzahl}</red>");

        var gelesen = Sprachliste.ausQuelle(quelle(
                "probe:",
                "  mit-max: \"<red>dein Rang erlaubt {max}</red>\"",
                "  ohne-max: \"<red>es sind {max}</red>\""), vorlage, schluessel);

        assertEquals(List.of(), gelesen.klagen(), "bekommen: " + gelesen.klagen());
        assertNotNull(gelesen.buch());
        assertEquals("<red>dein Rang erlaubt {max}</red>",
                gelesen.buch().wortlaut(mitMax), "dieser Satz war in Ordnung");
        assertEquals("<red>es sind {anzahl}</red>", gelesen.buch().wortlaut(ohneMax),
                "nur DIESER eine faellt zurueck");
    }

    @Test
    @DisplayName("19 - ein weggelassener Platzhalter wird uebernommen, mit Bericht")
    void fehlenderPlatzhalterWirdUebernommen() {
        var gelesen = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    zeile: \"<gray>{zeit}</gray>\""), vorlage());

        assertEquals(List.of(), gelesen.klagen(), "eine Teilmenge ist erlaubt - er"
                + " verzichtet auf einen Wert, und das ist seine Sache");
        assertEquals("<gray>{zeit}</gray>", gelesen.buch().wortlaut(MarkSatz.VERLAUF_ZEILE));
        assertTrue(gelesen.bericht().stream().anyMatch(zeile
                        -> zeile.contains("{betrag}") && zeile.contains("nennt")),
                "bekommen: " + gelesen.bericht());
    }

    @Test
    @DisplayName("20 - eine Klage tauscht GAR NICHTS")
    void eineKlageTauschtGarNichts() {
        var gelesen = Sprachliste.ausQuelle(quelle(
                "mark:",
                "  verlauf:",
                "    grund:",
                "      eroeffnung: \"\""), vorlage());

        assertFalse(gelesen.klagen().isEmpty());
        // Die Sperre, die die Verdrahtung nicht umgehen kann: uebernimm(null) wirft.
        assertNull(gelesen.buch());
    }

    @Test
    @DisplayName("21 - eine unlesbare Datei ist eine Klage und kein Wurf")
    void unlesbareDateiIstKlageUndKeinWurf() {
        var gelesen = assertDoesNotThrow(() -> Sprachliste.ausQuelle(
                "mark:\n\tverlauf: \"x\"\n", vorlage()));

        assertNull(gelesen.buch());
        assertFalse(gelesen.klagen().isEmpty());
        assertTrue(gelesen.klagen().get(0).contains("line 2")
                        || gelesen.klagen().get(0).contains("Zeile"),
                "die Zeilennummer aus der YAML-Meldung ist das Brauchbare daran,"
                        + " bekommen: " + gelesen.klagen());
        assertFalse(gelesen.klagen().get(0).contains("'reader'"),
                "SnakeYAML nennt die Quelle 'reader' - wer das liest, sucht nach einer"
                        + " Datei dieses Namens");
    }

    @Test
    @DisplayName("21b - eine Umbruchmarke im Handbalken ist eine Klage")
    void handbalkenMitUmbruchIstKlage() {
        // sendActionBar nimmt ein Component und keine Liste - die zweite Zeile
        // verschwindet stumm oder erscheint als Zeichen. Ein PROBESATZ und kein echter:
        // So ist dieser Fehlerfall schon rot zu bekommen, wenn es den Bereich noch
        // nicht gibt. Am echten Schluessel haelt ihn 21c fest.
        Satz balken = Sprachprobe.Probesatz.von("probe.balken", Satz.Art.HANDBALKEN);
        List<Satz> schluessel = List.of(balken);
        Sprachbuch vorlage = Sprachprobe.buch(schluessel,
                "probe.balken", "<red>Hier darfst du nicht bauen</red>");

        var gelesen = Sprachliste.ausQuelle(
                "probe:\n  balken: \"<red>Erste\\nZweite</red>\"\n", vorlage, schluessel);

        assertNull(gelesen.buch());
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains("probe.balken")
                        && klage.contains("Umbruchmarke")),
                "bekommen: " + gelesen.klagen());

        // In die andere Richtung: ohne Umbruch geht derselbe Satz durch.
        var heil = Sprachliste.ausQuelle(
                "probe:\n  balken: \"<red>Nicht hier</red>\"\n", vorlage, schluessel);
        assertEquals(List.of(), heil.klagen());
    }

    @Test
    @DisplayName("21d - ein Satz, den niemand als EINE Zeile holt, darf mehrzeilig sein")
    void nichtGeholterSatzDarfMehrzeiligSein() {
        // DIE GRENZE DES NEUEN RIEGELS, und sie ist Absicht: Der Aufbau eines Satzes
        // gehoert dem Betreiber. Verboten ist die Umbruchmarke nur dort, wo das Programm
        // den Satz als eine Zeile HOLT - und dieser Probesatz steht in keiner Liste.
        //
        // Ein Probesatz, der ausdruecklich NICHT Art.HANDBALKEN ist: Sonst griffe die
        // aeltere Sperre, und diese Probe waere gruen, ohne etwas ueber die neue zu
        // sagen.
        Satz zeile = Sprachprobe.Probesatz.von("probe.zeile", Satz.Art.SATZ);
        List<Satz> schluessel = List.of(zeile);
        Sprachbuch vorlage = Sprachprobe.buch(schluessel,
                "probe.zeile", "<gray>Das geht nicht</gray>");

        var gelesen = Sprachliste.ausQuelle(
                "probe:\n  zeile: \"<gray>Erste\\nZweite</gray>\"\n", vorlage,
                schluessel);

        assertEquals(List.of(), gelesen.klagen(),
                "ein Satz, den niemand als eine Zeile holt, darf mehrzeilig sein:"
                        + " bekommen " + gelesen.klagen());
        assertNotNull(gelesen.buch());
    }

    @Test
    @DisplayName("21e - eine Umbruchmarke in einem einzeilig geholten Satz ist eine"
            + " Klage")
    void einzeiligGeholterSatzMitUmbruchIstKlage() {
        // DER ZWEITE GRUND, einzeilig zu sein - und bis zum 20.11.2026 der ungeschuetzte:
        // Sprache.eineZeile WIRFT bei der zweiten Zeile, und zwar mitten im Zweig, der
        // schon sendet. Der Spieler liest dann gar nichts.
        //
        // markt.gestoert ist mit Bedacht gewaehlt: Dieser Satz steht in einem FANGZWEIG.
        // Dort verlaesst der Wurf den Fang, und aus der Meldung "die Staende sind nicht
        // lesbar" wird eine rote englische Serverzeile - der Spieler erfaehrt von der
        // Stoerung nichts und vom Fehler nur, dass etwas kaputt ist.
        //
        // Geprueft wird durch die ECHTE Schluesselliste und das ausgelieferte Buch: Am
        // Probesatz von 21d waere nicht zu sehen, dass die Liste wirklich gefragt wird.
        String mitUmbruch = "markt:\n  " + kurz(MarktSatz.GESTOERT)
                + ": \"<red>Erste\\nZweite</red>\"\n";

        var gelesen = Sprachliste.ausQuelle(mitUmbruch, Sprachprobe.ausDemJar());

        assertNull(gelesen.buch(), "eine Klage weist die ganze Datei ab - alles oder"
                + " nichts, wie bei jedem anderen Mangel");
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains(MarktSatz.GESTOERT.pfad())
                        && klage.contains("Umbruchmarke")),
                "bekommen: " + gelesen.klagen());

        // In die andere Richtung, wie bei 21b und 21c: ohne Umbruch geht derselbe Satz
        // durch. Ohne diese Haelfte waere auch eine Sperre gruen, die JEDEN Satz dieses
        // Bereichs abweist.
        String ohneUmbruch = "markt:\n  " + kurz(MarktSatz.GESTOERT)
                + ": \"<red>Nicht lesbar</red>\"\n";

        var heil = Sprachliste.ausQuelle(ohneUmbruch, Sprachprobe.ausDemJar());

        assertEquals(List.of(), heil.klagen());
    }

    @Test
    @DisplayName("21c - dieselbe Sperre am ECHTEN Handbalken der Schutzwache")
    void handbalkenDerSchutzwacheMitUmbruchIstKlage() {
        // 21b prueft die Regel an einem Probesatz und kann das auch, wenn es den
        // Bereich noch nicht gibt. Diese Probe geht dagegen durch die ECHTE
        // Schluesselliste und das ausgelieferte Buch - und sie ist der Grund, warum
        // die Zusage jetzt mehr als eine Theorie ist: Bis Bauschritt 6 trug KEINE
        // Konstante des Projekts Art.HANDBALKEN, die Sperre lief also an keinem
        // einzigen wirklich ausgelieferten Satz.
        String mitUmbruch = "wache:\n  schutz:\n    "
                + kurz(WacheSatz.SCHUTZ_WEG_UND_MAUER)
                + ": \"<red>Erste\\nZweite</red>\"\n";

        var gelesen = Sprachliste.ausQuelle(mitUmbruch, Sprachprobe.ausDemJar());

        assertNull(gelesen.buch(), "eine Klage blockiert den ganzen Tausch - sonst"
                + " waere nur dieser eine Satz zurueckgefallen");
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains(WacheSatz.SCHUTZ_WEG_UND_MAUER.pfad())
                        && klage.contains("Umbruchmarke")),
                "bekommen: " + gelesen.klagen());

        // In die andere Richtung, wie in 21b: ohne Umbruch geht derselbe Satz
        // durch. Ohne diese Haelfte waere eine Sperre, die JEDEN Handbalken
        // abweist, ebenfalls gruen.
        String ohneUmbruch = "wache:\n  schutz:\n    "
                + kurz(WacheSatz.SCHUTZ_WEG_UND_MAUER)
                + ": \"<red>Nicht hier</red>\"\n";

        var heilerBalken = Sprachliste.ausQuelle(ohneUmbruch,
                Sprachprobe.ausDemJar());

        assertEquals(List.of(), heilerBalken.klagen());
    }

    /**
     * Das letzte Stueck eines Pfades - der Name der Zeile in ihrer Ebene.
     *
     * <p>Aus der Konstante gerechnet und nicht getippt: So wird diese Probe rot,
     * wenn der Pfad umbenannt wird, statt stumm gegen einen Schluessel zu pruefen,
     * den es nicht mehr gibt.
     */
    @Test
    @DisplayName("21d - ein leerer Wachensatz ist eine Klage, ein leerer Trenner nicht")
    void leererWachensatzIstKlageLeererTrennerNicht() {
        // Die Erlaubnis selbst festgenagelt. 16b prueft die Regel an einem Probesatz,
        // und die Richtung der Auslieferung greift nachweislich - aber das
        // {@code return false} in WacheSatz liess sich auf {@code true} drehen, ohne
        // dass eine Probe rot wurde (gemessen 05.11.2026: 852 Proben, 0 rot). Dann
        // duerfen alle sieben Wachensaetze leer werden: Ein Spieler legt sich schlafen,
        // liest eine leere Chatzeile und erfaehrt erst beim naechsten Tod, dass kein
        // Spawnpunkt gesetzt wurde - die Meldung von Vanilla ist vorher abgeschaltet.
        String leer = "wache:\n  ankunft:\n    "
                + kurz(WacheSatz.ANKUNFT_KEIN_SPAWNPUNKT) + ": \"\"\n";

        var gelesen = Sprachliste.ausQuelle(leer, Sprachprobe.ausDemJar());

        assertNull(gelesen.buch(), "eine Klage blockiert den ganzen Tausch");
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains(WacheSatz.ANKUNFT_KEIN_SPAWNPUNKT.pfad())
                        && klage.contains("leer")),
                "bekommen: " + gelesen.klagen());

        // Die andere Richtung am ECHTEN Gegenstueck und nicht an einem Probesatz: Der
        // Trenner der Reiseziele DARF leer bleiben, er wird sogar als zwei Leerzeichen
        // ausgeliefert. Eine Sperre, die JEDES leere Blatt abweist, waere hier rot -
        // und ohne diese Haelfte waere der Riegel oben nicht von einer Sperre gegen
        // alles zu unterscheiden.
        String trennerLeer = "warp:\n  "
                + kurz(ReiseSatz.WARP_ZIELE_TRENNER) + ": \"\"\n";

        var mitTrenner = Sprachliste.ausQuelle(trennerLeer,
                Sprachprobe.ausDemJar());

        assertEquals(List.of(), mitTrenner.klagen(), "der Trenner traegt LEER_ERLAUBT"
                + " und darf leer bleiben");
    }

    @Test
    @DisplayName("21e - ein leerer Bundsatz ist eine Klage")
    void leererBundsatzIstKlage() {
        // Dasselbe Loch wie bei WacheSatz vor 21d, einen Bauschritt spaeter:
        // Das {@code return false} in BundSatz liess sich auf {@code true}
        // drehen, ohne dass eine Probe rot wurde. Dann darf der Betreiber
        // stand.kopf leeren, und ein Spieler bekommt auf /freimarken eine leere
        // Chatzeile - er sieht, dass etwas geschieht, aber nicht was. Bei einer
        // leeren Befehlsbeschreibung steht in /help nichts neben dem Befehl.
        String leer = "stand:\n  "
                + kurz(BundSatz.STAND_KOPF) + ": \"\"\n";

        var gelesen = Sprachliste.ausQuelle(leer, Sprachprobe.ausDemJar());

        assertNull(gelesen.buch(), "eine Klage blockiert den ganzen Tausch");
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains(BundSatz.STAND_KOPF.pfad())
                        && klage.contains("leer")),
                "bekommen: " + gelesen.klagen());
    }

    @Test
    @DisplayName("21f - ein Beruf, den die Vorlage nicht kennt, bekommt hier sein Wort")
    void eigenerBerufsnameWirktUEBERNOMMEN() {
        // Die EINZIGE offene Familie dieses Plugins. Jeder andere Satz ist eine Konstante
        // in einer der zwoelf Bereichsaufzaehlungen, und die Vorlage muss ihn tragen. Welche
        // BERUFE es gibt, entscheidet aber die config.yml - der Betreiber darf dort einen
        // eintragen, und dann braucht er hier eine Zeile, die die Vorlage nicht kennt.
        //
        // Ohne diese Probe waere das nicht gesichert: Der Leser der Betreiberdatei
        // meldete die Zeile als "gehoert zu keinem Satz dieses Plugins", der Start
        // verweigerte sich wegen des fehlenden Wortes, und der Betreiber koennte seinen
        // eigenen Beruf nie benennen.
        String eigen = "beruf:\n  name:\n    holzknecht: \"Holzknecht\"\n";

        var gelesen = Sprachliste.ausQuelle(eigen, Sprachprobe.ausDemJar());

        assertEquals(List.of(), gelesen.klagen(), "bekommen: " + gelesen.klagen());
        assertNotNull(gelesen.buch());
        assertEquals("Holzknecht",
                gelesen.buch().wortlaut(new Berufsname("holzknecht")));
        // Im Bericht steht sie unter "deine" - das ist richtig und gewollt. Was NICHT
        // dastehen darf, ist der Satz ueber eine Zeile, die zu keinem Satz gehoert: Genau
        // den bekam der Betreiber vor der offenen Familie.
        assertTrue(gelesen.bericht().stream().noneMatch(z
                        -> z.contains("gehoert zu keinem Satz")),
                "bekommen: " + gelesen.bericht());
    }

    @Test
    @DisplayName("21g - ein Berufsname mit Farbtag ist eine Klage")
    void berufsnameMitFarbtagIstKlage() {
        // Ein Name wird in andere Saetze EINGESETZT - in die Liste, in den Stand, in jede
        // Zusage und jede Absage. Ein Tag darin ueberschriebe die Farbe der Zeile, in der
        // er landet, und zwar je Zeile anders. Darum ist er Art.WORT, und das muss auch
        // fuer die offene Familie gelten: Sie laeuft nicht durch die Schleife ueber
        // Sprachschluessel.alle(), also waere sie ohne diese Probe die einzige
        // ungepruefte Zeile der Datei.
        String bunt =
                "beruf:\n  name:\n    bergmann: \"<gold>Bergmann</gold>\"\n";

        var gelesen = Sprachliste.ausQuelle(bunt, Sprachprobe.ausDemJar());

        assertNull(gelesen.buch(), "eine Klage blockiert den ganzen Tausch");
        assertTrue(gelesen.klagen().stream().anyMatch(klage
                        -> klage.contains("beruf.name.bergmann")),
                "bekommen: " + gelesen.klagen());
    }

    @Test
    @DisplayName("21h - ein Schluessel, den es als Beruf nie geben kann, gehoert zu keinem Satz")
    void unmoeglicherBerufsnameGehoertZuKeinemSatz() {
        // Die Familie prueft auch den REST hinter der Vorsilbe, und zwar mit derselben
        // Regel, die der Leser der config.yml anwendet. Sonst waere beruf.name.Bergmann
        // ein gueltiger Pfad fuer einen Beruf, den es nie geben kann - eine Zeile, die
        // nicht wirkt, und niemand sagt es.
        String gross = "beruf:\n  name:\n    Bergmann: \"Bergmann\"\n";

        var gelesen = Sprachliste.ausQuelle(gross, Sprachprobe.ausDemJar());

        assertEquals(List.of(), gelesen.klagen(), "keine Klage - die Zeile wirkt nur"
                + " nicht: " + gelesen.klagen());
        assertTrue(gelesen.bericht().stream().anyMatch(z
                        -> z.contains("beruf.name.Bergmann")
                        && z.contains("gehoert zu keinem Satz")),
                "bekommen: " + gelesen.bericht());
    }

    private static String kurz(Satz satz) {
        String pfad = satz.pfad();
        return pfad.substring(pfad.lastIndexOf('.') + 1);
    }

    @Test
    @DisplayName("21i - eine Chatzeile ohne Pflichtmarke faellt zurueck, die anderen Zeilen gelten")
    void ohnePflichtmarkeGiltDieVorlage() {
        // Der Fall, gegen den die Pflichtmarke gebaut ist: Ein Betreiber schreibt die
        // Chatzeile um und laesst {nachricht} weg. Ohne den Riegel galte seine Zeile, und
        // JEDE Nachricht eines geschmueckten Spielers verschwaende - nur sein Name stuende
        // im Chat. Der Weg ist ueber die getippte Datei (ausQuelle), damit auch geprueft
        // ist, dass er die Zeile ueberhaupt setzen KANN.
        Sprachbuch vorlage = vorlage();
        var gelesen = Sprachliste.ausQuelle(quelle(
                "kosmetik:",
                "  anzeige:",
                "    chat: \"{titel}\\\\<{name}>\"",
                "    kopf: \"<gedaempft>{titel}</gedaempft>\""), vorlage);

        assertEquals(List.of(), gelesen.klagen(), "eine fehlende Pflichtmarke haelt nicht"
                + " die ganze Datei auf: " + gelesen.klagen());
        assertNotNull(gelesen.buch());
        assertEquals(vorlage.wortlaut(KosmetikSatz.ANZEIGE_CHAT),
                gelesen.buch().wortlaut(KosmetikSatz.ANZEIGE_CHAT),
                "fuer DIESEN Satz gilt wieder der ausgelieferte");
        assertFalse(gelesen.buch().ausDerDatei()
                .contains(KosmetikSatz.ANZEIGE_CHAT.pfad()));
        assertEquals("<gedaempft>{titel}</gedaempft>",
                gelesen.buch().wortlaut(KosmetikSatz.ANZEIGE_KOPF),
                "die andere Zeile derselben Datei gilt");
        assertTrue(gelesen.bericht().stream().anyMatch(zeile
                        -> zeile.contains(KosmetikSatz.ANZEIGE_CHAT.pfad())
                        && zeile.contains("{nachricht}")
                        && zeile.contains("fuer diesen EINEN Satz")),
                "bekommen: " + gelesen.bericht());
    }

    @Test
    @DisplayName("21j - mit beiden Pflichtmarken gilt die eigene Chatzeile, auch ohne Titel")
    void mitPflichtmarkenGiltDieEigeneZeile() {
        // DIE GEGENRICHTUNG: {titel} ist KEINE Pflicht - wer keinen Titel im Chat will,
        // laesst ihn weg, und das ist seine Sache. Gilt die Zeile hier nicht, waere der
        // Riegel zu weit und naehme dem Betreiber den Aufbau.
        var gelesen = Sprachliste.ausQuelle(quelle(
                "kosmetik:",
                "  anzeige:",
                "    chat: \"\\\\<{name}> {nachricht}\""), vorlage());

        assertEquals(List.of(), gelesen.klagen(), "bekommen: " + gelesen.klagen());
        assertEquals("\\<{name}> {nachricht}",
                gelesen.buch().wortlaut(KosmetikSatz.ANZEIGE_CHAT));
        assertTrue(gelesen.buch().ausDerDatei().contains(KosmetikSatz.ANZEIGE_CHAT.pfad()));
        assertTrue(gelesen.bericht().stream().anyMatch(zeile
                        -> zeile.contains("{titel}") && zeile.contains("gilt trotzdem")),
                "der weggelassene Titel wird berichtet, die Zeile gilt: "
                        + gelesen.bericht());
    }

    @Test
    @DisplayName("21k - nur Chatzeile, Tablistenzeile und Stadtrueckfrage haben Pflichtmarken, und jede ist ein Platzhalter")
    void pflichtmarkenSindPlatzhalter() {
        // Eine Pflichtmarke, die kein Platzhalter ist, koennte keine Zeile je erfuellen -
        // jede eigene Zeile fiele zurueck, und der Betreiber wuesste nicht, warum. Die
        // Liste ist ausdruecklich: Kommt eine Pflicht dazu oder faellt eine weg, wird
        // diese Probe rot [R2: Tablistenzeile K5-G5, Stadtrueckfrage K4-G4].
        java.util.Map<String, java.util.Set<String>> mitPflicht = new java.util.TreeMap<>();
        for (Satz satz : Sprachschluessel.alle()) {
            if (!satz.pflicht().isEmpty()) {
                mitPflicht.put(satz.pfad(), satz.pflicht());
            }
            assertTrue(satz.platzhalter().containsAll(satz.pflicht()),
                    satz.pfad() + " verlangt " + satz.pflicht() + " und bietet nur "
                            + satz.platzhalter());
        }
        assertEquals(java.util.Map.of(
                "kosmetik.anzeige.chat", java.util.Set.of("name", "nachricht"),
                "kosmetik.anzeige.tabliste", java.util.Set.of("name"),
                "kosmetik.frage-stadt", java.util.Set.of("posten", "stadt")), mitPflicht);
    }

    @Test
    @DisplayName("21l - eine Stadtrueckfrage ohne {stadt} oder {posten} faellt zurueck, mit beiden gilt sie")
    void stadtrueckfrageOhnePflichtmarke() {
        // [R2, K4-G4] {posten} und {stadt} bilden den Befehl, der Stadtschmuck kauft. Ohne
        // {stadt} fragte jedes "bestaetigen" nur neu - mit derselben Zeile ohne Stadt, eine
        // Schleife, und der Schmuck waere still unkaufbar. Ueber die getippte Datei, damit
        // auch geprueft ist, dass der Betreiber die Zeile setzen KANN.
        Sprachbuch vorlage = vorlage();
        for (String ohne : List.of("stadt", "posten")) {
            String zeile = ohne.equals("stadt")
                    ? "{name} kostet {preis}. Kaufen: /mark muenzhaus kaufen {posten} bestaetigen"
                    : "{name} kostet {preis}. Kaufen: bestaetigen {stadt}";
            var gelesen = Sprachliste.ausQuelle(quelle(
                    "kosmetik:",
                    "  frage-stadt: \"" + zeile + "\""), vorlage);

            assertEquals(List.of(), gelesen.klagen(), ohne + ": " + gelesen.klagen());
            assertEquals(vorlage.wortlaut(KosmetikSatz.FRAGE_STADT),
                    gelesen.buch().wortlaut(KosmetikSatz.FRAGE_STADT),
                    "ohne {" + ohne + "} gilt der ausgelieferte Satz");
            assertTrue(gelesen.bericht().stream().anyMatch(bericht
                            -> bericht.contains(KosmetikSatz.FRAGE_STADT.pfad())
                            && bericht.contains("{" + ohne + "}")
                            && bericht.contains("fuer diesen EINEN Satz")),
                    ohne + ", bekommen: " + gelesen.bericht());
        }

        // DIE GEGENRICHTUNG: Mit beiden gilt die eigene Zeile - auch ohne {art} und
        // {danach}, die keine Pflicht sind.
        var gelesen = Sprachliste.ausQuelle(quelle(
                "kosmetik:",
                "  frage-stadt: \"{name} kostet {preis}. /mark muenzhaus kaufen {posten}"
                        + " bestaetigen {stadt}\""), vorlage);
        assertEquals(List.of(), gelesen.klagen(), "bekommen: " + gelesen.klagen());
        assertEquals("{name} kostet {preis}. /mark muenzhaus kaufen {posten} bestaetigen"
                + " {stadt}", gelesen.buch().wortlaut(KosmetikSatz.FRAGE_STADT));
    }

    @Test
    @DisplayName("21m - eine Tablistenzeile ohne {name} faellt zurueck, ohne {titel} gilt sie")
    void tablistenzeileOhneName() {
        // [R2, K5-G5] Ohne {name} stuende fuer jeden Geschmueckten nur sein Titel in der
        // Liste der Anwesenden - niemand wuesste, wer da ist. {titel} ist keine Pflicht:
        // Wer den Titel nicht in der Liste will, laesst ihn weg.
        Sprachbuch vorlage = vorlage();
        var ohneName = Sprachliste.ausQuelle(quelle(
                "kosmetik:",
                "  anzeige:",
                "    tabliste: \"{titel}\""), vorlage);
        assertEquals(List.of(), ohneName.klagen(), "bekommen: " + ohneName.klagen());
        assertEquals(vorlage.wortlaut(KosmetikSatz.ANZEIGE_TABLISTE),
                ohneName.buch().wortlaut(KosmetikSatz.ANZEIGE_TABLISTE),
                "ohne {name} gilt der ausgelieferte Satz");
        assertTrue(ohneName.bericht().stream().anyMatch(bericht
                        -> bericht.contains(KosmetikSatz.ANZEIGE_TABLISTE.pfad())
                        && bericht.contains("{name}")
                        && bericht.contains("fuer diesen EINEN Satz")),
                "bekommen: " + ohneName.bericht());

        var ohneTitel = Sprachliste.ausQuelle(quelle(
                "kosmetik:",
                "  anzeige:",
                "    tabliste: \"{name}\""), vorlage);
        assertEquals(List.of(), ohneTitel.klagen(), "bekommen: " + ohneTitel.klagen());
        assertEquals("{name}", ohneTitel.buch().wortlaut(KosmetikSatz.ANZEIGE_TABLISTE),
                "mit {name} gilt die eigene Zeile, auch ohne Titel");
    }
}
