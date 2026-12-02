package de.freimarken.paper;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gutschein;
import de.freimarken.kern.Gutscheincode;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code /gutschein <code>} - die REGEL dahinter (Plan 12b.7, Vertrag 9).
 *
 * <p><b>Ohne Text, ohne Bukkit, ohne Protokoll</b>, wie {@link Freischaltung}: Den Text
 * baut {@link GutscheinBefehle} aus dem {@link Ausgang}.
 *
 * <p><b>Die Reihenfolge ist die Zusage: ERST beanspruchen, DANN das Gold.</b> Das
 * Beanspruchen ist der atomare Griff der Ablage - nur EIN Aufruf bekommt {@code true}.
 * Wer zuerst bucht und dann beansprucht, schreibt zwei Spielern mit demselben Code beiden
 * Gold gut. Wirft die Gutschrift NACH dem Griff, ist der Gutschein eingeloest und das Gold
 * fehlt - das meldet {@link Ausgang#OHNE_GOLD}, und der Betreiber bucht von Hand nach.
 * Das gilt auch fuer einen {@code LinkageError} (etwa eine Klasse, die nach einem
 * Austausch der Jar nicht mehr zu laden ist): Fiele er hier heraus, laese der Spieler
 * "nichts eingeloest, versuch es noch einmal", und der zweite Versuch "schon
 * eingeloest" - ohne eine Zeile fuer das Nachbuchen.
 *
 * <p><b>Der Code verlaesst diese Methode nie</b>: Er wird gehasht, und weiter geht nur
 * der Hash. Das Ergebnis traegt ihn nicht.
 */
final class Gutscheinregel {

    /** Was aus dem Versuch geworden ist - je Lage einer. */
    enum Ausgang {

        /** Eingeloest und gutgeschrieben. */
        EINGELOEST,

        /**
         * Keine sechzehn Zeichen aus dem Alphabet, oder nicht in Vierergruppen, wie die
         * Schwaerzung im Protokoll sie erkennt - nichts gefragt.
         */
        UNGUELTIG,

        /** Diesen Gutschein gibt es nicht. */
        UNBEKANNT,

        /** Es gibt ihn, aber er ist schon eingeloest - von wem, sagt die Antwort nicht. */
        SCHON_EINGELOEST,

        /**
         * Eingeloest, aber die Gutschrift hat geworfen - KORREKTUR VON HAND.
         *
         * <p>Kein Rueckweg, der das Einloesen zuruecknimmt: Ein zweiter Schreibzug, der
         * selbst scheitern kann, und dazwischen koennte ein anderer den Code noch einmal
         * einloesen.
         */
        OHNE_GOLD
    }

    /**
     * Der Ausgang samt dem, was Antwort und Protokoll nennen.
     *
     * @param goldmark   der Betrag des Gutscheins; 0, wenn es keinen gibt
     * @param bestellung aus welcher Bestellung er stammt - fuer das Protokoll, damit der
     *                   Betreiber ohne den Code nachsehen kann; leer, wenn es keinen gibt
     * @param stoerung   nur bei {@link Ausgang#OHNE_GOLD} - eine {@code RuntimeException}
     *                   oder ein {@code LinkageError}
     */
    record Ergebnis(Ausgang ausgang, long goldmark, String bestellung,
                    Throwable stoerung) {

        static Ergebnis von(Ausgang ausgang) {
            return new Ergebnis(ausgang, 0L, "", null);
        }
    }

    private Gutscheinregel() {
    }

    /**
     * Loest ein - oder sagt, warum nicht.
     *
     * <p>Wirft weiter, wenn die Ablage beim Lesen oder Beanspruchen schweigt: Dann ist
     * nichts eingeloest, und der Spieler kann es noch einmal versuchen.
     */
    static Ergebnis loeseEin(Freischaltablage ablage, Goldkasse kasse, UUID spieler,
                             String eingabe, Instant jetzt) {
        if (ablage == null || kasse == null || spieler == null || jetzt == null) {
            throw new IllegalArgumentException("Ohne Ablage, Goldkasse, Spieler und"
                    + " Zeitpunkt gibt es kein Einloesen");
        }
        if (Gutscheincode.normalisiere(eingabe).isEmpty()) {
            return Ergebnis.von(Ausgang.UNGUELTIG);
        }
        String hash = Gutscheincode.hash(eingabe);
        // ERST LESEN, DANN GREIFEN: Der Betrag eines Gutscheins aendert sich nach dem
        // Anlegen nie, also darf er vor dem Griff gelesen werden. Andersherum stuende
        // nach einem Lesefehler NACH dem Griff ein eingeloester Gutschein ohne Gold da,
        // und der Spieler laese "versuch es noch einmal" - und dann "schon
        // eingeloest". Entschieden wird trotzdem NUR am Griff, auch fuer einen
        // Gutschein, den das Lesen schon eingeloest zeigt: Eine zweite Frage nach
        // eingeloest() davor waere ein Riegel fuer denselben Fall, und der Griff
        // dahinter liesse sich mit keiner Probe mehr erreichen.
        Optional<Gutschein> gelesen = ablage.gutschein(hash);
        if (gelesen.isEmpty()) {
            return Ergebnis.von(Ausgang.UNBEKANNT);
        }
        Gutschein gutschein = gelesen.get();
        if (!ablage.beanspruche(hash, spieler, jetzt)) {
            return Ergebnis.von(Ausgang.SCHON_EINGELOEST);
        }
        try {
            kasse.gutschreiben(spieler, gutschein.goldmark(),
                    Buchungsgrund.GUTSCHEIN_EINGELOEST);
        } catch (RuntimeException | LinkageError stoerung) {
            // NACH dem Griff ist der Gutschein verbraucht - jeder Wurf hier ist OHNE_GOLD,
            // auch ein LinkageError. Kein VirtualMachineError: In dem antwortet nichts.
            return new Ergebnis(Ausgang.OHNE_GOLD, gutschein.goldmark(),
                    gutschein.bestellung(), stoerung);
        }
        return new Ergebnis(Ausgang.EINGELOEST, gutschein.goldmark(),
                gutschein.bestellung(), null);
    }
}
