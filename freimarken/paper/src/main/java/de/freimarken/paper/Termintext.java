package de.freimarken.paper;

import de.freimarken.kern.Termin;
import java.time.Instant;
import java.time.ZoneId;

/** Ein Termin als Werte fuer einen Satz - fuer {@code /termine} und den Beitritt. */
final class Termintext {

    private Termintext() {
    }

    static Einsatz werte(Sprache sprache, Termin termin, ZoneId zone) {
        return Einsatz.von("nummer", Long.toString(termin.nummer()))
                .mit("zeit", zeit(sprache, termin.beginn(), zone))
                .mit("bis", zeit(sprache, termin.ende(), zone))
                .mit("titel", termin.titel());
    }

    private static String zeit(Sprache sprache, Instant wann, ZoneId zone) {
        return sprache.muster(TerminSatz.ZEIT_MUSTER).format(wann.atZone(zone));
    }
}
