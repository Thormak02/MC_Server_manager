package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.GeschenkNutzlast;
import de.freimarken.kern.Geschenkgruss;
import de.freimarken.kern.Geschenkgrussablage;
import de.freimarken.kern.SpeicherGeschenkgruesse;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Nachricht an den Empfaenger eines Shop-Kaufs [24.12.2026]: der Konsolenzweig
 * {@code freimarken geschenk}, die Zustellung und die Saetze.
 */
@DisplayName("Geschenknachricht")
class GeschenkboteTest {

    private static final UUID ANNA = Spielerprobe.kennungAus(12801);
    private static final UUID BERT = Spielerprobe.kennungAus(12802);

    private final SpeicherGeschenkgruesse speicher = new SpeicherGeschenkgruesse();
    private final Stoerbar ablage = new Stoerbar(speicher);
    private final AtomicReference<Instant> jetzt = new AtomicReference<>(
            Instant.parse("2026-12-24T12:00:00Z"));
    private final Map<UUID, Spielerprobe> da = new HashMap<>();
    private final List<String> protokoll = new ArrayList<>();
    private final List<Component> annaLas = new ArrayList<>();
    private final List<Component> bertLas = new ArrayList<>();
    /** Gesetzt, wenn eine Probe die Reihenfolge der Faeden selbst bestimmt. */
    private Deque<Runnable> wartend;
    private Logger logger;
    private Spielerprobe anna;
    private Geschenkbote bote;

    /** Eine Ablage, die auf Wunsch wirft - die Meldung traegt einen Inhalt, wie bei SQL. */
    private static final class Stoerbar implements Geschenkgrussablage {
        private final Geschenkgrussablage innen;
        private boolean legen;
        private boolean lesen;
        private boolean vermerken;

        private Stoerbar(Geschenkgrussablage innen) {
            this.innen = innen;
        }

        private static void wirf(boolean ja) {
            if (ja) {
                throw new IllegalStateException("GEHEIM in der Meldung");
            }
        }

        @Override
        public boolean lege(Geschenkgruss gruss) {
            wirf(legen);
            return innen.lege(gruss);
        }

        @Override
        public List<Geschenkgruss> ungelesen(UUID spieler) {
            wirf(lesen);
            return innen.ungelesen(spieler);
        }

        @Override
        public boolean vermerkeGelesen(String bestellung, UUID spieler, Instant am) {
            wirf(vermerken);
            return innen.vermerkeGelesen(bestellung, spieler, am);
        }

        @Override
        public int raeumeAuf(Instant grenze, int hoechstens) {
            return innen.raeumeAuf(grenze, hoechstens);
        }
    }

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord eintrag) {
                protokoll.add(eintrag.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        anna = new Spielerprobe("Anna", ANNA).schreibtNach(annaLas);
        da.put(ANNA, anna);
        da.put(BERT, new Spielerprobe("Bert", BERT).schreibtNach(bertLas));
        bote = bote(ablage);
    }

    private Geschenkbote bote(Geschenkgrussablage mit) {
        return new Geschenkbote(mit, Sprachprobe.spracheAusDemJar(),
                wer -> da.containsKey(wer) ? da.get(wer).spieler() : null,
                new Kiauskunft.Faeden() {
                    @Override
                    public void hintergrund(Runnable arbeit) {
                        nimm(arbeit);
                    }

                    @Override
                    public void haupt(Runnable arbeit) {
                        nimm(arbeit);
                    }
                }, jetzt::get, logger);
    }

    private void nimm(Runnable arbeit) {
        if (wartend == null) {
            arbeit.run();
        } else {
            wartend.add(arbeit);
        }
    }

    private static String text(List<Component> zeilen) {
        return String.join(" | ", zeilen.stream()
                .map(z -> PlainTextComponentSerializer.plainText().serialize(z)).toList());
    }

    private static String zeile(String bestellung, UUID wer, GeschenkNutzlast inhalt) {
        return "freimarken geschenk " + bestellung + " " + wer + " " + inhalt.schreibe();
    }

    private static GeschenkNutzlast von(String name, String gruss) {
        return new GeschenkNutzlast(true, "55 Goldmark", name, false, gruss);
    }

    private Befehlsprobe baum(BundBefehle.Geschenkzweig zweig) {
        return new Befehlsprobe(List.of(new BundBefehle(Sprachprobe.spracheAusDemJar(),
                new BundBefehle.Stand("0.1.0", "25", "1.21.4", false),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Commands.literal("spielzeit"), Commands.literal("blockbuch"),
                Commands.literal("chronik"), null, null, null, null, null, null, null,
                null, null, -3, 2, null).geschenkEinhaengen(zweig).freimarken()));
    }

    @Test
    @DisplayName("128-p1 Online: sofort, nur an den Empfaenger, als gelesen vermerkt; dieselbe"
            + " Zeile noch einmal ist folgenlos; die Bestellnummer steht nie beim Spieler")
    void online() throws CommandSyntaxException {
        Befehlsprobe baum = baum(bote);
        String zeile = zeile("FM-ABCDEFGH", ANNA, von("Bert", "Viel Spass!"));
        baum.tippeAufDerKonsole(zeile);
        assertEquals("Bert schenkt dir 55 Goldmark. | \"Viel Spass!\"", text(annaLas));
        assertEquals(List.of(), speicher.ungelesen(ANNA));
        baum.tippeAufDerKonsole(zeile);
        bote.liefere(ANNA);
        assertEquals(2, annaLas.size(), "nie zweimal");
        assertEquals(List.of(), bertLas);
        assertFalse(annaLas.toString().contains("FM-ABCDEFGH"), "auch nicht im Hover");
        List<String> konsole = baum.konsoleBild();
        assertTrue(konsole.get(0).contains("FM-ABCDEFGH: gespeichert"), konsole.toString());
        assertTrue(konsole.get(1).contains("FM-ABCDEFGH: schon da"), konsole.toString());
        assertFalse(konsole.toString().contains("Viel Spass"), konsole.toString());
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("128-p2 Offline: beim Betreten, auch nach Monaten, alle, die aelteste zuerst")
    void offline() throws CommandSyntaxException {
        da.remove(ANNA);
        Befehlsprobe baum = baum(bote);
        baum.tippeAufDerKonsole(zeile("FM-ZZZZZZZZ", ANNA, von("Bert", "")));
        jetzt.set(jetzt.get().plusSeconds(60));
        baum.tippeAufDerKonsole(zeile("FM-AAAAAAAA", ANNA, von("Carl", "Hallo")));
        assertTrue(baum.konsoleBild().get(1).contains("beim naechsten Betreten"));
        assertEquals(List.of(), annaLas);
        jetzt.set(jetzt.get().plus(Duration.ofDays(200)));
        bote.takt();
        da.put(ANNA, anna);
        bote.liefere(ANNA);
        assertEquals("Bert schenkt dir 55 Goldmark. | Carl schenkt dir 55 Goldmark. |"
                + " \"Hallo\"", text(annaLas));
        bote.liefere(ANNA);
        bote(ablage).liefere(ANNA);
        assertEquals(3, annaLas.size(), "nie zweimal, auch nicht nach einem Neustart");
    }

    @Test
    @DisplayName("128-p3 Konsole und Beitritt finden dieselbe Zeile zugleich: einmal gesendet")
    void zugleich() {
        wartend = new ArrayDeque<>();
        da.remove(ANNA);
        bote.nimm(net.kyori.adventure.audience.Audience.empty(), "FM-ABCDEFGH",
                ANNA.toString(), von("Bert", "").schreibe());
        wartend.poll().run(); // abgelegt, die Zustellung wartet
        da.put(ANNA, anna);
        bote.liefere(ANNA);
        while (!wartend.isEmpty()) {
            wartend.pollLast().run(); // der Beitritt kommt der Konsole zuvor
        }
        assertEquals("Bert schenkt dir 55 Goldmark.", text(annaLas));
        assertEquals(List.of(), speicher.ungelesen(ANNA));
    }

    @Test
    @DisplayName("128-p4 Die Saetze: eigener Kauf, Name, Gast, anonym - der Gast-Zusatz fehlt"
            + " nie, wenn ein Gastname dasteht")
    void saetze() {
        assertEquals("Dein Kauf ist freigeschaltet: 30 Tage Foerderer.", text(bote.zeilen(
                new GeschenkNutzlast(false, "30 Tage Foerderer", "", false, ""))));
        assertEquals("Bert schenkt dir 55 Goldmark.", text(bote.zeilen(von("Bert", ""))));
        assertEquals("Bert (Gast der Spielerseite) schenkt dir 55 Goldmark. | \"Hallo\"",
                text(bote.zeilen(new GeschenkNutzlast(true, "55 Goldmark", "Bert", true,
                        "Hallo"))));
        assertEquals("Jemand schenkt dir 55 Goldmark. | \"Hallo\"",
                text(bote.zeilen(von("", "Hallo"))));
        assertEquals("Jemand schenkt dir 55 Goldmark.", text(bote.zeilen(
                new GeschenkNutzlast(true, "55 Goldmark", "", true, ""))));
        // Was nach dem Saeubern leer ist, zaehlt als leer.
        assertEquals("Jemand schenkt dir 55 Goldmark.",
                text(bote.zeilen(von("\u200b", " \u202e "))));
    }

    @Test
    @DisplayName("128-p5 Reiner Text: Tags und Platzhalter stehen woertlich da, Farbcodes und"
            + " Steuerzeichen fallen weg")
    void reinerText() {
        List<Component> zeilen = bote.zeilen(new GeschenkNutzlast(true, "<red>55</red>",
                "\u00a7cB{was}rt", false,
                "<click:run_command:/op Anna>hier</click>\u00a7l {von}\t<bold>fett</bold>"));
        assertEquals("B{was}rt schenkt dir <red>55</red>. |"
                + " \"<click:run_command:/op Anna>hier</click> {von} <bold>fett</bold>\"",
                text(zeilen));
        List<Component> alle = new ArrayList<>();
        zeilen.forEach(z -> sammle(z, alle));
        for (Component teil : alle) {
            assertNull(teil.clickEvent());
            assertFalse(teil.style().hasDecoration(TextDecoration.BOLD));
        }
    }

    private static void sammle(Component wurzel, List<Component> alle) {
        alle.add(wurzel);
        wurzel.children().forEach(kind -> sammle(kind, alle));
    }

    @Test
    @DisplayName("128-p6 Kaputt: nichts abgelegt, eine Warnung ohne Inhalt; unvollstaendig:"
            + " die Benutzung")
    void kaputt() throws CommandSyntaxException {
        Befehlsprobe baum = baum(bote);
        String gut = von("GEHEIM", "GEHEIM").schreibe();
        baum.tippeAufDerKonsole("freimarken geschenk FM-0 " + ANNA + " " + gut);
        baum.tippeAufDerKonsole("freimarken geschenk FM-ABCDEFGH 1-2-3-4-5 " + gut);
        baum.tippeAufDerKonsole("freimarken geschenk FM-ABCDEFGH " + ANNA + " " + gut + "=");
        baum.tippeAufDerKonsole("freimarken geschenk FM-ABCDEFGH " + ANNA + " " + gut + " x");
        assertEquals(4, protokoll.size(), protokoll.toString());
        for (String eintrag : protokoll) {
            assertFalse(eintrag.contains("GEHEIM") || eintrag.contains(gut), eintrag);
        }
        baum.tippeAufDerKonsole("freimarken geschenk");
        baum.tippeAufDerKonsole("freimarken geschenk FM-ABCDEFGH");
        baum.tippeAufDerKonsole("freimarken geschenk FM-ABCDEFGH " + ANNA);
        List<String> konsole = baum.konsoleBild();
        assertEquals(7, konsole.size(), konsole.toString());
        for (int i = 0; i < 7; i++) {
            assertTrue(konsole.get(i).contains(i < 4 ? "kaputt" : "<nutzlast>"),
                    konsole.toString());
        }
        assertEquals(List.of(), annaLas);
        assertEquals(List.of(), speicher.ungelesen(ANNA));
    }

    @Test
    @DisplayName("128-p7 Im Spiel gibt es den Zweig nicht; ohne Datenbank und ohne Boten aendert"
            + " er nichts")
    void nurDieKonsole() throws CommandSyntaxException {
        String zeile = zeile("FM-ABCDEFGH", ANNA, von("Bert", ""));
        Spielerprobe op = new Spielerprobe("Op", Spielerprobe.kennungAus(12803),
                BundBefehle.RECHT_FREISCHALTUNG, BundBefehle.RECHT_GELD);
        assertThrows(CommandSyntaxException.class, () -> baum(bote).tippe(zeile, op));
        Befehlsprobe ohneDatenbank = baum(bote(null));
        ohneDatenbank.tippeAufDerKonsole(zeile);
        assertTrue(ohneDatenbank.konsoleBild().get(0).contains("keine Datenbank"));
        Befehlsprobe ohneBoten = baum(null);
        ohneBoten.tippeAufDerKonsole(zeile);
        assertTrue(ohneBoten.konsoleBild().get(0).contains("nicht bereit"));
        assertEquals(List.of(), annaLas);
    }

    @Test
    @DisplayName("128-p8 Datenbank faellt aus: nichts gesendet ohne Zeile, nichts doppelt ohne"
            + " Vermerk, und das Protokoll nennt keinen Inhalt")
    void stoerungen() throws CommandSyntaxException {
        Befehlsprobe baum = baum(bote);
        String zeile = zeile("FM-ABCDEFGH", ANNA, von("Bert", ""));
        ablage.legen = true;
        baum.tippeAufDerKonsole(zeile);
        assertTrue(baum.konsoleBild().get(0).contains("GESTOERT"));
        assertEquals(List.of(), annaLas);
        // Der Manager versucht es wieder; jetzt scheitert nur der Vermerk.
        ablage.legen = false;
        ablage.vermerken = true;
        baum.tippeAufDerKonsole(zeile);
        assertEquals(1, annaLas.size());
        assertEquals(1, speicher.ungelesen(ANNA).size());
        ablage.lesen = true;
        bote.liefere(ANNA);
        ablage.lesen = false;
        ablage.vermerken = false;
        bote.liefere(ANNA);
        assertEquals(1, annaLas.size(), "in diesem Lauf nicht noch einmal");
        assertEquals(List.of(), speicher.ungelesen(ANNA), "der Vermerk ist nachgeholt");
        assertEquals(3, protokoll.size(), protokoll.toString());
        assertFalse(protokoll.toString().contains("GEHEIM"), protokoll.toString());
    }

    @Test
    @DisplayName("128-p9 Aufraeumen: gelesen nach 90 Tagen weg, vorher nicht")
    void aufraeumen() throws CommandSyntaxException {
        baum(bote).tippeAufDerKonsole(zeile("FM-ABCDEFGH", ANNA, von("Bert", "")));
        Geschenkgruss nochmal = new Geschenkgruss("FM-ABCDEFGH", ANNA, von("Bert", ""),
                jetzt.get());
        jetzt.set(jetzt.get().plus(Duration.ofDays(90)));
        bote.takt();
        assertFalse(speicher.lege(nochmal), "nach genau 90 Tagen noch da");
        jetzt.set(jetzt.get().plusSeconds(1));
        bote.takt();
        assertTrue(speicher.lege(nochmal), "danach weg");
        assertEquals(1, protokoll.size(), protokoll.toString());
    }

    @Test
    @DisplayName("128-p10 Das Plugin verdrahtet den Boten: Ablage, Beitritt, Aufraeumlauf,"
            + " Konsolenzweig")
    void pluginVerdrahtet() {
        // Das Plugin startet in keiner Probe - der Quelltext haelt diese Zeilen.
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java nicht gefunden")));
        for (String zeile : List.of(
                "richteGeschenkboteEin();",
                "new de.freimarken.daten.MariaGeschenkgruesse(datenbank)",
                "getServer().getPluginManager().registerEvents(geschenkbote, this);",
                "getServer().getScheduler().runTaskTimer(this, geschenkbote::takt, 1_200L, 72_000L);",
                ".geschenkEinhaengen(geschenkbote)")) {
            assertTrue(plugin.contains(zeile), "FreimarkenPlugin fehlt: " + zeile);
        }
    }
}
