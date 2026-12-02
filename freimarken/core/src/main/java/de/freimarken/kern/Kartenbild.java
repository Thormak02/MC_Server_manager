package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Was von den Freistaedten auf der Karte steht - reine Rechnung, ohne BlueMap und ohne
 * Bukkit [Plan 15 Zeile 18a, K7].
 *
 * <p>Die Karte selbst ({@code paper/Stadtkarte}) schreibt nur noch hin, was hier
 * herauskommt. So ist jede Entscheidung - welche Stadt, welche Flaeche, welche Farbe,
 * welches Banner - ohne Server pruefbar, und die eine Klasse mit BlueMap bleibt eine Naht.
 */
public final class Kartenbild {

    private Kartenbild() {
    }

    /**
     * Je gezeigter Stadt eine Marke, in der Reihenfolge der Liste.
     *
     * <p><b>Nur AKTIVE Staedte.</b> Eine verfallene Stadt hat ihren Schmuck mit dem Verfall
     * verloren (Entscheidung 3), und eine Flaeche in der Vorgabefarbe fuer eine Stadt, in
     * der niemand baut, laedt niemanden ein. Sie erscheint wieder, sobald ihr Besitzer sie
     * weckt - im naechsten Takt.
     *
     * <p><b>Die Flaeche endet an der FELDKANTE</b> und nicht am Anfang des naechsten Feldes:
     * Dazwischen liegen die eigene Barriere, die Leere und die Westwand der Nachbarin
     * ({@link Stadtfeldplan}). Ein Rechteck bis {@code feldAnfang(n + 1)} malte die Stadt
     * ueber die Leere bis an die Wand der naechsten.
     *
     * <p><b>Farbe und Banner fragen dieselbe Regel wie der Name eines Spielers</b>
     * ({@link Namensbild#gezeigt}): Ein angelegter Posten, den die Datei nicht mehr kennt
     * oder unter einer anderen Art fuehrt, wird nicht gezeigt - die Stadt hat ihn weiter.
     * Zwei Antworten auf "wird das gezeigt?" liefen auseinander, und der Bericht ueber
     * verwaiste Auswahlen nennte einen Posten, den die Karte zeigt.
     *
     * @param staedte      die Staedte der Welt, aus dem Freistadtbuch
     * @param stadtauswahl was jede Stadtkasse angelegt hat - EINE Abfrage fuer alle
     * @param buerger      wie viele Stadtbuerger eine Stadt hat; gefragt nur fuer aktive
     * @param werte        die geltende Kosmetik - Posten und Kartenwerte
     * @param plan         der Feldplan der Welt
     */
    public static List<Stadtmarke> marken(List<Parzelle> staedte,
                                          Map<UUID, Map<Kosmetikart, String>> stadtauswahl,
                                          Function<Parzelle, Integer> buerger,
                                          Kosmetikwerte werte, Stadtfeldplan plan) {
        List<Stadtmarke> marken = new ArrayList<>();
        for (Parzelle stadt : staedte) {
            if (stadt.zustand() != Zustand.AKTIV) {
                continue;
            }
            Map<Kosmetikart, String> auswahl =
                    stadtauswahl.getOrDefault(stadt.kasse(), Map.of());
            // Die Umwandlung ohne eigene Typfrage: Ein Posten traegt immer das Merkmal
            // seiner Art (Riegel im Kosmetikposten), und gezeigt hat die Art schon
            // verglichen. Eine zweite Frage hier waere ein Riegel, den keine Probe
            // erreicht.
            String flaeche = Namensbild.gezeigt(Kosmetikart.KARTENFARBE,
                            auswahl.get(Kosmetikart.KARTENFARBE), werte)
                    .map(posten -> ((Kosmetikposten.Kartenfarbe) posten.merkmal()).farbe())
                    .orElse(werte.karte().vorgabefarbe());
            Optional<Kosmetikposten.Stadtbanner> banner = Namensbild.gezeigt(
                            Kosmetikart.STADTBANNER, auswahl.get(Kosmetikart.STADTBANNER),
                            werte)
                    .map(posten -> (Kosmetikposten.Stadtbanner) posten.merkmal());
            int zahl = buerger.apply(stadt);
            int x1 = plan.feldAnfang(stadt.x());
            int z1 = plan.feldAnfang(stadt.z());
            marken.add(new Stadtmarke(stadt.kasse(), stadt.name(), x1, z1,
                    x1 + plan.feldKante(), z1 + plan.feldKante(),
                    plan.feldMitte(stadt.x()), plan.feldMitte(stadt.z()), flaeche, banner,
                    zahl));
        }
        return List.copyOf(marken);
    }
}
