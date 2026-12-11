package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Wo die gekaufte Kosmetik liegt und welche davon angelegt ist - der Vertrag, den beide
 * Umsetzungen halten (Plan 15 Zeile 18a; Tabellen {@code kosmetik_besitz} und
 * {@code kosmetik_auswahl}).
 *
 * <p><b>Besitz ist nicht dasselbe wie Auswahl.</b> Gekauftes bleibt gekauft; angelegt ist
 * je Traeger und Art hoechstens ein Posten, und nur einer, den der Traeger besitzt. In
 * MariaDB halten das zwei Primaerschluessel und ein Fremdschluessel, im Arbeitsspeicher
 * bildet {@link SpeicherKosmetik} dieselben Regeln von Hand nach. Weil
 * {@code KosmetikVertrag} beide Fassungen prueft, ist das kein doppelter Riegel, sondern
 * dieselbe Regel an zwei Orten, die sich gegenseitig nicht verdecken.
 *
 * <p>Sechs Zusagen:
 *
 * <ol>
 *   <li><b>Je Traeger, Art und Posten hoechstens EIN Stueck.</b> {@link #erwirb} ist der
 *       Griff: Ein zweites gibt {@code false} und aendert nichts - weder den Preis noch
 *       den Zahler noch den Zeitpunkt des ersten. Das ist der eine Riegel gegen einen
 *       Doppelkauf, auch wenn zwei Server dieselbe Datenbank benutzen. Der Kauf greift
 *       darum ZUERST und bucht erst danach ab.</li>
 *   <li><b>Angelegt wird nur, was der Traeger besitzt</b>, und zwar unter derselben Art.
 *       {@link #waehle} ohne Besitz gibt {@code false} und laesst eine vorhandene Auswahl
 *       stehen. Ein zweites {@code waehle} derselben Art ersetzt die erste; andere Arten
 *       bleiben.</li>
 *   <li><b>Eine Ruecknahme nimmt die Auswahl mit</b> - aber nur, wenn GENAU dieser
 *       Posten angelegt war. Ein anderer angelegter Posten derselben Art bleibt
 *       angelegt.</li>
 *   <li><b>Abgelegt wird nur, was GENAU so angelegt ist.</b> {@link #legeAb} mit einem
 *       anderen Posten gibt {@code false} und aendert nichts. Sonst naehme ein veralteter
 *       Befehl einen Titel ab, den der Spieler inzwischen gewechselt hat.</li>
 *   <li><b>{@link #beendeStadt} raeumt nur die Stadtarten.</b> Welche das sind, sagt
 *       {@link Kosmetikart#traeger()} und keine Liste hier. Spielerarten desselben
 *       Traegers bleiben stehen - die Ablage verlaesst sich nicht darauf, dass eine Kasse
 *       nie einen Titel traegt.</li>
 *   <li><b>Die Ablage kennt weder Uhr noch Einstellungsdatei.</b> Jeder Zeitpunkt kommt
 *       im {@link Kosmetikstueck} herein. Ein Posten, den die Datei nicht mehr kennt,
 *       bleibt Besitz und bleibt angelegt; ob er zu SEHEN ist, entscheidet der Leser.
 *       Wer ihn wieder in die Datei schreibt, findet ihn unveraendert vor.</li>
 * </ol>
 *
 * <p><b>Kein Zwischenspeicher davor:</b> Gelesen wird beim Beitritt, beim Kauf und einmal
 * je Takt fuer die Karte. Eine gemerkte Auswahl waere eine zweite Wahrheit darueber, was
 * ein Spieler gerade traegt.
 */
public interface Kosmetikablage {

    /**
     * Was dieser Traeger besitzt - geordnet nach Art in der Reihenfolge der Aufzaehlung,
     * innerhalb einer Art nach Posten.
     *
     * <p>Die Ordnung macht {@link #geordnet} und nicht die Datenbank: Die Spalte sortiert
     * nach ihrer Vergleichsregel, und die waere eine zweite Vorstellung von Reihenfolge.
     *
     * @return eine leere Liste fuer einen Traeger, von dem die Ablage nichts weiss
     */
    List<Kosmetikstueck> besitz(UUID traeger);

    /**
     * Was dieser Spieler BEZAHLT hat - unter jedem Traeger, also auch fuer seine Staedte
     * [37d]. Geordnet wie {@link #besitz}.
     *
     * <p>Fuer die Regel "ein Name wird nie zweimal bezahlt" ueber einen Artwechsel
     * zwischen Spieler und Stadt hinweg: Dann liegt der alte Besitz bei einem ANDEREN
     * Traeger, und {@link #besitz} des heutigen saehe ihn nicht.
     *
     * @return eine leere Liste fuer einen Zahler, von dem die Ablage nichts weiss
     */
    List<Kosmetikstueck> bezahltVon(UUID zahler);

    /** Je Art der angelegte Posten dieses Traegers - leer, wenn er nichts angelegt hat. */
    Map<Kosmetikart, String> auswahl(UUID traeger);

    /**
     * Die angelegten Posten ALLER Traeger, aber nur dieser Arten - in einer Abfrage, fuer
     * die Karte.
     *
     * <p>Ein Traeger, der von diesen Arten nichts angelegt hat, kommt gar nicht vor. Die
     * Reihenfolge der Traeger ist nicht zugesagt; gelesen wird je Traeger.
     */
    Map<UUID, Map<Kosmetikart, String>> auswahlAller(Set<Kosmetikart> arten);

    /**
     * Legt das Stueck an - der Griff vor der Abbuchung.
     *
     * @return {@code true}, wenn der Traeger diesen Posten unter dieser Art bis eben nicht
     *         besass; {@code false}, wenn doch - dann ist nichts geaendert
     * @throws IllegalStateException wenn die Ablage gestoert ist - dann ist UNGEWISS, ob
     *                               das Stueck angelegt wurde: Die Zeile kann auf dem
     *                               Server schon festgeschrieben sein, bevor die Antwort
     *                               verloren geht. Im Zweifel besitzt der Traeger es
     *                               ohne Zahlung, denn der Kauf bucht nach einem Wurf
     *                               nicht ab
     */
    boolean erwirb(Kosmetikstueck stueck);

    /**
     * Nimmt das Stueck zurueck, samt seiner Auswahl, wenn es angelegt war.
     *
     * @return {@code true}, wenn der Traeger es besass
     */
    boolean nimmZurueck(UUID traeger, Kosmetikart art, String posten);

    /**
     * Legt den Posten an und ersetzt dabei einen anderen derselben Art.
     *
     * @return {@code true}, wenn der Posten jetzt angelegt ist; {@code false}, wenn der
     *         Traeger ihn unter dieser Art nicht besitzt - dann ist nichts geaendert
     */
    boolean waehle(UUID traeger, Kosmetikart art, String posten);

    /**
     * Legt den Posten ab - nur, wenn GENAU dieser angelegt ist.
     *
     * @return {@code true}, wenn er angelegt war; sonst ist nichts geaendert
     */
    boolean legeAb(UUID traeger, Kosmetikart art, String posten);

    /**
     * Raeumt die Stadtkosmetik dieser Kasse - Besitz samt Auswahl.
     *
     * @return wie viele Stuecke geraeumt wurden
     */
    int beendeStadt(UUID kasse);

    /**
     * Je Art und Posten, bei wie vielen Traegern er angelegt ist - fuer die Berichtzeile
     * ueber Posten, die die Datei nicht mehr kennt oder unter einer anderen Art fuehrt.
     *
     * <p><b>Nach Art UND Posten</b>, wie der Schluessel des Besitzes: Steht derselbe Name
     * unter zwei Arten, sind das zwei Zaehlungen. Nur nach dem Namen gezaehlt, saehe der
     * Bericht einen Posten, dessen Art der Betreiber geaendert hat, als "bekannt" - und die
     * bezahlte Ware waere unsichtbar, ohne dass eine Zeile es sagt.
     *
     * <p>Die Arten in der Reihenfolge der Aufzaehlung, je Art die Posten alphabetisch. Eine
     * Art oder ein Posten, den niemand angelegt hat, kommt nicht vor.
     */
    Map<Kosmetikart, Map<String, Integer>> angelegtJePosten();

    /**
     * Die eine Ordnung von {@link #besitz} - beide Umsetzungen geben ihre Liste hier
     * hindurch.
     */
    static List<Kosmetikstueck> geordnet(Collection<Kosmetikstueck> stuecke) {
        List<Kosmetikstueck> liste = new ArrayList<>(stuecke);
        liste.sort(Comparator.comparing(Kosmetikstueck::art)
                .thenComparing(Kosmetikstueck::posten));
        return List.copyOf(liste);
    }

    /** Die eine Pruefung, die beide Umsetzungen beim Lesen je Traeger machen. */
    static void pruefePflichten(UUID traeger) {
        if (traeger == null) {
            throw new IllegalArgumentException("Ohne Traeger gibt es nichts zu lesen"
                    + " und nichts zu raeumen");
        }
    }

    /**
     * Die eine Pruefung, die beide Umsetzungen vor {@link #nimmZurueck}, {@link #waehle}
     * und {@link #legeAb} machen.
     *
     * <p>Der Posten muss ein brauchbarer Schluessel sein und nicht nur vorhanden: Die
     * Datenbank faende zu {@code "Titel-A"} die Zeile {@code "titel-a"}, der
     * Arbeitsspeicher nicht. Ein Wort, das kein Posten sein kann, ist darum in beiden
     * Fassungen ein Fehler des Aufrufers.
     */
    static void pruefePflichten(UUID traeger, Kosmetikart art, String posten) {
        if (traeger == null || art == null || !Muenzwerte.brauchbarerSchluessel(posten)) {
            throw new IllegalArgumentException("Traeger, Art und ein brauchbarer"
                    + " Postenschluessel sind Pflicht: " + posten);
        }
    }

    /**
     * Die eine Pruefung, die beide Umsetzungen vor {@link #auswahlAller} machen.
     *
     * <p>Durchgezaehlt und nicht mit {@code contains(null)} gefragt: Eine unveraenderliche
     * Menge wirft auf diese Frage, statt sie zu beantworten.
     */
    static void pruefePflichten(Set<Kosmetikart> arten) {
        if (arten == null) {
            throw new IllegalArgumentException("Ohne Arten gibt es nichts zu lesen");
        }
        for (Kosmetikart art : arten) {
            if (art == null) {
                throw new IllegalArgumentException("Eine Art ohne Namen gibt es nicht");
            }
        }
    }

    /** Die eine Pruefung, die beide Umsetzungen vor {@link #erwirb} machen. */
    static void pruefePflichten(Kosmetikstueck stueck) {
        if (stueck == null) {
            throw new IllegalArgumentException("Ohne Stueck gibt es nichts zu erwerben");
        }
    }

    /**
     * Die eine Ordnung von {@link #angelegtJePosten} - beide Umsetzungen geben ihre
     * Zaehlung hier hindurch: die Arten in der Folge der Aufzaehlung, je Art die Posten
     * alphabetisch, und nichts davon veraenderbar.
     *
     * <p>Geordnet hier und nicht mit {@code ORDER BY}: Die Spalte ordnete nach ihrer
     * eigenen Vergleichsregel, und eine Gruppierung sortiert ohnehin schon - eine Zusage
     * dort waere unpruefbar.
     */
    static Map<Kosmetikart, Map<String, Integer>> geordnetGezaehlt(
            Map<Kosmetikart, ? extends Map<String, Integer>> zaehlung) {
        Map<Kosmetikart, Map<String, Integer>> geordnet = new EnumMap<>(Kosmetikart.class);
        zaehlung.forEach((art, jePosten) -> geordnet.put(art,
                Collections.unmodifiableMap(new TreeMap<>(jePosten))));
        return Collections.unmodifiableMap(geordnet);
    }
}
