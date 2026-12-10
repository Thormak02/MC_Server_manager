package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.SpeicherGedenken;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Die Statue spielbar [09.12.2026, D15]: Vorlagen aus der config mit Pruefung der Datei,
 * die Drehrechnung, Bauen und Raeumen hinter der Naht, die Seiten und die Inschrift.
 *
 * <p>In den Klage-Proben ist jeweils NUR die gepruefte Sache falsch (Datei da, Groesse gut,
 * Vorname gut) - sonst klagte ein anderer Riegel, und die Probe bliebe ohne den Riegel gruen.
 */
class GedenkBahnDStatuenbauTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    private static final long PREIS = 750_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));

    @TempDir
    Path tmp;

    private Path ordner;
    private SpeicherKasse kasse;
    private AtomicReference<Gedenkwerte> werte;
    private Gedenkbuch buch;
    /** Was die Naht sah, in der Reihenfolge der Aufrufe. */
    private final List<String> naht = new ArrayList<>();

    @BeforeEach
    void frisch() throws IOException {
        ordner = Files.createDirectories(tmp.resolve("statuen"));
        Files.writeString(ordner.resolve("statue_wilhelm.nbt"), "x");
        Files.writeString(ordner.resolve("statue_breit.nbt"), "x");
        Files.writeString(tmp.resolve("x.nbt"), "x");
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        werte = new AtomicReference<>(new Gedenkwerte(true, 50_000L, true, true, List.of(),
                PREIS, List.of("s1"), List.of("wilhelm")));
        buch = new Gedenkbuch(new SpeicherGedenken(), werte::get, kasse, new Speicherzug());
        naht.clear();
    }

    /** Die Attrappe des StructureManagers: "breit" ist 8 breit, alles andere 7x12x7. */
    private static final Function<Path, int[]> MASSE = datei ->
            datei.getFileName().toString().contains("breit") ? new int[] {8, 12, 7}
                    : new int[] {7, 12, 7};

    private Map<String, Statuenbau.Vorlage> lies(String vorlagen, List<String> klagen) {
        YamlConfiguration c = YamlConfiguration.loadConfiguration(new StringReader(
                "gedenken:\n  vorlagen:\n" + vorlagen));
        return Gedenkliste.vorlagen(c, ordner, MASSE, klagen);
    }

    private final Statuenbau.Setzer attrappe = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
            naht.add("setze " + datei.getFileName() + " " + s);
        }

        @Override
        public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
            naht.add("leere " + x0 + "," + y0 + "," + z0 + " .. " + x1 + "," + y1 + "," + z1);
        }
    };

    private Statuenbau bau() {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                ordner.resolve("statue_wilhelm.nbt")));
        return new Statuenbau(v, Map.of("s1", S1), attrappe, null);
    }

    private Gedenkseiten seiten(Statuenbau s) {
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> true,
                wer -> "Anna", () -> T0, null);
        g.gibStatuen(s);
        return g;
    }

    @Test
    @DisplayName("31na-47 - Vorlage mit Vorname Konrad: Klage, faellt weg; Wilhelm bleibt")
    void konradKlagt() {
        List<String> klagen = new ArrayList<>();
        Map<String, Statuenbau.Vorlage> v = lies("""
                    konrad: { datei: statue_wilhelm, figur: "Konrad der Kaufherr" }
                    wilhelm: { datei: statue_wilhelm, figur: "Wilhelm der Seefahrer" }
                """, klagen);
        assertEquals(List.of("wilhelm"), List.copyOf(v.keySet()));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("gedenken.vorlagen.konrad.figur \"Konrad der"
                + " Kaufherr\" - eine Figur heisst Friedrich, Wilhelm oder Johann"), klagen.get(0));
        assertEquals("Wilhelm der Seefahrer", v.get("wilhelm").figur());
    }

    @Test
    @DisplayName("31na-48 - Datei fehlt unter statuen/: Klage, die Vorlage faellt weg")
    void dateiFehlt() {
        List<String> klagen = new ArrayList<>();
        Map<String, Statuenbau.Vorlage> v = lies("""
                    johann: { datei: statue_johann, figur: "Johann der Bergmann" }
                """, klagen);
        assertTrue(v.isEmpty());
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).contains("statue_johann.nbt fehlt (Installer)"), klagen.get(0));
    }

    @Test
    @DisplayName("31na-49 - Groesse AUS DER DATEI 8x12x7: Klage, die Vorlage faellt weg")
    void zuBreit() {
        List<String> klagen = new ArrayList<>();
        Map<String, Statuenbau.Vorlage> v = lies("""
                    wilhelm: { datei: statue_breit, figur: "Wilhelm der Breite" }
                """, klagen);
        assertTrue(v.isEmpty());
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).contains("ist 8x12x7 gross - hoechstens 7x12x7"), klagen.get(0));
    }

    @Test
    @DisplayName("31na-50 - Datei \"../x\" verlaesst den Ordner: Klage (x.nbt liegt daneben)")
    void pfadVerlaesstDenOrdner() {
        List<String> klagen = new ArrayList<>();
        Map<String, Statuenbau.Vorlage> v = lies("""
                    wilhelm: { datei: "../x", figur: "Wilhelm der Wanderer" }
                """, klagen);
        assertTrue(v.isEmpty(), "x.nbt liegt AUSSERHALB von statuen/ - nie gesetzt");
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("gedenken.vorlagen.wilhelm.datei \"../x\" verlaesst"
                + " den Ordner"), klagen.get(0));
    }

    @Test
    @DisplayName("31na-51 - Jar-Vorgabe vorlagen: {} klagt nicht; die Statue bleibt \"kommt bald\"")
    void ohneVorlageKommtBald() {
        List<String> klagen = new ArrayList<>();
        YamlConfiguration c = YamlConfiguration.loadConfiguration(new StringReader(
                "gedenken:\n  vorlagen: {}\n"));
        Map<String, Statuenbau.Vorlage> v = Gedenkliste.vorlagen(c, ordner, MASSE, klagen);
        assertTrue(v.isEmpty() && klagen.isEmpty(), klagen.toString());
        Statuenbau leer = new Statuenbau(v, Map.of("s1", S1), attrappe, null);
        assertFalse(leer.offen());
        Gedenkseiten g = seiten(leer);
        Menuetafel.Eintrag knopf = g.knoepfe(false).stream()
                .filter(e -> e.fach() == Gedenkseiten.FACH_STATUE).findFirst().orElseThrow();
        assertEquals(GedenkSatz.KNOPF_STATUE_BALD, knopf.erklaerung());
        assertEquals(new Menuetafel.Ziel.Nichts(), knopf.ziel());
        // Mit Vorlage fuehrt derselbe Knopf zur Vorlagen-Seite.
        Menuetafel.Eintrag offen = seiten(bau()).knoepfe(false).stream()
                .filter(e -> e.fach() == Gedenkseiten.FACH_STATUE).findFirst().orElseThrow();
        assertEquals(new Menuetafel.Ziel.Seite(Gedenkseiten.STATUE), offen.ziel());
    }

    /** Dreht eine Zelle wie Minecraft um den Setzpunkt (unabhaengig von Statuenbau). */
    private static int[] dreheWieMinecraft(String drehung, int dx, int dz) {
        return switch (drehung) {
            case "NONE" -> new int[] {dx, dz};
            case "CLOCKWISE_90" -> new int[] {-dz, dx};
            case "CLOCKWISE_180" -> new int[] {-dx, -dz};
            case "COUNTERCLOCKWISE_90" -> new int[] {dz, -dx};
            default -> throw new AssertionError(drehung);
        };
    }

    @Test
    @DisplayName("31na-52 - Drehung 0/90/180/270: Wirkdrehung + 180, die Mitte faellt auf ort")
    void drehungen() {
        Map<Integer, String> erwartet = Map.of(180, "NONE", 0, "CLOCKWISE_180",
                270, "CLOCKWISE_90", 90, "COUNTERCLOCKWISE_90");
        for (int drehung : List.of(0, 90, 180, 270)) {
            Statuenbau.Setzung s = Statuenbau.setzung(20, -51, -30, drehung);
            assertEquals(erwartet.get(drehung), s.drehung(), "drehung " + drehung);
            int minX = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE;
            int maxZ = Integer.MIN_VALUE;
            for (int dx = 0; dx < Statuenbau.BREITE; dx++) {
                for (int dz = 0; dz < Statuenbau.TIEFE; dz++) {
                    int[] d = dreheWieMinecraft(s.drehung(), dx, dz);
                    minX = Math.min(minX, s.x() + d[0]);
                    maxX = Math.max(maxX, s.x() + d[0]);
                    minZ = Math.min(minZ, s.z() + d[1]);
                    maxZ = Math.max(maxZ, s.z() + d[1]);
                }
            }
            assertEquals(List.of(17, 23, -33, -27), List.of(minX, maxX, minZ, maxZ),
                    "Quader um ort bei drehung " + drehung);
            assertEquals(-51, s.y());
        }
    }

    @Test
    @DisplayName("31na-53 - config-altfurt: s1 drehung 180 -> NONE (5,-51,-82); s3 drehung 0"
            + " -> CLOCKWISE_180 (11,-51,-69)")
    void altfurt() {
        assertEquals(new Statuenbau.Setzung(5, -51, -82, "NONE"),
                Statuenbau.setzung(8, -51, -79, 180));
        assertEquals(new Statuenbau.Setzung(11, -51, -69, "CLOCKWISE_180"),
                Statuenbau.setzung(8, -51, -72, 0));
    }

    private long beantragt(Gedenkseiten g) {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertNull(g.merkeStatue(ANNA, "wilhelm"));
        assertEquals(GedenkSatz.BEANTRAGT, g.bestaetige(ANNA).satz());
        return buch.antraege().get(0).id();
    }

    @Test
    @DisplayName("31na-54 - Freigeben setzt die Datei am Setzpunkt, Entfernen leert den Quader")
    void freigebenUndEntfernen() {
        Gedenkseiten g = seiten(bau());
        long nr = beantragt(g);
        assertEquals(GedenkSatz.FREIGEGEBEN, g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr,
                null).satz());
        assertEquals(List.of("setze statue_wilhelm.nbt Setzung[x=5, y=-51, z=-82,"
                + " drehung=NONE]"), naht);
        naht.clear();
        assertEquals(GedenkSatz.STATUE_TEAM_ENTFERNT, g.teamTat(TEAM, true,
                Gedenkseiten.ENTFERNEN, nr, null).satz());
        assertEquals(List.of("leere 5,-51,-82 .. 11,-40,-76"), naht);
        naht.clear();
        assertEquals(GedenkSatz.SCHON_ENTSCHIEDEN, g.teamTat(TEAM, true,
                Gedenkseiten.ENTFERNEN, nr, null).satz());
        assertTrue(naht.isEmpty(), "ein zweites Entfernen raeumt nichts");
    }

    @Test
    @DisplayName("31na-55 - Inschrift traegt die config-Figur und den Stifter, nie den Text")
    void inschrift() {
        Gedenkablage.Eintrag e = new Gedenkablage.Eintrag(1L, Gedenkwerte.STATUE, ANNA,
                "wilhelm", "", PREIS, "s1", Gedenkablage.STEHT, false, T0, T0, TEAM);
        String text = Gedenktafel.inschrift(SPRACHE, e, "Anna", bau().figur("wilhelm"),
                ZoneOffset.UTC).stream().map(Sprachprobe::nurText)
                .collect(Collectors.joining("\n"));
        assertEquals("Wilhelm der Seefahrer\ngestiftet von Anna, Dezember 2026", text);
    }

    @Test
    @DisplayName("31na-56 - Statue: Preisabweichung fuehrt zu einer neuen Ja-Seite, nichts gebucht")
    void preisabweichung() {
        Gedenkseiten g = seiten(bau());
        kasse.gutschreiben(ANNA, 2 * PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertNull(g.merkeStatue(ANNA, "wilhelm"));
        assertEquals(new Gedenkseiten.Angebot("Wilhelm der Seefahrer", PREIS, "wilhelm"),
                g.gemerkt(ANNA).orElseThrow());
        werte.set(new Gedenkwerte(true, 50_000L, true, true, List.of(), 800_000L,
                List.of("s1"), List.of("wilhelm")));
        assertTrue(g.bestaetige(ANNA).neueSeite());
        assertEquals(2 * PREIS, kasse.guthaben(ANNA));
        assertTrue(buch.antraege().isEmpty());
        assertEquals(GedenkSatz.BEANTRAGT, g.bestaetige(ANNA).satz());
        assertEquals(2 * PREIS - 800_000L, kasse.guthaben(ANNA));
        assertEquals("wilhelm", buch.antraege().get(0).vorlage());
    }

    @Test
    @DisplayName("31na-57 - Die Antraege-Seite zeigt Tafel UND Statue (Art im Knopf)")
    void beideArten() {
        werte.set(new Gedenkwerte(true, 50_000L, true, true, List.of("t1"), PREIS,
                List.of("s1"), List.of("wilhelm")));
        Gedenkseiten g = seiten(bau());
        kasse.gutschreiben(ANNA, 50_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        buch.stifte(ANNA, "Von Anna", 50_000L, T0);
        beantragt(g);
        assertEquals(List.of(Gedenkwerte.TAFEL, Gedenkwerte.STATUE),
                buch.antraege().stream().map(Gedenkablage.Eintrag::art).toList());
        List<String> dinge = g.teamSeite("Verwalter").eintraege().stream()
                .filter(e -> e.name() == GedenkSatz.ANTRAG_NAME)
                .map(Menuetafel.Eintrag::gegenstand).toList();
        assertEquals(List.of("paper", "armor_stand"), dinge);
    }

    @Test
    @DisplayName("31na-58 - Neuladen behaelt die Vorlagen vom Start; statue-preis hat seine Zeile")
    void neuladen() {
        Gedenkwerte start = werte.get();
        Gedenkwerte neu = new Gedenkwerte(true, 50_000L, true, true, List.of(), 900_000L,
                List.of(), List.of()).mitBauseite(start);
        assertEquals(List.of("wilhelm"), neu.vorlagen());
        assertEquals(List.of("gedenken.statue-preis: 750000 -> 900000"),
                Gedenkliste.neuladezeilen(start, neu));
    }
}
