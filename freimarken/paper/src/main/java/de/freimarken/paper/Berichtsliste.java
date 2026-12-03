package de.freimarken.paper;

import de.freimarken.kern.Berichtswerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code bericht:}. Darf nicht werfen, denn er laeuft beim Start: Jede
 * kaputte Zeile wird beklagt.
 */
final class Berichtsliste {

    private static final List<String> SCHLUESSEL = List.of(Berichtswerte.PFAD_MINDESTENS_KONTEN,
            Berichtswerte.PFAD_WARENKORB);

    record Ergebnis(Berichtswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Berichtsliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        List<String> fehlen = SCHLUESSEL.stream()
                .filter(pfad -> !wurzel.contains(pfad, true)).toList();
        if (!fehlen.isEmpty()) {
            bericht.add(Wirtschaftsliste.fehlendeZeilen(fehlen, SCHLUESSEL.size(),
                    "des Wirtschaftsberichts"));
        }
        int mindestens = (int) Handelsliste.zahl(wurzel, Berichtswerte.PFAD_MINDESTENS_KONTEN,
                Berichtswerte.VORGABE_MINDESTENS_KONTEN,
                wert -> wert >= Berichtswerte.VORGABE_MINDESTENS_KONTEN
                        && wert <= Integer.MAX_VALUE,
                "mindestens " + Berichtswerte.VORGABE_MINDESTENS_KONTEN
                        + " - sonst liesse sich ein einzelnes Konto ablesen", klagen, bericht);
        Berichtswerte werte = new Berichtswerte(mindestens, warenkorb(wurzel, klagen, bericht));
        bericht.add("Wirtschaftsbericht: Jede Zahl fasst mindestens " + werte.mindestensKonten()
                + " Konten zusammen. Im Warenkorb: " + (werte.warenkorb().isEmpty() ? "nichts"
                        : String.join(", ", werte.warenkorb().values())) + ".");
        return new Ergebnis(werte, klagen, bericht);
    }

    private static Map<String, String> warenkorb(ConfigurationSection wurzel, List<String> klagen,
                                                 List<String> bericht) {
        String pfad = Berichtswerte.PFAD_WARENKORB;
        Map<String, String> vorgabe = Berichtswerte.VORGABE.warenkorb();
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, vorgabe.toString()));
            return vorgabe;
        }
        if (!(roh instanceof ConfigurationSection abschnitt)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet werden"
                    + " Zeilen wie diamond: \"Diamant\". "
                    + Wirtschaftsliste.esBleibt(vorgabe.toString()));
            return vorgabe;
        }
        Map<String, String> korb = new LinkedHashMap<>();
        for (String gegenstand : abschnitt.getKeys(false)) {
            korb.put(gegenstand, String.valueOf(abschnitt.get(gegenstand)));
            try {
                // Dieselben Regeln wie spaeter, aber je Zeile: Eine kaputte kostet nur sich.
                new Berichtswerte(Berichtswerte.VORGABE_MINDESTENS_KONTEN, korb);
                if (Material.getMaterial(gegenstand.toUpperCase(Locale.ROOT)) == null) {
                    throw new IllegalArgumentException("Den Gegenstand " + gegenstand + " in "
                            + pfad + " kennt Minecraft nicht");
                }
            } catch (IllegalArgumentException unbrauchbar) {
                korb.remove(gegenstand);
                klagen.add(unbrauchbar.getMessage() + ". Die Zeile faellt weg.");
            }
        }
        return korb;
    }
}
