package de.freimarken.paper;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Die Schlange aller Arbeiten am Boden der Marktstadt [F37] - Fuellen, Zurueckbauen,
 * Abschaetzen und Nachziehen, in EINER Reihe.
 *
 * <p>Warum eine Schlange: Die Spaltenschleife des {@link Wegbau} konnte bei einer grossen,
 * hoch bebauten Flaeche rund 700.000 Blockzugriffe in einem Befehl machen, und die
 * Abschaetzung dazu war ohne Bestaetigung ausloesbar. Jetzt macht ein Befehl hoechstens
 * {@link #JE_BEFEHL} Zugriffe selbst, und jeder Tick hoechstens {@link #JE_TAKT} - fuer alle
 * Arbeiten zusammen, wie viele Spieler auch gleichzeitig fragen. Ab
 * {@link #RUECKFRAGE_AB_SPALTEN} Spalten laeuft eine Abschaetzung erst auf Wunsch.
 *
 * <p>Warum EINE Reihe und nicht je Arbeit eine: Die Reihenfolge der Ablage muss die der
 * Welt bleiben. Wer auftrennt und sofort wieder zusammenlegt, hat einen Zurueckbau in der
 * Schlange; liefe das Fuellen daran vorbei, schriebe der Rest des Zurueckbaus danach Weg
 * auf das frische Bauland.
 *
 * <p>Kleine Arbeiten sind sofort fertig: Die erste Scheibe laeuft im Befehl selbst, und
 * zwei Felder kosten weit weniger als das Mass. Ohne Server pruefbar - der Takt kommt von
 * aussen ({@code FreimarkenPlugin} ruft {@link #takt} je Tick).
 *
 * <p>Nicht nebenlaeufig: Befehle und Takt laufen im Hauptfaden.
 */
final class Bodenlauf {

    /** Blockzugriffe, die ein Befehl selbst macht, bevor der Rest in den Takt geht. */
    static final long JE_BEFEHL = 100_000L;

    /** Blockzugriffe je Tick, fuer alle offenen Arbeiten zusammen. */
    static final long JE_TAKT = 50_000L;

    /**
     * Ab so vielen Fugenspalten laeuft eine Abschaetzung erst auf ausdruecklichen Wunsch
     * [F37]. Eine Spalte kostet bis zur Unterkante rund 126 Zugriffe; ab hier liegt die
     * Abschaetzung ueber {@link #JE_BEFEHL}. Zwei Felder (448 Spalten) bleiben darunter.
     */
    static final int RUECKFRAGE_AB_SPALTEN = 800;

    /**
     * Eine Arbeit in der Schlange.
     *
     * @param lauf     die Spalten
     * @param fertig   was nach der letzten Spalte geschieht (die Antwort an den Spieler)
     * @param fehler   was nach einem Wurf geschieht - die Klage steht schon im Protokoll
     * @param schreibt ob die Arbeit die Welt aendert; nur solche laufen beim Abschalten zu
     *                 Ende, eine offene Abschaetzung faellt weg
     * @param schaetztFuer bei einer Abschaetzung der Spieler, sonst {@code null}: Eine
     *                 neue Abschaetzung desselben Spielers ersetzt seine offene
     * @param was      wofuer die Klage steht, etwa "Zurueckbau 3/4 (Felder 3/4 4/4)"
     */
    record Auftrag(Wegbau.Lauf<?> lauf, Runnable fertig, Consumer<RuntimeException> fehler,
                   boolean schreibt, UUID schaetztFuer, String was) {
    }

    private final Wegbau wegbau;
    private final Logger protokoll;
    private final Deque<Auftrag> schlange = new ArrayDeque<>();
    /** Schreibende Arbeiten, die ueber den Befehl hinaus laufen - ihr Beginn steht im Protokoll. */
    private final Set<Auftrag> angekuendigt = Collections.newSetFromMap(new IdentityHashMap<>());

    Bodenlauf(Wegbau wegbau, Logger protokoll) {
        this.wegbau = wegbau;
        this.protokoll = protokoll;
    }

    /** Ob eine Abschaetzung ueber so viele Spalten erst auf Wunsch laufen darf [F37]. */
    static boolean mitRueckfrage(int spalten) {
        return spalten >= RUECKFRAGE_AB_SPALTEN;
    }

    /**
     * Stellt eine Arbeit hinten an und arbeitet sofort die erste Scheibe ab.
     *
     * <p>Laeuft eine schreibende Arbeit ueber den Befehl hinaus, steht ihr Beginn im
     * Protokoll und ihr Ende auch: Stuerzt der Server dazwischen ab, zeigt die Zeile ohne
     * Ende, wo {@code /freimarken boden} nachziehen muss.
     */
    void stelle(Auftrag auftrag) {
        if (auftrag.schaetztFuer() != null) {
            verwirf(auftrag.schaetztFuer());
        }
        schlange.add(auftrag);
        arbeite(JE_BEFEHL);
        if (auftrag.schreibt() && schlange.stream().anyMatch(offen -> offen == auftrag)) {
            angekuendigt.add(auftrag);
            protokoll.info("Bodenlauf: " + auftrag.was() + " beginnt und laeuft ueber mehrere"
                    + " Ticks - fehlt die Zeile 'fertig', dort mit /freimarken boden"
                    + " nachziehen.");
        }
    }

    /**
     * Wirft die offene Abschaetzung dieses Spielers weg [F37] - etwa weil er inzwischen
     * auftrennt; ihre Zeilen kaemen sonst nach der Tat.
     */
    void verwirf(UUID spieler) {
        schlange.removeIf(offen -> !offen.schreibt() && spieler.equals(offen.schaetztFuer()));
    }

    /** Ein Tick: die naechste Scheibe. */
    void takt() {
        arbeite(JE_TAKT);
    }

    /** Wie viele Arbeiten noch offen sind. */
    int offen() {
        return schlange.size();
    }

    /**
     * Beim Abschalten: Was die Welt aendert, laeuft ganz zu Ende - sonst bliebe ein halber
     * Zurueckbau stehen, und die Ablage kennt die Gruppe schon nicht mehr. Abschaetzungen
     * und Vorschauen fallen weg, wo auch immer sie in der Reihe stehen; auf ihre Antwort
     * wartet niemand mehr.
     */
    void leerlaufen() {
        schlange.removeIf(offen -> !offen.schreibt());
        arbeite(Long.MAX_VALUE);
    }

    private void arbeite(long mass) {
        long start = wegbau.zugriffe();
        while (!schlange.isEmpty() && wegbau.zugriffe() - start < mass) {
            Auftrag auftrag = schlange.peek();
            boolean fertig;
            try {
                fertig = auftrag.lauf().spalte();
            } catch (RuntimeException fehler) {
                schlange.poll();
                angekuendigt.remove(auftrag);
                protokoll.log(Level.SEVERE, klage(auftrag, fehler), fehler);
                melde(() -> auftrag.fehler().accept(fehler), auftrag);
                continue;
            }
            if (fertig) {
                schlange.poll();
                if (angekuendigt.remove(auftrag)) {
                    protokoll.info("Bodenlauf: " + auftrag.was() + " fertig.");
                }
                melde(auftrag.fertig(), auftrag);
            }
        }
    }

    /** Die Klage nach einem Wurf - nur eine schreibende Arbeit hinterlaesst eine falsche Welt. */
    static String klage(Auftrag auftrag, RuntimeException fehler) {
        String kopf = "Bodenlauf: " + auftrag.was() + " abgebrochen ("
                + fehler.getClass().getSimpleName() + ")";
        if (auftrag.schreibt()) {
            return kopf + " - die Ablage stimmt, die Welt nicht; /freimarken boden zieht sie"
                    + " nach.";
        }
        return kopf + " - nur gelesen, an der Welt hat sich nichts geaendert.";
    }

    /** Eine Antwort, deren Wurf die Schlange nicht anhalten darf. */
    private void melde(Runnable antwort, Auftrag auftrag) {
        try {
            antwort.run();
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Bodenlauf: Antwort zu " + auftrag.was()
                    + " nicht gesendet (" + fehler.getClass().getSimpleName() + ").", fehler);
        }
    }
}
