package de.freimarken.kern;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Die gemeinsame Kasse eines Buendnisses [11.12.2026, C40; Plan Anhang B].
 *
 * <p><b>Das Konto ist die Buendniskennung</b>, und es liegt in DERSELBEN Kasse wie die
 * Stadtkassen - Startguthaben 0, mit dem Riegel aus dem Konstruktor der {@link Stadtkasse}.
 * Mit der Spielerkasse haette die erste Einzahlung einem Buendnis deren Startguthaben
 * geschenkt. Ein Buendnis hat so Stand, Buchungsbuch und Verlauf wie eine Stadt, ohne
 * eigene Tabelle.
 *
 * <p><b>Jede Bewegung hat zwei Zeilen</b> und laeuft nur im {@link Zug} des Aufrufers
 * ({@link Buendnisbuch}): erst ABBUCHEN (ein {@code false} heisst "reicht nicht", und dann
 * ist nichts geschrieben), dann gutschreiben. Der Speicherzug rollt nicht zurueck, darum
 * steht das Abbuchen immer vorn.
 *
 * <p>Geld verlaesst die Buendniskasse nur in eine Stadtkasse - nie auf ein Spielerkonto. Die
 * Seite der Stadt bucht immer die {@link Stadtkasse} selbst (STADTKASSE_AN_BUENDNIS,
 * STADTKASSE_VON_BUENDNIS); der Manager erkennt Stadtkassen an genau diesen Gruenden.
 */
public final class Buendniskasse {

    private final Stadtkasse stadtkasse;
    private final Kasse kasse;
    private final Function<UUID, Optional<Parzelle>> stadtZumKonto;

    /**
     * @param stadtZumKonto die Stadt zu einer Kassenkennung (aus der Mitgliedszeile) - fuer die
     *                      Verteilung; jede Gutschrift an eine Stadt laeuft ueber
     *                      {@link Stadtkasse#einzahlen}, die EINE Stelle, die aus einer Stadt
     *                      ein Konto macht
     */
    public Buendniskasse(Stadtkasse stadtkasse,
                         Function<UUID, Optional<Parzelle>> stadtZumKonto) {
        if (stadtkasse == null || stadtZumKonto == null) {
            throw new IllegalArgumentException("Die Buendniskasse braucht die Stadtkasse und"
                    + " den Weg zur Stadt");
        }
        this.stadtkasse = stadtkasse;
        this.kasse = stadtkasse.kasseFuerBuendnis();
        this.stadtZumKonto = stadtZumKonto;
    }

    /** Was in der Kasse dieses Buendnisses liegt. */
    public long stand(UUID buendnis) {
        return kasse.guthaben(buendnis);
    }

    /** Aus der Stadtkasse ins Buendnis - im Zug. {@code false}: die Stadtkasse reicht nicht. */
    boolean vonStadt(Parzelle stadt, UUID buendnis, long betrag) {
        Kasse.pruefeBetrag(betrag);
        if (!stadtkasse.abbuchen(stadt, betrag, Buchungsgrund.STADTKASSE_AN_BUENDNIS)) {
            return false;
        }
        kasse.gutschreiben(buendnis, betrag, Buchungsgrund.BUENDNISKASSE_EINGANG);
        return true;
    }

    /** Vom Spielerkonto ins Buendnis - im Zug. {@code false}: das Guthaben reicht nicht. */
    boolean vonSpieler(Kasse spielerkasse, UUID spieler, UUID buendnis, long betrag) {
        Kasse.pruefeBetrag(betrag);
        if (!spielerkasse.abbuchen(spieler, betrag, Buchungsgrund.BUENDNIS_SPENDE)) {
            return false;
        }
        kasse.gutschreiben(buendnis, betrag, Buchungsgrund.BUENDNISKASSE_EINGANG);
        return true;
    }

    /**
     * Aus dem Buendnis in eine Stadtkasse - im Zug.
     *
     * @return {@code false}: die Buendniskasse reicht nicht
     */
    boolean anStadt(UUID buendnis, Parzelle stadt, long betrag) {
        Kasse.pruefeBetrag(betrag);
        // VOR dem Abbuchen: Eine Nicht-Stadt wuerfe erst bei der Gutschrift - im Speicherzug
        // waere das Geld dann vom Buendnis weg und nirgends angekommen.
        if (stadt == null || !stadt.istFreistadt()) {
            throw new IllegalArgumentException("Auszahlen nur in die Kasse einer Freistadt");
        }
        if (!kasse.abbuchen(buendnis, betrag, Buchungsgrund.BUENDNISKASSE_AUSGANG)) {
            return false;
        }
        stadtkasse.einzahlen(stadt, betrag, Buchungsgrund.STADTKASSE_VON_BUENDNIS);
        return true;
    }

    /**
     * DIE VERTEILUNG bei der Aufloesung - im Zug, mit allen Mitgliedern VOR dem Austragen.
     * Nach {@link #anteile}; danach ist die Buendniskasse leer. Wirft, wenn eine Buchung
     * scheitert oder eine Mitgliedsstadt keine Stadtzeile mehr hat - der Zug nimmt dann die
     * Aufloesung zurueck, und kein Geld verschwindet stumm.
     */
    void verteileImZug(UUID buendnis, List<Buendnisablage.Mitglied> mitglieder) {
        long stand = stand(buendnis);
        for (Map.Entry<UUID, Long> teil : anteile(stand, mitglieder).entrySet()) {
            Parzelle stadt = stadtZumKonto.apply(teil.getKey()).orElseThrow(
                    () -> new IllegalStateException("Mitgliedsstadt ohne Stadtzeile - die"
                            + " Buendniskasse wird nicht verteilt: Konto " + teil.getKey()));
            if (!anStadt(buendnis, stadt, teil.getValue())) {
                throw new IllegalStateException("Die Buendniskasse gab " + teil.getValue()
                        + " Mark nicht her: Konto " + buendnis);
            }
        }
    }

    /**
     * DIE REGEL der Verteilung [C40]: anteilig nach dem Eingezahlten, abgerundet; der Rest
     * aus dem Abrunden geht an die fuehrende Stadt. Hat niemand etwas eingezahlt (alles kam
     * privat oder vor dem Eintritt der heutigen Mitglieder), zu gleichen Teilen. Eine Stadt,
     * die vorher ausgetreten ist, steht nicht mehr in der Liste - sie bekommt nichts.
     *
     * @return Stadtkonto -> Betrag, nur Betraege ueber 0, in der Reihenfolge der Mitglieder;
     *         die Summe ist genau {@code stand}
     */
    public static Map<UUID, Long> anteile(long stand, List<Buendnisablage.Mitglied> mitglieder) {
        Map<UUID, Long> teile = new LinkedHashMap<>();
        if (stand <= 0L || mitglieder == null || mitglieder.isEmpty()) {
            return teile;
        }
        BigInteger summe = BigInteger.ZERO;
        for (Buendnisablage.Mitglied m : mitglieder) {
            summe = summe.add(BigInteger.valueOf(m.eingezahlt()));
        }
        long verteilt = 0L;
        for (Buendnisablage.Mitglied m : mitglieder) {
            long teil = summe.signum() == 0 ? stand / mitglieder.size()
                    : BigInteger.valueOf(stand).multiply(BigInteger.valueOf(m.eingezahlt()))
                            .divide(summe).longValueExact();
            teile.merge(m.stadt(), teil, Long::sum);
            verteilt += teil;
        }
        UUID fuehrung = mitglieder.stream().filter(Buendnisablage.Mitglied::fuehrt)
                .map(Buendnisablage.Mitglied::stadt).findFirst()
                .orElse(mitglieder.get(0).stadt());
        teile.merge(fuehrung, stand - verteilt, Long::sum);
        teile.values().removeIf(b -> b <= 0L);
        return teile;
    }
}
