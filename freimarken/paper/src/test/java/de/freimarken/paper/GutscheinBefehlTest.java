package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Freischaltbeleg;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gutschein;
import de.freimarken.kern.Gutscheinwerte;
import de.freimarken.kern.Kassenattrappe;
import de.freimarken.kern.SpeicherFreischaltungen;
import de.freimarken.kern.SpeicherKasse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /gutschein} - durch den echten Befehlsbaum (Plan 12b.7).
 *
 * <p><b>Die tragende Probe ist die dritte</b>: Der Code steht in KEINER Protokollzeile
 * und in keiner Antwort. Paper schreibt das Protokoll in eine Datei, die den Server
 * verlaesst - ein Gutschein darin waere fuer jeden einloesbar, der sie liest.
 *
 * <p>Uhr und Messuhr sind Naehte: Die Bremse laesst sich so auf die Nanosekunde
 * pruefen, ohne dass eine Probe wartet.
 */
@DisplayName("Der Befehl /gutschein")
class GutscheinBefehlTest {

    private static final Instant MITTAGS = Instant.parse("2026-11-29T12:00:00Z");

    private static final String HASH =
            "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb";

    /** Der zweite Code der Absprache, 23456789WXYZ2345. */
    private static final String HASH_ZWEI =
            "126082509f913e5891bce20838ad9d6d63f254ed236684f2a8df02e8a932eb5f";

    private static final String BESTELLUNG = "FM-WXYZ6789";

    private final List<LogRecord> protokollzeilen = new ArrayList<>();
    private final List<Component> gesendet = new ArrayList<>();
    private final long[] nanos = {1_000_000_000_000L};
    private Logger protokoll;
    private Sprache sprache;
    private SpeicherFreischaltungen ablage;
    private Goldkasse kasse;
    private Spielerprobe cara;

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void frisch() {
        protokollzeilen.clear();
        gesendet.clear();
        protokoll = Logger.getLogger("GutscheinprobeLog-" + UUID.randomUUID());
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokollzeilen.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        sprache = Sprachprobe.spracheAusDemJar();
        ablage = new SpeicherFreischaltungen();
        ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, HASH, 25L, MITTAGS));
        ablage.belege(Freischaltbeleg.gutschein("FM-23456789", HASH_ZWEI, 55L, MITTAGS));
        kasse = new Goldkasse(new SpeicherKasse(0L));
        cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(1801),
                GutscheinBefehle.RECHT).schreibtNach(gesendet);
    }

    private Befehlsprobe probe(Freischaltablage mit, Goldkasse auf) {
        return new Befehlsprobe(List.of(new GutscheinBefehle(mit, auf, sprache,
                () -> MITTAGS, () -> nanos[0], protokoll).gutschein()));
    }

    private Befehlsprobe probe() {
        return probe(ablage, kasse);
    }

    private String bild() {
        return String.join("\n", cara.chatBild());
    }

    @Test
    @DisplayName("1 - eingeloest: die Antwort nennt den Betrag, das Konto hat ihn")
    void einloesen() throws CommandSyntaxException {
        probe().tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);

        assertTrue(bild().contains("25 Goldmark"), bild());
        assertEquals(25L, kasse.guthaben(cara.spieler().getUniqueId()));
        assertTrue(ablage.gutschein(HASH).orElseThrow().eingeloest());
    }

    @Test
    @DisplayName("2 - mit LEERZEICHEN getippt geht es auch - greedyString und nicht word()")
    void mitLeerzeichen() throws CommandSyntaxException {
        // Mit word() endete das in Brigadiers englischer Meldung, sobald jemand den
        // Code so abtippt, wie er ihn liest.
        probe().tippe("gutschein abcd efgh jklm npqr", cara);

        assertEquals(25L, kasse.guthaben(cara.spieler().getUniqueId()), bild());
    }

    @Test
    @DisplayName("3 - der Code steht in KEINER Protokollzeile und in keiner Antwort")
    void codeNirgends() throws CommandSyntaxException {
        // DIE PROBE DIESES BEFEHLS. Alle Wege, die etwas schreiben: das Einloesen, ein
        // unbekannter Code, ein schon eingeloester, und die Stoerung.
        probe().tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);
        nanos[0] += 10_000_000_000L;
        probe().tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);
        nanos[0] += 10_000_000_000L;
        probe(new Kaputt(), kasse).tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);

        assertEquals(2, protokollzeilen.size(),
                "eine Zeile fuer das Einloesen, eine fuer die Stoerung: "
                        + protokollzeilen.stream().map(LogRecord::getMessage).toList());
        String alles = String.join("\n", protokollzeilen.stream()
                .map(LogRecord::getMessage).toList()) + "\n" + bild();
        for (String teil : new String[] {"EFGH", "JKLM", "efgh", HASH.substring(0, 12)}) {
            assertFalse(alles.contains(teil), "der Code oder sein Hash steht da: " + alles);
        }
        // Und was STEHEN soll: wer, wie viel, aus welcher Bestellung.
        String zeile = protokollzeilen.get(0).getMessage();
        assertTrue(zeile.contains("Cara") && zeile.contains("25 Goldmark")
                && zeile.contains(BESTELLUNG), zeile);
    }

    @Test
    @DisplayName("4 - die Bremse: ein zweiter Versuch innerhalb von fuenf Sekunden wird nicht gefragt")
    void bremse() throws CommandSyntaxException {
        Befehlsprobe baum = probe();
        baum.tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);
        gesendet.clear();

        // Eine Nanosekunde vor dem Ende: noch gesperrt, und die Restzeit aufgerundet.
        nanos[0] += GutscheinBefehle.ZWISCHEN_ZWEI_VERSUCHEN.toNanos() - 1L;
        baum.tippe("gutschein 23456789WXYZ2345", cara);

        assertTrue(bild().contains("noch 1 Sekunde"), bild());
        assertFalse(ablage.gutschein(HASH_ZWEI).orElseThrow().eingeloest(),
                "waehrend der Bremse wird nichts eingeloest");

        // Genau am Ende frei.
        nanos[0] += 1L;
        baum.tippe("gutschein 23456789WXYZ2345", cara);
        assertEquals(80L, kasse.guthaben(cara.spieler().getUniqueId()), bild());
    }

    @Test
    @DisplayName("5 - die Bremse gilt auch nach einem UNGUELTIGEN Versuch")
    void bremseNachUngueltig() throws CommandSyntaxException {
        Befehlsprobe baum = probe();
        baum.tippe("gutschein vertippt", cara);
        assertTrue(bild().contains("kein Gutscheincode"), bild());
        gesendet.clear();

        nanos[0] += 1_000_000_000L;
        baum.tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);

        assertTrue(bild().contains("noch 4 Sekunden"), bild());
        assertEquals(0L, kasse.guthaben(cara.spieler().getUniqueId()));
    }

    @Test
    @DisplayName("6 - unbekannt und schon eingeloest lesen sich verschieden")
    void zweiAbsagen() throws CommandSyntaxException {
        Spielerprobe dora = new Spielerprobe("Dora", Spielerprobe.kennungAus(1802),
                GutscheinBefehle.RECHT);
        Befehlsprobe baum = probe();
        baum.tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);

        baum.tippe("gutschein ABCD-EFGH-JKLM-NPQR", dora);
        assertTrue(String.join("\n", dora.chatBild()).contains("schon eingeloest"),
                dora.chatBild().toString());

        nanos[0] += 10_000_000_000L;
        baum.tippe("gutschein ZZZZ-ZZZZ-ZZZZ-ZZZZ", dora);
        assertTrue(String.join("\n", dora.chatBild()).contains("gibt es nicht"),
                dora.chatBild().toString());
        assertEquals(0L, kasse.guthaben(dora.spieler().getUniqueId()));
    }

    @Test
    @DisplayName("7 - die KONSOLE bekommt eine Absage, ohne und mit Code")
    void konsole() throws CommandSyntaxException {
        Befehlsprobe baum = probe();

        baum.tippeAufDerKonsole("gutschein");
        baum.tippeAufDerKonsole("gutschein ABCD-EFGH-JKLM-NPQR");

        assertEquals(2, baum.konsoleBild().size(), baum.konsoleBild().toString());
        assertTrue(baum.konsoleBild().stream().allMatch(z -> z.contains("nur im Spiel")),
                baum.konsoleBild().toString());
        assertFalse(ablage.gutschein(HASH).orElseThrow().eingeloest());
    }

    @Test
    @DisplayName("8 - ohne Code zeigt /gutschein dem Spieler, wie es geht")
    void benutzung() throws CommandSyntaxException {
        probe().tippe("gutschein", cara);

        assertEquals(List.of("&#a5b4bf/gutschein <code> - der Code aus deiner Mail, mit"
                + " oder ohne Striche."), cara.chatBild());
    }

    @Test
    @DisplayName("8b - der Befehl heisst so, wie die Gutscheinwerte ihn aus der Wache-Liste halten")
    void nameDerWacheListe() {
        // Die Naht zu gutschein.wache-befehle (Gutachten j1, Fund 3): Die Liste nimmt
        // Gutscheinwerte.EINLOESEBEFEHL nie an. Hiesse der angemeldete Knoten anders,
        // hielte sie einen fremden Namen heraus, und der echte liesse sich bewachen.
        var knoten = new GutscheinBefehle(ablage, kasse, sprache, () -> MITTAGS,
                () -> nanos[0], protokoll).gutschein();
        assertEquals(Gutscheinwerte.EINLOESEBEFEHL, knoten.getLiteral());
    }

    @Test
    @DisplayName("9 - OHNE das Recht gibt es den Befehl nicht")
    void ohneRecht() {
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(1803));

        assertThrows(CommandSyntaxException.class,
                () -> probe().tippe("gutschein ABCD-EFGH-JKLM-NPQR", bert));
        assertFalse(ablage.gutschein(HASH).orElseThrow().eingeloest());
    }

    @Test
    @DisplayName("10 - eine gestoerte Ablage: Absage, nichts eingeloest, und der Typ im Protokoll")
    void stoerung() throws CommandSyntaxException {
        probe(new Kaputt(), kasse).tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);

        assertTrue(bild().contains("nicht pruefen"), bild());
        assertEquals(1, protokollzeilen.size());
        assertEquals(Level.WARNING, protokollzeilen.get(0).getLevel());
        assertTrue(protokollzeilen.get(0).getMessage().contains("IllegalStateException"),
                protokollzeilen.get(0).getMessage());
        assertEquals(0L, kasse.guthaben(cara.spieler().getUniqueId()));
    }

    @Test
    @DisplayName("11 - die Gutschrift wirft: SEVERE mit Bestellung und Betrag, und der Spieler liest es")
    void ohneGold() throws CommandSyntaxException {
        Goldkasse stumm = new Goldkasse(new Kassenattrappe.StummBeimGutschreiben(0L));

        probe(ablage, stumm).tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara);

        assertTrue(bild().contains("nicht noch einmal"), bild());
        assertEquals(1, protokollzeilen.size());
        LogRecord zeile = protokollzeilen.get(0);
        assertEquals(Level.SEVERE, zeile.getLevel());
        assertTrue(zeile.getMessage().contains(BESTELLUNG)
                && zeile.getMessage().contains("25 Goldmark"), zeile.getMessage());
        assertFalse(zeile.getMessage().contains("EFGH"), zeile.getMessage());
        assertTrue(zeile.getThrown() instanceof IllegalStateException,
                "die Ursache steht mit Stapel im Protokoll");
    }

    @Test
    @DisplayName("12 - ohne Bauteile gibt es den Befehl nicht")
    void fehlendeBauteile() {
        assertThrows(IllegalArgumentException.class, () -> new GutscheinBefehle(null,
                kasse, sprache, () -> MITTAGS, () -> 0L, protokoll));
        assertThrows(IllegalArgumentException.class, () -> new GutscheinBefehle(ablage,
                null, sprache, () -> MITTAGS, () -> 0L, protokoll));
        assertThrows(IllegalArgumentException.class, () -> new GutscheinBefehle(ablage,
                kasse, null, () -> MITTAGS, () -> 0L, protokoll));
        assertThrows(IllegalArgumentException.class, () -> new GutscheinBefehle(ablage,
                kasse, sprache, null, () -> 0L, protokoll));
        assertThrows(IllegalArgumentException.class, () -> new GutscheinBefehle(ablage,
                kasse, sprache, () -> MITTAGS, null, protokoll));
        assertThrows(IllegalArgumentException.class, () -> new GutscheinBefehle(ablage,
                kasse, sprache, () -> MITTAGS, () -> 0L, null));
    }

    @Test
    @DisplayName("13 - ein LinkageError beim Pruefen: Absage statt Wurf, der Typ im Protokoll, nichts eingeloest")
    void linkageError() {
        // Kaeme der Wurf aus dem Befehl heraus, schriebe Paper "Command exception:
        // /gutschein <code>" ohne Marke ins Protokoll - mit einem noch gueltigen Code.
        Befehlsprobe baum = probe(new Unladbar(), kasse);

        assertDoesNotThrow(() -> baum.tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara),
                "aus /gutschein darf kein Wurf herauskommen");

        assertTrue(bild().contains("nicht pruefen"), bild());
        assertEquals(1, protokollzeilen.size());
        assertEquals(Level.WARNING, protokollzeilen.get(0).getLevel());
        assertTrue(protokollzeilen.get(0).getMessage().contains("NoClassDefFoundError"),
                protokollzeilen.get(0).getMessage());
        assertEquals(0L, kasse.guthaben(cara.spieler().getUniqueId()));
    }

    @Test
    @DisplayName("13b - ein LinkageError NACH dem Griff: SEVERE mit Bestellung und Betrag, und der Spieler tippt nicht noch einmal")
    void linkageErrorNachDemGriff() {
        // DER ZUSTAND, in dem der Riegel greift: Die Ablage antwortet, der Griff gelingt,
        // und erst die Gutschrift wirft - wie eine Klasse der Kasse, die nach einem
        // Austausch der Jar nicht mehr zu laden ist. Der Gutschein ist dann verbraucht.
        // Fiele der Error aus der Regel heraus, laese der Spieler "versuch es gleich noch
        // einmal", und das Protokoll sagte "nichts eingeloest" - ohne Nachbuchzeile.
        Goldkasse unladbar = new Goldkasse(new Kassenattrappe(0L) {
            @Override
            public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
                throw new NoClassDefFoundError("Probe");
            }
        });
        Befehlsprobe baum = probe(ablage, unladbar);

        assertDoesNotThrow(() -> baum.tippe("gutschein ABCD-EFGH-JKLM-NPQR", cara),
                "aus /gutschein darf kein Wurf herauskommen");

        assertTrue(ablage.gutschein(HASH).orElseThrow().eingeloest(),
                "der Griff ist geschehen - sonst prueft diese Probe Probe 13");
        assertTrue(bild().contains("nicht noch einmal"), bild());
        assertEquals(1, protokollzeilen.size());
        LogRecord zeile = protokollzeilen.get(0);
        assertEquals(Level.SEVERE, zeile.getLevel());
        assertTrue(zeile.getMessage().contains(BESTELLUNG)
                && zeile.getMessage().contains("25 Goldmark"), zeile.getMessage());
        assertTrue(zeile.getThrown() instanceof NoClassDefFoundError,
                "die Ursache steht mit Stapel im Protokoll");
    }

    /** Eine Ablage, deren Gutscheinfrage einen Error wirft - wie eine nicht ladbare Klasse. */
    private static final class Unladbar implements Freischaltablage {

        @Override
        public boolean belege(Freischaltbeleg beleg) {
            throw new UnsupportedOperationException("in dieser Probe nicht gefragt");
        }

        @Override
        public Optional<Freischaltbeleg> beleg(String bestellung) {
            throw new UnsupportedOperationException("in dieser Probe nicht gefragt");
        }

        @Override
        public Optional<Gutschein> gutschein(String codeHash) {
            throw new NoClassDefFoundError("Probe");
        }

        @Override
        public boolean beanspruche(String codeHash, UUID spieler, Instant am) {
            throw new UnsupportedOperationException("in dieser Probe nicht gefragt");
        }
    }

    /** Eine Ablage, die bei jeder Frage wirft - wie eine Datenbank, die nicht antwortet. */
    private static final class Kaputt implements Freischaltablage {

        @Override
        public boolean belege(Freischaltbeleg beleg) {
            throw new IllegalStateException("Datenbankfehler beim Belegen");
        }

        @Override
        public Optional<Freischaltbeleg> beleg(String bestellung) {
            throw new IllegalStateException("Datenbankfehler beim Lesen");
        }

        @Override
        public Optional<Gutschein> gutschein(String codeHash) {
            throw new IllegalStateException("Datenbankfehler beim Lesen eines Gutscheins");
        }

        @Override
        public boolean beanspruche(String codeHash, UUID spieler, Instant am) {
            throw new IllegalStateException("Datenbankfehler beim Einloesen");
        }
    }
}
