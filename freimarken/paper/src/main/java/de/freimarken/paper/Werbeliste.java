package de.freimarken.paper;

import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Werbewerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code werbung:} [07.12.2026, C4] - Teil der Wirtschaftswerte, also auch beim
 * Neuladen. Beide Preise gehen durch {@link Wirtschaftsliste#betrag} mit Sprungschutz
 * ({@code werbung-markt}, {@code werbung-aushang}).
 */
final class Werbeliste {

    private static final List<String> SCHLUESSEL = List.of(Werbewerte.PFAD_AN,
            Werbewerte.PFAD_MARKT_JE_TAG, Werbewerte.PFAD_MARKT_TAGE,
            Werbewerte.PFAD_MARKT_ZEILEN, Werbewerte.PFAD_AUSHANG_JE_WOCHE,
            Werbewerte.PFAD_AUSHANG_WOCHEN, Werbewerte.PFAD_AUSHANG_ZEILEN,
            Werbewerte.PFAD_TEXTLAENGE, Werbewerte.PFAD_AUSHANG_JE_SPIELER);

    private static final String MARK = "Mark";

    record Ergebnis(Werbewerte werte, List<String> klagen, List<String> bericht) {
    }

    private Werbeliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        List<String> fehlen = SCHLUESSEL.stream()
                .filter(pfad -> !wurzel.contains(pfad, true)).toList();
        if (!fehlen.isEmpty()) {
            bericht.add(Wirtschaftsliste.fehlendeZeilen(fehlen, SCHLUESSEL.size(),
                    "der Werbung"));
        }
        Werbewerte v = Werbewerte.VORGABE;
        int zahl = Werbewerte.HOECHSTE_ZAHL;
        boolean an = Jagdliste.janein(wurzel, Werbewerte.PFAD_AN, v.an(), klagen, bericht);
        Werbewerte werte = new Werbewerte(an,
                Wirtschaftsliste.betrag(wurzel, Werbewerte.PFAD_MARKT_JE_TAG, "werbung-markt",
                        v.marktJeTag(), Werbewerte.HOECHSTER_BETRAG, MARK, klagen, bericht),
                Jagdliste.ganz(wurzel, Werbewerte.PFAD_MARKT_TAGE, v.marktTage(), 1, zahl,
                        klagen, bericht),
                zeilen(wurzel, Werbewerte.PFAD_MARKT_ZEILEN, v.marktZeilen(), an, klagen,
                        bericht),
                Wirtschaftsliste.betrag(wurzel, Werbewerte.PFAD_AUSHANG_JE_WOCHE,
                        "werbung-aushang", v.aushangJeWoche(), Werbewerte.HOECHSTER_BETRAG,
                        MARK, klagen, bericht),
                Jagdliste.ganz(wurzel, Werbewerte.PFAD_AUSHANG_WOCHEN, v.aushangWochen(), 1,
                        zahl, klagen, bericht),
                zeilen(wurzel, Werbewerte.PFAD_AUSHANG_ZEILEN, v.aushangZeilen(), an, klagen,
                        bericht),
                Jagdliste.ganz(wurzel, Werbewerte.PFAD_TEXTLAENGE, v.textlaenge(), 1,
                        Werbewerte.HOECHSTE_TEXTLAENGE, klagen, bericht),
                Jagdliste.ganz(wurzel, Werbewerte.PFAD_AUSHANG_JE_SPIELER, v.aushangJeSpieler(),
                        0, zahl, klagen, bericht));
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /**
     * Eine Zeilenzahl: 1 bis 365, solange Werbung an ist - sonst verkaufte der Kontor
     * Werbung, die niemand sieht. 0 nur bei {@code werbung.an: false}; sonst Klage und Vorgabe.
     */
    private static int zeilen(ConfigurationSection wurzel, String pfad, int vorgabe, boolean an,
                              List<String> klagen, List<String> bericht) {
        int wert = Jagdliste.ganz(wurzel, pfad, vorgabe, 0, Werbewerte.HOECHSTE_ZAHL, klagen,
                bericht);
        if (wert == 0 && an) {
            klagen.add(pfad + " ist 0, aber " + Werbewerte.PFAD_AN + " ist true - bezahlte"
                    + " Werbung waere unsichtbar. 0 geht nur mit an: false. Es gilt " + vorgabe
                    + ".");
            return vorgabe;
        }
        return wert;
    }

    /** Die Welt des Aushangs im Kontor - von der Bauseite gesetzt. */
    static final String PFAD_AUSHANG_WELT = "werbung.aushang.welt";
    /** Der Ort des Aushangs, {@code [x, y, z, blick]} - ohne ihn keine Tafel. */
    static final String PFAD_AUSHANG_ORT = "werbung.aushang.ort";

    /** Der Ort des Werbeaushangs [C4] - leer, wenn die Bauseite keinen eingetragen hat. */
    record Aushang(String welt, Rennstrecke.Punkt ort) {
    }

    /** Liest Welt und Ort des Aushangs; fehlt eines, gibt es keine Tafel und keine Klage. */
    static java.util.Optional<Aushang> aushang(ConfigurationSection wurzel,
                                               List<String> klagen) {
        String welt = wurzel.getString(PFAD_AUSHANG_WELT);
        java.util.Optional<Rennstrecke.Punkt> ort = Jagdliste.aushang(wurzel, PFAD_AUSHANG_ORT,
                klagen);
        if (welt == null || welt.isBlank() || ort.isEmpty()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new Aushang(welt, ort.get()));
    }

    private static String rechenprobe(Werbewerte w) {
        if (!w.an()) {
            return "Werbung: aus (" + Werbewerte.PFAD_AN + ") - laufende laufen ab.";
        }
        return "Werbung: /markt-Hervorhebung " + w.marktJeTag() + " je Tag (hoechstens "
                + w.marktTage() + " Tage, " + w.marktZeilen() + " Tipps), Aushang "
                + w.aushangJeWoche() + " je Woche (hoechstens " + w.aushangWochen()
                + " Wochen, " + w.aushangZeilen() + " Plaetze, " + w.textlaenge()
                + " Zeichen, je Spieler " + (w.aushangJeSpieler() == 0 ? "ohne Deckel"
                : "hoechstens " + w.aushangJeSpieler()) + ") - Rechenprobe: eine Woche /markt = " + 7L * w.marktJeTag()
                + " Mark.";
    }
}
