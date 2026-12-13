package de.freimarken.kern;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * "Eigene Parzelle bebaut" - wie viele Bloecke ein Spieler auf seinen EIGENEN Parzellen
 * selbst gesetzt hat, laut Blockbuch [K44, Nutzer 12.12.2026, Rang Buerger].
 *
 * <p>Gezaehlt wird je Parzelle des Spielers in der Grundstueckswelt, ueber die ganze
 * Hoehe der Welt; die Grundflaeche kommt aus dem {@link Rasterplan}. Eine Parzelle, die
 * zweimal in der Liste steht (Gruppe), zaehlt nur einmal.
 *
 * <p><b>Grenze:</b> Das Blockbuch raeumt nach {@code blockbuch.frist-tage} auf. Wer vor
 * langer Zeit gebaut und seither nichts gesetzt hat, kann darum unter die Zahl fallen -
 * ein erreichter Rang bleibt trotzdem, denn der Aufstieg nimmt nie etwas zurueck.
 */
public final class Bauzaehlung {

    /** Die Hoehe, ueber die gezaehlt wird - weiter als jede Welt. */
    public static final int TIEFSTE_Y = -4096;

    /** Siehe {@link #TIEFSTE_Y}. */
    public static final int HOECHSTE_Y = 4096;

    private Bauzaehlung() {
    }

    /**
     * Die Zahl der selbst gesetzten Bloecke auf eigenen Parzellen, hoechstens
     * {@code hoechstens}.
     */
    public static long gesetztAufEigenen(Blockbuchablage buch, BesitzLager lager,
                                         Rasterplan plan, String welt, UUID wer,
                                         int hoechstens) {
        if (buch == null || lager == null || plan == null || welt == null || wer == null) {
            throw new IllegalArgumentException("Gezaehlt wird mit Buch, Lager, Plan,"
                    + " Welt und Spieler");
        }
        if (hoechstens < 1) {
            throw new IllegalArgumentException("Eine Grenze unter 1 ist keine");
        }
        Set<Quader> kaesten = new LinkedHashSet<>();
        for (Parzelle parzelle : lager.vonSpieler(welt, wer)) {
            if (!parzelle.gehoert(wer)) {
                continue;
            }
            kaesten.add(grundflaeche(plan, parzelle.x(), parzelle.z()));
        }
        long summe = 0L;
        for (Quader kasten : kaesten) {
            int rest = (int) (hoechstens - summe);
            if (rest < 1) {
                break;
            }
            summe += buch.gesetztIn(wer, welt, kasten, rest);
        }
        return summe;
    }

    /**
     * Der Kasten einer Parzelle, ueber die ganze Hoehe [K44 Behebung].
     *
     * <p>JE ACHSE aus dem Plan und ohne Kantenlaenge: Die letzte Reihe liegt vor dem Weg
     * der naechsten Zelle ({@code ursprung(n + 1) - weg - 1}). So stimmt der Kasten auch
     * bei einer Parzelle, die breiter als tief ist (24 x 32), und der Rasterplan braucht
     * dafuer keine Methode, die es nur bei quadratischen Parzellen gibt.
     */
    public static Quader grundflaeche(Rasterplan plan, int parzelleX, int parzelleZ) {
        int x = plan.ursprungX(parzelleX);
        int z = plan.ursprungZ(parzelleZ);
        int bisX = plan.ursprungX(parzelleX + 1) - plan.wegBreite() - 1;
        int bisZ = plan.ursprungZ(parzelleZ + 1) - plan.wegBreite() - 1;
        return new Quader(x, TIEFSTE_Y, z, bisX, HOECHSTE_Y, bisZ);
    }

    /**
     * Der Deckel der Zaehlung: die hoechste Zahl, die irgendwo VERLANGT wird - in der
     * Rangleiter, im Muenzhaus-Katalog oder bei der Kosmetik [K44 Behebung].
     *
     * <p>Mehr zu zaehlen aendert kein Urteil und kostet nur Zeilen: Mit dem Deckel der
     * Bedingungsart (10000) bricht die Abfrage praktisch nie frueh ab. 0 heisst: niemand
     * verlangt es - dann wird gar nicht gezaehlt.
     */
    public static int deckel(Wirtschaftswerte werte) {
        if (werte == null) {
            return 0;
        }
        long hoechster = 0L;
        if (werte.raenge() != null) {
            for (Rangwerte.Stufe stufe : werte.raenge().leiter()) {
                hoechster = Math.max(hoechster, verlangt(stufe.bedingungen()));
            }
        }
        Muenzwerte muenzhaus = werte.muenzhaus();
        if (muenzhaus != null) {
            for (Muenzwerte.Posten posten : muenzhaus.katalog()) {
                hoechster = Math.max(hoechster, verlangt(posten.bedingungen()));
            }
            if (muenzhaus.kosmetik() != null) {
                for (Kosmetikposten posten : muenzhaus.kosmetik().posten()) {
                    hoechster = Math.max(hoechster, verlangt(posten.bedingungen()));
                }
            }
        }
        return (int) Math.min(hoechster, Bedingungsart.PARZELLE_BEBAUT.hoechsterWert());
    }

    private static long verlangt(java.util.Map<Bedingungsart, Long> bedingungen) {
        if (bedingungen == null) {
            return 0L;
        }
        Long wert = bedingungen.get(Bedingungsart.PARZELLE_BEBAUT);
        return wert == null ? 0L : Math.max(0L, wert);
    }

    /**
     * Die gemerkte Zahl je Spieler [K44 Behebung]: Die Rangwache fragt jede Minute je
     * anwesendem Spieler, und jede Frage ist je Parzelle eine Abfrage im Hauptfaden. Die
     * Zahl aendert sich nur durch Bauen - ein paar Minuten Verzug beim Aufstieg kosten
     * nichts, eine Abfrage je Minute und Spieler kostet Takt.
     *
     * <p>Gemerkt wird mit dem Deckel: Aendert sich der Deckel (Neuladen), gilt die alte
     * Zahl nicht mehr. Eine Dauer von 0 merkt nichts.
     */
    public static final class Merker {

        /** Ab so vielen Eintraegen werden die abgelaufenen beim Schreiben entfernt. */
        static final int AUFRAEUMEN_AB = 256;

        private record Stand(long wert, int deckel, java.time.Instant wann) {
        }

        private final java.time.Clock uhr;

        private final java.util.Map<UUID, Stand> staende =
                new java.util.concurrent.ConcurrentHashMap<>();

        public Merker(java.time.Clock uhr) {
            if (uhr == null) {
                throw new IllegalArgumentException("Der Merker braucht eine Uhr");
            }
            this.uhr = uhr;
        }

        /**
         * Die Zahl fuer diesen Spieler - gemerkt, solange sie juenger als {@code dauer}
         * ist und mit demselben Deckel gezaehlt wurde, sonst frisch gezaehlt. Ein Deckel
         * unter 1 zaehlt nie und gibt 0.
         */
        public long lies(UUID wer, int deckel, java.time.Duration dauer,
                         java.util.function.LongSupplier zaehle) {
            if (wer == null || dauer == null || zaehle == null) {
                throw new IllegalArgumentException("Gemerkt wird je Spieler, mit Dauer"
                        + " und Zaehlung");
            }
            if (deckel < 1) {
                return 0L;
            }
            java.time.Instant jetzt = uhr.instant();
            Stand alt = staende.get(wer);
            if (alt != null && alt.deckel() == deckel && !jetzt.isBefore(alt.wann())
                    && jetzt.isBefore(alt.wann().plus(dauer))) {
                return alt.wert();
            }
            long wert = zaehle.getAsLong();
            if (dauer.isNegative() || dauer.isZero()) {
                staende.remove(wer);
                return wert;
            }
            if (staende.size() >= AUFRAEUMEN_AB) {
                staende.values().removeIf(stand -> !jetzt.isBefore(stand.wann().plus(dauer)));
            }
            staende.put(wer, new Stand(wert, deckel, jetzt));
            return wert;
        }
    }
}
