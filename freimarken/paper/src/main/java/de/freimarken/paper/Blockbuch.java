package de.freimarken.paper;

import de.freimarken.kern.Blockbuchablage;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Blockzeile;
import de.freimarken.kern.Truhenbuchablage;
import de.freimarken.kern.Truhenzeile;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.inventory.ItemStack;

/**
 * Sammelt Blockzeilen und schreibt sie gesammelt - nie im Ereignis.
 *
 * <p><b>Im Ereignis wird nur gesammelt.</b> Keine Netzrunde, kein Datenbankschreibzug,
 * kein zweiter Faden - dieselbe Regel, die sich dieses Projekt bei {@link Verdienstbuch}
 * gegeben hat, und beim Blockbuch ist sie noch zwingender: Zwanzig Spieler im Tagebau sind
 * ohne Weiteres mehrere hundert Bloecke je Sekunde, und jeder einzelne waere ein
 * {@code INSERT} mit zwei Netzrunden auf der EINEN Verbindung, die die Datenschicht haelt
 * - im Hauptfaden des Spielservers. Der Server stockte sichtbar, und zwar genau dann, wenn
 * viel passiert.
 *
 * <p><b>Ein Stapel und keine Warteschlange mit eigenem Faden.</b> Ein zweiter Faden
 * committete auf derselben Verbindung die halbe Transaktion des Hauptfadens mit -
 * dieselbe Begruendung, die {@link Spielzeitwache} ausbuchstabiert.
 *
 * <p><b>Was nicht geschrieben werden kann, wird verworfen - laut.</b> Das ist die
 * wichtigste Entscheidung dieser Klasse. Faellt die Datenbank aus, waechst der Stapel
 * sonst unbegrenzt, bis dem Server der Arbeitsspeicher ausgeht: aus einem Netzfehler
 * wuerde ein Serverabsturz. Die andere Richtung - Bloecke verweigern, solange nicht
 * geschrieben werden kann - waere ein Spielserver, den ein Netzfehler anhaelt, und das
 * fuer ein Buch, das in diesem Augenblick niemand liest. Ein Protokoll ist kein Geld:
 * {@link Blockbuchablage} sagt darum ausdruecklich NICHT zu, dass jede Tat darin steht.
 */
final class Blockbuch {

    /**
     * Wie viele Zeilen der Stapel hoechstens haelt.
     *
     * <p>Gemessen begruendet: Ein Spieler baut mit Effizienz V etwa zwanzig Bloecke je
     * Sekunde ab, zwanzig Spieler also vierhundert. Der Takt schlaegt jede Sekunde, der
     * Stapel ist im Betrieb also dreistellig. Zwanzigtausend sind damit rund eine Minute
     * Vollbetrieb bei stehender Datenbank - lang genug, dass ein kurzer Netzaussetzer
     * nichts kostet, und kurz genug, dass kein Arbeitsspeicher volllaeuft.
     *
     * <p>Erreicht der Stapel die Grenze, wird er GANZ verworfen und nicht halb: Ein
     * halber Stapel hiesse, dass die Luecke im Buch nicht am Anfang des Ausfalls liegt,
     * sondern irgendwo mitten darin - und dann sieht eine Abfrage aus wie eine
     * vollstaendige Antwort, obwohl sie es nicht ist.
     */
    static final int HOECHSTER_STAPEL = 20_000;

    private final Blockbuchablage ablage;
    private final Logger protokoll;

    private final List<Blockzeile> stapel = new ArrayList<>();
    /** Das Truhenbuch [G42] - {@code null}, wenn nur Bloecke gesammelt werden. */
    private final Truhenbuchablage truhen;
    private final List<Truhenzeile> truhenstapel = new ArrayList<>();

    /**
     * Wie viele Zeilen seit dem letzten gelungenen Schreibzug verworfen wurden.
     *
     * <p>Gezaehlt, damit die Meldung die Zahl nennen kann - und nur EINE Meldung je
     * Ausfall: Eine Zeile je verworfenem Stapel fuellte bei stehender Datenbank das
     * Serverprotokoll im Minutentakt, und dann gehen die uebrigen Meldungen darin unter.
     */
    private long verworfen;

    Blockbuch(Blockbuchablage ablage, Logger protokoll) {
        this(ablage, null, protokoll);
    }

    /**
     * Mit Truhenbuch [12.12.2026, G42]: Behaelterzeilen kommen in denselben Takt wie die
     * Blockzeilen - ein Schreiben je Sekunde, nicht eines je Klick.
     */
    Blockbuch(Blockbuchablage ablage, Truhenbuchablage truhen, Logger protokoll) {
        this.truhen = truhen;
        if (ablage == null || protokoll == null) {
            throw new IllegalArgumentException("Ablage und Protokoll sind Pflicht");
        }
        this.ablage = ablage;
        this.protokoll = protokoll;
    }

    /**
     * Legt eine Zeile auf den Stapel.
     *
     * <p><b>Es wird NICHT mehr gefragt, ob diese Tat aufzuschreiben ist</b> - das hat die
     * {@link Blockwache} schon entschieden, bevor sie die Zeile gebaut hat. Zwei Stellen,
     * die dieselbe Weissliste fragen, laufen auseinander, und hier waere der Preis der
     * hoehere: Diese Methode laeuft je Block.
     */
    void merke(Blockzeile zeile) {
        if (zeile == null) {
            throw new IllegalArgumentException("Eine Zeile, die nichts ist, gehoert nicht"
                    + " ins Blockbuch");
        }
        if (stapel.size() >= HOECHSTER_STAPEL) {
            verworfen += stapel.size();
            stapel.clear();
            protokoll.warning("Das Blockbuch konnte seit einer Weile nicht schreiben und"
                    + " hat " + verworfen + " Zeilen verworfen. Der Spielserver laeuft"
                    + " weiter - ein Protokoll ist kein Geld -, aber das Buch hat jetzt"
                    + " eine Luecke. Der Grund steht in der Meldung davor; meist ist es"
                    + " die Datenbank.");
        }
        stapel.add(zeile);
    }

    /**
     * Merkt eine Behaelterzeile [G42]; ohne Truhenbuch tut es nichts. Dieselbe Obergrenze
     * wie beim Blockstapel: Kann lange nicht geschrieben werden, wird verworfen und gesagt.
     */
    void merke(Truhenzeile zeile) {
        if (zeile == null) {
            throw new IllegalArgumentException("Eine Zeile, die nichts ist, gehoert nicht"
                    + " ins Truhenbuch");
        }
        if (truhen == null) {
            return;
        }
        if (truhenstapel.size() >= HOECHSTER_STAPEL) {
            verworfen += truhenstapel.size();
            truhenstapel.clear();
            protokoll.warning("Das Truhenbuch konnte seit einer Weile nicht schreiben und"
                    + " hat Zeilen verworfen - das Buch hat jetzt eine Luecke.");
        }
        truhenstapel.add(zeile);
    }

    /** Schreibt die gesammelten Behaelterzeilen [G42]; gleiche Fehlerregel wie gibAb. */
    int gibTruhenAb() {
        if (truhen == null || truhenstapel.isEmpty()) {
            return 0;
        }
        List<Truhenzeile> abzugeben = List.copyOf(truhenstapel);
        truhenstapel.clear();
        try {
            return truhen.schreibe(abzugeben);
        } catch (RuntimeException fehler) {
            verworfen += abzugeben.size();
            protokoll.log(Level.FINE, "Truhenbuch nicht schreibbar - " + abzugeben.size()
                    + " Zeilen verworfen", fehler);
            return 0;
        }
    }

    /**
     * Schreibt den Stapel und leert ihn - gerufen vom Takt.
     *
     * <p>Faengt seinen eigenen Fehler: Der Takt laeuft im Hauptfaden, und ein Wurf von
     * hier landete als Stapelspur im Serverprotokoll, je Sekunde erneut, ohne dass ein
     * Mensch den Grund sieht. Geleert wird in JEDEM Fall - sonst waere der naechste
     * Schlag derselbe Fehlschlag mit einer Zeile mehr.
     *
     * @return wie viele Zeilen geschrieben wurden; 0 ist der Normalfall auf einem ruhigen
     *         Server
     */
    int gibAb() {
        gibTruhenAb();
        if (stapel.isEmpty()) {
            return 0;
        }
        List<Blockzeile> abzugeben = List.copyOf(stapel);
        stapel.clear();
        try {
            int geschrieben = ablage.schreibe(abzugeben);
            if (verworfen > 0L) {
                protokoll.info("Das Blockbuch schreibt wieder. Waehrend des Ausfalls sind"
                        + " " + verworfen + " Zeilen verloren gegangen.");
                verworfen = 0L;
            }
            return geschrieben;
        } catch (RuntimeException fehler) {
            verworfen += abzugeben.size();
            // FEINE Meldung und keine schwere: Der Spielserver laeuft weiter, und nichts
            // ist falsch - es fehlt etwas. Eine schwere Meldung je Sekunde machte das
            // Protokoll unlesbar, und die Zusammenfassung kommt, sobald es wieder geht.
            protokoll.log(Level.FINE, "Blockbuch nicht schreibbar - " + abzugeben.size()
                    + " Zeilen verworfen", fehler);
            return 0;
        }
    }

    /**
     * Vorsilbe der Ware einer Trichterzeile [A43n] - steht hinter {@code unsicher:}, damit
     * die Anzeige ohne neuen Satz "trichter/minecraft:..." zeigt.
     */
    static final String TRICHTER = "trichter/";

    /** Werkswert des Sammelfensters in Sekunden; 0 schaltet die Trichterzeilen ab. */
    static final int VORGABE_TRICHTER_SEKUNDEN = 60;

    /** Je Behaelter und Gestalt EINE Summe je Fenster [A43n, Variante A]. */
    private record Trichterposten(Blockort ort, ItemStack einzeln) {
    }

    private final Map<Trichterposten, Integer> trichter = new LinkedHashMap<>();
    private Instant trichterSeit;
    private int trichterSekunden = VORGABE_TRICHTER_SEKUNDEN;

    /** Das Sammelfenster aus {@code blockbuch.trichter-sammeln-sekunden} [A43n]. */
    void trichterSekunden(int sekunden) {
        this.trichterSekunden = Math.max(0, sekunden);
    }

    /** Ob Trichter, die aus Lagerbehaeltern saugen, ins Truhenbuch kommen [A43n]. */
    boolean trichterAn() {
        return truhen != null && trichterSekunden > 0;
    }

    /**
     * Ein Trichter hat aus diesem Lagerbehaelter gesaugt [A43n].
     *
     * <p>Nur gezaehlt - keine Gestalt (Base64) und keine Zeile je Ereignis: Das Ereignis
     * kommt bei jeder Sortieranlage mehrmals je Sekunde. Die Gestalt entsteht erst beim
     * Abschliessen, einmal je Posten.
     */
    void sammleTrichter(Instant jetzt, Blockort ort, ItemStack ware) {
        if (!trichterAn() || ware == null || ware.getAmount() < 1) {
            return;
        }
        Trichterposten posten = new Trichterposten(ort, ware.asOne());
        if (trichter.size() >= HOECHSTER_STAPEL && !trichter.containsKey(posten)) {
            return;
        }
        if (trichter.isEmpty()) {
            trichterSeit = jetzt;
        }
        trichter.merge(posten, ware.getAmount(), Integer::sum);
    }

    /**
     * Schliesst das Sammelfenster ab: je Posten EINE Entnahme-Zeile, Taeter
     * {@link Blockzeile#NIEMAND}, immer unsicher (Anzeige ja, Rueckweg nein) [A43n].
     *
     * <p>Aufgerufen vom Takt der Blockwache (nur wenn das Fenster um ist) und beim
     * Abschalten ({@code alles}) - sonst ginge das letzte Fenster verloren.
     *
     * @return wie viele Zeilen entstanden
     */
    int schliesseTrichter(Instant jetzt, boolean alles) {
        if (trichter.isEmpty()) {
            return 0;
        }
        if (!alles && jetzt.isBefore(trichterSeit.plus(Duration.ofSeconds(
                Math.max(1, trichterSekunden))))) {
            return 0;
        }
        int zeilen = 0;
        for (Map.Entry<Trichterposten, Integer> eintrag : trichter.entrySet()) {
            ItemStack ware = eintrag.getKey().einzeln();
            merke(Truhenzeile.neu(jetzt, Blockzeile.NIEMAND, eintrag.getKey().ort(),
                    Truhenzeile.unsicher(TRICHTER + ware.getType().getKey()),
                    Behaelterwache.gestalt(ware), -eintrag.getValue()));
            zeilen++;
        }
        trichter.clear();
        return zeilen;
    }

    /** Wie viele Zeilen auf dem Stapel liegen - fuer die Proben und fuer das Abschalten. */
    int imStapel() {
        return stapel.size();
    }

    /** Wie viele Zeilen seit dem letzten gelungenen Schreibzug verloren sind. */
    long verworfen() {
        return verworfen;
    }
}
