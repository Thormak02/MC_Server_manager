package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Buendniskasse am Stadtende [C40]: Geht die LETZTE Stadt (Aufgabe), loest das Buendnis im
 * Zug des Endes auf, die Kasse landet in ihrer Stadtkasse - und die geht mit dem Ende an den
 * Besitzer. Geht eine von mehreren, bleibt das Geld im Buendnis.
 */
@DisplayName("Buendniskasse - Stadtende ueber das Freistadtbuch (Bahn C, C40)")
class BuendniskasseStadtendeBahnCTest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-11T12:00:00Z");

    private final UUID anna = new UUID(3L, 1L);
    private final UUID bert = new UUID(3L, 2L);
    private final AtomicLong tick = new AtomicLong();
    private final SpeicherBuendnisse ablage = new SpeicherBuendnisse();
    private final Kasse kasse = new SpeicherKasse(10_000_000L);
    private final Stadtkasse stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
    private final Speicherzug zug = new Speicherzug();
    private final Freistadtbuch freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(),
            new SpeicherLager(), kasse, stadtkasse,
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte")),
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Kosmetikattrappe(), zug);
    private final Buendnisbuch buch = new Buendnisbuch(ablage, kasse, zug,
            () -> new Buendniswerte(true, 5_000L, 1_000L, 3, 24, 5, 30),
            () -> JETZT.plusMillis(tick.incrementAndGet()));

    {
        // Wie im Plugin (richteBuendnisseEin): derselbe Haken, dieselbe Kasse.
        freistaedte.gibBuendnisende(buch::stadtEndetImZug);
        buch.gibKasse(new Buendniskasse(stadtkasse, konto -> freistaedte.staedte(WELT).stream()
                .filter(s -> s.kasse().equals(konto)).findFirst()));
    }

    private Parzelle stadt(UUID wer, String name) {
        freistaedte.gruende(WELT, wer, name, 99);
        return freistaedte.staedte(WELT).stream().filter(s -> s.gehoert(wer)).findFirst()
                .orElseThrow();
    }

    private int mitte(int feld) {
        return freistaedte.plan().feldMitte(feld);
    }

    @Test
    @DisplayName("40c-10 Geht eine von zwei Staedten, bleibt das Geld im Buendnis; geht die"
            + " letzte, bekommt ihr Besitzer die Buendniskasse mit der Stadtkasse")
    void letzteStadtNimmtKasseMit() {
        Parzelle a = stadt(anna, "annastadt");
        Parzelle b = stadt(bert, "bertstadt");
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET, buch.gruende(a, anna, "Hanse").bescheid());
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN, buch.ladeEin(a, anna, b).bescheid());
        assertEquals(Buendnisbuch.Bescheid.BEIGETRETEN, buch.nimmAn(b, bert, null).bescheid());
        UUID kennung = buch.vonStadt(a.kasse()).orElseThrow().kennung();
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT,
                buch.zahleEin(a, anna, 4_000L, false).bescheid());
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT,
                buch.zahleEin(b, bert, 6_000L, false).bescheid());

        assertEquals(Freistadtbuch.Endebescheid.BEENDET,
                freistaedte.gibAuf(WELT, anna, mitte(a.x()), mitte(a.z())).bescheid());
        assertEquals(10_000L, buch.kassenstand(kennung), "Austritt durch Ende nimmt nichts mit");

        long vorher = kasse.guthaben(bert);
        Freistadtbuch.Endeentscheid ende = freistaedte.gibAuf(WELT, bert, mitte(b.x()),
                mitte(b.z()));
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, ende.bescheid());
        assertEquals(0L, buch.kassenstand(kennung));
        assertEquals(10_000L, ende.kasse(), "die Buendniskasse ging in die Stadtkasse");
        assertEquals(vorher + ende.erstattung() + 10_000L, kasse.guthaben(bert));
    }
}
