package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.KiNutzlast;
import de.freimarken.kern.KiZustand;
import de.freimarken.kern.Kifrage;
import de.freimarken.kern.SpeicherKiFragen;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import io.papermc.paper.command.brigadier.Commands;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Auskunft im Chat [19.12.2026, R56 Bahn J56, Entwurf KI-Assistent 2.2, 5, 10]:
 * {@code /frage}, der Hinweis vor der ersten Frage, die Vorabgrenzen, der Konsolenzweig
 * {@code freimarken ki-antwort} und die Zustellung nur an den Fragenden als reiner Text.
 */
@DisplayName("Auskunft im Chat (Bahn J56)")
class KiAuskunftBahnJ56Test {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final String WIKI = "https://die-freimarken.mc.friedrich-dietrich.de/wiki";
    private static final String FOERDERER = "freimarken.mitgliedsstufe.foerderer";
    private static final UUID ANNA = Spielerprobe.kennungAus(5601);
    private static final UUID BERT = Spielerprobe.kennungAus(5602);

    private final SpeicherKiFragen ablage = new SpeicherKiFragen();
    private final AtomicReference<Kiwerte> werte = new AtomicReference<>(
            new Kiwerte(true, 200, 30, 20, 40, 24));
    private final AtomicReference<Instant> jetzt = new AtomicReference<>(
            Instant.parse("2026-12-19T12:00:00Z"));
    private final AtomicLong nanos = new AtomicLong(1_000_000_000_000L);
    private final Map<UUID, Spielerprobe> da = new HashMap<>();
    private final List<LogRecord> protokoll = Collections.synchronizedList(new ArrayList<>());
    private final List<Component> annaLas = new ArrayList<>();
    private final List<Component> bertLas = new ArrayList<>();
    private Logger logger;
    private Kiauskunft auskunft;
    private Spielerprobe anna;
    private Spielerprobe bert;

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
                protokoll.add(eintrag);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        anna = new Spielerprobe("Anna", ANNA, KiFrageBefehle.RECHT).schreibtNach(annaLas);
        bert = new Spielerprobe("Bert", BERT, KiFrageBefehle.RECHT).schreibtNach(bertLas);
        da.put(ANNA, anna);
        da.put(BERT, bert);
        auskunft = auskunft(ablage);
    }

    private Kiauskunft auskunft(de.freimarken.kern.Kifrageablage mit) {
        return new Kiauskunft(mit, werte::get, () -> WIKI, Sprachprobe.spracheAusDemJar(),
                wer -> da.containsKey(wer) ? da.get(wer).spieler() : null,
                Mitgliedsfrage::istMitglied, new Kiauskunft.Faeden() {
                    @Override
                    public void hintergrund(Runnable arbeit) {
                        arbeit.run();
                    }

                    @Override
                    public void haupt(Runnable arbeit) {
                        arbeit.run();
                    }
                }, jetzt::get, nanos::get, () -> BERLIN, logger);
    }

    private static String text(List<Component> zeilen) {
        List<String> klar = new ArrayList<>();
        for (Component zeile : zeilen) {
            klar.add(PlainTextComponentSerializer.plainText().serialize(zeile));
        }
        return String.join(" | ", klar);
    }

    private static String b64(String text) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Hinweis bestaetigt, Mitschrift leer - der gewoehnliche Ausgangspunkt. */
    private void hinweisGelesen(Spielerprobe wer, List<Component> las) {
        ablage.vermerkeHinweis(wer.kennung(), jetzt.get());
        auskunft.liefere(wer.kennung());
        las.clear();
    }

    private String protokollText() {
        StringBuilder alles = new StringBuilder();
        synchronized (protokoll) {
            for (LogRecord r : protokoll) {
                alles.append(r.getLevel()).append(' ').append(r.getMessage()).append('\n');
            }
        }
        return alles.toString();
    }

    private Befehlsprobe baum() {
        return new Befehlsprobe(List.of(new BundBefehle(Sprachprobe.spracheAusDemJar(),
                new BundBefehle.Stand("0.1.0", "25", "1.21.4", false),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Commands.literal("spielzeit"), Commands.literal("blockbuch"),
                Commands.literal("chronik"), null, null, null, null, null, null, null,
                null, null, -3, 2, null).kiAntwortEinhaengen(auskunft).freimarken()));
    }

    // === Schalter und Hinweis =================================================

    @Test
    @DisplayName("56j-p1 an: false - geschlossen, nichts gespeichert; ohne Datenbank ebenso")
    void geschlossen() {
        werte.set(Kiwerte.VORGABE);
        assertFalse(Kiwerte.VORGABE.an(), "ab Werk aus (10.5)");
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "Wie kaufe ich eine Parzelle?");
        assertEquals("Die Auskunft ist gerade geschlossen.", text(annaLas));
        assertEquals(0, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX));
        annaLas.clear();
        werte.set(new Kiwerte(true, 200, 30, 20, 40, 24));
        auskunft(null).stelle(anna.spieler(), "Wie kaufe ich eine Parzelle?");
        assertEquals("Die Auskunft ist gerade geschlossen.", text(annaLas));
    }

    @Test
    @DisplayName("56j-p2 Hinweis vor der ersten Frage: ohne Vermerk keine Frage, Klick auf"
            + " Verstanden fuehrt /frage ok aus, danach geht die Frage")
    void hinweisVorDerErstenFrage() {
        auskunft.stelle(anna.spieler(), "Wie kaufe ich eine Parzelle?");
        String hinweis = text(annaLas);
        assertTrue(hinweis.contains("Die Auskunft ist eine KI.")
                && hinweis.contains("Anthropic in den USA")
                && hinweis.contains("keine persoenlichen Angaben"), hinweis);
        assertEquals(0, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX), "keine Frage");
        // Die Datenschutzzeile oeffnet die Seite, "Verstanden" fuehrt /frage ok aus.
        List<ClickEvent<?>> klicks = new ArrayList<>();
        for (Component zeile : annaLas) {
            if (zeile.clickEvent() != null) {
                klicks.add(zeile.clickEvent());
            }
        }
        assertEquals(2, klicks.size(), hinweis);
        assertEquals(ClickEvent.openUrl(
                "https://die-freimarken.mc.friedrich-dietrich.de/datenschutz/spielserver"),
                klicks.get(0));
        assertEquals(ClickEvent.runCommand("/frage ok"), klicks.get(1));

        annaLas.clear();
        auskunft.stelle(anna.spieler(), "ok");
        assertTrue(ablage.hatHinweis(ANNA));
        assertTrue(text(annaLas).contains("Jetzt kannst du fragen"), text(annaLas));
        annaLas.clear();
        auskunft.stelle(anna.spieler(), "Wie kaufe ich eine Parzelle?");
        assertEquals("Deine Frage ist unterwegs - Frage 1 von 20 heute.", text(annaLas));
        assertEquals(1, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX));
        // Der Fragetext steht nie im Protokoll.
        assertFalse(protokollText().contains("Parzelle"), protokollText());
    }

    @Test
    @DisplayName("56j-p3 /frage ok ueber den Befehlsbaum: ein Argument, und eine Frage, die"
            + " mit ok beginnt, ist eine Frage")
    void okImBaum() throws CommandSyntaxException {
        Befehlsprobe baum = new Befehlsprobe(List.of(
                new KiFrageBefehle(() -> auskunft, Sprachprobe.spracheAusDemJar()).frage()));
        assertEquals(1, baum.tippe("frage ok", anna));
        assertTrue(ablage.hatHinweis(ANNA));
        annaLas.clear();
        assertEquals(1, baum.tippe("frage ok, und wie geht /warp?", anna));
        assertEquals("Deine Frage ist unterwegs - Frage 1 von 20 heute.", text(annaLas));
        annaLas.clear();
        assertEquals(1, baum.tippe("frage", anna));
        assertTrue(text(annaLas).contains("/frage <deine Frage>"), text(annaLas));
        // Ohne Recht gibt es den Befehl nicht.
        assertThrows(CommandSyntaxException.class, () -> baum.tippe("frage hallo",
                new Spielerprobe("Carl", Spielerprobe.kennungAus(5603))));
    }

    // === Vorabgrenzen ==========================================================

    @Test
    @DisplayName("56j-p4 Laenge: 200 Zeichen gehen, 201 nicht; die Grenze kommt aus laenge")
    void laenge() {
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "x".repeat(201));
        assertEquals("Bitte kuerzer fragen - hoechstens 200 Zeichen.", text(annaLas));
        assertEquals(0, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX));
        annaLas.clear();
        auskunft.stelle(anna.spieler(), "x".repeat(200));
        assertEquals(1, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX));
        annaLas.clear();
        werte.set(new Kiwerte(true, 10, 0, 20, 40, 24));
        auskunft.stelle(anna.spieler(), "elf Zeichen");
        assertEquals("Bitte kuerzer fragen - hoechstens 10 Zeichen.", text(annaLas));
    }

    @Test
    @DisplayName("56j-p5 Abklingzeit 30 s zwischen zwei Fragen")
    void abklingzeit() {
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "erste Frage");
        annaLas.clear();
        nanos.addAndGet(Duration.ofSeconds(10).toNanos());
        auskunft.stelle(anna.spieler(), "zweite Frage");
        assertEquals("Einen Moment - deine naechste Frage geht in 20 Sekunden.",
                text(annaLas));
        assertEquals(1, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX));
        annaLas.clear();
        nanos.addAndGet(Duration.ofSeconds(20).toNanos());
        auskunft.stelle(anna.spieler(), "zweite Frage");
        assertEquals("Deine Frage ist unterwegs - Frage 2 von 20 heute.", text(annaLas));
    }

    @Test
    @DisplayName("56j-p6 Tagesrest ohne Mitgliedsstufe: 20, nur zaehlende und offene Fragen,"
            + " Kalendertag Berlin")
    void tagesrestOhneStufe() {
        hinweisGelesen(anna, annaLas);
        // 2026-12-19 23:30 UTC ist in Berlin schon der 20.12., 00:30.
        jetzt.set(Instant.parse("2026-12-19T23:30:00Z"));
        Instant gestern = Instant.parse("2026-12-19T22:30:00Z");
        for (int i = 0; i < 5; i++) {
            ablage.lege(ANNA, "gestern in Berlin", gestern);
        }
        Instant heute = Instant.parse("2026-12-19T23:10:00Z");
        for (int i = 0; i < 19; i++) {
            ablage.lege(ANNA, "heute", heute);
        }
        long stoerung = ablage.lege(ANNA, "heute, gestoert", heute);
        ablage.beantworte(stoerung, new KiNutzlast(KiZustand.STOERUNG, "", ""), heute);
        auskunft.stelle(anna.spieler(), "die zwanzigste");
        assertEquals("Deine Frage ist unterwegs - Frage 20 von 20 heute.", text(annaLas));
        annaLas.clear();
        nanos.addAndGet(Duration.ofMinutes(1).toNanos());
        auskunft.stelle(anna.spieler(), "die einundzwanzigste");
        assertEquals("Du hast heute schon 20 Fragen gestellt (Seite und Chat zusammen)."
                + " Morgen geht es weiter - bis dahin helfen /hilfe und das Wiki.",
                text(annaLas));
    }

    @Test
    @DisplayName("56j-p7 Tagesrest mit Mitgliedsstufe: 40 (Recht freimarken.mitgliedsstufe.*)")
    void tagesrestMitStufe() {
        Spielerprobe foerderer = new Spielerprobe("Anna", ANNA, KiFrageBefehle.RECHT,
                FOERDERER).schreibtNach(annaLas);
        da.put(ANNA, foerderer);
        hinweisGelesen(foerderer, annaLas);
        for (int i = 0; i < 20; i++) {
            ablage.lege(ANNA, "heute", jetzt.get());
        }
        auskunft.stelle(foerderer.spieler(), "die einundzwanzigste");
        assertEquals("Deine Frage ist unterwegs - Frage 21 von 40 heute.", text(annaLas));
    }

    // === Der Rueckweg ueber die Konsole =======================================

    @Test
    @DisplayName("56j-p8 ki-antwort gibt es nur auf der Konsole - fuer jeden Spieler, auch"
            + " mit allen Rechten, ist es ein unbekannter Befehl")
    void nurKonsole() throws CommandSyntaxException {
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "Frage");
        annaLas.clear();
        Befehlsprobe baum = baum();
        String nutzlast = new KiNutzlast(KiZustand.BEANTWORTET, "", "Antwort").schreibe();
        Spielerprobe team = new Spielerprobe("Tilo", Spielerprobe.kennungAus(5609),
                BundBefehle.RECHT_FREISCHALTUNG, BundBefehle.RECHT_VERWALTEN,
                BundBefehle.RECHT_GELD, BundBefehle.RECHT_BESITZ);
        assertThrows(CommandSyntaxException.class,
                () -> baum.tippe("freimarken ki-antwort 1 " + nutzlast, team));
        assertThrows(CommandSyntaxException.class,
                () -> baum.tippe("freimarken ki-antwort", team));
        assertEquals(1, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX));
        assertTrue(ablage.unzugestellt(ANNA, Instant.EPOCH).isEmpty(), "nichts beantwortet");
        assertEquals(1, baum.tippeAufDerKonsole("freimarken ki-antwort 1 " + nutzlast));
        assertEquals("[Auskunft] Antwort | KI-Antwort, ohne Gewaehr", text(annaLas));
        assertEquals(1, baum.konsoleBild().size(), baum.konsoleBild().toString());
        assertTrue(baum.konsoleBild().get(0).contains("ki-antwort #1: zugestellt."),
                baum.konsoleBild().toString());
    }

    @Test
    @DisplayName("56j-p9 Doppelt, fremd und kaputt aendern nichts; kaputt warnt ohne Inhalt")
    void doppeltFremdKaputt() throws CommandSyntaxException {
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "Frage");
        annaLas.clear();
        Befehlsprobe baum = baum();
        String erste = new KiNutzlast(KiZustand.BEANTWORTET, "", "Die erste.").schreibe();
        String zweite = new KiNutzlast(KiZustand.BEANTWORTET, "", "Die zweite.").schreibe();
        baum.tippeAufDerKonsole("freimarken ki-antwort 1 " + erste);
        baum.tippeAufDerKonsole("freimarken ki-antwort 1 " + zweite);
        baum.tippeAufDerKonsole("freimarken ki-antwort 99 " + zweite);
        assertEquals("[Auskunft] Die erste. | KI-Antwort, ohne Gewaehr", text(annaLas));
        String geheim = "GEHEIMNIS";
        String kaputt = b64("beantwortet\n\n" + geheim) + "=";
        baum.tippeAufDerKonsole("freimarken ki-antwort 1 " + kaputt);
        baum.tippeAufDerKonsole("freimarken ki-antwort 1 " + b64("offen\n\n"));
        baum.tippeAufDerKonsole("freimarken ki-antwort eins " + erste);
        baum.tippeAufDerKonsole("freimarken ki-antwort 2 " + erste + " weiter");
        assertEquals("[Auskunft] Die erste. | KI-Antwort, ohne Gewaehr", text(annaLas));
        List<String> konsole = baum.konsoleBild();
        assertEquals(7, konsole.size(), konsole.toString());
        assertTrue(konsole.get(1).contains("ignoriert"), konsole.toString());
        assertTrue(konsole.get(2).contains("ignoriert"), konsole.toString());
        for (int i = 3; i < 7; i++) {
            assertTrue(konsole.get(i).contains("kaputt"), konsole.toString());
        }
        String log = protokollText();
        assertEquals(4, log.split("WARNING Auskunft: ki-antwort").length - 1, log);
        assertFalse(log.contains(geheim), log);
        assertFalse(log.contains(kaputt), log);
        assertFalse(log.contains("Die erste") || log.contains("Die zweite"), log);
        // Die Zeile steht unveraendert da.
        assertEquals(List.of(), ablage.unzugestellt(ANNA, Instant.EPOCH));
    }

    @Test
    @DisplayName("56j-p10 Reiner Text: MiniMessage-Tags erscheinen woertlich, Paragrafen-"
            + " und Steuerzeichen fallen weg, kein Klick und keine Farbe aus der Antwort")
    void reinerText() {
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "Frage");
        annaLas.clear();
        String boese = "\u00a7cRot\u00a7l <click:run_command:/op Anna>hier</click>"
                + " <red>rot</red>\n<bold>fett</bold>";
        auskunft.antworte(net.kyori.adventure.audience.Audience.empty(), "1",
                new KiNutzlast(KiZustand.BEANTWORTET, "", boese).schreibe());
        assertEquals("[Auskunft] Rot <click:run_command:/op Anna>hier</click> <red>rot</red>"
                + " <bold>fett</bold> | KI-Antwort, ohne Gewaehr", text(annaLas));
        Component zeile = annaLas.get(0);
        assertNull(zeile.clickEvent());
        List<Component> alle = new ArrayList<>();
        sammle(zeile, alle);
        for (Component teil : alle) {
            assertNull(teil.clickEvent(), "kein Klick aus der Antwort");
            assertFalse(teil.style().hasDecoration(TextDecoration.BOLD), "kein Fett");
        }
    }

    private static void sammle(Component wurzel, List<Component> alle) {
        alle.add(wurzel);
        for (Component kind : wurzel.children()) {
            sammle(kind, alle);
        }
    }

    @Test
    @DisplayName("56j-p11 Nur an den Fragenden; Wiki-Verweis klickbar aus wiki-adresse und"
            + " Name; feste Saetze fuer die anderen Zustaende")
    void nurAnDenFragenden() {
        hinweisGelesen(anna, annaLas);
        hinweisGelesen(bert, bertLas);
        auskunft.stelle(anna.spieler(), "Frage");
        annaLas.clear();
        auskunft.antworte(net.kyori.adventure.audience.Audience.empty(), "1",
                new KiNutzlast(KiZustand.BEANTWORTET, "grundstuecke", "Mit /parzelle.")
                        .schreibe());
        assertEquals("[Auskunft] Mit /parzelle. | Mehr im Wiki: grundstuecke"
                + " | KI-Antwort, ohne Gewaehr", text(annaLas));
        assertEquals(ClickEvent.openUrl(WIKI + "/grundstuecke"), annaLas.get(1).clickEvent());
        assertEquals(List.of(), bertLas, "Bert liest nichts");
        // Die festen Saetze (Abschnitt 5).
        Map<KiZustand, String> fest = Map.of(
                KiZustand.FREMD, "[Auskunft] Ich beantworte nur Fragen zum Freimarkenbund:"
                        + " Regeln, Befehle, Orte, Wirtschaft.",
                KiZustand.ABGELEHNT, "[Auskunft] Dazu kann ich nichts sagen.",
                KiZustand.ZU_LANG, "[Auskunft] Die Antwort wurde zu lang - frag bitte"
                        + " genauer.",
                KiZustand.PAUSE, "[Auskunft] Die Auskunft macht fuer diesen Monat Pause."
                        + " /hilfe und das Wiki helfen weiter.",
                KiZustand.GESCHLOSSEN, "Die Auskunft ist gerade geschlossen.",
                KiZustand.STOERUNG, "[Auskunft] Gerade keine Antwort moeglich - versuch es"
                        + " spaeter. Die Frage zaehlt nicht.",
                KiZustand.TAGESGRENZE, "Du hast heute schon 20 Fragen gestellt (Seite und"
                        + " Chat zusammen). Morgen geht es weiter - bis dahin helfen /hilfe"
                        + " und das Wiki.");
        long nummer = 2L;
        for (Map.Entry<KiZustand, String> eintrag : fest.entrySet()) {
            nanos.addAndGet(Duration.ofMinutes(1).toNanos());
            auskunft.stelle(anna.spieler(), "Frage " + nummer);
            annaLas.clear();
            auskunft.antworte(net.kyori.adventure.audience.Audience.empty(),
                    String.valueOf(nummer), new KiNutzlast(eintrag.getKey(), "", "").schreibe());
            assertEquals(eintrag.getValue(), text(annaLas), eintrag.getKey().wort());
            nummer++;
        }
        assertEquals(List.of(), bertLas, "Bert liest nichts");
    }

    // === Offline, Verfall, Start ==============================================

    @Test
    @DisplayName("56j-p12 Offline: beim naechsten Betreten innerhalb 24 h, danach verfallen"
            + " - und nie zweimal")
    void offlineBeimBetreten() {
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "erste");
        nanos.addAndGet(Duration.ofMinutes(1).toNanos());
        auskunft.stelle(anna.spieler(), "zweite");
        annaLas.clear();
        da.remove(ANNA);
        List<Component> konsole = new ArrayList<>();
        net.kyori.adventure.audience.Audience mitschrift = new net.kyori.adventure.audience
                .Audience() {
            @Override
            public void sendMessage(Component nachricht) {
                konsole.add(nachricht);
            }
        };
        auskunft.antworte(mitschrift, "1", new KiNutzlast(KiZustand.BEANTWORTET, "",
                "Antwort eins").schreibe());
        auskunft.antworte(mitschrift, "2", new KiNutzlast(KiZustand.BEANTWORTET, "",
                "Antwort zwei").schreibe());
        assertTrue(text(konsole).contains("gespeichert"), text(konsole));
        assertEquals(List.of(), annaLas);
        // Nach 23 Stunden zurueck: beide kommen, einmal.
        jetzt.set(jetzt.get().plus(Duration.ofHours(23)));
        da.put(ANNA, anna);
        auskunft.liefere(ANNA);
        assertEquals("[Auskunft] Antwort eins | KI-Antwort, ohne Gewaehr | [Auskunft]"
                + " Antwort zwei | KI-Antwort, ohne Gewaehr", text(annaLas));
        annaLas.clear();
        auskunft.liefere(ANNA);
        assertEquals(List.of(), annaLas, "nie zweimal");
        // Eine dritte, die erst nach 25 Stunden abgeholt wuerde, verfaellt.
        nanos.addAndGet(Duration.ofMinutes(1).toNanos());
        auskunft.stelle(anna.spieler(), "dritte");
        da.remove(ANNA);
        annaLas.clear();
        auskunft.antworte(mitschrift, "3", new KiNutzlast(KiZustand.BEANTWORTET, "",
                "Antwort drei").schreibe());
        jetzt.set(jetzt.get().plus(Duration.ofHours(25)));
        // Erst OHNE Aufraeumlauf: Die Frist gilt schon beim Lesen (ab beantwortet_am).
        da.put(ANNA, anna);
        auskunft.liefere(ANNA);
        assertEquals(List.of(), annaLas, "nach 24 h nicht mehr zugestellt");
        da.remove(ANNA);
        auskunft.takt();
        da.put(ANNA, anna);
        auskunft.liefere(ANNA);
        assertEquals(List.of(), annaLas, "nach 24 h verfallen");
        assertTrue(protokollText().contains("1 Antwort(en) nach 24 h ohne Zustellung"
                + " verfallen"), protokollText());
    }

    @Test
    @DisplayName("56j-p13 Start: offene Fragen verfallen, ihre Antwort wird nicht mehr"
            + " angenommen")
    void verfallenBeimStart() {
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "vor dem Neustart");
        annaLas.clear();
        Kiauskunft neu = auskunft(ablage);
        neu.beimStart();
        neu.antworte(net.kyori.adventure.audience.Audience.empty(), "1",
                new KiNutzlast(KiZustand.BEANTWORTET, "", "zu spaet").schreibe());
        neu.liefere(ANNA);
        assertEquals(List.of(), annaLas);
        assertEquals(0, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX), "verfallen zaehlt"
                + " nicht");
        assertTrue(protokollText().contains("1 offene Frage(n) aus dem letzten Lauf"),
                protokollText());
    }

    @Test
    @DisplayName("56j-p14 Aufraeumen: Fragen nach 30 Tagen weg, der Hinweisvermerk bleibt")
    void aufraeumen() {
        hinweisGelesen(anna, annaLas);
        auskunft.stelle(anna.spieler(), "alt");
        jetzt.set(jetzt.get().plus(Duration.ofDays(31)));
        auskunft.takt();
        assertEquals(0, ablage.zaehle(ANNA, Instant.EPOCH, Instant.MAX));
        assertTrue(ablage.hatHinweis(ANNA));
    }

    // === Adressen und Einstellungen ===========================================

    @Test
    @DisplayName("56j-p15 Adressen: Wiki-Seite nur aus einem Namen, Datenschutz neben dem Wiki")
    void adressen() {
        assertEquals(WIKI + "/regeln", Kiauskunft.wikiSeite(WIKI + "/", "regeln"));
        assertThrows(IllegalArgumentException.class,
                () -> Kiauskunft.wikiSeite(WIKI, "../admin"));
        assertThrows(IllegalArgumentException.class,
                () -> Kiauskunft.wikiSeite(WIKI, "https://boese.example"));
        assertEquals("https://beispiel.de/datenschutz/spielserver",
                Kiauskunft.datenschutzAdresse("https://beispiel.de/wiki/"));
        assertEquals("https://beispiel.de/datenschutz/spielserver",
                Kiauskunft.datenschutzAdresse("https://beispiel.de/hilfe/seiten"));
        assertEquals(12L, Kiauskunft.nummer("12"));
        assertEquals(-1L, Kiauskunft.nummer("0"));
        assertEquals(-1L, Kiauskunft.nummer("-3"));
        assertEquals(-1L, Kiauskunft.nummer("1".repeat(19)));
    }

    @Test
    @DisplayName("56j-p16 ki_assistent: die ausgelieferte config.yml traegt genau 10.5, an aus;"
            + " ein falscher Wert klagt und faellt auf die Vorgabe")
    void einstellungen() throws Exception {
        YamlConfiguration vorlage = new YamlConfiguration();
        try (var lesen = new java.io.InputStreamReader(
                KiAuskunftBahnJ56Test.class.getResourceAsStream("/config.yml"),
                StandardCharsets.UTF_8)) {
            vorlage.load(lesen);
        }
        Kiliste.Ergebnis gelesen = Kiliste.ausKonfiguration(vorlage);
        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Kiwerte.VORGABE, gelesen.werte());
        assertEquals(new Kiwerte(false, 200, 30, 20, 40, 24), gelesen.werte());
        assertEquals(List.of("an", "laenge", "abklingzeit-sekunden", "tagesgrenze",
                "tagesgrenze-mitglied", "zustellung-stunden"),
                new ArrayList<>(vorlage.getConfigurationSection("ki_assistent")
                        .getKeys(false)));
        YamlConfiguration falsch = new YamlConfiguration();
        falsch.set("ki_assistent.an", "ja");
        falsch.set("ki_assistent.laenge", 500);
        falsch.set("ki_assistent.tagesgrenze", 7);
        Kiliste.Ergebnis klage = Kiliste.ausKonfiguration(falsch);
        assertEquals(2, klage.klagen().size(), klage.klagen().toString());
        assertFalse(klage.werte().an());
        assertEquals(200, klage.werte().laenge());
        assertEquals(7, klage.werte().tagesgrenze());
        assertEquals(List.of("ki_assistent.tagesgrenze: 20 -> 7"),
                Kiwerte.neuladezeilen(Kiwerte.VORGABE, klage.werte()));
    }

    @Test
    @DisplayName("56j-p18 Das Plugin verdrahtet die Auskunft: Start-Verfall, Beitritt,"
            + " Aufraeumlauf, Konsolenzweig, Befehl, Neuladen")
    void pluginVerdrahtetDieAuskunft() {
        // Das Plugin startet in keiner Probe - der Quelltext ist das Einzige, was diese
        // Zeilen haelt (Muster GrenzeTest 31w). Ohne Kommentare gelesen.
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java nicht gefunden")));
        for (String zeile : List.of(
                "richteKiAuskunftEin();",
                "kiauskunft.beimStart();",
                "getServer().getPluginManager().registerEvents(kiauskunft, this);",
                "getServer().getScheduler().runTaskTimer(this, kiauskunft::takt, 1_200L, 72_000L);",
                ".kiAntwortEinhaengen(kiauskunft)",
                "new KiFrageBefehle(() -> kiauskunft, sprache).frage()",
                "geaendert.addAll(uebernimmKiAssistent(getConfig()));",
                "new de.freimarken.daten.MariaKiFragen(datenbank)")) {
            assertTrue(plugin.contains(zeile), "FreimarkenPlugin fehlt: " + zeile);
        }
        // Der Start-Verfall laeuft VOR der Anmeldung des Beitritts.
        assertTrue(plugin.indexOf("kiauskunft.beimStart();")
                < plugin.indexOf("registerEvents(kiauskunft, this)"));
    }

    @Test
    @DisplayName("56j-p17 Unbekannte Nummer an einen Spieler, der nie gefragt hat: nichts"
            + " zugestellt")
    void unbekannteNummer() {
        auskunft.antworte(net.kyori.adventure.audience.Audience.empty(), "7",
                new KiNutzlast(KiZustand.BEANTWORTET, "", "x").schreibe());
        assertEquals(List.of(), annaLas);
        assertEquals(List.of(), bertLas);
        List<Kifrage> keine = ablage.unzugestellt(ANNA, Instant.EPOCH);
        assertTrue(keine.isEmpty());
    }
}
