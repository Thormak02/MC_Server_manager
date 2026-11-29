package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Namensablage;
import de.freimarken.kern.Namenseintrag;
import de.freimarken.kern.SpeicherSpielernamen;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Wache, die beim Beitritt den Namen eintraegt (Schritt 17).
 *
 * <p>Was hier geprueft wird, kann keine andere Probe sehen: <b>dass der BEITRITT
 * schreibt</b>. Die Ablage hat ihren Vertrag ({@code NamensVertrag}); dass sie
 * angemeldet ist, haelt Tafel 31ef in {@code GrenzeTest}. Dass der Empfaenger des
 * Ereignisses wirklich in die Ablage schreibt, steht nur hier - darum geht jede Probe
 * durch {@code beimBeitritt} mit einem echten {@link PlayerJoinEvent} und nicht durch
 * die Hilfsmethode.
 *
 * <p>Der ANMELDEVERSUCH geht durch {@code nachAnmeldeversuch}: Ein
 * {@code AsyncPlayerPreLoginEvent} laesst sich ohne Server nicht bauen. Dass der
 * Ereigniszweig die Methode ruft, haelt Tafel 31el; ebenso, dass der Start
 * {@code trageNach} ruft.
 */
@DisplayName("Die Namenswache")
class NamenswacheTest {

    private static final Instant MITTAGS = Instant.parse("2026-11-28T12:00:00Z");
    private static final UUID EMIL = Spielerprobe.kennungAus(1701);

    /** Ein Weg in den Hauptfaden, den der Beitritt nie nehmen darf. */
    private static final Namenswache.Hauptfaden NIE = tat -> {
        throw new AssertionError("der Beitritt laeuft schon im Hauptfaden - er reicht"
                + " nichts weiter");
    };

    private final List<LogRecord> protokollzeilen = new ArrayList<>();
    private Logger protokoll;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void frisch() {
        protokollzeilen.clear();
        protokoll = Logger.getLogger("NamenswacheProbe-" + UUID.randomUUID());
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
    }

    @Test
    @DisplayName("1 - der Beitritt traegt Namen und Zeitpunkt ein")
    void beitrittSchreibt() {
        var ablage = new SpeicherSpielernamen();
        Spielerprobe emil = new Spielerprobe("Emil", EMIL);

        new Namenswache(ablage, () -> MITTAGS, protokoll, NIE)
                .beimBeitritt(new PlayerJoinEvent(emil.spieler(), Component.empty()));

        Namenseintrag gelesen = ablage.lies(EMIL).orElseThrow(
                () -> new AssertionError("der Beitritt hat nichts eingetragen"));
        assertEquals("Emil", gelesen.name());
        assertEquals(MITTAGS, gelesen.zuletzt(),
                "der Zeitpunkt kommt aus der Uhr der Wache und nicht aus dem Ereignis");
        assertTrue(protokollzeilen.isEmpty(), "ein gelungener Beitritt schreibt nichts"
                + " ins Protokoll: " + protokollzeilen.size());
    }

    @Test
    @DisplayName("2 - ein NAMENSWECHSEL beim naechsten Beitritt ueberschreibt den alten")
    void namenswechselUeberschreibt() {
        var ablage = new SpeicherSpielernamen();
        ablage.schreibe(new Namenseintrag(EMIL, "Emil", MITTAGS));
        Instant spaeter = MITTAGS.plusSeconds(86_400L);

        new Namenswache(ablage, () -> spaeter, protokoll, NIE)
                .beimBeitritt(new PlayerJoinEvent(
                        new Spielerprobe("Emilio", EMIL).spieler(), Component.empty()));

        Namenseintrag gelesen = ablage.lies(EMIL).orElseThrow();
        assertEquals("Emilio", gelesen.name());
        assertEquals(spaeter, gelesen.zuletzt());
    }

    @Test
    @DisplayName("3 - eine gestoerte Ablage bricht den Beitritt nicht ab und nennt den Typ")
    void stoerungWirdGemeldet() {
        // ZWEI STOERUNGSRICHTUNGEN, und beide muessen in der Zeile unterscheidbar
        // sein: Ein Netzfehler der Ablage und ein Programmfehler. Ohne den Typnamen
        // saehe der zweite aus wie der erste.
        Namensablage netzWeg = werfendeAblage(
                new IllegalStateException("Datenbankfehler beim Eintragen - Netz ist weg"),
                new int[1]);
        Namensablage programmfehler = werfendeAblage(null, new int[1]);

        Spielerprobe emil = new Spielerprobe("Emil", EMIL);
        new Namenswache(netzWeg, () -> MITTAGS, protokoll, NIE)
                .beimBeitritt(new PlayerJoinEvent(emil.spieler(), Component.empty()));
        new Namenswache(programmfehler, () -> MITTAGS, protokoll, NIE)
                .beimBeitritt(new PlayerJoinEvent(emil.spieler(), Component.empty()));

        assertEquals(2, protokollzeilen.size(), "je Stoerung genau eine Zeile");
        String erste = protokollzeilen.get(0).getMessage();
        String zweite = protokollzeilen.get(1).getMessage();
        assertTrue(erste.contains("Emil") && erste.contains("IllegalStateException"),
                erste);
        assertTrue(zweite.contains("NoSuchElementException"),
                "ein Programmfehler muss sich als solcher zeigen: " + zweite);
    }

    @Test
    @DisplayName("4 - ohne Bauteile gibt es die Wache nicht")
    void fehlendeBauteileWerfen() {
        var ablage = new SpeicherSpielernamen();
        assertThrows(IllegalArgumentException.class,
                () -> new Namenswache(null, () -> MITTAGS, protokoll, NIE));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenswache(ablage, null, protokoll, NIE));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenswache(ablage, () -> MITTAGS, null, NIE));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenswache(ablage, () -> MITTAGS, protokoll, null),
                "ohne den Weg in den Hauptfaden schriebe ein Anmeldeversuch im"
                        + " Netzfaden - oder gar nicht");
    }

    @Test
    @DisplayName("5 - ein GEBANNTER Anmeldeversuch schreibt den heutigen Namen, im Hauptfaden")
    void gebannterVersuchSchreibt() {
        // DER FALL DER BANNLISTE: Emil ist gebannt und hat sich umbenannt. Er tritt
        // nie bei, also schreibt der Beitritt nie - ohne diesen Zweig stuende er fuer
        // immer als "Emil" da.
        var ablage = new SpeicherSpielernamen();
        ablage.schreibe(new Namenseintrag(EMIL, "Emil", MITTAGS));
        Instant spaeter = MITTAGS.plusSeconds(86_400L);
        List<Runnable> vorgemerkt = new ArrayList<>();
        var wache = new Namenswache(ablage, () -> spaeter, protokoll, vorgemerkt::add);

        wache.nachAnmeldeversuch(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, EMIL,
                "Emilio");

        // ERST NUR VORGEMERKT: Der Versuch kommt im Netzfaden an, und dort darf nichts
        // auf die eine Verbindung schreiben.
        assertEquals("Emil", ablage.lies(EMIL).orElseThrow().name(),
                "im Netzfaden geschrieben - es darf nur vorgemerkt werden");
        assertEquals(1, vorgemerkt.size(), "genau ein Schreibzug fuer den Hauptfaden");

        vorgemerkt.get(0).run();

        Namenseintrag gelesen = ablage.lies(EMIL).orElseThrow();
        assertEquals("Emilio", gelesen.name());
        assertEquals(spaeter, gelesen.zuletzt());
        assertTrue(protokollzeilen.isEmpty(), "nichts zu klagen: " + protokollzeilen.size());
    }

    @Test
    @DisplayName("6 - nur ein BANN schreibt; andere Abweisungen und eine Zulassung nicht")
    void nurGebannteSchreiben() {
        // BEIDE RICHTUNGEN, ueber alle Ergebnisse der Tuer: Ein Zweig, der jede Abweisung
        // nimmt, schriebe die Namen von Fremden, die nur an Whitelist oder vollem Server
        // scheitern; einer, der auch ALLOWED nimmt, schriebe jeden Beitritt doppelt.
        int banne = 0;
        int andere = 0;
        for (AsyncPlayerPreLoginEvent.Result ergebnis
                : AsyncPlayerPreLoginEvent.Result.values()) {
            var ablage = new SpeicherSpielernamen();
            List<Runnable> vorgemerkt = new ArrayList<>();
            var wache = new Namenswache(ablage, () -> MITTAGS, protokoll, vorgemerkt::add);

            wache.nachAnmeldeversuch(ergebnis, EMIL, "Emil");
            vorgemerkt.forEach(Runnable::run);

            if (ergebnis == AsyncPlayerPreLoginEvent.Result.KICK_BANNED) {
                banne++;
                assertEquals(1, vorgemerkt.size(), ergebnis.name());
                assertEquals("Emil", ablage.lies(EMIL).orElseThrow().name(),
                        ergebnis.name());
            } else {
                andere++;
                assertEquals(0, vorgemerkt.size(), ergebnis.name() + " darf nichts vormerken");
                assertTrue(ablage.lies(EMIL).isEmpty(), ergebnis.name());
            }
        }
        // Die Vorbereitung selbst: Ohne den Bann und ohne die anderen in der Aufzaehlung
        // prueft die Schleife nur eine Richtung. ALLOWED, KICK_FULL, KICK_WHITELIST und
        // KICK_OTHER sind die anderen.
        assertEquals(1, banne, "KICK_BANNED nicht gesehen");
        assertTrue(andere >= 4, "nur " + andere + " andere Ergebnisse gesehen");
        // Auch ohne Ergebnis schreibt nichts.
        var ablage = new SpeicherSpielernamen();
        List<Runnable> vorgemerkt = new ArrayList<>();
        new Namenswache(ablage, () -> MITTAGS, protokoll, vorgemerkt::add)
                .nachAnmeldeversuch(null, EMIL, "Emil");
        assertEquals(0, vorgemerkt.size(), "ohne Ergebnis");
    }

    @Test
    @DisplayName("7 - das Nachtragen beim Start fuellt Luecken und laesst vorhandene Zeilen")
    void nachtragenFuelltLuecken() {
        Instant jetzt = MITTAGS.plusSeconds(2 * 86_400L);
        Instant besuch = MITTAGS.minusSeconds(30 * 86_400L);
        UUID anna = Spielerprobe.kennungAus(1702);
        UUID bert = Spielerprobe.kennungAus(1703);
        UUID cora = Spielerprobe.kennungAus(1704);
        UUID dora = Spielerprobe.kennungAus(1705);
        UUID emma = Spielerprobe.kennungAus(1706);
        var ablage = new SpeicherSpielernamen();
        ablage.schreibe(new Namenseintrag(anna, "Anna_heute", MITTAGS));
        var wache = new Namenswache(ablage, () -> jetzt, protokoll, NIE);

        int neu = wache.trageNach(Arrays.asList(
                offline(anna, "Anna_alt", besuch.toEpochMilli()),
                offline(bert, "Bert", besuch.toEpochMilli()),
                offline(cora, "Cora", 0L),
                offline(dora, null, besuch.toEpochMilli()),
                offline(emma, "x".repeat(Namenseintrag.HOECHSTE_NAMENSLAENGE + 1),
                        besuch.toEpochMilli()),
                null));

        assertEquals(2, neu, "Bert und Cora sind neu");
        assertEquals("Anna_heute", ablage.lies(anna).orElseThrow().name(),
                "eine Zeile aus einem Beitritt wird nie ueberschrieben");
        assertEquals(MITTAGS, ablage.lies(anna).orElseThrow().zuletzt());
        assertEquals(besuch, ablage.lies(bert).orElseThrow().zuletzt(),
                "der Zeitpunkt ist der letzte Besuch laut Server");
        assertEquals(jetzt, ablage.lies(cora).orElseThrow().zuletzt(),
                "kennt der Server keinen Besuch, gilt die Uhr der Wache");
        assertTrue(ablage.lies(dora).isEmpty(), "ohne Namen gibt es nichts einzutragen");
        assertTrue(ablage.lies(emma).isEmpty(), "ein ungueltiger Name wird uebergangen");

        assertEquals(1, protokollzeilen.size(), "EINE Zeile fuer den ganzen Lauf");
        LogRecord zeile = protokollzeilen.get(0);
        assertEquals(Level.INFO, zeile.getLevel());
        assertTrue(zeile.getMessage().contains("2 neu, 1 schon eingetragen, 3 ohne"
                + " gueltigen Namen - von 6 Spielern"), zeile.getMessage());
    }

    @Test
    @DisplayName("8 - bricht die Ablage beim Nachtragen, endet es mit EINER Zeile und nennt den Typ")
    void nachtragenBrichtSauberAb() {
        // ZWEI STOERUNGSRICHTUNGEN wie bei 3 - und hier zusaetzlich: Ist die Datenbank
        // weg, waere jeder weitere Versuch dieselbe Klage. Gezaehlt wird, wie oft die
        // Ablage gefragt wurde.
        List<OfflinePlayer> drei = List.of(
                offline(Spielerprobe.kennungAus(1711), "Anna", 0L),
                offline(Spielerprobe.kennungAus(1712), "Bert", 0L),
                offline(Spielerprobe.kennungAus(1713), "Cora", 0L));
        int[] netzVersuche = new int[1];
        int[] programmVersuche = new int[1];

        int erstes = new Namenswache(werfendeAblage(new IllegalStateException(
                "Datenbankfehler beim Nachtragen - Netz ist weg"), netzVersuche),
                () -> MITTAGS, protokoll, NIE).trageNach(drei);
        int zweites = new Namenswache(werfendeAblage(null, programmVersuche),
                () -> MITTAGS, protokoll, NIE).trageNach(drei);

        assertEquals(0, erstes);
        assertEquals(0, zweites);
        assertEquals(1, netzVersuche[0], "nach dem ersten Fehler wird abgebrochen");
        assertEquals(1, programmVersuche[0], "nach dem ersten Fehler wird abgebrochen");
        assertEquals(2, protokollzeilen.size(), "je Lauf genau eine Zeile");
        assertEquals(Level.WARNING, protokollzeilen.get(0).getLevel());
        assertTrue(protokollzeilen.get(0).getMessage().contains("IllegalStateException"),
                protokollzeilen.get(0).getMessage());
        assertTrue(protokollzeilen.get(1).getMessage().contains("NoSuchElementException"),
                "ein Programmfehler muss sich als solcher zeigen: "
                        + protokollzeilen.get(1).getMessage());
    }

    /**
     * Ein Spieler, den der Server kennt - als Stellvertreter, der NUR Kennung, Name und
     * letzten Besuch beantwortet. Fragt die Wache etwas anderes, faellt die Probe um,
     * statt eine Annahme still durchzulassen.
     */
    private static OfflinePlayer offline(UUID kennung, String name, long zuletztGesehen) {
        return (OfflinePlayer) Proxy.newProxyInstance(
                NamenswacheTest.class.getClassLoader(),
                new Class<?>[] {OfflinePlayer.class},
                (selbst, methode, argumente) -> switch (methode.getName()) {
                    case "getUniqueId" -> kennung;
                    case "getName" -> name;
                    case "getLastSeen" -> zuletztGesehen;
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == argumente[0];
                    case "toString" -> "Offline(" + name + ")";
                    default -> throw new UnsupportedOperationException(
                            "die Probe beantwortet " + methode.getName() + " nicht");
                });
    }

    /**
     * Eine Ablage, die beim Schreiben wirft - mit dem gegebenen Fehler, oder mit einem
     * ECHTEN Programmfehler, wenn keiner gegeben ist. {@code versuche[0]} zaehlt mit.
     */
    private static Namensablage werfendeAblage(RuntimeException fehler, int[] versuche) {
        return new Namensablage() {
            @Override
            public Optional<Namenseintrag> lies(UUID spieler) {
                return Optional.empty();
            }

            @Override
            public void schreibe(Namenseintrag eintrag) {
                wirf();
            }

            @Override
            public boolean schreibeWennNeu(Namenseintrag eintrag) {
                wirf();
                return true;
            }

            private void wirf() {
                versuche[0]++;
                if (fehler != null) {
                    throw fehler;
                }
                // Ein echter Programmfehler und kein nachgebauter: get() auf leer.
                Optional.empty().get();
            }
        };
    }
}
