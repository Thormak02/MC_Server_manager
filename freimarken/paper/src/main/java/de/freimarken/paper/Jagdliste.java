package de.freimarken.paper;

import de.freimarken.kern.Chunkfeld;
import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundverzeichnis;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Jagdplan;
import de.freimarken.kern.Jagdstation;
import de.freimarken.kern.Jagdwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rennstrecke;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code jagd:} der {@code config.yml} - die Schnitzeljagd in Altfurt
 * [06.12.2026].
 *
 * <p>Die Werte (an, Zahlen, Belohnungen, Tafelbreite) stehen ab Werk in der Datei; Welt,
 * Aushang, Startschild und Stationen traegt die Bauseite ein. Fehlt eine Zeile, gilt die
 * Vorgabe und der Bericht sagt es; eine Klage gibt es nur fuer einen Wert, der DA ist und
 * nicht taugt. NUR BEIM START gelesen, wie die Fundstuecke.
 *
 * <p>Verworfen wird mit Klage: eine Station auf dem Klickblock eines Fundstuecks (wer
 * klickt, faende und stempelte zugleich), eine Station auf dem Startschild, zwei Stationen
 * auf demselben Block (welche gilt, entschiede die Reihenfolge) und eine Station ausserhalb
 * der Weltgrenze.
 */
final class Jagdliste {

    static final String PFAD = "jagd";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_WELT = PFAD + ".welt";
    static final String PFAD_JE_WOCHE = PFAD + ".stationen-je-woche";
    static final String PFAD_UMLAND = PFAD + ".umland-mindestens";
    static final String PFAD_TIPP = PFAD + ".tipp-nach-minuten";
    static final String PFAD_LIMIT = PFAD + ".zeitlimit-minuten";
    static final String PFAD_GESCHAFFT = PFAD + ".belohnung.geschafft";
    static final String PFAD_WOCHENBESTER = PFAD + ".belohnung.wochenbester";
    static final String PFAD_TAFELBREITE = PFAD + ".tafel.breite";
    static final String PFAD_AUSHANG = PFAD + ".aushang";
    static final String PFAD_STARTKNOPF = PFAD + ".startknopf";
    static final String PFAD_STATIONEN = PFAD + ".stationen";
    static final String VORGABE_WELT = "altfurt";

    /** Das Startschild - ein Block. */
    record Knopf(int x, int y, int z) {

        boolean liegtAuf(int bx, int by, int bz) {
            return x == bx && y == by && z == bz;
        }

        String text() {
            return x + " " + y + " " + z;
        }
    }

    /**
     * Was gelesen wurde.
     *
     * @param aushang    der Ort der Aushangtafel - leer, wenn keiner eingetragen ist
     * @param startknopf das Startschild - leer, wenn keines eingetragen ist
     */
    record Ergebnis(String welt, Jagdplan plan, Jagdwerte werte, Optional<Rennstrecke.Punkt> aushang,
                    Optional<Knopf> startknopf, List<String> klagen, List<String> bericht) {
    }

    private Jagdliste() {
    }

    /**
     * @param kantenJeWelt die Weltgrenze je Welt - wie bei den Fundstuecken
     * @param kosmetik     gegen sie wird die Kosmetik jeder Belohnung geprueft
     * @param funde        die Fundstuecke - keine Station darf auf einem ihrer Klickbloecke
     *                     liegen
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel,
            Map<String, Integer> kantenJeWelt, Kosmetikwerte kosmetik, Fundverzeichnis funde) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Jagdwerte vorgabe = Jagdwerte.VORGABE;
        Jagdwerte werte = vorgabe;
        String welt = VORGABE_WELT;
        Optional<Rennstrecke.Punkt> aushang = Optional.empty();
        Optional<Knopf> knopf = Optional.empty();
        List<Jagdstation> stationen = new ArrayList<>();
        boolean abschnitt = wurzel != null && wurzel.contains(PFAD, true);
        if (!abschnitt) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe ohne Stationen"));
        } else {
            welt = welt(wurzel, klagen, bericht);
            boolean an = janein(wurzel, PFAD_AN, vorgabe.an(), klagen, bericht);
            int jeWoche = ganz(wurzel, PFAD_JE_WOCHE, vorgabe.stationenJeWoche(), 1,
                    Jagdwerte.HOECHSTENS, klagen, bericht);
            int umland = ganz(wurzel, PFAD_UMLAND, Math.min(vorgabe.umlandMindestens(),
                    jeWoche), 0, Jagdwerte.HOECHSTENS, klagen, bericht);
            if (umland > jeWoche) {
                klagen.add(PFAD_UMLAND + " ist " + umland + " und damit mehr als "
                        + PFAD_JE_WOCHE + " (" + jeWoche + ") - es gilt " + jeWoche + ".");
                umland = jeWoche;
            }
            int tipp = ganz(wurzel, PFAD_TIPP, vorgabe.tippNachMinuten(), 0,
                    Jagdwerte.HOECHSTE_TIPPWARTE, klagen, bericht);
            int limit = ganz(wurzel, PFAD_LIMIT, vorgabe.zeitlimitMinuten(), 0,
                    Jagdwerte.HOECHSTES_LIMIT, klagen, bericht);
            Fundwerte.Belohnung geschafft = Fundliste.belohnung(wurzel, PFAD_GESCHAFFT,
                    vorgabe.geschafft(), klagen, bericht);
            Fundwerte.Belohnung bester = Fundliste.belohnung(wurzel, PFAD_WOCHENBESTER,
                    vorgabe.wochenbester(), klagen, bericht);
            int breite = ganz(wurzel, PFAD_TAFELBREITE, vorgabe.tafelBreite(), 60, 600,
                    klagen, bericht);
            werte = new Jagdwerte(an, jeWoche, umland, tipp, limit, geschafft, bester, breite);
            aushang = aushang(wurzel, klagen);
            knopf = knopf(wurzel, klagen);
            ConfigurationSection block = wurzel.getConfigurationSection(PFAD_STATIONEN);
            if (block != null) {
                for (String name : block.getKeys(false)) {
                    Jagdstation station = station(block, name, klagen);
                    if (station != null) {
                        stationen.add(station);
                    }
                }
            }
        }
        // AB HIER fuer jeden Weg dieselben Riegel - auch fuer die Werte ab Werk.
        werte = pruefeKosmetik(werte, kosmetik, klagen);
        verwerfeDoppelte(stationen, klagen);
        verwerfeAufFundstueck(stationen, funde, klagen);
        verwerfeAufStartknopf(stationen, knopf, klagen);
        verwerfeAusserhalb(stationen, welt, kantenJeWelt, klagen);
        Jagdplan plan;
        try {
            plan = Jagdplan.ausStationen(stationen);
        } catch (IllegalArgumentException unbrauchbar) {
            klagen.add(PFAD_STATIONEN + ": " + unbrauchbar.getMessage()
                    + " Es gilt keine Station.");
            plan = Jagdplan.ohneStationen();
        }
        if (!plan.leer() && knopf.isEmpty()) {
            klagen.add(PFAD_STARTKNOPF + " fehlt - " + plan.anzahl() + " Stationen, aber"
                    + " kein Startschild: Niemand kann die Jagd beginnen.");
        }
        bericht.add(rechenprobe(welt, plan, werte, aushang, knopf));
        return new Ergebnis(welt, plan, werte, aushang, knopf, List.copyOf(klagen),
                List.copyOf(bericht));
    }

    /**
     * Die Klage beim Start, wenn eine Station der GESPEICHERTEN Ziehung dieser Woche im Plan
     * fehlt - leer, wenn alle da sind. Das Jagdbuch laesst eine fehlende stumm weg, und dann
     * verrutscht die Stempelreihenfolge mitten im Lauf.
     */
    static Optional<String> fehltInZiehung(List<String> gezogen, Jagdplan plan) {
        List<String> fehlen = new ArrayList<>();
        for (String name : gezogen) {
            if (plan.mitNamen(name) == null) {
                fehlen.add(name);
            }
        }
        if (fehlen.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("Schnitzeljagd: Die Ziehung dieser Woche nennt " + fehlen
                + ", aber diese Stationen stehen nicht (mehr) in " + PFAD_STATIONEN
                + ". Wer gerade jagt, dem verrutscht die Reihenfolge - /jagd neu zieht"
                + " neu.");
    }

    private static String welt(ConfigurationSection wurzel, List<String> klagen,
            List<String> bericht) {
        return welt(wurzel, PFAD_WELT, klagen, bericht);
    }

    /** Die Welt unter {@code pfad} - auch fuer die Spendenhalle [07.12.2026]. */
    static String welt(ConfigurationSection wurzel, String pfad, List<String> klagen,
            List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, VORGABE_WELT));
            return VORGABE_WELT;
        }
        String gelesen = wurzel.getString(pfad);
        if (gelesen == null || gelesen.isBlank()) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(
                    wurzel.get(pfad)) + " - es gilt " + VORGABE_WELT + ".");
            return VORGABE_WELT;
        }
        return gelesen.trim().toLowerCase(Locale.ROOT);
    }

    static boolean janein(ConfigurationSection wurzel, String pfad, boolean vorgabe,
            List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, String.valueOf(vorgabe)));
            return vorgabe;
        }
        Object roh = wurzel.get(pfad);
        if (roh instanceof Boolean wert) {
            return wert;
        }
        klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird"
                + " true oder false. Es gilt " + vorgabe + ".");
        return vorgabe;
    }

    static int ganz(ConfigurationSection wurzel, String pfad, int vorgabe, int von,
            int bis, List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, String.valueOf(vorgabe)));
            return vorgabe;
        }
        Object roh = wurzel.get(pfad);
        if (roh instanceof Integer wert && wert >= von && wert <= bis) {
            return wert;
        }
        klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird eine"
                + " ganze Zahl von " + von + " bis " + bis + ". Es gilt " + vorgabe + ".");
        return vorgabe;
    }

    private static Optional<Rennstrecke.Punkt> aushang(ConfigurationSection wurzel,
            List<String> klagen) {
        return aushang(wurzel, PFAD_AUSHANG, klagen);
    }

    /** Ein Aushang {@code [x, y, z, blick]} unter {@code pfad} - auch fuer die Spendenhalle. */
    static Optional<Rennstrecke.Punkt> aushang(ConfigurationSection wurzel, String pfad,
            List<String> klagen) {
        if (!wurzel.contains(pfad, true)) {
            return Optional.empty();
        }
        List<?> roh = wurzel.getList(pfad);
        if (roh != null && roh.size() == 4 && roh.get(0) instanceof Integer x
                && roh.get(1) instanceof Integer y && roh.get(2) instanceof Integer z
                && roh.get(3) instanceof Number blick
                && Double.isFinite(blick.doubleValue())) {
            return Optional.of(new Rennstrecke.Punkt(x, y, z, blick.floatValue()));
        }
        klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(
                wurzel.get(pfad)) + " - erwartet wird [x, y, z, blick]. Kein Aushang.");
        return Optional.empty();
    }

    private static Optional<Knopf> knopf(ConfigurationSection wurzel, List<String> klagen) {
        if (!wurzel.contains(PFAD_STARTKNOPF, true)) {
            return Optional.empty();
        }
        ConfigurationSection jagd = wurzel.getConfigurationSection(PFAD);
        int[] block = jagd == null ? null : Fundliste.drei(jagd, PFAD, "startknopf", klagen);
        return block == null ? Optional.empty()
                : Optional.of(new Knopf(block[0], block[1], block[2]));
    }

    private static Jagdstation station(ConfigurationSection block, String name,
            List<String> klagen) {
        String pfad = PFAD_STATIONEN + "." + name;
        ConfigurationSection zeilen = block.getConfigurationSection(name);
        if (zeilen == null) {
            klagen.add(pfad + " ist kein Block mit ort, bereich, block, raetsel und tipp ("
                    + Wirtschaftsliste.wieGetippt(block.get(name)) + ") - uebersprungen.");
            return null;
        }
        Optional<Fundstelle.Bereich> bereich =
                Fundstelle.Bereich.ausSchluessel(zeilen.getString("bereich"));
        if (bereich.isEmpty()) {
            klagen.add(pfad + ".bereich ist "
                    + Wirtschaftsliste.wieGetippt(zeilen.get("bereich"))
                    + " - erlaubt sind stadt und umland. Uebersprungen.");
            return null;
        }
        int[] ort = Fundliste.drei(zeilen, pfad, "block", klagen);
        if (ort == null) {
            return null;
        }
        try {
            return new Jagdstation(name, zeilen.getString("ort"), bereich.get(), ort[0],
                    ort[1], ort[2], Jagdstation.zeilen(zeilen.getString("raetsel")),
                    zeilen.getString("tipp"));
        } catch (IllegalArgumentException fehler) {
            klagen.add(pfad + ": " + fehler.getMessage() + " Uebersprungen.");
            return null;
        }
    }

    private static Jagdwerte pruefeKosmetik(Jagdwerte werte, Kosmetikwerte kosmetik,
            List<String> klagen) {
        Fundwerte.Belohnung geschafft = werte.geschafft();
        Fundwerte.Belohnung bester = werte.wochenbester();
        if (!Fundliste.taugt(geschafft, PFAD_GESCHAFFT, kosmetik, klagen)) {
            geschafft = new Fundwerte.Belohnung(geschafft.mark());
        }
        if (!Fundliste.taugt(bester, PFAD_WOCHENBESTER, kosmetik, klagen)) {
            bester = new Fundwerte.Belohnung(bester.mark());
        }
        return werte.mitBelohnungen(geschafft, bester);
    }

    private static void verwerfeDoppelte(List<Jagdstation> stationen, List<String> klagen) {
        Set<String> verworfen = new LinkedHashSet<>();
        for (int eine = 0; eine < stationen.size(); eine++) {
            for (int andere = eine + 1; andere < stationen.size(); andere++) {
                Jagdstation diese = stationen.get(eine);
                Jagdstation jene = stationen.get(andere);
                if (diese.liegtAuf(jene.x(), jene.y(), jene.z())) {
                    klagen.add("Die Stationen " + diese.schluessel() + " und "
                            + jene.schluessel() + " liegen auf demselben Block ("
                            + diese.blockText() + ") - BEIDE werden verworfen.");
                    verworfen.add(diese.schluessel());
                    verworfen.add(jene.schluessel());
                }
            }
        }
        stationen.removeIf(station -> verworfen.contains(station.schluessel()));
    }

    private static void verwerfeAufFundstueck(List<Jagdstation> stationen,
            Fundverzeichnis funde, List<String> klagen) {
        if (funde == null) {
            return;
        }
        stationen.removeIf(station -> {
            Fundstelle stelle = funde.klickAm(station.x(), station.y(), station.z());
            if (stelle == null) {
                return false;
            }
            klagen.add("Die Station " + station.schluessel() + " liegt auf dem Fundstueck "
                    + stelle.schluessel() + " (" + station.blockText() + ") - ein Klick"
                    + " faende und stempelte zugleich. Die Station wird verworfen.");
            return true;
        });
    }

    private static void verwerfeAufStartknopf(List<Jagdstation> stationen,
            Optional<Knopf> knopf, List<String> klagen) {
        if (knopf.isEmpty()) {
            return;
        }
        Knopf schild = knopf.get();
        stationen.removeIf(station -> {
            if (!schild.liegtAuf(station.x(), station.y(), station.z())) {
                return false;
            }
            klagen.add("Die Station " + station.schluessel() + " liegt auf dem Startschild ("
                    + schild.text() + ") - die Station wird verworfen.");
            return true;
        });
    }

    private static void verwerfeAusserhalb(List<Jagdstation> stationen, String welt,
            Map<String, Integer> kantenJeWelt, List<String> klagen) {
        if (stationen.isEmpty()) {
            return;
        }
        Integer kante = kantenJeWelt == null ? null : kantenJeWelt.get(welt);
        if (kante == null) {
            klagen.add(PFAD_WELT + " ist \"" + welt + "\", aber diese Welt steht nicht in"
                    + " welten: - die Stationen haetten keinen Ort. Keine gilt.");
            stationen.clear();
            return;
        }
        if (kante <= 0) {
            return;
        }
        Chunkfeld feld = Chunkfeld.ausGrenze(0, 0, kante);
        stationen.removeIf(station -> {
            if (new Quader(station.x(), station.y(), station.z(), station.x(), station.y(),
                    station.z()).liegtIn(feld)) {
                return false;
            }
            klagen.add("Die Station " + station.schluessel() + " liegt bei "
                    + station.blockText() + " und damit ausserhalb der Weltgrenze von "
                    + welt + " (Kante " + kante + ") - uebersprungen.");
            return true;
        });
    }

    private static String rechenprobe(String welt, Jagdplan plan, Jagdwerte werte,
            Optional<Rennstrecke.Punkt> aushang, Optional<Knopf> knopf) {
        String belohnung = "geschafft " + Fundliste.text(werte.geschafft()) + ", Wochenbester "
                + Fundliste.text(werte.wochenbester());
        if (!werte.an()) {
            return "Schnitzeljagd: aus (" + PFAD_AN + "). NUR BEIM START gelesen.";
        }
        if (plan.leer()) {
            return "Schnitzeljagd: keine Station - " + PFAD_STATIONEN + " ist leer. Die"
                    + " Bauseite traegt sie ein. Belohnungen: " + belohnung
                    + ". NUR BEIM START gelesen.";
        }
        int umland = 0;
        for (Jagdstation station : plan.alle()) {
            if (station.bereich() == Fundstelle.Bereich.UMLAND) {
                umland++;
            }
        }
        return "Schnitzeljagd in " + welt + ": " + plan.anzahl() + " Stationen im Vorrat ("
                + umland + " im Umland), je Woche " + werte.stationenJeWoche() + " (davon"
                + " mindestens " + werte.umlandMindestens() + " im Umland), Tipp nach "
                + werte.tippNachMinuten() + " Min., Zeitlimit " + (werte.zeitlimitMinuten() == 0
                ? "keines" : werte.zeitlimitMinuten() + " Min.") + ". Aushang "
                + aushang.map(punkt -> punkt.x() + " " + punkt.y() + " " + punkt.z())
                        .orElse("keiner") + ", Startschild "
                + knopf.map(Knopf::text).orElse("keines") + ". Belohnungen: " + belohnung
                + ". NUR BEIM START gelesen.";
    }
}
