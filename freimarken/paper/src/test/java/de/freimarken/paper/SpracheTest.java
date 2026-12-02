package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der eine Ausgang nach Adventure.
 *
 * <p>Die drei Zusagen, die hier haengen: Ein eingesetzter Wert wird von keinem zweiten Lauf
 * mehr angesehen; ein vergessener Wert ist LAUT und bricht nichts ab; und die Zahlform ist
 * nebenlaeufig haltbar, weil nichts sie teilt.
 */
class SpracheTest {

    private static Satz satzZu(String pfad, String... platzhalter) {
        return Sprachprobe.Probesatz.von(pfad, Satz.Art.SATZ, platzhalter);
    }

    @Test
    @DisplayName("26 - ein Wert kommt zeichengleich an, mit Klammern und Tags darin")
    void werteInEinemDurchgang() {
        // Gemessen an Adventure 5.2.0: MiniMessage liest den WORTLAUT, replaceText ersetzt
        // danach in EINEM Baumdurchlauf durch BLAETTER. Waere der Wert erst gespleisst und
        // dann geparst, kaeme ein <red> aus einer Spielereingabe als wirklich rot beim
        // Spieler an - eine Textfaelschung aus einer fremden Meldung.
        Satz satz = satzZu("probe.wert", "meldung");
        Sprache sprache = new Sprache(new Sprachstand(Sprachprobe.buch(List.of(satz),
                "probe.wert", "<gray>Lesefehler: {meldung}</gray>")));
        String fremd = "expected <block end>, but found '}' - dazu {betrag}, <red>rot</red>"
                + " und ein Backslash \\";

        var zeilen = sprache.bau(satz, 1L, Einsatz.von("meldung", fremd));

        assertEquals(1, zeilen.size());
        assertEquals("Lesefehler: " + fremd, Sprachprobe.nurText(zeilen.get(0)));
        // Und als Bild: die Farbe des SATZES gilt, die aus dem Wert nicht.
        //
        // DER SATZ DIESER PROBE TRAEGT EIN VANILLATAG, und das ist seit der Farbwelt
        // [21.11.2026] eine zweite Zusage: Der Kopf der Sprachdatei sagt dem Betreiber,
        // die Farben, die Minecraft kennt, wirkten weiter - hier steht, dass das stimmt.
        // Die Saetze der ausgelieferten Datei nennen dagegen alle eine ROLLE.
        assertEquals("&7Lesefehler: " + fremd, Sprachprobe.bild(zeilen.get(0)));
    }

    @Test
    @DisplayName("27 - ein vergessener Wert ist laut und sendet den Satz mit Klammern")
    void vergessenerWertIstLautUndSendetDenAusgelieferten() {
        Satz satz = satzZu("probe.vergessen", "zeit", "betrag");
        Sprache sprache = new Sprache(new Sprachstand(Sprachprobe.buch(List.of(satz),
                "probe.vergessen", "<gray>{zeit} und {betrag}</gray>")));

        var zeilen = sprache.bau(satz, 1L, Einsatz.von("zeit", "14:37"));

        // Nicht abbrechen: Der Spieler sieht {betrag} und weiss, dass etwas kaputt ist;
        // bei einem abgebrochenen Befehl wuesste er nur, dass nichts geschieht.
        assertEquals(1, zeilen.size());
        String text = Sprachprobe.nurText(zeilen.get(0));
        assertTrue(text.contains("{betrag}"), text);
        assertFalse(text.isBlank(), "eine leere Chatzeile waere der eine Fehler, den"
                + " niemand mehr zuordnet");
    }

    @Test
    @DisplayName("28 - eine Umbruchmarke wird zu mehreren Zeilen, mit Einzug und Farbe")
    void umbruchWirdZuMehrerenZeilen() {
        // Der Server kennt die Chatbreite des Clients nicht, kann also nicht selbst
        // brechen. Mit der Umbruchmarke bleibt die Zeilenstruktur eine Entscheidung des
        // Betreibers - und die Farbe gilt fuer alle Zeilen, weil das Tag den ganzen Wert
        // umschliesst.
        Satz satz = satzZu("probe.drei");
        Sprache sprache = new Sprache(new Sprachstand(Sprachprobe.buch(List.of(satz),
                "probe.drei", "<gray>  Der Weg wird dein Bauland.\n  Beim Auftrennen"
                        + " kommt er zurueck.</gray>")));

        var zeilen = sprache.bau(satz, 1L, Einsatz.keine());

        assertEquals(2, zeilen.size(), "bekommen: " + Sprachprobe.bild(zeilen));
        assertEquals("&7  Der Weg wird dein Bauland.", Sprachprobe.bild(zeilen.get(0)));
        assertEquals("&7  Beim Auftrennen kommt er zurueck.",
                Sprachprobe.bild(zeilen.get(1)), "der Einzug der Folgezeile steht in der"
                        + " Datei, hinter der Umbruchmarke");
    }

    @Test
    @DisplayName("29 - zehn Faeden formatieren zeichengleich")
    void zweiFaedenFormatierenGleich() throws InterruptedException {
        // Verglichen wird das EXAKTE Ergebnis und nicht ein Muster: Ein Muster wie
        // ^[0-9.]+ Mark$ erfuellt auch der Schrott eines geteilten DecimalFormat
        // ("1.0001.000 Mark" fuer 1000). Jetzt ist die Probe nicht wahrscheinlich, sondern
        // bestimmt rot.
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        List<Long> zahlen = List.of(0L, 1L, 1000L, 25_000L, 400_000L, 1_234_567_890L);
        List<String> erwartet = List.of("0 Mark", "1 Mark", "1.000 Mark", "25.000 Mark",
                "400.000 Mark", "1.234.567.890 Mark");

        List<String> fehler = new CopyOnWriteArrayList<>();
        CountDownLatch los = new CountDownLatch(1);
        CountDownLatch fertig = new CountDownLatch(10);
        List<Thread> faeden = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Thread faden = new Thread(() -> {
                try {
                    los.await();
                    for (int lauf = 0; lauf < 200; lauf++) {
                        for (int n = 0; n < zahlen.size(); n++) {
                            String gebaut = sprache.betrag(zahlen.get(n));
                            if (!erwartet.get(n).equals(gebaut)) {
                                fehler.add(zahlen.get(n) + " wurde \"" + gebaut
                                        + "\", erwartet \"" + erwartet.get(n) + "\"");
                            }
                        }
                    }
                } catch (InterruptedException unterbrochen) {
                    Thread.currentThread().interrupt();
                } finally {
                    fertig.countDown();
                }
            });
            faeden.add(faden);
            faden.start();
        }
        los.countDown();
        assertTrue(fertig.await(60L, TimeUnit.SECONDS), "die Faeden sind nicht fertig"
                + " geworden");
        for (Thread faden : faeden) {
            faden.join();
        }
        assertEquals(List.of(), fehler);
    }

    @Test
    @DisplayName("29b - kein Zwischenspeicher fuer Zahlen, und Sprache hat ein Feld")
    void keinZwischenspeicherFuerZahlen() throws IOException {
        // Die Strukturzusage, ohne die "es gibt kein Feld, das sie teilen koennten" eine
        // Behauptung bleibt. Sie wird rot, sobald jemand wieder zwischenspeichert - so wie
        // Betraege es bis zum 04.11.2026 tat.
        List<String> gefunden = new ArrayList<>();
        for (Path quelle : Quellen.alle()) {
            int nummer = 0;
            for (String zeile : Files.readAllLines(quelle)) {
                nummer++;
                // Genau vier Leerzeichen Einzug: In diesem Quelltext stehen Felder auf
                // dieser Ebene und oertliche Veraenderliche auf acht oder mehr.
                if (zeile.matches("^ {4}(private |protected |public |static |final |)*"
                        + "(NumberFormat|DecimalFormat)\\s+\\w+.*")) {
                    gefunden.add(quelle.getFileName() + ":" + nummer + " " + zeile.trim());
                }
            }
        }
        assertEquals(List.of(), gefunden, "ein geteiltes NumberFormat liefert"
                + " nebenlaeufig keinen falschen Betrag, sondern Schrott");

        List<String> felder = new ArrayList<>();
        for (Field feld : Sprache.class.getDeclaredFields()) {
            if (!Modifier.isStatic(feld.getModifiers())) {
                felder.add(Modifier.toString(feld.getModifiers()) + " "
                        + feld.getType().getSimpleName() + " " + feld.getName());
            }
        }
        assertEquals(List.of("private final Sprachstand stand"), felder,
                "Sprache hat genau EIN Feld, und das ist der Halter - was neuladbar ist,"
                        + " wird beim Gebrauch gefragt und nie beim Bauen"
                        + " festgeschrieben");
    }

    @Test
    @DisplayName("29c - ein Satz einer OFFENEN FAMILIE ohne Zeile antwortet mit seinem Pfad")
    void offeneFamilieOhneZeile() {
        // BEFUND DER PRUEFRUNDE (20.11.2026), und es ist der schwerste von Teil G: Drei
        // Javadocs, eine Startmeldung und die ausgelieferte Vorlage sagen zu, ein Posten
        // ohne Namenszeile bleibe kaufbar und zeige seinen Pfad. Gebaut war es nicht.
        //
        // Was wirklich geschah: Der Betreiber traegt einen fuenften Posten in die
        // config.yml ein und vergisst muenzhaus.posten.schmiedehut in der sprache.yml.
        // Danach wirft JEDER Muenzhausbefehl - auch die vier richtigen Posten sind weg -,
        // und ein Kauf bucht ab, liefert, schreibt die Goldbuchzeile und antwortet dann
        // mit einer roten englischen Serverzeile. Der Spieler haelt den Kauf fuer
        // gescheitert und tippt ihn ein zweites Mal: zweimal bezahlt.
        //
        // Dieselbe Luecke hatte der Zwilling aus Teil E (Aufgabenname) - eine Stelle
        // loest beide ein.
        Sprache sprache = Sprachprobe.spracheAusDemJar();

        assertEquals("muenzhaus.posten.schmiedehut",
                sprache.wort(new Muenzname("schmiedehut"), Einsatz.keine()));
        assertEquals("wolke.aufgabe.gibtesnicht",
                sprache.wort(new Aufgabenname("gibtesnicht"), Einsatz.keine()));
    }

    @Test
    @DisplayName("29d - fuer JEDEN ANDEREN Pfad bleibt ein fehlender Satz ein WURF")
    void fremderPfadBleibtEinWurf() {
        // Die Gegenrichtung, und sie ist die wichtigere Haelfte: Ein Rueckfall fuer alles
        // machte aus jedem vergessenen Satz eine Chatzeile mit einem technischen Pfad -
        // genau die stumme Luecke, gegen die Sprachbuch.hole gebaut ist. Ein Buch ist
        // vollstaendig oder es entsteht nicht.
        Satz fremd = satzZu("probe.fehlt");
        Sprachbuch luecke = Sprachprobe.buch(List.of(fremd), "probe.anderes", "da");

        assertThrows(IllegalStateException.class, () -> luecke.wortlaut(fremd));
    }

    // ------------------------------------------ Stuecke einsetzen [Plan 15 Zeile 18a]

    /** Ein Probesatz fuer die Chatzeile - mit Farbe um den ganzen Wortlaut. */
    private static Sprache chatsprache(String wortlaut) {
        Satz satz = satzZu("probe.chat", "titel", "name", "nachricht");
        return new Sprache(new Sprachstand(Sprachprobe.buch(List.of(satz), "probe.chat",
                wortlaut)));
    }

    /** Ob irgendwo im Baum ein Stueck diese Bedingung erfuellt. */
    private static boolean irgendwo(Component knoten, Predicate<Component> frage) {
        if (frage.test(knoten)) {
            return true;
        }
        for (Component kind : knoten.children()) {
            if (irgendwo(kind, frage)) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("29e - eingesetzte Stuecke bleiben ganz: Hinweis, Einfuegen und Uebersetzung")
    void stueckeBleibenGanz() {
        // Der Name im Chat traegt den Hinweis beim Ueberfahren und das Einfuegen per
        // Klick, und ein Stueck kann eine UEBERSETZUNG sein (ein Gegenstand, den jemand
        // im Chat zeigt). Das Zerlegen in Textstuecke, das sprache.bau macht, liesse
        // jede Uebersetzung fallen - darum geht zeileMitTeilen ohne es.
        Satz satz = satzZu("probe.chat", "titel", "name", "nachricht");
        Sprache sprache = chatsprache("<gray>{titel}\\<{name}> {nachricht}</gray>");
        Component name = Component.text("Anna", NamedTextColor.GOLD)
                .hoverEvent(HoverEvent.showText(Component.text("Anna")))
                .insertion("Anna");
        Component nachricht = Component.text("Schau: ")
                .append(Component.translatable("block.minecraft.stone"));

        Component zeile = sprache.zeileMitTeilen(satz, Map.of("titel", Component.empty(),
                "name", name, "nachricht", nachricht));

        assertTrue(irgendwo(zeile, teil -> "Anna".equals(teil.insertion())
                        && teil.hoverEvent() != null
                        && NamedTextColor.GOLD.equals(teil.color())),
                "der Name kam ohne Farbe, Hinweis oder Einfuegen an");
        assertTrue(irgendwo(zeile, teil -> teil instanceof TranslatableComponent uebersetzt
                        && uebersetzt.key().equals("block.minecraft.stone")),
                "die Uebersetzung in der Nachricht ist verschwunden");
        assertTrue(Sprachprobe.nurText(zeile).startsWith("<Anna> Schau: "),
                "der Wortlaut drumherum: " + Sprachprobe.nurText(zeile));
    }

    @Test
    @DisplayName("29f - ein Spielertext bleibt Text: Tags und Marken darin wirken nicht")
    void spielertextBleibtText() {
        Satz satz = satzZu("probe.chat", "titel", "name", "nachricht");
        Sprache sprache = chatsprache("{titel}\\<{name}> {nachricht}");
        String getippt = "<b>fett</b> <red>rot {name} {nachricht}";

        Component zeile = sprache.zeileMitTeilen(satz, Map.of("titel", Component.empty(),
                "name", Component.text("Anna"), "nachricht", Component.text(getippt)));

        assertEquals("<Anna> " + getippt, Sprachprobe.nurText(zeile));
        assertFalse(irgendwo(zeile, teil -> teil.hasDecoration(TextDecoration.BOLD)),
                "ein <b> aus dem Chat wurde fett");
        assertFalse(irgendwo(zeile, teil -> NamedTextColor.RED.equals(teil.color())),
                "ein <red> aus dem Chat wurde rot");
    }

    @Test
    @DisplayName("29g - eine Umbruchmarke wirft, und ein fehlendes Stueck wirft")
    void mehrzeiligUndFehlendWerfen() {
        Satz satz = satzZu("probe.chat", "titel", "name", "nachricht");
        Map<String, Component> alle = Map.of("titel", Component.empty(),
                "name", Component.text("Anna"), "nachricht", Component.text("Hallo"));

        IllegalStateException zwei = assertThrows(IllegalStateException.class,
                () -> chatsprache("{titel}\n\\<{name}> {nachricht}")
                        .zeileMitTeilen(satz, alle));
        assertTrue(zwei.getMessage().contains("probe.chat"), zwei.getMessage());

        IllegalStateException fehlt = assertThrows(IllegalStateException.class,
                () -> chatsprache("{titel}\\<{name}> {nachricht}").zeileMitTeilen(satz,
                        Map.of("titel", Component.empty(), "name", Component.text("Anna"))));
        assertTrue(fehlt.getMessage().contains("{nachricht}"), fehlt.getMessage());

        // DIE GEGENRICHTUNG: Mit allen Stuecken und einer Zeile geht es.
        assertEquals("<Anna> Hallo", Sprachprobe.nurText(
                chatsprache("{titel}\\<{name}> {nachricht}").zeileMitTeilen(satz, alle)));
    }
}
