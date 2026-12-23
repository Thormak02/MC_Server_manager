package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Inselplan;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rasterplan;
import de.freimarken.kern.Stadtfeldplan;
import de.freimarken.kern.Wolkenplan;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Die Ankunftshaeuser [R61a]: Dateien, Platzwahl, Vorbereitung und die Entscheidung. */
class AnkunftshausTest {

    private static final Ankunftsbau.Umgebung FREI = umgebung(true, false);

    private static Ankunftsbau.Umgebung umgebung(boolean imBereich, boolean vergeben) {
        return new Ankunftsbau.Umgebung() {
            @Override
            public boolean imBereich(int x, int z) {
                return imBereich;
            }

            @Override
            public boolean vergeben(int x, int z) {
                return vergeben;
            }
        };
    }

    /** Stein bis zu dieser Hoehe, darueber Luft. */
    private static Ankunftswelt flach(int boden) {
        return new Ankunftswelt((x, y, z) -> y <= boden ? Material.STONE : Material.AIR);
    }

    private static Map<Ankunftsplatz.Zelle, Material> plan(Ankunftshaus haus) {
        return Ankunftswelt.datei(haus).bauplan();
    }

    // === Die Dateien ========================================================

    @ParameterizedTest
    @EnumSource(Ankunftshaus.class)
    @DisplayName("Jede Datei ist lesbar, 15x14x15 und kennt nur Bloecke dieser Fassung")
    void dateiLesbar(Ankunftshaus haus) {
        var datei = Ankunftswelt.datei(haus);

        assertEquals(List.of(Ankunftsort.KANTE, Ankunftsort.HOEHE, Ankunftsort.KANTE),
                datei.masse());
        assertEquals(Set.of(), datei.unbekannt());
        assertEquals(15 * 14 * 15, datei.bauplan().size(), "die Luft ist mitgespeichert");
        assertEquals(0, datei.wesen());
    }

    @ParameterizedTest
    @EnumSource(Ankunftshaus.class)
    @DisplayName("Innen: angekommen wird auf dem Teppich, die Figur hat Platz, die Tuer ist frei")
    void innenBegehbar(Ankunftshaus haus) {
        var bauplan = plan(haus);
        var welt = new Ankunftswelt((x, y, z) -> Material.AIR);
        var ort = new Ankunftsort(0, 0, 0);
        welt.stelle(ort, bauplan);

        assertTrue(Ankunftspunkt.istTeppich(welt.bei(7, 1, 9)), "ein Teppich in Fusshoehe");
        var stand = Ankunftspunkt.ankunft(welt.standprobe(Ankunftspunkt.OHNE_DECKE),
                ort.ankunftX(), ort.ankunftY(), ort.ankunftZ(), true).orElseThrow();
        assertEquals(new Ankunftspunkt.Stand(7, 1, 9), stand, "innen und nicht auf dem Dach");

        assertEquals(Material.AIR, welt.bei(ort.figurX(), ort.figurY(), ort.figurZ()));
        assertEquals(Material.AIR, welt.bei(ort.figurX(), ort.figurY() + 1, ort.figurZ()));
        assertTrue(welt.fest(ort.figurX(), ort.figurY() - 1, ort.figurZ()));
        for (int x = 6; x <= 8; x++) {
            for (int z = 12; z <= 14; z++) {
                assertTrue(Ankunftspunkt.taugt(welt.standprobe(Ankunftspunkt.OHNE_DECKE),
                        x, 1, z), "Tuergasse " + x + "/" + z + ": " + welt.bei(x, 1, z));
            }
        }
    }

    @Test
    @DisplayName("Die Suche allein landete auf dem Dach - darum zuerst der genaue Punkt")
    void dachGegenprobe() {
        var welt = new Ankunftswelt((x, y, z) -> Material.AIR);
        welt.stelle(new Ankunftsort(0, 0, 0), plan(Ankunftshaus.MARKSTADT));

        var gesucht = Ankunftspunkt.suche(welt.standprobe(Ankunftspunkt.OHNE_DECKE), 7, 9)
                .orElseThrow();
        assertTrue(gesucht.y() > 3, "die Suche springt aufs Dach: " + gesucht);
    }

    // === Standort ===========================================================

    @Test
    @DisplayName("Markstadt: Haus, Rand, Vorplatz und Schutz liegen ganz in Parzelle 0/0")
    void markstadtInParzelleNull() {
        for (Rasterplan plan : List.of(Rasterplan.vorgabe(), Rasterplan.alt())) {
            var ort = Ankunftsort.umAnkunft(plan.mitteX(0), Stadtboden.BODEN + 1,
                    plan.mitteZ(0));
            assertEquals(Stadtboden.BODEN, ort.y());
            for (Quader q : List.of(ort.haus(), ort.vorplatz(), ort.grundflaeche(),
                    ort.schutzHaus(), ort.schutzVorplatz())) {
                for (int x : new int[] {q.vonX(), q.bisX()}) {
                    for (int z : new int[] {q.vonZ(), q.bisZ()}) {
                        assertEquals(Rasterplan.Feld.PARZELLE, plan.feldBei(x, z),
                                q.alsText());
                        assertEquals(0, plan.parzelleX(x));
                        assertEquals(0, plan.parzelleZ(z));
                    }
                }
            }
        }
        var haus = Ankunftsort.umAnkunft(12, 63, 16).haus();
        assertEquals(new Quader(5, 62, 7, 19, 75, 21), haus);
    }

    @Test
    @DisplayName("Inseln, Wolken und Stadtfelder: das Haus liegt ganz im Ankunftsfeld")
    void imAnkunftsfeld() {
        var inseln = Inselplan.hafenwerder();
        var wolken = Wolkenplan.wolkenwerder();
        var staedte = Stadtfeldplan.freistaedte();
        Quader insel = Ankunftsort.umAnkunft(inseln.ankunftsMitte(), 0,
                inseln.ankunftsMitte()).grundflaeche();
        Quader wolke = Ankunftsort.umAnkunft(wolken.ankunftsMitte(), 0,
                wolken.ankunftsMitte()).grundflaeche();
        Quader stadt = Ankunftsort.umAnkunft(staedte.ankunftsMitte(), 0,
                staedte.ankunftsMitte()).grundflaeche();

        for (int ecke = 0; ecke < 4; ecke++) {
            assertTrue(inseln.istAnkunftsinsel(inseln.feldNummer(eckeX(insel, ecke)),
                    inseln.feldNummer(eckeZ(insel, ecke))));
            assertTrue(wolken.istAnkunftsfeld(wolken.feldNummer(eckeX(wolke, ecke)),
                    wolken.feldNummer(eckeZ(wolke, ecke))));
            assertTrue(staedte.istAnkunftsfeld(staedte.feldNummer(eckeX(stadt, ecke)),
                    staedte.feldNummer(eckeZ(stadt, ecke))));
        }
    }

    private static int eckeX(Quader q, int ecke) {
        return (ecke & 1) == 0 ? q.vonX() : q.bisX();
    }

    private static int eckeZ(Quader q, int ecke) {
        return (ecke & 2) == 0 ? q.vonZ() : q.bisZ();
    }

    @Test
    @DisplayName("Die feste Hoehe kommt aus dem Boden der Weltart, X und Z bleiben")
    void festeHoehe() {
        var welt = flach(62);
        assertEquals(new Ankunftsort(3, Stadtboden.BODEN, 1), Ankunftsbau.platz(welt,
                Ankunftshaus.Lage.RASTER, 10, 10).orElseThrow());
        assertEquals(Inselboden.BODEN, Ankunftsbau.platz(welt, Ankunftshaus.Lage.INSEL,
                10, 10).orElseThrow().y());
        assertEquals(Wolkenboden.BODEN, Ankunftsbau.platz(welt, Ankunftshaus.Lage.WOLKE,
                10, 10).orElseThrow().y());
        assertEquals(Feldboden.BODEN, Ankunftsbau.platz(welt, Ankunftshaus.Lage.STADTFELD,
                10, 10).orElseThrow().y());
    }

    @Test
    @DisplayName("Die Lage folgt aus Art und Umgebung der Welt")
    void lageAusArt() {
        assertEquals(Ankunftshaus.Lage.NETHER, Ankunftshaus.lage(
                Weltangabe.Art.GEWOEHNLICH, World.Environment.NETHER));
        assertEquals(Ankunftshaus.Lage.ENDE, Ankunftshaus.lage(
                Weltangabe.Art.GEWOEHNLICH, World.Environment.THE_END));
        assertEquals(Ankunftshaus.Lage.GELAENDE, Ankunftshaus.lage(
                Weltangabe.Art.GEWOEHNLICH, World.Environment.NORMAL));
        assertEquals(Ankunftshaus.Lage.RASTER, Ankunftshaus.lage(
                Weltangabe.Art.RASTER, World.Environment.NORMAL));
    }

    @Test
    @DisplayName("Huegel: Median des Bodens, Staemme und Laub zaehlen nicht")
    void huegel() {
        // Der Boden steigt nach Osten; auf jedem dritten Block steht ein Baum.
        var welt = new Ankunftswelt((x, y, z) -> {
            int boden = 70 + Math.floorDiv(x, 4);
            if (y <= boden) {
                return Material.STONE;
            }
            return Math.floorMod(x + z, 3) == 0 && y <= boden + 9
                    ? (y < boden + 6 ? Material.SPRUCE_LOG : Material.SPRUCE_LEAVES)
                    : Material.AIR;
        });
        var ort = Ankunftsbau.platz(welt, Ankunftshaus.Lage.GELAENDE, 0, 0).orElseThrow();

        assertEquals(70, ort.y(), 1, "die Mitte des Hangs und nicht die Baumkronen");
        steht(welt, ort, Ankunftshaus.HOCHWALD, Ankunftshaus.Lage.GELAENDE);
        assertEquals(Material.AIR, welt.bei(ort.x(), ort.y() + 16, ort.z() + 3),
                "ueber dem Haus schwebt kein Laub");
        // Vom Vorplatz fuehrt ein Weg hinaus - je Block hoechstens eine Stufe.
        gehbar(welt, ort);
    }

    @Test
    @DisplayName("Wasser: nie unter dem Meeresspiegel, unter dem Haus wird aufgefuellt")
    void wasser() {
        var welt = new Ankunftswelt((x, y, z) -> y <= 55 ? Material.GRAVEL
                : y <= 62 ? Material.WATER : Material.AIR);
        var ort = Ankunftsbau.platz(welt, Ankunftshaus.Lage.GELAENDE, 0, 0).orElseThrow();

        assertEquals(62, ort.y());
        steht(welt, ort, Ankunftshaus.VOGTEI, Ankunftshaus.Lage.GELAENDE);
        for (int y = 56; y < ort.y(); y++) {
            assertEquals(Ankunftshaus.VOGTEI.fuellung(), welt.bei(ort.x() + 7, y, ort.z() + 7));
        }
        for (int z = ort.z() + 15; z < ort.z() + 20; z++) {
            assertTrue(Ankunftspunkt.taugt(welt.standprobe(Ankunftspunkt.OHNE_DECKE),
                    ort.ankunftX(), ort.y() + 1, z), "Vorplatz bei z " + z);
        }
        // Auf dem Server liegt der Spiegel ein Block ueber dem Wasser (63 zu 62).
        var meer = new Ankunftswelt((x, y, z) -> y <= 55 ? Material.GRAVEL
                : y <= 62 ? Material.WATER : Material.AIR);
        meer.meer = 63;
        var haus = Ankunftsbau.platz(meer, Ankunftshaus.Lage.GELAENDE, 0, 0).orElseThrow();
        assertEquals(63, haus.y());
        steht(meer, haus, Ankunftshaus.VOGTEI, Ankunftshaus.Lage.GELAENDE);
        assertEquals(Material.WATER, meer.bei(haus.ankunftX(), 62, haus.vorplatz().bisZ() + 2),
                "keine Treppe in den See");
    }

    /** Ein Nether: Lavasee bis 31, Fels, eine Halle von 60 bis 90, Dach bis 127. */
    private static Ankunftswelt nether() {
        return new Ankunftswelt((x, y, z) -> {
            if (y < 0 || y > 127) {
                return Material.AIR;
            }
            if (y == 0 || y >= 124) {
                return Material.BEDROCK;
            }
            return y <= 10 ? Material.NETHERRACK : y <= 31 ? Material.LAVA
                    : y < 60 || y > 90 ? Material.NETHERRACK : Material.AIR;
        });
    }

    @Test
    @DisplayName("Nether: das Haus steht in der Halle - ueber der Lava, klar unter der Decke")
    void netherHoehe() {
        var welt = nether();
        var ort = Ankunftsbau.platz(welt, Ankunftshaus.Lage.NETHER, 0, 0).orElseThrow();

        assertTrue(ort.y() >= 58 && ort.y() <= 66, "auf dem Hallenboden: " + ort);
        steht(welt, ort, Ankunftshaus.NETHER, Ankunftshaus.Lage.NETHER);
    }

    /** Massiver Fels - und eine Halle, die erst bei x 40 anfaengt. */
    private static Ankunftswelt netherMassiv(int halleAb) {
        return new Ankunftswelt((x, y, z) -> y <= 0 || y >= 124 && y <= 127 ? Material.BEDROCK
                : y > 127 ? Material.AIR
                : x >= halleAb && y >= 60 && y <= 90 ? Material.AIR : Material.NETHERRACK);
    }

    @Test
    @DisplayName("Nether: liegt der Erscheinungspunkt im Fels, steht das Haus am naechsten Platz mit Weg")
    void netherImFels() {
        var welt = netherMassiv(40);
        assertFalse(Ankunftsplatz.wegInsFreie(welt, Ankunftsort.umAnkunft(0, 75, 0)));

        var ort = Ankunftsbau.platz(welt, Ankunftshaus.Lage.NETHER, 0, 0).orElseThrow();

        assertTrue(ort.ankunftX() >= 40 && ort.ankunftX() <= 64, "naechster Ring: " + ort);
        assertTrue(Ankunftsplatz.wegInsFreie(welt, ort));
        steht(welt, ort, Ankunftshaus.NETHER, Ankunftshaus.Lage.NETHER);
        assertTrue(Ankunftsplatz.wegInsFreie(welt, ort), "auch nach dem Bau");
    }

    @Test
    @DisplayName("Nether ohne begehbaren Platz: kein Haus statt einer Hoehle ohne Ausgang")
    void netherOhnePlatz() {
        for (var welt : List.of(netherMassiv(10_000), new Ankunftswelt((x, y, z) ->
                y > 0 && y < 124 ? Material.LAVA : Material.BEDROCK))) {
            var entscheid = Ankunftsbau.entscheide(welt, Ankunftshaus.NETHER,
                    Ankunftshaus.Lage.NETHER, Optional.empty(), 0, 0,
                    plan(Ankunftshaus.NETHER), FREI, wo -> true);

            assertEquals(Ankunftsbau.Schritt.NICHT, entscheid.schritt());
            assertTrue(entscheid.grund().contains("nirgends zu Fuss"), entscheid.grund());
        }
    }

    @Test
    @DisplayName("Nether: um Festung und Spielerbau macht die Suche einen Bogen")
    void netherWeichtAus() {
        for (Material was : List.of(Material.NETHER_BRICKS, Material.CHEST)) {
            var welt = nether();
            welt.setze(0, 62, 0, was);

            var ort = Ankunftsbau.platz(welt, Ankunftshaus.Lage.NETHER, 0, 0).orElseThrow();

            assertFalse(ort.haus().enthaelt(0, 62, 0), was + " bleibt: " + ort);
        }
    }

    @Test
    @DisplayName("Nether: wo ein Haus in der Lava neu gesetzt wird, bleibt sie draussen")
    void netherInLava() {
        // Der gemerkte Ort gilt beim Neusetzen auch dann, wenn ringsum Lava steht.
        var welt = new Ankunftswelt((x, y, z) -> y >= 124 && y <= 127 ? Material.BEDROCK
                : y < 124 && y > 0 ? Material.LAVA : Material.AIR);
        var ort = Ankunftsort.umAnkunft(0, 65, 0);

        steht(welt, ort, Ankunftshaus.NETHER, Ankunftshaus.Lage.NETHER);
        for (Quader q : List.of(ort.haus(), ort.vorplatz())) {
            for (int x = q.vonX() - 1; x <= q.bisX() + 1; x++) {
                for (int z = q.vonZ() - 1; z <= q.bisZ() + 1; z++) {
                    for (int y = q.vonY(); y <= q.bisY() + 1; y++) {
                        assertNotEquals(Material.LAVA, welt.bei(x, y, z),
                                x + "/" + y + "/" + z);
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("Nether: weder genau noch gesucht kommt jemand auf der Decke an")
    void netherNieAufDerDecke() {
        var griff = nether().standprobe(128);

        // Der alte Erscheinungspunkt: auf dem Dach. Er taugt fuer sich - und darf nicht.
        assertTrue(Ankunftspunkt.taugt(griff, 0, 128, 0));
        assertFalse(Ankunftspunkt.genauTaugt(griff, 0, 128, 0));
        var stand = Ankunftspunkt.ankunft(griff, 0, 128, 0, true).orElseThrow();
        assertEquals(60, stand.y(), "in der Halle");

        // Massiver Nether: lieber keine Antwort als das Dach.
        var dicht = new Ankunftswelt((x, y, z) -> y <= 0 || y >= 124 && y <= 127
                ? Material.BEDROCK : y < 124 ? Material.NETHERRACK : Material.AIR);
        assertEquals(Optional.empty(), Ankunftspunkt.ankunft(dicht.standprobe(128), 0, 128, 0,
                true));
    }

    /** Eine Hauptinsel: Scheibe mit Radius 100, dazu Saeulen auf Radius 42. */
    private static Ankunftswelt ende(int radius) {
        return new Ankunftswelt((x, y, z) -> {
            boolean insel = x * x + z * z <= radius * radius && y <= 60 && y > 40;
            for (int i = 0; i < 10; i++) {
                double w = 2 * (-Math.PI + Math.PI / 10 * i);
                double dx = x - Math.floor(42 * Math.cos(w));
                double dz = z - Math.floor(42 * Math.sin(w));
                if (dx * dx + dz * dz <= 26 && y > 40 && y <= 100) {
                    return Material.OBSIDIAN;
                }
            }
            return insel ? Material.END_STONE : Material.AIR;
        });
    }

    @Test
    @DisplayName("Ende: im Sueden der Hauptinsel, ausserhalb der Saeulen und keine beruehrt")
    void endePlatz() {
        var welt = ende(100);
        var ort = Ankunftsbau.platz(welt, Ankunftshaus.Lage.ENDE, 100, 0).orElseThrow();

        assertEquals(new Ankunftsort(-7, 60, 65), ort, "Ankunft bei 0/74");
        var vorher = saeulenbloecke(welt);
        steht(welt, ort, Ankunftshaus.END, Ankunftshaus.Lage.ENDE);
        assertEquals(vorher, saeulenbloecke(welt), "die Saeulen stehen, wie sie standen");
    }

    private static long saeulenbloecke(Ankunftswelt welt) {
        long zahl = 0;
        for (int x = -60; x <= 60; x++) {
            for (int z = -60; z <= 60; z++) {
                zahl += welt.bei(x, 80, z) == Material.OBSIDIAN ? 1 : 0;
            }
        }
        return zahl;
    }

    @Test
    @DisplayName("Ende: alle acht Plaetze bleiben den Saeulen und den Rueckreiseportalen fern")
    void endeAbstaende() {
        for (Ankunftsort ort : Ankunftsplatz.plaetzeImEnde()) {
            Quader f = ort.grundflaeche();
            for (int x = f.vonX(); x <= f.bisX(); x++) {
                for (int z = f.vonZ(); z <= f.bisZ(); z++) {
                    double r = Math.hypot(x, z);
                    assertTrue(r > 49, ort + " kommt einer Saeule nah: " + r);
                    for (int i = 0; i < 20; i++) {
                        double w = 2 * (-Math.PI + Math.PI / 20 * i);
                        assertTrue(Math.hypot(x - 96 * Math.cos(w), z - 96 * Math.sin(w)) > 3,
                                ort + " steht auf einem Rueckreiseportal");
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("Ende: traegt die Insel nirgends, wird nicht gebaut")
    void endeOhneInsel() {
        var entscheid = Ankunftsbau.entscheide(ende(50), Ankunftshaus.END,
                Ankunftshaus.Lage.ENDE,
                Optional.empty(), 0, 0, plan(Ankunftshaus.END), FREI, wo -> false);
        assertEquals(Ankunftsbau.Schritt.NICHT, entscheid.schritt());
        assertFalse(entscheid.grund().isBlank());
    }

    /** Bereitet vor, setzt - und prueft, was fuer jede Lage gilt. */
    private static void steht(Ankunftswelt welt, Ankunftsort ort, Ankunftshaus haus,
                              Ankunftshaus.Lage lage) {
        var bauplan = plan(haus);
        Ankunftsplatz.bereite(welt, ort, haus, lage);
        welt.stelle(ort, bauplan);
        int decke = lage == Ankunftshaus.Lage.NETHER ? 128 : Ankunftspunkt.OHNE_DECKE;
        assertEquals(100, Ankunftsplatz.vorhanden(welt, ort, bauplan));
        assertEquals(new Ankunftspunkt.Stand(ort.ankunftX(), ort.ankunftY(), ort.ankunftZ()),
                Ankunftspunkt.ankunft(welt.standprobe(decke), ort.ankunftX(), ort.ankunftY(),
                        ort.ankunftZ(), true).orElseThrow());
        Quader v = ort.vorplatz();
        for (int x = v.vonX(); x <= v.bisX(); x++) {
            for (int z = v.vonZ(); z <= v.bisZ(); z++) {
                assertTrue(welt.fest(x, ort.y(), z), "Vorplatz ohne Boden: " + x + "/" + z);
                for (int y = ort.y() + 1; y <= ort.y() + 4; y++) {
                    assertEquals(Material.AIR, welt.bei(x, y, z), "Vorplatz verstellt");
                }
            }
        }
        // Unter der Tuer und unter der Mitte ist fester Grund, soweit gefuellt wird.
        assertTrue(welt.fest(ort.x() + 7, ort.y() - 1, ort.z() + 7));
    }

    /** Vom Vorplatz bis hinter den Aufgang, Stufe fuer Stufe. */
    private static void gehbar(Ankunftswelt welt, Ankunftsort ort) {
        var griff = welt.standprobe(Ankunftspunkt.OHNE_DECKE);
        int y = ort.y() + 1;
        for (int z = ort.vorplatz().vonZ(); z <= ort.vorplatz().bisZ() + 4; z++) {
            boolean weiter = false;
            for (int neu : new int[] {y, y + 1, y - 1}) {
                if (Ankunftspunkt.taugt(griff, ort.ankunftX(), neu, z)) {
                    y = neu;
                    weiter = true;
                    break;
                }
            }
            assertTrue(weiter, "bei z " + z + " geht es nicht weiter");
        }
    }

    @Test
    @DisplayName("Aufgang: vor einer sechs hohen Wand fuehren Stufen hinauf")
    void aufgangDurchDieWand() {
        var welt = new Ankunftswelt((x, y, z) -> y <= (z > 12 ? 76 : 70)
                ? Material.STONE : Material.AIR);
        var ort = Ankunftsort.umAnkunft(0, 71, 0);
        steht(welt, ort, Ankunftshaus.KORNMARK, Ankunftshaus.Lage.GELAENDE);

        var griff = welt.standprobe(Ankunftspunkt.OHNE_DECKE);
        int y = 71;
        for (int z = ort.vorplatz().bisZ(); z <= ort.vorplatz().bisZ() + 9; z++) {
            y = Ankunftspunkt.taugt(griff, 0, y, z) ? y : y + 1;
            assertTrue(Ankunftspunkt.taugt(griff, 0, y, z), "keine Stufe bei z " + z);
        }
        assertEquals(77, y, "oben auf dem Gelaende");
    }

    // === Die Entscheidung ===================================================

    @Test
    @DisplayName("Frische Welt: setzen und den Erscheinungspunkt anpassen; danach steht es")
    void ersterUndZweiterStart() {
        var welt = flach(62);
        var bauplan = plan(Ankunftshaus.MARKSTADT);
        var erster = Ankunftsbau.entscheide(welt, Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER,
                Optional.empty(), 12, 16, bauplan, FREI, wo -> true);
        assertEquals(Ankunftsbau.Schritt.SETZEN, erster.schritt());
        assertTrue(erster.erstmals());
        steht(welt, erster.ort(), Ankunftshaus.MARKSTADT, Ankunftshaus.Lage.RASTER);

        // Der Betreiber hat den Punkt inzwischen verlegt: Haus und Punkt bleiben.
        var zweiter = Ankunftsbau.entscheide(welt, Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER,
                Optional.of(erster.ort()), 300, 300, bauplan, FREI, wo -> true);
        assertEquals(Ankunftsbau.Schritt.STEHT, zweiter.schritt());
        assertFalse(zweiter.erstmals(), "setworldspawn wird nicht ueberschrieben");
        assertEquals(erster.ort(), zweiter.ort());
    }

    @Test
    @DisplayName("Weltreset nur der Chunks: der alte Merker gilt nicht, das Haus sucht neu")
    void zurueckgesetzteWelt() {
        var bauplan = plan(Ankunftshaus.KORNMARK);
        var alt = new Ankunftsort(-7, 95, -9);
        var welt = flach(62);
        var neu = Ankunftsbau.entscheide(welt, Ankunftshaus.KORNMARK,
                Ankunftshaus.Lage.GELAENDE, Optional.of(alt), 0, 0, bauplan, FREI, wo -> false);
        assertEquals(Ankunftsbau.Schritt.SETZEN, neu.schritt(), neu.grund());
        assertTrue(neu.erstmals(), "der Erscheinungspunkt zieht mit");
        assertEquals(62, neu.ort().y(), "auf dem neuen Boden, nicht in der alten Hoehe");
        steht(welt, neu.ort(), Ankunftshaus.KORNMARK, Ankunftshaus.Lage.GELAENDE);

        // Gegenprobe: Hier war schon jemand - dann bleibt es beim gemerkten Ort.
        var besucht = Ankunftsbau.entscheide(flach(62), Ankunftshaus.KORNMARK,
                Ankunftshaus.Lage.GELAENDE, Optional.of(alt), 0, 0, bauplan, FREI, wo -> true);
        assertEquals(alt, besucht.ort());
        assertFalse(besucht.erstmals());
    }

    @Test
    @DisplayName("Absturz zwischen Bau und Merker: das stehende Haus wird erkannt, nicht gestapelt")
    void ohneMerkerErkannt() {
        var welt = new Ankunftswelt((x, y, z) -> y <= 70 ? Material.STONE : Material.AIR);
        var bauplan = plan(Ankunftshaus.KORNMARK);
        var ort = Ankunftsort.umAnkunft(0, 71, 0);
        welt.stelle(ort, bauplan);

        var entscheid = Ankunftsbau.entscheide(welt, Ankunftshaus.KORNMARK,
                Ankunftshaus.Lage.GELAENDE,
                Optional.empty(), 0, 0, bauplan, FREI, wo -> true);
        assertEquals(new Ankunftsbau.Entscheid(Ankunftsbau.Schritt.STEHT, ort, true, ""),
                entscheid);
    }

    @Test
    @DisplayName("Beschaedigt: einzelne Luecken stoeren nicht, ein Truemmerfeld wird neu gesetzt")
    void beschaedigt() {
        var welt = flach(62);
        var bauplan = plan(Ankunftshaus.WOLKENWERDER);
        var ort = Ankunftsort.umAnkunft(0, Wolkenboden.BODEN + 1, 0);
        welt.stelle(ort, bauplan);
        // Genau der Block, nach dem die Ankunftsplattform fragt.
        welt.setze(ort.ankunftX(), ort.y(), ort.ankunftZ(), Material.AIR);
        assertEquals(Ankunftsbau.Schritt.STEHT, Ankunftsbau.entscheide(welt,
                Ankunftshaus.WOLKENWERDER,
                Ankunftshaus.Lage.WOLKE, Optional.of(ort), 0, 0, bauplan, FREI, wo -> true)
                .schritt());

        for (int x = ort.x(); x < ort.x() + 15; x++) {
            for (int z = ort.z(); z < ort.z() + 15; z++) {
                for (int y = ort.y(); y < ort.y() + 14; y++) {
                    if ((x + z) % 4 != 0) {
                        welt.setze(x, y, z, Material.AIR);
                    }
                }
            }
        }
        var neu = Ankunftsbau.entscheide(welt, Ankunftshaus.WOLKENWERDER,
                Ankunftshaus.Lage.WOLKE, Optional.of(ort), 0, 0,
                bauplan, FREI, wo -> true);
        assertEquals(Ankunftsbau.Schritt.SETZEN, neu.schritt());
        assertFalse(neu.erstmals(), "neu setzen fasst den Erscheinungspunkt nicht an");
    }

    @Test
    @DisplayName("Vergebener Boden, falscher Bereich, Kiste, Handmarke: es wird NICHT gebaut")
    void nichtBauen() {
        var bauplan = plan(Ankunftshaus.MARKSTADT);
        var vergeben = Ankunftsbau.entscheide(flach(62), Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER,
                Optional.empty(), 12, 16, bauplan, umgebung(true, true), wo -> true);
        assertEquals(Ankunftsbau.Schritt.NICHT, vergeben.schritt());
        assertTrue(vergeben.grund().contains("gehoert"), vergeben.grund());

        assertEquals(Ankunftsbau.Schritt.NICHT, Ankunftsbau.entscheide(flach(62),
                Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER, Optional.empty(), 400, 400, bauplan,
                umgebung(false, false), wo -> true).schritt());

        var mitKiste = flach(62);
        mitKiste.setze(8, 63, 12, Material.CHEST);
        var kiste = Ankunftsbau.entscheide(mitKiste, Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER,
                Optional.empty(), 12, 16, bauplan, FREI, wo -> true);
        assertEquals(Ankunftsbau.Schritt.NICHT, kiste.schritt());
        assertTrue(kiste.grund().contains("chest bei 8/63/12"), kiste.grund());
        // Wo nie ein Spieler war, ist es die Kiste eines Dorfes.
        assertEquals(Ankunftsbau.Schritt.SETZEN, Ankunftsbau.entscheide(mitKiste,
                Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER, Optional.empty(), 12, 16, bauplan, FREI, wo -> false)
                .schritt());

        var huette = flach(62);
        huette.setze(8, 63, 12, Material.OAK_PLANKS);
        huette.marken.add("8/63/12");
        assertEquals(Ankunftsbau.Schritt.NICHT, Ankunftsbau.entscheide(huette,
                Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER, Optional.empty(), 12, 16, bauplan, FREI, wo -> true)
                .schritt());
        // Eine Marke ueber Luft ist ein laengst abgebauter Block.
        huette.setze(8, 63, 12, Material.AIR);
        assertEquals(Ankunftsbau.Schritt.SETZEN, Ankunftsbau.entscheide(huette,
                Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER, Optional.empty(), 12, 16, bauplan, FREI, wo -> true)
                .schritt());
    }

    /** Ein Block von Spielerhand - mit seiner Marke. */
    private static void gebaut(Ankunftswelt welt, int x, int y, int z, Material art) {
        welt.setze(x, y, z, art);
        welt.marken.add(x + "/" + y + "/" + z);
    }

    private static Ankunftsbau.Entscheid imGelaende(Ankunftswelt welt) {
        return Ankunftsbau.entscheide(welt, Ankunftshaus.KORNMARK,
                Ankunftshaus.Lage.GELAENDE, Optional.empty(), 0, 0,
                plan(Ankunftshaus.KORNMARK), FREI, wo -> true);
    }

    @Test
    @DisplayName("Terrasse unter dem Haus: der Aufgang raeumt keine Spielerkiste weg")
    void terrasseUnterDemHaus() {
        // Haus und Vorplatz auf 80; dahinter faellt der Hang bis 76.
        Ankunftswelt.Gelaende hang = (x, y, z) -> y <= (z >= 9 ? 76 : 80)
                ? Material.STONE : Material.AIR;
        assertEquals(80, imGelaende(new Ankunftswelt(hang)).ort().y());
        assertEquals(Ankunftsbau.Schritt.SETZEN, imGelaende(new Ankunftswelt(hang)).schritt(),
                "der Hang allein ist kein Hindernis");

        for (Material art : List.of(Material.CHEST, Material.OAK_PLANKS)) {
            var welt = new Ankunftswelt(hang);
            // z 14 ist der vierte Block des Aufgangs: Stufe auf 76, freigeraeumt ab 77.
            gebaut(welt, 1, 77, 14, art);
            var entscheid = imGelaende(welt);
            assertEquals(Ankunftsbau.Schritt.NICHT, entscheid.schritt());
            assertTrue(entscheid.grund().contains("bei 1/77/14"), entscheid.grund());
            assertEquals(art, welt.bei(1, 77, 14), "der Probelauf aendert nichts");
        }
    }

    @Test
    @DisplayName("Keller unter dem Haus: weder zugeschuettet noch weggeschlossen")
    void kellerUnterDemHaus() {
        // Offen bis unter den Hausboden: Die Fuellung ginge durch Schiene und Fackel.
        Ankunftswelt.Gelaende offen = (x, y, z) -> y > 70 || y >= 62 && y <= 69
                && x >= -2 && x <= 2 && z >= -4 && z <= 0 ? Material.AIR : Material.STONE;
        assertEquals(Ankunftsbau.Schritt.SETZEN, imGelaende(new Ankunftswelt(offen)).schritt(),
                "eine Hoehle ohne Spielerbau wird gefuellt");
        for (Material art : List.of(Material.RAIL, Material.REDSTONE_TORCH, Material.CHEST)) {
            var welt = new Ankunftswelt(offen);
            // Acht Bloecke unter dem Hausboden, weit unter dem Schutz.
            gebaut(welt, 1, 62, -2, art);
            var entscheid = imGelaende(welt);
            assertEquals(Ankunftsbau.Schritt.NICHT, entscheid.schritt(), art.name());
            assertTrue(entscheid.grund().contains("bei 1/62/-2"), entscheid.grund());
        }
        // Und die Truhe, auf der die Fuellung genau enden wuerde - ohne jede Marke.
        var begraben = new Ankunftswelt(offen);
        begraben.setze(1, 61, -2, Material.CHEST);
        assertEquals(Ankunftsbau.Schritt.NICHT, imGelaende(begraben).schritt());

        // Unter fester Decke wird nichts gefuellt - aber der Schutz reicht vier tief.
        var zu = flach(70);
        zu.setze(1, 67, -2, Material.CHEST);
        var verschlossen = imGelaende(zu);
        assertEquals(Ankunftsbau.Schritt.NICHT, verschlossen.schritt());
        assertTrue(verschlossen.grund().contains("chest bei 1/67/-2"), verschlossen.grund());
        // Tiefer liegt sie ausserhalb und bleibt erreichbar.
        var tief = flach(70);
        gebaut(tief, 1, 65, -2, Material.CHEST);
        assertEquals(Ankunftsbau.Schritt.SETZEN, imGelaende(tief).schritt());
    }

    @Test
    @DisplayName("Der Probelauf nennt jeden Block, den der Bau wirklich aendert")
    void suchraumVollstaendig() {
        Ankunftswelt.Gelaende wild = (x, y, z) -> {
            int boden = 70 + Math.floorDiv(x - z, 3);
            boolean hoehle = Math.floorMod(x, 5) < 2 && y >= boden - 6 && y < boden;
            if (y <= boden && !hoehle) {
                return Material.STONE;
            }
            return y <= 66 ? Material.WATER : Math.floorMod(x + z, 7) == 0 && y > boden
                    && y <= boden + 9 ? Material.OAK_LOG : Material.AIR;
        };
        var welt = new Ankunftswelt(wild);
        var ort = Ankunftsbau.platz(welt, Ankunftshaus.Lage.GELAENDE, 0, 0).orElseThrow();
        var suchraum = Ankunftsplatz.suchraum(welt, ort, Ankunftshaus.KORNMARK,
                Ankunftshaus.Lage.GELAENDE);
        Ankunftsplatz.bereite(welt, ort, Ankunftshaus.KORNMARK, Ankunftshaus.Lage.GELAENDE);

        int geaendert = 0;
        for (int x = ort.x() - 20; x <= ort.x() + 35; x++) {
            for (int z = ort.z() - 20; z <= ort.z() + 45; z++) {
                for (int y = ort.y() - 30; y <= ort.y() + 40; y++) {
                    if (welt.bei(x, y, z) != wild.bei(x, y, z)) {
                        geaendert++;
                        assertTrue(suchraum.contains(new Ankunftsplatz.Stelle(x, y, z)),
                                x + "/" + y + "/" + z);
                    }
                }
            }
        }
        assertTrue(geaendert > 500, "die Probe aendert zu wenig: " + geaendert);
    }

    @SuppressWarnings("unchecked")
    private static <T> T attrappe(Class<T> art, Map<String, Object> antworten,
                                  Class<?>... dazu) {
        var arten = new java.util.ArrayList<Class<?>>(List.of(dazu));
        arten.add(0, art);
        return (T) java.lang.reflect.Proxy.newProxyInstance(
                AnkunftshausTest.class.getClassLoader(), arten.toArray(Class<?>[]::new),
                (eigen, m, a) -> antworten.get(m.getName()));
    }

    @Test
    @DisplayName("Wesen: Staender, Rahmen und Kistenlore zaehlen; nicht geladen heisst unklar")
    void fremdeWesen() {
        var suchraum = Set.of(new Ankunftsplatz.Stelle(3, 64, 3));
        var staender = attrappe(org.bukkit.entity.ArmorStand.class, Map.of("getX", 3.5,
                "getY", 64.0, "getZ", 3.5, "getType", org.bukkit.entity.EntityType.ARMOR_STAND));
        var daneben = attrappe(org.bukkit.entity.ArmorStand.class, Map.of("getX", 4.5,
                "getY", 64.0, "getZ", 3.5, "getType", org.bukkit.entity.EntityType.ARMOR_STAND));
        // Haengt eins daneben, aber am Block 3/64/3.
        var rahmen = attrappe(org.bukkit.entity.ItemFrame.class, Map.of("getX", 4.03,
                "getY", 64.5, "getZ", 3.5, "getAttachedFace", org.bukkit.block.BlockFace.WEST,
                "getType", org.bukkit.entity.EntityType.ITEM_FRAME));
        var lore = attrappe(org.bukkit.entity.minecart.StorageMinecart.class, Map.of("getX",
                3.5, "getY", 64.0, "getZ", 3.5, "getType",
                org.bukkit.entity.EntityType.CHEST_MINECART));
        var kuh = attrappe(org.bukkit.entity.Cow.class, Map.of("getX", 3.5, "getY", 64.0,
                "getZ", 3.5, "getType", org.bukkit.entity.EntityType.COW));
        var alle = new org.bukkit.entity.Entity[] {staender, daneben, rahmen, lore, kuh};

        var geladen = attrappe(org.bukkit.Chunk.class, Map.of("getEntities", alle,
                "isEntitiesLoaded", true));
        assertEquals(List.of("armor_stand bei 3/64/3", "item_frame bei 4/64/3",
                "chest_minecart bei 3/64/3"),
                Ankunftsbau.fremdeWesen(List.of(geladen), suchraum).orElseThrow());
        var nicht = attrappe(org.bukkit.Chunk.class, Map.of("getEntities",
                new org.bukkit.entity.Entity[0], "isEntitiesLoaded", false));
        assertEquals(Optional.empty(), Ankunftsbau.fremdeWesen(List.of(geladen, nicht),
                suchraum));
    }

    @Test
    @DisplayName("Ohne Ankunftshaus landet niemand in vier fremden Waenden")
    void nichtImFremdenHaus() {
        // Ein geschlossener Kasten um den Erscheinungspunkt 0/63/0, das Dach auf 66.
        var welt = flach(62);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 63; y <= 66; y++) {
                    if (y == 66 || Math.abs(x) == 2 || Math.abs(z) == 2) {
                        welt.setze(x, y, z, Material.OBSIDIAN);
                    }
                }
            }
        }
        var griff = welt.standprobe(Ankunftspunkt.OHNE_DECKE);
        assertEquals(new Ankunftspunkt.Stand(0, 67, 0),
                Ankunftspunkt.ankunft(griff, 0, 63, 0, false).orElseThrow());
        assertEquals(new Ankunftspunkt.Stand(0, 63, 0),
                Ankunftspunkt.ankunft(griff, 0, 63, 0, true).orElseThrow());
        // Der Nether ohne Haus: gesucht wird trotzdem unter der Decke.
        assertEquals(60, Ankunftspunkt.ankunft(nether().standprobe(128), 0, 128, 0, false)
                .orElseThrow().y());
    }

    @Test
    @DisplayName("Reise und Startklage fragen beide, ob der Punkt im geschuetzten Haus liegt")
    void beideFragenDasHaus() {
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("reise.gibAnkunftshaus(this::imAnkunftshaus);"));
        int klage = plugin.indexOf("private void nenneSchlechteAnkunft()");
        assertTrue(plugin.substring(klage, klage + 700).contains("imAnkunftshaus(spawn)"));
        assertTrue(Quellen.text(Quellen.ordner().resolve("Reise.java"))
                .contains("Ankunftspunkt.fuer(ziel, imAnkunftshaus)"));
    }

    @Test
    @DisplayName("Eine gestoerte Besitzfrage bricht den Bau dieser Welt ab, statt zu raten")
    void gestoerteAblage() {
        var kaputt = new Ankunftsbau.Umgebung() {
            @Override
            public boolean imBereich(int x, int z) {
                return true;
            }

            @Override
            public boolean vergeben(int x, int z) {
                throw new IllegalStateException("Ablage weg");
            }
        };
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> Ankunftsbau.entscheide(flach(62), Ankunftshaus.MARKSTADT,
                Ankunftshaus.Lage.RASTER,
                        Optional.empty(), 12, 16, plan(Ankunftshaus.MARKSTADT), kaputt, wo -> true));
    }

    @Test
    @DisplayName("Wolkenwerder: die Plattform fragt nach dem Haus, bevor sie etwas setzt")
    void plattformFragtZuerst() {
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        int anfang = plugin.indexOf("private void setzeAnkunftsplattform(");
        int frage = plugin.indexOf("ankunftsbau().steht(welt, Ankunftshaus.WOLKENWERDER)",
                anfang);
        int setzen = plugin.indexOf("wolkenaufbau.setze(", anfang);
        assertTrue(anfang > 0 && frage > anfang && frage < setzen, "Frage " + frage
                + ", Setzen " + setzen);
        int einrichten = plugin.indexOf("        richteAnkunftEin();");
        assertTrue(plugin.indexOf("        richteWolkenEin();") < einrichten
                && einrichten < plugin.indexOf("        nenneSchlechteAnkunft();"));
    }

    @Test
    @DisplayName("Der Merker ueberlebt Schreiben und Lesen, Unsinn gilt als neu")
    void merker() {
        var ort = new Ankunftsort(-7, 60, 65);
        assertEquals(Optional.of(ort), Ankunftsort.ausText(ort.alsText()));
        assertEquals(Optional.empty(), Ankunftsort.ausText(null));
        assertEquals(Optional.empty(), Ankunftsort.ausText("1;2"));
        assertEquals(Optional.empty(), Ankunftsort.ausText("a;b;c"));
    }

    // === Der Abschnitt ankunft: =============================================

    @Test
    @DisplayName("Ohne Abschnitt sind alle zehn an; an: false schaltet alle, eine Welt eine ab")
    void schalter() throws Exception {
        assertEquals(EnumSet.allOf(Ankunftshaus.class),
                Ankunftsliste.ausKonfiguration(new YamlConfiguration()).an());

        var aus = new YamlConfiguration();
        aus.loadFromString("ankunft:\n  an: false\n");
        assertEquals(Set.of(), Ankunftsliste.ausKonfiguration(aus).an());

        var eine = new YamlConfiguration();
        eine.loadFromString("ankunft:\n  welten:\n    nether: false\n    end: vielleicht\n");
        var liste = Ankunftsliste.ausKonfiguration(eine);
        assertFalse(liste.gilt(Ankunftshaus.NETHER));
        assertTrue(liste.gilt(Ankunftshaus.END), "Unsinn gilt als an und wird genannt");
        assertEquals(1, liste.klagen().size());
    }

    @Test
    @DisplayName("Die ausgelieferte config.yml nennt genau die zehn Welten, alle an")
    void vorgabe() throws Exception {
        var jar = new YamlConfiguration();
        try (var rein = AnkunftshausTest.class.getResourceAsStream("/config.yml")) {
            jar.loadFromString(new String(rein.readAllBytes(), StandardCharsets.UTF_8));
        }
        var namen = java.util.Arrays.stream(Ankunftshaus.values()).map(Ankunftshaus::welt)
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(namen, jar.getConfigurationSection("ankunft.welten").getKeys(false));
        assertTrue(jar.getConfigurationSection("welten").getKeys(false).containsAll(namen));
        var liste = Ankunftsliste.ausKonfiguration(jar);
        assertEquals(EnumSet.allOf(Ankunftshaus.class), liste.an());
        assertEquals(List.of(), liste.klagen());
    }
}
