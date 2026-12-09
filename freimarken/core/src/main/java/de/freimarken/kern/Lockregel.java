package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Welche Tiere ein Lockruf ruft [08.12.2026, J4b, Jaeger Stufe 3] - ohne Bukkit, voll
 * pruefbar. Die Bukkit-Seite liest je Wesen die Merkmale und laesst die Tiere danach nur
 * per Pfadsuche laufen.
 *
 * <p>Nie gerufen: ein Haustier (gezaehmt, benannt oder angeleint - die EINE Frage der
 * Verdienstwache), ein Tier in einem Fahrzeug, eine Leihgabe, eine Ortsfigur, eine andere
 * Art, und ein Tier an einem Ort, an dem er nicht bauen duerfte (dieselbe Frage wie beim
 * Anleinen - fremde Staelle bleiben zu).
 */
public final class Lockregel {

    private Lockregel() {
    }

    /**
     * Ein Wesen im Umkreis.
     *
     * @param wesen    das Wesen selbst (fuer die Bukkit-Seite)
     * @param art      der Name seiner Art, klein ({@code cow})
     * @param haustier gezaehmt, benannt oder angeleint
     * @param fahrzeug ob es in einem Fahrzeug sitzt
     * @param leihgabe ob es eine Leihgabe des Plugins ist
     * @param figur    ob es eine Ortsfigur ist
     * @param abstand  das Quadrat des Abstands zum Rufer
     */
    public record Tier<T>(T wesen, String art, boolean haustier, boolean fahrzeug,
                          boolean leihgabe, boolean figur, double abstand) {
    }

    /**
     * Die gerufenen Tiere: nur die Art, nur die erlaubten, die naechsten zuerst, hoechstens
     * {@code hoechstens}. {@code darf} wird nur fuer die uebrigen gefragt und nur, bis die
     * Zahl voll ist (die Bauwache ist die teuerste Frage).
     *
     * @param erlaubt die Tierliste der Datei - eine Art ausserhalb ruft nichts
     */
    public static <T> List<T> auswahl(List<Tier<T>> tiere, String art, List<String> erlaubt,
                                      int hoechstens, Predicate<Tier<T>> darf) {
        List<T> gerufen = new ArrayList<>();
        if (art == null || erlaubt == null || !erlaubt.contains(art) || hoechstens < 1) {
            return gerufen;
        }
        List<Tier<T>> sortiert = new ArrayList<>();
        for (Tier<T> t : tiere) {
            if (art.equals(t.art()) && !t.haustier() && !t.fahrzeug() && !t.leihgabe()
                    && !t.figur()) {
                sortiert.add(t);
            }
        }
        sortiert.sort(Comparator.comparingDouble(Tier::abstand));
        for (Tier<T> t : sortiert) {
            if (gerufen.size() >= hoechstens) {
                break;
            }
            if (darf.test(t)) {
                gerufen.add(t.wesen());
            }
        }
        return gerufen;
    }

    /** Ab diesem Abstand (Quadrat, 3 Bloecke) ist ein Tier angekommen und bleibt stehen. */
    public static final double ANGEKOMMEN = 9.0;

    /** Die Laufgeschwindigkeit aus {@code tempo-prozent} (100 = normal). */
    public static double tempo(int prozent) {
        return prozent / 100.0;
    }
}
