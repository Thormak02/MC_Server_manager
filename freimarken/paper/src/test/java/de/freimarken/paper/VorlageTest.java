package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Wirtschaftswerte;
import java.io.StringReader;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;

/**
 * Die ausgelieferte Datei gegen den Vertrag - in BEIDE Richtungen.
 *
 * <p>Der Vertrag steht wortlos in Java ({@link Satz}), der Wortlaut nur in der Ressource.
 * Darum vergleicht diese Probe zwei UNABHAENGIGE Quellen und ist nicht selbstbezueglich:
 * Wer beim Abschreiben einem Satz seinen {@code {betrag}} wegnimmt, bekommt eine rote
 * Probe. Haette der Vertrag mit dem Text gewandert - also die Platzhaltermenge aus dem
 * ausgelieferten Satz gelesen -, waere genau diese Fehlerklasse unpruefbar.
 */
class VorlageTest {

    /** Jeder Pfad der ausgelieferten Vorlage auf seinen Wert, mit Zeilennummer. */
    private static Map<String, String> zeilenDerVorlage() {
        Map<String, String> gefunden = new java.util.LinkedHashMap<>();
        Node wurzel = new Yaml().compose(new StringReader(Sprachprobe.vorlagentext()));
        assertNotNull(wurzel, "die ausgelieferte Vorlage ist leer");
        sammle("", wurzel, gefunden);
        return gefunden;
    }

    private static void sammle(String pfad, Node knoten, Map<String, String> hinein) {
        if (knoten instanceof MappingNode abbildung) {
            for (NodeTuple paar : abbildung.getValue()) {
                ScalarNode name = (ScalarNode) paar.getKeyNode();
                String voll = pfad.isEmpty() ? name.getValue()
                        : pfad + "." + name.getValue();
                sammle(voll, paar.getValueNode(), hinein);
            }
            return;
        }
        hinein.put(pfad, knoten instanceof ScalarNode wert ? wert.getValue() : null);
    }

    @Test
    @DisplayName("1 - jeder Schluessel in Java hat eine Zeile in der Ressource")
    void jederSchluesselStehtInDerVorlage() {
        // assertNotNull auf die Ressource und nicht assumeTrue: Eine fehlende Vorlage ist
        // ein Bauunfall, und eine uebersprungene Probe faellt niemandem auf.
        assertNotNull(Sprachliste.class.getResourceAsStream("/" + Sprachliste.VORLAGE),
                Sprachliste.VORLAGE + " liegt nicht in der Jar");
        Map<String, String> vorlage = zeilenDerVorlage();
        List<String> fehlen = new ArrayList<>();
        for (Satz satz : Sprachschluessel.alle()) {
            for (String pfad : satz.pfade()) {
                if (!vorlage.containsKey(pfad)) {
                    fehlen.add(pfad);
                }
            }
        }
        assertEquals(List.of(), fehlen, "ohne Zeile in " + Sprachliste.VORLAGE);
        // Und derselbe Weg, den der Server geht: ausDemJar wirft bei jedem Mangel.
        assertDoesNotThrow(Sprachprobe::ausDemJar);
    }

    @Test
    @DisplayName("2 - keine Zeile in der Ressource ohne Schluessel in Java")
    void keineZeileOhneSchluessel() {
        List<String> ueberzaehlig = new ArrayList<>();
        for (String pfad : zeilenDerVorlage().keySet()) {
            // DIE FARBWELT IST KEIN SATZ [21.11.2026]: Der Block farben: traegt Werte,
            // keine Worte - acht Zeilen, die der Leser VOR den Saetzen aus dem
            // Knotenbaum nimmt. Geprueft wird er von Probe 2b, und zwar strenger als
            // hier: dort muss er GENAU die acht Rollen tragen, hier wuerde eine
            // neunte durchlaufen.
            if (pfad.startsWith(Farbtafel.PFAD + ".")) {
                continue;
            }
            if (Sprachschluessel.zuPfad(pfad) == null) {
                ueberzaehlig.add(pfad);
            }
        }
        assertEquals(List.of(), ueberzaehlig, "gehoert zu keinem Satz dieses Plugins -"
                + " beim Abschreiben vertippt, oder der Schluessel fehlt in Java");
    }

    @Test
    @DisplayName("2b - der Block farben: traegt GENAU die acht Rollen, mit Wert")
    void farbblockTraegtGenauDieRollen() {
        // DER PREIS DAFUER, dass Probe 2 den Block durchlaesst: Hier wird er genauer
        // geprueft als jeder Satz. Eine fehlende Rolle waere ein Satz ohne Farbe im
        // Chat, eine ueberzaehlige eine Zeile, die der Betreiber setzt und die nichts
        // tut - und beides faellt sonst nirgends auf: Der Leser traegt Fehlendes still
        // aus der Vorgabe nach, und genau dafuer ist er da.
        var gefunden = new java.util.TreeMap<String, String>();
        for (var eintrag : zeilenDerVorlage().entrySet()) {
            if (eintrag.getKey().startsWith(Farbtafel.PFAD + ".")) {
                gefunden.put(eintrag.getKey()
                        .substring(Farbtafel.PFAD.length() + 1), eintrag.getValue());
            }
        }

        assertEquals(new java.util.TreeSet<>(Farbtafel.ROLLEN), gefunden.keySet(),
                "die ausgelieferte Datei muss JEDE Rolle der Farbwelt nennen - und keine"
                        + " andere. Fehlt eine, faellt sie still auf die Vorgabe zurueck"
                        + " und der Betreiber findet sie nicht; steht eine zu viel,"
                        + " aendert er eine Zeile, die nichts tut.");

        // UND DER WERT MUSS DER AUSGELIEFERTE SEIN. Ohne diese Haelfte stuende in der
        // Datei eine Farbe und im Programm eine andere - und die Vorgabe des Programms
        // gilt genau dann, wenn der Betreiber die Zeile WEGLAESST. Zwei verschiedene
        // Vorgaben sind der Fall, den niemand nachrechnet.
        for (String rolle : Farbtafel.ROLLEN) {
            assertEquals(Farbtafel.wieInDerDatei(Farbtafel.VORGABE.wert(rolle)),
                    gefunden.get(rolle),
                    rolle + " steht in der Datei anders als in Farbtafel.VORGABE");
        }
    }

    @Test
    @DisplayName("3 - die Platzhalter der Vorlage und der Vertrag stimmen ueberein")
    void platzhalterStimmenMitDemVertrag() {
        Map<String, String> vorlage = zeilenDerVorlage();
        List<String> maengel = new ArrayList<>();
        for (Satz satz : Sprachschluessel.alle()) {
            Set<String> genannt = new TreeSet<>();
            for (String pfad : satz.pfade()) {
                String wert = vorlage.get(pfad);
                if (wert == null) {
                    continue;
                }
                Matcher treffer = Sprachliste.MARKE.matcher(wert);
                while (treffer.find()) {
                    genannt.add(treffer.group(1));
                    if (!satz.platzhalter().contains(treffer.group(1))) {
                        maengel.add(pfad + " nennt {" + treffer.group(1) + "}, der"
                                + " Vertrag nicht");
                    }
                }
            }
            for (String vertraglich : new TreeSet<>(satz.platzhalter())) {
                if (!genannt.contains(vertraglich)) {
                    // Das ist die Probe, die rot wird, wenn ein Satz beim Abschreiben
                    // seinen Betrag verliert.
                    maengel.add(satz.pfad() + ": der Vertrag bietet {" + vertraglich
                            + "}, keine Form nennt ihn");
                }
            }
        }
        assertEquals(List.of(), maengel);
    }

    @Test
    @DisplayName("4 - die Zeichenwache auf der ausgelieferten Datei selbst")
    void zeichenwacheAufDerVorlage() {
        List<String> klagen = new ArrayList<>();
        zeilenDerVorlage().forEach((pfad, wert) -> {
            if (wert == null) {
                klagen.add(pfad + " ist kein Text");
                return;
            }
            String klage = Sprachliste.zeichenklage(pfad, 0, wert);
            if (klage != null) {
                klagen.add(klage);
            }
        });
        assertEquals(List.of(), klagen);
        // Und die andere Haelfte derselben Regel: Der Trenner U+00B7 ist ausdruecklich
        // ERLAUBT. Gemessen kommt er 18-mal in FreimarkenPlugin und ParzellenBefehle vor,
        // also traegt ihn spaetestens der Bauschritt von /freimarken - und waere er
        // verboten, liesse sich kein einziger dieser Saetze mehr abschreiben. Solange
        // kein ausgelieferter Satz ihn traegt, sichert die Schleife darueber diese Haelfte
        // nicht zu.
        assertNull(Sprachliste.zeichenklage("probe.trenner", 0,
                        "<gray>/parzelle " + (char) 0xb7 + " /mark</gray>"),
                "der Trenner U+00B7 muss erlaubt bleiben");
        assertNotNull(Sprachliste.zeichenklage("probe.umlaut", 0,
                        "<gray>Gr" + (char) 0xfc + "ndung</gray>"),
                "ein Umlaut muss fallen - ae, oe, ue, ss schreiben");
    }

    @Test
    @DisplayName("5 - jedes Tag der Vorlage ist erlaubt und geschlossen")
    void jedesTagErlaubtUndGeschlossen() {
        Map<String, String> vorlage = zeilenDerVorlage();
        List<String> klagen = new ArrayList<>();
        for (Satz satz : Sprachschluessel.alle()) {
            if (satz.art() == Satz.Art.WORT || satz.art() == Satz.Art.MUSTER) {
                continue;
            }
            for (String pfad : satz.pfade()) {
                String klage = Sprachliste.tagklage(pfad, 0, vorlage.get(pfad));
                if (klage != null) {
                    klagen.add(klage);
                }
            }
        }
        assertEquals(List.of(), klagen);
    }

    @Test
    @DisplayName("6 - ein gezaehlter Satz hat beide Formen, und die Regel greift")
    void jederGezaehlteHatBeideFormen() {
        Map<String, String> vorlage = zeilenDerVorlage();
        List<String> maengel = new ArrayList<>();
        for (Satz satz : Sprachschluessel.alle()) {
            if (satz.art() != Satz.Art.GEZAEHLT) {
                continue;
            }
            for (String form : List.of(".eins", ".viele")) {
                if (!vorlage.containsKey(satz.pfad() + form)) {
                    maengel.add(satz.pfad() + form + " fehlt");
                }
            }
        }
        assertEquals(List.of(), maengel);
        // Die Regel selbst, an einem eigenen Schluessel: Solange kein ausgelieferter Satz
        // gezaehlt ist, haette die Schleife darueber nichts zugesichert - und eine gruene
        // Probe, die nichts geprueft hat, ist schlimmer als eine rote.
        Satz gezaehlt = Sprachprobe.Probesatz.von("probe.gezaehlt", Satz.Art.GEZAEHLT,
                "max");
        Sprachbuch vorbild = Sprachprobe.buch(List.of(gezaehlt),
                "probe.gezaehlt.eins", "<red>eine {max}</red>",
                "probe.gezaehlt.viele", "<red>viele {max}</red>");
        var halb = Sprachliste.ausQuelle("probe:\n  gezaehlt:\n    eins: \"<red>nur eine"
                + " {max}</red>\"\n", vorbild, List.of(gezaehlt));
        assertNull(halb.buch(), "eine halbe Mehrzahl darf nichts tauschen");
        assertTrue(halb.klagen().stream().anyMatch(k -> k.contains("probe.gezaehlt")
                        && k.contains("nur die Form eins")),
                "Klage erwartet, bekommen: " + halb.klagen());
    }

    @Test
    @DisplayName("7 - ein Wort und ein Muster tragen kein Farbtag")
    void wortUndMusterOhneTag() {
        Map<String, String> vorlage = zeilenDerVorlage();
        List<String> maengel = new ArrayList<>();
        for (Satz satz : Sprachschluessel.alle()) {
            if (satz.art() != Satz.Art.WORT && satz.art() != Satz.Art.MUSTER) {
                continue;
            }
            for (String pfad : satz.pfade()) {
                String wert = String.valueOf(vorlage.get(pfad));
                if (wert.indexOf('<') >= 0) {
                    // Ein eingesetzter Wert ist ein Blatt - ein Tag darin stuende dem
                    // Spieler woertlich im Chat.
                    maengel.add(pfad + " traegt eine spitze Klammer: " + wert);
                }
            }
        }
        assertEquals(List.of(), maengel);
        assertTrue(Sprachschluessel.alle().stream()
                        .anyMatch(satz -> satz.art() == Satz.Art.WORT),
                "ohne einen einzigen Art.WORT wuerde diese Probe nichts zusichern");
    }

    @Test
    @DisplayName("8 - jedes Zeitmuster der Vorlage uebersetzt ohne Wurf")
    void musterUebersetzenOhneWurf() {
        Sprachbuch buch = Sprachprobe.ausDemJar();
        int geprueft = 0;
        for (Satz satz : Sprachschluessel.alle()) {
            if (satz.art() != Satz.Art.MUSTER) {
                continue;
            }
            geprueft++;
            var form = buch.muster(satz);
            assertNotNull(form, satz.pfad());
            // Nicht nur uebersetzt, sondern auch angewandt: Ein Muster kann uebersetzen
            // und beim ersten Formatieren trotzdem werfen, wenn es ein Feld verlangt, das
            // ein ZonedDateTime nicht hat.
            assertDoesNotThrow(() -> form.format(ZonedDateTime.now()), satz.pfad());
        }
        assertTrue(geprueft > 0, "ohne ein einziges Muster sichert diese Probe nichts zu");
    }

    @Test
    @DisplayName("9 - ALLE Bereiche stehen im Verzeichnis")
    void alleBereicheStehenImVerzeichnis() {
        // MietSatz ist der zwoelfte - und der ZWEITE Bereich desselben Befehls: Er und
        // LadenSatz schreiben beide Pfade unter laden., damit der Betreiber unter dem
        // Befehl sucht, den er tippt, und trotzdem zwei Haende nie dieselbe Datei teilen.
        // Berufsname steht mit Absicht NICHT dabei: Es ist kein Bereich, sondern eine
        // offene Familie - es gibt einen Schluessel je Beruf der config.yml, und diese
        // Liste verlangt, dass jeder Satz in der ausgelieferten Vorlage steht.
        Set<String> erwartet = new LinkedHashSet<>(List.of("BundSatz", "MarkSatz",
                "ParzellenSatz", "AnfragenSatz", "SpielzeitSatz", "ReiseSatz",
                "WacheSatz", "BerufSatz", "MarktSatz", "BonusSatz", "LadenSatz",
                "MietSatz",
                // Plan 7.4 ist der DREIZEHNTE Bereich - der erste, der nicht zu einem
                // Befehl gehoert: Seine Saetze kommen von einem beschriebenen Schild und
                // von einer Hand an einem fremden Block, nicht von einem getippten Wort.
                "ShopSatz",
                // Das Blockbuch ist der VIERZEHNTE - und der erste, dessen Saetze nicht
                // einem Spieler etwas ueber sein eigenes Tun sagen, sondern einem
                // Moderator etwas ueber das Tun eines anderen. Darum traegt er eigene
                // Zeilensaetze fuer den ABGEWIESENEN Versuch: Der soll sich im ganzen
                // Bild unterscheiden, nicht nur in einem eingesetzten Wort.
                "BlockSatz",
                // Die Freie Truhe ist der FUENFZEHNTE - und der erste, dessen Saetze an
                // einer Kiste haengen, die niemandem gehoert. Er traegt darum zwei Paare
                // mit zwei Blickwinkeln: mit Deckel eine Zahl, ohne Deckel ein eigener
                // Satz, und beim Schliessen eine Zeile fuer das, was mitkommt, und eine
                // fuer das, was dableibt.
                "TruheSatz", "FreistadtSatz",
                // Die Meerinseln sind der SIEBZEHNTE - und der erste Bereich, dessen
                // Besitz nicht in einer gebauten Stadt liegt. Fuenf seiner Saetze
                // dienen ZWEI Zweigen: Was an einer Stelle liegt, ist dieselbe
                // Auskunft, ob man danach fragt oder ob sie eine Absage begruendet.
                "WerderSatz",
                // Der achtzehnte: Wolkenwerder. Ein eigener Bereich und keine Zeilen bei
                // WerderSatz, obwohl beide Welten Inseln vergeben - dort KAUFT man die,
                // auf der man steht, hier bekommt man eine zugeteilt, und sie kostet
                // nichts.
                "WolkeSatz", "RangSatz",
                // Schritt 13 Teil B: das Hauptmenue, die Regeln und die
                // Befehlsliste. Die Regeln sind der erste Bereich, dessen Text in einem
                // FENSTER steht und nicht im Chat - und der erste mit einem Satz, der
                // ausdruecklich mehrzeilig sein darf.
                "MenueSatz", "RegelnSatz", "HilfeSatz", "AnmeldeSatz",
                "RundgangSatz", "WegSatz", "LotterieSatz", "WettbewerbSatz", "TerminSatz",
                "ChronikSatz",
                // Schritt 16a Teil A: die Saetze von /team.
                "TeamSatz",
                // Schritt 16a Teil C: die Saetze von /melden und /meldung.
                "MeldeSatz", "StrafSatz",
                // Schritt 16a Teil D: die Saetze von /einsehen. Der erste
                // Bereich, dessen wichtigster Satz eine ABSAGE ist: Ein Klick,
                // der nichts tut, sieht aus wie ein Fehler des Servers.
                "EinsichtSatz", "PortalSatz",
                // Schritt 17: die Saetze von /verknuepfen.
                "VerknuepfSatz",
                // Plan 12b.7: die Saetze von /gutschein.
                "GutscheinSatz",
                // Plan 7.3: der direkte Handel.
                "HandelSatz",
                // Plan 15 Zeile 18a: die Kosmetik im Muenzhaus - ein eigener Bereich unter
                // dem Befehl /mark muenzhaus, weil sie Besitz ist und kein Gegenstand.
                "KosmetikSatz", "FundSatz", "RennSatz",
                // 06.12.2026: die Saetze von /jagd, der Schnitzeljagd.
                "JagdSatz",
                // 08.12.2026 (Bahn C, Teil 8 M2): die Mitgliedschaft im Spiel.
                "MitgliedSatz",
                // 07.12.2026: /spenden und /bundesprojekt.
                "SpendenSatz",
                // 09.12.2026, D12: die Gedenktafeln.
                "GedenkSatz",
                // 11.12.2026, D40: Werbebremse und Zweitkonten.
                "SchutzSatz",
                // 08.12.2026, B2: /haus, die Hausmiete.
                "HausSatz",
                // 11.12.2026, B39: /heirat und der Pfarrer.
                "HeiratSatz",
                // 09.12.2026, C5: der Stall.
                // 09.12.2026, E12: das Stadtmenue.
                "StadtmenueSatz",
                "StallSatz", "SchmiedSatz",
                // 09.12.2026, A6: die Wappenrolle.
                "WappenSatz",
                // 09.12.2026, A9: das Auftragsbrett.
                "AuftragSatz",
                // 10.12.2026, A23: die Stiftertafel.
                "StiftertafelSatz",
                // 10.12.2026, A31: die Verbrauchsware.
                "VorratSatz",
                // 12.12.2026, H44b: die Auktion.
                "AuktionSatz",
                // 11.12.2026, A39: die Buendnisse.
                "BuendnisSatz",
                // 11.12.2026, F40: Grenze je Chunk und /freimarken boden.
                "ChunkgrenzeSatz", "BodennachzugSatz",
                // 13.12.2026, R49 Bahn D: der Farmschutz beim Entstehen und beim Dorf.
                "FarmwesenSatz", "DorfschutzSatz",
                // 11.12.2026, E40: die Drachenfluege.
                "DrachenSatz",
                // 12.12.2026, Q45: die Gegner.
                "GegnerSatz",
                // 13.12.2026, V45: die Hochwald-Sicherung.
                "HochwaldSatz",
                // 13.12.2026, R49 E: der Pflanzenschutz.
                "PflanzenschutzSatz",
                // 13.12.2026, R49 Bahn C: der Farmschutz-Kern (Ertrag, Dichte, Herkunft).
                "FarmschutzSatz",
                // 13.12.2026, R49 Bahn G: die Ueberfaelle.
                "UeberfallSatz",
                // 19.12.2026, R56 J56: die Auskunft (/frage).
                "KiSatz",
                // 24.12.2026: die Nachricht zum Shop-Kauf.
                "GeschenkSatz",
                "FehlerSatz",
                // 23.12.2026, R61b: die Ankunftshaeuser.
                "AnkunftsSatz"));
        Set<String> gefuehrt = new LinkedHashSet<>();
        Sprachschluessel.bereiche().forEach(bereich ->
                gefuehrt.add(bereich.getSimpleName()));
        // assertEquals auf die Menge und nicht contains: Rot auch dann, wenn ein Bereich
        // doppelt oder ein unerwarteter dabei ist.
        assertEquals(erwartet, gefuehrt);
    }

    @Test
    @DisplayName("10 - die Querverweiszeile nennt den echten Pfad der Rangwerbung")
    void rangWerbungVerweistAufDenEchtenPfad() {
        // Die KONSTANTE und nicht ein Text im Kommentar: So wird bei jeder Umbenennung in
        // core diese Probe rot, statt dass die Zeile in der Vorlage stumm falsch wird.
        assertTrue(Sprachprobe.vorlagentext().contains(Wirtschaftswerte.PFAD_RANG_WERBUNG),
                Sprachliste.VORLAGE + " muss auf " + Wirtschaftswerte.PFAD_RANG_WERBUNG
                        + " verweisen - sonst greppt ein Betreiber dort und findet nichts");
    }

    @Test
    @DisplayName("10b - die eigene Datei wird LEER ausgeliefert")
    void dieEigeneDateiIstLeerAusgeliefert() {
        assertNotNull(Sprachliste.class.getResourceAsStream("/" + Sprachliste.DATEI),
                Sprachliste.DATEI + " liegt nicht in der Jar");
        Node wurzel = new Yaml().compose(new StringReader(Sprachprobe.eigenertext()));
        // Die tragende Voraussetzung des ganzen Geruests: Stuende ein Satz darin, friert
        // saveResource(DATEI, false) ihn auf jedem frischen Server fuer immer ein, und der
        // gemessene Befund "16 von 42 Schluesseln fehlen und wirken trotzdem" kehrt
        // wieder. Gemessen, dass es pruefbar ist: compose auf eine Datei mit nur
        // Kommentaren gibt null.
        assertTrue(wurzel == null || (wurzel instanceof MappingNode leer
                        && leer.getValue().isEmpty()),
                Sprachliste.DATEI + " muss leer ausgeliefert werden, gefunden: " + wurzel);
    }

    @Test
    @DisplayName("10c - das Escape-Beispiel des Kopfes haelt, was es verspricht")
    void escapeBeispielDesKopfesTraegt() {
        String quelle = hinter("BEISPIEL ESCAPE: ");
        String versprochen = hinter("BEISPIEL LIEST: ");
        // Durch den ECHTEN Weg: erst YAML, dann die Tagwache, dann MiniMessage. Damit
        // faengt diese Probe beides - einen einzelnen Backslash (dann wirft YAML, und die
        // ausgelieferte Datei wuerde ueberhaupt nicht laden) und eine Kopfzeile, die etwas
        // anderes verspricht als die Zeile darunter haelt.
        Object gelesen = assertDoesNotThrow(() -> new Yaml().load(quelle),
                "der Kopf zeigt eine YAML-Zeile, die gar nicht laedt: " + quelle);
        String wert = String.valueOf(((Map<?, ?>) gelesen).get("zeile"));
        assertNull(Sprachliste.tagklage("kopf", 19, wert),
                "das Beispiel des Kopfes muss die Tagwache bestehen");
        assertEquals(versprochen, PlainTextComponentSerializer.plainText()
                .serialize(Sprache.MINIMESSAGE.deserialize(wert)));
        assertFalse(versprochen.isBlank(), "das Versprechen des Kopfes fehlt");
    }

    @Test
    @DisplayName("10d - das Umbruch-Beispiel des Kopfes haelt, was es verspricht")
    void umbruchBeispielDesKopfesTraegt() {
        String quelle = hinter("BEISPIEL UMBRUCH: ");
        String versprochen = hinter("BEISPIEL ZWEI ZEILEN: ");
        // Dieselbe Form wie 10c, und derselbe Grund: Der Kopf nennt die Umbruchmarke als
        // Werkzeug des Betreibers, ohne sie zu zeigen. Steht dort die Schreibweise der
        // spitzen Klammer - zwei Backslashes -, liest der Spieler die Marke woertlich im
        // Chat, und keine andere Probe faellt darueber. Die eine Backslashregel gilt
        // eben NICHT fuer beide Faelle: YAML kennt den Umbruch und kennt die Klammer nicht.
        Object gelesen = assertDoesNotThrow(() -> new Yaml().load(quelle),
                "der Kopf zeigt eine YAML-Zeile, die gar nicht laedt: " + quelle);
        String wert = String.valueOf(((Map<?, ?>) gelesen).get("zeile"));
        assertNull(Sprachliste.tagklage("kopf", 0, wert),
                "das Umbruch-Beispiel des Kopfes muss die Tagwache bestehen");

        Satz satz = Sprachprobe.Probesatz.von("kopf.umbruch", Satz.Art.SATZ);
        Sprache sprache = new Sprache(new Sprachstand(
                Sprachprobe.buch(List.of(satz), "kopf.umbruch", wert)));
        var zeilen = sprache.bau(satz, 1L, Einsatz.keine());

        List<String> erwartet = List.of(versprochen.split(" [|] ", -1));
        assertTrue(erwartet.size() > 1,
                "das Versprechen des Kopfes nennt nur eine Zeile: " + versprochen);
        assertEquals(erwartet, zeilen.stream().map(Sprachprobe::nurText).toList());
        // Und die Zusage, um die es wirklich geht: JEDE Zeile behaelt die Farbe des
        // Satzes. Vor dem Umbruch steht sie im Tag, hinter ihm nirgends - wer am Wortlaut
        // teilte statt am Baum, schickte die zweite Zeile farblos los.
        zeilen.forEach(zeile -> assertTrue(Sprachprobe.bild(zeile).startsWith("&#a5b4bf"),
                "die Farbe muss ueber den Umbruch hinweg gelten: "
                        + Sprachprobe.bild(zeile)));
    }

    @Test
    @DisplayName("10e - das Geldwort steht nur noch dort, wo kein Spieler es liest")
    void hartesGeldwortNurNochBeimBetreiber() {
        // DIE NACHFOLGERIN DER ZAEHLUNG AUF Betraege.mark(. Jene Hilfsklasse ist
        // mit Bauschritt 8 geloescht, und eine Probe, die einen Namen sucht, den
        // es nicht mehr gibt, bewacht nur noch sich selbst: Ihre Zahl kann gar
        // nicht mehr steigen. Gesucht wird darum das WORT in einem
        // Zeichenkettenliteral - so faengt sie auch einen neu erfundenen
        // Rueckfall: ein + " Mark", eine Klasse Geld, ein String.format.
        //
        // Dieselbe Bauart wie 10f, und aus demselben Grund (Javadoc dort): Die
        // GESTALT der Stelle ueberlebt eine Umbenennung, der Name nicht.
        List<String> gefunden = new ArrayList<>();
        for (Path datei : Quellen.alle()) {
            var suche = GELDWORT.matcher(Quellen.text(datei));
            while (suche.find()) {
                // Der getroffene TEXT und nicht eine Zahl je Datei: Eine Zahl
                // laesst sich hochdrehen, und dann traegt die Tafel die Erlaubnis
                // fuer einen Satz, den niemand gelesen hat. So kostet jede
                // Anpassung das Einfuegen des Satzes selbst - im Diff sichtbar.
                gefunden.add(datei.getFileName() + " -> " + suche.group());
            }
        }
        assertEquals(GELDWORT_IM_PROGRAMM.stream().sorted().toList(),
                gefunden.stream().sorted().toList(),
                "Das Wort fuer einen Geldbetrag steht in waehrung.betrag, und ueberall"
                        + " dort, wo ein SPIELER es liest, kommt es von da. Eine Zahl zu"
                        + " hoch heisst, ein Satz sagt sein Geldwort wieder selbst -"
                        + " dann aendert der Betreiber die Datei, und im Spiel steht"
                        + " beides nebeneinander. Die erlaubten Stellen gehen alle an"
                        + " den Betreiber und in die Konsole.");
        // Und die zweite Richtung, die 10e von Anfang an hielt: Die Marke
        // verschwindet, sobald ihr Grund weg ist - sie kann nicht stehenbleiben.
        assertFalse(Sprachprobe.vorlagentext().contains(WARNUNG),
                "waehrung.betrag wirkt seit Bauschritt 7 ueberall - die Marke " + WARNUNG
                        + " gehoert aus der Vorlage heraus, sonst warnt sie vor nichts.");
    }

    @Test
    @DisplayName("35j-7 - 10e fuer die Goldmark: jedes Goldmark-Wort im Programm steht auf"
            + " der Tafel")
    void hartesGoldwortNurAufDerTafel() {
        // Die SCHWESTER von 10e [35j-7]: GELDWORT verlangt die Wortgrenze vor "Mark" und
        // sieht darum "Goldmark" nie - ein neues + " Goldmark" an einen Spieler fiele
        // keiner Tafel auf. Gleiche Bauart: der getroffene TEXT, nicht eine Zahl.
        List<String> gefunden = new ArrayList<>();
        for (Path datei : Quellen.alle()) {
            var suche = GOLDWORT.matcher(Quellen.text(datei));
            while (suche.find()) {
                gefunden.add(datei.getFileName() + " -> " + suche.group());
            }
        }
        assertEquals(GOLDWORT_IM_PROGRAMM.stream().sorted().toList(),
                gefunden.stream().sorted().toList(),
                "Ein neues Goldmark-Wort im Programm: geht es an einen Spieler, gehoert"
                        + " das Wort in die Sprachdatei; geht es an den Betreiber oder in"
                        + " die Konsole, kommt die Zeile hier auf die Tafel.");
    }

    @Test
    @DisplayName("10g - ein Satzschwanz, der auch im Programm steht, sagt das in der"
            + " Vorlage")
    void halbWirkenderTorhinweisWarntInDerVorlage() {
        // Dieselbe Bauart wie 10e und 10f, und sie hat ihre Arbeit getan: Der Hinweis
        // " - oder durch ein Tor in den Torhaeusern." stand als Schwanz in warp.ziele und
        // wortgleich noch in der Absage am Nether- und Endportal, die bis zum zweiten
        // Zug von Schritt 6 im Programm sass. Darum trug warp.ziele die Marke.
        //
        // Die Probe haelt BEIDE Richtungen, wie 10e: Solange der Schwanz im Programm
        // steht, MUSS die Marke in der Vorlage stehen - und sobald er dort verschwindet,
        // MUSS die Marke heraus. GEMESSEN am 05.11.2026: Als der Satz in die Datei zog,
        // wurde diese Probe von sich aus rot und verlangte die Marke heraus, und sie war
        // dabei die EINZIGE rote Probe des Zuges, die das tat. Das ist der Grund, sie
        // auch jetzt stehen zu lassen: Heute haelt sie die andere Richtung, und eine
        // Marke, die ohne zweiten Ort im Programm zurueckkaeme, waere sofort rot.
        //
        // Der Schwanz steht jetzt in ZWEI Blaettern derselben Datei, warp.ziele und
        // wache.portal.kein-ausgang. Dass die beide dasselbe sagen, prueft niemand mehr
        // - und das ist Absicht: Zwei Saetze mit zwei verschiedenen Anfaengen darf der
        // Betreiber auseinanderentwickeln. In beiden Blaettern steht ein Querverweis
        // auf das andere.
        int imProgramm = 0;
        for (Path datei : Quellen.alle()) {
            imProgramm += Quellen.zaehle(Quellen.text(datei), TORHINWEIS);
        }
        boolean gewarnt = Sprachprobe.vorlagentext().contains(WARNUNG_TORHINWEIS);
        if (imProgramm > 0) {
            assertTrue(gewarnt, "der Hinweis auf das Tor steht noch an " + imProgramm
                    + " Stellen hart im Programm. Solange das so ist, MUSS der Kopf von"
                    + " warp.ziele die Marke " + WARNUNG_TORHINWEIS + " tragen - sonst"
                    + " aendert der Betreiber den Schwanz und liest ihn am Portal"
                    + " weiter im Alten.");
        } else {
            assertFalse(gewarnt, "der Hinweis kommt nirgends mehr aus dem Programm -"
                    + " die Marke " + WARNUNG_TORHINWEIS + " gehoert aus der Vorlage"
                    + " heraus, sonst warnt sie vor nichts.");
        }
    }

    /**
     * Jeder {@code eineZeile}-Aufruf des Programms, mit dem Satz, den er holt.
     *
     * <p>Gesucht wird im Quelltext und nicht in einer Liste von Hand: Eine Liste bliebe
     * beim naechsten Sendeort stehen, und genau dieser naechste Sendeort ist der
     * gefaehrliche.
     */
    private record Holstelle(Path datei, int zeile, Satz satz) {
    }

    /**
     * 10h - KEIN Satz mit Umbruchmarke wird als eine einzige Zeile geholt.
     *
     * <p><b>Diese Probe gibt es, weil derselbe Fehler am 11.11.2026 an ZWEI voellig
     * verschiedenen Stellen stand</b> - und beide Male hatte die Bildtafel den Satz
     * zeichengleich festgehalten, mitsamt seiner Umbruchmarke:
     * <ul>
     *   <li>{@code warp.stadt-unbekannt}: Wer sich bei {@code /warp freistadt <name>}
     *       vertippte, bekam eine rote Brigadier-Zeile statt seiner Absage.</li>
     *   <li>{@code shop.absage.schon-ein-shop}: Wer ein zweites Schild an einen Shop
     *       schrieb, las GAR NICHTS, und der Betreiber bekam je Versuch einen
     *       Stapelabzug.</li>
     * </ul>
     *
     * <p><b>Warum keine Tafel das faengt und auch nicht faengen kann:</b> Eine Bildtafel
     * ruft den Satz SELBST ueber {@code sprache.bau} und schreibt das Bild auf - sie
     * sieht nie, was ein ZWEIG mit demselben Satz tut. Eine Zaehltafel zaehlt Aufrufe
     * und kennt den Wortlaut nicht. Erst beides zusammen - der Aufruf AUS DEM QUELLTEXT
     * und der Wortlaut AUS DER DATEI - ergibt die Frage, die hier gestellt wird.
     *
     * <p><b>Gebaut statt nach Backslash-n gesucht:</b> Geprueft wird die Bedingung, an
     * der {@code Sprache.eineZeile} wirklich wirft - {@code bau(...).size() != 1}. Eine
     * Zeichensuche nach der Umbruchmarke waere eine Abschrift dieser Bedingung, und zwei
     * Abschriften laufen auseinander; sie wuerde ausserdem bei einer Fluchtform blind.
     *
     * <p>Die Umkehrung steht ausdruecklich NICHT hier: Ein Satz darf mehrzeilig sein,
     * solange ihn niemand als eine Zeile holt. Ein Verbot mehrzeiliger Saetze naehme dem
     * Betreiber den Aufbau, und der gehoert ihm (siehe Kopf dieser Datei).
     */
    @Test
    @DisplayName("10h - kein Satz mit Umbruchmarke wird als EINE Zeile geholt")
    void keinMehrzeiligerSatzWirdAlsEineZeileGeholt() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        List<String> kaputt = new ArrayList<>();
        for (Holstelle stelle : holstellen()) {
            int zeilen = sprache.bau(stelle.satz(), 1L, Einsatz.keine()).size();
            if (zeilen != 1) {
                kaputt.add(stelle.datei().getFileName() + ":" + stelle.zeile() + " holt "
                        + stelle.satz().pfad() + " als EINE Zeile, und der Satz hat "
                        + zeilen);
            }
        }
        assertEquals(List.of(), kaputt, "Sprache.eineZeile WIRFT, wenn der Satz mehr als"
                + " eine Zeile ergibt - und zwar mitten im Zweig, der ihn sendet. Der"
                + " Spieler liest dann nichts und der Betreiber einen Stapelabzug."
                + " Entweder diese Stelle holt den Satz ueber sprache.bau und sendet"
                + " jede Zeile, oder die Umbruchmarke gehoert aus dem Satz heraus."
                + " Fast immer ist das Erste richtig: Der zweite Teil eines Satzes ist"
                + " meist der AUSWEG, und eine Absage ohne Ausweg liest sich wie eine"
                + " Sackgasse.");
    }

    @Test
    @DisplayName("10j - die Liste der Einzeiler nennt genau die geholten Chatsaetze")
    void einzeilerNennenGenauDieHolstellen() {
        // DIE LISTE IST GERECHNET UND NICHT GESAMMELT, und diese Tafel ist der Grund,
        // dass sie es bleibt. Sie prueft BEIDE Richtungen, und jede faengt einen anderen
        // Fehler:
        //   - ein geholter Satz OHNE Eintrag: Der Riegel in Sprachliste laesst die
        //     Umbruchmarke durch, und der Befehl bricht beim Spieler ab - genau der
        //     Zustand bis zum 20.11.2026.
        //   - ein Eintrag OHNE Holstelle: Der Riegel verbietet einem Satz den Aufbau,
        //     obwohl ihn niemand als eine Zeile holt - und der Aufbau gehoert dem
        //     Betreiber.
        //
        // Der Handbalken bleibt aussen vor: Fuer ihn klagt Sprachliste mit einem eigenen
        // Grund, und zwei Riegel fuer denselben Fall machen einander unpruefbar.
        var geholt = new TreeSet<String>();
        for (Holstelle stelle : holstellen()) {
            if (stelle.satz().art() != Satz.Art.HANDBALKEN) {
                geholt.add(stelle.satz().pfad());
            }
        }
        var eingetragen = new TreeSet<String>();
        for (Satz satz : Einzeiler.chatzeilen()) {
            eingetragen.add(satz.pfad());
        }

        // DIE ZWEITE LISTE, und sie wird anders geprueft [21.11.2026]: Was nur ueber eine
        // Variable geholt wird, hat keine Holstelle mit Namen - also kann diese Tafel es
        // nicht gegen den Quelltext halten. Nachweisbar ist dafuer die MENGE: Durch die
        // drei Variablen des Menues laufen ausschliesslich MenueSatz-Konstanten, und von
        // denen muessen genau die darin stehen, die ein GEGENSTAND traegt (Titel, Name,
        // Erklaerung) - nicht die vier, die als Chatzeile gesendet werden.
        var ausDerTafel = new TreeSet<String>();
        for (Menuetafel.Eintrag eintrag : Menuetafel.HAUPT.eintraege()) {
            ausDerTafel.add(eintrag.name().pfad());
            ausDerTafel.add(eintrag.erklaerung().pfad());
        }
        ausDerTafel.add(Menuetafel.HAUPT.titel().pfad());
        // Und die Knoepfe des Handelsfensters, gezeichnet in jeder Lage.
        HandelsbildTest.knoepfe().forEach(satz -> ausDerTafel.add(satz.pfad()));
        // Und die Seiten des Schmiedmenues [07.12.2026, O1], gezeichnet in jeder Lage.
        OrtsmenueTest.alleSaetze().forEach(satz -> ausDerTafel.add(satz.pfad()));
        var ueberVariable = new TreeSet<String>();
        for (Satz satz : Einzeiler.ueberVariable()) {
            ueberVariable.add(satz.pfad());
        }
        assertEquals(ausDerTafel, ueberVariable,
                "Links die Saetze, die das Menue aus seiner Tafel holt, rechts"
                        + " Einzeiler.UEBER_VARIABLE. Fehlt einer rechts, darf der"
                        + " Betreiber eine Umbruchmarke hineinschreiben - und das Fenster"
                        + " bleibt zu, mit einem Wurf beim Bauen des Gegenstands.");
        assertFalse(geholt.isEmpty(), "keine einzige Holstelle gefunden - dann rechnet"
                + " diese Tafel ins Leere");

        assertEquals(geholt, eingetragen,
                "Links die Saetze, die der Quelltext als EINE Zeile holt, rechts die"
                        + " Liste in Einzeiler. Wer einen Zweig von eineZeile auf bau"
                        + " umstellt oder einen neuen Zweig baut, zieht die Liste nach -"
                        + " sie ist der einzige Grund, warum die Datei des Betreibers"
                        + " gegen diesen Fehler geschuetzt ist.");
    }

    /**
     * 10i - jede {@code eineZeile}-Stelle gibt ihren Satz im Quelltext preis.
     *
     * <p>Der Nachbar von 10h, und ohne ihn waere jene Probe eine Behauptung: Sie kann
     * nur Stellen pruefen, deren Satz im Quelltext steht ({@code BundSatz.STAND_KOPF}).
     * Wo er aus einer Variablen kommt, sieht sie nichts - und waere trotzdem gruen.
     *
     * <p>Darum werden diese Stellen hier AUFGESCHRIEBEN, mit Datei und Zeile. Kommt eine
     * dazu, wird diese Probe rot, und wer sie anpasst, muss nachsehen, welche Saetze
     * durch jene Variable laufen koennen. Eine blosse Zahl taete das nicht - sie liesse
     * sich hochdrehen, ohne dass jemand den neuen Sendeort gelesen haette.
     */
    @Test
    @DisplayName("10i - die eineZeile-Stellen ohne sichtbaren Satz sind aufgeschrieben")
    void verdeckteHolstellenSindAufgeschrieben() {
        List<String> verdeckt = new ArrayList<>();
        for (Path datei : Quellen.alle()) {
            String text = Quellen.ohneKommentare(Quellen.text(datei));
            for (String ruf : RUFE) {
                int ab = 0;
                while ((ab = text.indexOf(ruf, ab)) >= 0) {
                    int anfang = ab + ruf.length();
                    String erstes = ersterWert(text, anfang);
                    ab = anfang;
                    if (SATZ_IM_TEXT.matcher(erstes).find()) {
                        continue;
                    }
                    verdeckt.add(datei.getFileName() + " -> "
                            + erstes.replaceAll("\\s+", " ").strip());
                }
            }
        }
        assertEquals(VERDECKTE_HOLSTELLEN.stream().sorted().toList(),
                verdeckt.stream().sorted().toList(), "An diesen Stellen steht der Satz"
                + " nicht im Quelltext, also kann Probe 10h ihn nicht bauen. Kommt eine"
                + " Zeile dazu, sieh nach, welche Saetze durch diese Variable laufen -"
                + " traegt einer davon eine Umbruchmarke, wirft der Zweig im Betrieb.");
    }

    /**
     * Die Stellen, an denen der Satz erst zur Laufzeit feststeht.
     *
     * <p><b>Jede einzeln nachgesehen, und jede ist tragbar - aber aus DREI ganz
     * verschiedenen Gruenden.</b> KEINE Zahl hier: Die Liste waechst, und eine gezaehlte
     * Zusage im Kopf ueberlebt den naechsten Bauschritt nicht (es stand "alle fuenf" da,
     * als es schon zehn waren). Wer eine Stelle eintraegt, ordnet sie einer dieser drei
     * Gruppen zu - und wenn keine passt, ist sie NICHT gedeckt:
     *
     * <ul>
     *   <li><b>Nur durch Nachsehen gedeckt.</b> {@code Bonustext -> satz} waehlt zwischen
     *       {@code tagesbonus.gezahlt.bestmarke} und {@code .serie}. Beide sind
     *       einzeilig, und beide sind {@link Satz.Art#SATZ}, stehen aber in keiner Liste -
     *       hier schuetzt NICHTS ausser dem Nachsehen. Das ist die eine Stelle, die bei
     *       einer Aenderung wirklich geprueft werden muss.</li>
     *   <li><b>{@link Satz.Art#HANDBALKEN} - Klage schon beim Laden.</b>
     *       {@code Shoptext -> satz} waehlt zwischen {@code shop.schutz.fremdes-schild}
     *       und {@code .fremde-kiste}, {@code Shoptext -> Sprachschluessel.shopHandel}
     *       waehlt aus der Familie {@code shop.handel.*}, und die zwei Stellen in
     *       {@code Sprache} sind {@code sendeHandbalken} und die Deklaration von
     *       {@code eineZeile} selbst. Fuer den Handbalken klagt
     *       {@code Sprachliste.maengelAmWert} schon beim LADEN ueber jede Umbruchmarke -
     *       der Satz kaeme also gar nicht erst durch. Der Riegel liegt dort frueher und
     *       enger als hier.</li>
     *   <li><b>{@link Satz.Art#SATZ}, aber in {@link Einzeiler#UEBER_VARIABLE}</b>
     *       [21.11.2026]: die drei Stellen von {@code Menuehand}. Durch jede laufen
     *       ausschliesslich {@code MenueSatz}-Konstanten, und genau die stehen in jener
     *       Liste - {@code Sprachliste} klagt damit ebenfalls beim Laden, und Tafel 10j
     *       haelt beide Richtungen. Wer hier eintraegt, MUSS seinen Satz dort
     *       aufnehmen.</li>
     * </ul>
     *
     * <p>Aufgeschrieben wird trotzdem jede, und zwar als TEXT: Eine Zahl liesse sich
     * hochdrehen, ohne dass jemand den neuen Sendeort gelesen haette - und genau das ist
     * bei dieser Fehlerklasse schon einmal passiert.
     */
    private static final List<String> VERDECKTE_HOLSTELLEN = List.of(
            "Bonustext.java -> satz",
            // DIE TEXTEINGABE [07.12.2026, O1b]: Titel und Feld eines Dialogfensters kommen
            // aus der Texteingabe. Heute laeuft nur die Gravur hindurch (MENUE_GRAVUR_TITEL,
            // MENUE_GRAVUR_FELD); beide stehen in Einzeiler.UEBER_VARIABLE, und 10j rechnet
            // sie aus OrtsmenueTest.alleSaetze.
            "Dialogeingabe.java -> eingabe.beschriftung()",
            "Dialogeingabe.java -> eingabe.titel()",
            // Die Feldwerkbank [J4b]: der Titel ihrer Ansicht aus knopf(art) - nur die drei
            // einzeiligen Saetze FAEHIGKEIT_FELDWERKBANK_WERKBANK/STEINSAEGE/WEBSTUHL.
            "Faehigkeitswirkung.java -> knopf(art)",
            // Der Farmschutz [R49 Bahn C]: melde bringt den Satz der fragenden Wache mit und
            // holt eineZeile NUR fuer Art.HANDBALKEN - die ist beim Laden einzeilig.
            "Farmschutz.java -> satz",
            // Die Knoepfe des direkten Handels: Durch beide laufen nur die Saetze, die
            // Handelsbild setzt, und Tafel 10j haelt sie gegen Einzeiler.UEBER_VARIABLE.
            "Handelsfenster.java -> knopf.name()",
            "Handelsfenster.java -> hinweis",
            // DAS MENUE [21.11.2026]: Es holt Titel, Name und Erklaerung aus seiner
            // Tafel, also durch ein Feld. Tragbar, und zwar nachweisbar: Durch diese
            // drei Variablen laufen ausschliesslich MenueSatz-Konstanten (eine
            // Menuetafel traegt nur solche), und genau die stehen in
            // Einzeiler.UEBER_VARIABLE - Tafel 10j haelt beide Richtungen. Eine
            // Umbruchmarke darin ist damit beim LADEN eine Klage, obwohl 10h sie nicht
            // sieht.
            //
            // Die Liste steht nach DATEINAME sortiert, wie die Probe sie findet.
            "Menuehand.java -> sichtbar.titel()",
            "Menuehand.java -> eintrag.name()",
            "Menuehand.java -> eintrag.erklaerung()",
            // Der switch in Schutztext.stadtBalken [11.11.2026]. Vier Saetze koennen
            // hier durchlaufen, alle vier sind Art.HANDBALKEN - fuer die klagt
            // Sprachliste.maengelAmWert schon beim LADEN ueber jede Umbruchmarke. Der
            // switch hat ausserdem kein default: Kommt ein Bauurteil dazu, uebersetzt
            // die Datei nicht mehr, statt still den falschen Balken zu zeigen.
            // Die Hinweise im Handbalken der Rennleitung [05.12.2026]: Alle Saetze, die
            // zeigeHinweis bekommt, sind Art.HANDBALKEN - Sprachliste klagt beim LADEN
            // ueber jede Umbruchmarke darin.
            "Rennleitung.java -> satz",
            "Schutztext.java -> satz",
            // UND EIN ZWEITES MAL Schutztext [Schritt 10]: inselBalken bekommt seinen
            // Satz herein, statt ihn aus einem Urteil zu waehlen - das Inselbuch gibt
            // einen boolean und keine Aufzaehlung von Lagen. Auch hier laeuft eine
            // VARIABLE durch eineZeile, und auch hier sind alle moeglichen Saetze
            // Art.HANDBALKEN (Probe 31u haelt das fest), also klagt Sprachliste schon
            // beim LADEN ueber eine Umbruchmarke darin.
            "Schutztext.java -> satz",
            "Shoptext.java -> satz",
            "Shoptext.java -> Sprachschluessel.shopHandel(ausgang.bescheid(),"
                    + " ausgang.art(), mitGebuehr)",
            "Sprache.java -> schluessel",
            "Sprache.java -> Satz schluessel",
            // Die Deklaration von zeileMitTeilen [Plan 15 Zeile 18a] - wie die von
            // eineZeile eine Zeile darueber. Sie WIRFT selbst bei einer Umbruchmarke, und
            // jede Stelle, die sie ruft, nennt ihren Satz (KosmetikSatz.ANZEIGE_*).
            "Sprache.java -> Satz schluessel",
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            // Der gedrosselte Handbalken der Werkstatt [07.12.2026]: Durch melde laufen
            // nur WacheSatz.WERKSTATT_*, alle drei Art.HANDBALKEN (31u haelt das) -
            // Sprachliste klagt beim LADEN ueber jede Umbruchmarke darin.
            "Werkstattwache.java -> satz");

    /**
     * Die zwei Wege, einen Satz als GENAU EINE Zeile zu holen: mit Werten als Text, und
     * seit der Anzeige am Namen [Plan 15 Zeile 18a] mit fertigen Stuecken. Beide wirfen
     * bei einer zweiten Zeile, also gehoeren beide in diese Tafeln - ein Weg, den sie nicht
     * kennen, holte seine Saetze an Einzeiler vorbei.
     */
    private static final List<String> RUFE = List.of("eineZeile(", "zeileMitTeilen(");

    /** {@code BundSatz.STAND_KOPF} - ein Satz, den der Quelltext selbst nennt. */
    private static final Pattern SATZ_IM_TEXT =
            Pattern.compile("([A-Z][A-Za-z]*Satz)\\.([A-Z][A-Z0-9_]*)");

    /** Alle Stellen, deren Satz im Quelltext steht - die Grundlage von 10h. */
    private static List<Holstelle> holstellen() {
        Map<String, Satz> nachName = new HashMap<>();
        for (Satz satz : Sprachschluessel.alle()) {
            if (satz instanceof Enum<?> wert) {
                nachName.put(wert.getDeclaringClass().getSimpleName() + "."
                        + wert.name(), satz);
            }
        }
        List<Holstelle> gefunden = new ArrayList<>();
        for (Path datei : Quellen.alle()) {
            String text = Quellen.ohneKommentare(Quellen.text(datei));
            for (String ruf : RUFE) {
                int ab = 0;
                while ((ab = text.indexOf(ruf, ab)) >= 0) {
                    int anfang = ab + ruf.length();
                    Matcher suche = SATZ_IM_TEXT.matcher(ersterWert(text, anfang));
                    // Jeder Satz im ersten Wert, nicht nur der erste: Ein Fragezeichen
                    // waehlt zwischen zweien, und BEIDE werden als eine Zeile geholt.
                    while (suche.find()) {
                        Satz satz = nachName.get(suche.group());
                        if (satz != null) {
                            gefunden.add(new Holstelle(datei,
                                    (int) text.chars().limit(ab).filter(z -> z == 10)
                                            .count() + 1, satz));
                        }
                    }
                    ab = anfang;
                }
            }
        }
        return gefunden;
    }

    /**
     * Der erste Wert eines Aufrufs - bis zum Komma auf Klammertiefe null.
     *
     * <p>Gezaehlt und nicht bis zum ersten Komma gelesen: {@code eineZeile(satzVon(a, b),
     * werte)} haette sonst beim Komma INNERHALB der Klammer aufgehoert.
     */
    private static String ersterWert(String text, int anfang) {
        int tiefe = 0;
        for (int stelle = anfang; stelle < text.length(); stelle++) {
            char zeichen = text.charAt(stelle);
            if (zeichen == '(') {
                tiefe++;
            } else if (zeichen == ')') {
                if (tiefe == 0) {
                    return text.substring(anfang, stelle);
                }
                tiefe--;
            } else if (zeichen == ',' && tiefe == 0) {
                return text.substring(anfang, stelle);
            }
        }
        return text.substring(anfang);
    }

    @Test
    @DisplayName("10f - eine Reiseaufschrift aus dem Programm sagt das in der Vorlage")
    void halbWirkendeReiseaufschriftWarntInDerVorlage() {
        // Dieselbe Bauart wie 10e, fuer den zweiten halb wirkenden Satz des Projekts.
        // Sechs Saetze unter reise setzen {ziel} ein, und EINE von fuenf Fuellungen ist
        // selbst noch SPIELERTEXT aus dem Programm: "Parzelle 3/-4" bei
        // /freimarken parzelle. "deinen letzten Ort" bei /zurueck ist im zweiten Zug
        // von Schritt 5 umgezogen und steht jetzt unter zurueck.letzter-ort - der Kopf
        // der Vorlage sagt an derselben Sache darum "EINE dieser fuenf Fuellungen".
        // Der Betreiber kann die Saetze umstellen und faerben, diese eine Aufschrift
        // aber nicht - und eine halb wirkende Einstellung ist schlimmer als keine.
        //
        // Gesucht wird nicht nach den WORTEN, sondern nach einem Zeichenkettenliteral im
        // Aufruf von reise.fuehre: So haelt die Probe auch dann, wenn ein kuenftiger
        // Aufrufer eine dritte Aufschrift erfindet - und sie wird von sich aus rot,
        // sobald die letzte umgezogen ist und die Warnung vor nichts mehr warnt.
        int ausDemProgramm = 0;
        for (Path datei : Quellen.alle()) {
            var treffer = AUFSCHRIFT_IM_PROGRAMM.matcher(Quellen.text(datei));
            while (treffer.find()) {
                ausDemProgramm++;
            }
        }
        boolean gewarnt = Sprachprobe.vorlagentext().contains(WARNUNG_REISEZIEL);
        if (ausDemProgramm > 0) {
            assertTrue(gewarnt, "An " + ausDemProgramm + " Stellen geht eine Aufschrift"
                    + " als Zeichenkette aus dem Programm in eine Reise. Solange das so"
                    + " ist, MUSS der Kopf von reise die Marke \"" + WARNUNG_REISEZIEL
                    + "\" tragen - sonst verspricht die Datei eine Wirkung, die sie nicht"
                    + " hat.");
        } else {
            assertFalse(gewarnt, "keine Aufschrift mehr im Programm - die Warnung \""
                    + WARNUNG_REISEZIEL + "\" gehoert aus der Vorlage heraus, sonst warnt"
                    + " sie vor nichts.");
        }
    }

    private static final String WARNUNG = "HALB IN KRAFT:";

    /**
     * Wo das Geldwort im Programm stehen DARF - in Quellreihenfolge, gemessen.
     *
     * <p>Fuenf Stellen in zwei Dateien, und an keine kommt ein SPIELER:
     * {@code FreimarkenPlugin} nennt beim Start das Startguthaben und warnt vor
     * zu billig verkaufter Flaeche - zwei Zeilen an {@code getLogger()}, also nur
     * in die Konsole. {@code Wirtschaftsliste} haengt die Einheit an drei KLAGEN
     * ueber unbrauchbare Zahlen, und die gehen ueber {@code lehneAb} in den Chat
     * eines Betreibers mit {@code freimarken.verwalten} - nicht in den eines Spielers,
     * aber eben doch in einen Chat. Der Kopf von {@code waehrung} in der Vorlage
     * sagt dem Betreiber darum ausdruecklich, dass DIESE Zeile sein Wort nicht
     * uebernimmt.
     *
     * <p><b>Die Grenze dieser Probe:</b> {@link Quellen#alle} listet FLACH nur
     * {@code paper/src/main/java/de/freimarken/paper}. Ein Geldwort in {@code core}
     * oder {@code daten} saehe sie nicht; heute steht dort keines.
     *
     * <p><b>Diese Tafel ist noetig, weil die anderen Tore hier nichts sehen.</b>
     * Ein Betrag, der als fertiger Text in einen Satz eingesetzt wird, nennt keine
     * Adventure-Klasse und liest keinen Satz: {@code GrenzeTest.FARBE} und
     * {@code MINIMESSAGE_LESEN} lassen ihn durch. Ein {@code Einsatz.von(}
     * {@code "betrag", zahl + " Mark")} in irgendeiner Befehlsdatei waere ohne diese
     * Tafel unsichtbar.
     */
    private static final List<String> GELDWORT_IM_PROGRAMM = List.of(
            // Schritt 11, Teil D: Die Rechenprobe der Herausforderungen und die Klage
            // ueber eine unbrauchbare Belohnung. Beide gehen an den BETREIBER und in die
            // Konsole - was ein Spieler liest, kommt aus Wolkentext und damit aus
            // waehrung.betrag.
            "Aufgabenliste.java -> \" Mark zu verdienen - je Insel EINMAL.\"",
            "Aufgabenliste.java -> \" Mark. Diese Herausforderung faellt weg, die"
                    + " uebrigen\"",
            // Das Auftragsbrett [A10]: Klagen und Rechenprobe der Auftragsliste - an den
            // Betreiber (Protokoll und Antwort des Neuladens).
            "Auftragsliste.java -> \" Erlaubt ist ab 1; eine Belohnung von 0 Mark ist kein"
                    + " Auftrag.\"",
            "Auftragsliste.java -> \" Mark, Belohnung ab \"",
            "Auftragsliste.java -> \" Mark.\"",
            "Auftragsliste.java -> \"Mark\"",
            // Geht ins Protokoll.
            // Die Bankfaecher [07.12.2026, C3]: Protokollzeilen des Wochenlaufs (Konsole) und
            // die Einheit der Klagen des Lesers - kein Spieler liest sie.
            "BankfachBefehle.java -> \" Mark Miete gebucht.\"",
            "BankfachBefehle.java -> \" Mark.\"",
            "Bankfachliste.java -> \"Mark\"",
            "Bankfachliste.java -> \"Mark\"",
            "Bankfachliste.java -> \" Mark. Groesse \"",
            "Berichtslauf.java -> \" Mark ohne\"",
            // [B48] Der Wochenbeste Bezwinger: die Protokollzeile nennt den Preis - Konsole.
            "Bezwingertakt.java -> \" Mark\"",
            // Die Einheit in der Klage ueber eine unbrauchbare Wechselgebuehr. Sie geht
            // an den Betreiber und in die Konsole, nie an einen Spieler - wie die drei
            // Stellen in Wirtschaftsliste, deren Helfer sie benutzt.
            "Berufsliste.java -> \"Mark\"",
            // Der Leser der Berufsstufen [J1]: Einheit des Sprungschutzes und Rechenprobe.
            "Berufsstufenliste.java -> \"Mark\"",
            "Berufsstufenliste.java -> \" Mark +\"",
            "Berufsstufenliste.java -> \" Mark je Grundberuf.\"",
            // Teil H: Der Leser des Tagesbonus und seine Klagen gehen an den
            // BETREIBER, nicht an einen Spieler. Was ein Spieler liest, kommt
            // aus Bonustext und damit aus waehrung.betrag.
            "Bonusliste.java -> \"Mark je Serientag\"",
            "Bonusliste.java -> \" Mark\"",
            "Bonusliste.java -> \" Mark\"",
            "Bonusliste.java -> \" Mark\"",
            "Bonusliste.java -> \"Mark\"",
            "Bonusliste.java -> \" Bonus eine Nachricht ueber 0 Mark schickt. \"",
            "Bonusliste.java -> \"Mark\"",
            // Die Buendnisse [11.12.2026, A39]: Einheit der zwei Gebuehren und die Startzeile -
            // beides geht an den Betreiber und in die Konsole.
            "Buendnisliste.java -> \" Mark, Name \"",
            "Buendnisliste.java -> \" Mark, Umbenennen \"",
            "Buendnisliste.java -> \"Mark\"",
            "Buendnisliste.java -> \"Mark\"",
            // Die Bundesprojekte [07.12.2026]: Einheit der vier Geldwerte, eine Klage und
            // die Rechenprobe - alles an den Betreiber.
            "Bundesprojektliste.java -> \"Mark\"",
            "Bundesprojektliste.java -> \"Mark\"",
            "Bundesprojektliste.java -> \"Mark\"",
            "Bundesprojektliste.java -> \"Mark\"",
            "Bundesprojektliste.java -> \" Mark vergibt nichts.\"",
            "Bundesprojektliste.java -> \" Mark, bestaetigen ab \"",
            "FreimarkenPlugin.java -> \" Minuten als Mark auf vielen"
                    + " Konten. Lieber kein Parzellensystem\"",
            "FreimarkenPlugin.java -> \" Mark - friert bei der"
                    + " Eroeffnung eines Kontos ein.\"",
            // Die Startzeile, die den Tagesdeckel nennt - sie geht in die Konsole.
            // Drachenfluege [E40, Merge 40]: Einheit der Klagen und Startbericht - an den Betreiber.
            "Drachenliste.java -> \" Mark und damit nicht mehr als die Reise per Warp (\"",
            "Drachenliste.java -> \" Mark) - ein Drachenflug soll teurer sein als ein Teleport.\"",
            "Drachenliste.java -> \" Mark. Es gilt \"",
            "Drachenliste.java -> \"Mark\"",
            "FreimarkenPlugin.java -> \" Mark je Spieler.\"",
            // Die Klage ueber einen verlorenen Verdienst: Serverprotokoll, nie ein
            // Spieler.
            // Die Startzeile zum Bundesmarkt - Konsole. Sie ist am 10.11.2026 zweimal
            // kuerzer geworden: Erst verlor sie "Verkauft wird nur in der
            // Ankunftswelt" (die Weltpruefung fiel), dann die Zahl der Materialien im
            // Sortiment (die Tafel fiel).
            "FreimarkenPlugin.java -> \" Mark je Spieler und Tag.\"",
            // /freimarken geld [20.11.2026]: Elf Zeilen dieses Zweigs nennen einen
            // Betrag, und alle gehen an den BETREIBER oder ins Protokoll. Sie holen das
            // Wort aus dem Helfer mitMark - darum steht hier EINE Zeile und nicht elf.
            // Was ein Spieler von dieser Buchung liest, ist das Wort im Verlauf
            // (mark.verlauf.grund.betreiber-gutschrift), und das steht in der Datei.
            "FreimarkenPlugin.java -> \" Mark\"",
            // Die Startzeile der Meerinseln [Schritt 10] - Konsole, kein Spieler liest
            // sie. Sie nennt den Preis, weil genau das die Zahl ist, die der Betreiber
            // beim Start nachsehen will.
            "FreimarkenPlugin.java -> \" Mark. Feld 0/0 ist die Ankunftsinsel und bleibt"
                    + " frei.\"",
            // Schritt 11, Teil F: Die Startzeile ueber den Biomwechsel - Konsole, wie
            // die vier darueber. Sie nennt die Einheit, weil die Zahl daneben steht.
            "FreimarkenPlugin.java -> \" Mark\"",
            // Schritt 12, Teil F: Die zwei Startzeilen der Wechselstube. Beide gehen in
            // die KONSOLE. Die erste sagt, woher Goldmark ueberhaupt kommt - und das Wort
            // Mark steht darin als Name der anderen Waehrung, nicht als Einheit einer
            // Zahl. Die zweite erscheint nur bei geschlossenem Rueckweg; sie nennt
            // Goldmark und Mark, weil genau die Richtung gemeint ist.
            "FreimarkenPlugin.java -> \". Zu bekommen ist sie durch Tausch aus Mark\"",
            // Die Protokollzeilen einer beendeten Stadt, eines gestoerten Kaufs und einer
            // gestoerten Abhebung -
            // Konsole, kein Spieler liest sie.
            "FreistadtBefehle.java -> \" Mark (FREISTADT_AUFGEGEBEN), Kassengeld \"",
            "FreistadtBefehle.java -> \" Mark (STADTKASSE_AUSGEZAHLT) an den Besitzer \"",
            "FreistadtBefehle.java -> \" Mark\"",
            "FreistadtBefehle.java -> \" Mark aus der Stadtkasse \"",
            // Die Einheit des Marktlesers - sie geht an den Betreiber, der seine
            // config.yml liest, und nie an einen Spieler. Die zwei Erklaerzeilen ueber
            // PFENNIGE sind am 10.11.2026 mit dem Sortiment gegangen.
            "Freistadtliste.java -> \"Mark einmalig\"",
            "Freistadtliste.java -> \" Mark je Gruendung, \"",
            // Der Preis des STADTRECHTS in der Rechenprobe [Fund des Startlaufs
            // 27.11.2026]: Er stand in keiner einzigen Startzeile, und er
            // entscheidet, ob in einer Stadt gehandelt werden darf. Dieselbe
            // Stelle wie die zwei Zeilen darueber - Startbericht, an den
            // Betreiber, nie an einen Spieler.
            "Freistadtliste.java -> \" Mark aus der Stadtkasse - ohne das handelt in der\"",
            // Die Klage ueber eine unbrauchbare Ladengebuehr - sie geht in den
            // Startbericht, also an den Betreiber [Teil E6].
            "Freistadtliste.java -> \" Mark - verworfen. Eine 0 ist\"",
            // Die Fundstuecke [05.12.2026]: Klagen und Rechenprobe des Lesers und die
            // Protokollzeile eines Fundes - alle an den Betreiber, nie an einen Spieler.
            // Die Fundmeldung selbst holt ihren Betrag ueber waehrung.betrag.
            "Fundliste.java -> \" Mark.\"",
            "Fundliste.java -> \" Mark\"",
            "Fundwache.java -> \" Mark\"",
            "Fundwache.java -> \" Mark\"",
            // [Q45] Gegner: Startbericht und Neuladezeilen - Konsole und Betreiber.
            "Gegnerwerk.java -> \" Mark an \"",
            "Gegnerwerk.java -> \" Mark\"",
            // Die Rechenprobe des direkten Handels - Startbericht, also der Betreiber.
            "Handelsliste.java -> \"Direkter Handel: Von 1.000 Mark bleiben dem, der"
                    + " sie bekommt, \"",
            // Der Leser der Meerinseln [Schritt 10]: die Einheit seiner Klage und die
            // Rechenprobe im Startbericht. Beide gehen an den BETREIBER, der seine
            // config.yml liest; was ein SPIELER liest, kommt aus Werdertext und damit
            // aus waehrung.betrag.
            "Inselliste.java -> \"Mark einmalig\"",
            "Inselliste.java -> \" Mark je Insel, \"",
            // Die Schnitzeljagd [06.12.2026]: die Protokollzeile fuer das Team - der
            // geschaffte Lauf und der Wochenbeste. Konsole, kein Spieler liest sie; was
            // ein Spieler liest, kommt aus JagdSatz und damit aus waehrung.betrag.
            "Jagdwache.java -> \" Mark\"",
            "Jagdwache.java -> \" Mark\"",
            // Der Kalender: die Einheit des Sprungschutzes und die Rechenprobe.
            "Kalenderliste.java -> \"Mark\"",
            "Kalenderliste.java -> \" Mark am Tag, ueber alle Termine zusammen.\"",
            // Zwei Protokollzeilen des Tageslaufs der Ladengebuehr [Teil E6]:
            // Konsole, kein Spieler liest sie.
            "Ladengebuehrlauf.java -> \" Mark nicht zahlen, liess sich\"",
            "Ladengebuehrlauf.java -> \" Mark war nicht zu zahlen. Die Ware bleibt in\"",
            "Lotterieliste.java -> \" Echtgeld, die Lotterie zahlt nur Mark und Gegenstaende]\"",
            "Lotterieliste.java -> \" Mark je Los (Gegenstaende nicht gerechnet). \"",
            "Lotterieliste.java -> \"Mark\"",
            "Lotterieliste.java -> \"Mark\"",
            "Marktliste.java -> \"Mark\"",
            // [26.12.2026] Die Klagen ueber eine kaputte Zeile der Preisliste - Betreiber.
            "Marktliste.java -> \" Gegenstand ein Preis in Mark (diamond: 100). Es gilt eine leere\"",
            "Marktliste.java -> \" Mark je Stueck mit\"",
            // Teil B: Zwei Protokollzeilen des Mietbuchs - die Kaution, die nach dem
            // Loeschen des Vertrags nicht zurueckgezahlt werden konnte, und eine
            // gescheiterte Erstattung. Beide sind SEVERE und von Hand zu heilen; sie
            // liest nur der Betreiber.
            // Der Leser der Ladenmiete: die Einheiten seiner Klagen und die
            // Rechenprobe, die beim Start und bei jedem Neuladen im Protokoll steht.
            // Alles an den BETREIBER, der seine config.yml liest. Was ein SPIELER
            // liest, kommt aus Miettext und damit aus waehrung.betrag - dass von dort
            // keine Zeile in dieser Tafel steht, ist die Zusage dieses Teils.
            // Teil C: fuenf Protokollzeilen des taeglichen Laufs. Jede geht an den
            // BETREIBER: eine erledigte Zahlung mit ihren Ausfaellen, ein Ausfall mit
            // seiner Zahl, die Kaution beim Ablauf, die verfallene Kaution bei der
            // Raeumung und die SEVERE-Zeile, wenn die Rueckzahlung scheitert. Was der
            // MIETER liest, kommt aus Miettext und damit aus waehrung.betrag - dass von
            // dort keine Zeile in dieser Tafel steht, ist die Zusage dieses Teils.
            "Mietlauf.java -> \" Mark bezahlt - die \"",
            "Mietlauf.java -> \" Mark fehlen (\"",
            "Mietlauf.java -> \" Mark zurueck)\"",
            "Mietlauf.java -> \" Mark verfallen)\"",
            "Mietliste.java -> \"Mark einmalig\"",
            // Eckstand [07.12.2026]: Leser und Rechenprobe, beide an den Betreiber.
            "Mietliste.java -> \"Mark je Tag\"",
            "Mietliste.java -> \" Mark je Tag, \"",
            "Mietliste.java -> \" Mark voller Zeitraum). \"",
            "Mietliste.java -> \" Mark - zurueck beim Kuendigen und beim"
                    + " Ablaufen, nicht\"",
            "Mietliste.java -> \" Mark einmalig. \"",
            "Mietliste.java -> \" Mark je Tag fuer neue Vertraege. \"",
            // Teil C: der Verlust bis zur Raeumung, NEBEN der Kaution. Genau
            // diese Gegenueberstellung ist der Zweck der Zeile - wer "1.500
            // Mark bis zur Raeumung" neben einer Kaution von 500 liest, sieht,
            // dass das Weglaufen billiger ist als das Zahlen.
            "Mietliste.java -> \" Mark Miete auf. \"",
            "Mietliste.java -> \"Mark je Tag\"",
            "Mietliste.java -> \"Mark\"",
            // Teil C, Befund aus dem gelesenen Startlauf: Die Zeile, die eine
            // Kaution unter dem Verlust bis zur Raeumung benennt. Erlaubt ist
            // sie, aber der Betreiber soll die Folge kennen.
            "Mietliste.java -> \" Mark Miete, die bis zur Raeumung\"",
            // Teil G: die Rechenprobe des Muenzhauses. Sie nennt jeden Preis in BEIDEN
            // Waehrungen - Goldmark ist die grobe Einheit, und erst in Mark sieht ein
            // Betreiber, ob ein Hut eine Spielstunde oder einen Monat kostet. Dazu die
            // Klage ueber einen Preis: Sie muss sagen, dass die Zahl GOLDmark meint,
            // sonst traegt der naechste 2000 ein. Kein Spieler liest eine davon.
            // Der Kurs steht ZWEIMAL da [K4]: auch in der Zeile fuer einen leeren Katalog,
            // wenn nur die Kosmetik verkauft wird.
            "Muenzliste.java -> \" Mark je Goldmark.\"",
            "Muenzliste.java -> \" Mark je Goldmark.\"",
            "Muenzliste.java -> \" Mark)\"",
            "Muenzliste.java -> \" Achtung, nicht in Mark: Die Goldmark ist die grobe"
                    + " Einheit, der\"",
            // Plan 7.4: die Rechenprobe des Handels. EINE Nennung, und sie steht in
            // einer Zeile, die nur der Betreiber liest - "von 1.000 Mark bleiben
            // 1.000" sagt ihm, was 0 Prozent bedeuten; die Zahl 0 allein sagt
            // niemandem etwas. Die Startzeile daneben nennt kein Geld, nur
            // Prozente - darum steht sie hier nicht.
            // SIEBEN Protokollzeilen des Handels, und alle sieben sind ein
            // Stoerfall: ein gescheitertes Abbuchen, ein Erloes, der nicht
            // angekommen ist, eine Gebuehr, die nicht abzubuchen war, und die
            // Erstattung. Jede nennt ihren Betrag, damit ein Betreiber sie von
            // Hand nachbuchen kann - ohne die Zahl ist die Zeile ein Hinweis und
            // keine Anweisung. Ein SPIELER liest keine davon.
            // DREI KLAGEN STANDEN HIER am Mittag des 10.11.2026 - ueber eine unebene
            // Menge und ueber ein Schild, dessen Zahl von der Ankauftafel abwich. Sie
            // sind mit der Tafel gegangen: Der Preis steht auf dem Schild, und eine
            // Abweichung gibt es nicht mehr.
            // Die Rennen [05.12.2026]: Protokollzeilen der Leitung und des Takts, Klagen
            // und Rechenprobe des Lesers - alle an den Betreiber. Was ein Spieler liest,
            // holt seinen Betrag ueber waehrung.betrag.
            // Die Reisekosten [06.12.2026]: Klagen und Rechenprobe des Lesers.
            "Reisekostenliste.java -> \"Mark\"",
            "Reisekostenliste.java -> \" Mark. Der Warp in die\"",
            "Rennleitung.java -> \" Mark\"",
            "Rennleitung.java -> \" Mark\"",
            "Rennleitung.java -> \" Mark)\"",
            // Startgeld je Wertungslauf ueber Wirtschaftsliste.betrag [07.12.2026]: die
            // Einheit in deren Klage, an den Betreiber.
            "Rennliste.java -> \"Mark\"",
            "Rennliste.java -> \"Mark\"",
            "Rennliste.java -> \" Mark\"",
            "Rennliste.java -> \" Mark.\"",
            "Rennliste.java -> \"Mark\"",
            "Rennliste.java -> \"Mark\"",
            "Rennliste.java -> \" Mark\"",
            "Renntakt.java -> \" Mark\"",
            "Renntakt.java -> \" Mark an \"",
            // Der Schmied: die Protokollzeile einer ungewissen Zahlung (Reparatur, Verzierung,
            // Gravur, Spezialwerkzeug) nennt den Preis fuers Team - Konsole, kein Spieler
            // liest sie.
            "SchmiedBefehle.java -> \" Mark\"",
            "SchmiedBefehle.java -> \" Mark\"",
            "SchmiedBefehle.java -> \" Mark\"",
            "SchmiedBefehle.java -> \" Mark\"",
            // Der Schmied [07.12.2026, C2]: Einheit der Klagen und die Rechenprobe.
            "Schmiedeliste.java -> \"Mark\"",
            "Schmiedeliste.java -> \"Mark\"",
            "Schmiedeliste.java -> \"Mark\"",
            // Die Gravur [07.12.2026, E5]: Einheit der Klagen und die Rechenprobe.
            "Schmiedeliste.java -> \"Mark\"",
            "Schmiedeliste.java -> \"Mark\"",
            "Schmiedeliste.java -> \" Aufpreis in Mark von 0 bis \"",
            "Schmiedeliste.java -> \" Mark plus Aufpreis \"",
            // Die Verzierungen [07.12.2026, E4]: Einheit der Klagen und die Rechenprobe -
            // sie stehen im Quelltext VOR der Rechenprobe der Reparatur.
            "Schmiedeliste.java -> \"Mark\"",
            "Schmiedeliste.java -> \"Mark\"",
            "Schmiedeliste.java -> \" Aufpreis in Mark. Uebersprungen.\"",
            "Schmiedeliste.java -> \" Mark plus Aufpreis \"",
            "Schmiedeliste.java -> \". Muster in Mark \"",
            "Schmiedeliste.java -> \" Mark je Punkt, mindestens \"",
            // Zwei Zeilen ins Protokoll, wenn eine Ladengebuehr nicht gebucht
            // werden konnte [Teil E6]: Konsole, kein Spieler liest sie.
            "Shopbuch.java -> \" Mark fuer den Shop\"",
            "Shopbuch.java -> \" Mark fuer\"",
            "Shophandel.java -> \" Mark ist ungewiss, die Ware ist geblieben. \"",
            "Shopliste.java -> \" Mark Umsatz bleiben\"",
            // Die Startzeile ueber die Staende des Bundes - Konsole, wie die uebrigen
            // Startzeilen.
            "Shopliste.java -> \" Mark je Spieler und Tag\"",
            // Drei Protokollzeilen der Bundesprojekte: Spende, neues Projekt, Schliessen.
            "SpendenBefehle.java -> \" Mark fuer Bundesprojekt \"",
            "SpendenBefehle.java -> \" Mark).\"",
            "SpendenBefehle.java -> \" Mark an \"",
            // Zwei Protokollzeilen: der Wurf eines Programmfehlers und die
            // Verlustzeile, wenn die Serie nach einer Zahlung nicht geschrieben
            // werden konnte. Beide liest nur der Betreiber.
            "Tagesbonus.java -> \" Mark ist keine - wo nichts gezahlt wurde, steht null\"",
            "Umbenennliste.java -> \"Mark\"",
            "Umbenennliste.java -> \" Mark vom Konto des Besitzers (erster\"",
            "Verdienstbuch.java -> \" Mark sind verloren. Es wird NICHT wiederholt:"
                    + " Ein zweiter Versuch\"",
            // Die Einheit und die zwei Erklaerzeilen des Lesers - alle drei gehen an den
            // Betreiber, der seine config.yml liest.
            "Verdienstliste.java -> \"Mark\"",
            "Verdienstliste.java -> \" steht in PFENNIGEN, also in Hundertsteln einer"
                    + " Mark: 40 heisst\"",
            "Verdienstliste.java -> \" 0,40 Mark. Ein Punkt trennt in YAML keine"
                    + " Tausender, sondern die\"",
            // Die Zeile beim Abschalten - Konsole.
            "Verdienstwache.java -> \" Mark Verdienst\"",
            // Schritt 12, Teil F: der Leser der Wechselstube. NEUN Stellen, und jede
            // einzelne geht an den BETREIBER - zwei Einheiten fuer den Sprungschutz, die
            // Rechenprobe mit beiden Kursen und dem Tagesdeckel, und die Klagen ueber
            // einen unbrauchbaren Kurs und ueber den Rundlauf. Was ein SPIELER liest,
            // kommt aus mark.tausch.* und damit ueber sprache.betrag und
            // sprache.goldmark aus der Datei; die Bildproben halten das zeichengleich.
            "Wechselliste.java -> \"Mark\"",
            "Wechselliste.java -> \"Mark\"",
            "Wechselliste.java -> \" Mark je Goldmark, beliebig oft wiederholbar. Der"
                    + " Rueckweg darf\"",
            "Wechselliste.java -> \" Mark und bringt \"",
            "Wechselliste.java -> \" Mark zurueck\"",
            "Wechselliste.java -> \" Mark). \"",
            "Wechselliste.java -> \" Mark braucht auf diesem Weg \"",
            "Wechselliste.java -> \" Mark je Goldmark; eine 0 waere ein\"",
            "Wechselliste.java -> \"Mark\"",
            "Wechselliste.java -> \" in Mark zurueckwechseln. Achtung, hier heisst die 0"
                    + " etwas anderes\"",
            // Der Leser der Marktwerbung [07.12.2026, C4]: die Einheit des Sprungschutzes
            // und die Rechenprobe - beide an den Betreiber.
            "Werbeliste.java -> \"Mark\"",
            "Werbeliste.java -> \" Mark.\"",
            // Die Spezialwerkzeuge [J5a]: Einheit der Klagen (Preis, Reparatur je Punkt).
            "Werkzeugliste.java -> \"Mark\"",
            "Werkzeugliste.java -> \"Mark\"",
            "Wettbewerbsliste.java -> \"Mark\"",
            "Wettbewerbsliste.java -> \"Mark\"",
            "Wettbewerbswache.java -> \" Mark, \"",
            "Wettbewerbswache.java -> \" Mark)\"",
            "Wirtschaftsliste.java -> \"Mark\"",
            "Wirtschaftsliste.java -> \"Mark je Feld\"",
            "Wirtschaftsliste.java -> \"Mark\"",
            // Die vier Saetze der Grundsteuer [06.12.2026] - Klagen an den Betreiber.
            "Wirtschaftsliste.java -> \"Mark\"",
            "Wirtschaftsliste.java -> \"Mark\"",
            "Wirtschaftsliste.java -> \"Mark\"",
            "Wirtschaftsliste.java -> \"Mark\"",
            // Die Einheit des Sprungschutzes und die Rechenprobe der Wolkeninseln -
            // beide gehen an den Betreiber. Der Spieler liest den Preis einer Insel
            // ueber sprache.betrag, und ab Werk ist er gratis.
            "Wolkenliste.java -> \"Mark einmalig\"",
            // Und die zwei Stellen des Biompreises [Teil F]: die Einheit seines
            // Sprungschutzes und die Klammer in der Rechenprobe.
            "Wolkenliste.java -> \"Mark je Wechsel\"",
            "Wolkenliste.java -> \" Mark je Insel\"",
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // Die Hausmiete [08.12.2026, D1]: die Einheit des Sprungschutzes und die Klage
            // ueber eine neue Stufe - beide an den Betreiber.
            "Hausliste.java -> \"Mark\"",
            // Die Heirat [B39]: die Einheit des Sprungschutzes und der Startbericht - an den
            // Betreiber.
            "Heiratliste.java -> \"Mark\"",
            "Heiratliste.java -> \"Mark\"",
            "Heiratliste.java -> \" Mark (\"",
            "Heiratliste.java -> \" Mark nach \"",
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // Der Stall [C5]: die Einheit des Sprungschutzes - an den Betreiber.
            "Stallliste.java -> \"Mark\"",
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // Die Gedenktafeln [D11]: Einheit des Sprungschutzes und Rechenprobe des Lesers -
            // an den Betreiber.
            "Gedenkliste.java -> \"Mark\"",
            "Gedenkliste.java -> \" Mark, Ablehnung \"",
            "Gedenkliste.java -> \" Mark.\"",
            // [V45] Hochwald-Sicherung: Einheit der Klagen - an den Betreiber.
            "Hochwaldliste.java -> \"Mark\"",
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // Das Stadtfest [E17]: Einheit des Sprungschutzes und Rechenprobe des Lesers -
            // an den Betreiber.
            "Festliste.java -> \"Mark\"",
            "Festliste.java -> \" Mark/\"",
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            "Wolkenliste.java -> \" Mark)\"");


    /**
     * Das Geldwort in einem Zeichenkettenliteral - und nur dort.
     *
     * <p>Die Wortgrenzen sind die Sache selbst: Ohne sie traefe die Suche
     * {@code Markstadt}, {@code Marke} und {@code Markierung}, und die Tafel
     * stuende voller Stellen, die mit Geld nichts zu tun haben. Kommentare liest
     * {@link Quellen#text} ohnehin nicht mit.
     */
    private static final Pattern GELDWORT = Pattern.compile(
            "\"[^\"]*\\bMark\\b[^\"]*\"");

    /** Dasselbe fuer die Goldmark [35j-7] - GELDWORT sieht sie nicht (keine Wortgrenze). */
    private static final Pattern GOLDWORT = Pattern.compile(
            "\"[^\"]*\\bGoldmark\\b[^\"]*\"");

    /**
     * Die erlaubten Goldmark-Woerter im Programm [35j-7] - aus dem roten Lauf, nicht
     * abgeschrieben. Sortiert wie 10e.
     */
    private static final List<String> GOLDWORT_IM_PROGRAMM = List.of(
            // Alle an den Betreiber, ins Protokoll oder in eine Klage beim Bau - was ein
            // Spieler liest, kommt aus der Sprachdatei (Stand 35j-7, aus dem roten Lauf).
            // Drachenfluege [E40, Merge 40]: Einheit der Klage und Startbericht - an den Betreiber.
            "Drachenliste.java -> \" Goldmark, \"",
            "Drachenliste.java -> \"Goldmark\"",
            "FreimarkenPlugin.java -> \" Goldmark\"",
            "FreimarkenPlugin.java -> \" Speicher - nach einem Neustart sind sie weg, die"
                    + " bezahlten Goldmark\"",
            "FreimarkenPlugin.java -> \"Goldmark: eigene Kasse, Startguthaben 0 - \"",
            "Lotterieliste.java -> \" gibt es nicht mehr [entschieden 11.12.2026: Goldmark kommt aus\"",
            "Lotterieliste.java -> \" ist goldmark - Goldmark-Gewinne\"",
            "Muenzliste.java -> \" Achtung, nicht in Mark: Die Goldmark ist die grobe Einheit,"
                    + " der\"",
            "Muenzliste.java -> \" Goldmark (\"",
            "Muenzliste.java -> \" Goldmark bleiben zu sehen.\"",
            "Muenzliste.java -> \" Mark je Goldmark.\"",
            "Muenzliste.java -> \" Mark je Goldmark.\"",
            "Muenzliste.java -> \" Posten ohne Gegenstaende waere Goldmark fuer nichts. Dieser\"",
            "Muenzliste.java -> \" ist leer - ein Posten ohne Gegenstaende waere Goldmark\"",
            "Muenzliste.java -> \". Kontostand und Verlauf der Goldmark bleiben zu sehen.\"",
            "ParzellenBefehle.java -> \" Goldmark\"",
            "SchmiedBefehle.java -> \" Goldmark\"",
            "Schmiedeliste.java -> \", in Goldmark \"",
            "Stadtmenue.java -> \" Goldmark\"",
            "Stadtmenue.java -> \" Goldmark, WAPPEN) - das\"",
            "Wappenliste.java -> \" Goldmark, Aendern \"",
            "Wappenliste.java -> \" Goldmark.\"",
            "Wechselliste.java -> \" Goldmark am Tag (\"",
            "Wechselliste.java -> \" Mark je Goldmark, beliebig oft wiederholbar. Der Rueckweg"
                    + " darf\"",
            "Wechselliste.java -> \" Mark je Goldmark; eine 0 waere ein\"",
            "Wechselliste.java -> \"). Goldmark laesst sich kaufen und nicht zurueckwechseln.\"",
            "Wechselliste.java -> \": der RUECKWEG IST ZU. Goldmark laesst sich kaufen und"
                    + " nicht mehr\"",
            "Wechselliste.java -> \"Wechselstube: 1 Goldmark kostet \"");

    /**
     * Die Marke fuer die Aufschrift eines Reiseziels.
     *
     * <p>Eine EIGENE Marke und nicht dieselbe wie {@link #WARNUNG}: Es sind zwei
     * unabhaengige Sachverhalte, und mit einer gemeinsamen Marke koennte 10e nicht mehr
     * zusichern, dass sie verschwindet, sobald ihr Grund weg ist. Der Doppelpunkt steht
     * HINTER der Klammer, damit {@code contains(WARNUNG)} diese Marke nicht trifft.
     */
    private static final String WARNUNG_REISEZIEL = "HALB IN KRAFT (Reiseziel):";

    /**
     * Die Marke fuer den Hinweis, der auch im Programm stand.
     *
     * <p>Seit dem zweiten Zug von Schritt 6 steht sie in der Vorlage NICHT mehr, und
     * genau darauf besteht 10g: Der zweite Ort ist jetzt ein Blatt derselben Datei.
     */
    private static final String WARNUNG_TORHINWEIS = "HALB IN KRAFT (Torhinweis):";

    /**
     * Der Satzschwanz, der an zwei Orten wortgleich steht.
     *
     * <p>Mit dem fuehrenden Gedankenstrich und dem Punkt am Ende: So trifft die Suche
     * den Schwanz und nicht jede Erwaehnung des Bundesmarktes.
     *
     * <p>Gemessen und darum aufgeschrieben: Diese Suche sieht den Schwanz nur, wenn er
     * in EINEM Zeichenkettenliteral steht. Ein Satz, der im Quelltext mit {@code +} auf
     * zwei Zeilen verteilt wird und dabei mitten im Schwanz bricht, bleibt fuer 10g
     * unsichtbar - belegt durch einen Eingriff am 05.11.2026, bei dem ein
     * handgeschriebener Rueckfall in {@code Portalwache} nur 31q rot machte und diese
     * Probe gruen liess. Fuer die Richtung, die heute gilt, ist das harmlos; wer den
     * Schwanz je wieder in das Programm holt, verlaesst sich besser nicht darauf.
     */
    private static final String TORHINWEIS = " - oder durch ein Tor in den Torhaeusern.";

    /**
     * Eine Aufschrift, die als Zeichenkette aus dem Programm in eine Reise geht.
     *
     * <p>{@code [^;]} und nicht {@code .}: So kann ein Treffer nicht vom Aufruf in eine
     * ganz andere Anweisung mit einer Zeichenkette laufen.
     */
    private static final Pattern AUFSCHRIFT_IM_PROGRAMM = Pattern.compile(
            "reise\\s*[.]\\s*fuehre\\s*\\([^;]*\"");

    private static String hinter(String marke) {
        for (String zeile : Sprachprobe.vorlagentext().lines().toList()) {
            int stelle = zeile.indexOf(marke);
            if (stelle >= 0) {
                return zeile.substring(stelle + marke.length());
            }
        }
        throw new AssertionError("Der Kopf von " + Sprachliste.VORLAGE + " nennt \""
                + marke + "\" nicht - ohne das Beispiel ist die Escape-Regel eine"
                + " Behauptung ohne Probe.");
    }
}
