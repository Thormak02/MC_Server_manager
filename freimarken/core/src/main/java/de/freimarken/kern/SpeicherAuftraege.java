package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** Die Auftraege im Arbeitsspeicher - fuer Proben und einen Server ohne Datenbank. */
public final class SpeicherAuftraege implements Auftragsablage {

    /** Eine Lieferung, wie sie in {@code auftrag_lieferungen} stuende. */
    public record Lieferung(long auftrag, UUID lieferer, int menge, long betrag, Instant am) {
    }

    private final Map<Long, Auftrag> auftraege = new TreeMap<>();
    /** Nummern mit geber_ungelesen = TRUE, sortiert [A10]. */
    private final java.util.SortedSet<Long> ungelesen = new java.util.TreeSet<>();
    /** Nummern mit nehmer_ungelesen = TRUE [A12]. */
    private final java.util.SortedSet<Long> nehmerUngelesen = new java.util.TreeSet<>();
    private final List<Lieferung> lieferungen = new ArrayList<>();
    /** Spalte vermerk je Nummer [A13]. */
    private final Map<Long, String> vermerke = new TreeMap<>();
    /** Spalte entschieden_von je Nummer (fehlt = NULL) [A13]. */
    private final Map<Long, UUID> entschiedenVon = new TreeMap<>();
    private long naechste = 1L;

    @Override
    public synchronized Auftrag lege(Auftrag neu) {
        Auftrag mitNummer = new Auftrag(naechste++, neu.geber(), neu.art(), neu.muster(),
                neu.menge(), neu.geliefert(), neu.text(), neu.belohnung(), neu.rest(),
                neu.gebuehr(), neu.zustand(), neu.eingestellt(), neu.frist(), neu.nehmer(),
                neu.fertigAm());
        auftraege.put(mitNummer.id(), mitNummer);
        return mitNummer;
    }

    @Override
    public synchronized Optional<Auftrag> hole(long id) {
        return Optional.ofNullable(auftraege.get(id));
    }

    @Override
    public synchronized List<Auftrag> offene() {
        return auftraege.values().stream().filter(a -> a.zustand() == Auftrag.Zustand.OFFEN)
                .sorted(Comparator.comparing(Auftrag::eingestellt).thenComparing(Auftrag::id))
                .toList();
    }

    @Override
    public synchronized List<Auftrag> offeneVon(UUID geber) {
        return offene().stream().filter(a -> a.geber().equals(geber)).toList();
    }

    @Override
    public synchronized boolean liefere(long id, int bisherGeliefert, UUID lieferer, int menge,
                                        long betrag, boolean erledigt, Instant am) {
        Auftrag a = auftraege.get(id);
        if (a == null || a.zustand() != Auftrag.Zustand.OFFEN
                || a.geliefert() != bisherGeliefert) {
            return false;
        }
        // fertig_am wie MariaAuftraege.liefere: gesetzt, sobald alles geliefert ist [A12].
        auftraege.put(id, a.mit(a.geliefert() + menge, a.rest() - betrag,
                erledigt ? Auftrag.Zustand.ERLEDIGT : Auftrag.Zustand.OFFEN, a.nehmer(),
                erledigt ? am : a.fertigAm()));
        lieferungen.add(new Lieferung(id, lieferer, menge, betrag, am));
        return true;
    }

    @Override
    public synchronized boolean schliesse(long id, int bisherGeliefert, Auftrag.Zustand neu) {
        Auftrag a = auftraege.get(id);
        if (a == null || a.zustand() != Auftrag.Zustand.OFFEN
                || a.geliefert() != bisherGeliefert) {
            return false;
        }
        auftraege.put(id, a.mit(a.geliefert(), 0L, neu, a.nehmer(), a.fertigAm()));
        return true;
    }

    @Override
    public synchronized boolean merkeUngelesen(long id, UUID geber) {
        Auftrag a = auftraege.get(id);
        if (a == null || !a.geber().equals(geber)) {
            return false;
        }
        ungelesen.add(id);
        return true;
    }

    @Override
    public synchronized List<Auftrag> ungeleseneFuer(UUID geber) {
        return ungelesen.stream().map(auftraege::get)
                .filter(a -> a != null && a.geber().equals(geber)).toList();
    }

    @Override
    public synchronized boolean gelesen(long id, UUID geber) {
        Auftrag a = auftraege.get(id);
        return a != null && a.geber().equals(geber) && ungelesen.remove(id);
    }

    @Override
    public synchronized List<Auftrag> mitZustand(Auftrag.Zustand zustand) {
        return auftraege.values().stream().filter(a -> a.zustand() == zustand)
                .sorted(Comparator.comparing(Auftrag::eingestellt).thenComparing(Auftrag::id))
                .toList();
    }

    @Override
    public synchronized boolean nimmAn(long id, UUID nehmer) {
        Auftrag a = auftraege.get(id);
        if (a == null || nehmer == null || !Auftrag.DIENST.equals(a.art())
                || a.zustand() != Auftrag.Zustand.OFFEN || a.nehmer() != null
                || a.geber().equals(nehmer)) {
            return false;
        }
        auftraege.put(id, a.mit(a.geliefert(), a.rest(), Auftrag.Zustand.ANGENOMMEN, nehmer,
                null));
        return true;
    }

    @Override
    public synchronized boolean meldeFertig(long id, UUID nehmer, Instant am) {
        Auftrag a = auftraege.get(id);
        if (a == null || a.zustand() != Auftrag.Zustand.ANGENOMMEN
                || !Objects.equals(a.nehmer(), nehmer)) {
            return false;
        }
        auftraege.put(id, a.mit(a.geliefert(), a.rest(), Auftrag.Zustand.FERTIG, nehmer, am));
        return true;
    }

    @Override
    public synchronized boolean nimmAb(long id, UUID geber) {
        Auftrag a = auftraege.get(id);
        if (a == null || a.zustand() != Auftrag.Zustand.FERTIG || !a.geber().equals(geber)) {
            return false;
        }
        auftraege.put(id, a.mit(a.geliefert(), 0L, Auftrag.Zustand.ABGENOMMEN, a.nehmer(),
                a.fertigAm()));
        return true;
    }

    @Override
    public synchronized boolean laufeAb(long id, UUID nehmer) {
        Auftrag a = auftraege.get(id);
        if (a == null || a.zustand() != Auftrag.Zustand.ANGENOMMEN
                || !Objects.equals(a.nehmer(), nehmer)) {
            return false;
        }
        auftraege.put(id, a.mit(a.geliefert(), 0L, Auftrag.Zustand.ABGELAUFEN, a.nehmer(),
                null));
        return true;
    }

    @Override
    public synchronized boolean merkeNehmerUngelesen(long id, UUID nehmer) {
        Auftrag a = auftraege.get(id);
        if (a == null || nehmer == null || !nehmer.equals(a.nehmer())) {
            return false;
        }
        nehmerUngelesen.add(id);
        return true;
    }

    @Override
    public synchronized boolean streite(long id, UUID geber, String grund) {
        Auftrag a = auftraege.get(id);
        if (a == null || a.zustand() != Auftrag.Zustand.FERTIG || !a.geber().equals(geber)) {
            return false;
        }
        auftraege.put(id, a.mit(a.geliefert(), a.rest(), Auftrag.Zustand.STREIT, a.nehmer(),
                a.fertigAm()));
        vermerke.put(id, grund);
        return true;
    }

    @Override
    public synchronized boolean entscheide(long id, UUID team, String vermerk) {
        Auftrag a = auftraege.get(id);
        if (a == null || a.zustand() != Auftrag.Zustand.STREIT) {
            return false;
        }
        auftraege.put(id, a.mit(a.geliefert(), 0L, Auftrag.Zustand.ENTSCHIEDEN, a.nehmer(),
                a.fertigAm()));
        if (team != null) {
            entschiedenVon.put(id, team);
        }
        String neu = vermerke.getOrDefault(id, "") + vermerk;
        vermerke.put(id, neu.length() > 256 ? neu.substring(0, 256) : neu);
        return true;
    }

    @Override
    public synchronized String vermerk(long id) {
        return vermerke.getOrDefault(id, "");
    }

    /** entschieden_von, fuer Proben [A13]. */
    public synchronized Optional<UUID> entschiedenVon(long id) {
        return Optional.ofNullable(entschiedenVon.get(id));
    }

    /** Die Nummern mit nehmer_ungelesen, fuer Proben [A12]. */
    public synchronized java.util.Set<Long> nehmerUngelesen() {
        return java.util.Set.copyOf(nehmerUngelesen);
    }

    /** Die Lieferungen, fuer Proben. */
    public synchronized List<Lieferung> lieferungen() {
        return List.copyOf(lieferungen);
    }

    /** Alle Auftraege, fuer Proben. */
    public synchronized List<Auftrag> alle() {
        return List.copyOf(auftraege.values());
    }
}
