package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * DIE REGELN DES FARMSCHUTZES [13.12.2026, R49 Plan 2.5/2.6; Geruest N49] - eine Liste
 * fuer alle drei Bereiche (Wesen, Dorf, Pflanzen).
 *
 * <p>Die Regel selbst steht in der {@code config.yml} unter {@code farmschutz:} - ein
 * NAME je Eingriff, keine Wahrheitswerte. Dieselbe Begruendung wie bei {@link Weltregel}:
 * Bukkit liest jedes Wort ausser {@code true} stumm als {@code false}, eine Namensliste
 * dagegen beklagt jeden Namen, den sie nicht kennt, und nennt die erlaubten.
 *
 * <p>{@link #abWerk()} haelt die Nutzerentscheide vom 13.12.2026 fest: Beim Dorf steht ab
 * Werk NUR {@link #RABATT}; die uebrigen Dorf-Regeln sind gebaut, aber aus. Beim Spawner
 * gilt der Vorrat ({@link #SPAWNER}), nicht {@link #SPAWNER_ERTRAG}; die Fangbremse ist
 * {@link #DICHTE}, nicht {@link #HERKUNFT}. Die Liste {@code farmschutz.regeln} der
 * ausgelieferten Datei nennt genau diese Namen - eine Probe haelt beide gleich.
 *
 * <p>Das Geruest (N49) liest und klagt nur; was eine Regel TUT, bauen die Bahnen C, D und
 * E in ihren Wachen. Ohne sie wirkt keine Regel.
 */
public enum Farmregel {

    // ---- Wesen (Bahn C: Ertrag, Dichte, Herkunft; Bahn D: der Rest) ----
    /** Beute, Erfahrung und Lohn nur von Spielerhand (Urteil 2.3). */
    ERTRAG("ertrag", Bereich.WESEN, true),
    /** Fangbremse: zu viele Tode derselben Art an einem Ort - der Ertrag ruht dort. */
    DICHTE("dichte", Bereich.WESEN, true),
    /** Fangbremse nach Herkunftsabstand - gebaut, ab Werk aus. */
    HERKUNFT("herkunft", Bereich.WESEN, false),
    /** Farmgruende fuer das Entstehen (Eisengolem, Portal-Gold, Shulker, Spender-Ei). */
    ENTSTEHEN("entstehen", Bereich.WESEN, true),
    /** Kein natuerliches Monster auf gebautem Boden. */
    BODEN("boden", Bereich.WESEN, true),
    /** Natuerliche Spawner haben einen Vorrat und sind danach erschoepft. */
    SPAWNER("spawner", Bereich.WESEN, true),
    /** Spawner-Wesen geben nie Ertrag - gebaut, ab Werk aus. */
    SPAWNER_ERTRAG("spawner-ertrag", Bereich.WESEN, false),
    /** Kreischer-Ruhe nach dem Tod eines Waerters. */
    KREISCHER("kreischer", Bereich.WESEN, true),
    /** Kein Scheren per Spender. */
    SCHUR("schur", Bereich.WESEN, true),
    /** Piglins tauschen nur Gold aus Spielerhand. */
    PIGLIN_HAND("piglin-hand", Bereich.WESEN, true),

    // ---- Dorf (Bahn D) - ab Werk nur rabatt [Nutzerentscheid 13.12.2026] ----
    /** Dorfbewohner vermehren sich nicht. */
    ZUCHT("zucht", Bereich.DORF, false),
    /** Keine Rabatte (Ruf, Heilung, Held des Dorfes). */
    RABATT("rabatt", Bereich.DORF, true),
    /** Verbrauchte Angebote fuellen sich nicht nach. */
    NACHSCHUB("nachschub", Bereich.DORF, false),
    /** Kein Neuwuerfeln von Beruf und Angeboten. */
    NEUWURF("neuwurf", Bereich.DORF, false),
    /** Dorfbewohner handeln gar nicht. */
    HANDEL("handel", Bereich.DORF, false),
    /** Kein Heilen von Zombie-Dorfbewohnern zum Rabatt. */
    HEILEN("heilen", Bereich.DORF, false),
    /** Keine Erfahrung aus dem Handel mit Dorfbewohnern. */
    HANDELS_XP("handels-xp", Bereich.DORF, false),
    /** Der Wanderhaendler. */
    WANDERHAENDLER("wanderhaendler", Bereich.DORF, false),

    // ---- Pflanzen (Bahn E) ----
    /** Kolben ernten keine Pflanzen. */
    KOLBENERNTE("kolbenernte", Bereich.PFLANZEN, true),
    /** Wasser haelt vor Pflanzen. */
    WASSERERNTE("wasserernte", Bereich.PFLANZEN, true),
    /** Kein Kaktuswachstum neben festem Block. */
    KAKTUSFARM("kaktusfarm", Bereich.PFLANZEN, true),
    /** Knochenmehl bleibt im Spender. */
    SPENDERDUENGER("spenderduenger", Bereich.PFLANZEN, true),
    /** Schere oder Flasche aus dem Spender am Bienenstock. */
    SPENDERSTOCK("spenderstock", Bereich.PFLANZEN, true),
    /** Dorfbewohner-Bauern ernten nicht. */
    BAUERN("bauern", Bereich.PFLANZEN, true),
    /** Fuechse ernten nicht. */
    FUCHS("fuchs", Bereich.PFLANZEN, true),
    /** Spender-Pfeil auf Chorus. */
    SPENDERPFEIL("spenderpfeil", Bereich.PFLANZEN, true),
    /** Sprengung ohne Spieler erntet nichts. */
    SPRENGERNTE("sprengernte", Bereich.PFLANZEN, true),
    /** Nachbruch ohne Spieler ohne Drop. */
    ZERFALL("zerfall", Bereich.PFLANZEN, true),
    /** Ein Satz beim Bau einer Maschine neben Pflanzen - nichts wird abgebrochen. */
    BAUHINWEIS("bauhinweis", Bereich.PFLANZEN, true);

    /** Wo eine Regel eingreift - und welche Wache sie fragt. */
    public enum Bereich {
        /** Farmwesenwache und die Fassade (Ertrag). */
        WESEN,
        /** Dorfwache. */
        DORF,
        /** Pflanzenwache. */
        PFLANZEN
    }

    private final String schluessel;
    private final Bereich bereich;
    private final boolean abWerk;

    Farmregel(String schluessel, Bereich bereich, boolean abWerk) {
        this.schluessel = schluessel;
        this.bereich = bereich;
        this.abWerk = abWerk;
    }

    /** Wie die Regel in der {@code config.yml} heisst. */
    public String schluessel() {
        return schluessel;
    }

    /** Wo die Regel eingreift. */
    public Bereich bereich() {
        return bereich;
    }

    /** Ob die Regel in der ausgelieferten Vorgabe {@code farmschutz.regeln} steht. */
    public boolean abWerk() {
        return abWerk;
    }

    /**
     * Die Regel zu einem Namen aus der Datei - oder {@code null} MIT einer Klage.
     *
     * <p>Gross- und Kleinschreibung und Leerraum am Rand zaehlen nicht. Ein unbekannter
     * oder leerer Name gibt {@code null} und haengt eine Zeile an {@code klagen}: wo er
     * stand ({@code wo}, etwa {@code "farmschutz.regeln"} oder
     * {@code "farmschutz.welten.nether"}), was dort stand und welche Namen es gibt. Der
     * Name gilt dann nicht - die uebrigen schon.
     *
     * @param name   der Name aus der Datei, darf {@code null} sein
     * @param wo     der Pfad in der Datei, fuer die Klage
     * @param klagen hierhin kommt die Klage; {@code null} heisst: still
     */
    public static Farmregel vonName(String name, String wo, List<String> klagen) {
        String sauber = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        for (Farmregel regel : values()) {
            if (regel.schluessel.equals(sauber)) {
                return regel;
            }
        }
        if (klagen != null) {
            klagen.add("config.yml " + wo + ": unbekannte Farmregel \""
                    + (name == null ? "" : name.trim()) + "\" - sie gilt nicht. Erlaubt: "
                    + String.join(", ", erlaubteNamen()) + ".");
        }
        return null;
    }

    /** Alle Namen, die die Datei kennt - fuer die Klage ueber einen Tippfehler. */
    public static List<String> erlaubteNamen() {
        List<String> namen = new ArrayList<>();
        for (Farmregel regel : values()) {
            namen.add(regel.schluessel);
        }
        return List.copyOf(namen);
    }

    /** Die Namen der ausgelieferten Vorgabe ({@link #abWerk()}), in dieser Reihenfolge. */
    public static List<String> namenAbWerk() {
        List<String> namen = new ArrayList<>();
        for (Farmregel regel : values()) {
            if (regel.abWerk) {
                namen.add(regel.schluessel);
            }
        }
        return List.copyOf(namen);
    }
}
