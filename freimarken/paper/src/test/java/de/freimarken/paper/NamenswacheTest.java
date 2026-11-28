package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Namensablage;
import de.freimarken.kern.Namenseintrag;
import de.freimarken.kern.SpeicherSpielernamen;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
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
 */
@DisplayName("Die Namenswache")
class NamenswacheTest {

    private static final Instant MITTAGS = Instant.parse("2026-11-28T12:00:00Z");
    private static final UUID EMIL = Spielerprobe.kennungAus(1701);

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

        new Namenswache(ablage, () -> MITTAGS, protokoll)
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

        new Namenswache(ablage, () -> spaeter, protokoll)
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
                new IllegalStateException("Datenbankfehler beim Eintragen - Netz ist weg"));
        Namensablage programmfehler = werfendeAblage(null);

        Spielerprobe emil = new Spielerprobe("Emil", EMIL);
        new Namenswache(netzWeg, () -> MITTAGS, protokoll)
                .beimBeitritt(new PlayerJoinEvent(emil.spieler(), Component.empty()));
        new Namenswache(programmfehler, () -> MITTAGS, protokoll)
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
                () -> new Namenswache(null, () -> MITTAGS, protokoll));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenswache(ablage, null, protokoll));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenswache(ablage, () -> MITTAGS, null));
    }

    /**
     * Eine Ablage, die beim Schreiben wirft - mit dem gegebenen Fehler, oder mit einem
     * ECHTEN Programmfehler, wenn keiner gegeben ist.
     */
    private static Namensablage werfendeAblage(RuntimeException fehler) {
        return new Namensablage() {
            @Override
            public Optional<Namenseintrag> lies(UUID spieler) {
                return Optional.empty();
            }

            @Override
            public void schreibe(Namenseintrag eintrag) {
                if (fehler != null) {
                    throw fehler;
                }
                // Ein echter Programmfehler und kein nachgebauter: get() auf leer.
                Optional.empty().get();
            }
        };
    }
}
