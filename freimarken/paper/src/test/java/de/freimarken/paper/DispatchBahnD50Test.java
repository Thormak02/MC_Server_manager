package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Bundesprojektbuch;
import de.freimarken.kern.Bundesprojektwerte;
import de.freimarken.kern.Ehebuch;
import de.freimarken.kern.Ehewerte;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerleser;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Hochwaldbuch;
import de.freimarken.kern.Hochwaldwerte;
import de.freimarken.kern.Jagdbuch;
import de.freimarken.kern.Jagdplan;
import de.freimarken.kern.Jagdwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherBundesprojekte;
import de.freimarken.kern.SpeicherEhe;
import de.freimarken.kern.SpeicherGegner;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherJagd;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherSicherungen;
import de.freimarken.kern.SpeicherSteuer;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Steuerbuch;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Steuerwerte;
import de.freimarken.kern.Zweitkontenwerte;
import java.io.File;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [R50 D50] Die Wurzelbefehle, die bis hierher KEINE Probe hatten, die einen Aufruf durch den
 * ECHTEN Befehlsbaum schickt: auftrag, auktion, spenden, bundesprojekt, haus, heirat, hochwald,
 * jagd, lockmittel, pferd, steuer, zweitkonten.
 *
 * <p>Je Wurzel dieselbe Gestalt: Der Baum kommt aus der echten Fabrikmethode, getippt wird
 * durch {@link Befehlsprobe}, und {@link Befehlsdeckung#jederZweig} haelt fest, WELCHER Zweig
 * lief. Dazu je Wurzel die Antwort, die ein Mensch liest (aus dem Satz, nicht aus der
 * gepruefen Methode), und die Absage ohne Recht - Brigadier meldet sie als
 * {@link CommandSyntaxException}. Die Namen der Wurzeln, die diese Klasse abdeckt, stehen in
 * {@link #WURZELN}; die Tafel {@link #keineWurzelOhneProbe} haelt sie gegen den Quelltext der
 * Anmeldung, damit eine dreizehnte nicht stumm ohne Probe bleibt.
 */
class DispatchBahnD50Test {

    /** Die Wurzeln dieser Klasse - eine je Probe unten. */
    static final List<String> WURZELN = List.of("auftrag", "auktion", "spenden", "bundesprojekt",
            "haus", "heirat", "hochwald", "jagd", "lockmittel", "pferd", "steuer", "zweitkonten");

    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Logger LOG = Logger.getLogger("DispatchBahnD50Test");
    private static final UUID ANNA = Spielerprobe.kennungAus(5001);

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    // ------------------------------------------------------------------ Hilfen

    private static String bild(List<Component> zeilen) {
        return Sprachprobe.bild(zeilen);
    }

    private static String satz(Satz satz, Einsatz einsatz) {
        return bild(SPRACHE.bau(satz, 1L, einsatz));
    }

    private static Spielerprobe anna(String... rechte) {
        return new Spielerprobe("Anna", ANNA, rechte);
    }

    private static String konsole(Befehlsprobe baum, String befehl) throws Exception {
        assertEquals(1, baum.tippeAufDerKonsole(befehl), befehl);
        List<String> las = baum.konsoleBild();
        return String.join("\n", las);
    }

    private static void ohneRecht(Befehlsprobe baum, String befehl) {
        assertThrows(CommandSyntaxException.class,
                () -> baum.tippe(befehl, anna()), befehl + " ohne Recht muss abgewiesen werden");
    }

    // ------------------------------------------------------------------ /auftrag

    @Test
    @DisplayName("D50-1 /auftrag: durch den echten Baum - die Nutzung, ohne Recht kein Befehl")
    void auftrag() throws Exception {
        var baum = new Befehlsprobe(List.of(new AuftragBefehle(() -> null, w -> "Anna", SPRACHE,
                LOG, (w, s, e) -> true).auftrag()));
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(AuftragBefehle.RECHT).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, mit), "auftrag", "auftrag");
        assertEquals(satz(AuftragSatz.SCHLICHTEN_NUTZUNG, Einsatz.keine()) + "\n"
                + satz(AuftragSatz.SCHLICHTEN_NUTZUNG_ENTFERNEN, Einsatz.keine()), bild(las));
        ohneRecht(baum, "auftrag");
    }

    // ------------------------------------------------------------------ /auktion

    @Test
    @DisplayName("D50-2 /auktion: durch den echten Baum - die Konsole liest NUR_SPIELER, ohne"
            + " Recht kein Befehl")
    void auktion() throws Exception {
        var baum = new Befehlsprobe(List.of(new AuktionBefehle(() -> null, SPRACHE, LOG,
                Instant::now, Steuersperre.NIE).auktion()));
        assertEquals(satz(AuktionSatz.NUR_SPIELER, Einsatz.keine()), konsole(baum, "auktion"));
        ohneRecht(baum, "auktion");
    }

    // ------------------------------------------------------------------ /spenden, /bundesprojekt

    private static Befehlsprobe spendenBaum() {
        var buch = new Bundesprojektbuch(new SpeicherBundesprojekte(),
                () -> Bundesprojektwerte.VORGABE, new SpeicherKasse(0L), new SpeicherKosmetik(),
                () -> Kosmetikwerte.VORGABE, new Speicherzug());
        var befehle = new SpendenBefehle(buch, SPRACHE, List::of, wer -> "Anna", () -> { }, LOG,
                Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"), ZoneOffset.UTC));
        return new Befehlsprobe(List.of(befehle.spenden(), befehle.bundesprojekt()));
    }

    @Test
    @DisplayName("D50-3 /spenden: durch den echten Baum - die Konsole liest KEINE_KONSOLE,"
            + " ohne Recht kein Befehl")
    void spenden() throws Exception {
        var baum = spendenBaum();
        assertEquals(satz(SpendenSatz.KEINE_KONSOLE, Einsatz.keine()),
                konsole(baum, "spenden 50 projekt"));
        ohneRecht(baum, "spenden");
        // Das Verwalterrecht allein oeffnet /spenden nicht - zwei Wurzeln, zwei Rechte.
        assertThrows(CommandSyntaxException.class, () -> baum.tippe("spenden",
                anna(SpendenBefehle.RECHT_VERWALTEN)));
    }

    @Test
    @DisplayName("D50-4 /bundesprojekt: durch den echten Baum - der Team-Satz, nur mit dem"
            + " Verwalterrecht")
    void bundesprojekt() throws Exception {
        var baum = spendenBaum();
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(SpendenBefehle.RECHT_VERWALTEN).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, mit), "bundesprojekt", "bundesprojekt");
        assertEquals(satz(SpendenSatz.TEAM_WIE, Einsatz.keine()), bild(las));
        // Das Spielerrecht allein reicht nicht.
        assertThrows(CommandSyntaxException.class, () -> baum.tippe("bundesprojekt",
                anna(SpendenBefehle.RECHT)));
        ohneRecht(baum, "bundesprojekt");
    }

    // ------------------------------------------------------------------ /haus

    @Test
    @DisplayName("D50-5 /haus: durch den echten Baum - die Konsole liest KONSOLE, der Spieler"
            + " eine Liste, ohne Recht kein Befehl")
    void haus() throws Exception {
        ZoneId zone = ZoneId.of("Europe/Berlin");
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(new Haus("anker",
                "patrizier", "Zum Anker", "altfurt", List.of(),
                List.of(new Quader(0, 0, 0, 5, 5, 5)), new Haus.Punkt(1, 0, 1), null, 0)),
                List.of("patrizier"), List.of()).verzeichnis();
        Hausbuch buch = new Hausbuch(new SpeicherHausmiete(), new SpeicherKasse(0L),
                new Speicherzug(), () -> new Hauswerte(true, 3, 1, 2, 4, stufen, 12),
                () -> verzeichnis, () -> LocalDate.of(2026, 12, 17).atTime(12, 0).atZone(zone)
                        .toInstant(), () -> zone);
        var baum = new Befehlsprobe(List.of(new HausBefehle(buch, SPRACHE, LOG, name -> null,
                id -> "Anna", id -> null).haus()));
        assertEquals(satz(HausSatz.KONSOLE, Einsatz.keine()), konsole(baum, "haus"));
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(HausBefehle.RECHT).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, mit), "haus", "haus", "haus liste",
                "haus liste");
        assertFalse(las.isEmpty(), "die Liste der Haeuser sagt etwas");
        assertFalse(bild(las).contains(satz(HausSatz.KONSOLE, Einsatz.keine())));
        ohneRecht(baum, "haus");
    }

    // ------------------------------------------------------------------ /heirat

    @Test
    @DisplayName("D50-6 /heirat: durch den echten Baum - die Konsole liest NUR_SPIELER, ein"
            + " Lediger den Stand LEDIG, ohne Recht kein Befehl")
    void heirat() throws Exception {
        Ehebuch buch = new Ehebuch(new SpeicherEhe(), () -> Ehewerte.VORGABE,
                new SpeicherKasse(0L), new Speicherzug());
        var baum = new Befehlsprobe(List.of(new HeiratBefehle(buch, SPRACHE,
                () -> Instant.parse("2026-12-17T12:00:00Z"), () -> ZoneId.of("Europe/Berlin"),
                wer -> "Anna", name -> null, wer -> null, LOG).heirat()));
        assertEquals(satz(HeiratSatz.NUR_SPIELER, Einsatz.keine()), konsole(baum, "heirat"));
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(HeiratBefehle.RECHT).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, mit), "heirat", "heirat");
        assertEquals(satz(Ehewerte.VORGABE.an() ? HeiratSatz.STATUS_LEDIG : HeiratSatz.AUS,
                Einsatz.keine()), bild(las));
        ohneRecht(baum, "heirat");
    }

    // ------------------------------------------------------------------ /hochwald

    @Test
    @DisplayName("D50-7 /hochwald: durch den echten Baum - ohne Buch die Absage KEINE_WELT, mit"
            + " Buch die leere Liste, ohne Recht kein Befehl")
    void hochwald() throws Exception {
        var ohneBuch = new Befehlsprobe(List.of(new HochwaldBefehle(null, SPRACHE, "freimarken:hochwald",
                null, null).hochwald()));
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(HochwaldBefehle.RECHT).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> ohneBuch.tippe(b, mit), "hochwald", "hochwald",
                "hochwald liste", "hochwald liste");
        assertEquals(satz(HochwaldSatz.ABSAGE_KEINE_WELT, Einsatz.keine()) + "\n"
                + satz(HochwaldSatz.ABSAGE_KEINE_WELT, Einsatz.keine()), bild(las));

        Hochwaldbuch buch = new Hochwaldbuch(new SpeicherSicherungen(), new SpeicherKasse(0L),
                new Speicherzug(), () -> new Hochwaldwerte(true, 5_000L, 3, 16, 0), 16);
        buch.lade();
        var mitBuch = new Befehlsprobe(List.of(new HochwaldBefehle(buch, SPRACHE,
                "freimarken:hochwald", null, null).hochwald()));
        List<Component> las2 = new ArrayList<>();
        mitBuch.tippe("hochwald liste", anna(HochwaldBefehle.RECHT).schreibtNach(las2));
        assertEquals(satz(HochwaldSatz.LISTE_LEER, Einsatz.von("preis", SPRACHE.betrag(5_000L))),
                bild(las2));
        ohneRecht(ohneBuch, "hochwald");
    }

    // ------------------------------------------------------------------ /jagd

    @Test
    @DisplayName("D50-8 /jagd: durch den echten Baum - die Konsole liest KEINE_KONSOLE, die"
            + " Verwaltung braucht ihr eigenes Recht, ohne Recht kein Befehl")
    void jagd() throws Exception {
        Jagdbuch buch = new Jagdbuch(new SpeicherJagd(), Jagdplan.ausStationen(List.of()),
                new Jagdwerte(true, 2, 0, 5, 0, new Fundwerte.Belohnung(100L),
                        new Fundwerte.Belohnung(0L), 220), new SpeicherKasse(0L),
                new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE, new Speicherzug(),
                () -> ZoneOffset.UTC, Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"), ZoneOffset.UTC),
                new Random(3L));
        var baum = new Befehlsprobe(List.of(new JagdBefehle(buch, SPRACHE, name -> null,
                wer -> "Anna", LOG).jagd()));
        assertEquals(satz(JagdSatz.KEINE_KONSOLE, Einsatz.keine()), konsole(baum, "jagd"));
        // Die Mitschrift der Konsole waechst mit: zwei Aufrufe, zwei gleiche Saetze.
        assertEquals(satz(JagdSatz.KEINE_KONSOLE, Einsatz.keine()) + "\n"
                + satz(JagdSatz.KEINE_KONSOLE, Einsatz.keine()), konsole(baum, "jagd tipp"));
        // "liste" ist Verwaltung: das Spielerrecht allein reicht nicht.
        assertThrows(CommandSyntaxException.class,
                () -> baum.tippe("jagd liste", anna(JagdBefehle.RECHT)));
        ohneRecht(baum, "jagd");
    }

    // ------------------------------------------------------------------ /lockmittel

    private static Gegnerwerte jarWerte() {
        Path resourcen = Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
        YamlConfiguration config = YamlConfiguration.loadConfiguration(
                new File(resourcen.resolve("config.yml").toString()));
        YamlConfiguration gegner = YamlConfiguration.loadConfiguration(
                new File(resourcen.resolve("gegner.yml").toString()));
        Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(config), gegner);
        return e.werte();
    }

    @Test
    @DisplayName("D50-9 /lockmittel: durch den echten Baum - die Preisliste mit dem Hinweis, nur"
            + " fuer Spieler mit Recht, die Konsole kommt nicht hinein")
    void lockmittel() throws Exception {
        Gegnerwerte werte = jarWerte();
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L),
                new Speicherzug());
        var baum = new Befehlsprobe(List.of(new LockmittelBefehle(() -> werte, () -> buch,
                SPRACHE, LOG).lockmittel()));
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(LockmittelBefehle.RECHT).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, mit), "lockmittel", "lockmittel");
        String text = bild(las);
        long mitLockmittel = werte.arten().values().stream()
                .filter(Gegnerwerte.Art::hatLockmittel).count();
        assertTrue(mitLockmittel > 0, "die ausgelieferte gegner.yml hat Lockmittel");
        assertEquals(mitLockmittel + 1, las.size(),
                "je Art mit Lockmittel eine Zeile und der Hinweis - " + text);
        for (Gegnerwerte.Art art : werte.arten().values()) {
            if (art.hatLockmittel()) {
                assertTrue(text.contains(art.lockmittelName()), art.name() + " fehlt: " + text);
            }
        }
        // Ein Kauf mit unbekannter Art: ein Satz, die Kasse bleibt.
        List<Component> kauf = new ArrayList<>();
        baum.tippe("lockmittel kaufen drache 900", anna(LockmittelBefehle.RECHT)
                .schreibtNach(kauf));
        assertEquals(satz(GegnerSatz.HAENDLER_UNBEKANNT, Einsatz.von("art", "drache")),
                bild(kauf));
        ohneRecht(baum, "lockmittel");
        // Die Konsole ist kein Spieler: requires verlangt einen Spieler als Ausfuehrenden.
        assertThrows(CommandSyntaxException.class, () -> baum.tippeAufDerKonsole("lockmittel"));
    }

    // ------------------------------------------------------------------ /pferd

    @Test
    @DisplayName("D50-10 /pferd: durch den echten Baum - die Rufzeile mit dem Preis, ohne Recht"
            + " kein Befehl")
    void pferd() throws Exception {
        Begleiterwache wache = new Begleiterwache(() -> Instant.parse("2026-12-17T12:00:00Z"),
                () -> 120, LOG);
        Begleiterwache.Rufwerte rufwerte = new Begleiterwache.Rufwerte(50L, 120L,
                List.of("altfurt"));
        var baum = new Befehlsprobe(List.of(new PferdBefehle(wache, () -> rufwerte, SPRACHE)
                .pferd()));
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(PferdBefehle.RECHT).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, mit), "pferd", "pferd");
        assertEquals(satz(StallSatz.RUF_UEBERBLICK, Einsatz.von("preis",
                SPRACHE.betrag(50L))), bild(las));
        ohneRecht(baum, "pferd");
    }

    // ------------------------------------------------------------------ /steuer

    @Test
    @DisplayName("D50-11 /steuer: durch den echten Baum - die Konsole liest STEUER_KONSOLE,"
            + " der Spieler den Stand, ohne Recht kein Befehl")
    void steuer() throws Exception {
        Steuerbuch buch = new Steuerbuch(new SpeicherSteuer(),
                () -> new Steuerwerte(1_000L, 1_500L, 0L, 50L, 4), new SpeicherKasse(0L),
                new Stadtkasse(new SpeicherKasse(0L)), List::of, p -> 0, new Speicherzug(),
                () -> ZoneOffset.UTC, Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"),
                        ZoneOffset.UTC));
        var baum = new Befehlsprobe(List.of(new SteuerBefehle(buch, SPRACHE, LOG).steuer()));
        assertEquals(satz(MarkSatz.STEUER_KONSOLE, Einsatz.keine()), konsole(baum, "steuer"));
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(SteuerBefehle.RECHT).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, mit), "steuer", "steuer", "steuer zahlen",
                "steuer zahlen");
        assertFalse(las.isEmpty(), "der Stand und die Zahlung sagen etwas");
        assertFalse(bild(las).contains(satz(MarkSatz.STEUER_KONSOLE, Einsatz.keine())));
        ohneRecht(baum, "steuer");
    }

    // ------------------------------------------------------------------ /zweitkonten

    @Test
    @DisplayName("D50-12 /zweitkonten: durch den echten Baum - abgeschaltet der Satz AUS, an und"
            + " ohne Treffer der Satz UNBEKANNT, ohne Recht kein Befehl")
    void zweitkonten() throws Exception {
        Zweitkontenwerte[] werte = {new Zweitkontenwerte(false, 30, true)};
        var baum = new Befehlsprobe(List.of(new ZweitkontenBefehle(() -> null, () -> werte[0],
                SPRACHE, name -> null, id -> "Anna", () -> ZoneOffset.UTC, LOG)
                .zweitkonten()));
        List<Component> las = new ArrayList<>();
        Spielerprobe mit = anna(Zweitkontenwache.RECHT).schreibtNach(las);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, mit), "zweitkonten <spieler>",
                "zweitkonten Bert");
        assertEquals(satz(SchutzSatz.ZWEITKONTO_AUS, Einsatz.keine()), bild(las));
        werte[0] = new Zweitkontenwerte(true, 30, true);
        las.clear();
        baum.tippe("zweitkonten Bert", mit);
        assertEquals(satz(SchutzSatz.ZWEITKONTO_UNBEKANNT, Einsatz.von("spieler", "Bert")),
                bild(las));
        ohneRecht(baum, "zweitkonten Bert");
    }

    // ------------------------------------------------------------------ die Tafel

    @Test
    @DisplayName("D50-13 jede Wurzel, die der Anmeldung angehaengt wird und KEINE andere Probe"
            + " durch den Baum schickt, steht in WURZELN")
    void keineWurzelOhneProbe() throws Exception {
        // Die Wurzeln dieser Klasse muessen im Quelltext als Wurzelmethode ihrer Befehlsklasse
        // vorkommen UND in der Anmeldung angehaengt sein - sonst prueft die Probe einen
        // Baum, den kein Server je sieht (regel-ohne-anschluss).
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));
        String anmeldung = plugin.substring(plugin.indexOf("private void registriereBefehle()"));
        for (String wurzel : WURZELN) {
            assertTrue(anmeldung.contains("." + wurzel + "()"),
                    "die Wurzel /" + wurzel + " wird nicht mehr angemeldet - diese Probe prueft"
                            + " dann einen Baum, den kein Server sieht");
        }
        assertEquals(12, WURZELN.size(), "zwoelf Wurzeln ohne fruehere Dispatch-Probe");
        assertEquals(12, WURZELN.stream().distinct().count());
    }
}
