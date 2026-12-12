package de.freimarken.daten;

import de.freimarken.kern.Berichtsablage;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Warenpreis;
import de.freimarken.kern.Wirtschaftsgruppe;
import de.freimarken.kern.Wirtschaftswoche;
import de.freimarken.kern.Zug;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Der Wirtschaftsbericht in MariaDB. Haelt denselben {@code BerichtVertrag} wie der im
 * Arbeitsspeicher.
 */
public final class MariaBericht implements Berichtsablage {

    /** Die Gruende, die nur auf Stadtkassen oder dem Treuhandkonto stehen. */
    private static final List<String> NUR_STADT = Arrays.stream(Buchungsgrund.values())
            .filter(grund -> grund.gruppe() == Wirtschaftsgruppe.STADTKASSEN
                    || grund.gruppe() == Wirtschaftsgruppe.TREUHAND)
            .map(Buchungsgrund::schluessel).toList();

    /**
     * EIN Satz, damit beide Summen denselben Stand lesen. Welche Konten Stadtkassen und
     * Buendniskassen sind, entscheidet dieselbe Bedingung wie in der Vermoegensrangliste der
     * Spielerseite. Ein Buendniskonto [C40] ist weder Stadtkasse noch Treuhand, bucht aber nur
     * Gruende der Gruppen STADTKASSEN/TREUHAND - zaehlte sein Stand mit, meldete jede
     * Einzahlung Mark ohne Buchung. Ein Buendnis mit Geld hat immer Mitglieder (die
     * Aufloesung leert die Kasse), darum reicht buendnis_mitglied.
     */
    private static final String GELDMENGE = "SELECT (SELECT COALESCE(SUM(k.mark), 0) FROM kassen k"
            + " WHERE k.spieler <> ? AND k.spieler NOT IN"
            + " (SELECT p.kasse FROM parzellen p WHERE p.kasse IS NOT NULL)"
            + " AND k.spieler NOT IN (SELECT m.buendnis FROM buendnis_mitglied m))"
            + " - (SELECT COALESCE(SUM(b.betrag), 0) FROM buchungen b"
            + " WHERE b.id > ? AND b.grund NOT IN ("
            + String.join(", ", Collections.nCopies(NUR_STADT.size(), "?")) + "))";

    private final Abfrage abfrage;
    private final Zug zug;

    public MariaBericht(Datenbank datenbank, Zug zug) {
        this.abfrage = new Abfrage(datenbank, "Der Wirtschaftsbericht ging nicht");
        this.zug = zug;
    }

    @Override
    public Optional<Wirtschaftswoche> letzteWoche() {
        return abfrage.lies(zeile -> new Wirtschaftswoche(zeile.getObject("von", LocalDate.class),
                        zeile.getObject("bis", LocalDate.class), zeile.getLong("geldmenge"),
                        zeile.getInt("aktive"), zeile.getLong("bis_id")),
                "SELECT von, bis, geldmenge, aktive, bis_id FROM wirtschaft_woche"
                        + " ORDER BY bis DESC LIMIT 1").stream().findFirst();
    }

    @Override
    public List<Zeile> buchungenNach(long id, int hoechstens) {
        return abfrage.lies(zeile -> new Zeile(zeile.getLong("id"),
                        Abfrage.kennung(zeile, "spieler"), Abfrage.zeit(zeile, "zeitpunkt"),
                        zeile.getString("grund"), zeile.getLong("betrag")),
                "SELECT id, spieler, zeitpunkt, grund, betrag FROM buchungen WHERE id > ?"
                        + " ORDER BY id LIMIT ?", id, hoechstens);
    }

    /** Rueckwaerts ueber die Nummer: Auf {@code zeitpunkt} allein liegt kein Schluessel. */
    @Override
    public long letzteBuchungBis(Instant grenze) {
        return abfrage.lies(zeile -> zeile.getLong(1), "SELECT id FROM buchungen"
                + " WHERE zeitpunkt <= ? ORDER BY id DESC LIMIT 1", grenze).stream()
                .findFirst().orElse(0L);
    }

    @Override
    public long geldmengeNach(long id) {
        // Reihenfolge wie die Fragezeichen in GELDMENGE: erst das Treuhandkonto, dann die Nummer.
        List<Object> werte = new ArrayList<>(List.of(Treuhand.KONTO, id));
        werte.addAll(NUR_STADT);
        return abfrage.lies(zeile -> zeile.getLong(1), GELDMENGE, werte.toArray()).getFirst();
    }

    @Override
    public int aktive(LocalDate von, LocalDate bis) {
        return abfrage.lies(zeile -> zeile.getInt(1), "SELECT COUNT(DISTINCT spieler)"
                + " FROM spielzeit WHERE tag BETWEEN ? AND ? AND taetig_sekunden > 0", von, bis)
                .getFirst();
    }

    /** Einfaches INSERT: Der doppelte Tag MUSS werfen, sonst ueberschriebe er die Woche. */
    @Override
    public void schliesseAb(Wirtschaftswoche woche, Map<Wirtschaftsgruppe, Long> netto) {
        zug.fuehreAus(() -> {
            abfrage.schreibe("INSERT INTO wirtschaft_woche (bis, von, geldmenge, aktive, bis_id)"
                            + " VALUES (?, ?, ?, ?, ?)", woche.bis(), woche.von(),
                    woche.geldmenge(), woche.aktive(), woche.bisId());
            netto.forEach((gruppe, summe) -> abfrage.schreibe("INSERT INTO wirtschaft_gruppe"
                    + " (bis, gruppe, netto) VALUES (?, ?, ?)", woche.bis(), gruppe.schluessel(),
                    summe));
            return woche;
        });
    }

    @Override
    public void schreibePreise(LocalDate tag, List<Warenpreis> preise) {
        preise.forEach(preis -> abfrage.schreibe("INSERT INTO wirtschaft_preis"
                        + " (tag, ware, hundertstel, haendler) VALUES (?, ?, ?, ?)"
                        + " ON DUPLICATE KEY UPDATE hundertstel = ?, haendler = ?",
                tag, preis.ware(), preis.hundertstel(), preis.haendler(), preis.hundertstel(),
                preis.haendler()));
    }
}
