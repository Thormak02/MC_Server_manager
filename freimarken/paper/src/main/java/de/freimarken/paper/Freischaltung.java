package de.freimarken.paper;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Freischaltbeleg;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gutscheincode;
import java.time.Instant;
import java.util.UUID;

/**
 * {@code /freimarken freischaltung gold|gutschein ...} - die REGEL dahinter (Plan 12b.7,
 * Vertrag 9).
 *
 * <p><b>Wer das sendet:</b> der Manager, nach der vom Super-Admin bestaetigten Zahlung,
 * ueber die Konsole. Ein Spieler kommt hier nie an - das Recht steht auf {@code op}, und
 * der Zweig nimmt ausserdem nur die Konsole an ({@link BundBefehle}).
 *
 * <p><b>Ohne Text, ohne Bukkit, ohne Protokoll</b>, wie {@link Betreibergeld}: So laeuft
 * jede Lage in einer Probe ohne Server. Den Text baut {@link FreimarkenPlugin} aus dem
 * {@link Ausgang}.
 *
 * <p><b>Die Reihenfolge ist die Zusage: ERST der Beleg, DANN das Gold.</b> Der Manager
 * wiederholt einen Befehl, dessen Antwort er nicht gesehen hat; der Beleg je Bestellung
 * faengt die Wiederholung ab. Wirft die Gutschrift NACH dem Beleg, steht ein Beleg ohne
 * Gold da - das meldet {@link Ausgang#BELEG_OHNE_GOLD}, und der Betreiber bucht von Hand
 * nach. Andersherum (erst Gold, dann Beleg) hiesse ein Wurf beim Belegen doppeltes Gold
 * beim naechsten Versuch, und das ist der teurere Fehler.
 */
final class Freischaltung {

    /**
     * Was aus dem Versuch geworden ist - je Lage einer.
     *
     * <p>Der NAME ist Teil der Antwortzeile an den Manager ("Freischaltung
     * FM-...: FREIGESCHALTET"). Den Ausgang liest der Manager trotzdem aus der Tabelle
     * und nicht aus der Zeile; der Name hilft dem, der das Protokoll liest.
     */
    enum Ausgang {

        /** Beleg angelegt; bei Gold auch gutgeschrieben. */
        FREIGESCHALTET,

        /** Die Bestellung hat schon einen Beleg - nichts geschrieben, nichts gebucht. */
        SCHON_FREIGESCHALTET,

        /** Keine Bestellnummer der Spielerseite - nichts geschrieben. */
        UNGUELTIGE_BESTELLUNG,

        /** Keine UUID bei Gold, kein Hash beim Gutschein - nichts geschrieben. */
        UNGUELTIGE_ANGABE,

        /**
         * Diese Kennung hat nie auf dem Server gespielt - nichts geschrieben.
         *
         * <p>{@code gutschreiben} legte sonst ein Konto fuer eine Kennung an, die nie
         * jemand benutzt: Das Gold waere bezahlt und verloren.
         */
        UNBEKANNTER_SPIELER,

        /**
         * Der Beleg steht, die Gutschrift hat geworfen - KORREKTUR VON HAND.
         *
         * <p>Kein Rueckweg, der den Beleg loescht: Ein zweiter Schreibzug, der selbst
         * scheitern kann, und danach staende die Bestellung offen da und ein zweiter
         * Befehl buchte womoeglich doppelt. Der Betreiber bucht mit
         * {@code /freimarken goldgeld} nach.
         */
        BELEG_OHNE_GOLD
    }

    /**
     * Der Ausgang samt dem, was die Antwort nennt.
     *
     * @param stoerung nur bei {@link Ausgang#BELEG_OHNE_GOLD}: warum die Gutschrift
     *                 scheiterte - fuer das Protokoll; eine {@code RuntimeException} oder
     *                 ein {@code LinkageError}
     */
    record Ergebnis(Ausgang ausgang, String bestellung, long goldmark,
                    Throwable stoerung) {

        static Ergebnis von(Ausgang ausgang, String bestellung, long goldmark) {
            return new Ergebnis(ausgang, bestellung, goldmark, null);
        }
    }

    /**
     * Ob der Server eine Kennung kennt.
     *
     * <p>Eine Naht und kein statischer Aufruf: {@code Bukkit} wirft ohne Server. Im
     * Spiel steht dahinter {@link Spielername#istBekannt}.
     */
    interface Kennungspruefung {
        boolean bekannt(UUID wer);
    }

    private Freischaltung() {
    }

    /**
     * Goldmark auf ein Konto - oder sagt, warum nicht.
     *
     * <p>{@link Goldkasse} als PARAMETERTYP ist der Riegel, aus demselben Grund wie bei
     * {@link Betreibergeld#bucheGold}: Ein Goldgrund in der Markkasse waere ein
     * Uebersetzungsfehler und keine Laufzeitfrage.
     *
     * <p>Wirft weiter, wenn die Ablage beim BELEGEN schweigt - dann ist nichts
     * geschrieben und nichts gebucht, und der Manager versucht es im naechsten Takt
     * wieder.
     */
    static Ergebnis gold(Freischaltablage ablage, Goldkasse kasse,
                         Kennungspruefung pruefung, String bestellung, String spieler,
                         long goldmark, Instant jetzt) {
        pruefeBauteile(ablage, jetzt);
        if (kasse == null || pruefung == null) {
            throw new IllegalArgumentException("Ohne Goldkasse und Kennungspruefung"
                    + " gibt es keine Freischaltung");
        }
        if (!Freischaltbeleg.istBestellnummer(bestellung)) {
            return Ergebnis.von(Ausgang.UNGUELTIGE_BESTELLUNG, bestellung, goldmark);
        }
        UUID wer = kennung(spieler);
        if (wer == null) {
            return Ergebnis.von(Ausgang.UNGUELTIGE_ANGABE, bestellung, goldmark);
        }
        if (!pruefung.bekannt(wer)) {
            return Ergebnis.von(Ausgang.UNBEKANNTER_SPIELER, bestellung, goldmark);
        }
        if (!ablage.belege(Freischaltbeleg.gold(bestellung, wer, goldmark, jetzt))) {
            return Ergebnis.von(Ausgang.SCHON_FREIGESCHALTET, bestellung, goldmark);
        }
        try {
            kasse.gutschreiben(wer, goldmark, Buchungsgrund.GOLDKAUF);
        } catch (RuntimeException | LinkageError stoerung) {
            // NACH dem Beleg ist jeder Wurf BELEG_OHNE_GOLD, auch ein LinkageError (eine
            // Klasse, die nach einem Austausch der Jar nicht mehr zu laden ist) - sonst
            // meldete der Zweig darueber "NICHTS freigeschaltet", und der Beleg stuende.
            return new Ergebnis(Ausgang.BELEG_OHNE_GOLD, bestellung, goldmark, stoerung);
        }
        return Ergebnis.von(Ausgang.FREIGESCHALTET, bestellung, goldmark);
    }

    /**
     * Ein Gutschein - Beleg und Gutscheinzeile in einem Zug, gebucht wird nichts.
     *
     * <p>Das Gold kommt erst beim Einloesen ({@link Gutscheinregel}). Der Hash kommt vom
     * Manager; den Code kennt das Plugin nie.
     */
    static Ergebnis gutschein(Freischaltablage ablage, String bestellung, String codeHash,
                              long goldmark, Instant jetzt) {
        pruefeBauteile(ablage, jetzt);
        if (!Freischaltbeleg.istBestellnummer(bestellung)) {
            return Ergebnis.von(Ausgang.UNGUELTIGE_BESTELLUNG, bestellung, goldmark);
        }
        if (!Gutscheincode.istHash(codeHash)) {
            return Ergebnis.von(Ausgang.UNGUELTIGE_ANGABE, bestellung, goldmark);
        }
        if (!ablage.belege(Freischaltbeleg.gutschein(bestellung, codeHash, goldmark,
                jetzt))) {
            return Ergebnis.von(Ausgang.SCHON_FREIGESCHALTET, bestellung, goldmark);
        }
        return Ergebnis.von(Ausgang.FREIGESCHALTET, bestellung, goldmark);
    }

    private static void pruefeBauteile(Freischaltablage ablage, Instant jetzt) {
        if (ablage == null || jetzt == null) {
            throw new IllegalArgumentException("Ohne Ablage und Zeitpunkt gibt es keine"
                    + " Freischaltung");
        }
    }

    /**
     * Die Kennung aus dem Text - nur in der vollen Form mit Strichen.
     *
     * <p>{@code UUID.fromString} nimmt auch verkuerzte Gruppen ("1-2-3-4-5") an und
     * fuellt sie mit Nullen auf. Der Vergleich mit der eigenen Textform weist das ab:
     * Eine Kennung, die nicht so ankommt, wie der Manager sie aus der Verknuepfung hat,
     * ist ein Fehler auf dem Weg und keine andere Schreibweise.
     */
    private static UUID kennung(String text) {
        if (text == null) {
            return null;
        }
        try {
            UUID wer = UUID.fromString(text);
            return wer.toString().equalsIgnoreCase(text) ? wer : null;
        } catch (IllegalArgumentException keine) {
            return null;
        }
    }
}
