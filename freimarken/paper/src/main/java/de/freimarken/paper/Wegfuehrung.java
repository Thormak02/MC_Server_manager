package de.freimarken.paper;

import de.freimarken.kern.Rundgangsweg;
import de.freimarken.kern.Wegziel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * {@code /weg} - die Spur zu einem Ziel von ueberall her [06.12.2026].
 *
 * <p><b>Dieselbe Technik wie die {@link Rundgangsfuehrung}</b>: dieselbe {@code Hand}
 * (Partikel nur fuer diesen Spieler, Bossbar), derselbe Takt, dieselben Werte
 * ({@code rundgang.fuehrung}: vorschau-punkte, abstand-hoehe, abweichung). Der Unterschied
 * ist der Weg: Statt einer Punktliste fuer EINE Station laeuft die Spur durch einen
 * {@link de.freimarken.kern.Wegbaum} - vom naechsten Punkt aus der Kette nach. Gerechnet
 * ist alles vorher; hier wird nur gemessen.
 *
 * <p><b>Waehrend {@code /weg} laeuft, ruht die Rundgangsspur</b> ({@link
 * Rundgangsfuehrung#ruhe}) und kommt danach zurueck. Die Anzeige ist eine - dieselbe Hand
 * hat je Spieler nur eine Bossbar.
 *
 * <p><b>Nichts wird ueber den Neustart gemerkt</b>: Wer den Server verlaesst, verliert die
 * Spur. Verlaesst er Altfurt, endet sie still.
 */
final class Wegfuehrung implements Listener {

    /** Wie {@link #starte} ausging. */
    enum Start {
        /** Es gibt keine Wege. */
        KEINE,
        /** Das Ziel gibt es nicht. */
        UNBEKANNT,
        /** Er ist nicht in der Welt der Wege. */
        ANDERE_WELT,
        /** Er steht schon im Ziel - es lief nichts an. */
        SCHON_DA,
        /** Die Spur laeuft. */
        LOS
    }

    /** Was ein laufender Weg weiss. */
    private static final class Lauf {
        private final Player wer;
        private final Wegziel ziel;
        /** Der groesste Restweg bisher - die Grundlage des Balkens. */
        private int anfang;

        private Lauf(Player wer, Wegziel ziel) {
            this.wer = wer;
            this.ziel = ziel;
        }
    }

    private final Map<String, Wegziel> ziele;
    private final Fuehrungswerte werte;
    private final Supplier<? extends Collection<? extends Player>> anwesende;
    private final Sprache sprache;
    private final Rundgangsfuehrung.Hand hand;
    private final Rundgangsfuehrung rundgang;
    private final Logger protokoll;

    private final Map<UUID, Lauf> laeufe = new HashMap<>();
    private boolean gestoertGemeldet;

    /**
     * @param ziele     die Ziele in der Reihenfolge der Datei
     * @param anwesende die Spieler IN der Welt der Wege - {@code null}, wenn sie nicht
     *                  geladen ist
     * @param rundgang  die Fuehrung, deren Spur waehrenddessen ruht
     */
    Wegfuehrung(Map<String, Wegziel> ziele, Fuehrungswerte werte,
                Supplier<? extends Collection<? extends Player>> anwesende, Sprache sprache,
                Rundgangsfuehrung.Hand hand, Rundgangsfuehrung rundgang, Logger protokoll) {
        if (ziele == null || werte == null || sprache == null || hand == null
                || rundgang == null || protokoll == null) {
            throw new IllegalArgumentException("Die Wegfuehrung braucht Ziele, Werte,"
                    + " Sprache, Hand, Rundgang und Protokoll");
        }
        this.ziele = ziele;
        this.werte = werte;
        this.anwesende = anwesende;
        this.sprache = sprache;
        this.hand = hand;
        this.rundgang = rundgang;
        this.protokoll = protokoll;
    }

    /** Die Ziele in der Reihenfolge der Datei. */
    Collection<Wegziel> ziele() {
        return ziele.values();
    }

    /** Ob es ueberhaupt Wege gibt UND ihre Welt geladen ist. */
    boolean gibtEs() {
        return !ziele.isEmpty() && anwesende != null;
    }

    /** Alle wie viele Ticks der Zeitgeber schlaegt - der der Rundgangsfuehrung. */
    long taktTicks() {
        return werte.taktTicks();
    }

    /** Ob dieser Spieler gerade einen Weg geht. */
    boolean geht(Player wer) {
        return laeufe.containsKey(wer.getUniqueId());
    }

    /** Das Ziel zu diesem Wort - Gross- und Kleinschreibung gilt gleich. */
    Wegziel ziel(String eingabe) {
        return eingabe == null ? null : ziele.get(eingabe.toLowerCase(java.util.Locale.ROOT));
    }

    /** {@code /weg <ziel>}. */
    Start starte(Player wer, String eingabe) {
        if (!gibtEs()) {
            return Start.KEINE;
        }
        Wegziel ziel = ziel(eingabe);
        if (ziel == null) {
            return Start.UNBEKANNT;
        }
        if (!anwesende.get().contains(wer)) {
            return Start.ANDERE_WELT;
        }
        Location ort = wer.getLocation();
        if (ziel.angekommen(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ())) {
            // Stand er auf dem Weg zu einem anderen Ziel, endet der Weg: Er hat das gewaehlte
            // erreicht, und eine Spur zu dem alten wuerde ihn nun von dort wegfuehren.
            beende(wer);
            return Start.SCHON_DA;
        }
        // Neues Ziel ersetzt das alte; die Rundgangsspur ruht schon.
        laeufe.put(wer.getUniqueId(), new Lauf(wer, ziel));
        rundgang.ruhe(wer, true);
        return Start.LOS;
    }

    /** {@code /weg aus} - {@code true}, wenn etwas lief. */
    boolean beende(Player wer) {
        Lauf lauf = laeufe.remove(wer.getUniqueId());
        if (lauf == null) {
            return false;
        }
        hand.balkenWeg(wer);
        rundgang.ruhe(wer, false);
        return true;
    }

    /** Ein Schlag des Zeitgebers: Spur und Anzeige je Spieler mit einem Weg. */
    void imTakt() {
        if (laeufe.isEmpty()) {
            return;
        }
        boolean gestoert = false;
        Collection<? extends Player> da = anwesende == null ? List.<Player>of()
                : anwesende.get();
        for (Lauf lauf : new ArrayList<>(laeufe.values())) {
            try {
                if (!lauf.wer.isOnline() || !da.contains(lauf.wer)) {
                    // Aus Altfurt weg: still beenden, der Rundgang kehrt zurueck.
                    beende(lauf.wer);
                    continue;
                }
                zeige(lauf);
            } catch (RuntimeException fehler) {
                gestoert = true;
                if (!gestoertGemeldet) {
                    protokoll.warning("Die Wegfuehrung ist gestoert ("
                            + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                            + ").");
                    gestoertGemeldet = true;
                }
            }
        }
        if (!gestoert) {
            gestoertGemeldet = false;
        }
    }

    private void zeige(Lauf lauf) {
        Player wer = lauf.wer;
        Location ort = wer.getLocation();
        if (lauf.ziel.angekommen(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ())) {
            beende(wer);
            sprache.bau(WegSatz.ANGEKOMMEN, 1L, Einsatz.von("ziel", lauf.ziel.name()))
                    .forEach(wer::sendMessage);
            return;
        }
        Rundgangsweg.Spur spur = lauf.ziel.baum().spur(ort.getX(), ort.getY(), ort.getZ(),
                werte.vorschauPunkte(), werte.abweichung());
        List<Rundgangsweg.Ort> oben = new ArrayList<>(spur.orte().size());
        for (Rundgangsweg.Ort punkt : spur.orte()) {
            oben.add(new Rundgangsweg.Ort(punkt.x(), punkt.y() + werte.abstandHoehe(),
                    punkt.z()));
        }
        String farbe = lauf.ziel.farbe().orElse(null);
        if (farbe == null) {
            hand.spur(wer, oben);
        } else {
            hand.farbspur(wer, oben, farbe);
        }
        lauf.anfang = Math.max(lauf.anfang, spur.restweg());
        float anteil = lauf.anfang <= 0 ? 1f
                : 1f - (float) spur.restweg() / lauf.anfang;
        Component titel = balkentext(lauf.ziel, spur.restweg());
        if (farbe == null) {
            hand.balken(wer, titel, anteil);
        } else {
            hand.farbbalken(wer, titel, anteil, farbe);
        }
    }

    /** Die Zeile der Anzeige - "Weg - Kornmark - noch 85 m". */
    Component balkentext(Wegziel ziel, int rest) {
        return sprache.eineZeile(WegSatz.BALKEN, Einsatz.von("ziel", ziel.name())
                .mit("rest", rest));
    }

    /** Wer den Server verlaesst, verliert seinen Weg. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        vergiss(ereignis.getPlayer());
    }

    void vergiss(Player wer) {
        // Ohne ruhe(false): Die Rundgangsfuehrung vergisst ihn beim selben Ereignis selbst.
        if (laeufe.remove(wer.getUniqueId()) != null) {
            hand.balkenWeg(wer);
        }
    }

    /** Beim Abschalten: jede Anzeige weg. */
    void allesAus() {
        Iterator<Lauf> alle = laeufe.values().iterator();
        while (alle.hasNext()) {
            Lauf lauf = alle.next();
            hand.balkenWeg(lauf.wer);
            rundgang.ruhe(lauf.wer, false);
            alle.remove();
        }
    }
}
