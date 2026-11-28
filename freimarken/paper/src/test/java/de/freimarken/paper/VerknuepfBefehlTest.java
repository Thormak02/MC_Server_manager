package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.SpeicherVerknuepfungen;
import de.freimarken.kern.Verknuepfablage;
import de.freimarken.kern.Verknuepfcode;
import de.freimarken.kern.Verknuepfeintrag;
import de.freimarken.kern.Verknuepfung;
import de.freimarken.kern.Verknuepfwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /verknuepfen} - durch den echten Befehlsbaum (Schritt 17).
 *
 * <p><b>Die tragende Probe ist die dritte</b>: Der Klartext steht in der Antwort an den
 * Spieler und NIRGENDS sonst - nicht im Protokoll, nicht in der Ablage. Der Manager liest
 * das Serverprotokoll mit, und ein Code darin waere waehrend seiner Frist ein Zugang.
 *
 * <p>Zufall und Uhr sind Naehte: Der Code jeder Probe ist {@code ABCD-2345}, das Beispiel
 * der Absprache mit der Spielerseite.
 */
@DisplayName("Der Befehl /verknuepfen")
class VerknuepfBefehlTest {

    private static final Instant MITTAGS = Instant.parse("2026-11-28T12:00:00Z");

    /** sha256("ABCD2345"), mit hashlib gerechnet - siehe VerknuepfcodeTest. */
    private static final String HASH_ABCD2345 =
            "a00d76646eba91b057841554d5c8334f498dc592ed744bce404f21fe271cd36e";

    private final List<LogRecord> protokollzeilen = new ArrayList<>();
    private final List<Component> gesendet = new ArrayList<>();
    private Logger protokoll;
    private Sprache sprache;
    private SpeicherVerknuepfungen ablage;
    private Verknuepfwerte[] werte;
    private Spielerprobe cara;

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void frisch() {
        protokollzeilen.clear();
        gesendet.clear();
        protokoll = Logger.getLogger("VerknuepfprobeLog-" + UUID.randomUUID());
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
        ablage = new SpeicherVerknuepfungen();
        werte = new Verknuepfwerte[] {Verknuepfwerte.VORGABE};
        cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(1702),
                VerknuepfBefehle.RECHT).schreibtNach(gesendet);
    }

    /** Ein Zufall, der immer ABCD2345 ergibt. */
    private static Verknuepfcode.Zufall abcd2345() {
        int[] folge = {8, 9, 10, 11, 0, 1, 2, 3};
        AtomicInteger i = new AtomicInteger();
        return grenze -> folge[i.getAndIncrement() % folge.length];
    }

    private Befehlsprobe probe(Verknuepfablage mit) {
        Verknuepfung regel = new Verknuepfung(mit, () -> werte[0], abcd2345());
        return new Befehlsprobe(List.of(new VerknuepfBefehle(regel, sprache,
                () -> MITTAGS, protokoll).verknuepfen()));
    }

    @Test
    @DisplayName("1 - die Antwort nennt Code, Frist und Adresse - und der Hash liegt ab")
    void antwortMitCodeFristAdresse() throws CommandSyntaxException {
        probe(ablage).tippe("verknuepfen", cara);

        String bild = String.join("\n", cara.chatBild());
        assertTrue(bild.contains("ABCD-2345"), "der Code in der Anzeigeform: " + bild);
        assertTrue(bild.contains("10 Minuten"), "die Frist: " + bild);
        assertTrue(bild.contains(Verknuepfwerte.VORGABE_ADRESSE), "die Adresse: " + bild);

        Verknuepfeintrag abgelegt = ablage.vonSpieler(cara.spieler().getUniqueId())
                .orElseThrow(() -> new AssertionError("nichts abgelegt"));
        assertEquals(HASH_ABCD2345, abgelegt.codeHash());
        assertEquals(MITTAGS.plusSeconds(600L), abgelegt.giltBis());
    }

    @Test
    @DisplayName("2 - die Zeile mit dem Code KOPIERT ihn beim Anklicken, die anderen nicht")
    void klickKopiert() throws CommandSyntaxException {
        probe(ablage).tippe("verknuepfen", cara);

        assertEquals(2, gesendet.size(), "zwei Zeilen: " + cara.chatBild());
        ClickEvent<?> klick = gesendet.get(0).clickEvent();
        assertTrue(klick != null, "die Codezeile hat keinen Klick");
        assertEquals(ClickEvent.Action.COPY_TO_CLIPBOARD, klick.action(),
                "kopieren - nicht einen Befehl ausfuehren");
        assertEquals("ABCD-2345", ((ClickEvent.Payload.Text) klick.payload()).value());
        // Die Adresszeile kopiert NICHT den Code: Wer auf die Adresse klickt, erwartet
        // nicht, dass sein Zwischenspeicher sich aendert.
        assertNull(gesendet.get(1).clickEvent(), "die Adresszeile kopiert nichts");
    }

    @Test
    @DisplayName("3 - der Klartext steht NICHT im Protokoll und NICHT in der Ablage")
    void klartextNirgendsSonst() throws CommandSyntaxException {
        // DIE PROBE DIESES BEFEHLS. Der Manager liest das Serverprotokoll mit, und
        // Datenbanksicherungen liegen anderswo - ein Klartext dort waere waehrend der
        // Frist ein Zugang zum Konto des Spielers.
        probe(ablage).tippe("verknuepfen", cara);

        assertEquals(1, protokollzeilen.size(), "genau eine Zeile, dass einer geholt hat");
        String zeile = protokollzeilen.get(0).getMessage();
        assertTrue(zeile.contains("Cara"), "WER: " + zeile);
        assertFalse(zeile.contains("ABCD"), "der Code steht im Protokoll: " + zeile);
        assertFalse(zeile.contains("2345"), "der Code steht im Protokoll: " + zeile);
        assertFalse(zeile.contains(HASH_ABCD2345.substring(0, 12)),
                "auch der Hash nicht - er laesst sich waehrend der Frist durchprobieren");
        String abgelegt = ablage.vonSpieler(cara.spieler().getUniqueId()).orElseThrow()
                .toString();
        assertFalse(abgelegt.contains("ABCD2345"), "abgelegt ist der Hash: " + abgelegt);
    }

    @Test
    @DisplayName("4 - eine Frist von EINER Minute liest sich in der Einzahl")
    void eineMinute() throws CommandSyntaxException {
        werte[0] = Verknuepfwerte.VORGABE.mitFrist(1);

        probe(ablage).tippe("verknuepfen", cara);

        String bild = String.join("\n", cara.chatBild());
        assertTrue(bild.contains("gilt 1 Minute -"), bild);
        assertEquals(MITTAGS.plusSeconds(60L),
                ablage.vonSpieler(cara.spieler().getUniqueId()).orElseThrow().giltBis());
    }

    @Test
    @DisplayName("5 - ein zweites /verknuepfen ersetzt den ersten Code")
    void zweitesErsetzt() throws CommandSyntaxException {
        // Ein anderer Zufall beim zweiten Mal - sonst waere "ersetzt" nicht von
        // "derselbe noch einmal" zu unterscheiden.
        int[] zug = {0};
        Verknuepfung regel = new Verknuepfung(ablage, () -> werte[0],
                grenze -> zug[0]++ < Verknuepfcode.LAENGE ? 0 : 1);
        Befehlsprobe baum = new Befehlsprobe(List.of(new VerknuepfBefehle(regel, sprache,
                () -> MITTAGS, protokoll).verknuepfen()));

        baum.tippe("verknuepfen", cara);
        baum.tippe("verknuepfen", cara);

        assertEquals(Optional.empty(), ablage.zuHash(Verknuepfcode.hash("22222222")),
                "der erste Code gilt nicht mehr");
        assertTrue(ablage.zuHash(Verknuepfcode.hash("33333333")).isPresent());
    }

    @Test
    @DisplayName("6 - die KONSOLE bekommt eine Absage und keinen Code")
    void konsoleWirdAbgewiesen() throws CommandSyntaxException {
        Befehlsprobe baum = probe(ablage);

        baum.tippeAufDerKonsole("verknuepfen");

        assertEquals(1, baum.konsoleBild().size(), baum.konsoleBild().toString());
        assertTrue(baum.konsoleBild().get(0).contains("nur im Spiel"),
                baum.konsoleBild().toString());
        assertFalse(baum.konsoleBild().get(0).contains("ABCD"));
        assertTrue(protokollzeilen.isEmpty(), "nichts ausgestellt, nichts protokolliert");
        assertEquals(Optional.empty(), ablage.zuHash(HASH_ABCD2345));
    }

    @Test
    @DisplayName("7 - OHNE das Recht gibt es den Befehl nicht")
    void ohneRechtKeinBefehl() {
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(1703));

        assertThrows(CommandSyntaxException.class,
                () -> probe(ablage).tippe("verknuepfen", bert));
        assertTrue(bert.chatBild().isEmpty());
        assertEquals(Optional.empty(), ablage.vonSpieler(bert.spieler().getUniqueId()));
    }

    @Test
    @DisplayName("8 - eine gestoerte Ablage: Absage, kein Code im Chat, und der Typ im Protokoll")
    void stoerung() throws CommandSyntaxException {
        Verknuepfablage kaputt = new Verknuepfablage() {
            @Override
            public void ersetze(Verknuepfeintrag eintrag) {
                throw new IllegalStateException("Datenbankfehler beim Ablegen");
            }

            @Override
            public Optional<Verknuepfeintrag> vonSpieler(UUID spieler) {
                return Optional.empty();
            }

            @Override
            public Optional<Verknuepfeintrag> zuHash(String codeHash) {
                return Optional.empty();
            }

            @Override
            public int raeumeAb(Instant jetzt) {
                return 0;
            }
        };

        probe(kaputt).tippe("verknuepfen", cara);

        // KEIN Code im Chat: Ein Code, dessen Hash nie abgelegt wurde, waere einer, den
        // die Seite nicht kennt - der Spieler tippte ihn ein und laese "ungueltig".
        String bild = String.join("\n", cara.chatBild());
        assertFalse(bild.contains("ABCD"), bild);
        assertTrue(bild.contains("nicht ausstellen"), bild);
        assertEquals(1, protokollzeilen.size());
        assertTrue(protokollzeilen.get(0).getMessage().contains("IllegalStateException"),
                protokollzeilen.get(0).getMessage());
    }

    @Test
    @DisplayName("9 - der Baum hat keinen Zweig - /verknuepfen nimmt kein Argument")
    void keinArgument() {
        assertEquals(List.of(), probe(ablage).vorschlaege("verknuepfen ", cara));
    }

    @Test
    @DisplayName("10 - ohne Bauteile gibt es den Befehl nicht")
    void fehlendeBauteileWerfen() {
        Verknuepfung regel = new Verknuepfung(ablage, () -> werte[0], abcd2345());
        assertThrows(IllegalArgumentException.class, () -> new VerknuepfBefehle(
                null, sprache, () -> MITTAGS, protokoll));
        assertThrows(IllegalArgumentException.class, () -> new VerknuepfBefehle(
                regel, null, () -> MITTAGS, protokoll));
        assertThrows(IllegalArgumentException.class, () -> new VerknuepfBefehle(
                regel, sprache, null, protokoll));
        assertThrows(IllegalArgumentException.class, () -> new VerknuepfBefehle(
                regel, sprache, () -> MITTAGS, null));
    }
}
