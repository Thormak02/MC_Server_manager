package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Fragen an die Auskunft im Spielschema liegen [19.12.2026, R56, Entwurf 10.2] -
 * Tabellen {@code ki_fragen} und {@code ki_hinweis}. Schreiber ist allein das Plugin; der
 * Manager liest nur und meldet die Antwort ueber die Konsole.
 *
 * <p><b>Die tragende Regel steht in {@link #beantworte}</b>: Nur eine Zeile im Zustand
 * {@code offen} nimmt eine Antwort an, und die Antwort darauf sagt, ob es geschah. Ein
 * doppelt gesendeter Befehl, eine fremde Nummer oder eine Antwort nach dem Verfall aendern
 * damit nichts - und die Zustellung haengt an genau dieser Antwort.
 *
 * <p>Wirft {@link IllegalArgumentException} bei fehlenden Angaben und
 * {@link IllegalStateException}, wenn nicht gelesen oder geschrieben werden konnte.
 */
public interface Kifrageablage {

    /** Ob der Spieler den Hinweis vor der ersten Frage bestaetigt hat. */
    boolean hatHinweis(UUID spieler);

    /**
     * Vermerkt den bestaetigten Hinweis - ein zweites Mal aendert nichts.
     *
     * @return ob der Vermerk neu ist
     */
    boolean vermerkeHinweis(UUID spieler, Instant am);

    /**
     * Wie viele Fragen dieser Spieler im Zeitraum {@code [von, bis)} gestellt hat, deren
     * Zustand zaehlt oder noch offen ist ({@link KiZustand#zaehlt()}).
     */
    int zaehle(UUID spieler, Instant von, Instant bis);

    /**
     * Legt eine Frage im Zustand {@code offen} an.
     *
     * @return ihre Nummer
     */
    long lege(UUID spieler, String text, Instant am);

    /**
     * Traegt die Antwort ein - NUR wenn die Frage noch offen ist.
     *
     * @return die beantwortete Frage, leer bei unbekannter Nummer oder einer Frage, die
     *         nicht mehr offen ist (doppelt gesendet, verfallen)
     */
    Optional<Kifrage> beantworte(long nummer, KiNutzlast antwort, Instant am);

    /**
     * Die beantworteten, noch nicht zugestellten Fragen dieses Spielers, deren Antwort ab
     * {@code seit} eintraf - die aelteste zuerst.
     */
    List<Kifrage> unzugestellt(UUID spieler, Instant seit);

    /**
     * Vermerkt die Zustellung - nur einmal und nur bei einer beantworteten Frage.
     *
     * @return ob es geschah
     */
    boolean vermerkeZugestellt(long nummer, Instant am);

    /**
     * Setzt jede offene Frage auf {@code verfallen} - beim Start: Ihre Antwort kaeme an einen
     * Plugin-Lauf, der sie nicht mehr erwartet.
     *
     * @return wie viele es waren
     */
    int verfalleOffene();

    /**
     * Setzt jede beantwortete, nicht zugestellte Frage, deren Antwort VOR {@code grenze}
     * eintraf, auf {@code verfallen}.
     *
     * @return wie viele es waren
     */
    int verfalleUnzugestellt(Instant grenze);

    /**
     * Loescht hoechstens {@code hoechstens} Fragen, die vor {@code grenze} gestellt wurden -
     * die ganze Zeile mit Text und Antwort (6.4: 30 Tage). Der Hinweisvermerk bleibt.
     *
     * @return wie viele es waren
     */
    int raeumeAuf(Instant grenze, int hoechstens);
}
