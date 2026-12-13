package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Die Stellschrauben der einfachen Auktion [12.12.2026, H44], Abschnitt {@code auktionen}.
 *
 * <p><b>Der Leser [H44b]:</b> {@code Auktionsliste} im paper-Modul liest den Abschnitt
 * {@code auktionen:} beim Start und bei jedem Neuladen und nennt jede Aenderung; die Pfade
 * stehen dort, beim Leser. Fehlt der Abschnitt, gilt {@link #VORGABE}.
 *
 * <p>Die Marktgebuehr auf den Erloes steht NICHT hier: Sie ist die des Spielerhandels
 * ({@link Handelswerte#gebuehrProzent()}, {@code spielerhandel.marktgebuehr-prozent}) - eine
 * Regel an einer Stelle.
 *
 * @param an                  ob neue Auktionen eingestellt und geboten werden darf.
 *                            Abgerechnet wird auch bei "aus" - sonst laege Geld fest
 * @param einstellgebuehr     was das Einstellen kostet (Senke), 0 = nichts
 * @param mindestStartgebot   das kleinste erlaubte Startgebot
 * @param laufzeitenStunden   die waehlbaren Laufzeiten, aufsteigend, ohne Doppel
 * @param schrittProzent      der Mindestschritt in Prozent des Hoechstgebots (aufgerundet)
 * @param schrittMark         der Mindestschritt in Mark - es gilt der groessere
 * @param hoechstensJeSpieler wie viele laufende Auktionen ein Spieler haben darf
 * @param sofortkauf          ob ein Sofortkaufpreis gesetzt werden darf
 * @param verboten            Arten, die nicht eingestellt werden duerfen (klein geschrieben)
 */
public record Auktionswerte(boolean an, long einstellgebuehr, long mindestStartgebot,
                            List<Integer> laufzeitenStunden, int schrittProzent,
                            long schrittMark, int hoechstensJeSpieler, boolean sofortkauf,
                            Set<String> verboten) {

    /** Hoechster Geldbetrag einer Stellschraube - wie bei den Reisekosten. */
    public static final long HOECHSTER_BETRAG = 1_000_000_000L;
    /** Eine Woche ist die laengste Laufzeit; darueber liegt Ware zu lange fest. */
    public static final int LAENGSTE_LAUFZEIT = 168;
    public static final int HOECHSTER_SCHRITT_PROZENT = 100;
    public static final int HOECHSTENS_AUKTIONEN = 100;
    public static final int HOECHSTENS_LAUFZEITEN = 9;

    public static final Auktionswerte VORGABE = new Auktionswerte(true, 10L, 1L,
            List.of(12, 24, 48, 72), 5, 1L, 5, true, Set.of());

    public Auktionswerte {
        if (laufzeitenStunden == null || laufzeitenStunden.isEmpty()
                || laufzeitenStunden.size() > HOECHSTENS_LAUFZEITEN) {
            throw new IllegalArgumentException("Eine Auktion braucht 1 bis "
                    + HOECHSTENS_LAUFZEITEN + " waehlbare Laufzeiten");
        }
        TreeSet<Integer> sortiert = new TreeSet<>();
        for (Integer h : laufzeitenStunden) {
            if (h == null || h < 1 || h > LAENGSTE_LAUFZEIT) {
                throw new IllegalArgumentException("Eine Laufzeit liegt zwischen 1 und "
                        + LAENGSTE_LAUFZEIT + " Stunden, nicht " + h);
            }
            sortiert.add(h);
        }
        laufzeitenStunden = List.copyOf(sortiert);
        if (!brauchbarerBetrag(einstellgebuehr) || mindestStartgebot < 1L
                || mindestStartgebot > HOECHSTER_BETRAG || schrittMark < 1L
                || schrittMark > HOECHSTER_BETRAG) {
            throw new IllegalArgumentException("Einstellgebuehr 0 bis, Startgebot und"
                    + " Mindestschritt 1 bis " + HOECHSTER_BETRAG + " Mark");
        }
        if (schrittProzent < 0 || schrittProzent > HOECHSTER_SCHRITT_PROZENT) {
            throw new IllegalArgumentException("Der Mindestschritt liegt zwischen 0 und "
                    + HOECHSTER_SCHRITT_PROZENT + " Prozent, nicht " + schrittProzent);
        }
        if (hoechstensJeSpieler < 1 || hoechstensJeSpieler > HOECHSTENS_AUKTIONEN) {
            throw new IllegalArgumentException("Ein Spieler darf 1 bis "
                    + HOECHSTENS_AUKTIONEN + " Auktionen haben, nicht " + hoechstensJeSpieler);
        }
        TreeSet<String> klein = new TreeSet<>();
        for (String art : verboten == null ? Set.<String>of() : verboten) {
            if (art != null && !art.isBlank()) {
                klein.add(art.trim().toLowerCase(Locale.ROOT));
            }
        }
        verboten = Set.copyOf(klein);
    }

    /** Ob ein Betrag als Gebuehr taugt - 0 bis {@link #HOECHSTER_BETRAG}. */
    public static boolean brauchbarerBetrag(long betrag) {
        return betrag >= 0L && betrag <= HOECHSTER_BETRAG;
    }

    /** Ob diese Art eingestellt werden darf. */
    public boolean erlaubt(String art) {
        return art != null && !verboten.contains(art.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * Das kleinste naechste Gebot: ohne Gebot das Startgebot, sonst das Hoechstgebot plus
     * dem groesseren der beiden Mindestschritte (der Prozentschritt AUFGERUNDET).
     */
    public long naechstesGebot(Auktion a) {
        return naechstesGebot(a.bieter() != null, a.gebot(), a.startgebot());
    }

    /** Dasselbe fuer einen Listenkopf [H44b] - EINE Rechnung fuer beide. */
    public long naechstesGebot(Auktionskopf k) {
        return naechstesGebot(k.bieter() != null, k.gebot(), k.startgebot());
    }

    private long naechstesGebot(boolean hatGebot, long gebot, long startgebot) {
        if (!hatGebot) {
            return startgebot;
        }
        long prozent = Math.ceilDiv(Math.multiplyExact(gebot, (long) schrittProzent), 100L);
        return Math.addExact(gebot, Math.max(schrittMark, prozent));
    }

    /** Eine Zeile fuer den Startbericht. */
    public String rechenprobe() {
        List<String> teile = new ArrayList<>();
        teile.add(an ? "an" : "aus");
        teile.add("Einstellgebuehr " + einstellgebuehr);
        teile.add("Startgebot ab " + mindestStartgebot);
        teile.add("Laufzeiten " + laufzeitenStunden + " h");
        teile.add("Mindestschritt " + schrittProzent + " % / " + schrittMark + " Mark");
        teile.add("hoechstens " + hoechstensJeSpieler + " je Spieler");
        teile.add("Sofortkauf " + (sofortkauf ? "an" : "aus"));
        teile.add(verboten.size() + " verbotene Arten");
        return String.join(", ", teile);
    }
}
