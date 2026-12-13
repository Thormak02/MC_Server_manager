package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Der EINE Riegel vor jeder Faehigkeit [08.12.2026, E2, J2]. Geste und
 * {@code /beruf faehigkeit <name>} fragen beide hier - ohne Bukkit, voll pruefbar.
 *
 * <p>Reihenfolge: zugeordnet, gebaut, Beruf, Stufe, Stadtfrieden, Welt/Zutritt, laeuft
 * schon, Abklingzeit, Wettbewerb. Der Wettbewerb zuletzt, weil er die Ablage fragt.
 */
public final class Faehigkeitsregel {

    private Faehigkeitsregel() {
    }

    /** Woran es scheitert - oder {@link #GUT}. */
    public enum Grund {
        /** Die Art haengt an keinem Beruf (Zuordnung in der Datei). */
        NICHT_ZUGEORDNET,
        /** Die Art ist noch nicht gebaut - "kommt bald". */
        NICHT_GEBAUT,
        /** Er haelt den Beruf nicht. */
        KEIN_BERUF,
        /** Seine Stufe ist zu klein. */
        STUFE_FEHLT,
        /** Im Stadtfrieden (Altfurt) ruhen alle Faehigkeiten. */
        FRIEDEN,
        /** Die Welt gehoert nicht zu den Arbeitswelten, oder ihr Zutritt fehlt ihm. */
        WELT,
        /** Sie wirkt schon. */
        LAEUFT,
        /** Die Abklingzeit laeuft noch. */
        ABKLINGEN,
        /** Angel-Art waehrend eines Angelwettbewerbs, in dem er mitmacht. */
        WETTBEWERB,
        /** Darf wirken. */
        GUT
    }

    /**
     * Der Ort, an dem er steht - vom Plugin aus seinen Weltmengen beantwortet.
     *
     * @param arbeitswelt ob die Welt zur Verdienst-Weltmenge gehoert
     * @param frieden     ob die Welt im Stadtfrieden liegt
     * @param zutritt     ob er die Welt nach den Zutrittsregeln betreten darf
     * @param welt        der Name der Welt in der config.yml (wie in {@code welten:} einer
     *                    Art) - {@code null} fuer eine fremde Welt
     */
    public record Lage(boolean arbeitswelt, boolean frieden, boolean zutritt, String welt) {

        /** Ohne Weltnamen - nur fuer Arten ohne eigene Weltliste aussagekraeftig. */
        public Lage(boolean arbeitswelt, boolean frieden, boolean zutritt) {
            this(arbeitswelt, frieden, zutritt, null);
        }
    }

    /**
     * Das Urteil.
     *
     * @param rest die restliche Abklingzeit in ganzen Sekunden (aufgerundet, mindestens 1)
     *             bei {@link Grund#ABKLINGEN}, sonst 0
     */
    public record Urteil(Grund grund, Faehigkeitswerte.Stelle stelle, long rest) {
        public boolean gut() {
            return grund == Grund.GUT;
        }
    }

    /**
     * Prueft eine Aktivierung.
     *
     * @param gehalten     die Berufe, die er haelt
     * @param stufen       seine Stufe je Grundberuf
     * @param bereitAb     ab wann die Abklingzeit vorbei ist, oder {@code null}
     * @param laeuft       ob die Art bei ihm gerade wirkt
     * @param imWettbewerb ob er in einem offenen Angelwettbewerb mitmacht; wirft die Frage,
     *                     gilt "ja" - die sichere Richtung
     */
    public static Urteil pruefe(Faehigkeitswerte werte, Faehigkeitsart art, Set<String> gehalten,
                                Map<String, Integer> stufen, Lage lage, Instant bereitAb,
                                boolean laeuft, Instant jetzt, BooleanSupplier imWettbewerb) {
        Optional<Faehigkeitswerte.Stelle> stelle = werte.stelle(art);
        if (stelle.isEmpty()) {
            return new Urteil(Grund.NICHT_ZUGEORDNET, null, 0L);
        }
        Faehigkeitswerte.Stelle s = stelle.get();
        if (!art.gebaut()) {
            return new Urteil(Grund.NICHT_GEBAUT, s, 0L);
        }
        if (!gehalten.contains(s.beruf())) {
            return new Urteil(Grund.KEIN_BERUF, s, 0L);
        }
        if (stufen.getOrDefault(s.beruf(), 0) < s.stufe()) {
            return new Urteil(Grund.STUFE_FEHLT, s, 0L);
        }
        if (lage.frieden()) {
            return new Urteil(Grund.FRIEDEN, s, 0L);
        }
        if (!lage.arbeitswelt() || !lage.zutritt()
                || !werte.einstellung(art).wirktIn(lage.welt())) {
            // Die Weltliste der Art VERENGT nur: Sie steht hinter Frieden und Rahmen.
            return new Urteil(Grund.WELT, s, 0L);
        }
        if (laeuft) {
            return new Urteil(Grund.LAEUFT, s, 0L);
        }
        if (bereitAb != null && jetzt.isBefore(bereitAb)) {
            long ms = Duration.between(jetzt, bereitAb).toMillis();
            return new Urteil(Grund.ABKLINGEN, s, Math.max(1L, (ms + 999L) / 1000L));
        }
        if (sperrtWettbewerb(werte, art, imWettbewerb)) {
            return new Urteil(Grund.WETTBEWERB, s, 0L);
        }
        return new Urteil(Grund.GUT, s, 0L);
    }

    /**
     * Der Wettbewerbs-Riegel allein - auch am ORT DER WIRKUNG gefragt (beim Auswerfen):
     * Wer erst aktiviert und sich dann anmeldet, soll im Wettbewerb keinen Vorteil haben.
     */
    public static boolean sperrtWettbewerb(Faehigkeitswerte werte, Faehigkeitsart art,
                                           BooleanSupplier imWettbewerb) {
        if (!art.angelt() || werte.einstellung(art).imWettbewerb()) {
            return false;
        }
        try {
            return imWettbewerb.getAsBoolean();
        } catch (RuntimeException fehler) {
            return true;
        }
    }

    /** Ab wann sie nach einer Aktivierung jetzt wieder bereit ist (ohne Nachlass). */
    public static Instant bereitAb(Faehigkeitswerte werte, Faehigkeitsart art, Instant jetzt) {
        return bereitAb(werte, art, jetzt, 0);
    }

    /**
     * Ab wann sie wieder bereit ist - die Abklingzeit um {@code nachlassPromille} gekuerzt
     * [P44, C3: Fertigkeitsstufe ihres Berufs], auf ganze Sekunden abgerundet.
     */
    public static Instant bereitAb(Faehigkeitswerte werte, Faehigkeitsart art, Instant jetzt,
                                   int nachlassPromille) {
        long sekunden = werte.einstellung(art).abklingzeit();
        int n = Math.max(0, Math.min(Fertigkeitswerte.VOLL, nachlassPromille));
        return jetzt.plusSeconds(sekunden * (Fertigkeitswerte.VOLL - n) / Fertigkeitswerte.VOLL);
    }
}
