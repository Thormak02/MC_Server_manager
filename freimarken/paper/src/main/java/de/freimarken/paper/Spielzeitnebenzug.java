package de.freimarken.paper;

import de.freimarken.kern.Spielzeitablage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * Der Zwischenstand der Spielzeit auf EINEM eigenen Faden [13.12.2026, H49] - der
 * {@link Spielzeitbuch.Nebenzug} des Plugins.
 *
 * <p>Ein Faden und keine Warteschlange: Hoechstens EIN Zug ist unterwegs. Das Merkmal setzt
 * der Hauptfaden VOR dem Abschicken und der Faden nimmt es am Ende jedes Zuges weg; ein
 * zweiter Zug wird gar nicht erst angenommen, statt hinter dem ersten zu warten - der
 * Stapel bleibt dann im Hauptfaden und in seiner Sicherung.
 *
 * <p>Geschrieben wird ueber die Ablage, die der Faden bekommt - im Plugin
 * {@code MariaSpielzeit.nebenfaden} auf der eigenen Spielzeitverbindung. Es wird nie
 * wiederholt: Fortschreiben ist additiv, ein zweiter Versuch mit derselben Liste zaehlte
 * doppelt. Ein Fehlschlag steht in seiner eigenen Verlustzeile.
 *
 * <p>Ausser die Verbindung kam gar nicht erst zustande [H49-Behebung]
 * ({@link Spielzeitablage.OhneVerbindung}): Dann ist beweisbar nichts geschrieben, und die
 * Liste geht in die {@link #rueckgabe}. Der Hauptfaden holt sie beim naechsten Schlag ab
 * ({@link #zurueck}), legt sie auf seinen Stapel und in die Sicherung - sie geht mit dem
 * naechsten Schreibzug mit, statt bei jedem Zwischenstand einer toten Datenbank verloren
 * zu sein. Bis zum Abholen steht sie nur im Arbeitsspeicher; ein Absturz dazwischen kostet
 * sie, wie er sie auch unterwegs gekostet haette. Ist die Rueckgabe schon geschlossen (das Abschalten hat zum letzten Mal
 * abgeholt), bleibt es bei der Verlustzeile: Niemand holte sie mehr ab.
 *
 * <p>Das Abschalten wartet BEGRENZT ({@link #beende}): Ein Zug, der an einer toten Datenbank
 * haengt, darf das Herunterfahren nicht aufhalten.
 */
final class Spielzeitnebenzug implements Spielzeitbuch.Nebenzug {

    /** Wie lange das Abschalten hoechstens auf den letzten Zug wartet. */
    static final Duration FRIST_BEIM_ABSCHALTEN = Duration.ofSeconds(10);

    private final Spielzeitablage ablage;
    private final Logger protokoll;
    private final ExecutorService faden;
    private final AtomicBoolean unterwegs = new AtomicBoolean();
    private volatile boolean beendet;

    /**
     * Was ein Zug ohne Verbindung zurueckgab [H49-Behebung] - unter {@link #riegel}. Der
     * Faden legt hinein, BEVOR er {@link #unterwegs} loescht: Wer "nicht unterwegs" liest
     * und danach abholt, findet die Liste.
     */
    private final List<Spielzeitablage.Zuschlag> rueckgabe = new ArrayList<>();

    /** Nach dem letzten Abholen nimmt die Rueckgabe nichts mehr an - unter {@link #riegel}. */
    private boolean rueckgabeZu;

    private final Object riegel = new Object();

    Spielzeitnebenzug(Spielzeitablage ablage, Logger protokoll) {
        this(ablage, protokoll, Executors.newSingleThreadExecutor(lauf -> {
            Thread neu = new Thread(lauf, "Freimarken-Spielzeit-Zwischenstand");
            neu.setDaemon(true);
            return neu;
        }));
    }

    /** Fuer Proben: mit einem gegebenen Faden. */
    Spielzeitnebenzug(Spielzeitablage ablage, Logger protokoll, ExecutorService faden) {
        if (ablage == null || protokoll == null || faden == null) {
            throw new IllegalArgumentException("Ein Nebenzug braucht Ablage, Protokoll und"
                    + " Faden");
        }
        this.ablage = ablage;
        this.protokoll = protokoll;
        this.faden = faden;
    }

    @Override
    public boolean unterwegs() {
        return unterwegs.get();
    }

    @Override
    public boolean bereit() {
        return !beendet && !unterwegs.get();
    }

    @Override
    public boolean schicke(List<Spielzeitablage.Zuschlag> stapel) {
        if (stapel == null || stapel.isEmpty() || beendet
                || !unterwegs.compareAndSet(false, true)) {
            return false;
        }
        List<Spielzeitablage.Zuschlag> fest = List.copyOf(stapel);
        try {
            faden.execute(() -> fahre(fest));
        } catch (RejectedExecutionException abgewiesen) {
            // Nicht angenommen, also NICHT unterwegs - der Aufrufer legt die Liste zurueck.
            unterwegs.set(false);
            return false;
        }
        return true;
    }

    @Override
    public List<Spielzeitablage.Zuschlag> zurueck(boolean zuletzt) {
        synchronized (riegel) {
            List<Spielzeitablage.Zuschlag> da = List.copyOf(rueckgabe);
            rueckgabe.clear();
            if (zuletzt) {
                rueckgabeZu = true;
            }
            return da;
        }
    }

    /**
     * Der Zug selbst - auf dem Faden. Einmal, nie wiederholt; nur ein Zug ohne Verbindung
     * gibt seine Liste zurueck.
     */
    private void fahre(List<Spielzeitablage.Zuschlag> stapel) {
        try {
            ablage.schreibeFort(stapel);
        } catch (Spielzeitablage.OhneVerbindung keine) {
            // Im finally darunter faellt unterwegs erst NACH dem Zuruecklegen.
            boolean zurueckgelegt;
            synchronized (riegel) {
                zurueckgelegt = !rueckgabeZu;
                if (zurueckgelegt) {
                    rueckgabe.addAll(stapel);
                }
            }
            if (zurueckgelegt) {
                meldeZurueck(stapel, keine.getMessage());
            } else {
                melde(stapel, "keine Verbindung, und das Abschalten hat schon zum letzten Mal"
                        + " abgeholt - " + keine.getMessage());
            }
        } catch (Throwable fehler) {
            // Throwable und nicht nur RuntimeException: Auch ein Error kostet die Fracht, und
            // dann soll die Verlustzeile dastehen und nicht nur ein Stapelabzug des Fadens.
            melde(stapel, fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
        } finally {
            unterwegs.set(false);
        }
    }

    /**
     * Nimmt keinen Zug mehr an und wartet hoechstens {@code frist} auf den unterwegs.
     *
     * @return ob kein Zug mehr unterwegs ist. {@code false}: Der Zug haengt noch - das
     *         Spielzeitbuch schreibt dann nicht daneben, sondern laesst den Stapel in seiner
     *         Sicherung
     */
    boolean beende(Duration frist) {
        beendet = true;
        faden.shutdown();
        try {
            if (faden.awaitTermination(frist.toMillis(), TimeUnit.MILLISECONDS)) {
                return true;
            }
        } catch (InterruptedException unterbrochen) {
            Thread.currentThread().interrupt();
        }
        faden.shutdownNow();
        protokoll.severe("Spielzeit: Der Zwischenstand ist nach " + frist.toSeconds()
                + " s noch nicht angekommen - der Faden wird abgebrochen. Kommt er nicht"
                + " mehr an, sind seine Sekunden verloren (hoechstens ein Abstand von"
                + " zeit.zwischenstand-minuten je Spieler); wiederholt wird nicht.");
        return !unterwegs.get();
    }

    /** Die Zeile eines Zugs ohne Verbindung - KEIN Verlust, darum kein "verloren". */
    private void meldeZurueck(List<Spielzeitablage.Zuschlag> stapel, String grund) {
        long sekunden = 0L;
        Set<UUID> wer = new LinkedHashSet<>();
        for (Spielzeitablage.Zuschlag zuschlag : stapel) {
            sekunden += zuschlag.sekunden();
            wer.add(zuschlag.spieler());
        }
        protokoll.warning("Spielzeit-Zwischenstand ohne Verbindung zur Datenbank: " + sekunden
                + " Sekunden von " + wer.size() + " Spieler(n) gehen beim naechsten Schlag"
                + " zurueck auf den Stapel und mit dem naechsten Schreibzug mit. Nichts"
                + " geschrieben, also nichts doppelt. Grund: " + grund);
    }

    /** Die Verlustzeile des Zwischenstands - wie die des Takts, mit eigenem Anfang. */
    private void melde(List<Spielzeitablage.Zuschlag> stapel, String grund) {
        long sekunden = 0L;
        Set<UUID> wer = new LinkedHashSet<>();
        for (Spielzeitablage.Zuschlag zuschlag : stapel) {
            sekunden += zuschlag.sekunden();
            wer.add(zuschlag.spieler());
        }
        protokoll.severe("Spielzeit-Zwischenstand nicht geschrieben: " + sekunden
                + " Sekunden von " + wer.size() + " Spieler(n) sind verloren. Es wird NICHT"
                + " erneut geschrieben - Fortschreiben ist additiv, ein zweiter Versuch mit"
                + " derselben Liste zaehlte doppelt. Grund: " + grund);
    }
}
