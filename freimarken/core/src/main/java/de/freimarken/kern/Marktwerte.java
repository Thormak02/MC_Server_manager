package de.freimarken.kern;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Die Zahlen des Bundesmarktes - der Tagesdeckel.
 *
 * <p>Dieselbe Bauart wie {@link Verdienstwerte}: ein Satz, eine Vorgabe im PROGRAMM, und
 * zu jeder Zahl eine Frage, die der Leser stellen kann, ohne zu werfen.
 *
 * <p><b>Das SORTIMENT stand bis zum 10.11.2026 hier</b>, als Tafel {@code Ankaufliste}
 * aus {@code bundesmarkt.ankauf}: je Material ein Ankaufpreis in Pfennigen, und was dort
 * nicht stand, kaufte der Bund nicht. Die Tafel ist weg, und das ist eine Entscheidung
 * des Betreibers mit einem Satz, der sie ganz traegt: <b>"es kann ja nur ge- und verkauft
 * werden, wofuer es ein Schild gibt"</b>.
 *
 * <p>Damit ist das SCHILD das Tor und nicht die Datei. Ein Ankaufstand des Bundes ist seit
 * diesem Tag ein gewoehnlicher {@link Kistenshop} ohne Besitzer: Der Preis steht in seiner
 * Zeile, wie bei jedem anderen Laden, und wer einen Gegenstand ankaufen will, stellt ein
 * Schild dafuer hin. Eine zweite Liste daneben waere ein Tor hinter einem Tor - und sie
 * verbot dem Betreiber genau das, was er wollte: alles freizugeben.
 *
 * <p>Was damit WEGFAELLT, steht hier, weil es sonst niemand mehr findet: die Pfennige als
 * Einheit (ein Schildpreis ist immer eine ganze Mark), die Pruefung, dass Menge mal Preis
 * glatt aufgeht, die Absage "das kauft der Bund nicht", und die Regel, dass ein Bundschild
 * nur eine Richtung tragen darf. Jene Regel war der Riegel gegen einen Rundlauf zwischen
 * Tafelpreis und Schildpreis; ohne Tafel haelt {@link Kistenshop} beide Preise selbst
 * ("der Verkaufspreis darf nie ueber dem Kaufpreis liegen"), und der Rundlauf ist damit
 * unmoeglich.
 *
 * @param tagesdeckel wie viele Mark ein Spieler an einem Tag hoechstens aus VERKAEUFEN an
 *                    den Bund bekommt - je Spieler, wie beim Verdienen. <b>0 heisst: kein
 *                    Deckel</b> [entschieden 10.11.2026]
 * @param lohnProzent wie viel Prozent des Lohns fuer seine Gewinnung ein Ankaufstand des
 *                    Bundes je Stueck hoechstens zahlen darf - der Riegel "der Markt zahlt
 *                    nie mehr als die Arbeit" (Plan 7, gebaut 11.12.2026). <b>0 heisst:
 *                    kein Riegel.</b> Gerechnet wird in {@link Arbeitsriegel}
 * @param herkunft    woraus ein Gegenstand gewonnen wird, wenn er nicht selbst in der
 *                    Lohntafel steht: {@code raw_iron} kommt aus {@code iron_ore}. Ohne
 *                    diese Zuordnung saehe der Riegel fast nichts, denn der Lohn zahlt
 *                    auf den BLOCK und der Bund kauft den GEGENSTAND
 * @param ohneLohn    die Freigabeliste [B40, 12.12.2026]: Gegenstaende, die ein Bundschild
 *                    ankaufen darf, OBWOHL fuer ihre Gewinnung kein Lohn steht. Alles
 *                    andere ohne Lohn zum Vergleichen weist der Riegel ab - ein blinder
 *                    Riegel darf nicht wie ein offenes Tor wirken. Ab Werk die Waren
 *                    der gelieferten Marktschilder [Nutzer 26.12.2026]
 * @param grundpreise die Preisliste des Bundes [Nutzer 26.12.2026, nach Lumia: ein Diamant
 *                    kostet 100]: je Gegenstand, was der Bund fuer EIN Stueck zahlt, in
 *                    Pfennigen. Sie geht dem Lohnvergleich vor - und die Ankaufschilder
 *                    am Markt richten sich nach ihr
 */
public record Marktwerte(long tagesdeckel, int lohnProzent,
                         Map<String, List<String>> herkunft, Set<String> ohneLohn,
                         Map<String, Long> grundpreise) {

    /** Wo die Preisliste in der Datei steht - dort in Mark, hier in Pfennigen. */
    public static final String PFAD_GRUNDPREISE = "bundesmarkt.grundpreise";

    /** Hoechstens 100.000 Mark je Stueck - darueber ist es ein Vertipper. */
    public static final long HOECHSTER_GRUNDPREIS = 10_000_000L;

    /**
     * Die ausgelieferte Preisliste - dieselbe wie in der config.yml.
     *
     * <p>Gerechnet nach SAMMELZEIT und nicht als Vielfaches der alten Preise: Eine Stunde
     * bringt je nach Ware rund 2.000 bis 4.000 Mark, Diamanten als Spitze rund 6.000. Stein
     * faellt zu Tausenden - waere er mit dem Diamanten gestiegen, braechte er mehr als
     * dieser. EIER bleiben beim alten Preis: Huehner legen von allein. SMARAGD BLEIBT BEI 15: Ein Dorfbewohner gibt ihn fuer 32 Stoecke.
     */
    public static final Map<String, Long> VORGABE_GRUNDPREISE = ordnePreise(Map.ofEntries(
            Map.entry("diamond", 10_000L),
            Map.entry("nautilus_shell", 10_000L),
            Map.entry("gold_ingot", 2_000L),
            Map.entry("blaze_rod", 1_500L),
            Map.entry("emerald", 1_500L),
            Map.entry("ender_pearl", 1_500L),
            Map.entry("iron_ingot", 1_000L),
            Map.entry("amethyst_shard", 500L),
            Map.entry("cod", 500L),
            Map.entry("leather", 500L),
            Map.entry("obsidian", 400L),
            Map.entry("beef", 300L),
            Map.entry("chorus_fruit", 300L),
            Map.entry("copper_ingot", 300L),
            Map.entry("honeycomb", 300L),
            Map.entry("quartz", 300L),
            Map.entry("slime_ball", 300L),
            Map.entry("coal", 200L),
            Map.entry("lantern", 200L),
            Map.entry("birch_log", 150L),
            Map.entry("bread", 150L),
            Map.entry("bricks", 150L),
            Map.entry("dark_oak_log", 150L),
            Map.entry("ink_sac", 150L),
            Map.entry("oak_log", 150L),
            Map.entry("spruce_log", 150L),
            Map.entry("white_wool", 150L),
            Map.entry("red_dye", 130L),
            Map.entry("string", 130L),
            Map.entry("wheat", 130L),
            Map.entry("egg", 50L),
            Map.entry("oak_sapling", 100L),
            Map.entry("feather", 90L),
            Map.entry("carrot", 80L),
            Map.entry("paper", 80L),
            Map.entry("potato", 80L),
            Map.entry("terracotta", 60L),
            Map.entry("white_concrete", 60L),
            Map.entry("bone_meal", 50L),
            Map.entry("deepslate", 50L),
            Map.entry("glass", 50L),
            Map.entry("sandstone", 50L),
            Map.entry("andesite", 40L),
            Map.entry("end_stone", 40L),
            Map.entry("granite", 40L),
            Map.entry("stone", 40L),
            Map.entry("oak_planks", 30L),
            Map.entry("netherrack", 10L)));

    /** Wo die Freigabeliste in der Datei steht. */
    public static final String PFAD_OHNE_LOHN = "bundesmarkt.ankauf-ohne-lohn";

    /**
     * Ab Werk frei [Nutzer 26.12.2026: "alle kaufen an"]: was die gelieferten Schilder am
     * Markt von Altfurt ankaufen und wofuer kein Gewinnungslohn steht. Bis dahin war die
     * Liste leer, und diese Schilder taten nichts.
     */
    public static final Set<String> VORGABE_OHNE_LOHN = Set.of(
            "amethyst_shard", "beef", "blaze_rod", "bone_meal", "bread", "bricks",
            "chorus_fruit", "egg", "end_stone", "ender_pearl", "feather", "glass",
            "honeycomb", "ink_sac", "lantern", "leather", "netherrack", "oak_planks",
            "oak_sapling", "obsidian", "paper", "red_dye", "sandstone", "slime_ball",
            "string", "terracotta", "white_concrete", "white_wool");

    /** Ohne Freigabeliste und OHNE Preisliste - fuer Proben des Lohnvergleichs. */
    public Marktwerte(long tagesdeckel, int lohnProzent,
                      Map<String, List<String>> herkunft) {
        this(tagesdeckel, lohnProzent, herkunft, VORGABE_OHNE_LOHN, Map.of());
    }

    /** Wo der Riegel in der Datei steht. */
    public static final String PFAD_LOHN_PROZENT = "bundesmarkt.ankauf-hoechstens-lohn-prozent";

    /** Wo die Herkunftstafel in der Datei steht. */
    public static final String PFAD_HERKUNFT = "bundesmarkt.herkunft";

    /** Eine 0 heisst: kein Riegel. */
    public static final int KEIN_RIEGEL = 0;

    /** Ab Werk: hoechstens der volle Lohn - nie mehr als die Arbeit. */
    public static final int VORGABE_LOHN_PROZENT = 100;

    /** Mehr als das Zehnfache des Lohns ist kein Riegel mehr, sondern ein Vertipper. */
    public static final int HOECHSTE_LOHN_PROZENT = 1000;

    /** Die ausgelieferte Herkunftstafel - dieselbe wie in der config.yml. */
    public static final Map<String, List<String>> VORGABE_HERKUNFT = ordne(Map.ofEntries(
            Map.entry("ancient_debris", List.of("ancient_debris")),
            Map.entry("beetroot", List.of("beetroots")),
            Map.entry("carrot", List.of("carrots")),
            Map.entry("coal", List.of("coal_ore", "deepslate_coal_ore")),
            Map.entry("cobbled_deepslate", List.of("deepslate")),
            Map.entry("cobblestone", List.of("cobblestone", "stone")),
            Map.entry("cocoa_beans", List.of("cocoa")),
            // Barren gegen den Lohn ihres Erzes [Nutzer 26.12.2026].
            Map.entry("copper_ingot", List.of("copper_ore", "deepslate_copper_ore")),
            Map.entry("diamond", List.of("diamond_ore", "deepslate_diamond_ore")),
            Map.entry("emerald", List.of("emerald_ore", "deepslate_emerald_ore")),
            Map.entry("gold_ingot", List.of("gold_ore", "deepslate_gold_ore")),
            Map.entry("gold_nugget", List.of("nether_gold_ore")),
            Map.entry("iron_ingot", List.of("iron_ore", "deepslate_iron_ore")),
            Map.entry("lapis_lazuli", List.of("lapis_ore", "deepslate_lapis_ore")),
            Map.entry("melon_slice", List.of("melon")),
            Map.entry("potato", List.of("potatoes")),
            Map.entry("quartz", List.of("nether_quartz_ore")),
            Map.entry("raw_copper", List.of("copper_ore", "deepslate_copper_ore")),
            Map.entry("raw_gold", List.of("gold_ore", "deepslate_gold_ore")),
            Map.entry("raw_iron", List.of("iron_ore", "deepslate_iron_ore")),
            Map.entry("redstone", List.of("redstone_ore", "deepslate_redstone_ore")),
            Map.entry("sweet_berries", List.of("sweet_berry_bush"))));

    /** Nur den Deckel setzen - Riegel, Herkunft und Preisliste ab Werk. */
    public Marktwerte(long tagesdeckel) {
        this(tagesdeckel, VORGABE_LOHN_PROZENT, VORGABE_HERKUNFT, VORGABE_OHNE_LOHN,
                VORGABE_GRUNDPREISE);
    }

    public static final String PFAD_TAGESDECKEL = "bundesmarkt.tagesdeckel";

    /**
     * Die Zahl, die KEIN Deckel bedeutet.
     *
     * <p><b>Eine 0 und kein {@code true}/{@code false}</b> - dieselbe Hausregel wie bei
     * {@code handel.zeilen-je-seite}: Das Projekt kennt kein {@code getBoolean}, denn
     * Bukkit liest jedes Wort ausser {@code true} stumm als {@code false}.
     *
     * <p><b>Bis zum 10.11.2026 war die 0 verboten</b>, mit der Begruendung "eine 0 hiesse,
     * niemand kann verkaufen - wer den Ankauf abschalten will, laesst die Liste leer".
     * Die Liste gibt es nicht mehr, und damit ist die 0 frei fuer die Bedeutung, die der
     * Betreiber braucht: ER entscheidet, ob es einen Deckel gibt, und nicht das Programm.
     * Abgeschaltet wird der Ankauf jetzt dadurch, dass kein Schild dafuer steht.
     */
    public static final long KEIN_DECKEL = 0L;

    /**
     * Ab Werk KEIN Deckel [Entscheidung des Nutzers 06.12.2026: keine Tagesdeckel, die
     * Vielspieler bremsen]. Bis dahin 5.000 Mark - die Begruendung von damals steht
     * darunter, falls der Betreiber wieder einen Deckel eintraegt (von 0 aus braucht
     * das {@code wirtschaft.sprung-bestaetigt.markt-tagesdeckel}).
     *
     * <p>Frueher: 5.000 Mark am Tag - ein Viertel des Verdienstdeckels.
     *
     * <p>Gerechnet gegen die Rolle: Der Markt soll die Verwertung sein und keine zweite
     * Arbeit. Bei 2.000 bis 5.000 Mark je Spielstunde aus Arbeit (Plan 8.2) ist das
     * ungefaehr eine Stunde - genug, damit das Verkaufen sich lohnt, und zu wenig, damit
     * es die Arbeit ersetzt.
     *
     * <p>Ein Viertel und nicht die Haelfte: Die Ware, die hier verkauft wird, ist beim
     * Erarbeiten schon einmal bezahlt worden. Wer sie auch noch zum halben Tagessatz
     * verwertet, verdient am selben Block zweimal.
     */
    public static final long VORGABE_TAGESDECKEL = KEIN_DECKEL;

    /** Derselbe Hoechstwert wie beim Verdienstdeckel - dieselbe Rechnung dahinter. */
    public static final long HOECHSTER_TAGESDECKEL = Verdienstwerte.HOECHSTER_TAGESDECKEL;

    public static final Marktwerte VORGABE = new Marktwerte(VORGABE_TAGESDECKEL);

    public Marktwerte {
        if (!brauchbarerLohnProzent(lohnProzent)) {
            throw new IllegalArgumentException("Der Lohnriegel des Bundesmarkts ist "
                    + lohnProzent + " Prozent und liegt nicht zwischen " + KEIN_RIEGEL
                    + " und " + HOECHSTE_LOHN_PROZENT + ". Eine " + KEIN_RIEGEL
                    + " heisst: kein Riegel.");
        }
        if (herkunft == null) {
            throw new IllegalArgumentException("Ohne Herkunftstafel - eine leere ist"
                    + " erlaubt und heisst: nur namensgleiche Gegenstaende vergleichen");
        }
        herkunft = ordne(herkunft);
        if (ohneLohn == null) {
            throw new IllegalArgumentException("Ohne Freigabeliste - eine leere ist erlaubt"
                    + " und heisst: ohne Lohn kein Ankauf des Bundes");
        }
        TreeSet<String> frei = new TreeSet<>();
        for (String g : ohneLohn) {
            if (g == null || g.isBlank()) {
                throw new IllegalArgumentException("Die Freigabeliste nennt einen leeren"
                        + " Gegenstand");
            }
            frei.add(g.trim().toLowerCase(Locale.ROOT));
        }
        ohneLohn = Collections.unmodifiableSet(frei);
        if (grundpreise == null) {
            throw new IllegalArgumentException("Ohne Preisliste - eine leere ist erlaubt und"
                    + " heisst: nur der Lohnvergleich");
        }
        grundpreise = ordnePreise(grundpreise);
        if (!brauchbarerDeckel(tagesdeckel)) {
            throw new IllegalArgumentException("Der Markt-Tagesdeckel ist " + tagesdeckel
                    + " und liegt nicht zwischen " + KEIN_DECKEL + " und "
                    + HOECHSTER_TAGESDECKEL + ". Eine " + KEIN_DECKEL + " heisst: kein"
                    + " Deckel; abgeschaltet wird der Ankauf dadurch, dass kein Schild"
                    + " dafuer steht.");
        }
    }

    /**
     * Ob ueberhaupt ein Deckel gilt.
     *
     * <p>Eine benannte Frage und kein {@code > 0} an den Stellen, die sie brauchen: Die
     * Bedeutung der 0 steht damit an EINER Stelle. Drei Vergleiche daneben liefen
     * auseinander, und dann deckelt der Handel, was die Auskunft fuer unbegrenzt erklaert.
     */
    public boolean gedeckelt() {
        return tagesdeckel > KEIN_DECKEL;
    }

    /** Dieselben Werte mit anderem Deckel - fuer die Proben und den Leser. */
    public Marktwerte mitDeckel(long anderer) {
        return new Marktwerte(anderer, lohnProzent, herkunft, ohneLohn, grundpreise);
    }

    /** Dieselben Werte mit anderem Lohnriegel. */
    public Marktwerte mitLohnProzent(int anderer) {
        return new Marktwerte(tagesdeckel, anderer, herkunft, ohneLohn, grundpreise);
    }

    /** Dieselben Werte mit anderer Herkunftstafel. */
    public Marktwerte mitHerkunft(Map<String, List<String>> andere) {
        return new Marktwerte(tagesdeckel, lohnProzent, andere, ohneLohn, grundpreise);
    }

    /** Dieselben Werte mit anderer Freigabeliste. */
    public Marktwerte mitOhneLohn(Set<String> andere) {
        return new Marktwerte(tagesdeckel, lohnProzent, herkunft, andere, grundpreise);
    }

    /** Dieselben Werte mit anderer Preisliste (Pfennige je Stueck). */
    public Marktwerte mitGrundpreisen(Map<String, Long> andere) {
        return new Marktwerte(tagesdeckel, lohnProzent, herkunft, ohneLohn, andere);
    }

    /**
     * Was der Bund fuer diese Menge zahlt, in ganzen Mark und abgerundet - {@code -1}, wenn
     * der Gegenstand nicht auf der Preisliste steht (auch: eine Ware mit Besonderheit,
     * {@code null}) oder die Preise frei sind ({@link #lohnGeriegelt} ist aus).
     */
    public long listenpreis(String gegenstand, int menge) {
        Long jeStueck = gegenstand == null || !lohnGeriegelt() ? null
                : grundpreise.get(gegenstand.trim().toLowerCase(Locale.ROOT));
        return jeStueck == null ? -1L : Math.multiplyExact((long) menge, jeStueck) / 100L;
    }

    /**
     * Ob ein Bundschild diesen Gegenstand ohne Lohn zum Vergleichen ankaufen darf -
     * nur, wenn er ausdruecklich in {@link #PFAD_OHNE_LOHN} steht. Eine Ware mit
     * Besonderheit ({@code null}) ist nie freigegeben.
     */
    public boolean ohneLohnFreigegeben(String gegenstand) {
        return gegenstand != null && !gegenstand.isBlank()
                && ohneLohn.contains(gegenstand.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * Ein kurzes Kennzeichen der Regeln, die ueber ein Ankaufschild entscheiden -
     * gleicher Inhalt, gleiches Kennzeichen, auch ueber Neustarts. Aendert es sich, koennen
     * abgewiesene Bundschilder jetzt gelten (und werden neu eingelesen).
     */
    public String regelkennung() {
        return Integer.toHexString((lohnProzent + "|" + herkunft + "|"
                + new java.util.TreeSet<>(ohneLohn) + "|" + grundpreise).hashCode());
    }

    /** Ob der Riegel "nie mehr als die Arbeit" greift - die Bedeutung der 0 an EINER Stelle. */
    public boolean lohnGeriegelt() {
        return lohnProzent > KEIN_RIEGEL;
    }

    /** Kleingeschrieben, sortiert, unveraenderlich - und jeder Preis ueber 0. */
    private static Map<String, Long> ordnePreise(Map<String, Long> roh) {
        TreeMap<String, Long> geordnet = new TreeMap<>();
        for (Map.Entry<String, Long> zeile : roh.entrySet()) {
            if (zeile.getKey() == null || zeile.getKey().isBlank() || zeile.getValue() == null
                    || !brauchbarerGrundpreis(zeile.getValue())) {
                throw new IllegalArgumentException("Keine Zeile der Preisliste: " + zeile);
            }
            geordnet.put(zeile.getKey().trim().toLowerCase(Locale.ROOT), zeile.getValue());
        }
        return Collections.unmodifiableMap(geordnet);
    }

    public static boolean brauchbarerGrundpreis(long pfennige) {
        return pfennige > 0L && pfennige <= HOECHSTER_GRUNDPREIS;
    }

    public static boolean brauchbarerDeckel(long mark) {
        return mark >= KEIN_DECKEL && mark <= HOECHSTER_TAGESDECKEL;
    }

    public static boolean brauchbarerLohnProzent(long prozent) {
        return prozent >= KEIN_RIEGEL && prozent <= HOECHSTE_LOHN_PROZENT;
    }

    /**
     * Kleingeschrieben, sortiert, unveraenderlich. Sortiert, damit derselbe Inhalt
     * dieselbe Ausgabe ergibt ({@code Map.copyOf} ist ungeordnet).
     */
    private static Map<String, List<String>> ordne(Map<String, List<String>> roh) {
        TreeMap<String, List<String>> geordnet = new TreeMap<>();
        for (Map.Entry<String, List<String>> zeile : roh.entrySet()) {
            if (zeile.getKey() == null || zeile.getKey().isBlank()
                    || zeile.getValue() == null) {
                throw new IllegalArgumentException("Eine Herkunftszeile ohne Gegenstand"
                        + " oder ohne Quellen: " + zeile);
            }
            List<String> quellen = new java.util.ArrayList<>();
            for (String quelle : zeile.getValue()) {
                if (quelle == null || quelle.isBlank()) {
                    throw new IllegalArgumentException("Die Herkunft von "
                            + zeile.getKey() + " nennt eine leere Quelle");
                }
                quellen.add(quelle.trim().toLowerCase(Locale.ROOT));
            }
            geordnet.put(zeile.getKey().trim().toLowerCase(Locale.ROOT),
                    List.copyOf(quellen));
        }
        return Collections.unmodifiableMap(geordnet);
    }
}
