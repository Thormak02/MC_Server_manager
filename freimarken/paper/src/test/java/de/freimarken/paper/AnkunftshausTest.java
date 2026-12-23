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
                ort.ankunftX(), ort.ankunftY(), ort.ankunftZ()).orElseThrow();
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

    @Test
    @DisplayName("Nether ohne Platz: feste Rueckfallhoehe mit Sockel, Vorplatz frei, Lava dicht")
    void netherRueckfall() {
        // Nur Lava bis hinauf zur Decke - schlechter geht es nicht.
        var welt = new Ankunftswelt((x, y, z) -> y >= 124 && y <= 127 ? Material.BEDROCK
                : y < 124 && y > 0 ? Material.LAVA : Material.AIR);
        var ort = Ankunftsbau.platz(welt, Ankunftshaus.Lage.NETHER, 0, 0).orElseThrow();

        assertEquals(Ankunftsplatz.NETHER_RUECKFALL, ort.y());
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
        var stand = Ankunftspunkt.ankunft(griff, 0, 128, 0).orElseThrow();
        assertEquals(60, stand.y(), "in der Halle");

        // Massiver Nether: lieber keine Antwort als das Dach.
        var dicht = new Ankunftswelt((x, y, z) -> y <= 0 || y >= 124 && y <= 127
                ? Material.BEDROCK : y < 124 ? Material.NETHERRACK : Material.AIR);
        assertEquals(Optional.empty(), Ankunftspunkt.ankunft(dicht.standprobe(128), 0, 128, 0));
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
        var entscheid = Ankunftsbau.entscheide(ende(50), Ankunftshaus.Lage.ENDE,
                Optional.empty(), 0, 0, plan(Ankunftshaus.END), FREI, false);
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
                        ort.ankunftZ()).orElseThrow());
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
        var erster = Ankunftsbau.entscheide(welt, Ankunftshaus.Lage.RASTER,
                Optional.empty(), 12, 16, bauplan, FREI, true);
        assertEquals(Ankunftsbau.Schritt.SETZEN, erster.schritt());
        assertTrue(erster.erstmals());
        steht(welt, erster.ort(), Ankunftshaus.MARKSTADT, Ankunftshaus.Lage.RASTER);

        // Der Betreiber hat den Punkt inzwischen verlegt: Haus und Punkt bleiben.
        var zweiter = Ankunftsbau.entscheide(welt, Ankunftshaus.Lage.RASTER,
                Optional.of(erster.ort()), 300, 300, bauplan, FREI, true);
        assertEquals(Ankunftsbau.Schritt.STEHT, zweiter.schritt());
        assertFalse(zweiter.erstmals(), "setworldspawn wird nicht ueberschrieben");
        assertEquals(erster.ort(), zweiter.ort());
    }

    @Test
    @DisplayName("Absturz zwischen Bau und Merker: das stehende Haus wird erkannt, nicht gestapelt")
    void ohneMerkerErkannt() {
        var welt = new Ankunftswelt((x, y, z) -> y <= 70 ? Material.STONE : Material.AIR);
        var bauplan = plan(Ankunftshaus.KORNMARK);
        var ort = Ankunftsort.umAnkunft(0, 71, 0);
        welt.stelle(ort, bauplan);

        var entscheid = Ankunftsbau.entscheide(welt, Ankunftshaus.Lage.GELAENDE,
                Optional.empty(), 0, 0, bauplan, FREI, true);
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
                Ankunftshaus.Lage.WOLKE, Optional.of(ort), 0, 0, bauplan, FREI, true)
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
        var neu = Ankunftsbau.entscheide(welt, Ankunftshaus.Lage.WOLKE, Optional.of(ort), 0, 0,
                bauplan, FREI, true);
        assertEquals(Ankunftsbau.Schritt.SETZEN, neu.schritt());
        assertFalse(neu.erstmals(), "neu setzen fasst den Erscheinungspunkt nicht an");
    }

    @Test
    @DisplayName("Vergebener Boden, falscher Bereich, Kiste, Handmarke: es wird NICHT gebaut")
    void nichtBauen() {
        var bauplan = plan(Ankunftshaus.MARKSTADT);
        var vergeben = Ankunftsbau.entscheide(flach(62), Ankunftshaus.Lage.RASTER,
                Optional.empty(), 12, 16, bauplan, umgebung(true, true), true);
        assertEquals(Ankunftsbau.Schritt.NICHT, vergeben.schritt());
        assertTrue(vergeben.grund().contains("gehoert"), vergeben.grund());

        assertEquals(Ankunftsbau.Schritt.NICHT, Ankunftsbau.entscheide(flach(62),
                Ankunftshaus.Lage.RASTER, Optional.empty(), 400, 400, bauplan,
                umgebung(false, false), true).schritt());

        var mitKiste = flach(62);
        mitKiste.setze(8, 63, 12, Material.CHEST);
        var kiste = Ankunftsbau.entscheide(mitKiste, Ankunftshaus.Lage.RASTER,
                Optional.empty(), 12, 16, bauplan, FREI, true);
        assertEquals(Ankunftsbau.Schritt.NICHT, kiste.schritt());
        assertTrue(kiste.grund().contains("chest bei 8/63/12"), kiste.grund());
        // Wo nie ein Spieler war, ist es die Kiste eines Dorfes.
        assertEquals(Ankunftsbau.Schritt.SETZEN, Ankunftsbau.entscheide(mitKiste,
                Ankunftshaus.Lage.RASTER, Optional.empty(), 12, 16, bauplan, FREI, false)
                .schritt());

        var huette = flach(62);
        huette.setze(8, 63, 12, Material.OAK_PLANKS);
        huette.marken.add("8/63/12");
        assertEquals(Ankunftsbau.Schritt.NICHT, Ankunftsbau.entscheide(huette,
                Ankunftshaus.Lage.RASTER, Optional.empty(), 12, 16, bauplan, FREI, true)
                .schritt());
        // Eine Marke ueber Luft ist ein laengst abgebauter Block.
        huette.setze(8, 63, 12, Material.AIR);
        assertEquals(Ankunftsbau.Schritt.SETZEN, Ankunftsbau.entscheide(huette,
                Ankunftshaus.Lage.RASTER, Optional.empty(), 12, 16, bauplan, FREI, true)
                .schritt());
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
                () -> Ankunftsbau.entscheide(flach(62), Ankunftshaus.Lage.RASTER,
                        Optional.empty(), 12, 16, plan(Ankunftshaus.MARKSTADT), kaputt, true));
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
