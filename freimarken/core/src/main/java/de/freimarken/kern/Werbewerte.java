package de.freimarken.kern;

/**
 * Die Zahlen der Marktwerbung [07.12.2026, C4] aus {@code werbung:} der config.yml. Teil der
 * {@link Wirtschaftswerte} - {@code /freimarken neuladen} uebernimmt sie, und eine Aenderung
 * gilt fuer die NAECHSTE Bestellung; was gebucht ist, laeuft zu seinem Preis weiter.
 *
 * @param an              ob es Werbung gibt
 * @param marktJeTag      Hervorhebung in /markt je Tag
 * @param marktTage       hoechstens so viele Tage im Voraus (ab jetzt gerechnet)
 * @param marktZeilen     so viele Haendler-Tipps zeigt /markt; bei mehr wechselnd
 * @param aushangJeWoche  eine Aushangzeile je Woche
 * @param aushangWochen   hoechstens so viele Wochen im Voraus
 * @param aushangZeilen   Plaetze am Aushang - voll heisst: warten
 * @param textlaenge      hoechstens so viele Zeichen je Aushangzeile
 * @param aushangJeSpieler hoechstens so viele laufende Aushangzeilen je Spieler fuer eine
 *                        NEUE Buchung (0 = kein Deckel); Verlaengern zaehlt nicht
 */
public record Werbewerte(boolean an, long marktJeTag, int marktTage, int marktZeilen,
                         long aushangJeWoche, int aushangWochen, int aushangZeilen,
                         int textlaenge, int aushangJeSpieler) {

    public static final String PFAD_AN = "werbung.an";
    public static final String PFAD_MARKT_JE_TAG = "werbung.markt.je-tag";
    public static final String PFAD_MARKT_TAGE = "werbung.markt.hoechstens-tage";
    public static final String PFAD_MARKT_ZEILEN = "werbung.markt.zeilen";
    public static final String PFAD_AUSHANG_JE_WOCHE = "werbung.aushang.je-woche";
    public static final String PFAD_AUSHANG_WOCHEN = "werbung.aushang.hoechstens-wochen";
    public static final String PFAD_AUSHANG_ZEILEN = "werbung.aushang.zeilen";
    public static final String PFAD_TEXTLAENGE = "werbung.aushang.textlaenge";
    public static final String PFAD_AUSHANG_JE_SPIELER = "werbung.aushang.je-spieler";

    /** Hoechster Preis je Tag bzw. Woche. */
    public static final long HOECHSTER_BETRAG = 10_000_000L;
    /** Hoechste Tage, Wochen und Zeilen. */
    public static final int HOECHSTE_ZAHL = 365;
    /** Hoechste Textlaenge - die Spalte haelt 512 Zeichen, die Tafel weit weniger. */
    public static final int HOECHSTE_TEXTLAENGE = 120;

    /** Die Vorgabe - so steht es in der ausgelieferten config.yml. */
    public static final Werbewerte VORGABE = new Werbewerte(true, 1_000L, 30, 5, 2_500L, 4, 8,
            40, 2);
}
