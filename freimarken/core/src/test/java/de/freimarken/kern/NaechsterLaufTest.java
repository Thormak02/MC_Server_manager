package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der naechste Lauf des Wettbewerbs")
class NaechsterLaufTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final LocalDate SONNTAG = LocalDate.of(2026, 11, 22);

    private static Optional<LocalDate> tag(boolean an, LocalTime beginn, Instant jetzt) {
        Wettbewerbswerte werte = new Wettbewerbswerte(an, beginn, Duration.ofHours(1),
                Set.of(DayOfWeek.SUNDAY), 0L, 0L, List.of(100), 1, Map.of(), 0);
        return new Wettbewerbsbuch(new SpeicherKasse(0L), new SpeicherWettbewerb(),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitWettbewerb(werte)
                        .mitZeit(new Zeitwerte(BERLIN, Zeitwerte.VORGABE.takt(),
                                Zeitwerte.VORGABE.untaetigNach()))), new Speicherzug())
                .naechsterLauf(jetzt).map(Wettbewerbswerte.Lauf::tag);
    }

    private static Instant um(LocalDate tag, int stunde, int minute) {
        return tag.atTime(stunde, minute).atZone(BERLIN).toInstant();
    }

    @Test
    @DisplayName("Bis zum Ende ist es der laufende, danach der in einer Woche")
    void laufendeUndNaechste() {
        LocalTime beginn = LocalTime.of(18, 0);
        assertEquals(Optional.of(SONNTAG), tag(true, beginn, um(SONNTAG.minusDays(6), 9, 0)));
        assertEquals(Optional.of(SONNTAG), tag(true, beginn, um(SONNTAG, 18, 59)));
        assertEquals(Optional.of(SONNTAG.plusDays(7)), tag(true, beginn, um(SONNTAG, 19, 0)));
    }

    @Test
    @DisplayName("Ein Fenster ueber Mitternacht laeuft am naechsten Tag noch")
    void ueberMitternacht() {
        assertEquals(Optional.of(SONNTAG),
                tag(true, LocalTime.of(23, 30), um(SONNTAG.plusDays(1), 0, 10)));
    }

    @Test
    @DisplayName("Ist der Wettbewerb aus, kommt keiner")
    void aus() {
        assertEquals(Optional.empty(), tag(false, LocalTime.of(18, 0), um(SONNTAG, 9, 0)));
    }
}
