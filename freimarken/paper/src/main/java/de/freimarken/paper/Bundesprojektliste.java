package de.freimarken.paper;

import de.freimarken.kern.Bundesprojektwerte;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Rennstrecke;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code bundesprojekte:} aus der {@code config.yml} [07.12.2026, B2] - NUR BEIM START,
 * wie {@code jagd:}: Ort der Tafel und des Spendenstocks sind ORTE, und ein halb neuladbarer
 * Abschnitt wirkte nur halb.
 *
 * <p><b>Datenvertrag mit der Bauseite</b> (Installer aus {@code config-altfurt.yml}, Abschnitt
 * {@code bundesprojekte}): {@code welt}, {@code aushang: [x, y, z, blick]},
 * {@code spendenstock: [x, y, z]}, {@code bossbar-radius}. Ohne {@code aushang} keine Tafel.
 */
final class Bundesprojektliste {

    static final String PFAD = "bundesprojekte";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_MINDEST = PFAD + ".mindestspende";
    static final String PFAD_BESTAETIGEN = PFAD + ".bestaetigen-ab";
    static final String PFAD_ZIEL_VON = PFAD + ".ziel-von";
    static final String PFAD_ZIEL_BIS = PFAD + ".ziel-bis";
    static final String PFAD_HOECHSTENS = PFAD + ".hoechstens-offen";
    static final String PFAD_MEILENSTEINE = PFAD + ".meilensteine";
    static final String PFAD_TITEL = PFAD + ".titel-stufen";
    static final String PFAD_TAFELBREITE = PFAD + ".tafel.breite";
    static final String PFAD_TAFELSPENDER = PFAD + ".tafel.spender";
    static final String PFAD_WELT = PFAD + ".welt";
    static final String PFAD_AUSHANG = PFAD + ".aushang";
    static final String PFAD_SPENDENSTOCK = PFAD + ".spendenstock";
    static final String PFAD_BOSSBAR_RADIUS = PFAD + ".bossbar-radius";
    static final String PFAD_KNOEPFE = PFAD + ".spendenstock-betraege";
    /** Die Knoepfe nach dem Klick auf den Spendenstock, ab Werk. */
    static final List<Long> VORGABE_KNOEPFE = List.of(1_000L, 10_000L, 50_000L, 100_000L);
    /** Mehr Knoepfe passen nicht in eine Chatzeile. */
    static final int HOECHSTE_KNOEPFE = 6;
    /** Der groesste Radius der Bossbar - weiter sieht die Spendenhalle niemand. */
    static final int HOECHSTER_RADIUS = 64;
    static final int VORGABE_RADIUS = 16;

    /**
     * Was gelesen wurde.
     *
     * @param aushang       der Ort der Tafel - leer, wenn keiner eingetragen ist
     * @param spendenstock  der Spendenstock - leer, wenn keiner eingetragen ist
     * @param bossbarRadius 0 = keine Bossbar
     * @param knoepfe       die Betraege der Knoepfe am Spendenstock
     */
    record Ergebnis(Bundesprojektwerte werte, String welt, Optional<Rennstrecke.Punkt> aushang,
                    Optional<Jagdliste.Knopf> spendenstock, int bossbarRadius,
                    List<Long> knoepfe, List<String> klagen, List<String> bericht) {
    }

    private Bundesprojektliste() {
    }

    /** @param kosmetik gegen sie wird jeder Titel geprueft */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel, Kosmetikwerte kosmetik) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Bundesprojektwerte v = Bundesprojektwerte.VORGABE;
        Bundesprojektwerte werte = v;
        String welt = Jagdliste.VORGABE_WELT;
        Optional<Rennstrecke.Punkt> aushang = Optional.empty();
        Optional<Jagdliste.Knopf> stock = Optional.empty();
        int radius = VORGABE_RADIUS;
        List<Long> knoepfe = VORGABE_KNOEPFE;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe ohne Spendenhalle"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            long mindest = Wirtschaftsliste.betrag(wurzel, PFAD_MINDEST, "spende-mindest",
                    v.mindestspende(), Bundesprojektwerte.HOECHSTER_BETRAG, "Mark", klagen,
                    bericht);
            long bestaetigen = Wirtschaftsliste.betrag(wurzel, PFAD_BESTAETIGEN,
                    "spende-bestaetigen", v.bestaetigenAb(), Bundesprojektwerte.HOECHSTER_BETRAG,
                    "Mark", klagen, bericht);
            long von = Wirtschaftsliste.betrag(wurzel, PFAD_ZIEL_VON, "bundesprojekt-ziel-von",
                    v.zielVon(), Bundesprojektwerte.HOECHSTER_BETRAG, "Mark", klagen, bericht);
            long bis = Wirtschaftsliste.betrag(wurzel, PFAD_ZIEL_BIS, "bundesprojekt-ziel-bis",
                    v.zielBis(), Bundesprojektwerte.HOECHSTER_BETRAG, "Mark", klagen, bericht);
            if (mindest < 1L) {
                klagen.add(PFAD_MINDEST + " ist 0 - es gilt " + v.mindestspende() + ".");
                mindest = v.mindestspende();
            }
            if (von < 1L || bis < von) {
                klagen.add(PFAD_ZIEL_VON + " und " + PFAD_ZIEL_BIS + " passen nicht ("
                        + von + " bis " + bis + ") - es gilt " + v.zielVon() + " bis "
                        + v.zielBis() + ".");
                von = v.zielVon();
                bis = v.zielBis();
            }
            int hoechstens = Jagdliste.ganz(wurzel, PFAD_HOECHSTENS, v.hoechstensOffen(), 1,
                    10, klagen, bericht);
            List<Integer> meilensteine = meilensteine(wurzel, v.meilensteine(), klagen,
                    bericht);
            List<Bundesprojektwerte.Titelstufe> titel = titel(wurzel, v.titelStufen(), klagen,
                    bericht);
            int breite = Jagdliste.ganz(wurzel, PFAD_TAFELBREITE, v.tafelBreite(), 60, 600,
                    klagen, bericht);
            int spender = Jagdliste.ganz(wurzel, PFAD_TAFELSPENDER, v.tafelSpender(), 0, 10,
                    klagen, bericht);
            werte = new Bundesprojektwerte(an, mindest, bestaetigen, von, bis, hoechstens,
                    meilensteine, 0L, titel, breite, spender);
            welt = Jagdliste.welt(wurzel, PFAD_WELT, klagen, bericht);
            aushang = Jagdliste.aushang(wurzel, PFAD_AUSHANG, klagen);
            stock = spendenstock(wurzel, klagen);
            if (wurzel.contains(PFAD_BOSSBAR_RADIUS, true)) {
                radius = Jagdliste.ganz(wurzel, PFAD_BOSSBAR_RADIUS, VORGABE_RADIUS, 0,
                        HOECHSTER_RADIUS, klagen, bericht);
            }
            knoepfe = knoepfe(wurzel, werte.mindestspende(), klagen, bericht);
        }
        // AB HIER fuer jeden Weg derselbe Riegel - auch fuer die Werte ab Werk.
        werte = pruefeTitel(werte, kosmetik, klagen);
        bericht.add(rechenprobe(werte, welt, aushang, stock) + " Bossbar-Radius " + radius
                + ", Knoepfe " + knoepfe + ".");
        return new Ergebnis(werte, welt, aushang, stock, radius, knoepfe, List.copyOf(klagen),
                List.copyOf(bericht));
    }

    /**
     * Die Knopfbetraege am Spendenstock - ganze Zahlen von der Mindestspende bis zum
     * Hoechstbetrag, aufsteigend, ohne Doppel. Ein falscher Eintrag wird beklagt und
     * uebersprungen; ist danach nichts uebrig, gilt die Vorgabe.
     */
    private static List<Long> knoepfe(ConfigurationSection wurzel, long mindest,
            List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_KNOEPFE, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_KNOEPFE, VORGABE_KNOEPFE.toString()));
            return VORGABE_KNOEPFE;
        }
        List<?> roh = wurzel.getList(PFAD_KNOEPFE);
        if (roh == null) {
            klagen.add(PFAD_KNOEPFE + " ist keine Liste - es gilt " + VORGABE_KNOEPFE + ".");
            return VORGABE_KNOEPFE;
        }
        TreeSet<Long> gelesen = new TreeSet<>();
        for (Object eintrag : roh) {
            if ((eintrag instanceof Integer || eintrag instanceof Long)
                    && ((Number) eintrag).longValue() >= mindest
                    && ((Number) eintrag).longValue() <= Bundesprojektwerte.HOECHSTER_BETRAG) {
                gelesen.add(((Number) eintrag).longValue());
            } else {
                klagen.add(PFAD_KNOEPFE + " enthaelt " + Wirtschaftsliste.wieGetippt(eintrag)
                        + " - erlaubt sind ganze Zahlen ohne Punkt von der Mindestspende ("
                        + mindest + ") bis " + Bundesprojektwerte.HOECHSTER_BETRAG
                        + ". Uebersprungen.");
            }
        }
        if (gelesen.size() > HOECHSTE_KNOEPFE) {
            klagen.add(PFAD_KNOEPFE + " hat " + gelesen.size() + " Betraege - es zaehlen die"
                    + " ersten " + HOECHSTE_KNOEPFE + ".");
        }
        List<Long> liste = gelesen.stream().limit(HOECHSTE_KNOEPFE).toList();
        if (liste.isEmpty()) {
            klagen.add(PFAD_KNOEPFE + " ist leer - es gilt " + VORGABE_KNOEPFE + ".");
            return VORGABE_KNOEPFE;
        }
        return liste;
    }

    private static Optional<Jagdliste.Knopf> spendenstock(ConfigurationSection wurzel,
            List<String> klagen) {
        if (!wurzel.contains(PFAD_SPENDENSTOCK, true)) {
            return Optional.empty();
        }
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD);
        int[] ort = block == null ? null : Fundliste.drei(block, PFAD, "spendenstock", klagen);
        return ort == null ? Optional.empty()
                : Optional.of(new Jagdliste.Knopf(ort[0], ort[1], ort[2]));
    }

    private static List<Integer> meilensteine(ConfigurationSection wurzel, List<Integer> vorgabe,
            List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_MEILENSTEINE, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_MEILENSTEINE, vorgabe.toString()));
            return vorgabe;
        }
        List<?> roh = wurzel.getList(PFAD_MEILENSTEINE);
        if (roh == null) {
            klagen.add(PFAD_MEILENSTEINE + " ist keine Liste - es gilt " + vorgabe + ".");
            return vorgabe;
        }
        TreeSet<Integer> gelesen = new TreeSet<>();
        for (Object eintrag : roh) {
            if (eintrag instanceof Integer zahl && zahl >= 1 && zahl <= 99) {
                gelesen.add(zahl);
            } else {
                klagen.add(PFAD_MEILENSTEINE + " enthaelt " + Wirtschaftsliste.wieGetippt(
                        eintrag) + " - erlaubt sind ganze Zahlen von 1 bis 99 (die 100 sagt"
                        + " das Erreichen selbst an). Uebersprungen.");
            }
        }
        return List.copyOf(gelesen);
    }

    private static List<Bundesprojektwerte.Titelstufe> titel(ConfigurationSection wurzel,
            List<Bundesprojektwerte.Titelstufe> vorgabe, List<String> klagen,
            List<String> bericht) {
        if (!wurzel.contains(PFAD_TITEL, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_TITEL, "drei Stufen"));
            return vorgabe;
        }
        List<Map<?, ?>> roh = wurzel.getMapList(PFAD_TITEL);
        List<Bundesprojektwerte.Titelstufe> stufen = new ArrayList<>();
        int nummer = 0;
        for (Map<?, ?> zeile : roh) {
            nummer++;
            Object ab = zeile.get("ab");
            Object posten = zeile.get("kosmetik");
            if ((ab instanceof Integer || ab instanceof Long) && ((Number) ab).longValue() > 0L
                    && ((Number) ab).longValue() <= Bundesprojektwerte.HOECHSTER_BETRAG
                    && posten instanceof String name && !name.isBlank()) {
                stufen.add(new Bundesprojektwerte.Titelstufe(((Number) ab).longValue(),
                        name.trim()));
            } else {
                klagen.add(PFAD_TITEL + " Zeile " + nummer + " ist "
                        + Wirtschaftsliste.wieGetippt(zeile) + " - erwartet wird { ab: Betrag,"
                        + " kosmetik: Posten }. Uebersprungen.");
            }
        }
        return List.copyOf(stufen);
    }

    private static Bundesprojektwerte pruefeTitel(Bundesprojektwerte werte,
            Kosmetikwerte kosmetik, List<String> klagen) {
        List<Bundesprojektwerte.Titelstufe> gut = new ArrayList<>();
        for (Bundesprojektwerte.Titelstufe stufe : werte.titelStufen()) {
            Optional<Kosmetikposten> posten = kosmetik == null ? Optional.empty()
                    : kosmetik.posten(stufe.kosmetik());
            if (posten.isPresent()
                    && posten.get().art().traeger() == Kosmetikart.Traeger.SPIELER) {
                gut.add(stufe);
            } else {
                klagen.add(PFAD_TITEL + ": den Posten " + stufe.kosmetik() + " gibt es unter"
                        + " muenzhaus.kosmetik.posten nicht als Spielerkosmetik - die Stufe ab "
                        + stufe.ab() + " Mark vergibt nichts.");
            }
        }
        if (gut.size() == werte.titelStufen().size()) {
            return werte;
        }
        return new Bundesprojektwerte(werte.an(), werte.mindestspende(), werte.bestaetigenAb(),
                werte.zielVon(), werte.zielBis(), werte.hoechstensOffen(), werte.meilensteine(),
                werte.ansageAb(), gut, werte.tafelBreite(), werte.tafelSpender());
    }

    private static String rechenprobe(Bundesprojektwerte werte, String welt,
            Optional<Rennstrecke.Punkt> aushang, Optional<Jagdliste.Knopf> stock) {
        if (!werte.an()) {
            return "Bundesprojekte: aus (" + PFAD_AN + "). NUR BEIM START gelesen.";
        }
        return "Bundesprojekte: Spenden ab " + werte.mindestspende() + " Mark, bestaetigen ab "
                + werte.bestaetigenAb() + ", Ziele " + werte.zielVon() + " bis "
                + werte.zielBis() + ", hoechstens " + werte.hoechstensOffen() + " zugleich,"
                + " Meilensteine " + werte.meilensteine() + ", " + werte.titelStufen().size()
                + " Titelstufen. Tafel in " + welt + " "
                + aushang.map(p -> p.x() + " " + p.y() + " " + p.z()).orElse("keine")
                + ", Spendenstock " + stock.map(Jagdliste.Knopf::text).orElse("keiner")
                + ". NUR BEIM START gelesen.";
    }
}
