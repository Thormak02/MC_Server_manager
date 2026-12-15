package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * DIE WERTE DES FARMSCHUTZES [13.12.2026, R49 Plan 2.2/2.6, Bahn C] - was der Abschnitt
 * {@code farmschutz:} der {@code config.yml} sagt, soweit die Fassade es braucht.
 *
 * <p>Die Regeln je Welt ({@code regeln} als Vorgabe, {@code welten.<welt>} STATT ihr),
 * der Hinweisweg ({@code hinweis}), die Ertragsregel ({@code ertrag}), die zwei
 * Fangbremsen ({@code dichte}, {@code herkunft}) und die Farmgebiete des Servers
 * ({@code farmgebiete}). Gelesen wird in {@link Farmschutzleser}; hier steht nur, was
 * gilt, und die eine Frage {@link #gilt}.
 *
 * <p><b>Die Welten stehen nach SCHLUESSEL</b> ({@code freimarken:nether}) und nicht nach
 * Namen - die Wache fragt {@code World.key().asString()}. Dieselbe Naht wie bei
 * {@link Weltregelwerte}: Der Leser wandelt, diese Klasse wirft bei einem Namen ohne
 * Namensraum, damit eine stumm nie treffende Karte nicht entstehen kann.
 */
public final class Farmschutzwerte {

    /**
     * Wie eine Sperre am Ort zu sehen ist - {@code farmschutz.hinweis}.
     *
     * @param umkreis         Bloecke, in denen die Spieler den Satz lesen, wenn es keinen
     *                        Taeter gibt
     * @param chunkSekunden   hoechstens ein Satz je Chunk und Regel in dieser Zeit
     * @param spielerSekunden hoechstens ein Satz je Spieler und Regel in dieser Zeit
     * @param partikel        der Rauch am Ort (ein Name aus /particle, klein)
     */
    public record Hinweis(int umkreis, int chunkSekunden, int spielerSekunden,
                          String partikel) {
    }

    /**
     * Die Ertragsregel - {@code farmschutz.ertrag}.
     *
     * @param mindestProzent      so viel des Lebens muss ein Spieler selbst genommen haben
     * @param nachwirkungTicks    so lange nach dem eigenen Treffer zaehlen die
     *                            Nachwirkungen fuer den Spieler
     * @param nachwirkungUrsachen die Schadensursachen (klein), die so zaehlen
     * @param freiArten           Wesensarten (klein), die nie geleert werden
     * @param freiGegenstaende    Gegenstaende (klein), die nie aus der Beute genommen werden
     * @param nieBesitz           je Wesensart (klein) die Gegenstaende (klein), die trotz
     *                            sicherem Fall NIE als getragener Besitz gelten - das Spiel
     *                            gibt sie beim Entstehen mit Dropchance 2.0 [Behebung C49]
     */
    public record Ertrag(int mindestProzent, int nachwirkungTicks,
                         Set<String> nachwirkungUrsachen, Set<String> freiArten,
                         Set<String> freiGegenstaende, Map<String, Set<String>> nieBesitz) {
        public Ertrag {
            nachwirkungUrsachen = Set.copyOf(nachwirkungUrsachen);
            freiArten = Set.copyOf(freiArten);
            freiGegenstaende = Set.copyOf(freiGegenstaende);
            Map<String, Set<String>> nb = new java.util.TreeMap<>();
            for (Map.Entry<String, Set<String>> e : nieBesitz.entrySet()) {
                nb.put(e.getKey(), Set.copyOf(e.getValue()));
            }
            nieBesitz = Collections.unmodifiableMap(nb);
        }

        /** Die alte Unterschrift (vor der Behebung C49) - nie-besitz ist dann die Vorgabe. */
        public Ertrag(int mindestProzent, int nachwirkungTicks,
                      Set<String> nachwirkungUrsachen, Set<String> freiArten,
                      Set<String> freiGegenstaende) {
            this(mindestProzent, nachwirkungTicks, nachwirkungUrsachen, freiArten,
                    freiGegenstaende, NIE_BESITZ_VORGABE);
        }

        /** Was bei dieser Art nie Besitz ist - leer, wenn die Art nicht steht. */
        public Set<String> nieBesitz(String art) {
            Set<String> s = art == null ? null : nieBesitz.get(art);
            return s == null ? Set.of() : s;
        }
    }

    /**
     * Die Vorgabe von {@code ertrag.nie-besitz} [Behebung C49]: die Nautilusschale des
     * Drowned (3 % entstehen mit ihr in der Nebenhand) und das Banner des Hauptmanns
     * (Patrouille und Raid, weisses Banner am Kopf).
     */
    public static final Map<String, Set<String>> NIE_BESITZ_VORGABE = Map.of(
            "drowned", Set.of("nautilus_shell"),
            "pillager", Set.of("white_banner"),
            "vindicator", Set.of("white_banner"),
            "evoker", Set.of("white_banner"),
            "illusioner", Set.of("white_banner"));

    /**
     * Die Fangbremse nach Dichte - {@code farmschutz.dichte}: Fallen MEHR als {@code tode}
     * Wesen derselben Art (von Spielerhand) im {@code umkreis} binnen {@code minuten},
     * ruht der Ertrag dort.
     */
    public record Dichte(int tode, int umkreis, int minuten) {
    }

    /**
     * Die Fangbremse nach Herkunft - {@code farmschutz.herkunft}: Ein Wesen, das mehr als
     * {@code bloecke} von seinem Entstehungsort stirbt, gibt nichts.
     */
    public record Herkunft(int bloecke) {
    }

    /**
     * Ein Farmgebiet des Servers - {@code farmschutz.farmgebiete.<name>}. Darin gelten die
     * Regeln {@code dichte} und {@code spawner-ertrag} nicht, und dort stehen die
     * Server-Spawner (Bahn D). Ohne Hoehe ({@code von: [x, z]}) reicht es ueber die ganze
     * Welthoehe.
     *
     * @param welt der Weltschluessel ({@code freimarken:hochwald})
     */
    public record Farmgebiet(String name, String welt, int vonX, int vonY, int vonZ,
                             int bisX, int bisY, int bisZ, boolean mitHoehe) {
        public Farmgebiet {
            if (name == null || name.isBlank() || welt == null || welt.isBlank()) {
                throw new IllegalArgumentException("Ein Farmgebiet braucht Namen und Welt");
            }
            welt = welt.trim().toLowerCase(Locale.ROOT);
            // Die Ecken in jeder Reihenfolge - die kleinere wird zum Anfang.
            int ax = Math.min(vonX, bisX);
            int bx = Math.max(vonX, bisX);
            int ay = Math.min(vonY, bisY);
            int by = Math.max(vonY, bisY);
            int az = Math.min(vonZ, bisZ);
            int bz = Math.max(vonZ, bisZ);
            vonX = ax;
            bisX = bx;
            vonY = ay;
            bisY = by;
            vonZ = az;
            bisZ = bz;
        }

        /** Ein Quader (mit Hoehe). */
        public Farmgebiet(String name, String welt, int vonX, int vonY, int vonZ, int bisX,
                          int bisY, int bisZ) {
            this(name, welt, vonX, vonY, vonZ, bisX, bisY, bisZ, true);
        }

        /** Ob dieser Block im Gebiet liegt. */
        public boolean enthaelt(String weltschluessel, int x, int y, int z) {
            return weltschluessel != null && welt.equals(weltschluessel.toLowerCase(Locale.ROOT))
                    && x >= vonX && x <= bisX && z >= vonZ
                    && z <= bisZ && (!mitHoehe || (y >= vonY && y <= bisY));
        }

        /** Ob dieses Gebiet das andere schneidet (ohne Hoehe: ueber die ganze Hoehe). */
        public boolean schneidet(Farmgebiet anderes) {
            boolean hoehe = !mitHoehe || !anderes.mitHoehe
                    || (vonY <= anderes.bisY && bisY >= anderes.vonY);
            return welt.equals(anderes.welt) && vonX <= anderes.bisX && bisX >= anderes.vonX
                    && vonZ <= anderes.bisZ && bisZ >= anderes.vonZ && hoehe;
        }

        /** Fuer Bericht und Neuladezeile. */
        String alsText() {
            return name + " (" + welt + " " + vonX + (mitHoehe ? "/" + vonY : "") + "/" + vonZ
                    + " bis " + bisX + (mitHoehe ? "/" + bisY : "") + "/" + bisZ + ")";
        }
    }

    /** Die Vorgabe von {@code hinweis}. */
    public static final Hinweis HINWEIS_VORGABE = new Hinweis(24, 60, 120, "poof");

    /** Die Vorgabe von {@code ertrag} (Plan 2.6). */
    public static final Ertrag ERTRAG_VORGABE = new Ertrag(50, 60,
            Set.of("fire_tick", "fire", "lava", "fall", "void", "drowning", "poison",
                    "wither", "magic", "freeze", "hot_floor", "contact"),
            Set.of("ender_dragon", "wither"), Set.of(), NIE_BESITZ_VORGABE);

    /** Die Vorgabe von {@code dichte} [Nutzerentscheid 13.12.2026]: 40 Tode, 32, 10 Min. */
    public static final Dichte DICHTE_VORGABE = new Dichte(40, 32, 10);

    /** Die Vorgabe von {@code herkunft}. */
    public static final Herkunft HERKUNFT_VORGABE = new Herkunft(48);

    private final Set<Farmregel> vorgabe;
    private final Map<String, Set<Farmregel>> jeWelt;
    private final Hinweis hinweis;
    private final Ertrag ertrag;
    private final Dichte dichte;
    private final Herkunft herkunft;
    private final List<Farmgebiet> farmgebiete;

    /**
     * @param vorgabe     die Regeln einer Welt ohne eigene Liste; leer heisst "keine"
     * @param jeWelt      die Welten mit eigener Liste, nach WELTSCHLUESSEL
     * @param farmgebiete die Farmgebiete (Weltschluessel darin)
     */
    public Farmschutzwerte(Set<Farmregel> vorgabe, Map<String, Set<Farmregel>> jeWelt,
                           Hinweis hinweis, Ertrag ertrag, Dichte dichte, Herkunft herkunft,
                           List<Farmgebiet> farmgebiete) {
        if (vorgabe == null || jeWelt == null || hinweis == null || ertrag == null
                || dichte == null || herkunft == null || farmgebiete == null) {
            throw new IllegalArgumentException("Farmschutzwerte: kein Teil darf fehlen -"
                    + " eine LEERE Menge oder Liste ist erlaubt und heisst \"keine\"");
        }
        this.vorgabe = kopie(vorgabe);
        Map<String, Set<Farmregel>> sauber = new LinkedHashMap<>();
        for (Map.Entry<String, Set<Farmregel>> e : jeWelt.entrySet()) {
            sauber.put(schluessel(e.getKey()), kopie(e.getValue()));
        }
        this.jeWelt = Collections.unmodifiableMap(sauber);
        this.hinweis = hinweis;
        this.ertrag = ertrag;
        this.dichte = dichte;
        this.herkunft = herkunft;
        for (Farmgebiet g : farmgebiete) {
            schluessel(g.welt());
        }
        this.farmgebiete = List.copyOf(farmgebiete);
    }

    /** Die ausgelieferte Vorgabe: die Regeln aus {@link Farmregel#abWerk()}. */
    public static final Farmschutzwerte VORGABE = new Farmschutzwerte(abWerk(), Map.of(),
            HINWEIS_VORGABE, ERTRAG_VORGABE, DICHTE_VORGABE, HERKUNFT_VORGABE, List.of());

    /**
     * Keine Regel in keiner Welt - der Stand der Fassade, bevor das Plugin die Datei
     * gelesen hat (und in jeder Probe, die nur die Naht braucht). So tut eine frisch
     * gebaute Fassade nichts.
     */
    public static final Farmschutzwerte AUS = new Farmschutzwerte(Set.of(), Map.of(),
            HINWEIS_VORGABE, ERTRAG_VORGABE, DICHTE_VORGABE, HERKUNFT_VORGABE, List.of());

    private static Set<Farmregel> abWerk() {
        Set<Farmregel> s = EnumSet.noneOf(Farmregel.class);
        for (Farmregel r : Farmregel.values()) {
            if (r.abWerk()) {
                s.add(r);
            }
        }
        return s;
    }

    /** {@code addAll} statt {@code EnumSet.copyOf} - jenes wirft bei einer leeren Menge. */
    private static Set<Farmregel> kopie(Set<Farmregel> roh) {
        if (roh == null) {
            throw new IllegalArgumentException("Eine Welt ohne Liste - fuer \"keine Regel\""
                    + " steht die leere Liste");
        }
        Set<Farmregel> s = EnumSet.noneOf(Farmregel.class);
        s.addAll(roh);
        return Collections.unmodifiableSet(s);
    }

    private static String schluessel(String welt) {
        String s = welt == null ? "" : welt.trim().toLowerCase(Locale.ROOT);
        if (s.indexOf(':') < 0) {
            throw new IllegalArgumentException("\"" + s + "\" ist ein WeltNAME und kein"
                    + " Weltschluessel - erwartet wird \"namensraum:name\" (etwa"
                    + " \"freimarken:" + s + "\"). Eine Karte nach Namen traefe im Ereignis"
                    + " NIE, und der Farmschutz bliebe dort stumm aus.");
        }
        return s;
    }

    /** Welche Regeln in dieser Welt gelten - die eigene Liste STATT der Vorgabe. */
    public Set<Farmregel> fuerWelt(String weltschluessel) {
        if (weltschluessel == null) {
            return vorgabe;
        }
        return jeWelt.getOrDefault(weltschluessel.trim().toLowerCase(Locale.ROOT), vorgabe);
    }

    /** DIE EINE FRAGE jeder Wache: Gilt diese Regel in dieser Welt? */
    public boolean gilt(String weltschluessel, Farmregel regel) {
        return regel != null && fuerWelt(weltschluessel).contains(regel);
    }

    /** Ob irgendeine Welt irgendeine Regel hat - {@link #AUS} hat keine. */
    public boolean giltIrgendwo() {
        if (!vorgabe.isEmpty()) {
            return true;
        }
        for (Set<Farmregel> s : jeWelt.values()) {
            if (!s.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** Das Farmgebiet an diesem Block - oder {@code null}. */
    public Farmgebiet farmgebiet(String weltschluessel, int x, int y, int z) {
        if (weltschluessel == null || farmgebiete.isEmpty()) {
            return null;
        }
        for (Farmgebiet g : farmgebiete) {
            if (g.enthaelt(weltschluessel, x, y, z)) {
                return g;
            }
        }
        return null;
    }

    /** Dieselben Werte mit anderen Farmgebieten (Weltschluessel darin). */
    public Farmschutzwerte mitFarmgebieten(List<Farmgebiet> gebiete) {
        return new Farmschutzwerte(vorgabe, jeWelt, hinweis, ertrag, dichte, herkunft, gebiete);
    }

    /** Ob an diesem Block ein Server-Spawner steht: er liegt in einem Farmgebiet. */
    public boolean istServerSpawner(String weltschluessel, int x, int y, int z) {
        return farmgebiet(weltschluessel, x, y, z) != null;
    }

    /**
     * Gebiete, die einander schneiden - eine Klage beim Lesen: Zwei Gebiete ueber demselben
     * Block sind ein Tippfehler. Je Paar eine Zeile.
     */
    public List<String> ueberschneidungen() {
        List<String> zeilen = new ArrayList<>();
        for (int i = 0; i < farmgebiete.size(); i++) {
            for (int j = i + 1; j < farmgebiete.size(); j++) {
                if (farmgebiete.get(i).schneidet(farmgebiete.get(j))) {
                    zeilen.add("Die Farmgebiete \"" + farmgebiete.get(i).name() + "\" und \""
                            + farmgebiete.get(j).name() + "\" schneiden sich.");
                }
            }
        }
        return zeilen;
    }

    /** Faltet die Gebiete in einen Fingerabdruck ({@link Farmentstehwerte#fingerabdruck}). */
    long gebieteAbdruck(long h) {
        for (Farmgebiet g : farmgebiete) {
            h = h * 31 + g.name().hashCode();
            h = h * 31 + g.welt().hashCode();
            h = h * 31 + g.vonX();
            h = h * 31 + g.vonY();
            h = h * 31 + g.vonZ();
            h = h * 31 + g.bisX();
            h = h * 31 + g.bisY();
            h = h * 31 + g.bisZ();
            h = h * 31 + (g.mitHoehe() ? 1 : 0);
        }
        return h;
    }

    public Set<Farmregel> vorgabe() {
        return vorgabe;
    }

    public Map<String, Set<Farmregel>> jeWelt() {
        return jeWelt;
    }

    public Hinweis hinweis() {
        return hinweis;
    }

    public Ertrag ertrag() {
        return ertrag;
    }

    public Dichte dichte() {
        return dichte;
    }

    public Herkunft herkunft() {
        return herkunft;
    }

    public List<Farmgebiet> farmgebiete() {
        return farmgebiete;
    }

    /** Die Regeln, wie man sie in die Datei schreibt: {@code [ertrag, dichte]}. */
    public static String wieEingetragen(Set<Farmregel> regeln) {
        List<String> namen = new ArrayList<>();
        for (Farmregel r : Farmregel.values()) {
            if (regeln.contains(r)) {
                namen.add(r.schluessel());
            }
        }
        return "[" + String.join(", ", namen) + "]";
    }

    /**
     * Die Zeilen fuer den Start- und Neuladebericht: "Farmschutz je Welt" und die Werte
     * der Ertragsregel, damit der Betreiber liest, was GILT.
     */
    public List<String> bericht() {
        List<String> zeilen = new ArrayList<>();
        if (!giltIrgendwo()) {
            zeilen.add("Farmschutz: in keiner Welt eine Regel - Farmen liefern ueberall wie"
                    + " in Vanilla.");
            return zeilen;
        }
        List<String> teile = new ArrayList<>();
        teile.add("Vorgabe " + wieEingetragen(vorgabe));
        for (Map.Entry<String, Set<Farmregel>> e : new java.util.TreeMap<>(jeWelt)
                .entrySet()) {
            teile.add(e.getKey() + " " + wieEingetragen(e.getValue()));
        }
        zeilen.add("Farmschutz je Welt: " + String.join("; ", teile) + ".");
        zeilen.add("Farmschutz Ertrag: Beute, Erfahrung und Lohn ab " + ertrag.mindestProzent()
                + " % Spielerschaden (Nachwirkung " + ertrag.nachwirkungTicks()
                + " Ticks); Dichte: mehr als " + dichte.tode() + " Tode derselben Art in "
                + dichte.umkreis() + " Bloecken und " + dichte.minuten()
                + " Minuten ruhen; Herkunft " + herkunft.bloecke() + " Bloecke; Farmgebiete: "
                + (farmgebiete.isEmpty() ? "keine" : farmgebieteText(farmgebiete)) + ".");
        return zeilen;
    }

    private static String farmgebieteText(List<Farmgebiet> gebiete) {
        List<String> t = new ArrayList<>();
        for (Farmgebiet g : gebiete) {
            t.add(g.alsText());
        }
        return String.join(", ", t);
    }

    /** Je geaendertem Teil eine Zeile - fuer {@code /freimarken neuladen}. */
    public static List<String> neuladezeilen(Farmschutzwerte alt, Farmschutzwerte neu) {
        List<String> z = new ArrayList<>();
        if (alt == null || neu == null) {
            return z;
        }
        if (!alt.vorgabe.equals(neu.vorgabe)) {
            z.add("farmschutz.regeln: " + wieEingetragen(alt.vorgabe) + " -> "
                    + wieEingetragen(neu.vorgabe));
        }
        Set<String> welten = new TreeSet<>(alt.jeWelt.keySet());
        welten.addAll(neu.jeWelt.keySet());
        for (String w : welten) {
            Set<Farmregel> a = alt.jeWelt.get(w);
            Set<Farmregel> n = neu.jeWelt.get(w);
            if (a == null ? n != null : !a.equals(n)) {
                z.add("farmschutz.welten." + w + ": "
                        + (a == null ? "(Vorgabe)" : wieEingetragen(a)) + " -> "
                        + (n == null ? "(Vorgabe)" : wieEingetragen(n)));
            }
        }
        if (!alt.hinweis.equals(neu.hinweis)) {
            z.add("farmschutz.hinweis: " + alt.hinweis + " -> " + neu.hinweis);
        }
        if (!alt.ertrag.equals(neu.ertrag)) {
            z.add("farmschutz.ertrag: " + alt.ertrag + " -> " + neu.ertrag);
        }
        if (!alt.dichte.equals(neu.dichte)) {
            z.add("farmschutz.dichte: " + alt.dichte + " -> " + neu.dichte);
        }
        if (!alt.herkunft.equals(neu.herkunft)) {
            z.add("farmschutz.herkunft: " + alt.herkunft + " -> " + neu.herkunft);
        }
        if (!alt.farmgebiete.equals(neu.farmgebiete)) {
            z.add("farmschutz.farmgebiete: " + alt.farmgebiete.size() + " -> "
                    + neu.farmgebiete.size() + " Gebiete (geaendert)");
        }
        return z;
    }
}
