package de.freimarken.paper;

import de.freimarken.kern.Bankfachwerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code bankfach:} aus der {@code config.yml} [07.12.2026, C3] - NUR BEIM START, wie
 * {@code schmied:}. Der Ort ist die Figur (Kaemmerer, {@code figuren:} mit
 * {@code menue: bankfach}); hier stehen nur Spielwerte.
 *
 * <p>Je Groesse {@code reihen} (1 bis 6, je 9 Plaetze) und {@code miete-je-woche}. Eine
 * falsche Groesse wird beklagt und uebersprungen; bleibt keine, gilt die Vorgabe. Die zwei
 * ausgelieferten Groessen haben Sprungschutz, eine neue Groesse nicht (sie hat keinen
 * ausgelieferten Wert).
 */
final class Bankfachliste {

    static final String PFAD = "bankfach";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_GROESSEN = PFAD + ".groessen";
    static final String PFAD_HOECHSTENS = PFAD + ".hoechstens-je-spieler";
    static final String PFAD_RAEUMUNG = PFAD + ".raeumung-nach-wochen";
    static final String PFAD_MINDEST = PFAD + ".mindestlaufzeit-tage";
    /** Ein Groessenname ist ein Wort im Befehl - kleine Buchstaben, Ziffern, Bindestrich. */
    static final String NAMENSMUSTER = "[a-z0-9-]{1,16}";
    /** Die Woerter neben dem Groessenargument von /bankfach mieten - keine Groessennamen. */
    static final List<String> VERBOTENE_NAMEN = List.of("bestaetigen");

    record Ergebnis(Bankfachwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Bankfachliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Bankfachwerte v = Bankfachwerte.VORGABE;
        Bankfachwerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            Map<String, Bankfachwerte.Groesse> groessen = groessen(wurzel, klagen, bericht);
            int hoechstens = Jagdliste.ganz(wurzel, PFAD_HOECHSTENS, v.hoechstensJeSpieler(), 0,
                    Bankfachwerte.HOECHSTE_ZAHL, klagen, bericht);
            int wochen = Jagdliste.ganz(wurzel, PFAD_RAEUMUNG, v.raeumungNachWochen(), 0,
                    Bankfachwerte.HOECHSTE_ZAHL, klagen, bericht);
            int mindest = Jagdliste.ganz(wurzel, PFAD_MINDEST, v.mindestTage(), 0,
                    Bankfachwerte.HOECHSTE_ZAHL, klagen, bericht);
            werte = new Bankfachwerte(an, groessen, hoechstens, wochen, mindest);
        }
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static Map<String, Bankfachwerte.Groesse> groessen(ConfigurationSection wurzel,
            List<String> klagen, List<String> bericht) {
        Map<String, Bankfachwerte.Groesse> vorgabe = Bankfachwerte.VORGABE.groessen();
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD_GROESSEN);
        if (block == null) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_GROESSEN, "die Vorgabe"));
            return vorgabe;
        }
        Map<String, Bankfachwerte.Groesse> gelesen = new LinkedHashMap<>();
        for (String name : block.getKeys(false)) {
            String pfad = PFAD_GROESSEN + "." + name;
            if (!name.matches(NAMENSMUSTER) || VERBOTENE_NAMEN.contains(name)) {
                klagen.add(pfad + ": der Name muss ein Wort aus a-z, 0-9 und Bindestrich sein"
                        + " (hoechstens 16 Zeichen) und darf nicht " + VERBOTENE_NAMEN
                        + " heissen. Uebersprungen.");
                continue;
            }
            Bankfachwerte.Groesse alt = vorgabe.get(name);
            int reihen = Jagdliste.ganz(wurzel, pfad + ".reihen",
                    alt == null ? 3 : alt.reihen(), 1, Bankfachwerte.HOECHSTE_REIHEN, klagen,
                    bericht);
            String mietpfad = pfad + ".miete-je-woche";
            long miete;
            if ("klein".equals(name)) {
                miete = Wirtschaftsliste.betrag(wurzel, mietpfad, "bankfach-klein",
                        alt.mieteJeWoche(), Bankfachwerte.HOECHSTE_MIETE, "Mark", klagen,
                        bericht);
            } else if ("gross".equals(name)) {
                miete = Wirtschaftsliste.betrag(wurzel, mietpfad, "bankfach-gross",
                        alt.mieteJeWoche(), Bankfachwerte.HOECHSTE_MIETE, "Mark", klagen,
                        bericht);
            } else if (!(block.get(name + ".miete-je-woche") instanceof Number zahl)
                    || zahl instanceof Double || zahl instanceof Float
                    || zahl.longValue() < 0L
                    || zahl.longValue() > Bankfachwerte.HOECHSTE_MIETE) {
                klagen.add(mietpfad + " fehlt oder liegt nicht zwischen 0 und "
                        + Bankfachwerte.HOECHSTE_MIETE + " Mark. Groesse " + name
                        + " uebersprungen.");
                continue;
            } else {
                miete = zahl.longValue();
            }
            gelesen.put(name, new Bankfachwerte.Groesse(reihen, miete));
        }
        if (gelesen.isEmpty()) {
            klagen.add(PFAD_GROESSEN + " hat keine gueltige Groesse - es gilt die Vorgabe.");
            return vorgabe;
        }
        return gelesen;
    }

    private static String rechenprobe(Bankfachwerte w) {
        StringBuilder t = new StringBuilder("Bankfaecher: ");
        t.append(w.an() ? "vermietet" : "aus (" + PFAD_AN + ", laufende zahlen weiter)");
        w.groessen().forEach((name, g) -> t.append(", ").append(name).append(' ')
                .append(g.plaetze()).append(" Plaetze zu ").append(g.mieteJeWoche())
                .append(" je Woche"));
        t.append(", hoechstens je Spieler ").append(w.hoechstensJeSpieler() == 0
                ? "unbegrenzt" : Integer.toString(w.hoechstensJeSpieler()));
        t.append(w.raeumungNachWochen() == 0 ? ", nie geraeumt"
                : ", Raeumung nach " + w.raeumungNachWochen() + " Wochen Sperre");
        t.append(", kuendbar nach ").append(w.mindestTage()).append(" Tagen");
        t.append(" - Rechenprobe: drei Wochen Sperre kleinstes Fach = ");
        long kleinste = w.groessen().values().stream()
                .mapToLong(Bankfachwerte.Groesse::mieteJeWoche).min().orElse(0L);
        t.append(3L * kleinste).append(". NUR BEIM START gelesen.");
        return t.toString();
    }
}
