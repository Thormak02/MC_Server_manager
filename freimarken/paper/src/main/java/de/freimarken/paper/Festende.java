package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/**
 * Das Stadtende sagt ein angesagtes Fest allen ab [10.12.2026, E26, Nutzer]. Aufgeben, Raeumung
 * und Verfall sagen die geplanten Feste IM Zug des Endes ab ({@code Festbuch.beendeStadt}) -
 * dort wird nie gesendet, denn der Zug kann noch zurueckgehen. Darum zwei Schritte:
 *
 * <ol>
 *   <li>{@link #merke} im Zug: nur lesend fragen, ob DIESES Fest angesagt wurde (die
 *       {@link Festdrossel}), und merken; beim ersten Eintrag EIN Nachlauf einen Tick spaeter.
 *   <li>{@link #nachlese} nach dem Zug: jedes gemerkte Fest frisch lesen - abgesagt und
 *       angesagt gemerkt: die Absage an alle; noch geplant (Zug zurueckgerollt): still.
 * </ol>
 *
 * <p>Im SPEICHER, ohne Bukkit: Ein Neustart zwischen Zug und Tick verliert den Merker - still,
 * wie jede Absage nach einem Neustart [E25]. Laufende Feste enden beim Stadtende still (sie
 * werden nicht abgesagt).
 */
final class Festende {

    /** Ein im Zug abgesagtes Fest (vor der Absage) und ob es DAMALS angesagt war. */
    record Gemerkt(Festablage.Fest fest, boolean angesagt) {
    }

    private final Festdrossel drossel;
    private final Consumer<Runnable> planer;
    private final LongFunction<Optional<Festablage.Fest>> lies;
    private final Consumer<Festablage.Fest> sende;
    private final Consumer<String> protokoll;
    /** Fluechtig; die Nachlese leert ihn zuerst - er waechst nie ueber ein Ende hinaus. */
    private final List<Gemerkt> gemerkt = new ArrayList<>();

    /**
     * @param planer    fuehrt eine Aufgabe einen Tick spaeter aus (im Plugin runTask)
     * @param lies      liest ein Fest frisch aus der Ablage
     * @param sende     die Absage-Ansage an alle (Festansage.absage ueber die Sendestelle)
     * @param protokoll eine Zeile je Stoerung, mit Typnamen
     */
    Festende(Festdrossel drossel, Consumer<Runnable> planer,
             LongFunction<Optional<Festablage.Fest>> lies, Consumer<Festablage.Fest> sende,
             Consumer<String> protokoll) {
        if (drossel == null || planer == null || lies == null || sende == null
                || protokoll == null) {
            throw new IllegalArgumentException("Das Festende braucht Drossel, Planer, Leser,"
                    + " Sendestelle und Protokoll");
        }
        this.drossel = drossel;
        this.planer = planer;
        this.lies = lies;
        this.sende = sende;
        this.protokoll = protokoll;
    }

    /**
     * IM Zug des Stadtendes (Festbuch.gibBeimStadtende): nur merken. Der Nachlauf wird beim
     * ERSTEN Eintrag geplant - wirft die Ablage beim naechsten Fest, liest er trotzdem nach
     * (und findet es geplant). Wirft das Planen, bleibt nichts liegen.
     */
    void merke(Festablage.Fest fest) {
        boolean erster;
        synchronized (this) {
            erster = gemerkt.isEmpty();
            gemerkt.add(new Gemerkt(fest, drossel.angesagt(fest.id())));
        }
        if (!erster) {
            return;
        }
        try {
            planer.accept(this::nachlese);
        } catch (RuntimeException fehler) {
            synchronized (this) {
                gemerkt.clear();
            }
            protokoll.accept("Stadtende: die Absage-Ansage des Stadtfests " + fest.id()
                    + " liess sich nicht planen (" + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ") - still.");
        }
    }

    /**
     * Einen Tick nach dem Zug: jedes gemerkte Fest frisch lesen. Nur ein wirklich ABGESAGTES,
     * das beim Merken angesagt war, hoeren alle; {@code drossel.absage} raeumt nur auf - ihr
     * Rueckgabewert entscheidet nicht (der Erinnerungslauf kann es schon vergessen haben).
     */
    void nachlese() {
        List<Gemerkt> liste;
        synchronized (this) {
            liste = List.copyOf(gemerkt);
            gemerkt.clear();
        }
        for (Gemerkt g : liste) {
            try {
                Optional<Festablage.Fest> jetzt = lies.apply(g.fest().id());
                if (jetzt.isEmpty() || !Festablage.ABGESAGT.equals(jetzt.get().zustand())) {
                    continue;
                }
                drossel.absage(g.fest());
                if (g.angesagt()) {
                    sende.accept(g.fest());
                }
            } catch (RuntimeException fehler) {
                protokoll.accept("Stadtende: die Absage-Ansage des Stadtfests " + g.fest().id()
                        + " fiel aus (" + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ") - nichts gesendet.");
            }
        }
    }

    /** Wie viele Feste gerade gemerkt sind - fuer die Probe (kein Wachsen). */
    synchronized int gemerkt() {
        return gemerkt.size();
    }
}
