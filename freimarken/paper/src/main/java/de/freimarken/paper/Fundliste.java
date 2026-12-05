package de.freimarken.paper;

import de.freimarken.kern.Chunkfeld;
import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundverzeichnis;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code fundstuecke:} der {@code config.yml} - Belohnungen und Stellen.
 *
 * <p>Nach dem Muster von {@link Rundgangsliste}, Zeile fuer Zeile: reine Dateiarbeit,
 * gesammelte KLAGEN statt Ausnahmen, ein kaputter Eintrag faellt GANZ weg, und am Ende
 * werden Ueberschneidungen und Stellen hinter der Weltgrenze verworfen. Ein Tippfehler in
 * einer Koordinate darf keinen Serverstart mitreissen, aber auch nicht still gelten.
 *
 * <p><b>Die Schluessel sind die der Bauseite</b> ({@code funde.json} ueber
 * {@code einmessen.js}): {@code art}, {@code stufe}, {@code bereich}, {@code titel} und
 * {@code block} oder {@code von}/{@code bis}. Wer hier einen umbenennt, bricht deren
 * Eintragung - und jede Stelle fiele mit einer Klage weg.
 *
 * <p><b>NUR BEIM START gelesen</b>, Belohnungen eingeschlossen: Die Stellen sind Orte, und
 * ein Abschnitt, von dem die eine Haelfte neuladbar waere und die andere nicht, waere
 * eine Einstellung, die nur teils wirkt.
 *
 * <p><b>Der Wert ab Werk geht durch dieselben Riegel</b> wie ein eingetragener: Auch die
 * Kosmetik der Vorgabe wird gegen {@code muenzhaus.kosmetik.posten} geprueft. Hat der
 * Betreiber dort den Titel herausgenommen, klagt der Start, statt beim ersten schweren
 * Fund still nichts zu vergeben.
 */
final class Fundliste {

    /** Der ganze Abschnitt. */
    static final String PFAD = "fundstuecke";

    /** Die Welt, in der die Stellen liegen. */
    static final String PFAD_WELT = PFAD + ".welt";

    /** Je Stufe die Belohnung. */
    static final String PFAD_STUFEN = PFAD + ".stufen";

    /** Die Welt, wenn die Zeile fehlt - Altfurt, wie in der ausgelieferten Datei. */
    static final String VORGABE_WELT = "altfurt";

    /** Die Belohnung fuer "alle gefunden". */
    static final String PFAD_ALLE = PFAD + ".alle";

    /** Je Stelle ein Block. */
    static final String PFAD_STELLEN = PFAD + ".stellen";

    /** Was in der Datei stand - und woran es gehapert hat. */
    record Ergebnis(String welt, Fundverzeichnis verzeichnis, Fundwerte werte,
                    List<String> klagen, List<String> bericht) {
    }

    private Fundliste() {
    }

    /**
     * Der ganze Abschnitt {@code fundstuecke:}.
     *
     * @param wurzel       die ganze Konfiguration, darf {@code null} sein
     * @param kantenJeWelt die Kanten aus {@code welten:} - hereingegeben, damit dieser
     *                     Leser EINEN Abschnitt liest
     * @param kosmetik     die Kosmetik des Muenzhauses - gegen sie wird jede Kosmetik
     *                     einer Belohnung geprueft
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel,
            Map<String, Integer> kantenJeWelt, Kosmetikwerte kosmetik) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Fundwerte werte = Fundwerte.VORGABE;
        String welt = VORGABE_WELT;
        List<Fundstelle> stellen = new ArrayList<>();
        // Der ELTERNKNOTEN entscheidet, ob der Betreiber den Abschnitt hat: Ein Abschnitt
        // ohne Inhalt kaeme bei getConfigurationSection gar nicht an.
        boolean abschnitt = wurzel != null && wurzel.contains(PFAD, true);
        if (!abschnitt) {
            // EINE BERICHTZEILE und keine Klage, wie bei jeder Zeile, die in einer
            // vorhandenen Datei fehlt: Ein Update ueberschreibt die config.yml nie.
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe ohne Stellen"));
        } else {
            // Auch EINZELNE Zeilen fehlen in einer aelteren Datei - etwa, wenn nur die
            // Stellen eingetragen werden (so schreibt sie die Bauseite). Dann gilt fuer
            // die fehlende Zeile die Vorgabe, und der Bericht sagt es; eine Klage gibt es
            // nur fuer einen Wert, der DA ist und nicht taugt.
            welt = welt(wurzel, klagen, bericht);
            werte = werte(wurzel, klagen, bericht);
            ConfigurationSection block = wurzel.getConfigurationSection(PFAD_STELLEN);
            if (block != null) {
                for (String name : block.getKeys(false)) {
                    Fundstelle stelle = stelle(block, name, klagen);
                    if (stelle != null) {
                        stellen.add(stelle);
                    }
                }
            }
        }
        // AB HIER fuer jeden Weg dieselben Riegel - auch fuer die Werte ab Werk.
        werte = pruefeKosmetik(werte, kosmetik, klagen);
        verwerfeDoppelteKlicks(stellen, klagen);
        verwerfeUeberschneidungen(stellen, klagen);
        verwerfeAusserhalb(stellen, welt, kantenJeWelt, klagen);
        Fundverzeichnis verzeichnis;
        try {
            verzeichnis = Fundverzeichnis.ausStellen(stellen);
        } catch (IllegalArgumentException unbrauchbar) {
            klagen.add(PFAD_STELLEN + ": " + unbrauchbar.getMessage()
                    + " Es gilt kein Fundstueck.");
            verzeichnis = Fundverzeichnis.ohneStellen();
        }
        bericht.add(rechenprobe(welt, verzeichnis, werte));
        return new Ergebnis(welt, verzeichnis, werte, klagen, bericht);
    }

    /** Die Welt - ohne Zeile {@link #VORGABE_WELT}, mit einer Berichtzeile. */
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

    /** Die Belohnungen - je Stufe und fuer alle. Was nicht taugt, gilt ab Werk. */
    private static Fundwerte werte(ConfigurationSection wurzel, List<String> klagen,
            List<String> bericht) {
        Map<Fundstelle.Stufe, Fundwerte.Belohnung> stufen =
                new EnumMap<>(Fundstelle.Stufe.class);
        for (Fundstelle.Stufe stufe : Fundstelle.Stufe.values()) {
            stufen.put(stufe, belohnung(wurzel, PFAD_STUFEN + "." + stufe.schluessel(),
                    Fundwerte.VORGABE.fuer(stufe), klagen, bericht));
        }
        Fundwerte.Belohnung alle = belohnung(wurzel, PFAD_ALLE, Fundwerte.VORGABE.alle(),
                klagen, bericht);
        return new Fundwerte(stufen, alle);
    }

    /**
     * EINE Belohnung aus ihrem Block {@code { mark: 250, kosmetik: "..." }}.
     *
     * <p>Fehlt der Block oder seine Zeile {@code mark}, gilt die Vorgabe, und der BERICHT
     * sagt es - dieselbe Regel wie fuer jede Zeile, die in einer vorhandenen Datei fehlt.
     * Steht dort etwas, das nicht taugt, ist es eine Klage. Fehlt nur {@code kosmetik}, gibt
     * es keine: Das ist eine Entscheidung und kein Fehler.
     */
    private static Fundwerte.Belohnung belohnung(ConfigurationSection wurzel, String pfad,
            Fundwerte.Belohnung vorgabe, List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, text(vorgabe)));
            return vorgabe;
        }
        ConfigurationSection block = wurzel.getConfigurationSection(pfad);
        if (block == null) {
            klagen.add(pfad + " ist kein Block wie { mark: 250 } ("
                    + Wirtschaftsliste.wieGetippt(wurzel.get(pfad)) + ") - es gilt die"
                    + " Vorgabe: " + text(vorgabe) + ".");
            return vorgabe;
        }
        long mark = vorgabe.mark();
        Object roh = block.get("mark");
        if (roh == null) {
            bericht.add(Wirtschaftsliste.fehltText(pfad + ".mark", text(
                    new Fundwerte.Belohnung(vorgabe.mark()))));
        } else if (!(roh instanceof Integer || roh instanceof Long)
                || ((Number) roh).longValue() < 0L
                || ((Number) roh).longValue() > Fundwerte.HOECHSTER_BETRAG) {
            klagen.add(pfad + ".mark ist " + Wirtschaftsliste.wieGetippt(roh) + " - erlaubt"
                    + " ist eine ganze Zahl von 0 bis " + Fundwerte.HOECHSTER_BETRAG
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
            return new Fundwerte.Belohnung(mark, kosmetik);
        } catch (IllegalArgumentException fehler) {
            klagen.add(pfad + ": " + fehler.getMessage() + " Diese Belohnung hat keine"
                    + " Kosmetik.");
            return new Fundwerte.Belohnung(mark);
        }
    }

    /**
     * Jede Kosmetik muss ein Posten der Kosmetik sein, und zwar einer, der dem SPIELER
     * gehoert - sonst faellt sie mit einer Klage weg. Die Mark bleiben.
     */
    private static Fundwerte pruefeKosmetik(Fundwerte werte, Kosmetikwerte kosmetik,
            List<String> klagen) {
        Fundwerte geprueft = werte;
        for (Fundstelle.Stufe stufe : Fundstelle.Stufe.values()) {
            Fundwerte.Belohnung belohnung = werte.fuer(stufe);
            if (!taugt(belohnung, PFAD_STUFEN + "." + stufe.schluessel(), kosmetik,
                    klagen)) {
                geprueft = geprueft.mit(stufe, new Fundwerte.Belohnung(belohnung.mark()));
            }
        }
        if (!taugt(werte.alle(), PFAD_ALLE, kosmetik, klagen)) {
            geprueft = geprueft.mitAlle(new Fundwerte.Belohnung(werte.alle().mark()));
        }
        return geprueft;
    }

    private static boolean taugt(Fundwerte.Belohnung belohnung, String pfad,
            Kosmetikwerte kosmetik, List<String> klagen) {
        if (belohnung.kosmetik().isEmpty()) {
            return true;
        }
        String schluessel = belohnung.kosmetik().get();
        Optional<Kosmetikposten> posten = kosmetik.posten(schluessel);
        if (posten.isEmpty()) {
            klagen.add(pfad + ".kosmetik ist \"" + schluessel + "\", aber diesen Posten gibt"
                    + " es in muenzhaus.kosmetik.posten nicht. Diese Belohnung hat keine"
                    + " Kosmetik, bis er dort steht.");
            return false;
        }
        if (posten.get().art().traeger() != Kosmetikart.Traeger.SPIELER) {
            klagen.add(pfad + ".kosmetik ist \"" + schluessel + "\", und das ist Schmuck"
                    + " einer Freistadt (" + posten.get().art().schluessel() + ") - einem"
                    + " Spieler gehoert er nie. Diese Belohnung hat keine Kosmetik.");
            return false;
        }
        return true;
    }

    /** EINE Stelle aus ihrem Block - oder {@code null}, wenn die Zeilen nicht taugen. */
    private static Fundstelle stelle(ConfigurationSection block, String name,
            List<String> klagen) {
        String pfad = PFAD_STELLEN + "." + name;
        ConfigurationSection zeilen = block.getConfigurationSection(name);
        if (zeilen == null) {
            klagen.add(pfad + " ist kein Block mit art, stufe, bereich, titel und Ort ("
                    + Wirtschaftsliste.wieGetippt(block.get(name)) + ") - uebersprungen.");
            return null;
        }
        Optional<Fundstelle.Art> art = Fundstelle.Art.ausSchluessel(zeilen.getString("art"));
        if (art.isEmpty()) {
            klagen.add(pfad + ".art ist " + Wirtschaftsliste.wieGetippt(zeilen.get("art"))
                    + " - erlaubt sind klick und ort. Uebersprungen.");
            return null;
        }
        Optional<Fundstelle.Stufe> stufe =
                Fundstelle.Stufe.ausSchluessel(zeilen.getString("stufe"));
        if (stufe.isEmpty()) {
            klagen.add(pfad + ".stufe ist " + Wirtschaftsliste.wieGetippt(zeilen.get("stufe"))
                    + " - erlaubt sind leicht, mittel und schwer. Uebersprungen.");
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
        Quader ort = ort(zeilen, pfad, art.get(), klagen);
        if (ort == null) {
            return null;
        }
        try {
            return new Fundstelle(name, art.get(), stufe.get(), bereich.get(), ort,
                    zeilen.getString("titel"));
        } catch (IllegalArgumentException fehler) {
            // Der Satz des Kerns ist schon in Worten, die ein Betreiber lesen kann.
            klagen.add(pfad + ": " + fehler.getMessage() + " Uebersprungen.");
            return null;
        }
    }

    /** Der Ort: bei einem Klick {@code block}, bei einem Ort {@code von} und {@code bis}. */
    private static Quader ort(ConfigurationSection zeilen, String pfad, Fundstelle.Art art,
            List<String> klagen) {
        if (art == Fundstelle.Art.KLICK) {
            int[] block = drei(zeilen, pfad, "block", klagen);
            return block == null ? null
                    : new Quader(block[0], block[1], block[2], block[0], block[1], block[2]);
        }
        int[] von = drei(zeilen, pfad, "von", klagen);
        int[] bis = drei(zeilen, pfad, "bis", klagen);
        if (von == null || bis == null) {
            return null;
        }
        return new Quader(von[0], von[1], von[2], bis[0], bis[1], bis[2]);
    }

    /**
     * Drei ganze Zahlen aus einer Zeile wie {@code block: [23, -57, 0]}.
     *
     * <p>Dieselbe Pruefung wie {@code Rundgangsliste.drei}, mit dem Wortlaut dieses
     * Abschnitts - die vierte Fassung; zusammengelegt wird sie mit den anderen in einem
     * eigenen Schritt, nicht waehrend dieses Baus.
     */
    private static int[] drei(ConfigurationSection zeilen, String pfad, String schluessel,
            List<String> klagen) {
        if (!zeilen.contains(schluessel, true)) {
            klagen.add(pfad + "." + schluessel + " fehlt - die Stelle wird uebersprungen."
                    + " Erwartet werden drei ganze Zahlen, etwa [23, -57, 0].");
            return null;
        }
        List<?> gelesen = zeilen.getList(schluessel);
        if (gelesen == null || gelesen.size() != 3) {
            klagen.add(pfad + "." + schluessel + " ist keine Liste aus DREI Zahlen ("
                    + Wirtschaftsliste.wieGetippt(zeilen.get(schluessel))
                    + ") - die Stelle wird uebersprungen.");
            return null;
        }
        int[] zahlen = new int[3];
        for (int stelle = 0; stelle < 3; stelle++) {
            Object roh = gelesen.get(stelle);
            if (!(roh instanceof Integer || roh instanceof Long)
                    || Math.abs(((Number) roh).longValue()) > Integer.MAX_VALUE) {
                klagen.add(pfad + "." + schluessel + " hat an Stelle " + (stelle + 1)
                        + " keine ganze Zahl (" + Wirtschaftsliste.wieGetippt(roh)
                        + ") - die Stelle wird uebersprungen.");
                return null;
            }
            zahlen[stelle] = ((Number) roh).intValue();
        }
        return zahlen;
    }

    /** Zwei Klickstellen auf DEMSELBEN Block werden BEIDE verworfen. */
    private static void verwerfeDoppelteKlicks(List<Fundstelle> stellen,
            List<String> klagen) {
        Set<String> verworfen = new LinkedHashSet<>();
        for (int eine = 0; eine < stellen.size(); eine++) {
            for (int andere = eine + 1; andere < stellen.size(); andere++) {
                Fundstelle diese = stellen.get(eine);
                Fundstelle jene = stellen.get(andere);
                if (diese.art() == Fundstelle.Art.KLICK && jene.art() == Fundstelle.Art.KLICK
                        && diese.ort().equals(jene.ort())) {
                    klagen.add("Die Fundstuecke " + diese.schluessel() + " und "
                            + jene.schluessel() + " liegen auf demselben Block ("
                            + diese.ort().alsText() + "). Welches ein Klick findet,"
                            + " entschiede die Reihenfolge - BEIDE werden verworfen.");
                    verworfen.add(diese.schluessel());
                    verworfen.add(jene.schluessel());
                }
            }
        }
        stellen.removeIf(stelle -> verworfen.contains(stelle.schluessel()));
    }

    /**
     * Zwei Orte, die sich Bloecke teilen, werden BEIDE verworfen - wie bei den Stationen
     * des Rundgangs. Ein Klick in einem Ort ist erlaubt: Das sind zwei Taten.
     */
    private static void verwerfeUeberschneidungen(List<Fundstelle> stellen,
            List<String> klagen) {
        Set<String> verworfen = new LinkedHashSet<>();
        for (int eine = 0; eine < stellen.size(); eine++) {
            for (int andere = eine + 1; andere < stellen.size(); andere++) {
                Fundstelle diese = stellen.get(eine);
                Fundstelle jene = stellen.get(andere);
                if (diese.art() == Fundstelle.Art.ORT && jene.art() == Fundstelle.Art.ORT
                        && diese.ort().schneidet(jene.ort())) {
                    klagen.add("Die Fundorte " + diese.schluessel() + " und "
                            + jene.schluessel() + " haben Bloecke gemeinsam ("
                            + diese.ort().alsText() + " und " + jene.ort().alsText()
                            + ") - BEIDE werden verworfen.");
                    verworfen.add(diese.schluessel());
                    verworfen.add(jene.schluessel());
                }
            }
        }
        stellen.removeIf(stelle -> verworfen.contains(stelle.schluessel()));
    }

    /** Eine Stelle hinter der Weltgrenze wird verworfen - dort kommt niemand hin. */
    private static void verwerfeAusserhalb(List<Fundstelle> stellen, String welt,
            Map<String, Integer> kantenJeWelt, List<String> klagen) {
        if (stellen.isEmpty()) {
            return;
        }
        Integer kante = kantenJeWelt == null ? null : kantenJeWelt.get(welt);
        if (kante == null) {
            klagen.add(PFAD_WELT + " ist \"" + welt + "\", aber diese Welt steht nicht in"
                    + " welten: - die Fundstuecke haetten keinen Ort. Keines gilt.");
            stellen.clear();
            return;
        }
        if (kante <= 0) {
            return;
        }
        Chunkfeld feld = Chunkfeld.ausGrenze(0, 0, kante);
        stellen.removeIf(stelle -> {
            if (stelle.ort().liegtIn(feld)) {
                return false;
            }
            klagen.add("Das Fundstueck " + stelle.schluessel() + " liegt bei "
                    + stelle.ort().alsText() + " und damit ausserhalb der Weltgrenze von "
                    + welt + " (Kante " + kante + ") - uebersprungen.");
            return true;
        });
    }

    /** Die Zeile, die nennt, was gilt - Zahl, Verteilung und Belohnungen. */
    private static String rechenprobe(String welt, Fundverzeichnis verzeichnis,
            Fundwerte werte) {
        StringBuilder belohnungen = new StringBuilder();
        for (Fundstelle.Stufe stufe : Fundstelle.Stufe.values()) {
            belohnungen.append(stufe.schluessel()).append(' ')
                    .append(text(werte.fuer(stufe))).append(", ");
        }
        belohnungen.append("alle ").append(text(werte.alle()));
        if (verzeichnis.leer()) {
            return "Keine Fundstuecke: " + PFAD_STELLEN + " ist leer. Die Bauseite traegt"
                    + " sie ein, sobald Altfurt steht. Belohnungen: " + belohnungen
                    + ". NUR BEIM START gelesen.";
        }
        Map<String, Integer> zaehlung = new java.util.LinkedHashMap<>();
        for (Fundstelle stelle : verzeichnis.alle()) {
            zaehlung.merge(stelle.stufe().schluessel(), 1, Integer::sum);
            zaehlung.merge(stelle.bereich().schluessel(), 1, Integer::sum);
            zaehlung.merge(stelle.art().schluessel(), 1, Integer::sum);
        }
        return "Fundstuecke in " + welt + ": " + verzeichnis.anzahl() + " (" + zaehlung
                + "). Belohnungen: " + belohnungen + ". NUR BEIM START gelesen.";
    }

    /** Eine Belohnung in einer Zeile: {@code 2000 Mark + titel-spurensucher}. */
    private static String text(Fundwerte.Belohnung belohnung) {
        return belohnung.mark() + " Mark"
                + belohnung.kosmetik().map(posten -> " + " + posten).orElse("");
    }
}
