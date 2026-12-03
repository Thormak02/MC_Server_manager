package de.freimarken.kern;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Ein direkter Handel zwischen zwei Spielern: wer was bietet und wer zugestimmt hat.
 *
 * <p><b>Hier liegt nichts.</b> Ware und Mark bleiben bis zur Uebergabe bei ihrem Besitzer,
 * ein Posten ist nur ein Bild davon. Darum ist nach einem Abbruch nichts zurueckzugeben.
 *
 * <p>Jede Aenderung, gleich von wem, loescht BEIDE Zustimmungen und sperrt den Knopf fuer
 * eine Weile. Ohne die Sperre gilt ein Klick, der beim Aendern schon unterwegs war, fuer ein
 * Angebot, das sein Absender nie gesehen hat.
 *
 * <p>Nicht nebenlaeufig. Die Zeit kommt von aussen, wie bei den Anfragen.
 *
 * @param <W> die Ware - im Spiel ein Gegenstand, in der Probe ein Wort
 */
public final class Spielerhandel<W> {

    /** Eine Eigenschaft des Fensters und keine Einstellung. */
    public static final int FAECHER = 12;

    public enum Zustand { OFFEN, BESIEGELT, ZU }

    public enum Bescheid {
        GEAENDERT, UNVERAENDERT, VOLL, BESTAETIGT, BESIEGELT, ZU_FRUEH, BEIDE_LEER, NICHT_OFFEN
    }

    /**
     * @param platz der Platz im Rucksack des Anbieters
     * @param menge wie viele Stueck; in {@code ware} steht sie NICHT
     * @param ware  ein Stueck, so wie es beim Anbieten aussah
     */
    public record Posten<W>(int platz, int menge, W ware) {
        public Posten {
            if (menge < 1 || ware == null) {
                throw new IllegalArgumentException("Ein Posten ohne Ware ist keiner");
            }
        }
    }

    /** Was beide beim Oeffnen hatten. Ob es noch da ist, prueft erst die Uebergabe. */
    public record Geldstand(long a, long b) { }

    private static final class Seite<W> {
        private final UUID wer;
        private final long guthaben;
        private final Map<Integer, Posten<W>> posten = new LinkedHashMap<>();
        private long mark;
        private boolean bestaetigt;

        private Seite(UUID wer, long guthaben) {
            this.wer = wer;
            this.guthaben = guthaben;
        }
    }

    private final Seite<W> a;
    private final Seite<W> b;
    private final boolean mitMark;
    private final int prozent;
    private final long sperreNs;

    private Zustand zustand = Zustand.OFFEN;
    private long geaendertNs;

    /**
     * @param geld    leer, wenn die Kasse beim Oeffnen nicht antwortete - dann wechselt nur
     *                Ware den Besitzer
     * @param prozent die Marktgebuehr. Sie steht ab hier fest: Beide haben DIESE Zahl gesehen
     */
    public Spielerhandel(UUID a, UUID b, Optional<Geldstand> geld, int prozent, long sperreNs,
                         long jetztNs) {
        if (a.equals(b)) {
            throw new IllegalArgumentException("Mit sich selbst handelt niemand");
        }
        this.a = new Seite<>(a, geld.map(Geldstand::a).orElse(0L));
        this.b = new Seite<>(b, geld.map(Geldstand::b).orElse(0L));
        this.mitMark = geld.isPresent();
        this.prozent = prozent;
        this.sperreNs = sperreNs;
        this.geaendertNs = jetztNs;
    }

    /**
     * Bietet Ware an, oder mehr davon.
     *
     * @param vorrat wie viel auf dem Platz liegt
     * @param ganz   alles davon; sonst ein Stueck mehr als bisher
     */
    public Bescheid lege(UUID wer, int platz, W ware, int vorrat, boolean ganz, long jetztNs) {
        if (zustand != Zustand.OFFEN) {
            return Bescheid.NICHT_OFFEN;
        }
        Map<Integer, Posten<W>> posten = seite(wer).posten;
        Posten<W> alt = posten.get(platz);
        if (alt == null && posten.size() >= FAECHER) {
            return Bescheid.VOLL;
        }
        // Liegt inzwischen etwas anderes auf dem Platz, beginnt die Zahl von vorn.
        int bisher = alt != null && alt.ware().equals(ware) ? alt.menge() : 0;
        Posten<W> neu = new Posten<>(platz, ganz ? vorrat : Math.min(bisher + 1, vorrat), ware);
        if (neu.equals(alt)) {
            // Ohne neue Sperre: Sonst haelt der eine den anderen durch Dauerklicken auf.
            return Bescheid.UNVERAENDERT;
        }
        posten.put(platz, neu);
        return geaendert(jetztNs);
    }

    public Bescheid nimmWeg(UUID wer, int platz, long jetztNs) {
        if (zustand != Zustand.OFFEN) {
            return Bescheid.NICHT_OFFEN;
        }
        return seite(wer).posten.remove(platz) == null
                ? Bescheid.UNVERAENDERT : geaendert(jetztNs);
    }

    /** Bietet mehr oder weniger Mark - nie unter null und nie ueber das Guthaben. */
    public Bescheid mark(UUID wer, long veraenderung, long jetztNs) {
        if (zustand != Zustand.OFFEN) {
            return Bescheid.NICHT_OFFEN;
        }
        Seite<W> seite = seite(wer);
        // Verglichen und nicht erst addiert: So laeuft nichts ueber.
        long neu = veraenderung > seite.guthaben - seite.mark
                ? seite.guthaben : Math.max(0L, seite.mark + veraenderung);
        if (neu == seite.mark) {
            return Bescheid.UNVERAENDERT;
        }
        seite.mark = neu;
        return geaendert(jetztNs);
    }

    public Bescheid bestaetige(UUID wer, long jetztNs) {
        if (zustand != Zustand.OFFEN) {
            return Bescheid.NICHT_OFFEN;
        }
        if (leer(a) && leer(b)) {
            return Bescheid.BEIDE_LEER;
        }
        if (gesperrt(jetztNs)) {
            return Bescheid.ZU_FRUEH;
        }
        seite(wer).bestaetigt = true;
        if (!a.bestaetigt || !b.bestaetigt) {
            return Bescheid.BESTAETIGT;
        }
        zustand = Zustand.BESIEGELT;
        return Bescheid.BESIEGELT;
    }

    /** Die Uebergabe ging nicht, aber die zwei koennen weiterverhandeln. */
    public void oeffneWieder(long jetztNs) {
        if (zustand != Zustand.BESIEGELT) {
            throw new IllegalStateException("Nur ein besiegelter Handel geht wieder auf: "
                    + zustand);
        }
        zustand = Zustand.OFFEN;
        geaendert(jetztNs);
    }

    /** @return {@code false}, wenn er schon zu war - dann haben beide es schon gelesen */
    public boolean schliesse() {
        boolean warAuf = zustand != Zustand.ZU;
        zustand = Zustand.ZU;
        return warAuf;
    }

    public Zustand zustand() {
        return zustand;
    }

    public UUID a() {
        return a.wer;
    }

    public UUID b() {
        return b.wer;
    }

    public UUID andere(UUID wer) {
        return seite(wer) == a ? b.wer : a.wer;
    }

    public List<Posten<W>> posten(UUID wer) {
        return List.copyOf(seite(wer).posten.values());
    }

    public long mark(UUID wer) {
        return seite(wer).mark;
    }

    /** Ob in diesem Handel Mark geboten werden kann. */
    public boolean mitMark() {
        return mitMark;
    }

    public boolean bestaetigt(UUID wer) {
        return seite(wer).bestaetigt;
    }

    public boolean gesperrt(long jetztNs) {
        return jetztNs - geaendertNs < sperreNs;
    }

    public int prozent() {
        return prozent;
    }

    private Bescheid geaendert(long jetztNs) {
        a.bestaetigt = false;
        b.bestaetigt = false;
        geaendertNs = jetztNs;
        return Bescheid.GEAENDERT;
    }

    private boolean leer(Seite<W> seite) {
        return seite.posten.isEmpty() && seite.mark == 0L;
    }

    private Seite<W> seite(UUID wer) {
        if (wer.equals(a.wer)) {
            return a;
        }
        if (wer.equals(b.wer)) {
            return b;
        }
        throw new IllegalArgumentException("Handelt hier nicht mit: " + wer);
    }
}
