package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.Parzelle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Seite "Meine Kosmetik" im Menue der Muenzhaus-Figur [13.12.2026, K48] - die Figur mit
 * {@code menue: vorrat} ({@link Vorratmenue}). Sie zeigt, was der Spieler besitzt (alle Arten
 * der Kosmetik), und markiert das Angelegte; ein Klick TIPPT {@code /mark muenzhaus tragen
 * <posten>} bzw. {@code ablegen}. Entschieden wird nur dort ({@link Kosmetikhaus#trage},
 * {@link Kosmetikhaus#lege}) - das Menue hat keine zweite Regel. Stadtschmuck steht nur da,
 * wo ihn die Tafel des Kosmetikhauses zeigt (die eigene Freistadt, in der der Spieler steht).
 *
 * <p>Seitennamen: {@code km:<n>}, von 0 an; eine zu grosse Nummer zeigt die letzte Seite.
 */
final class Kosmetikmenue {

    /** Seitenname und Vorsatz: {@code km:<n>}. */
    static final String SEITE = "km:";
    /** Faecher der Posten je Seite: drei Reihen zu sieben. */
    static final int[] FAECHER = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34};
    /** Die Reihe unten: Blaettern zurueck, Zurueck zur Auswahl, Blaettern vor. */
    static final int FACH_VORHER = 37;
    static final int FACH_ZURUECK = 40;
    static final int FACH_WEITER = 43;
    /** Reihen der Seite. */
    static final int REIHEN = 5;

    private final Supplier<Kosmetikhaus> haus;
    private final Sprache sprache;

    Kosmetikmenue(Supplier<Kosmetikhaus> haus, Sprache sprache) {
        if (haus == null || sprache == null) {
            throw new IllegalArgumentException("Das Kosmetikmenue braucht Haus und Sprache");
        }
        this.haus = haus;
        this.sprache = sprache;
    }

    /** Ob ein Seitenname zu dieser Seite gehoert. */
    static boolean istSeite(String seite) {
        return seite != null && seite.startsWith(SEITE);
    }

    /**
     * Ob die Seite ueberhaupt etwas zeigen kann [R50 C50]: ohne Kosmetikhaus (der Start brach
     * davor ab) bliebe der Knopf tot - ein Klick gaebe nur die Stoerzeile. Dann steht er nicht
     * auf der Startseite.
     */
    boolean wirkt() {
        try {
            return haus.get() != null;
        } catch (RuntimeException fehler) {
            return false;
        }
    }

    /** Der Knopf auf der Startseite des Vorrats - fuehrt zur ersten Seite. */
    static Menuetafel.Eintrag knopf(int fach) {
        return new Menuetafel.Eintrag(fach, KosmetikSatz.MENUE_KNOPF_NAME,
                KosmetikSatz.MENUE_KNOPF_ERKLAERUNG, "name_tag",
                new Menuetafel.Ziel.Seite(SEITE + 0), Einsatz.keine());
    }

    /** Eine Seite fuer diesen Spieler - leer bei einer Stoerung (Haus fehlt oder schweigt). */
    Optional<Menuetafel> seite(UUID wer, Optional<Parzelle> hier, String seite) {
        Kosmetikhaus h = haus.get();
        if (h == null) {
            return Optional.empty();
        }
        Optional<Kosmetikhaus.Kosmetiktafel> tafel;
        try {
            tafel = h.tafel(wer, hier);
        } catch (RuntimeException fehler) {
            return Optional.empty();
        }
        if (tafel.isEmpty()) {
            return Optional.empty();
        }
        List<Kosmetikhaus.Zeile> meine = new ArrayList<>();
        for (Kosmetikhaus.Zeile zeile : tafel.get().zeilen()) {
            if (zeile.besessen()) {
                meine.add(zeile);
            }
        }
        int seiten = Math.max(1, (meine.size() + FAECHER.length - 1) / FAECHER.length);
        int nr = Math.min(nummer(seite), seiten - 1);
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        int von = nr * FAECHER.length;
        int bis = Math.min(meine.size(), von + FAECHER.length);
        for (int i = von; i < bis; i++) {
            e.add(posten(FAECHER[i - von], meine.get(i)));
        }
        if (meine.isEmpty()) {
            e.add(new Menuetafel.Eintrag(22, KosmetikSatz.MENUE_LEER_NAME,
                    KosmetikSatz.MENUE_LEER_ERKLAERUNG, "barrier",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        Einsatz blaettern = Einsatz.von("seite", nr + 1).mit("seiten", seiten);
        if (nr > 0) {
            e.add(new Menuetafel.Eintrag(FACH_VORHER, KosmetikSatz.MENUE_VORHER_NAME,
                    KosmetikSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(SEITE + (nr - 1)), blaettern));
        }
        e.add(new Menuetafel.Eintrag(FACH_ZURUECK, VorratSatz.MENUE_ZURUECK_NAME,
                VorratSatz.MENUE_ZURUECK_ERKLAERUNG, "barrier",
                new Menuetafel.Ziel.Seite(Vorratmenue.START), Einsatz.keine()));
        if (nr < seiten - 1) {
            e.add(new Menuetafel.Eintrag(FACH_WEITER, KosmetikSatz.MENUE_WEITER_NAME,
                    KosmetikSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(SEITE + (nr + 1)), blaettern));
        }
        return Optional.of(new Menuetafel(KosmetikSatz.MENUE_TITEL, REIHEN, e));
    }

    /**
     * Ein Posten: angelegt - Klick legt ab; anlegbar - Klick legt an; sonst ruht er. Die
     * Befehle sind die der Befehlszeile; was sie ablehnen, sagen sie selbst.
     */
    private Menuetafel.Eintrag posten(int fach, Kosmetikhaus.Zeile zeile) {
        String schluessel = zeile.posten().schluessel();
        Kosmetikart art = zeile.posten().art();
        Einsatz einsatz = Einsatz.von("name", Kosmetiktext.postenname(sprache, zeile.posten()))
                .mit("art", Kosmetiktext.artwort(sprache, art));
        Satz erklaerung;
        Menuetafel.Ziel ziel;
        if (art.wirktDurchBesitz()) {
            erklaerung = KosmetikSatz.MENUE_POSTEN_BESITZ_ERKLAERUNG;
            ziel = new Menuetafel.Ziel.Nichts();
        } else if (zeile.angelegt()) {
            erklaerung = KosmetikSatz.MENUE_POSTEN_ANGELEGT_ERKLAERUNG;
            ziel = new Menuetafel.Ziel.Befehl("mark muenzhaus ablegen " + schluessel);
        } else if (zeile.anlegbar() && zeile.ortsabsage().isEmpty()) {
            erklaerung = KosmetikSatz.MENUE_POSTEN_ERKLAERUNG;
            ziel = new Menuetafel.Ziel.Befehl("mark muenzhaus tragen " + schluessel);
        } else {
            erklaerung = KosmetikSatz.MENUE_POSTEN_RUHT_ERKLAERUNG;
            ziel = new Menuetafel.Ziel.Nichts();
        }
        return new Menuetafel.Eintrag(fach, KosmetikSatz.MENUE_POSTEN_NAME, erklaerung,
                gegenstand(art), ziel, einsatz);
    }

    private static int nummer(String seite) {
        if (!istSeite(seite)) {
            return 0;
        }
        String rest = seite.substring(SEITE.length());
        return rest.matches("[0-9]{1,4}") ? Integer.parseInt(rest) : 0;
    }

    /** Das Bild einer Art im Menue - eine Eigenschaft der Art, keine Einstellung. */
    static String gegenstand(Kosmetikart art) {
        return switch (art) {
            case TITEL -> "name_tag";
            case NAMENSFARBE -> "red_dye";
            case CHATFARBE -> "paper";
            case LAUFSPUR -> "leather_boots";
            case FEUERWERK -> "firework_rocket";
            case STADTBANNER -> "white_banner";
            case KARTENFARBE -> "filled_map";
            case PFEILSPUR -> "arrow";
            case FLUGSPUR -> "elytra";
            case REITSPUR -> "saddle";
            case PFERDEDECKE -> "leather_horse_armor";
            case PFERDENAMENSFARBE -> "lead";
            case HAUSTIER -> "bone";
            case HEIMATPLATZ -> "red_bed";
            case AURA -> "glowstone_dust";
        };
    }
}
