package de.freimarken.paper;

import de.freimarken.kern.Chunkfeld;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rennplan;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Rennverzeichnis;
import de.freimarken.kern.Rennwerte;
import de.freimarken.kern.Wettbewerbswerte;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code rennen:} der {@code config.yml} - Belohnungen, geplante
 * Bootsrennen und Strecken.
 *
 * <p>Nach dem Muster von {@link Fundliste}, Zeile fuer Zeile: reine Dateiarbeit, gesammelte
 * KLAGEN statt Ausnahmen, eine kaputte Strecke faellt GANZ weg, und am Ende werden
 * Ueberschneidungen und Strecken hinter der Weltgrenze verworfen.
 *
 * <p><b>Die Schluessel der Strecken sind die der Bauseite</b> ({@code rennen.json} ueber
 * {@code einmessen.js}, eins zu eins nach YAML): {@code art}, {@code titel}, {@code start},
 * {@code boote}, {@code tore}, {@code ziel}, {@code absturz}. Wer hier einen umbenennt, bricht
 * deren Eintragung - und jede Strecke fiele mit einer Klage weg.
 *
 * <p><b>NUR BEIM START gelesen</b>, alles: Strecken sind Orte, und ein Abschnitt, von dem die
 * eine Haelfte neuladbar waere und die andere nicht, waere eine Einstellung, die nur teils
 * wirkt.
 *
 * <p><b>Der Wert ab Werk geht durch dieselben Riegel</b> wie ein eingetragener: Auch die
 * Kosmetik der Vorgabe wird gegen {@code muenzhaus.kosmetik.posten} geprueft.
 */
final class Rennliste {

    /** Der ganze Abschnitt. */
    static final String PFAD = "rennen";

    static final String PFAD_WELT = PFAD + ".welt";

    static final String PFAD_ZEITLIMIT = PFAD + ".zeitlimit-minuten";

    static final String PFAD_BELOHNUNG = PFAD + ".belohnung";

    static final String PFAD_JE_STRECKE = PFAD_BELOHNUNG + ".je-strecke";

    static final String PFAD_PLAN = PFAD + ".bootsrennen";

    static final String PFAD_STRECKEN = PFAD + ".strecken";

    /** Das geliehene Pferd der Pferderennen - tempo, sprung, leben. */
    static final String PFAD_PFERD = PFAD + ".pferd";

    /** Die Technik des Ringflugs - Schuebe, Aufwind, Landung [06.12.2026]. */
    static final String PFAD_FLUG = PFAD + ".flug";

    /** Wie lange nach dem Ziel [Nochmal] und [Zurueck] gelten [06.12.2026]. */
    static final String PFAD_RUECKWEG = PFAD + ".rueckweg-minuten";

    /** Was ein Wertungslauf kostet - 0 heisst gratis [07.12.2026, B4]. */
    static final String PFAD_STARTGELD = PFAD + ".startgeld";

    /** Abweichendes Startgeld einzelner Strecken, nach ihrem Namen [07.12.2026, B4]. */
    static final String PFAD_STARTGELD_JE_STRECKE = PFAD + ".startgeld-je-strecke";

    /** Die Welt, wenn die Zeile fehlt - Altfurt, wie in der ausgelieferten Datei. */
    static final String VORGABE_WELT = "altfurt";

    private static final String ERSTES_ZIEL = "erstes-ziel";

    private static final String WOCHENBESTER = "wochenbester";

    private static final Map<String, DayOfWeek> WOCHENTAGE = Map.ofEntries(
            Map.entry("montag", DayOfWeek.MONDAY),
            Map.entry("dienstag", DayOfWeek.TUESDAY),
            Map.entry("mittwoch", DayOfWeek.WEDNESDAY),
            Map.entry("donnerstag", DayOfWeek.THURSDAY),
            Map.entry("freitag", DayOfWeek.FRIDAY),
            Map.entry("samstag", DayOfWeek.SATURDAY),
            Map.entry("sonntag", DayOfWeek.SUNDAY));

    /** Was in der Datei stand - und woran es gehapert hat. */
    record Ergebnis(String welt, Rennverzeichnis verzeichnis, Rennwerte werte, Rennplan plan,
                    List<String> klagen, List<String> bericht) {
    }

    private Rennliste() {
    }

    /**
     * Der ganze Abschnitt {@code rennen:}.
     *
     * @param wurzel       die ganze Konfiguration, darf {@code null} sein
     * @param kantenJeWelt die Kanten aus {@code welten:}
     * @param kosmetik     die Kosmetik des Muenzhauses - gegen sie wird jede Kosmetik einer
     *                     Belohnung geprueft
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel,
            Map<String, Integer> kantenJeWelt, Kosmetikwerte kosmetik) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        String welt = VORGABE_WELT;
        Rennwerte werte = Rennwerte.VORGABE;
        Rennplan plan = Rennplan.VORGABE;
        Map<String, Teil> jeStrecke = new LinkedHashMap<>();
        List<Rennstrecke> strecken = new ArrayList<>();
        boolean abschnitt = wurzel != null && wurzel.contains(PFAD, true);
        if (!abschnitt) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe ohne Strecken"));
        } else {
            welt = welt(wurzel, klagen, bericht);
            werte = werte(wurzel, klagen, bericht);
            jeStrecke = jeStrecke(wurzel, klagen);
            plan = plan(wurzel, klagen, bericht);
            ConfigurationSection block = wurzel.getConfigurationSection(PFAD_STRECKEN);
            if (block != null) {
                for (String name : block.getKeys(false)) {
                    Rennstrecke strecke = strecke(block, name, klagen, bericht);
                    if (strecke != null) {
                        strecken.add(strecke);
                    }
                }
            }
        }
        verwerfeUeberschneidungen(strecken, klagen);
        verwerfeAusserhalb(strecken, welt, kantenJeWelt, klagen);
        Rennverzeichnis verzeichnis;
        try {
            verzeichnis = Rennverzeichnis.ausStrecken(strecken);
        } catch (IllegalArgumentException unbrauchbar) {
            klagen.add(PFAD_STRECKEN + ": " + unbrauchbar.getMessage() + " Es gilt keine"
                    + " Strecke.");
            verzeichnis = Rennverzeichnis.ohneStrecken();
        }
        werte = werte.mitStrecken(vervollstaendige(jeStrecke, verzeichnis, werte, klagen));
        if (abschnitt) {
            werte = startgeld(wurzel, werte, verzeichnis, klagen, bericht);
        }
        // AB HIER fuer jeden Weg dieselben Riegel - auch fuer die Werte ab Werk.
        werte = pruefeKosmetik(werte, kosmetik, klagen);
        pruefeVerweise(verzeichnis, plan, klagen);
        bericht.add(rechenprobe(welt, verzeichnis, werte, plan));
        return new Ergebnis(welt, verzeichnis, werte, plan, klagen, bericht);
    }

    // --- Welt und Zeitlimit -------------------------------------------------------

    private static String welt(ConfigurationSection wurzel, List<String> klagen,
            List<String> bericht) {
        if (!wurzel.contains(PFAD_WELT, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_WELT, VORGABE_WELT));
            return VORGABE_WELT;
        }
        String gelesen = wurzel.getString(PFAD_WELT);
        if (gelesen == null || gelesen.isBlank()) {
            klagen.add(PFAD_WELT + " ist " + Wirtschaftsliste.wieGetippt(
                    wurzel.get(PFAD_WELT)) + " - es gilt " + VORGABE_WELT + ".");
            return VORGABE_WELT;
        }
        return gelesen.trim().toLowerCase(Locale.ROOT);
    }

    // --- Belohnungen ----------------------------------------------------------------

    private static Rennwerte werte(ConfigurationSection wurzel, List<String> klagen,
            List<String> bericht) {
        Map<Rennstrecke.Art, Rennwerte.Paar> jeArt = new EnumMap<>(Rennstrecke.Art.class);
        for (Rennstrecke.Art art : Rennstrecke.Art.values()) {
            String pfad = PFAD_BELOHNUNG + "." + art.schluessel();
            Rennwerte.Paar vorgabe = Rennwerte.VORGABE.jeArt().get(art);
            jeArt.put(art, new Rennwerte.Paar(
                    belohnung(wurzel, pfad + "." + ERSTES_ZIEL, vorgabe.erstesZiel(), klagen,
                            bericht),
                    belohnung(wurzel, pfad + "." + WOCHENBESTER, vorgabe.wochenbester(),
                            klagen, bericht)));
        }
        Duration limit = Rennwerte.VORGABE_LIMIT;
        Long minuten = Wirtschaftsliste.ganzeZahl(wurzel, PFAD_ZEITLIMIT,
                Rennwerte.VORGABE_LIMIT.toMinutes(), klagen, bericht);
        if (minuten != null) {
            if (minuten < Rennwerte.KUERZESTES_LIMIT.toMinutes()
                    || minuten > Rennwerte.LAENGSTES_LIMIT.toMinutes()) {
                klagen.add(PFAD_ZEITLIMIT + " ist " + minuten + " - erlaubt sind "
                        + Rennwerte.KUERZESTES_LIMIT.toMinutes() + " bis "
                        + Rennwerte.LAENGSTES_LIMIT.toMinutes() + " Minuten. Es gilt "
                        + Rennwerte.VORGABE_LIMIT.toMinutes() + ".");
            } else {
                limit = Duration.ofMinutes(minuten);
            }
        }
        Duration rueckweg = Rennwerte.VORGABE_RUECKWEG;
        Long rueckMinuten = Wirtschaftsliste.ganzeZahl(wurzel, PFAD_RUECKWEG,
                Rennwerte.VORGABE_RUECKWEG.toMinutes(), klagen, bericht);
        if (rueckMinuten != null) {
            if (rueckMinuten < Rennwerte.KUERZESTER_RUECKWEG.toMinutes()
                    || rueckMinuten > Rennwerte.LAENGSTER_RUECKWEG.toMinutes()) {
                klagen.add(PFAD_RUECKWEG + " ist " + rueckMinuten + " - erlaubt sind "
                        + Rennwerte.KUERZESTER_RUECKWEG.toMinutes() + " bis "
                        + Rennwerte.LAENGSTER_RUECKWEG.toMinutes() + " Minuten. Es gilt "
                        + Rennwerte.VORGABE_RUECKWEG.toMinutes() + ".");
            } else {
                rueckweg = Duration.ofMinutes(rueckMinuten);
            }
        }
        return new Rennwerte(jeArt, Map.of(), limit, pferd(wurzel, klagen, bericht),
                flug(wurzel, klagen, bericht), rueckweg);
    }

    /** Die Technik des Ringflugs: {@code rennen.flug} [06.12.2026]. */
    private static Rennwerte.Flug flug(ConfigurationSection wurzel, List<String> klagen,
            List<String> bericht) {
        Rennwerte.Flug vorgabe = Rennwerte.Flug.VORGABE;
        if (!wurzel.contains(PFAD_FLUG, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_FLUG, "schuebe " + vorgabe.schuebe()
                    + ", schub-staerke " + vorgabe.schubStaerke() + ", aufwind-staerke "
                    + vorgabe.aufwindStaerke() + ", landung " + vorgabe.landung().schluessel()));
            return vorgabe;
        }
        double schuebe = kommazahl(wurzel, PFAD_FLUG + ".schuebe", vorgabe.schuebe(), 0,
                Rennwerte.Flug.SCHUEBE_BIS, klagen);
        double schub = kommazahl(wurzel, PFAD_FLUG + ".schub-staerke", vorgabe.schubStaerke(),
                Rennwerte.Flug.SCHUB_VON, Rennwerte.Flug.SCHUB_BIS, klagen);
        double aufwind = kommazahl(wurzel, PFAD_FLUG + ".aufwind-staerke",
                vorgabe.aufwindStaerke(), Rennwerte.Flug.AUFWIND_VON,
                Rennwerte.Flug.AUFWIND_BIS, klagen);
        Rennwerte.Landung landung = vorgabe.landung();
        String rohLandung = wurzel.getString(PFAD_FLUG + ".landung");
        if (rohLandung == null) {
            klagen.add(PFAD_FLUG + ".landung fehlt - es gilt " + landung.schluessel() + ".");
        } else {
            Optional<Rennwerte.Landung> gelesen = Rennwerte.Landung.ausSchluessel(
                    rohLandung.trim().toLowerCase(java.util.Locale.ROOT));
            if (gelesen.isPresent()) {
                landung = gelesen.get();
            } else {
                klagen.add(PFAD_FLUG + ".landung ist " + rohLandung + " - erlaubt sind"
                        + " zurueck und abbruch. Es gilt " + landung.schluessel() + ".");
            }
        }
        return new Rennwerte.Flug((int) Math.round(schuebe), schub, aufwind, landung);
    }

    /** Das geliehene Pferd: {@code rennen.pferd} mit tempo, sprung und leben. */
    private static Rennwerte.Pferd pferd(ConfigurationSection wurzel, List<String> klagen,
            List<String> bericht) {
        Rennwerte.Pferd vorgabe = Rennwerte.Pferd.VORGABE;
        if (!wurzel.contains(PFAD_PFERD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_PFERD, "tempo " + vorgabe.tempo()
                    + ", sprung " + vorgabe.sprung() + ", leben " + vorgabe.leben()));
            return vorgabe;
        }
        double tempo = kommazahl(wurzel, PFAD_PFERD + ".tempo", vorgabe.tempo(),
                Rennwerte.Pferd.TEMPO_VON, Rennwerte.Pferd.TEMPO_BIS, klagen);
        double sprung = kommazahl(wurzel, PFAD_PFERD + ".sprung", vorgabe.sprung(),
                Rennwerte.Pferd.SPRUNG_VON, Rennwerte.Pferd.SPRUNG_BIS, klagen);
        double leben = kommazahl(wurzel, PFAD_PFERD + ".leben", vorgabe.leben(),
                Rennwerte.Pferd.LEBEN_VON, Rennwerte.Pferd.LEBEN_BIS, klagen);
        // Der Bonus des eigenen Pferdes [C10]: fehlt er, gilt die Vorgabe (eine Zeile im
        // Bericht, keine Klage - eine aeltere Datei kennt ihn nicht); falsch -> Klage.
        double jeStufe = bonus(wurzel, PFAD_PFERD + ".eigen-bonus-je-stufe",
                vorgabe.eigenBonusJeStufe(), Rennwerte.Pferd.BONUS_JE_STUFE_BIS, klagen,
                bericht);
        double hoechstens = bonus(wurzel, PFAD_PFERD + ".eigen-bonus-hoechstens",
                vorgabe.eigenBonusHoechstens(), Rennwerte.Pferd.BONUS_HOECHSTENS_BIS, klagen,
                bericht);
        return new Rennwerte.Pferd(tempo, sprung, leben, jeStufe, hoechstens);
    }

    /** Ein Bonus von 0 bis {@code bis}; fehlt er, die Vorgabe mit einer Berichtzeile. */
    private static double bonus(ConfigurationSection wurzel, String pfad, double vorgabe,
            double bis, List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, String.valueOf(vorgabe)));
            return vorgabe;
        }
        return kommazahl(wurzel, pfad, vorgabe, 0.0, bis, klagen);
    }

    /** Eine Kommazahl in ihren Grenzen - sonst die Vorgabe mit einer Klage. */
    private static double kommazahl(ConfigurationSection wurzel, String pfad, double vorgabe,
            double von, double bis, List<String> klagen) {
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            klagen.add(pfad + " fehlt - es gilt " + vorgabe + ".");
            return vorgabe;
        }
        if (!(roh instanceof Number zahl) || !(zahl.doubleValue() >= von
                && zahl.doubleValue() <= bis)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erlaubt sind "
                    + von + " bis " + bis + ". Es gilt " + vorgabe + ".");
            return vorgabe;
        }
        return zahl.doubleValue();
    }

    /**
     * Das Startgeld der Wertungslaeufe: {@code rennen.startgeld} und
     * {@code rennen.startgeld-je-strecke} [07.12.2026, B4]. Eine Zeile zu einer Strecke, die
     * es nicht gibt, ist eine Klage - ausser es gibt noch gar keine Strecke.
     */
    private static Rennwerte startgeld(ConfigurationSection wurzel, Rennwerte werte,
            Rennverzeichnis verzeichnis, List<String> klagen, List<String> bericht) {
        // Ein Geldwert wie jeder andere: Sprung ueber Faktor 2 gegen die Vorgabe braucht
        // wirtschaft.sprung-bestaetigt.rennen-wertung [07.12.2026].
        long allgemein = Wirtschaftsliste.betrag(wurzel, PFAD_STARTGELD, "rennen-wertung",
                Rennwerte.VORGABE_STARTGELD, Rennwerte.HOECHSTER_BETRAG, "Mark", klagen,
                bericht);
        Map<String, Long> eigenes = new LinkedHashMap<>();
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD_STARTGELD_JE_STRECKE);
        if (block != null) {
            for (String name : block.getKeys(false)) {
                String rein = name.trim().toLowerCase(Locale.ROOT);
                String pfad = PFAD_STARTGELD_JE_STRECKE + "." + name;
                if (verzeichnis.mitNamen(rein) == null) {
                    if (!verzeichnis.leer()) {
                        klagen.add(pfad + ": Eine Strecke dieses Namens gibt es nicht - die"
                                + " Zeile wirkt nicht.");
                    }
                    continue;
                }
                // Je Strecke gegen das ALLGEMEINE Startgeld: ein Sprung ueber Faktor 2
                // braucht wirtschaft.sprung-bestaetigt.rennen-wertung-<name>. Der Name ist
                // gerechnet und steht darum NICHT in der ausgelieferten Datei (dort ist
                // startgeld-je-strecke leer); die Klage nennt ihn vollstaendig.
                String sprung = SPRUNG_JE_STRECKE + rein;
                eigenes.putIfAbsent(rein, Wirtschaftsliste.betrag(wurzel, pfad, sprung,
                        allgemein, Rennwerte.HOECHSTER_BETRAG, "Mark", klagen,
                        new ArrayList<>()));
            }
        }
        return werte.mitStartgeld(allgemein, eigenes);
    }

    /** Vorsilbe der Namen unter wirtschaft.sprung-bestaetigt je Strecke. */
    static final String SPRUNG_JE_STRECKE = "rennen-wertung-";

    /** Was {@code je-strecke} fuer eine Strecke nennt - jede Zeile darf fehlen. */
    private record Teil(Optional<Rennwerte.Belohnung> erstesZiel,
                        Optional<Rennwerte.Belohnung> wochenbester) {
    }

    /** Die Zeilen unter {@code belohnung.je-strecke}, noch ohne die Art der Strecke. */
    private static Map<String, Teil> jeStrecke(ConfigurationSection wurzel,
            List<String> klagen) {
        Map<String, Teil> gelesen = new LinkedHashMap<>();
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD_JE_STRECKE);
        if (block == null) {
            return gelesen;
        }
        for (String name : block.getKeys(false)) {
            String rein = name.trim().toLowerCase(Locale.ROOT);
            String pfad = PFAD_JE_STRECKE + "." + name;
            if (!rein.matches(Rennstrecke.MUSTER)) {
                klagen.add(pfad + ": So kann keine Strecke heissen - uebersprungen.");
                continue;
            }
            Optional<Rennwerte.Belohnung> erstes = eigeneBelohnung(wurzel,
                    pfad + "." + ERSTES_ZIEL, klagen);
            Optional<Rennwerte.Belohnung> woche = eigeneBelohnung(wurzel,
                    pfad + "." + WOCHENBESTER, klagen);
            if (erstes.isEmpty() && woche.isEmpty()) {
                klagen.add(pfad + " nennt weder " + ERSTES_ZIEL + " noch " + WOCHENBESTER
                        + " - uebersprungen.");
                continue;
            }
            gelesen.putIfAbsent(rein, new Teil(erstes, woche));
        }
        return gelesen;
    }

    /**
     * Die Belohnungen je Strecke, vervollstaendigt: Was eine Zeile nicht nennt, kommt von der
     * ART der Strecke. Eine Zeile zu einer Strecke, die es nicht gibt, ist eine Klage - ausser
     * es gibt noch gar keine Strecke (der ausgelieferte Zustand).
     */
    private static Map<String, Rennwerte.Paar> vervollstaendige(Map<String, Teil> teile,
            Rennverzeichnis verzeichnis, Rennwerte werte, List<String> klagen) {
        Map<String, Rennwerte.Paar> fertig = new LinkedHashMap<>();
        for (Map.Entry<String, Teil> eintrag : teile.entrySet()) {
            Rennstrecke strecke = verzeichnis.mitNamen(eintrag.getKey());
            if (strecke == null) {
                if (!verzeichnis.leer()) {
                    klagen.add(PFAD_JE_STRECKE + "." + eintrag.getKey() + ": Eine Strecke"
                            + " dieses Namens gibt es nicht - die Zeile wirkt nicht.");
                }
                continue;
            }
            Rennwerte.Paar art = werte.jeArt().get(strecke.art());
            fertig.put(eintrag.getKey(), new Rennwerte.Paar(
                    eintrag.getValue().erstesZiel().orElse(art.erstesZiel()),
                    eintrag.getValue().wochenbester().orElse(art.wochenbester())));
        }
        return fertig;
    }

    /** Eine Belohnung je Strecke - leer, wenn die Zeile fehlt oder nicht taugt. */
    private static Optional<Rennwerte.Belohnung> eigeneBelohnung(ConfigurationSection wurzel,
            String pfad, List<String> klagen) {
        if (!wurzel.contains(pfad, true)) {
            return Optional.empty();
        }
        List<String> stumm = new ArrayList<>();
        Rennwerte.Belohnung gelesen = belohnung(wurzel, pfad, new Rennwerte.Belohnung(0L),
                klagen, stumm);
        return Optional.of(gelesen);
    }

    /**
     * EINE Belohnung aus ihrem Block {@code { mark: 500, kosmetik: "..." }} - dieselbe Regel
     * wie bei den Fundstuecken: Fehlt der Block oder {@code mark}, gilt die Vorgabe und der
     * Bericht sagt es; was da ist und nicht taugt, ist eine Klage.
     */
    private static Rennwerte.Belohnung belohnung(ConfigurationSection wurzel, String pfad,
            Rennwerte.Belohnung vorgabe, List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, text(vorgabe)));
            return vorgabe;
        }
        ConfigurationSection block = wurzel.getConfigurationSection(pfad);
        if (block == null) {
            klagen.add(pfad + " ist kein Block wie { mark: 500 } ("
                    + Wirtschaftsliste.wieGetippt(wurzel.get(pfad)) + ") - es gilt die"
                    + " Vorgabe: " + text(vorgabe) + ".");
            return vorgabe;
        }
        long mark = vorgabe.mark();
        Object roh = block.get("mark");
        if (roh == null) {
            bericht.add(Wirtschaftsliste.fehltText(pfad + ".mark", vorgabe.mark() + " Mark"));
        } else if (!(roh instanceof Integer || roh instanceof Long)
                || ((Number) roh).longValue() < 0L
                || ((Number) roh).longValue() > Rennwerte.HOECHSTER_BETRAG) {
            klagen.add(pfad + ".mark ist " + Wirtschaftsliste.wieGetippt(roh) + " - erlaubt"
                    + " ist eine ganze Zahl von 0 bis " + Rennwerte.HOECHSTER_BETRAG
                    + ". Es gilt die Vorgabe " + vorgabe.mark() + " Mark.");
        } else {
            mark = ((Number) roh).longValue();
        }
        Optional<String> kosmetik = Optional.empty();
        Object posten = block.get("kosmetik");
        if (posten instanceof String text && !text.isBlank()) {
            kosmetik = Optional.of(text.trim().toLowerCase(Locale.ROOT));
        } else if (posten != null && !(posten instanceof String)) {
            klagen.add(pfad + ".kosmetik ist " + Wirtschaftsliste.wieGetippt(posten)
                    + " - erwartet wird der Schluessel eines Postens aus"
                    + " muenzhaus.kosmetik.posten. Diese Belohnung hat keine Kosmetik.");
        }
        try {
            return new Rennwerte.Belohnung(mark, kosmetik);
        } catch (IllegalArgumentException fehler) {
            klagen.add(pfad + ": " + fehler.getMessage() + " Diese Belohnung hat keine"
                    + " Kosmetik.");
            return new Rennwerte.Belohnung(mark);
        }
    }

    /**
     * Jede Kosmetik muss ein Posten sein, der einem SPIELER gehoert - sonst faellt sie mit
     * einer Klage weg. Die Mark bleiben.
     */
    private static Rennwerte pruefeKosmetik(Rennwerte werte, Kosmetikwerte kosmetik,
            List<String> klagen) {
        Rennwerte geprueft = werte;
        for (Rennstrecke.Art art : Rennstrecke.Art.values()) {
            String pfad = PFAD_BELOHNUNG + "." + art.schluessel();
            Rennwerte.Paar paar = werte.jeArt().get(art);
            Rennwerte.Paar neu = new Rennwerte.Paar(
                    taugt(paar.erstesZiel(), pfad + "." + ERSTES_ZIEL, kosmetik, klagen),
                    taugt(paar.wochenbester(), pfad + "." + WOCHENBESTER, kosmetik, klagen));
            geprueft = geprueft.mitArt(art, neu);
        }
        Map<String, Rennwerte.Paar> strecken = new LinkedHashMap<>();
        for (Map.Entry<String, Rennwerte.Paar> eintrag : werte.jeStrecke().entrySet()) {
            String pfad = PFAD_JE_STRECKE + "." + eintrag.getKey();
            strecken.put(eintrag.getKey(), new Rennwerte.Paar(
                    taugt(eintrag.getValue().erstesZiel(), pfad + "." + ERSTES_ZIEL, kosmetik,
                            klagen),
                    taugt(eintrag.getValue().wochenbester(), pfad + "." + WOCHENBESTER,
                            kosmetik, klagen)));
        }
        return geprueft.mitStrecken(strecken);
    }

    private static Rennwerte.Belohnung taugt(Rennwerte.Belohnung belohnung, String pfad,
            Kosmetikwerte kosmetik, List<String> klagen) {
        if (belohnung.kosmetik().isEmpty()) {
            return belohnung;
        }
        String schluessel = belohnung.kosmetik().get();
        Optional<Kosmetikposten> posten = kosmetik.posten(schluessel);
        if (posten.isEmpty()) {
            klagen.add(pfad + ".kosmetik ist \"" + schluessel + "\", aber diesen Posten gibt es"
                    + " in muenzhaus.kosmetik.posten nicht. Diese Belohnung hat keine"
                    + " Kosmetik, bis er dort steht.");
            return new Rennwerte.Belohnung(belohnung.mark());
        }
        if (posten.get().art().traeger() != Kosmetikart.Traeger.SPIELER) {
            klagen.add(pfad + ".kosmetik ist \"" + schluessel + "\", und das ist Schmuck einer"
                    + " Freistadt (" + posten.get().art().schluessel() + ") - einem Spieler"
                    + " gehoert er nie. Diese Belohnung hat keine Kosmetik.");
            return new Rennwerte.Belohnung(belohnung.mark());
        }
        return belohnung;
    }

    // --- Die geplanten Bootsrennen ---------------------------------------------------

    private static Rennplan plan(ConfigurationSection wurzel, List<String> klagen,
            List<String> bericht) {
        Rennplan vorgabe = Rennplan.VORGABE;
        if (!wurzel.contains(PFAD_PLAN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_PLAN, "die Vorgabe des Programms"));
            return vorgabe;
        }
        Boolean an = Wirtschaftsliste.jaNein(wurzel, PFAD_PLAN + ".an", vorgabe.an(), klagen,
                bericht);
        String strecke = vorgabe.strecke();
        Object rohStrecke = wurzel.get(PFAD_PLAN + ".strecke");
        if (rohStrecke == null) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_PLAN + ".strecke", strecke));
        } else if (!(rohStrecke instanceof String wort) || wort.isBlank()) {
            klagen.add(PFAD_PLAN + ".strecke ist " + Wirtschaftsliste.wieGetippt(rohStrecke)
                    + " - es gilt " + strecke + ".");
        } else {
            strecke = wort.trim().toLowerCase(Locale.ROOT);
        }
        Set<DayOfWeek> tage = tage(wurzel, vorgabe.tage(), klagen, bericht);
        LocalTime beginn = beginn(wurzel, vorgabe.beginn(), klagen, bericht);
        int anmeldung = zahl(wurzel, PFAD_PLAN + ".anmeldung-minuten",
                vorgabe.anmeldungMinuten(), 1, Rennplan.LAENGSTE_ANMELDUNG, klagen, bericht);
        long startgeld = Wirtschaftsliste.betrag(wurzel, PFAD_PLAN + ".startgeld",
                "rennen-startgeld", vorgabe.startgeld(), Rennplan.HOECHSTER_BETRAG, "Mark",
                klagen, bericht);
        long zuschuss = Wirtschaftsliste.betrag(wurzel, PFAD_PLAN + ".zuschuss",
                "rennen-zuschuss", vorgabe.zuschuss(), Rennplan.HOECHSTER_BETRAG, "Mark",
                klagen, bericht);
        List<Integer> verteilung = verteilung(wurzel, vorgabe.verteilungProzent(), klagen,
                bericht);
        int mindestens = zahl(wurzel, PFAD_PLAN + ".mindestens", vorgabe.mindestens(), 1,
                de.freimarken.kern.Rennstrecke.HOECHSTE_BOOTE, klagen, bericht);
        int countdown = zahl(wurzel, PFAD_PLAN + ".countdown-sekunden",
                vorgabe.countdownSekunden(), 3, Rennplan.LAENGSTER_COUNTDOWN, klagen, bericht);
        int hoechstens = zahl(wurzel, PFAD_PLAN + ".hoechstens-minuten",
                vorgabe.hoechstensMinuten(), 1, Rennplan.LAENGSTES_RENNEN, klagen, bericht);
        int abschlag = zahl(wurzel, PFAD_PLAN + ".abschlag-prozent",
                vorgabe.abschlagProzent(), 0, Wettbewerbswerte.HOECHSTER_ABSCHLAG, klagen,
                bericht);
        return new Rennplan(an == null ? vorgabe.an() : an, strecke, tage, beginn, anmeldung,
                startgeld, zuschuss, verteilung, mindestens, countdown, hoechstens, abschlag);
    }

    private static int zahl(ConfigurationSection wurzel, String pfad, int vorgabe, int von,
            int bis, List<String> klagen, List<String> bericht) {
        Long gelesen = Wirtschaftsliste.ganzeZahl(wurzel, pfad, vorgabe, klagen, bericht);
        if (gelesen == null) {
            return vorgabe;
        }
        if (gelesen < von || gelesen > bis) {
            klagen.add(pfad + " ist " + gelesen + " - erlaubt sind " + von + " bis " + bis
                    + ". " + Wirtschaftsliste.esBleibt(vorgabe));
            return vorgabe;
        }
        return gelesen.intValue();
    }

    private static Set<DayOfWeek> tage(ConfigurationSection wurzel, Set<DayOfWeek> vorgabe,
            List<String> klagen, List<String> bericht) {
        String pfad = PFAD_PLAN + ".tage";
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, "samstag"));
            return vorgabe;
        }
        List<?> roh = wurzel.getList(pfad);
        if (roh == null) {
            klagen.add(pfad + " ist keine Liste von Wochentagen - erwartet wird [samstag,"
                    + " sonntag]. " + Wirtschaftsliste.esBleibt("samstag"));
            return vorgabe;
        }
        Set<DayOfWeek> gefunden = new LinkedHashSet<>();
        for (Object eintrag : roh) {
            DayOfWeek tag = WOCHENTAGE.get(String.valueOf(eintrag).trim()
                    .toLowerCase(Locale.ROOT));
            if (tag == null) {
                klagen.add(pfad + ": \"" + eintrag + "\" ist kein Wochentag - erwartet wird"
                        + " montag bis sonntag. Dieser Eintrag faellt weg.");
                continue;
            }
            gefunden.add(tag);
        }
        return Set.copyOf(gefunden);
    }

    private static LocalTime beginn(ConfigurationSection wurzel, LocalTime vorgabe,
            List<String> klagen, List<String> bericht) {
        String pfad = PFAD_PLAN + ".beginn";
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, vorgabe.toString()));
            return vorgabe;
        }
        if (!(roh instanceof String wort)) {
            klagen.add(pfad + " ist keine Uhrzeit in Anfuehrungszeichen ("
                    + Wirtschaftsliste.wieGetippt(roh) + ") - erwartet wird \"19:00\" MIT den"
                    + " Anfuehrungszeichen. " + Wirtschaftsliste.esBleibt(vorgabe.toString()));
            return vorgabe;
        }
        try {
            return LocalTime.parse(wort.trim());
        } catch (DateTimeParseException kaputt) {
            klagen.add(pfad + " ist \"" + wort + "\" und damit keine Uhrzeit - erwartet wird"
                    + " Stunde:Minute wie \"19:00\". "
                    + Wirtschaftsliste.esBleibt(vorgabe.toString()));
            return vorgabe;
        }
    }

    private static List<Integer> verteilung(ConfigurationSection wurzel, List<Integer> vorgabe,
            List<String> klagen, List<String> bericht) {
        String pfad = PFAD_PLAN + ".verteilung-prozent";
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, vorgabe + " Prozent"));
            return vorgabe;
        }
        List<?> roh = wurzel.getList(pfad);
        if (roh == null || roh.isEmpty()) {
            klagen.add(pfad + " ist keine Liste von Prozentsaetzen - erwartet wird [50, 30,"
                    + " 20]. " + Wirtschaftsliste.esBleibt(vorgabe.toString()));
            return vorgabe;
        }
        List<Integer> anteile = new ArrayList<>();
        long summe = 0L;
        for (Object eintrag : roh) {
            if (!(eintrag instanceof Integer zahl) || zahl < 1 || zahl > 100) {
                klagen.add(pfad + ": \"" + eintrag + "\" ist kein Prozentsatz von 1 bis 100 -"
                        + " die GANZE Verteilung ist verworfen. "
                        + Wirtschaftsliste.esBleibt(vorgabe.toString()));
                return vorgabe;
            }
            summe += zahl;
            anteile.add(zahl);
        }
        if (summe > 100L) {
            klagen.add(pfad + " ergibt " + summe + " Prozent und damit mehr als den Topf -"
                    + " verworfen. " + Wirtschaftsliste.esBleibt(vorgabe.toString()));
            return vorgabe;
        }
        return List.copyOf(anteile);
    }

    // --- Die Strecken -------------------------------------------------------------------

    /** EINE Strecke aus ihrem Block - oder {@code null}, wenn die Zeilen nicht taugen. */
    private static Rennstrecke strecke(ConfigurationSection block, String name,
            List<String> klagen, List<String> bericht) {
        String pfad = PFAD_STRECKEN + "." + name;
        ConfigurationSection zeilen = block.getConfigurationSection(name);
        if (zeilen == null) {
            klagen.add(pfad + " ist kein Block mit art, titel, start, tore und ziel ("
                    + Wirtschaftsliste.wieGetippt(block.get(name)) + ") - uebersprungen.");
            return null;
        }
        Optional<Rennstrecke.Art> art = Rennstrecke.Art.ausSchluessel(zeilen.getString("art"));
        if (art.isEmpty()) {
            klagen.add(pfad + ".art ist " + Wirtschaftsliste.wieGetippt(zeilen.get("art"))
                    + " - erlaubt sind boot, lauf, pferd, flug und schiessen. Uebersprungen.");
            return null;
        }
        boolean schiessen = art.get() == Rennstrecke.Art.SCHIESSEN;
        Quader start = bereich(zeilen.get("start"), pfad + ".start", klagen);
        // Der Schiessstand hat kein Ziel: alle Scheiben getroffen IST das Ziel. Die Zeile
        // ziel steht dort fuer den Stand selbst.
        Quader ziel = schiessen ? start : bereich(zeilen.get("ziel"), pfad + ".ziel", klagen);
        if (start == null || ziel == null) {
            return null;
        }
        if (schiessen && zeilen.contains("ziel", true)) {
            klagen.add(pfad + ".ziel: Der Schiessstand hat kein Ziel - alle Scheiben getroffen"
                    + " ist das Ziel. Die Zeile wird uebergangen.");
        }
        List<Rennstrecke.Punkt> boote = new ArrayList<>();
        String plaetze = art.get() == Rennstrecke.Art.PFERD ? "pferde" : "boote";
        if (art.get().mitPlaetzen()) {
            List<?> roh = zeilen.getList(plaetze);
            if (roh == null) {
                klagen.add(pfad + "." + plaetze + " fehlt - die Strecke braucht Plaetze wie"
                        + " [[12, -58, 162, 90]]. Uebersprungen.");
                return null;
            }
            for (int nummer = 0; nummer < roh.size(); nummer++) {
                Rennstrecke.Punkt platz = punkt(roh.get(nummer),
                        pfad + "." + plaetze + "[" + (nummer + 1) + "]", klagen);
                if (platz == null) {
                    return null;
                }
                boote.add(platz);
            }
        }
        for (String fremd : List.of("boote", "pferde")) {
            if (!(art.get().mitPlaetzen() && fremd.equals(plaetze))
                    && zeilen.contains(fremd, true)) {
                klagen.add(pfad + "." + fremd + ": Diese Plaetze gehoeren nicht zu einer"
                        + " Strecke der Art " + art.get().schluessel() + " - die Zeile wird"
                        + " uebergangen.");
            }
        }
        List<Rennstrecke.Tor> tore = new ArrayList<>();
        if (schiessen) {
            List<?> rohScheiben = zeilen.getList("scheiben");
            if (rohScheiben == null) {
                klagen.add(pfad + ".scheiben fehlt - ein Schiessstand braucht seine Scheiben"
                        + " wie [[40, -59, 150], [44, -58, 152]]. Uebersprungen.");
                return null;
            }
            for (int nummer = 0; nummer < rohScheiben.size(); nummer++) {
                int[] ort = zahlen(rohScheiben.get(nummer), 3,
                        pfad + ".scheiben[" + (nummer + 1) + "]", klagen);
                if (ort == null) {
                    return null;
                }
                tore.add(Rennstrecke.Tor.boot(new Quader(ort[0], ort[1], ort[2], ort[0],
                        ort[1], ort[2])));
            }
            if (zeilen.contains("tore", true)) {
                klagen.add(pfad + ".tore: Der Schiessstand hat Scheiben statt Tore - die"
                        + " Zeile wird uebergangen.");
            }
        } else if (zeilen.contains("scheiben", true)) {
            klagen.add(pfad + ".scheiben: Scheiben gibt es nur am Schiessstand - die Zeile"
                    + " wird uebergangen.");
        }
        List<?> rohTore = schiessen ? List.of() : zeilen.getList("tore");
        if (rohTore == null) {
            klagen.add(pfad + ".tore fehlt - eine Strecke braucht ihre Tore in Reihenfolge."
                    + " Uebersprungen.");
            return null;
        }
        for (int nummer = 0; nummer < rohTore.size(); nummer++) {
            Rennstrecke.Tor tor = tor(rohTore.get(nummer), art.get(),
                    pfad + ".tore[" + (nummer + 1) + "]", klagen);
            if (tor == null) {
                return null;
            }
            tore.add(tor);
        }
        OptionalInt absturz = OptionalInt.empty();
        Object rohAbsturz = zeilen.get("absturz");
        if (rohAbsturz != null) {
            if (art.get() != Rennstrecke.Art.LAUF) {
                klagen.add(pfad + ".absturz: Eine Absturzhoehe gibt es nur bei einem Lauf -"
                        + " die Zeile wird uebergangen.");
            } else if (rohAbsturz instanceof Integer hoehe) {
                absturz = OptionalInt.of(hoehe);
            } else {
                klagen.add(pfad + ".absturz ist " + Wirtschaftsliste.wieGetippt(rohAbsturz)
                        + " - erwartet wird eine ganze Zahl (die y-Hoehe). Uebersprungen.");
                return null;
            }
        }
        Optional<Rennstrecke.Punkt> ausstieg = Optional.empty();
        if (zeilen.contains("ausstieg", true)) {
            if (art.get() != Rennstrecke.Art.BOOT) {
                klagen.add(pfad + ".ausstieg: Einen Ausstieg gibt es nur bei einem Boot - die"
                        + " Zeile wird uebergangen.");
            } else {
                Rennstrecke.Punkt punkt = punkt(zeilen.get("ausstieg"), pfad + ".ausstieg",
                        klagen);
                if (punkt == null) {
                    return null;
                }
                ausstieg = Optional.of(punkt);
            }
        }
        Rennstrecke strecke;
        try {
            strecke = new Rennstrecke(name, art.get(), zeilen.getString("titel"), start, boote,
                    tore, ziel, absturz, ausstieg, aufwinde(zeilen, art.get(), pfad, klagen));
        } catch (IllegalArgumentException fehler) {
            klagen.add(pfad + ": " + fehler.getMessage() + " Uebersprungen.");
            return null;
        }
        if (strecke.art() == Rennstrecke.Art.BOOT && strecke.ausstieg().isEmpty()) {
            bericht.add(pfad + ".ausstieg fehlt - wer aus dem Boot kommt, steht am"
                    + " Startbereich auf dem ersten festen Block ueber dem Wasser.");
        }
        for (Rennstrecke.Punkt platz : strecke.boote()) {
            if (!strecke.imStart(platz.x(), platz.y(), platz.z())) {
                // Keine Absage: Die Strecke geht - nur laeuft die Zeit dann ab dem ersten
                // Ruderschlag statt ab dem Verlassen des Anlegers.
                klagen.add("Der Platz " + platz.x() + "/" + platz.y() + "/" + platz.z()
                        + " der Strecke " + strecke.schluessel() + " liegt nicht im"
                        + " Startbereich " + strecke.start().alsText() + " - die Zeit laeuft"
                        + " dort ab dem ersten Ruderschlag.");
            }
        }
        return strecke;
    }

    /** Ein Tor aus seinem Block {@code { von, bis, zurueck, abschnitt }}. */
    private static Rennstrecke.Tor tor(Object roh, Rennstrecke.Art art, String pfad,
            List<String> klagen) {
        Map<?, ?> zeilen = karte(roh);
        if (zeilen == null) {
            klagen.add(pfad + " ist kein Block wie { von: [..], bis: [..] } ("
                    + Wirtschaftsliste.wieGetippt(roh) + ") - die Strecke wird"
                    + " uebersprungen.");
            return null;
        }
        Quader bereich = bereich(zeilen, pfad, klagen);
        if (bereich == null) {
            return null;
        }
        if (art == Rennstrecke.Art.FLUG) {
            return ring(zeilen, bereich, pfad, klagen);
        }
        if (art != Rennstrecke.Art.LAUF) {
            // Ruecksetzpunkt und Abschnitt gibt es nur bei Lauf und Ringflug.
            return Rennstrecke.Tor.boot(bereich);
        }
        Rennstrecke.Punkt zurueck = punkt(zeilen.get("zurueck"), pfad + ".zurueck", klagen);
        if (zurueck == null) {
            return null;
        }
        Object abschnitt = zeilen.get("abschnitt");
        if (!(abschnitt instanceof Integer nummer)) {
            klagen.add(pfad + ".abschnitt ist " + Wirtschaftsliste.wieGetippt(abschnitt)
                    + " - erwartet wird 1, 2 oder 3. Die Strecke wird uebersprungen.");
            return null;
        }
        return Rennstrecke.Tor.lauf(bereich, zurueck, nummer);
    }

    /**
     * Ein Ring des Ringflugs {@code { von, bis, zurueck, abschnitt, schub }} [06.12.2026].
     * Nur von und bis sind Pflicht: Ein Ring ohne zurueck nimmt den eines frueheren, und
     * eine kaputte Zusatzzeile kostet nur diese Zeile - nie die ganze Strecke.
     */
    private static Rennstrecke.Tor ring(Map<?, ?> zeilen, Quader bereich, String pfad,
            List<String> klagen) {
        Rennstrecke.Punkt zurueck = null;
        if (zeilen.get("zurueck") != null) {
            List<String> fehler = new ArrayList<>();
            zurueck = punkt(zeilen.get("zurueck"), pfad + ".zurueck", fehler);
            if (zurueck == null) {
                klagen.add(pfad + ".zurueck ist " + Wirtschaftsliste.wieGetippt(
                        zeilen.get("zurueck")) + " - erwartet wird [x, y, z, blick]. Der Ring"
                        + " hat keinen eigenen Ruecksetzpunkt.");
            }
        }
        int abschnitt = 0;
        Object rohAbschnitt = zeilen.get("abschnitt");
        if (rohAbschnitt != null) {
            if (rohAbschnitt instanceof Integer nummer && nummer >= 0
                    && nummer <= Rennstrecke.HOECHSTER_ABSCHNITT) {
                abschnitt = nummer;
            } else {
                klagen.add(pfad + ".abschnitt ist " + Wirtschaftsliste.wieGetippt(rohAbschnitt)
                        + " - erwartet wird 0 bis " + Rennstrecke.HOECHSTER_ABSCHNITT
                        + ". Es gilt 0.");
            }
        }
        double schub = 0.0;
        Object rohSchub = zeilen.get("schub");
        if (rohSchub != null) {
            if (rohSchub instanceof Number zahl && (zahl.doubleValue() == 0.0
                    || (zahl.doubleValue() >= Rennstrecke.KLEINSTER_SCHUB
                            && zahl.doubleValue() <= Rennstrecke.HOECHSTER_SCHUB))) {
                schub = zahl.doubleValue();
            } else {
                klagen.add(pfad + ".schub ist " + Wirtschaftsliste.wieGetippt(rohSchub)
                        + " - erlaubt sind 0 oder " + Rennstrecke.KLEINSTER_SCHUB + " bis "
                        + Rennstrecke.HOECHSTER_SCHUB + ". Der Ring hat keinen Schub.");
            }
        }
        return Rennstrecke.Tor.flug(bereich, zurueck, abschnitt, schub);
    }

    /**
     * Die Aufwinde eines Ringflugs {@code aufwinde: - { von, bis, staerke }} [06.12.2026].
     * Ein kaputter Eintrag kostet nur sich selbst.
     */
    private static List<Rennstrecke.Aufwind> aufwinde(ConfigurationSection zeilen,
            Rennstrecke.Art art, String pfad, List<String> klagen) {
        if (!zeilen.contains("aufwinde", true)) {
            return List.of();
        }
        if (art != Rennstrecke.Art.FLUG) {
            klagen.add(pfad + ".aufwinde: Aufwinde gibt es nur beim Ringflug - die Zeile wird"
                    + " uebergangen.");
            return List.of();
        }
        List<?> roh = zeilen.getList("aufwinde");
        if (roh == null) {
            klagen.add(pfad + ".aufwinde ist keine Liste - die Zeile wird uebergangen.");
            return List.of();
        }
        List<Rennstrecke.Aufwind> aufwinde = new ArrayList<>();
        for (int nummer = 0; nummer < roh.size(); nummer++) {
            String hier = pfad + ".aufwinde[" + (nummer + 1) + "]";
            Map<?, ?> eintrag = karte(roh.get(nummer));
            List<String> fehler = new ArrayList<>();
            Quader bereich = eintrag == null ? null : bereich(eintrag, hier, fehler);
            double staerke = 0.0;
            Object rohStaerke = eintrag == null ? null : eintrag.get("staerke");
            if (rohStaerke instanceof Number zahl) {
                staerke = zahl.doubleValue();
            } else if (rohStaerke != null) {
                staerke = -1.0;
            }
            try {
                if (bereich == null) {
                    throw new IllegalArgumentException("erwartet wird { von: [x, y, z],"
                            + " bis: [x, y, z], staerke: 0.6 }");
                }
                Rennstrecke.Aufwind aufwind = new Rennstrecke.Aufwind(bereich, staerke);
                if (bereich.bloecke() > Rennstrecke.HOECHSTE_BLOECKE) {
                    throw new IllegalArgumentException("der Bereich hat " + bereich.bloecke()
                            + " Bloecke, erlaubt sind " + Rennstrecke.HOECHSTE_BLOECKE);
                }
                aufwinde.add(aufwind);
            } catch (IllegalArgumentException falsch) {
                klagen.add(hier + " taugt nicht (" + Wirtschaftsliste.wieGetippt(
                        roh.get(nummer)) + "): " + falsch.getMessage() + " - der Aufwind wird"
                        + " uebergangen.");
            }
        }
        if (aufwinde.size() > Rennstrecke.HOECHSTE_AUFWINDE) {
            klagen.add(pfad + ".aufwinde: " + aufwinde.size() + " Aufwinde, erlaubt sind "
                    + Rennstrecke.HOECHSTE_AUFWINDE + " - die uebrigen werden uebergangen.");
            return List.copyOf(aufwinde.subList(0, Rennstrecke.HOECHSTE_AUFWINDE));
        }
        return List.copyOf(aufwinde);
    }

    /** Ein Bereich aus {@code { von: [x, y, z], bis: [x, y, z] }}. */
    private static Quader bereich(Object roh, String pfad, List<String> klagen) {
        Map<?, ?> zeilen = karte(roh);
        if (zeilen == null) {
            klagen.add(pfad + " ist kein Block wie { von: [10, -58, 158], bis: [32, -55, 163] }"
                    + " (" + Wirtschaftsliste.wieGetippt(roh) + ") - die Strecke wird"
                    + " uebersprungen.");
            return null;
        }
        int[] von = zahlen(zeilen.get("von"), 3, pfad + ".von", klagen);
        int[] bis = zahlen(zeilen.get("bis"), 3, pfad + ".bis", klagen);
        if (von == null || bis == null) {
            return null;
        }
        return new Quader(von[0], von[1], von[2], bis[0], bis[1], bis[2]);
    }

    /** Ein Punkt aus {@code [x, y, z, blick]} - der Blick darf eine Kommazahl sein. */
    private static Rennstrecke.Punkt punkt(Object roh, String pfad, List<String> klagen) {
        if (roh == null) {
            klagen.add(pfad + " fehlt - erwartet werden vier Zahlen wie [12, -58, 162, 90]:"
                    + " x, y, z und die Blickrichtung. Die Strecke wird uebersprungen.");
            return null;
        }
        if (!(roh instanceof List<?> liste) || liste.size() != 4) {
            klagen.add(pfad + " ist keine Liste aus VIER Zahlen wie [12, -58, 162, 90] ("
                    + Wirtschaftsliste.wieGetippt(roh) + ") - die Strecke wird"
                    + " uebersprungen.");
            return null;
        }
        int[] ort = zahlen(liste.subList(0, 3), 3, pfad, klagen);
        if (ort == null) {
            return null;
        }
        if (!(liste.get(3) instanceof Number blick)) {
            klagen.add(pfad + " hat an Stelle 4 keine Blickrichtung ("
                    + Wirtschaftsliste.wieGetippt(liste.get(3)) + ") - die Strecke wird"
                    + " uebersprungen.");
            return null;
        }
        return new Rennstrecke.Punkt(ort[0], ort[1], ort[2], blick.floatValue());
    }

    /** So viele ganze Zahlen aus einer Liste - oder {@code null} mit einer Klage. */
    private static int[] zahlen(Object roh, int anzahl, String pfad, List<String> klagen) {
        if (!(roh instanceof List<?> liste) || liste.size() != anzahl) {
            klagen.add(pfad + " ist keine Liste aus " + anzahl + " ganzen Zahlen ("
                    + Wirtschaftsliste.wieGetippt(roh) + ") - die Strecke wird"
                    + " uebersprungen.");
            return null;
        }
        int[] zahlen = new int[anzahl];
        for (int stelle = 0; stelle < anzahl; stelle++) {
            Object wert = liste.get(stelle);
            if (!(wert instanceof Integer || wert instanceof Long)
                    || Math.abs(((Number) wert).longValue()) > Integer.MAX_VALUE) {
                klagen.add(pfad + " hat an Stelle " + (stelle + 1) + " keine ganze Zahl ("
                        + Wirtschaftsliste.wieGetippt(wert) + ") - die Strecke wird"
                        + " uebersprungen.");
                return null;
            }
            zahlen[stelle] = ((Number) wert).intValue();
        }
        return zahlen;
    }

    /** Ein Block als Karte - Bukkit liefert ihn je nach Stelle als Abschnitt oder als Map. */
    private static Map<?, ?> karte(Object roh) {
        if (roh instanceof ConfigurationSection abschnitt) {
            return abschnitt.getValues(false);
        }
        if (roh instanceof Map<?, ?> karte) {
            return karte;
        }
        return null;
    }

    /** Zwei Strecken, deren Startbereiche sich Bloecke teilen, werden BEIDE verworfen. */
    private static void verwerfeUeberschneidungen(List<Rennstrecke> strecken,
            List<String> klagen) {
        Set<String> verworfen = new LinkedHashSet<>();
        for (int eine = 0; eine < strecken.size(); eine++) {
            for (int andere = eine + 1; andere < strecken.size(); andere++) {
                Rennstrecke diese = strecken.get(eine);
                Rennstrecke jene = strecken.get(andere);
                if (diese.start().schneidet(jene.start())) {
                    klagen.add("Die Startbereiche der Strecken " + diese.schluessel() + " und "
                            + jene.schluessel() + " haben Bloecke gemeinsam - welche ein Klick"
                            + " dort startet, entschiede die Reihenfolge. BEIDE werden"
                            + " verworfen.");
                    verworfen.add(diese.schluessel());
                    verworfen.add(jene.schluessel());
                }
            }
        }
        strecken.removeIf(strecke -> verworfen.contains(strecke.schluessel()));
    }

    /** Eine Strecke hinter der Weltgrenze wird verworfen - dort faehrt niemand. */
    private static void verwerfeAusserhalb(List<Rennstrecke> strecken, String welt,
            Map<String, Integer> kantenJeWelt, List<String> klagen) {
        if (strecken.isEmpty()) {
            return;
        }
        Integer kante = kantenJeWelt == null ? null : kantenJeWelt.get(welt);
        if (kante == null) {
            klagen.add(PFAD_WELT + " ist \"" + welt + "\", aber diese Welt steht nicht in"
                    + " welten: - die Strecken haetten keinen Ort. Keine gilt.");
            strecken.clear();
            return;
        }
        if (kante <= 0) {
            return;
        }
        Chunkfeld feld = Chunkfeld.ausGrenze(0, 0, kante);
        strecken.removeIf(strecke -> {
            List<Quader> bereiche = new ArrayList<>(List.of(strecke.start(), strecke.ziel()));
            strecke.tore().forEach(tor -> bereiche.add(tor.bereich()));
            for (Quader bereich : bereiche) {
                if (!bereich.liegtIn(feld)) {
                    klagen.add("Die Strecke " + strecke.schluessel() + " reicht bis "
                            + bereich.alsText() + " und damit ueber die Weltgrenze von " + welt
                            + " (Kante " + kante + ") - uebersprungen.");
                    return true;
                }
            }
            return false;
        });
    }

    /** Das Bootsrennen nennt eine Strecke - gibt es sie, und taugt sie? */
    private static void pruefeVerweise(Rennverzeichnis verzeichnis, Rennplan plan,
            List<String> klagen) {
        if (verzeichnis.leer()) {
            return;
        }
        if (plan.greift()) {
            Rennstrecke strecke = verzeichnis.mitNamen(plan.strecke());
            if (strecke == null) {
                klagen.add(PFAD_PLAN + ".strecke ist \"" + plan.strecke() + "\", aber diese"
                        + " Strecke gibt es nicht - es finden keine geplanten Bootsrennen"
                        + " statt.");
            } else if (strecke.art() != Rennstrecke.Art.BOOT) {
                klagen.add(PFAD_PLAN + ".strecke ist \"" + plan.strecke() + "\", und das ist"
                        + " ein Lauf - geplante Rennen gibt es nur mit dem Boot.");
            } else if (strecke.boote().size() < plan.mindestens()) {
                klagen.add(PFAD_PLAN + ".mindestens ist " + plan.mindestens() + ", aber "
                        + plan.strecke() + " hat nur " + strecke.boote().size()
                        + " Liegeplaetze - kein Rennen kaeme zustande.");
            }
        }
    }

    /** Die Zeile, die nennt, was gilt. */
    private static String rechenprobe(String welt, Rennverzeichnis verzeichnis, Rennwerte werte,
            Rennplan plan) {
        StringBuilder belohnungen = new StringBuilder();
        for (Rennstrecke.Art art : Rennstrecke.Art.values()) {
            Rennwerte.Paar paar = werte.jeArt().get(art);
            belohnungen.append(art.schluessel()).append(": erstes Ziel ")
                    .append(text(paar.erstesZiel())).append(", Wochenbester ")
                    .append(text(paar.wochenbester())).append("; ");
        }
        if (!werte.jeStrecke().isEmpty()) {
            belohnungen.append("eigene Belohnungen fuer ").append(werte.jeStrecke().keySet())
                    .append("; ");
        }
        String regatta = plan.greift()
                ? "Bootsrennen auf " + plan.strecke() + " um " + plan.beginn() + " an "
                        + plan.tage().size() + " Wochentag(en), Startgeld " + plan.startgeld()
                        + ", Zuschuss " + plan.zuschuss() + ", Verteilung "
                        + plan.verteilungProzent() + " Prozent"
                : "keine geplanten Bootsrennen";
        if (verzeichnis.leer()) {
            return "Rennen: keine Strecke - " + PFAD_STRECKEN + " ist leer. Die Bauseite traegt"
                    + " sie ein, sobald die Kurse stehen. " + belohnungen + regatta
                    + ". NUR BEIM START gelesen.";
        }
        List<String> namen = new ArrayList<>();
        verzeichnis.alle().forEach(strecke -> namen.add(strecke.schluessel() + " ("
                + strecke.art().schluessel() + ", " + strecke.anzahlTore()
                + (strecke.art() == Rennstrecke.Art.SCHIESSEN ? " Scheiben"
                        : strecke.art() == Rennstrecke.Art.FLUG ? " Ringe" : " Tore")
                + (strecke.art().mitPlaetzen() ? ", " + strecke.boote().size() + " Plaetze"
                        : "") + ")"));
        return "Rennen in " + welt + ": " + String.join(", ", namen) + ". " + belohnungen
                + regatta + ". Leihpferd: tempo " + werte.pferd().tempo() + ", sprung "
                + werte.pferd().sprung() + ", leben " + werte.pferd().leben()
                + ". Zeitlimit " + werte.zeitlimit().toMinutes()
                + " Minuten. NUR BEIM START gelesen.";
    }

    /** Eine Belohnung in einer Zeile: {@code 1500 Mark + titel-hafenkapitaen}. */
    private static String text(Rennwerte.Belohnung belohnung) {
        return belohnung.mark() + " Mark"
                + belohnung.kosmetik().map(posten -> " + " + posten).orElse("");
    }
}
