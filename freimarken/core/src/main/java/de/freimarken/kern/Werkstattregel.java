package de.freimarken.kern;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reparieren und Verzieren nur beim Schmied [07.12.2026, Nutzerentscheidungen E10 und E4].
 *
 * <p><b>EINE Regel, viele Eingaenge.</b> Amboss, Schleifstein, Werkbank, Crafter, die
 * Mending-Wirkung, Beute, Angeln, Tresore, Handel, Verzauberungstisch, Mobs, Archaeologie
 * und der Schmiedetisch fragen alle nur diese Klasse. Die Wache in der Spielhaelfte liest
 * aus einem Gegenstand nur aus, was hier als {@link Stueck} steht, und setzt um, was hier
 * entschieden wird. Ohne Bukkit, weil {@code new ItemStack} ohne Server wirft - so ist jede
 * Entscheidung in einer Probe durchlaufbar.
 *
 * <p><b>Jeder Weg ist einzeln abschaltbar</b> ({@code werkstatt.sperren}), und alle
 * zusammen haengen an {@code werkstatt.an}. Der Schalter steht ab Werk auf AUS: Ohne den
 * Schmied gaebe es sonst gar keine Reparatur.
 *
 * <p><b>Vorhandene Mending-Stuecke bleiben, wirken aber nicht.</b> Die Mending-Wirkung ist
 * ein einziger Riegel, der jedes Stueck ueberall trifft - im Rucksack, in einer Ender-Truhe,
 * in einem Shulker in einer Ladenkiste. Ein Entfernen beim Aufheben oder Beitreten erreichte
 * nur einen Teil davon, und es waere eine Enteignung.
 *
 * <p><b>Die Netherit-Aufwertungsvorlage ist KEINE Verzierung</b>, sondern Spielmechanik: Sie
 * bleibt findbar, kopierbar und am Schmiedetisch nutzbar. {@link #istVerzierungsvorlage}
 * trifft sie darum nicht.
 */
public final class Werkstattregel {

    /** Die Endung aller Verzierungsvorlagen (Armor Trims) - die Netherit-Vorlage endet anders. */
    static final String VORLAGE_ENDUNG = "_armor_trim_smithing_template";

    /** Das Reparaturrezept von Werkbank und Crafter - zwei gleiche Stuecke werden eins. */
    public static final String REPARATURREZEPT = "minecraft:repair_item";

    private Werkstattregel() {
    }

    /** Die Wege, je einer mit seinem Namen in {@code werkstatt.sperren}. */
    public enum Weg {
        /** Amboss: Material oder ein zweites gleiches Stueck bessert aus. */
        AMBOSS_REPARATUR("amboss-reparatur"),
        /** Schleifstein: zwei Stuecke mit Haltbarkeit werden eins. */
        SCHLEIFSTEIN("schleifstein"),
        /** Werkbank: das Reparaturrezept. */
        WERKBANK_REPARATUR("werkbank-reparatur"),
        /** Crafter: dasselbe Rezept mit Redstone. */
        CRAFTER_REPARATUR("crafter-reparatur"),
        /** Mending bessert mit Erfahrungskugeln aus. */
        MENDING_WIRKUNG("mending-wirkung"),
        /** Amboss: ein Mending-Buch auf ein Stueck ohne Mending. */
        MENDING_AMBOSS("mending-amboss"),
        /** Mending in Truhen, Faessern und Lorenkisten der Strukturen. */
        MENDING_BEUTE("mending-beute"),
        /** Mending als Schatz beim Angeln. */
        MENDING_ANGELN("mending-angeln"),
        /** Mending aus Tresoren der Pruefkammern. */
        MENDING_TRESOR("mending-tresor"),
        /** Mending von Dorfbewohnern und fahrenden Haendlern. */
        MENDING_HANDEL("mending-handel"),
        /** Mending vom Verzauberungstisch - ab Werk nie angeboten, der Riegel haelt Datapacks. */
        MENDING_VERZAUBERUNGSTISCH("mending-verzauberungstisch"),
        /** Verzierungsvorlagen in Truhen, Faessern und Lorenkisten der Strukturen. */
        VORLAGEN_BEUTE("vorlagen-beute"),
        /** Verzierungsvorlagen aus Tresoren der Pruefkammern. */
        VORLAGEN_TRESOR("vorlagen-tresor"),
        /** Verzierungsvorlagen, die ein Wesen fallen laesst (Grosser Waechter). */
        VORLAGEN_MOBS("vorlagen-mobs"),
        /** Verzierungsvorlagen aus verdaechtigem Sand und Kies. */
        VORLAGEN_ARCHAEOLOGIE("vorlagen-archaeologie"),
        /** Vervielfaeltigen einer Vorlage an der Werkbank. */
        VORLAGEN_WERKBANK("vorlagen-werkbank"),
        /** Vervielfaeltigen einer Vorlage im Crafter. */
        VORLAGEN_CRAFTER("vorlagen-crafter"),
        /** Verzieren am Schmiedetisch - die Netherit-Aufwertung bleibt. */
        SCHMIEDETISCH_VERZIERUNG("schmiedetisch-verzierung"),
        /** Guerteltier-Hornschild bessert den Panzer am Wolf aus. */
        WOLFSPANZER_SCHUPPE("wolfspanzer-schuppe"),
        /** Amboss: ein graviertes Stueck bekommt einen anderen Namen. */
        GRAVUR_UMBENENNEN("gravur-umbenennen");

        private final String name;

        Weg(String name) {
            this.name = name;
        }

        /** Der Name in {@code werkstatt.sperren}. */
        public String datei() {
            return name;
        }

        /** Der Weg zu einem Namen der Datei, oder {@code null}. Gross und klein ist gleich. */
        public static Weg zuName(String name) {
            if (name == null) {
                return null;
            }
            String klein = name.trim().toLowerCase(Locale.ROOT);
            for (Weg weg : values()) {
                if (weg.name.equals(klein)) {
                    return weg;
                }
            }
            return null;
        }
    }

    /**
     * Was die Regel ueber einen Gegenstand wissen muss.
     *
     * @param art     der Gegenstandsname ohne Namensraum ({@code diamond_pickaxe}), leer fuer
     *                Luft
     * @param haltbar ob er Haltbarkeit hat
     * @param schaden wie viel davon verbraucht ist
     * @param mending ob er Mending traegt - auch als gespeicherte Verzauberung eines Buches
     */
    public record Stueck(String art, boolean haltbar, int schaden, boolean mending) {

        /** Kein Gegenstand. */
        public static final Stueck LEER = new Stueck("", false, 0, false);

        public Stueck {
            art = art == null ? "" : art;
        }
    }

    /**
     * Was gilt.
     *
     * @param an            der Hauptschalter {@code werkstatt.an}
     * @param gesperrt      die Wege aus {@code werkstatt.sperren}
     * @param mendingErsatz die Verzauberung, die ein Buch statt Mending bekommt, leer = das
     *                      Buch faellt weg
     */
    public record Werte(boolean an, Set<Weg> gesperrt, String mendingErsatz) {

        public Werte {
            gesperrt = gesperrt.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(gesperrt));
            mendingErsatz = mendingErsatz == null ? ""
                    : mendingErsatz.trim().toLowerCase(Locale.ROOT);
        }

        /** Ob dieser Weg JETZT gesperrt ist - Hauptschalter und Liste in einer Frage. */
        public boolean sperrt(Weg weg) {
            return an && gesperrt.contains(weg);
        }

        /**
         * Aus den Namen der Datei - ein unbekannter Name kommt in {@code klagen} und wirkt
         * nicht.
         */
        public static Werte aus(boolean an, List<String> namen, String mendingErsatz,
                                List<String> klagen) {
            Set<Weg> wege = EnumSet.noneOf(Weg.class);
            for (String name : namen) {
                if (name == null || name.isBlank()) {
                    continue;
                }
                Weg weg = Weg.zuName(name);
                if (weg == null) {
                    klagen.add("werkstatt.sperren: '" + name + "' ist kein Weg - bekannt sind "
                            + namen());
                } else {
                    wege.add(weg);
                }
            }
            return new Werte(an, wege, mendingErsatz);
        }

        /** Die Zeile fuer den Startbericht - was WIRKLICH gilt. */
        public String bericht() {
            if (!an) {
                return "Werkstatt: AUS (werkstatt.an: false) - keine Sperre wirkt, Reparatur"
                        + " und Verzierung gehen wie in Minecraft. Eingetragen: "
                        + gesperrt.size() + " von " + Weg.values().length + " Wegen.";
            }
            List<String> aktiv = new ArrayList<>();
            List<String> offen = new ArrayList<>();
            for (Weg weg : Weg.values()) {
                (gesperrt.contains(weg) ? aktiv : offen).add(weg.datei());
            }
            return "Werkstatt-Sperren aktiv: " + (aktiv.isEmpty() ? "keine" : String.join(", ",
                    aktiv)) + ". Offen: " + (offen.isEmpty() ? "keiner" : String.join(", ",
                    offen)) + ". Mending-Ersatz im Buch: "
                    + (mendingErsatz.isEmpty() ? "keiner (Buch faellt weg)" : mendingErsatz)
                    + ".";
        }
    }

    /** Alle Namen, in Reihenfolge. */
    public static String namen() {
        List<String> alle = new ArrayList<>();
        for (Weg weg : Weg.values()) {
            alle.add(weg.datei());
        }
        return String.join(", ", alle);
    }

    /**
     * Ob ein Amboss-Ergebnis ein Stueck AUSBESSERT - weniger Schaden als der erste Eingang,
     * ODER ein beschaedigtes Stueck im zweiten Platz geht in einem haltbaren Ergebnis auf.
     *
     * <p>Der zweite Fall ist der Uebertrag: ein frisches Stueck vorn, das kaputte verzauberte
     * hinten - Vanilla legt beide Restwerte zusammen, und das Ergebnis traegt die
     * Verzauberungen ohne Schaden. Nach dem ersten Eingang allein waere das keine Reparatur
     * (0 ist nicht kleiner als 0). Frisch plus frisch bleibt erlaubt: Da verschwindet kein
     * Schaden.
     *
     * <p>Buch auf Werkzeug und Umbenennen lassen den Schaden stehen und bleiben erlaubt.
     */
    public static boolean istReparatur(Stueck eingang, Stueck zweiter, Stueck ergebnis) {
        if (!ergebnis.haltbar()) {
            return false;
        }
        return (eingang.haltbar() && ergebnis.schaden() < eingang.schaden())
                || (zweiter.haltbar() && zweiter.schaden() > 0);
    }

    /** Der Gegenstand, mit dem Vanilla einen Wolfspanzer am Wolf ausbessert. */
    public static final String HORNSCHILD = "armadillo_scute";

    /**
     * Ob ein Rechtsklick auf einen Wolf dessen Panzer ausbessert - Hornschild in der
     * benutzten Hand, ein beschaedigter Koerperpanzer. Fuettern, Zaehmen und Panzer-Anlegen
     * bleiben unberuehrt.
     *
     * @param wolf   ob das Ziel ein Wolf ist
     * @param inHand der Gegenstandsname in der benutzten Hand
     * @param panzer was der Wolf am Koerper traegt
     */
    public static boolean istSchuppenReparatur(boolean wolf, String inHand, Stueck panzer) {
        return wolf && HORNSCHILD.equals(inHand) && panzer.haltbar() && panzer.schaden() > 0;
    }

    /**
     * Ob der Amboss ein graviertes Stueck umbenennt - ein Ergebnis liegt vor, und sein Name
     * ist ein anderer als der des ersten Eingangs. Ein Buch auf ein graviertes Stueck laesst
     * den Namen stehen und bleibt erlaubt.
     *
     * @param graviert ob der erste Eingang die Gravurmarke traegt
     * @param ergebnis ob es ueberhaupt ein Ergebnis gibt
     */
    public static boolean istGravurUmbenennung(boolean graviert, boolean ergebnis,
                                               String nameVorher, String nameNachher) {
        return graviert && ergebnis && !java.util.Objects.equals(nameVorher, nameNachher);
    }

    /** Ob ein Ergebnis Mending NEU bringt - ein Stueck, das es schon traegt, bekommt nichts. */
    public static boolean bringtMending(Stueck eingang, Stueck ergebnis) {
        return ergebnis.mending() && !eingang.mending();
    }

    /**
     * Ob der Schleifstein zwei Stuecke zu einem macht - BEIDE Plaetze mit Haltbarkeit.
     *
     * <p>Eine Schadensregel liesse "heil + beschaedigt" durch: Das Ergebnis hat dann so wenig
     * Schaden wie das heile Stueck. Ein Stueck allein (Entzaubern) bleibt erlaubt.
     */
    public static boolean istSchleifsteinReparatur(Stueck oben, Stueck unten) {
        return oben.haltbar() && unten.haltbar();
    }

    /** Ob ein Gegenstandsname eine Verzierungsvorlage ist - NICHT die Netherit-Aufwertung. */
    public static boolean istVerzierungsvorlage(String art) {
        return art != null && art.toLowerCase(Locale.ROOT).endsWith(VORLAGE_ENDUNG);
    }

    /** Ob ein Rezeptschluessel das Reparaturrezept ist. */
    public static boolean istReparaturrezept(String schluessel) {
        return REPARATURREZEPT.equals(schluessel);
    }
}
