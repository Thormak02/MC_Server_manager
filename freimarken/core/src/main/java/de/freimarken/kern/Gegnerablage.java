package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Was ueber Gegner in der Datenbank steht [12.12.2026, Q45] - damit nichts, was Geld
 * betrifft, am Speicher haengt: Abklingzeiten (ein Neustart verkuerzt sie nicht), laufende
 * Kaempfe (Grundlage der Lockmittel-Erstattung) und die Anteile je Sieg (Grundlage fuer
 * Rangliste und Titel in Runde 46).
 *
 * <p>Tabellen {@code gegner_abklingzeit}, {@code gegner_kampf}, {@code gegner_anteil}.
 */
public interface Gegnerablage {

    /**
     * Wie ein Kampf begann. [R49 A] UEBERNAHME: ein Vanilla-Boss wurde uebernommen;
     * UEBERFALL: ein Ueberfall (Raid) - zaehlt nie fuer Rangliste und Welttitel, nur fuer
     * seine eigene Titelleiter (titel.arten).
     */
    enum Weg { WILD, LOCKMITTEL, TRUHENWACHE, UEBERNAHME, UEBERFALL }

    /**
     * Wie ein Kampf steht. Nur OFFEN darf in einen anderen Zustand wechseln. VERFALLEN [Q45
     * G3] ist ein Sieg, bei dem der Topf verfiel (zu wenig Spielerschaden: Lava, Leere,
     * Golem) - Beute ja, aber er zaehlt nicht fuer Titel und Rangliste. SIEG_OHNE_PLATZ
     * [R49 A]: ein gueltiger Sieg ohne Platz (Takt verbraucht, Hoechstdauer ueberschritten) -
     * kein Topf, keine persoenliche Beute, keine Rangliste; Titel und Chronik zaehlen ihn.
     */
    enum Stand {
        OFFEN, SIEG, RUECKZUG, ERSTATTET, VERFALLEN, SIEG_OHNE_PLATZ;

        /** Ein gueltiger Sieg fuer Titel und Chronik [R49 A]: SIEG und SIEG_OHNE_PLATZ. */
        public boolean istSieg() {
            return this == SIEG || this == SIEG_OHNE_PLATZ;
        }
    }

    /** Ein Kampf. {@code beschwoerer} und {@code preis} nur beim Lockmittel. */
    record Kampf(UUID id, String welt, String art, Weg weg, UUID beschwoerer, long preis,
                 Instant begonnen, Stand stand) {
        public Kampf {
            if (id == null || welt == null || art == null || weg == null || begonnen == null
                    || stand == null || preis < 0L) {
                throw new IllegalArgumentException("Ein Kampf braucht Kennung, Welt, Art, Weg,"
                        + " Beginn und Stand");
            }
        }
    }

    /** Bis wann diese Art in dieser Welt nicht wild erscheint - alle Zeilen. */
    Map<String, Instant> abklingzeiten();

    /** Setzt (oder ersetzt) die Abklingzeit dieser Art in dieser Welt. */
    void setzeAbklingzeit(String welt, String art, Instant bis);

    /** Leert die Abklingzeiten einer Welt (Weltreset) - Zahl der Zeilen. */
    int leereAbklingzeiten(String welt);

    /** Legt einen Kampf an (Stand OFFEN). */
    void beginne(Kampf kampf);

    /**
     * Schliesst einen OFFENEN Kampf - bedingt: true nur, wenn genau dieser Kampf eben noch
     * OFFEN war. Das ist die Erlaubnis, Geld zu bewegen.
     */
    boolean schliesse(UUID kampf, Stand neu);

    /** Alle offenen Kaempfe (beim Start: Neustart-Erstattung). */
    List<Kampf> offene();

    /**
     * Die Kaempfe im Stand SIEG oder SIEG_OHNE_PLATZ [R49 A], die ab {@code seit} begannen,
     * nach Beginn [Y47] - die Quelle der Chronik. VERFALLEN zaehlt nicht.
     */
    List<Kampf> siegeSeit(Instant seit);

    /** Der Kampf - oder null. */
    Kampf kampf(UUID kampf);

    /** Legt einen Anteil ab (je Kampf und Spieler einmal). */
    void legeAnteil(UUID kampf, Gegnertopf.Anteil anteil);

    /** Die Anteile eines Kampfes. */
    List<Gegnertopf.Anteil> anteile(UUID kampf);

    /**
     * Wie oft dieser Spieler in diesen Welten gesiegt hat [Q45 G3]: seine Anteile an Kaempfen
     * im Stand SIEG oder SIEG_OHNE_PLATZ [R49 A] (VERFALLEN zaehlt nicht; Ueberfaelle zaehlen
     * nicht fuer die Welttitel) - Grundlage der Titelstufen.
     */
    int siege(UUID spieler, java.util.Set<String> welten);

    /**
     * Wie oft dieser Spieler Kaempfe dieser ARTEN gewann [R49 A] (gegner_kampf.art, Stand
     * SIEG oder SIEG_OHNE_PLATZ, jeder Weg) - Grundlage der Titelleitern je Art (Wither,
     * Waerter, Drache, Ueberfall).
     */
    int siegeArten(UUID spieler, java.util.Set<String> arten);

    /**
     * Ein Platz der Wochenrangliste Bezwinger [B48]: {@code siege} Kaempfe im Stand SIEG, die
     * in der Woche BEGANNEN; {@code zuletzt} der Beginn des letzten davon.
     */
    record Wochenplatz(UUID spieler, int siege, Instant zuletzt) {
    }

    /**
     * Die besten Bezwinger der Kaempfe, die in {@code [von, bis)} begannen [B48]: Siege
     * absteigend, bei Gleichstand wer seine Zahl ZUERST erreichte (fruehester letzter Sieg),
     * dann die Kennung - die Ordnung der Rennen. Nur SIEG zaehlt (ein Sieg mit Platz), nie
     * ein Ueberfall [R49 A].
     */
    List<Wochenplatz> wochenbeste(Instant von, Instant bis, int hoechstens);

    /** Ob der Wochenpreis der Bezwinger fuer diese Woche (ihr Montag) vergeben ist [B48]. */
    boolean wochenpreisVergeben(java.time.LocalDate woche);

    /**
     * Merkt den Wochenpreis der Bezwinger - true nur beim ERSTEN Mal je Woche: der Riegel,
     * im selben Zug wie Geld und Titel [B48]. Tabelle {@code gegner_wochenpreis}.
     */
    boolean merkeWochenpreis(java.time.LocalDate woche, UUID spieler, int siege, Instant jetzt);

    /** Schluessel der Abklingzeit-Map: Welt und Art. */
    static String schluessel(String welt, String art) {
        return welt + "|" + art;
    }
}
