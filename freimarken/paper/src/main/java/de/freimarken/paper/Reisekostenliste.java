package de.freimarken.paper;

import de.freimarken.kern.Heimatwerte;
import de.freimarken.kern.Reisekostenwerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code reisekosten:} [06.12.2026, Senke B3].
 *
 * <p>Jeder Preis ist ein Geldwert und geht durch {@link Wirtschaftsliste#betrag} - mit
 * Sprungschutz. Die Zieltafel {@code warp-je-ziel} nennt Weltnamen mit eigenem Preis; ein
 * unbrauchbarer Eintrag wird uebersprungen und nicht die ganze Tafel verworfen.
 */
final class Reisekostenliste {

    private static final List<String> SCHLUESSEL = List.of(Reisekostenwerte.PFAD_TPA,
            Reisekostenwerte.PFAD_TPAHERE_EINLADENDER, Reisekostenwerte.PFAD_TPAHERE_GEHOLTER,
            Reisekostenwerte.PFAD_ZURUECK, Reisekostenwerte.PFAD_WARP,
            Reisekostenwerte.PFAD_WARP_JE_ZIEL, Reisekostenwerte.PFAD_FREISTADT,
            Reisekostenwerte.PFAD_HEIM, Reisekostenwerte.PFAD_SPIELERWARP,
            Reisekostenwerte.PFAD_WOLKE_HEIM, Heimatwerte.PFAD_HEIM_FREI, Heimatwerte.PFAD_HEIM_GRUNDPREIS,
            Heimatwerte.PFAD_HEIM_HOECHSTENS, Heimatwerte.PFAD_WARP_GRUNDPREIS,
            Heimatwerte.PFAD_WARP_HOECHSTENS);

    /** Die Einheit in den Klagen - an den Betreiber, nicht an einen Spieler. */
    private static final String MARK = "Mark";

    record Ergebnis(Reisekostenwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Reisekostenliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        List<String> fehlen = SCHLUESSEL.stream()
                .filter(pfad -> !wurzel.contains(pfad, true)).toList();
        if (!fehlen.isEmpty()) {
            bericht.add(Wirtschaftsliste.fehlendeZeilen(fehlen, SCHLUESSEL.size(),
                    "der Reisekosten"));
        }
        Reisekostenwerte v = Reisekostenwerte.VORGABE;
        long hoechstens = Reisekostenwerte.HOECHSTER_BETRAG;
        Reisekostenwerte werte = new Reisekostenwerte(
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_TPA, "reise-tpa",
                        v.tpa(), hoechstens, MARK, klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_TPAHERE_EINLADENDER,
                        "reise-tpahere-einladender", v.tpahereEinladender(), hoechstens,
                        MARK, klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_TPAHERE_GEHOLTER,
                        "reise-tpahere-geholter", v.tpahereGeholter(), hoechstens, MARK,
                        klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_ZURUECK,
                        "reise-zurueck", v.zurueck(), hoechstens, MARK, klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_WARP, "reise-warp",
                        v.warp(), hoechstens, MARK, klagen, bericht),
                jeZiel(wurzel, klagen),
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_FREISTADT,
                        "reise-freistadt", v.freistadt(), hoechstens, MARK, klagen,
                        bericht),
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_HEIM,
                        "reise-heim", v.heim(), hoechstens, MARK, klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_SPIELERWARP,
                        "reise-spielerwarp", v.spielerwarp(), hoechstens, MARK, klagen,
                        bericht),
                heimat(wurzel, klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Reisekostenwerte.PFAD_WOLKE_HEIM,
                        "reise-wolke-heim", v.wolkeHeim(), hoechstens, MARK, klagen,
                        bericht));
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, klagen, bericht);
    }

    /** Die Zieltafel - je Eintrag ein Weltname und ein Preis von 0 bis zur Hausgrenze. */
    private static Map<String, Long> jeZiel(ConfigurationSection wurzel,
                                            List<String> klagen) {
        Map<String, Long> tafel = new LinkedHashMap<>();
        ConfigurationSection block =
                wurzel.getConfigurationSection(Reisekostenwerte.PFAD_WARP_JE_ZIEL);
        if (block == null) {
            return tafel;
        }
        for (String name : block.getKeys(false)) {
            Object roh = block.get(name);
            boolean ganz = roh instanceof Integer || roh instanceof Long;
            if (!ganz || !Reisekostenwerte.brauchbarerBetrag(((Number) roh).longValue())) {
                klagen.add(Reisekostenwerte.PFAD_WARP_JE_ZIEL + "." + name + " ist "
                        + Wirtschaftsliste.wieGetippt(roh) + " - erlaubt ist eine ganze Zahl"
                        + " von 0 bis " + Reisekostenwerte.HOECHSTER_BETRAG + ". Fuer diese"
                        + " Welt gilt " + Reisekostenwerte.PFAD_WARP + ".");
                continue;
            }
            tafel.put(name, ((Number) roh).longValue());
        }
        return tafel;
    }

    /** Der Abschnitt {@code heimat:} - Platzzahlen und Platzpreise [E1]. */
    private static Heimatwerte heimat(ConfigurationSection wurzel, List<String> klagen,
                                      List<String> bericht) {
        Heimatwerte v = Heimatwerte.VORGABE;
        long hoechstens = Reisekostenwerte.HOECHSTER_BETRAG;
        Heimatwerte werte = new Heimatwerte(
                zahl(wurzel, Heimatwerte.PFAD_HEIM_FREI, v.heimFrei(), klagen),
                Wirtschaftsliste.betrag(wurzel, Heimatwerte.PFAD_HEIM_GRUNDPREIS,
                        "heimat-platz", v.heimGrundpreis(), hoechstens, MARK, klagen,
                        bericht),
                zahl(wurzel, Heimatwerte.PFAD_HEIM_HOECHSTENS, v.heimHoechstens(), klagen),
                Wirtschaftsliste.betrag(wurzel, Heimatwerte.PFAD_WARP_GRUNDPREIS,
                        "heimat-warp", v.warpGrundpreis(), hoechstens, MARK, klagen,
                        bericht),
                zahl(wurzel, Heimatwerte.PFAD_WARP_HOECHSTENS, v.warpHoechstens(), klagen));
        bericht.add("Heimatpunkte: " + werte.heimFrei() + " frei, weitere Plaetze "
                + staffel(werte, Heimatwerte.Art.HEIM) + "; eigene Warps "
                + staffel(werte, Heimatwerte.Art.WARP) + ".");
        return werte;
    }

    /**
     * Die ersten drei Kaufpreise - die Rechenprobe gegen eine vertippte Null. EINE Regel fuer
     * Plaetze und Warps [09.12.2026, F6, Startlauf Befund 5]: gelistet wird nur, was OHNE
     * Rang zu kaufen ist; liegt die Grenze unter drei, sagt die Klammer, dass weitere nur ein
     * Rang freigibt (frueher stand dort ein "-"). Ein "-" bleibt nur fuer einen Preis ueber
     * der Hausgrenze.
     */
    static String staffel(Heimatwerte w, Heimatwerte.Art art) {
        int grenze = w.hoechstens(art);
        List<String> teile = new ArrayList<>();
        for (int k = 0; k < 3 && (grenze == 0 || k < grenze); k++) {
            long preis = w.naechsterPreis(art, k);
            teile.add(preis < 0L ? "-" : Long.toString(preis));
        }
        String klammer = grenze == 0 ? "unbegrenzt viele Kaeufe"
                : (grenze < 3 ? "mehr nur mit Rang; " : "") + "hoechstens "
                + (grenze == 1 ? "1 Kauf" : grenze + " Kaeufe") + " ohne Rang";
        return String.join("/", teile) + " " + MARK + " (" + klammer + ")";
    }

    /** Eine Platzzahl von 0 bis {@link Heimatwerte#HOECHSTE_ZAHL}; 0 bei Grenzen: keine. */
    private static int zahl(ConfigurationSection wurzel, String pfad, int vorgabe,
                            List<String> klagen) {
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            return vorgabe;
        }
        boolean ganz = roh instanceof Integer || roh instanceof Long;
        long wert = ganz ? ((Number) roh).longValue() : -1L;
        if (!ganz || wert < 0L || wert > Heimatwerte.HOECHSTE_ZAHL) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erlaubt ist"
                    + " eine ganze Zahl von 0 bis " + Heimatwerte.HOECHSTE_ZAHL + ". Es"
                    + " bleibt " + vorgabe + ".");
            return vorgabe;
        }
        return (int) wert;
    }

    private static String rechenprobe(Reisekostenwerte w) {
        return "Reisekosten: /tpa " + w.tpa() + ", /tpahere " + w.tpahereEinladender()
                + " (Einladender) + " + w.tpahereGeholter() + " (Geholter), /zurueck "
                + w.zurueck() + ", /warp " + w.warp()
                + (w.warpJeZiel().isEmpty() ? "" : " (abweichend: " + w.warpJeZiel() + ")")
                + ", /warp freistadt " + w.freistadt() + ", /zuhause " + w.heim()
                + ", Spielerwarp " + w.spielerwarp() + " Mark. Der Warp in die"
                + " Ankunftswelt, Tore und Portale kosten nichts; wer "
                + Reise.RECHT_REISEKOSTEN_FREI + " hat, reist frei.";
    }
}
