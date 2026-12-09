package de.freimarken.kern;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Die Verzierungen beim Schmied in Altfurt [07.12.2026, E4] - Muster, Materialien und
 * Gebuehren. Ohne Bukkit: nur Namen und Zahlen; ob ein Name ein echtes Trim-Muster ist,
 * fragt die Naht im Spiel.
 *
 * <p><b>Drei Arten von Mustern</b> [Nutzer 07.12.2026]: gewoehnliche werden mit Mark
 * freigeschaltet, seltene mit Goldmark, und EINZELNE gehoeren nur den Mitgliedern. Ein
 * Mitgliedsmuster wird nicht gekauft - die Mitgliedschaft IST die Freischaltung. Laeuft
 * sie ab, bleibt die verzierte Ruestung, nur neu angebracht wird es nicht mehr.
 *
 * <p>Ein Muster mit Preis 0 (und nicht nur fuer Mitglieder) ist fuer jeden frei.
 *
 * @param anwendenGebuehr  Mark je Anbringen, dazu der Aufpreis des Materials
 * @param entfernenGebuehr Mark je Entfernen
 * @param materialien      Aufpreis in Mark je Trim-Material; fehlt eines, ist es nicht erlaubt
 * @param muster           die Muster in Dateireihenfolge
 */
public record Verzierungswerte(long anwendenGebuehr, long entfernenGebuehr,
                               Map<String, Long> materialien, Map<String, Muster> muster) {

    /** Der hoechste Betrag einer Gebuehr, eines Aufpreises oder eines Musterpreises. */
    public static final long HOECHSTER_BETRAG = 1_000_000_000L;

    /** Womit ein Muster freigeschaltet wird. */
    public enum Waehrung {
        MARK, GOLDMARK;

        /** Der Name in Datei und Tabelle. */
        public String wort() {
            return this == MARK ? "mark" : "goldmark";
        }
    }

    /**
     * Ein Muster.
     *
     * @param preis       der Preis der Freischaltung in seiner Waehrung; 0 = frei
     * @param nurMitglied nur Mitglieder bringen es an - ohne Freischaltung
     */
    public record Muster(String name, Waehrung waehrung, long preis, boolean nurMitglied) {

        /** Ob es ohne Kauf angebracht werden darf (Mitgliedsmuster fragen die Mitgliedschaft). */
        public boolean frei() {
            return !nurMitglied && preis <= 0L;
        }
    }

    /**
     * Welcher Gegenstand im Inventar ein Trim-Material ist - die Regel von Minecraft, keine
     * Einstellung. Ein Material ohne Eintrag hier wird beim Lesen beklagt.
     */
    public static final Map<String, String> GEGENSTAND = geordnet(new String[][] {
            {"iron", "iron_ingot"}, {"copper", "copper_ingot"}, {"gold", "gold_ingot"},
            {"lapis", "lapis_lazuli"}, {"emerald", "emerald"}, {"redstone", "redstone"},
            {"quartz", "quartz"}, {"amethyst", "amethyst_shard"}, {"resin", "resin_brick"},
            {"diamond", "diamond"}, {"netherite", "netherite_ingot"}});

    /** Die Werte ab Werk. */
    public static final Verzierungswerte VORGABE = new Verzierungswerte(250L, 100L,
            vorgabeMaterialien(), vorgabeMuster());

    public Verzierungswerte {
        materialien = Collections.unmodifiableMap(new LinkedHashMap<>(materialien));
        muster = Collections.unmodifiableMap(new LinkedHashMap<>(muster));
    }

    /** Was das Anbringen mit diesem Material kostet - -1, wenn es nicht erlaubt ist. */
    public long anwendenPreis(String material) {
        Long aufpreis = materialien.get(material);
        return aufpreis == null ? -1L : anwendenGebuehr + aufpreis;
    }

    private static Map<String, String> geordnet(String[][] paare) {
        Map<String, String> karte = new LinkedHashMap<>();
        for (String[] paar : paare) {
            karte.put(paar[0], paar[1]);
        }
        return Collections.unmodifiableMap(karte);
    }

    private static Map<String, Long> vorgabeMaterialien() {
        Map<String, Long> karte = new LinkedHashMap<>();
        for (String name : GEGENSTAND.keySet()) {
            karte.put(name, 0L);
        }
        karte.put("diamond", 250L);
        karte.put("netherite", 1_000L);
        return karte;
    }

    private static Map<String, Muster> vorgabeMuster() {
        Map<String, Muster> karte = new LinkedHashMap<>();
        Object[][] zeilen = {
                {"sentry", Waehrung.MARK, 5_000L, false}, {"coast", Waehrung.MARK, 5_000L, false},
                {"dune", Waehrung.MARK, 5_000L, false}, {"snout", Waehrung.MARK, 7_500L, false},
                {"rib", Waehrung.MARK, 7_500L, false}, {"wayfinder", Waehrung.MARK, 7_500L, false},
                {"raiser", Waehrung.MARK, 7_500L, false}, {"shaper", Waehrung.MARK, 7_500L, false},
                {"host", Waehrung.MARK, 7_500L, false}, {"tide", Waehrung.MARK, 10_000L, false},
                {"flow", Waehrung.MARK, 10_000L, false}, {"bolt", Waehrung.MARK, 10_000L, false},
                {"wild", Waehrung.GOLDMARK, 6L, false}, {"ward", Waehrung.GOLDMARK, 8L, false},
                {"vex", Waehrung.GOLDMARK, 10L, false}, {"spire", Waehrung.GOLDMARK, 10L, false},
                {"eye", Waehrung.MARK, 0L, true}, {"silence", Waehrung.MARK, 0L, true}};
        for (Object[] z : zeilen) {
            karte.put((String) z[0], new Muster((String) z[0], (Waehrung) z[1], (Long) z[2],
                    (Boolean) z[3]));
        }
        return karte;
    }
}
