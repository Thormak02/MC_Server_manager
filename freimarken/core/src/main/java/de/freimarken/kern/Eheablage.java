package de.freimarken.kern;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Ehen liegen [11.12.2026, B39] - je Ehe ZWEI Zeilen, eine je Partner.
 *
 * <p><b>Hoechstens eine Ehe je Spieler</b> haelt die Ablage selbst: {@link #schliesse} legt
 * beide Zeilen an oder keine, und eine Zeile je Spieler ist ihr Schluessel. Zwei Trauungen,
 * die sich um denselben Spieler streiten, schliessen so hoechstens eine Ehe - auch ueber
 * zwei Faeden hinweg.
 *
 * <p>Gefuehrt wird nur die KENNUNG (UUID); ein Namenswechsel aendert an einer Ehe nichts.
 * Der gemeinsame Heimatpunkt [Block 2] steht in beiden Zeilen und geht mit {@link #loese}.
 */
public interface Eheablage {

    /**
     * Eine Ehe aus der Sicht von {@code spieler}.
     *
     * @param scheidungVon wer die Scheidung eingereicht hat, {@code null} ohne Antrag
     * @param scheidungAb  ab wann sie vollzogen werden darf, {@code null} ohne Antrag
     */
    record Ehe(UUID spieler, UUID partner, Instant seit, UUID scheidungVon,
               Instant scheidungAb) {
        public Ehe {
            if (spieler == null || partner == null || seit == null) {
                throw new IllegalArgumentException("Eine Ehe braucht beide Partner und ihr"
                        + " Datum");
            }
            if (spieler.equals(partner)) {
                throw new IllegalArgumentException("Niemand heiratet sich selbst");
            }
            if ((scheidungVon == null) != (scheidungAb == null)) {
                throw new IllegalArgumentException("Ein Scheidungsantrag braucht Antragsteller"
                        + " UND Zeit");
            }
        }
    }

    /**
     * Der Scheidungsvermerk [B39-Behebung]: Wer geschieden wurde, ohne es selbst zu tun, hoert
     * es - auch wenn er gerade abwesend war. Eine Chatzeile an einen Abwesenden ginge an
     * niemanden; der Vermerk ist der Zustand, den die Wache beim Beitritt ausliefert.
     *
     * @param spieler wer es erfahren soll
     * @param von     wer die Scheidung vollzogen hat
     * @param am      wann
     */
    record Vermerk(UUID spieler, UUID von, Instant am) {
        public Vermerk {
            if (spieler == null || von == null || am == null) {
                throw new IllegalArgumentException("Ein Vermerk braucht Empfaenger, Absender"
                        + " und Zeit");
            }
        }
    }

    /** Der gemeinsame Heimatpunkt [Block 2]: wer ihn gesetzt hat und wo. */
    record Heim(UUID setzer, String welt, double x, double y, double z, float yaw,
                float pitch, Instant gesetzt) {
        public Heim {
            if (setzer == null || welt == null || welt.isBlank() || gesetzt == null) {
                throw new IllegalArgumentException("Ein Heim braucht Setzer, Welt und Zeit");
            }
        }
    }

    /** Die Ehe dieses Spielers, falls er verheiratet ist. */
    Optional<Ehe> ehe(UUID spieler);

    /**
     * Schliesst die Ehe - beide Zeilen oder keine.
     *
     * @return {@code false}, wenn einer der beiden schon verheiratet ist (nichts geschrieben)
     */
    boolean schliesse(UUID a, UUID b, Instant seit);

    /**
     * Setzt oder loescht den Scheidungsantrag in BEIDEN Zeilen.
     *
     * @param von {@code null} nimmt den Antrag zurueck (dann auch {@code ab} null)
     * @return {@code false}, wenn der Spieler nicht verheiratet ist
     */
    boolean setzeScheidung(UUID spieler, UUID von, Instant ab);

    /**
     * Loest die Ehe dieses Spielers - beide Zeilen, samt gemeinsamem Heimatpunkt - und legt
     * dem PARTNER im selben Zug einen {@link Vermerk} ab (ein alter wird ersetzt). Der Vermerk
     * haelt keine neue Ehe auf.
     *
     * @param am wann - fuer den Vermerk
     * @return {@code false}, wenn er nicht verheiratet war (dann auch kein Vermerk)
     */
    boolean loese(UUID spieler, Instant am);

    /** Der ungelesene Scheidungsvermerk dieses Spielers, falls einer wartet. */
    Optional<Vermerk> vermerk(UUID spieler);

    /**
     * Nimmt den Scheidungsvermerk weg - NACH dem Ausliefern.
     *
     * @return {@code false}, wenn keiner da war
     */
    boolean quittiere(UUID spieler);

    /** Der gemeinsame Heimatpunkt der Ehe dieses Spielers, falls gesetzt. */
    Optional<Heim> heim(UUID spieler);

    /**
     * Setzt den gemeinsamen Heimatpunkt in BEIDEN Zeilen; ein alter wird ersetzt.
     *
     * @return {@code false}, wenn der Spieler nicht verheiratet ist
     */
    boolean setzeHeim(UUID spieler, Heim heim);
}
