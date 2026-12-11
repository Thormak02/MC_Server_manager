package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Stadtende nimmt die Stadt aus ihrem Buendnis [A39, Pruefer]: Aufgabe, Raeumung und
 * Verfall laufen ueber DENSELBEN Haken wie im Plugin (gibBuendnisende), und ein werfender
 * Haken nimmt das Ende zurueck.
 */
@DisplayName("Buendnisse - Stadtende ueber das Freistadtbuch (Bahn A, A39)")
class BuendnisStadtendeBahnATest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-11T12:00:00Z");

    private final UUID anna = new UUID(2L, 1L);
    private final UUID bert = new UUID(2L, 2L);
    private final UUID carl = new UUID(2L, 3L);
    private final UUID dora = new UUID(2L, 4L);

    private final AtomicBoolean austragenWirft = new AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicLong tick =
            new java.util.concurrent.atomic.AtomicLong();
    private final SpeicherBuendnisse lager = new SpeicherBuendnisse();
    private final Buendnisablage ablage = (Buendnisablage) Proxy.newProxyInstance(
            Buendnisablage.class.getClassLoader(), new Class<?>[] {Buendnisablage.class},
            (eigen, m, a) -> {
                if (austragenWirft.get() && m.getName().equals("trageAus")) {
                    throw new IllegalStateException("Verbindung weg");
                }
                try {
                    return m.invoke(lager, a);
                } catch (InvocationTargetException wurf) {
                    throw wurf.getCause();
                }
            });
    private final Kasse kasse = new SpeicherKasse(10_000_000L);
    /** EIN Zug fuer beide Buecher wie im Plugin - ein geschachtelter wuerde werfen. */
    private final Speicherzug zug = new Speicherzug();
    private final Freistadtbuch freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(),
            new SpeicherLager(), kasse, new Stadtkasse(new SpeicherKasse(0L)),
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte")),
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Kosmetikattrappe(), zug);
    private final Buendnisbuch buch = new Buendnisbuch(ablage, kasse, zug,
            () -> new Buendniswerte(true, 5_000L, 1_000L, 3, 24, 5, 30),
            // Eine Uhr, die tickt - "die naechstaelteste" braucht verschiedene Beitrittszeiten.
            () -> JETZT.plusMillis(tick.incrementAndGet()));

    {
        // Derselbe Haken wie im Plugin (richteBuendnisseEin).
        freistaedte.gibBuendnisende(buch::stadtEndetImZug);
    }

    private Parzelle stadt(UUID wer, String name) {
        freistaedte.gruende(WELT, wer, name, 99);
        return freistaedte.staedte(WELT).stream().filter(s -> s.gehoert(wer)).findFirst()
                .orElseThrow();
    }

    private void tritBei(Parzelle fuehrung, Parzelle neue) {
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN,
                buch.ladeEin(fuehrung, fuehrung.eigentuemer(), neue).bescheid());
        assertEquals(Buendnisbuch.Bescheid.BEIGETRETEN,
                buch.nimmAn(neue, neue.eigentuemer(), null).bescheid());
    }

    private int mitte(int feld) {
        return freistaedte.plan().feldMitte(feld);
    }

    @Test
    @DisplayName("39a-21 Aufgabe, Raeumung und Verfall nehmen die Stadt aus dem Buendnis; die"
            + " Fuehrung geht jedes Mal an die naechstaelteste")
    void endeNimmtHeraus() {
        Parzelle a = stadt(anna, "annastadt");
        Parzelle b = stadt(bert, "bertstadt");
        Parzelle c = stadt(carl, "carlstadt");
        Parzelle d = stadt(dora, "dorastadt");
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET,
                buch.gruende(a, anna, "Hanse").bescheid());
        tritBei(a, b);
        tritBei(a, c);
        tritBei(a, d);

        assertEquals(Freistadtbuch.Endebescheid.BEENDET,
                freistaedte.gibAuf(WELT, anna, mitte(a.x()), mitte(a.z())).bescheid());
        assertTrue(buch.vonStadt(a.kasse()).isEmpty(), "Aufgabe: nicht mehr Mitglied");
        assertEquals(b.kasse(), buch.vonStadt(b.kasse()).orElseThrow().fuehrung());

        assertEquals(Freistadtbuch.Endebescheid.BEENDET,
                freistaedte.raeume(WELT, "bertstadt").bescheid());
        assertTrue(buch.vonStadt(b.kasse()).isEmpty(), "Raeumung: nicht mehr Mitglied");
        assertEquals(c.kasse(), buch.vonStadt(c.kasse()).orElseThrow().fuehrung());

        assertTrue(freistaedte.lasseVerfallen(c).geschrieben());
        assertTrue(buch.vonStadt(c.kasse()).isEmpty(), "Verfall: nicht mehr Mitglied");
        Buendnisbuch.Buendnis rest = buch.vonStadt(d.kasse()).orElseThrow();
        assertEquals(d.kasse(), rest.fuehrung());
        assertEquals(1, rest.mitglieder().size());
        // Keine Waise: die verbliebene Fuehrung kann aufloesen.
        assertEquals(Buendnisbuch.Bescheid.AUFGELOEST, buch.loeseAuf(d, dora).bescheid());
    }

    @Test
    @DisplayName("39a-22 Wirft der Buendnis-Haken, nimmt er die Aufgabe zurueck: die Stadt"
            + " steht, ist weiter Mitglied und fuehrt weiter")
    void wurfNimmtEndeZurueck() {
        Parzelle a = stadt(anna, "annastadt");
        Parzelle b = stadt(bert, "bertstadt");
        buch.gruende(a, anna, "Hanse");
        tritBei(a, b);
        austragenWirft.set(true);
        assertEquals(Freistadtbuch.Endebescheid.GESTOERT,
                freistaedte.gibAuf(WELT, anna, mitte(a.x()), mitte(a.z())).bescheid());
        assertTrue(freistaedte.staedte(WELT).stream().anyMatch(s -> s.id() == a.id()),
                "die Stadt steht noch");
        austragenWirft.set(false);
        assertEquals(a.kasse(), buch.vonStadt(a.kasse()).orElseThrow().fuehrung());
        assertFalse(buch.vonStadt(b.kasse()).orElseThrow().mitglieder().isEmpty());
    }
}
