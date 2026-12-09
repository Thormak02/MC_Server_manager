package de.freimarken.kern;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Die Arten der Berufsfaehigkeiten [08.12.2026, E2, J2] - die Arten sind Programm, die
 * ZUORDNUNG zu Beruf und Stufe steht in der config.yml ({@code berufsstufen.faehigkeiten}).
 *
 * <p>{@link #gebaut()} ist die EINE Frage, ob eine Art wirkt: Das Meisterbuch sagt danach
 * "kommt bald", und {@link Faehigkeitsregel} sperrt danach. Eine zweite Frage (etwa: steht
 * eine Sprachzeile da?) waere eine Zusage ohne Bau.
 *
 * <p>Je Art die einstellbaren Zahlen mit Vorgabe und Bereich - der Leser kennt sonst keine.
 */
public enum Faehigkeitsart {

    ERZSPUERSINN("erzspuersinn", true, false, 10, 600,
            List.of(new Zahl("radius", 8, 1, 16), new Zahl("hoechstens", 64, 1, 512)),
            "erze", List.of("coal_ore", "deepslate_coal_ore", "iron_ore", "deepslate_iron_ore",
                    "copper_ore", "deepslate_copper_ore", "gold_ore", "deepslate_gold_ore",
                    "redstone_ore", "deepslate_redstone_ore", "lapis_ore", "deepslate_lapis_ore",
                    "diamond_ore", "deepslate_diamond_ore", "emerald_ore",
                    "deepslate_emerald_ore", "nether_gold_ore", "nether_quartz_ore",
                    "ancient_debris")),
    // Die drei Massenabbau-Arten [J3]: hoechstens = Zusatzbloecke OHNE den von Hand
    // gebrochenen; je-tick = Bloecke je Tick; ketten-lohn-prozent = Lohnanteil der
    // Zusatzbloecke (der erste zahlt voll). Gebrochen wird nur ueber Kettenabbau.
    ADERABBAU("aderabbau", true, false, 30, 300,
            List.of(new Zahl("hoechstens", 12, 1, 64), new Zahl("je-tick", 4, 1, 16),
                    new Zahl("ketten-lohn-prozent", 100, 0, 100)),
            "erze", List.of("coal_ore", "deepslate_coal_ore", "iron_ore", "deepslate_iron_ore",
                    "copper_ore", "deepslate_copper_ore", "gold_ore", "deepslate_gold_ore",
                    "redstone_ore", "deepslate_redstone_ore", "lapis_ore", "deepslate_lapis_ore",
                    "diamond_ore", "deepslate_diamond_ore", "emerald_ore",
                    "deepslate_emerald_ore", "nether_gold_ore", "nether_quartz_ore")),
    GANZER_STAMM("ganzer-stamm", true, false, 30, 300,
            List.of(new Zahl("hoechstens", 48, 1, 256), new Zahl("je-tick", 6, 1, 16),
                    new Zahl("mindest-blaetter", 4, 1, 64),
                    new Zahl("ketten-lohn-prozent", 100, 0, 100)),
            "holz", List.of("oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log",
                    "dark_oak_log", "mangrove_log", "cherry_log", "pale_oak_log")),
    // Nachpflanzen [J4a]: Faellt der UNTERSTE Stammblock (darunter ein Boden der Liste),
    // setzt er einen passenden Setzling aus dem Rucksack - ueber ein echtes Setz-Ereignis.
    NACHPFLANZEN("nachpflanzen", true, false, 120, 600, List.of(), "boden",
            List.of("dirt", "grass_block", "podzol", "coarse_dirt", "rooted_dirt",
                    "moss_block", "mud", "muddy_mangrove_roots")),
    ERNTESICHEL("erntesichel", true, false, 30, 300,
            List.of(new Zahl("radius", 1, 1, 3), new Zahl("je-tick", 9, 1, 49),
                    new Zahl("ketten-lohn-prozent", 100, 0, 100)),
            "pflanzen", List.of("wheat", "carrots", "potatoes", "beetroots", "nether_wart")),
    // Giesskanne und Erntesegen [J4a]: Dauer 0 = sofort; EIN Weg (Wachstumsregel). stufen 0
    // = reif. Die Pflanzenliste weist der Leser gegen Wachstumsregel.FELDFRUECHTE ab; die
    // Vorgabe laesst die Netherwarze weg (Wachstumsregel.VORGABE_SCHUB).
    GIESSKANNE("giesskanne", true, false, 0, 900,
            List.of(new Zahl("radius", 2, 1, 4), new Zahl("stufen", 2, 0, 7),
                    new Zahl("reichweite", 5, 1, 8)),
            "pflanzen", Wachstumsregel.VORGABE_SCHUB),
    GLUECKSKOEDER("glueckskoeder", true, true, 300, 1800,
            List.of(new Zahl("glueck", 2, 1, 5)), null, List.of()),
    SCHNELLBISS("schnellbiss", true, true, 180, 1200,
            List.of(new Zahl("warten-von", 40, 1, 1200), new Zahl("warten-bis", 160, 1, 1200)),
            null, List.of()),
    FAEHRTE("faehrte", true, false, 20, 300, List.of(new Zahl("radius", 48, 8, 128)), null,
            List.of()),
    // Saubere Beute [J4a]: Chance auf +1 eines VORHANDENEN Drops der Liste, Erfahrung +X %.
    SAUBERE_BEUTE("saubere-beute", true, false, 120, 900,
            List.of(new Zahl("chance-prozent", 25, 0, 100),
                    new Zahl("erfahrung-prozent", 50, 0, 200)),
            "materialien", List.of("leather", "rabbit_hide", "feather", "bone", "string",
                    "gunpowder")),
    // Geruest [J4g]: ein Stapel Leih-Geruest (stapel) fuer die dauer; JEDER gesetzte Block
    // verschwindet lebenszeit Sekunden nach dem Setzen (Register im Chunk).
    // rueckgabe-beim-abbau 1 = ein abgebauter Block kommt in den Stapel zurueck.
    // sanfter-fall: Sekunden Sanfter Fall fuer jeden nahe einem verschwindenden Block.
    GERUEST("geruest", true, false, 600, 900,
            List.of(new Zahl("stapel", 64, 1, 64), new Zahl("lebenszeit", 600, 10, 3_600),
                    new Zahl("rueckgabe-beim-abbau", 1, 0, 1),
                    new Zahl("sanfter-fall", 6, 0, 60)), null, List.of()),
    // Messband [J4]: Schleichen + Klick auf Bloecke mit leerer Hand - Links Punkt A, Rechts
    // Punkt B; Kasten nur fuer ihn und die Masse. Liest nur.
    MESSBAND("messband", true, false, 300, 30, List.of(), null, List.of()),
    // Grubenlicht [J4b]: Nachtsicht und Eile in KURZEN Dauern nachgesetzt (nie entfernt);
    // nachtsicht 0 = aus, eile = Stufe (0 = aus).
    GRUBENLICHT("grubenlicht", true, false, 300, 1200,
            List.of(new Zahl("nachtsicht", 1, 0, 1), new Zahl("eile", 2, 0, 3)), null,
            List.of()),
    // Kraftschlag [J4b]: Anschlagen eines Holzblocks der Liste (Muster mit *) mit der Axt
    // gibt Eile fuer 2 Sekunden.
    KRAFTSCHLAG("kraftschlag", true, false, 120, 900, List.of(new Zahl("eile", 3, 1, 3)),
            "holz", List.of("*_log", "*_wood", "*_stem", "*_hyphae", "bamboo_block")),
    ERNTESEGEN("erntesegen", true, false, 0, 1800,
            List.of(new Zahl("radius", 3, 1, 5), new Zahl("stufen", 0, 0, 7),
                    new Zahl("reichweite", 5, 1, 8)),
            "pflanzen", Wachstumsregel.VORGABE_SCHUB),
    // Tiefseefang [J4b]: ein Fang wird mit chance-prozent gegen einen Schatz der EIGENEN
    // Tabelle getauscht (nur reine Materialnamen - nie verzaubert, siehe verzauberbar).
    TIEFSEEFANG("tiefseefang", true, true, 300, 1800,
            List.of(new Zahl("chance-prozent", 20, 0, 100)), null, List.of()),
    // Lockruf [J4b]: Tiere der Art, auf die er schaut, laufen per Pfadsuche zu ihm - nie
    // versetzt. reichweite = Blick, radius = Umkreis, hoechstens = Zahl, tempo-prozent =
    // Laufgeschwindigkeit (100 = normal). tiere nur aus LOCKTIERE.
    LOCKRUF("lockruf", true, false, 20, 600,
            List.of(new Zahl("reichweite", 16, 1, 32), new Zahl("radius", 32, 4, 64),
                    new Zahl("hoechstens", 12, 1, 24), new Zahl("tempo-prozent", 125, 50, 200)),
            "tiere", List.of("cow", "sheep", "pig", "chicken", "goat", "rabbit", "mooshroom")),
    // Feldwerkbank [J4b]: ein kleines Wahlmenue, dann Werkbank, Steinsaege oder Webstuhl
    // ohne Block. Waehrend der Dauer oeffnet die Geste erneut, ohne neue Abklingzeit.
    // arten nur aus WERKBANKARTEN.
    FELDWERKBANK("feldwerkbank", true, false, 600, 1200, List.of(), "arten",
            List.of("werkbank", "steinsaege", "webstuhl"));

    /**
     * Die Tiere, die ein Lockruf je rufen darf [J4b] - die Obermenge der Liste in der Datei.
     * Nie Dorfbewohner, Golems, Monster (kein "Zombie zum Nachbarn locken") und keine
     * Pferde, Esel, Lamas (Gestuet und Rennen bleiben unberuehrt).
     */
    public static final List<String> LOCKTIERE = List.of("cow", "sheep", "pig", "chicken",
            "goat", "rabbit", "mooshroom", "turtle", "frog", "armadillo");

    /** Die Oberflaechen der Feldwerkbank [J4b] - die Obermenge der Liste in der Datei. */
    public static final List<String> WERKBANKARTEN = List.of("werkbank", "steinsaege",
            "webstuhl");

    /** Eine einstellbare ganze Zahl einer Art: Name in der Datei, Vorgabe, Bereich. */
    public record Zahl(String name, int vorgabe, int min, int max) {
        public Zahl {
            if (name == null || name.isBlank() || min > max || vorgabe < min || vorgabe > max) {
                throw new IllegalArgumentException("Unbrauchbare Zahl " + name);
            }
        }
    }

    /** Hoechste Wirkdauer in Sekunden. */
    public static final int HOECHSTE_DAUER = 3_600;
    /** Hoechste Abklingzeit in Sekunden (ein Tag). */
    public static final int HOECHSTE_ABKLINGZEIT = 86_400;

    private final String schluessel;
    private final boolean gebaut;
    private final boolean angelt;
    private final int dauer;
    private final int abklingzeit;
    private final List<Zahl> zahlen;
    private final String listenname;
    private final List<String> liste;

    Faehigkeitsart(String schluessel, boolean gebaut, boolean angelt, int dauer,
                   int abklingzeit, List<Zahl> zahlen, String listenname, List<String> liste) {
        this.schluessel = schluessel;
        this.gebaut = gebaut;
        this.angelt = angelt;
        this.dauer = dauer;
        this.abklingzeit = abklingzeit;
        this.zahlen = List.copyOf(zahlen);
        this.listenname = listenname;
        this.liste = List.copyOf(liste);
    }

    /** Der Name in der config.yml und im Befehl. */
    public String schluessel() {
        return schluessel;
    }

    /** Ob diese Art wirkt - sonst "kommt bald". */
    public boolean gebaut() {
        return gebaut;
    }

    /**
     * Ob die Art SOFORT wirkt (Vorgabe-Dauer 0): kein Ablauf, keine Dauer in der Datei.
     * Nur diese Arten duerfen Dauer 0 haben - eine Art mit Wirkung ueber Zeit bekaeme sonst
     * eine, die nie endet.
     */
    public boolean sofort() {
        return dauer == 0;
    }

    /** Ob die Art beim Angeln wirkt - dann gilt der Wettbewerbs-Riegel. */
    public boolean angelt() {
        return angelt;
    }

    /** Die Vorgabe der Wirkdauer in Sekunden. */
    public int vorgabeDauer() {
        return dauer;
    }

    /** Die Vorgabe der Abklingzeit in Sekunden. */
    public int vorgabeAbklingzeit() {
        return abklingzeit;
    }

    /** Die einstellbaren Zahlen dieser Art. */
    public List<Zahl> zahlen() {
        return zahlen;
    }

    /** Der Name der Materialliste dieser Art - oder {@code null}, wenn sie keine hat. */
    public String listenname() {
        return listenname;
    }

    /** Die Vorgabe der Materialliste. */
    public List<String> vorgabeListe() {
        return liste;
    }

    /**
     * Ob die Materialliste MUSTER traegt ({@code *_log}) statt reiner Namen - dann fragt die
     * Wirkung {@link Faehigkeitswerte#passtMuster}, nie {@code contains}.
     */
    public boolean listeMitMustern() {
        return this == KRAFTSCHLAG;
    }

    /**
     * Was die Liste dieser Art hoechstens enthalten darf - {@code null}, wenn nur das
     * Namensmuster gilt. Der Leser weist alles andere mit Klage ab.
     */
    public List<String> erlaubteListe() {
        return switch (this) {
            case GIESSKANNE, ERNTESEGEN -> Wachstumsregel.FELDFRUECHTE;
            case LOCKRUF -> LOCKTIERE;
            case FELDWERKBANK -> WERKBANKARTEN;
            default -> null;
        };
    }

    /**
     * Ob die Geste waehrend der Wirkung ERNEUT oeffnet, ohne neue Abklingzeit [J4b,
     * Feldwerkbank] - sonst sagt sie "wirkt schon".
     */
    public boolean oeffnetErneut() {
        return this == FELDWERKBANK;
    }

    /**
     * Die Vorgabe der Weltliste [J4g] - leer = die ganze Rahmenmenge. Nur das Geruest ist
     * enger: echte Bloecke nur, wo Besitz und Baurecht gelten - nie Farmwelten, nie
     * Wolkenwerder. Eine leere Liste in der Datei oeffnet es NICHT weiter (Leser).
     */
    public java.util.Set<String> vorgabeWelten() {
        return this == GERUEST ? java.util.Set.of("marktstadt", "freistaedte", "hafenwerder")
                : java.util.Set.of();
    }

    /** Der Name der Gewichtstabelle dieser Art - oder {@code null}, wenn sie keine hat. */
    public String tabellenname() {
        return this == TIEFSEEFANG ? "schaetze" : null;
    }

    /** Die Vorgabe der Gewichtstabelle - leer, wenn die Art keine hat. */
    public java.util.Map<String, Integer> vorgabeTabelle() {
        if (this != TIEFSEEFANG) {
            return java.util.Map.of();
        }
        return java.util.Map.of("nautilus_shell", 40, "name_tag", 20, "saddle", 20,
                "prismarine_crystals", 15, "heart_of_the_sea", 1);
    }

    /**
     * Was ein Schatz NIE sein darf [J4b, Tiefseefang]: ein verzaubertes Buch und alles, was
     * sich verzaubern laesst (Werkzeug, Waffe, Ruestung, Angel, Kopf, Kuerbis). Der Fang
     * ist zwar immer ein nacktes Stueck - aber die Tabelle soll gar nicht erst nach dem
     * Mending-Weg aussehen, den die Werkstatt sperrt.
     */
    public static final List<String> NIE_SCHATZ = List.of("enchanted_book", "book",
            "*_sword", "*_axe", "*_pickaxe", "*_shovel", "*_hoe", "*_spear", "*_helmet",
            "*_chestplate", "*_leggings", "*_boots", "bow", "crossbow", "trident", "mace",
            "fishing_rod", "shears", "flint_and_steel", "carrot_on_a_stick",
            "warped_fungus_on_a_stick", "shield", "elytra", "brush", "carved_pumpkin",
            "*_head", "*_skull");

    /** Ob dieser Name nie ein Schatz sein darf ({@link #NIE_SCHATZ}). */
    public static boolean verzauberbar(String material) {
        return material != null && Faehigkeitswerte.passtMuster(NIE_SCHATZ, material);
    }

    /** Die Art zu einem Namen aus der Datei oder dem Befehl. */
    public static Optional<Faehigkeitsart> von(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String klein = name.trim().toLowerCase(Locale.ROOT);
        for (Faehigkeitsart a : values()) {
            if (a.schluessel.equals(klein)) {
                return Optional.of(a);
            }
        }
        return Optional.empty();
    }
}
