package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festwerte;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
    /**
     * [E31] Die Fest-ids, deren Ansage die Drossel FREIGAB, die aber noch nicht hinausging
     * (mit ihrer Art und [E32] den werfenden Nachholversuchen). Erst {@link #gesendet} macht
     * daraus "angesagt"; wirft das Senden, bleibt das Fest hier, und {@link #nachzuholen}
     * gibt es dem naechsten Takt. Die Zeit je Kasse ist schon gesetzt - ein zweites Fest der
     * Stadt wird so nicht zusaetzlich angesagt.
     */
    private final Map<Long, Ausstand> ausstehend = new LinkedHashMap<>();

    /** Eine ausstehende Ansage: Erinnerung oder Ankuendigung, dazu die Fehlversuche [E32]. */
    private record Ausstand(boolean erinnerung, int versuche) {
    }
    /** Der vorherige Lauf der Erinnerung - null bis zum ersten Lauf (der nur merkt). */
    private Instant vorherLauf;
    /** Die Fest-ids, die im vorherigen Lauf offen waren. */
    private Set<Long> vorherOffen = Set.of();
    /**
     * [E33, Pruefer 31] Je Fest-id die Zeit der Buchung (aus dem Haken, {@link #gebucht}). Ein
     * Fest, das in einer Luecke ohne Lauf gebucht wurde, fehlt in {@link #vorherOffen}; ist es
     * VOR seinem Erinnerungszeitpunkt gebucht, bleibt seine Erinnerung. Im Speicher.
     */
    private final Map<Long, Instant> gebuchtAm = new HashMap<>();
    /**
     * [Abschluss 34] Wer jede Erinnerung bekommt, die die Drossel anhielt - der Hinweis an den
     * Stadtbesitzer ({@code Festhinweis}); ohne Anschluss nichts. Nur Erinnerungen: eine
     * gedrosselte Ankuendigung hoert der Bucher schon im Stadtmenue.
     */
    private Consumer<Festablage.Fest> erinnerungGedrosselt = fest -> { };

    Festdrossel(Supplier<Instant> uhr) {
        if (uhr == null) {
            throw new IllegalArgumentException("Die Festdrossel braucht eine Uhr");
        }
        this.uhr = uhr;
    }

    /** [Abschluss 34] Der Haken fuer jede gedrosselte Erinnerung; null nimmt ihn weg. */
    synchronized void gibErinnerungGedrosselt(Consumer<Festablage.Fest> haken) {
        this.erinnerungGedrosselt = haken == null ? fest -> { } : haken;
    }

    /**
     * Die Erinnerungen dieses Laufs [E25]: ein offenes Fest, dessen Zeitpunkt
     * {@code beginn - erinnerung-stunden} in (vorheriger Lauf, jetzt] liegt UND das schon im
     * vorherigen Lauf offen war - [E33] oder vor diesem Zeitpunkt gebucht wurde - und [E33]
     * noch nicht begonnen hat. Der erste Lauf nach dem Start merkt nur - so kein Doppel nach
     * einem Neustart und nie zugleich mit der Buchungsansage. Auch die Erinnerung geht durch
     * die Drossel (sonst bucht man gedrosselt-still knapp ueber der Grenze, hoert Sekunden spaeter
     * die Erinnerung und sagt laut ab); gedrosselt bleibt EINE Protokollzeile. Eine Erinnerung
     * zaehlt als angesagt - [E31] erst nach {@link #gesendet}. Faellt der Lauf vorher aus
     * (Wurf), bleibt der Stand stehen, und der naechste Lauf holt das Fenster nach.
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
        ausstehend.keySet().retainAll(offen);
        gebuchtAm.keySet().retainAll(offen);
        List<Festablage.Fest> faellig = new ArrayList<>();
        List<Festablage.Fest> angehalten = new ArrayList<>();
        if (vorher == null) {
            return faellig;
        }
        for (Festablage.Fest fest : offene) {
            Festwerte.Paket p = werte.pakete().get(fest.paket());
            if (p == null || p.erinnerungStunden() <= 0) {
                continue;
            }
            Instant zeitpunkt = fest.beginn().minus(Duration.ofHours(p.erinnerungStunden()));
            // [E33] Offen VOR dem Zeitpunkt: im vorherigen Lauf gesehen ODER vorher gebucht
            // (der Haken) - so verschluckt eine Luecke ohne Lauf kein darin gebuchtes Fest.
            Instant gebucht = gebuchtAm.get(fest.id());
            boolean vorDemZeitpunkt = warOffen.contains(fest.id())
                    || (gebucht != null && gebucht.isBefore(zeitpunkt));
            // [E33] Nur vor Beginn - kein Schwall fuer laufende Feste nach einer Luecke; VOR
            // frei, sonst setzte ein laufendes Fest die Zeit der Kasse.
            if (vorDemZeitpunkt && zeitpunkt.isAfter(vorher) && !zeitpunkt.isAfter(jetzt)
                    && fest.beginn().isAfter(jetzt)) {
                if (frei(fest, werte.ansageAbstandStunden(), protokoll, true)) {
                    faellig.add(fest);
                } else {
                    angehalten.add(fest);
                }
            }
        }
        // [Abschluss 34] Je angehaltener Erinnerung der Haken, mit EIGENEM Fang: ein Wurf
        // nimmt weder den anderen noch den Erinnerungen dieses Laufs etwas weg.
        for (Festablage.Fest fest : angehalten) {
            try {
                erinnerungGedrosselt.accept(fest);
            } catch (RuntimeException fehler) {
                protokoll.accept("Stadtfest-Hinweis an den Besitzer gestoert: " + fest.stadt()
                        + ", Fest " + fest.id() + " (" + fehler.getClass().getSimpleName()
                        + ": " + fehler.getMessage() + ").");
            }
        }
        return faellig;
    }

    /**
     * [E33] Dieses Fest ist JETZT gebucht - der Haken nach der Buchung meldet es, auch ohne
     * Ankuendigung. Nur fuer {@link #erinnerungen}: vor dem Zeitpunkt gebucht = erinnern.
     */
    synchronized void gebucht(Festablage.Fest fest) {
        gebuchtAm.put(fest.id(), uhr.get());
    }

    /**
     * Darf die Ankuendigung dieser Buchung hinaus? Ja: die Zeit je Kasse ist gemerkt, das Fest
     * steht AUS - [E31] angesagt ist es erst nach {@link #gesendet}. Nein (gedrosselt): genau
     * EINE Zeile an {@code protokoll} - Stadt, Fest und letzte Ansage; das Fest bleibt gebucht.
     *
     * @param abstandStunden der HEUTIGE Wert (ein Neuladen wirkt sofort); 0 = keine Drossel
     */
    synchronized boolean buchung(Festablage.Fest fest, int abstandStunden,
                                 Consumer<String> protokoll) {
        return frei(fest, abstandStunden, protokoll, false);
    }

    /** Die Drossel fuer Ankuendigung und Erinnerung - {@code erinnerung} merkt nur die Art. */
    private boolean frei(Festablage.Fest fest, int abstandStunden, Consumer<String> protokoll,
                         boolean erinnerung) {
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
        ausstehend.put(fest.id(), new Ausstand(erinnerung, 0));
        return true;
    }

    /**
     * [E31] Die freigegebene Ansage dieses Fests ging hinaus: jetzt erst ist es angesagt (die
     * Absage hoeren dann alle). Ohne Freigabe geschieht nichts - so kein "angesagt" aus Versehen.
     */
    synchronized void gesendet(long id) {
        if (ausstehend.remove(id) != null) {
            angesagt.add(id);
        }
    }

    /** Eine Ansage, die ein Wurf beim Senden liegen liess [E31] - mit ihrer Art. */
    record Nachholen(Festablage.Fest fest, boolean erinnerung) {
    }

    /**
     * [E31] Was nachzuholen ist: freigegeben, nicht gesendet, das Fest noch offen und noch
     * nicht begonnen. Alles andere ist vergessen - ein begonnenes Fest sagt der Takt selbst an.
     * Die Drossel fragt hier NICHT erneut: die Freigabe gilt, die Zeit der Kasse steht schon.
     */
    synchronized List<Nachholen> nachzuholen(List<Festablage.Fest> offene) {
        Instant jetzt = uhr.get();
        List<Nachholen> nach = new ArrayList<>();
        Set<Long> bleibt = new HashSet<>();
        for (Festablage.Fest fest : offene) {
            Ausstand a = ausstehend.get(fest.id());
            if (a != null && fest.beginn().isAfter(jetzt)) {
                nach.add(new Nachholen(fest, a.erinnerung()));
                bleibt.add(fest.id());
            }
        }
        ausstehend.keySet().retainAll(bleibt);
        return nach;
    }

    /**
     * [E32] Ein Nachholversuch dieses Fests warf: mitzaehlen. Erreicht die Zahl den Deckel
     * {@code stadtfest.nachhol-versuche} (0 = kein Deckel), ist die Ansage aufgegeben - aus
     * {@link #ausstehend}, EINE Zeile an {@code klage} (mit dem Typ des Wurfs), und
     * {@code true}: der Takt wirft dann nicht weiter. Sonst {@code false} - der naechste Takt
     * versucht es wieder. Gezaehlt wird nur, was wirklich versucht wurde.
     */
    synchronized boolean fehlversuch(Festablage.Fest fest, int deckel, RuntimeException wurf,
                                     Consumer<String> klage) {
        Ausstand a = ausstehend.get(fest.id());
        if (a == null) {
            return false;
        }
        int versuche = a.versuche() + 1;
        if (deckel <= 0 || versuche < deckel) {
            ausstehend.put(fest.id(), new Ausstand(a.erinnerung(), versuche));
            return false;
        }
        ausstehend.remove(fest.id());
        klage.accept("Stadtfest-Ansage aufgegeben: " + fest.stadt() + ", Fest " + fest.id()
                + " (" + fest.paket() + ") - " + versuche + " Nachholversuche warfen, zuletzt "
                + wurf.getClass().getSimpleName() + ": " + wurf.getMessage() + " ("
                + Festliste.PFAD_NACHHOL_VERSUCHE + " " + deckel
                + "). Das Fest bleibt gebucht, nur still.");
        return true;
    }

    /**
     * Nach einer gelungenen Absage: {@code true}, wenn DIESES Fest angesagt wurde - dann hoeren
     * alle die Absage, und es ist vergessen. Die Zeit der letzten Ansage bleibt stehen.
     */
    synchronized boolean absage(Festablage.Fest fest) {
        gedrosselt.remove(fest.id());
        ausstehend.remove(fest.id());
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
