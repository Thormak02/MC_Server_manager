package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code ki_assistent:} [19.12.2026, R56 Bahn J56, Entwurf 10.5].
 *
 * <p>Dieselbe Bauart wie {@link Verknuepfliste}: Ein unbrauchbarer Wert faellt mit Klage auf
 * die Vorgabe zurueck und verwirft nicht den Abschnitt. Ein FEHLENDER Wert gilt still mit
 * der Vorgabe - das meldet der {@link Vorgabeabgleich}, und der Live-Start traegt den
 * Abschnitt nach. Fehlt {@code an}, bleibt die Auskunft zu: Sie geht erst auf, wenn jemand
 * sie ausdruecklich anschaltet (Entwurf 9.1/11: DPA und Rechtstexte vorher).
 */
final class Kiliste {

    record Ergebnis(Kiwerte werte, List<String> klagen) {
    }

    private Kiliste() {
    }

    /**
     * Der Abschnitt {@code ki_assistent:}.
     *
     * @param wurzel die ganze Konfiguration, darf {@code null} sein
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        Kiwerte v = Kiwerte.VORGABE;
        List<String> klagen = new ArrayList<>();
        if (wurzel == null) {
            return new Ergebnis(v, klagen);
        }
        boolean an = v.an();
        if (wurzel.isSet(Kiwerte.PFAD_AN)) {
            Object roh = wurzel.get(Kiwerte.PFAD_AN);
            if (roh instanceof Boolean wahr) {
                an = wahr;
            } else {
                klagen.add(Kiwerte.PFAD_AN + " ist " + Wirtschaftsliste.wieGetippt(roh)
                        + " - erwartet wird true oder false. Die Auskunft bleibt zu.");
            }
        }
        int laenge = zahl(wurzel, Kiwerte.PFAD_LAENGE, 1, Kiwerte.LAENGSTE_FRAGE,
                v.laenge(), "Zeichen je Frage (die Spalte fasst 200)", klagen);
        int abklingzeit = zahl(wurzel, Kiwerte.PFAD_ABKLINGZEIT, 0, 3600,
                v.abklingzeitSekunden(), "Sekunden zwischen zwei Fragen", klagen);
        int tagesgrenze = zahl(wurzel, Kiwerte.PFAD_TAGESGRENZE, 1, 1000, v.tagesgrenze(),
                "Fragen je Spieler und Tag", klagen);
        int mitglied = zahl(wurzel, Kiwerte.PFAD_TAGESGRENZE_MITGLIED, 1, 1000,
                v.tagesgrenzeMitglied(), "Fragen je Mitglied und Tag", klagen);
        int stunden = zahl(wurzel, Kiwerte.PFAD_ZUSTELLUNG, 1, 168, v.zustellungStunden(),
                "Stunden, in denen eine Antwort beim Betreten noch zugestellt wird", klagen);
        return new Ergebnis(new Kiwerte(an, laenge, abklingzeit, tagesgrenze, mitglied,
                stunden), klagen);
    }

    /** Eine ganze Zahl in Grenzen - als long geprueft (Muster Verknuepfliste). */
    private static int zahl(ConfigurationSection wurzel, String pfad, int von, int bis,
                            int vorgabe, String was, List<String> klagen) {
        if (!wurzel.isSet(pfad)) {
            return vorgabe;
        }
        Object roh = wurzel.get(pfad);
        if (!(roh instanceof Number zahl)
                || zahl.doubleValue() != Math.floor(zahl.doubleValue())
                || zahl.longValue() < von || zahl.longValue() > bis) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird"
                    + " eine ganze Zahl von " + von + " bis " + bis + " (" + was + "). "
                    + Wirtschaftsliste.esBleibt(vorgabe));
            return vorgabe;
        }
        return zahl.intValue();
    }
}
