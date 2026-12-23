package de.freimarken.paper;

import de.freimarken.kern.Quader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Material;

/**
 * Der Bauplatz eines Ankunftshauses [R61a]: Wo steht es, was liegt schon dort, und was muss
 * vorher gefuellt oder freigeraeumt werden?
 *
 * <p>Alles ohne Server pruefbar - die Welt kommt als {@link Grund} herein. Die Bukkit-Seite
 * (Datei laden, setzen, merken) steht in {@link Ankunftsbau}.
 */
final class Ankunftsplatz {

    /** Die Welt, soweit der Bauplatz sie braucht. */
    interface Grund extends Weltgriff {

        /** Ob der Block Platz einnimmt - siehe {@link Ankunftspunkt.Weltgriff#fest}. */
        boolean fest(int x, int y, int z);

        /** Der Meeresspiegel dieser Welt. */
        int meeresspiegel();

        /** Ob ein Spieler diesen Block gesetzt hat - die Blockmarke. */
        boolean vonHand(int x, int y, int z);
    }

    /** Eine Stelle der Datei, vom Ursprung des Hauses aus. */
    record Zelle(int x, int y, int z) {
    }

    /** Eine Stelle der Welt. */
    record Stelle(int x, int y, int z) {
    }

    /**
     * Eine Welt, in der {@link #bereite} nur geuebt wird: Gesetztes steht in der Karte und
     * wird von dort wieder gelesen, die echte Welt bleibt unberuehrt.
     */
    private record Probelauf(Grund echt, Map<Stelle, Material> gesetzt) implements Grund {

        @Override
        public int unten() {
            return echt.unten();
        }

        /** Nur eine Obergrenze - was der Lauf selbst setzt, ist nie ein Baum. */
        @Override
        public int oben(int x, int z) {
            return echt.oben(x, z);
        }

        @Override
        public Material bei(int x, int y, int z) {
            Material neu = gesetzt.get(new Stelle(x, y, z));
            return neu != null ? neu : echt.bei(x, y, z);
        }

        @Override
        public void setze(int x, int y, int z, Material block) {
            gesetzt.put(new Stelle(x, y, z), block);
        }

        /** Gesetzt wird nur Luft oder volle Fuellung. */
        @Override
        public boolean fest(int x, int y, int z) {
            Material neu = gesetzt.get(new Stelle(x, y, z));
            return neu != null ? !istLuft(neu) : echt.fest(x, y, z);
        }

        @Override
        public int meeresspiegel() {
            return echt.meeresspiegel();
        }

        @Override
        public boolean vonHand(int x, int y, int z) {
            return echt.vonHand(x, y, z);
        }
    }

    /** So tief wird unter dem Haus hoechstens gefuellt. */
    static final int FUELLTIEFE = 12;

    /** So lang ist der Aufgang hinter dem Vorplatz hoechstens. */
    static final int RAMPE = 8;

    /** Ab diesem Anteil (Prozent) der Bloecke gilt das Haus als vorhanden. */
    static final int STEHT_AB = 60;

    /** Zwischen diesen Hoehen wird im Nether gesucht - ueber dem Lavasee, unter der Decke. */
    static final int NETHER_VON = 40;
    static final int NETHER_BIS = 100;

    /** So viele der 225 Spalten muessen im Nether tragen. */
    static final int NETHER_MINDESTENS = 150;

    /** So weit muss man im Nether vom Vorplatz aus gehen koennen, ohne zu graben. */
    static final int NETHER_WEG = 16;

    /** So weit um den Erscheinungspunkt wird im Nether gesucht, und in diesen Schritten. */
    static final int NETHER_UMKREIS = 96;
    static final int NETHER_SCHRITT = 16;

    /**
     * Der Abstand des Ankunftspunkts vom Ausgangsbrunnen. Die Saeulen stehen auf Radius 42
     * und sind hoechstens sechs Bloecke dick, die Rueckreiseportale auf Radius 96; ein Haus
     * samt Vorplatz um 74 liegt dazwischen.
     */
    static final int ENDE_ABSTAND = 74;

    /** Die Richtungen, in dieser Reihenfolge versucht: zuerst Sueden (0/74). */
    private static final int[][] ENDE_RICHTUNGEN = {
            {0, 1}, {0, -1}, {1, 0}, {-1, 0}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};

    /** Unterhalb davon ist im Ende Leere und kein Boden. */
    private static final int ENDE_TIEFSTE = 30;

    /** Bloecke der Saeulen, Portale und Kaefige - wo einer davon steht, wird nie gebaut. */
    private static final Set<Material> ENDE_TABU = Set.of(Material.OBSIDIAN,
            Material.BEDROCK, Material.END_PORTAL, Material.END_GATEWAY,
            Material.END_PORTAL_FRAME, Material.IRON_BARS, Material.DRAGON_EGG);

    /**
     * Bloecke mit Inhalt oder Bedeutung fuer einen Spieler, am Namen erkannt. Bewusst breit:
     * Ein Fehlalarm kostet eine Zeile im Protokoll, ein Uebersehen kostet einem Spieler
     * seine Sachen.
     */
    private static final List<String> WERTVOLL = List.of("CHEST", "BARREL", "SHULKER_BOX",
            "FURNACE", "SMOKER", "HOPPER", "DISPENSER", "DROPPER", "CRAFTER",
            "BREWING_STAND", "_BED", "_SIGN", "_BANNER", "_DOOR", "BEACON", "LODESTONE",
            "RESPAWN_ANCHOR", "ENCHANTING_TABLE", "ANVIL", "JUKEBOX", "LECTERN",
            "DECORATED_POT", "BOOKSHELF", "_SHELF", "SPAWNER", "CONDUIT", "BEEHIVE",
            "_HEAD", "_SKULL", "NETHER_PORTAL", "CRAFTING_TABLE");

    private Ankunftsplatz() {
    }

    // === Fragen an einen Block ==============================================

    /** Baum, Pilz und Bambus - fest, aber kein Boden. */
    static boolean istBewuchs(Material art) {
        String name = art.name();
        return istBaum(art) || name.endsWith("MUSHROOM_BLOCK") || name.endsWith("_STEM")
                || art == Material.BAMBOO || art == Material.CACTUS
                || art == Material.ICE;
    }

    /** Stamm und Laub. */
    static boolean istBaum(Material art) {
        String name = art.name();
        return name.endsWith("_LOG") || name.endsWith("_LEAVES") || name.endsWith("_WOOD")
                || art == Material.VINE || art == Material.BEE_NEST;
    }

    static boolean istFluessig(Material art) {
        return art == Material.WATER || art == Material.LAVA
                || art == Material.BUBBLE_COLUMN || art == Material.KELP
                || art == Material.KELP_PLANT || art == Material.SEAGRASS
                || art == Material.TALL_SEAGRASS;
    }

    /** Sand, Kies und Betonpulver: ueber einem Hohlraum fallen sie beim ersten Anstoss. */
    private static boolean faellt(Material art) {
        return art == Material.SAND || art == Material.RED_SAND || art == Material.GRAVEL
                || art.name().endsWith("_CONCRETE_POWDER");
    }

    static boolean istWertvoll(Material art) {
        String name = art.name();
        for (String merkmal : WERTVOLL) {
            if (name.contains(merkmal)) {
                return true;
            }
        }
        return false;
    }

    private static boolean istLuft(Material art) {
        return art == Material.AIR || art == Material.CAVE_AIR || art == Material.VOID_AIR;
    }

    /** Ob man auf diesem Block ein Haus gruenden kann. */
    private static boolean traegt(Grund grund, int x, int y, int z) {
        return grund.fest(x, y, z) && !istBewuchs(grund.bei(x, y, z));
    }

    // === Die Hoehe ==========================================================

    /** Der oberste tragende Block dieser Spalte - Wasser, Laub und Staemme uebergangen. */
    static int bodenhoehe(Grund grund, int x, int z) {
        int y = grund.oben(x, z);
        while (y > grund.unten() && !traegt(grund, x, y, z)) {
            y--;
        }
        return y;
    }

    /**
     * Die Lage des Fussbodens in gewachsenem Gelaende: der Median unter Haus und Vorplatz,
     * nie unter dem Meeresspiegel.
     *
     * <p>Der Median und nicht das Mittel: Eine einzelne Schlucht oder Klippe unter einer
     * Ecke zoege sonst das ganze Haus mit.
     */
    static int hoeheImGelaende(Grund grund, Ankunftsort ort) {
        Quader flaeche = ort.grundflaeche();
        List<Integer> hoehen = new ArrayList<>();
        for (int x = flaeche.vonX(); x <= flaeche.bisX(); x++) {
            for (int z = flaeche.vonZ(); z <= flaeche.bisZ(); z++) {
                hoehen.add(bodenhoehe(grund, x, z));
            }
        }
        return Math.max(median(hoehen), grund.meeresspiegel());
    }

    private static int median(List<Integer> werte) {
        int[] sortiert = werte.stream().mapToInt(Integer::intValue).sorted().toArray();
        return sortiert[sortiert.length / 2];
    }

    /**
     * Der Platz im Nether: der naechste um den Erscheinungspunkt, von dem aus man zu Fuss
     * ins Freie kommt. Leer, wenn es im Umkreis keinen gibt.
     *
     * <p>Gesucht und nicht gesetzt, weil der Erscheinungspunkt oft mitten im Fels liegt: Dort
     * traegt der Grund am besten, und wer ankommt, steht in einer Hoehle ohne Ausgang. In
     * Ringen, damit nur so viele Chunks geladen werden wie noetig.
     */
    static Optional<Ankunftsort> platzImNether(Grund grund, int spawnX, int spawnZ) {
        for (int ring = 0; ring <= NETHER_UMKREIS; ring += NETHER_SCHRITT) {
            Netherplatz bester = null;
            for (int dx = -ring; dx <= ring; dx += NETHER_SCHRITT) {
                for (int dz = -ring; dz <= ring; dz += NETHER_SCHRITT) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    Netherplatz hier = netherplatz(grund,
                            Ankunftsort.umAnkunft(spawnX + dx, 0, spawnZ + dz));
                    if (hier != null && (bester == null || hier.punkte() > bester.punkte())
                            && unberuehrt(grund, hier.ort())) {
                        bester = hier;
                    }
                }
            }
            if (bester != null) {
                return Optional.of(bester.ort());
            }
        }
        return Optional.empty();
    }

    private record Netherplatz(Ankunftsort ort, long punkte) {
    }

    /**
     * Die beste Hoehe an dieser Stelle, zwischen {@link #NETHER_VON} und {@link #NETHER_BIS}:
     * Der Grund traegt, im Haus steht keine Lava, und vor der Tuer ist ein Weg.
     *
     * @return {@code null}, wenn hier keine Hoehe taugt
     */
    private static Netherplatz netherplatz(Grund grund, Ankunftsort ort) {
        int unten = NETHER_VON - 6;
        int hoch = NETHER_BIS + Ankunftsort.HOEHE + 2 - unten;
        int breit = Ankunftsort.KANTE + 2;
        int tief = Ankunftsort.KANTE + Ankunftsort.VORPLATZ_TIEFE + 1;
        // Einmal gelesen und dann gerechnet: Jede Hoehe fragt fast dieselben Bloecke.
        boolean[][][] fest = new boolean[breit][tief][hoch];
        boolean[][][] lava = new boolean[breit][tief][hoch];
        for (int dx = 0; dx < breit; dx++) {
            for (int dz = 0; dz < tief; dz++) {
                for (int dy = 0; dy < hoch; dy++) {
                    int x = ort.x() - 1 + dx;
                    int z = ort.z() - 1 + dz;
                    lava[dx][dz][dy] = grund.bei(x, unten + dy, z) == Material.LAVA;
                    fest[dx][dz][dy] = grund.fest(x, unten + dy, z);
                }
            }
        }
        Netherplatz bester = null;
        for (int hoehe = NETHER_VON; hoehe <= NETHER_BIS; hoehe++) {
            int dy = hoehe - unten;
            int tragend = 0;
            int fels = 0;
            int glut = 0;
            for (int dx = 0; dx < breit; dx++) {
                for (int dz = 0; dz < tief; dz++) {
                    for (int h = dy; h <= dy + Ankunftsort.HOEHE; h++) {
                        glut += lava[dx][dz][h] ? 1 : 0;
                        fels += fest[dx][dz][h] ? 1 : 0;
                    }
                    if (dx >= 1 && dx <= Ankunftsort.KANTE && dz >= 1
                            && dz <= Ankunftsort.KANTE && traegtDarunter(fest[dx][dz], dy)) {
                        tragend++;
                    }
                }
            }
            long punkte = 2L * tragend - fels / 10;
            if (tragend >= NETHER_MINDESTENS && glut == 0
                    && (bester == null || punkte > bester.punkte())
                    && wegInsFreie(grund, ort.aufHoehe(hoehe))) {
                bester = new Netherplatz(ort.aufHoehe(hoehe), punkte);
            }
        }
        return bester;
    }

    /**
     * Ob man vom Vorplatz aus {@link #NETHER_WEG} Bloecke weit geradeaus gehen kann, ohne zu
     * graben: je Block hoechstens eine Stufe hinauf oder drei hinab, nie in Lava.
     */
    static boolean wegInsFreie(Grund grund, Ankunftsort ort) {
        int x = ort.ankunftX();
        int hoehe = ort.y();
        for (int i = 1; i <= NETHER_WEG; i++) {
            int z = ort.vorplatz().bisZ() + i;
            int neu = hoehe + 1;
            while (neu >= hoehe - 3 && !grund.fest(x, neu, z)) {
                neu--;
            }
            if (neu < hoehe - 3) {
                return false;
            }
            for (int y = neu + 1; y <= Math.max(hoehe, neu) + 2; y++) {
                if (grund.fest(x, y, z) || istFluessig(grund.bei(x, y, z))) {
                    return false;
                }
            }
            hoehe = neu;
        }
        return true;
    }

    /** Weder Festung noch Spielerbau noch Kiste an der Stelle, die das Haus einnimmt. */
    private static boolean unberuehrt(Grund grund, Ankunftsort ort) {
        Quader flaeche = ort.grundflaeche();
        for (int x = flaeche.vonX(); x <= flaeche.bisX(); x++) {
            for (int z = flaeche.vonZ(); z <= flaeche.bisZ(); z++) {
                for (int y = ort.y() - Ankunftsort.SOCKEL; y <= ort.y() + Ankunftsort.HOEHE;
                        y++) {
                    Material art = grund.bei(x, y, z);
                    if (art.name().contains("NETHER_BRICK")
                            || art.name().contains("POLISHED_BLACKSTONE")
                            || istWertvoll(art) || grund.vonHand(x, y, z)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Ob in den sechs Lagen unter dem Fussboden etwas Festes liegt. */
    private static boolean traegtDarunter(boolean[] spalte, int dy) {
        for (int h = dy - 1; h >= dy - 6; h--) {
            if (spalte[h]) {
                return true;
            }
        }
        return false;
    }

    /** Die Orte im Ende, in der Reihenfolge der Suche - die Hoehe ist noch offen. */
    static List<Ankunftsort> plaetzeImEnde() {
        List<Ankunftsort> plaetze = new ArrayList<>();
        for (int[] richtung : ENDE_RICHTUNGEN) {
            double laenge = Math.hypot(richtung[0], richtung[1]);
            plaetze.add(Ankunftsort.umAnkunft(
                    (int) Math.round(richtung[0] / laenge * ENDE_ABSTAND), 0,
                    (int) Math.round(richtung[1] / laenge * ENDE_ABSTAND)));
        }
        return List.copyOf(plaetze);
    }

    /**
     * Der Platz auf der Hauptinsel - der erste, der ganz traegt, sonst der beste. Leer, wenn
     * keiner wenigstens zu drei Vierteln traegt.
     *
     * <p>Wo ein Block einer Saeule oder eines Portals steht, wird nie gebaut.
     */
    static Optional<Ankunftsort> platzImEnde(Grund grund) {
        Ankunftsort bester = null;
        int wenigste = Integer.MAX_VALUE;
        int spalten = 0;
        for (Ankunftsort ort : plaetzeImEnde()) {
            Quader flaeche = ort.grundflaeche();
            List<Integer> hoehen = new ArrayList<>();
            int leer = 0;
            spalten = 0;
            for (int x = flaeche.vonX(); x <= flaeche.bisX(); x++) {
                for (int z = flaeche.vonZ(); z <= flaeche.bisZ(); z++) {
                    int hoehe = bodenhoehe(grund, x, z);
                    spalten++;
                    if (hoehe < ENDE_TIEFSTE) {
                        leer++;
                    } else {
                        hoehen.add(hoehe);
                    }
                }
            }
            if (leer >= wenigste || hoehen.isEmpty()) {
                continue;
            }
            Ankunftsort gemessen = ort.aufHoehe(median(hoehen));
            if (beruehrtTabu(grund, gemessen)) {
                continue;
            }
            bester = gemessen;
            wenigste = leer;
            if (leer == 0) {
                break;
            }
        }
        return bester == null || wenigste * 4 > spalten
                ? Optional.empty() : Optional.of(bester);
    }

    private static boolean beruehrtTabu(Grund grund, Ankunftsort ort) {
        Quader flaeche = ort.grundflaeche();
        for (int x = flaeche.vonX() - 1; x <= flaeche.bisX() + 1; x++) {
            for (int z = flaeche.vonZ() - 1; z <= flaeche.bisZ() + 1; z++) {
                for (int y = ort.y() - FUELLTIEFE; y <= ort.y() + Ankunftsort.HOEHE + 6; y++) {
                    if (ENDE_TABU.contains(grund.bei(x, y, z))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // === Steht es schon, und steht etwas Fremdes dort? ======================

    /**
     * Wie viele Bloecke der Datei in der Welt stehen, in Prozent - Luft zaehlt nicht mit.
     *
     * <p>ALLE Bloecke und nicht ein Merkblock: Ein einzelner fehlt nach einem Handgriff, und
     * dann setzte jeder Start das Haus neu.
     */
    static int vorhanden(Grund grund, Ankunftsort ort, Map<Zelle, Material> bauplan) {
        int soll = 0;
        int da = 0;
        for (Map.Entry<Zelle, Material> eintrag : bauplan.entrySet()) {
            if (istLuft(eintrag.getValue())) {
                continue;
            }
            Zelle zelle = eintrag.getKey();
            soll++;
            if (grund.bei(ort.x() + zelle.x(), ort.y() + zelle.y(), ort.z() + zelle.z())
                    == eintrag.getValue()) {
                da++;
            }
        }
        return soll == 0 ? 0 : (int) (100L * da / soll);
    }

    /**
     * Das Haus in der Saeule dieses Ankunftspunkts - auch ohne Merker.
     *
     * <p>Noetig, weil Welt und Merker nicht im selben Augenblick gespeichert werden: Nach
     * einem Absturz kann das Haus stehen und der Merker fehlen. Ohne diese Frage waere das
     * Dach der neue Boden, und das zweite Haus stuende auf dem ersten.
     */
    static Optional<Ankunftsort> stehendes(Grund grund, int ankunftX, int ankunftZ,
                                           Map<Zelle, Material> bauplan) {
        Material boden = bauplan.get(new Zelle(Ankunftsort.ANKUNFT_X, 0,
                Ankunftsort.ANKUNFT_Z));
        for (int y = grund.oben(ankunftX, ankunftZ); y > grund.unten(); y--) {
            if (grund.bei(ankunftX, y, ankunftZ) != boden) {
                continue;
            }
            Ankunftsort ort = Ankunftsort.umAnkunft(ankunftX, y + Ankunftsort.ANKUNFT_Y,
                    ankunftZ);
            if (vorhanden(grund, ort, bauplan) >= STEHT_AB) {
                return Optional.of(ort);
            }
        }
        return Optional.empty();
    }

    /**
     * Jede Stelle, die den Bau etwas angeht: Haus und Weg davor, alles spaeter Geschuetzte -
     * dort kaeme niemand mehr an seine Kiste - und jeder Block, den {@link #bereite} aendert.
     *
     * <p>Das Letzte wird geuebt und nicht als Kasten geschaetzt: Der Aufgang steigt bis zu
     * {@link #RAMPE} Bloecke hinab, die Fuellung bis zu {@link #FUELLTIEFE}, aber beide nur
     * dort, wo Luft ist. Ein Kasten in dieser Tiefe hielte wegen jedes Stollens den Bau auf.
     * Unter einer Fuellung zaehlt auch der Block, auf dem sie endet - sie begruebe ihn sonst.
     */
    static Set<Stelle> suchraum(Grund grund, Ankunftsort ort, Ankunftshaus haus,
                                Ankunftshaus.Lage lage) {
        Set<Stelle> stellen = new LinkedHashSet<>();
        Quader flaeche = ort.grundflaeche();
        sammle(stellen, new Quader(flaeche.vonX(), ort.y() - 1, flaeche.vonZ(),
                flaeche.bisX(), ort.y() + Ankunftsort.HOEHE, flaeche.bisZ() + RAMPE));
        sammle(stellen, ort.schutzHaus());
        sammle(stellen, ort.schutzVorplatz());
        Map<Stelle, Material> aenderungen = new HashMap<>();
        bereite(new Probelauf(grund, aenderungen), ort, haus, lage);
        aenderungen.forEach((stelle, neu) -> {
            stellen.add(stelle);
            if (!istLuft(neu)) {
                stellen.add(new Stelle(stelle.x(), stelle.y() - 1, stelle.z()));
            }
        });
        return stellen;
    }

    private static void sammle(Set<Stelle> stellen, Quader raum) {
        for (int x = raum.vonX(); x <= raum.bisX(); x++) {
            for (int z = raum.vonZ(); z <= raum.bisZ(); z++) {
                for (int y = raum.vonY(); y <= raum.bisY(); y++) {
                    stellen.add(new Stelle(x, y, z));
                }
            }
        }
    }

    /**
     * Was hier schon steht und jemandem gehoeren kann - leer heisst: es darf gebaut werden.
     *
     * <p>Gefragt wird im ganzen {@link #suchraum}. Bloecke des Hauses selbst
     * zaehlen nicht (Faesser und Pulte gehoeren zum Bau), sonst liesse sich ein beschaedigtes
     * Haus nie wieder setzen. Zwei Merkmale: ein Block mit Inhalt oder Bedeutung, und die
     * Marke jedes von Hand gesetzten Blocks - eine Huette ohne Kiste ist auch ein Bau.
     */
    static List<String> fremdes(Grund grund, Ankunftsort ort, Set<Stelle> suchraum,
                                Map<Zelle, Material> bauplan) {
        List<String> gefunden = new ArrayList<>();
        for (Stelle stelle : suchraum) {
            int x = stelle.x();
            int y = stelle.y();
            int z = stelle.z();
            Material art = grund.bei(x, y, z);
            if (istLuft(art) || istFluessig(art) || art == bauplan.get(
                    new Zelle(x - ort.x(), y - ort.y(), z - ort.z()))) {
                continue;
            }
            if (istWertvoll(art) || grund.vonHand(x, y, z)) {
                gefunden.add(art.name().toLowerCase(java.util.Locale.ROOT) + " bei "
                        + x + "/" + y + "/" + z);
            }
        }
        return gefunden;
    }

    // === Vorbereiten ========================================================

    /**
     * Macht den Platz bereit: raeumt das Haus frei, fuellt darunter auf, legt den Vorplatz
     * und einen Aufgang an und haelt Fluessigkeit draussen.
     *
     * @return wie viele Bloecke geaendert wurden
     */
    static int bereite(Grund grund, Ankunftsort ort, Ankunftshaus haus,
                       Ankunftshaus.Lage lage) {
        int[] zahl = new int[1];
        Quader q = ort.haus();
        // Auch die Luft der Datei ersetzt alles - aber erst HIER verschwindet Wasser. Beim
        // Setzen in Wasser wuerden Zaeune und Stufen sonst geflutet.
        for (int x = q.vonX(); x <= q.bisX(); x++) {
            for (int z = q.vonZ(); z <= q.bisZ(); z++) {
                for (int y = q.vonY(); y <= q.bisY(); y++) {
                    leere(grund, x, y, z, zahl);
                }
            }
        }
        if (lage == Ankunftshaus.Lage.WOLKE) {
            // Eine Wolke schwebt. Darunter und davor ist Leere, und so soll es sein.
            return zahl[0];
        }
        for (int x = q.vonX() - 1; x <= q.bisX() + 1; x++) {
            for (int z = q.vonZ() - 1; z <= q.bisZ() + 1; z++) {
                boolean unterDemHaus = x >= q.vonX() && x <= q.bisX() && z >= q.vonZ()
                        && z <= q.bisZ();
                if (unterDemHaus) {
                    fuelle(grund, x, ort.y() - 1, z, haus.fuellung(), haus.fuellung(), zahl);
                } else {
                    fuelle(grund, x, ort.y(), z, haus.deckschicht(), haus.fuellung(), zahl);
                }
            }
        }
        Quader v = ort.vorplatz();
        for (int x = v.vonX(); x <= v.bisX(); x++) {
            for (int z = v.vonZ(); z <= v.bisZ(); z++) {
                trittfest(grund, x, ort.y(), z, haus, zahl);
                for (int y = v.vonY() + 1; y <= v.bisY(); y++) {
                    leere(grund, x, y, z, zahl);
                }
            }
        }
        if (lage == Ankunftshaus.Lage.GELAENDE || lage == Ankunftshaus.Lage.NETHER) {
            aufgang(grund, ort, haus, zahl);
        }
        dichte(grund, new Quader(q.vonX(), q.vonY(), q.vonZ(), q.bisX(), q.bisY(),
                q.bisZ()), haus.fuellung(), zahl);
        dichte(grund, v, haus.fuellung(), zahl);
        faelle(grund, ort, zahl);
        return zahl[0];
    }

    private static void leere(Grund grund, int x, int y, int z, int[] zahl) {
        if (!istLuft(grund.bei(x, y, z))) {
            grund.setze(x, y, z, Material.AIR);
            zahl[0]++;
        }
    }

    /** Fuellt von {@code oben} abwaerts bis auf festen Grund, hoechstens {@link #FUELLTIEFE}. */
    private static void fuelle(Grund grund, int x, int oben, int z, Material deckschicht,
                               Material fuellung, int[] zahl) {
        for (int y = oben; y > oben - FUELLTIEFE && y > grund.unten(); y--) {
            if (traegt(grund, x, y, z)) {
                return;
            }
            grund.setze(x, y, z, y == oben ? deckschicht : fuellung);
            zahl[0]++;
        }
    }

    /** Ein Boden zum Gehen - Loch gefuellt, Magma und Aehnliches ersetzt. */
    private static void trittfest(Grund grund, int x, int y, int z, Ankunftshaus haus,
                                  int[] zahl) {
        if (traegt(grund, x, y, z) && Ankunftspunkt.schaedlich(grund.bei(x, y, z))) {
            grund.setze(x, y, z, haus.deckschicht());
            zahl[0]++;
        }
        fuelle(grund, x, y, z, haus.deckschicht(), haus.fuellung(), zahl);
    }

    /**
     * Der Weg vom Vorplatz ins Gelaende: {@link #RAMPE} Bloecke weit, fuenf breit, und je
     * Block hoechstens eine Stufe hinauf oder hinab. Auf ebenem Boden aendert er nichts.
     *
     * <p>Ohne ihn endete der Vorplatz an einem Hang vor einer Wand - und im Hochwald oder
     * Nether haette der erste Ankommende noch keine Hacke.
     */
    private static void aufgang(Grund grund, Ankunftsort ort, Ankunftshaus haus,
                                int[] zahl) {
        int mitte = ort.x() + Ankunftsort.ANKUNFT_X;
        int hoehe = ort.y();
        for (int i = 1; i <= RAMPE; i++) {
            int z = ort.vorplatz().bisZ() + i;
            // Ein Stamm im Weg ist keine Stufe, er wird nur weggeraeumt.
            if (traegt(grund, mitte, hoehe + 1, z)) {
                hoehe++;
            } else if (!traegt(grund, mitte, hoehe, z)) {
                if (istFluessig(grund.bei(mitte, hoehe, z))
                        || istFluessig(grund.bei(mitte, hoehe - 1, z))) {
                    // Am Ufer ist Schluss - eine Treppe in den See hinab waere eine Grube.
                    return;
                }
                hoehe--;
            }
            for (int x = mitte - 2; x <= mitte + 2; x++) {
                if (!traegt(grund, x, hoehe, z)
                        || Ankunftspunkt.schaedlich(grund.bei(x, hoehe, z))) {
                    grund.setze(x, hoehe, z, haus.deckschicht());
                    zahl[0]++;
                }
                for (int y = hoehe + 1; y <= hoehe + 3; y++) {
                    leere(grund, x, y, z, zahl);
                }
            }
            dichte(grund, new Quader(mitte - 2, hoehe, z, mitte + 2, hoehe + 3, z),
                    haus.fuellung(), zahl);
        }
    }

    /**
     * Haelt Wasser und Lava aus diesem Raum: Was in der Huelle ringsum und darueber
     * fluessig ist, wird fest - und loser Kies direkt darueber auch.
     */
    private static void dichte(Grund grund, Quader raum, Material fuellung, int[] zahl) {
        for (int x = raum.vonX() - 1; x <= raum.bisX() + 1; x++) {
            for (int z = raum.vonZ() - 1; z <= raum.bisZ() + 1; z++) {
                for (int y = raum.vonY(); y <= raum.bisY() + 1; y++) {
                    if (raum.enthaelt(x, y, z)) {
                        continue;
                    }
                    Material art = grund.bei(x, y, z);
                    if (istFluessig(art) || (y > raum.bisY() && faellt(art))) {
                        grund.setze(x, y, z, fuellung);
                        zahl[0]++;
                    }
                }
            }
        }
    }

    /** Raeumt Staemme und Laub ueber Haus und Vorplatz weg - sonst schwebte der halbe Baum. */
    private static void faelle(Grund grund, Ankunftsort ort, int[] zahl) {
        for (Quader raum : Arrays.asList(ort.haus(), ort.vorplatz())) {
            for (int x = raum.vonX() - 1; x <= raum.bisX() + 1; x++) {
                for (int z = raum.vonZ() - 1; z <= raum.bisZ() + 1; z++) {
                    int oben = grund.oben(x, z);
                    for (int y = ort.y() + 1; y <= oben; y++) {
                        if (istBaum(grund.bei(x, y, z)) && !grund.vonHand(x, y, z)) {
                            leere(grund, x, y, z, zahl);
                        }
                    }
                }
            }
        }
    }
}
