package de.freimarken.paper;

import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsstation;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;

/**
 * Wer eine Station des Rundgangs betritt, erfaehrt, was man dort tut (Plan 10.2).
 *
 * <p>Plan 10.2 verlangt "ein Ort, kein Textfenster" - und darum haengt diese Wache am
 * SCHRITT und nicht an einem Befehl. Ein Spieler laeuft durch Altfurt, und die Stationen
 * erklaeren sich beim Betreten.
 *
 * <p><b>Dieselbe Bauart wie {@link Torwache}, Zeile fuer Zeile</b>, und die erste ist die
 * wichtigste: CraftBukkit feuert {@code PlayerMoveEvent} auch dann, wenn sich nur die
 * Blickrichtung um zehn Grad aendert - bei voellig unveraenderten Koordinaten.
 * {@code hasExplicitlyChangedBlock} sind drei Vergleiche und sortiert die ueberwaeltigende
 * Mehrheit der Ereignisse aus, bevor irgendetwas gerechnet wird. Danach die Welt: Die
 * Stationen stehen alle in einer, und ein Spieler in Kornmark braucht die Quader nicht
 * durchsucht zu bekommen.
 *
 * <p><b>Die DRITTE Bewegungswache des Projekts</b> - nach {@link Torwache} (Eintritt in
 * einen Quader) und {@link Aufwaermzeit} (Austritt). Eine eigene und nicht in der
 * Torwache mit: Jene entscheidet ueber eine REISE, diese ueber eine Auskunft, und ein
 * Torquader ist kein Stationsbereich. Zusammengelegt haette die Torwache zwei Aufgaben
 * und zwei Quaderlisten, und ein Umbau an der Reise fasste den Rundgang mit an.
 *
 * <p><b>Angemeldet wird sie nur, wenn es Stationen GIBT</b> - dieselbe Entscheidung wie
 * bei der Torwache ({@code if hatTore()}). Ab Werk gibt es keine; dann hoert hier niemand
 * zu, und kein Schritt kostet etwas.
 *
 * <p><b>Der haeufigste Fall ist der billigste.</b> Ein Spieler laeuft durch dieselben
 * Gebaeude immer wieder - {@code Rundgang.betreten} antwortet dann
 * {@code SCHON_GESEHEN}, und es wird nichts gesendet und nichts geschrieben. Gelesen wird
 * dafuer eine Zeile aus der Ablage, und das ist der Preis dieser Wache: eine Abfrage auf
 * den Hauptschluessel, aber nur solange der Spieler wirklich in einem Bereich steht.
 */
final class Rundgangswache implements Listener {

    private final Rundgang rundgang;
    private final World welt;
    private final Sprache sprache;

    /**
     * Die Fuehrung [05.12.2026] - sie erfaehrt JEDEN Schritt in eine Station, damit die
     * Spur sofort zur naechsten zeigt, und sie sagt, ob eine neue Runde die Station noch
     * einmal erzaehlen laesst. Pflicht und nicht {@code null}-erlaubt: Ein vergessener
     * Aufruf liesse die Spur stumm auf eine erreichte Station zeigen.
     */
    private final Rundgangsfuehrung fuehrung;

    /**
     * @param welt die Welt, in der die Stationen liegen - darf {@code null} sein, wenn es
     *             keine Stationen gibt. Dann wird diese Wache ohnehin nicht angemeldet
     */
    Rundgangswache(Rundgang rundgang, World welt, Sprache sprache,
                   Rundgangsfuehrung fuehrung) {
        if (rundgang == null || sprache == null || fuehrung == null) {
            throw new IllegalArgumentException("Die Rundgangswache braucht den Rundgang,"
                    + " Sprache und die Fuehrung");
        }
        this.rundgang = rundgang;
        this.welt = welt;
        this.sprache = sprache;
        this.fuehrung = fuehrung;
    }

    /** Ob es ueberhaupt eine Station gibt - sonst braucht sich der Zuhoerer nicht
     * anzumelden. */
    boolean hatStationen() {
        return rundgang.gibtEs() && welt != null;
    }

    @EventHandler(ignoreCancelled = true)
    public void beimSchritt(PlayerMoveEvent ereignis) {
        if (!ereignis.hasExplicitlyChangedBlock()) {
            return;
        }
        Location zu = ereignis.getTo();
        if (welt == null || !welt.equals(zu.getWorld())) {
            return;
        }
        Rundgangsstation station = rundgang.verzeichnis()
                .anDemOrt(zu.getBlockX(), zu.getBlockY(), zu.getBlockZ());
        if (station == null) {
            return;
        }
        melde(ereignis.getPlayer(), station);
    }

    /**
     * Traegt die Station ein und sendet, was daraus wurde.
     *
     * <p>Die Entscheidung liegt in {@link Rundgang#betreten} und nicht hier: Ob eine
     * Station neu ist und ob sie die letzte war, ist eine Rechnung ueber Ablage und
     * Verzeichnis - und die laeuft ohne Server.
     *
     * <p>Paketweit sichtbar fuer die Nahtprobe: Sie haelt, dass die Fuehrung JEDEN Schritt
     * erfaehrt - ohne diesen Aufruf zeigte die Spur weiter auf die erreichte Station.
     */
    void melde(Player wer, Rundgangsstation station) {
        Rundgang.Bescheid bescheid = rundgang.betreten(wer.getUniqueId(),
                station.schluessel());
        // DIE FUEHRUNG ERFAEHRT ES IMMER, auch bei SCHON_GESEHEN: Sie fuehrt womoeglich
        // eine neue Runde, in der diese Station noch offen ist.
        boolean nochmal = fuehrung.betreten(wer, station);
        // Ob eine Spur kommt - sonst darf kein Satz "folge der Spur" sagen.
        boolean mitSpur = fuehrung.laeuft() && !fuehrung.istAus(wer);
        if (bescheid != Rundgang.Bescheid.SCHON_GESEHEN) {
            // Zum ersten Mal hier. Der Abschluss kommt genau hier und genau einmal - AUCH
            // mitten in einer Runde, und dann geht der Weg danach weiter.
            //
            // DIE ZAHL: In einer Runde die der Runde (nochmal heisst hier: er geht eine,
            // und die Station ist darin neu), sonst die der Ablage, denn an ihr haengt
            // der Rang. Gemischt sprang die Kopfzeile von Station zu Station hin und her.
            int gesehen = nochmal ? fuehrung.erledigt(wer)
                    : rundgang.gesehen(wer.getUniqueId());
            sende(wer, zeilen(station, gesehen,
                    bescheid == Rundgang.Bescheid.ABGESCHLOSSEN
                            ? RundgangSatz.ABGESCHLOSSEN : null,
                    fuehrung.naechste(wer), mitSpur));
            return;
        }
        if (nochmal) {
            // Eine neue Runde (/rundgang neu): Die Station erzaehlt noch einmal, und der
            // Fortschritt ist der der Runde. Ihr Ende ist nur dann "noch einmal
            // geschafft", wenn der Abschluss nicht in dieser Runde fiel.
            Rundgangsstation naechste = fuehrung.naechste(wer);
            RundgangSatz schluss = null;
            if (naechste == null) {
                schluss = fuehrung.rundeVorAbschluss(wer) ? RundgangSatz.RUNDE_ENDE
                        : RundgangSatz.RUNDE_FERTIG;
            }
            sende(wer, zeilen(station, fuehrung.erledigt(wer), schluss, naechste,
                    mitSpur));
        }
        // Sonst der haeufigste Fall: nichts senden, nichts schreiben.
    }

    /**
     * Was ein Spieler beim ersten Betreten liest.
     *
     * <p>Paketweit sichtbar, damit die Probe sie ohne Server bauen kann - dieselbe Form
     * wie bei {@link HilfeBefehle#zeilen}.
     *
     * <p>Jede Zeile ueber {@code bau} und nicht ueber {@code eineZeile}: Der Stationstext
     * DARF mehrzeilig sein, und eine Umbruchmarke in der Kopfzeile waere sonst ein Wurf
     * mitten im Schritt eines Spielers.
     *
     * @param schluss  der Schlusssatz - Abschluss oder Ende der Runde -, {@code null}: keiner
     * @param naechste wohin es weitergeht - {@code null}: nirgends
     * @param mitSpur  ob eine Spur dorthin zeigt; sonst nennt der Hinweis nur den Namen
     */
    List<Component> zeilen(Rundgangsstation station, int gesehen, RundgangSatz schluss,
                           Rundgangsstation naechste, boolean mitSpur) {
        List<Component> zeilen = new ArrayList<>();
        // ZAEHLZAHL 1 und nicht die Zahl der gesehenen Stationen: Jene gehoert in den
        // EINSATZ ({gesehen}), und die Zaehlzahl waehlt bei Art.GEZAEHLT zwischen Einzahl
        // und Mehrzahl - dieser Satz ist keine. Mit der falschen Zahl stuende derselbe
        // Satz in der Bildtafel unter einem Schluessel, den es nicht gibt.
        zeilen.addAll(sprache.bau(RundgangSatz.STATION, 1L,
                Einsatz.von("station", sprache.wort(
                                new Stationssatz(station.schluessel(),
                                        Stationssatz.Teil.NAME), Einsatz.keine()))
                        .mit("gesehen", gesehen)
                        .mit("alle", rundgang.stationen())));
        zeilen.addAll(sprache.bau(new Stationssatz(station.schluessel(),
                Stationssatz.Teil.TEXT), 1L, Einsatz.keine()));
        if (schluss != null) {
            zeilen.addAll(sprache.bau(schluss, 1L, Einsatz.keine()));
        }
        if (naechste != null) {
            // DER HINWEIS AUF DIE NAECHSTE STATION [05.12.2026]: Ein Neuling soll nach
            // jeder Station wissen, wohin es weitergeht - die Spur zeigt den Weg, dieser
            // Satz den Namen. Unabhaengig vom Schluss: Faellt der Abschluss mitten in eine
            // Runde, fuehrt die Spur danach weiter.
            zeilen.addAll(sprache.bau(mitSpur ? RundgangSatz.WEITER
                    : RundgangSatz.WEITER_OHNE_SPUR, 1L, Einsatz.von("station",
                    sprache.wort(new Stationssatz(naechste.schluessel(),
                            Stationssatz.Teil.NAME), Einsatz.keine()))));
        }
        return List.copyOf(zeilen);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Player wer, List<Component> zeilen) {
        zeilen.forEach(wer::sendMessage);
    }
}
