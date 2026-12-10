package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festwerte;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Die Drossel der Fest-Ansagen [10.12.2026, E25, Pruefer 23]: Buchen, Absagen (90 % zurueck),
 * wieder Buchen sandte sonst beliebig oft an alle. Je Stadtkasse hoechstens EINE Ansage in
 * {@code stadtfest.ansage-abstand-stunden} (0 = keine Drossel); gedrosselt geht nichts hinaus,
 * es bleibt EINE Protokollzeile, und das Fest bleibt gebucht. Die Absage hoeren alle nur, wenn
 * DIESES Fest angesagt wurde - dieselbe Ablage.
 *
 * <p>Im SPEICHER, ohne Bukkit: nach einem Neustart leer. Die erste Buchung je Stadt wird dann
 * angesagt; die Absage eines VOR dem Neustart angesagten Fests bleibt still (Kalender und
 * Stadtmenue tragen den Zustand). Ein Neuladen der config laesst sie stehen.
 *
 * <p>[E25 Block 2] Die Erinnerung {@code erinnerung-stunden} vor Beginn: ihr Einmal-Riegel
 * ist die ZEIT, nicht der Speicher - siehe {@link #erinnerungen}.
 */
final class Festdrossel {

    private final Supplier<Instant> uhr;
    /** Je Stadtkasse der Zeitpunkt der letzten Ansage. */
    private final Map<UUID, Instant> letzte = new HashMap<>();
    /** Die Fest-ids, deren Ansage hinausging und die noch nicht abgesagt sind. */
    private final Set<Long> angesagt = new HashSet<>();
    /**
     * [E29, Pruefer 27] Die Fest-ids, deren Ansage die Drossel ZURUECKHIELT - das einzige, was
     * den Hinweis an den Bucher ausloest. Fiel die Ansage vorher durch einen Wurf aus, fragte
     * niemand die Drossel, und das Fest steht hier nicht.
     */
    private final Set<Long> gedrosselt = new HashSet<>();
    /** Der vorherige Lauf der Erinnerung - null bis zum ersten Lauf (der nur merkt). */
    private Instant vorherLauf;
    /** Die Fest-ids, die im vorherigen Lauf offen waren. */
    private Set<Long> vorherOffen = Set.of();

    Festdrossel(Supplier<Instant> uhr) {
        if (uhr == null) {
            throw new IllegalArgumentException("Die Festdrossel braucht eine Uhr");
        }
        this.uhr = uhr;
    }

    /**
     * Die Erinnerungen dieses Laufs [E25]: ein offenes Fest, dessen Zeitpunkt
     * {@code beginn - erinnerung-stunden} in (vorheriger Lauf, jetzt] liegt UND das schon im
     * vorherigen Lauf offen war. Der erste Lauf nach dem Start merkt nur - so kein Doppel nach
     * einem Neustart und nie zugleich mit der Buchungsansage. Auch die Erinnerung geht durch
     * die Drossel (sonst bucht man gedrosselt-still knapp ueber der Grenze, hoert Sekunden spaeter
     * die Erinnerung und sagt laut ab); gedrosselt bleibt EINE Protokollzeile. Eine Erinnerung
     * zaehlt als angesagt. Faellt der Lauf vorher aus (Wurf), bleibt der Stand stehen, und der
     * naechste Lauf holt das Fenster nach.
     */
    synchronized List<Festablage.Fest> erinnerungen(List<Festablage.Fest> offene,
                                                    Festwerte werte,
                                                    Consumer<String> protokoll) {
        Instant jetzt = uhr.get();
        Instant vorher = vorherLauf;
        Set<Long> warOffen = vorherOffen;
        Set<Long> offen = new HashSet<>();
        offene.forEach(f -> offen.add(f.id()));
        vorherLauf = jetzt;
        vorherOffen = offen;
        // Was nicht mehr offen ist, kann nicht mehr abgesagt werden - vergessen.
        angesagt.retainAll(offen);
        gedrosselt.retainAll(offen);
        List<Festablage.Fest> faellig = new ArrayList<>();
        if (vorher == null) {
            return faellig;
        }
        for (Festablage.Fest fest : offene) {
            Festwerte.Paket p = werte.pakete().get(fest.paket());
            if (p == null || p.erinnerungStunden() <= 0 || !warOffen.contains(fest.id())) {
                continue;
            }
            Instant zeitpunkt = fest.beginn().minus(Duration.ofHours(p.erinnerungStunden()));
            if (zeitpunkt.isAfter(vorher) && !zeitpunkt.isAfter(jetzt)
                    && buchung(fest, werte.ansageAbstandStunden(), protokoll)) {
                faellig.add(fest);
            }
        }
        return faellig;
    }

    /**
     * Darf die Ankuendigung dieser Buchung hinaus? Ja: die Zeit je Kasse und das Fest sind
     * gemerkt. Nein (gedrosselt): genau EINE Zeile an {@code protokoll} - Stadt, Fest und letzte
     * Ansage; das Fest bleibt gebucht.
     *
     * @param abstandStunden der HEUTIGE Wert (ein Neuladen wirkt sofort); 0 = keine Drossel
     */
    synchronized boolean buchung(Festablage.Fest fest, int abstandStunden,
                                 Consumer<String> protokoll) {
        Instant jetzt = uhr.get();
        Instant vorher = letzte.get(fest.kasse());
        if (abstandStunden > 0 && vorher != null
                && jetzt.isBefore(vorher.plus(Duration.ofHours(abstandStunden)))) {
            gedrosselt.add(fest.id());
            protokoll.accept("Stadtfest-Ansage gedrosselt: " + fest.stadt() + ", Fest "
                    + fest.id() + " (" + fest.paket() + ") - letzte Ansage der Stadt "
                    + vorher + ", Abstand " + abstandStunden + " Std. (" + Festliste
                    .PFAD_ANSAGE_ABSTAND + "). Das Fest bleibt gebucht, nur still.");
            return false;
        }
        letzte.put(fest.kasse(), jetzt);
        gedrosselt.remove(fest.id());
        angesagt.add(fest.id());
        return true;
    }

    /**
     * Nach einer gelungenen Absage: {@code true}, wenn DIESES Fest angesagt wurde - dann hoeren
     * alle die Absage, und es ist vergessen. Die Zeit der letzten Ansage bleibt stehen.
     */
    synchronized boolean absage(Festablage.Fest fest) {
        gedrosselt.remove(fest.id());
        return angesagt.remove(fest.id());
    }

    /**
     * Nur LESEND [E26]: wurde DIESES Fest angesagt? Fuer das Stadtende, das im Zug nur merkt -
     * der Erinnerungslauf kann das Fest vor der Nachlese schon vergessen haben.
     */
    synchronized boolean angesagt(long id) {
        return angesagt.contains(id);
    }

    /**
     * Nur LESEND [E29, Pruefer 27]: hielt die Drossel die Ansage DIESES Fests zurueck? Die
     * einzige Frage hinter dem Hinweis an den Bucher im Stadtmenue.
     */
    synchronized boolean gedrosselt(long id) {
        return gedrosselt.contains(id);
    }
}
