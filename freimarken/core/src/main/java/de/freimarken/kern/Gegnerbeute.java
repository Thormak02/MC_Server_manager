package de.freimarken.kern;

import de.freimarken.kern.Gegnerwerte.Beutetabelle;
import de.freimarken.kern.Gegnerwerte.Beutezeile;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * DER BEUTEWURF [12.12.2026, Q45]: je berechtigtem Teilnehmer (einer je Adressgruppe)
 * {@code wuerfe} Wuerfe aus der Tabelle - PERSOENLICH, nichts liegt am Boden. Der Zufall
 * kommt herein ({@code zufall.applyAsInt(n)} gibt 0 bis n-1), damit die Probe ihn setzt.
 */
public final class Gegnerbeute {

    private Gegnerbeute() {
    }

    /** Ein Fund: Gegenstand, Menge, Anzeigename (leer = Vanilla), Verzauberungen. */
    public record Fund(Beutezeile zeile, int menge) {
    }

    /** Wirft die Tabelle - leer, wenn sie fehlt oder nichts traf. */
    public static List<Fund> wirf(Beutetabelle tabelle, IntUnaryOperator zufall) {
        List<Fund> funde = new ArrayList<>();
        if (tabelle == null || tabelle.zeilen().isEmpty()) {
            return funde;
        }
        int summe = tabelle.zeilen().stream().mapToInt(Beutezeile::gewicht).sum();
        if (summe <= 0) {
            return funde;
        }
        for (int wurf = 0; wurf < tabelle.wuerfe(); wurf++) {
            int treffer = zufall.applyAsInt(summe);
            for (Beutezeile z : tabelle.zeilen()) {
                treffer -= z.gewicht();
                if (treffer < 0) {
                    if (z.gegenstand() != null) {
                        int menge = z.von() + zufall.applyAsInt(z.bis() - z.von() + 1);
                        funde.add(new Fund(z, menge));
                    }
                    break;
                }
            }
        }
        return funde;
    }
}
