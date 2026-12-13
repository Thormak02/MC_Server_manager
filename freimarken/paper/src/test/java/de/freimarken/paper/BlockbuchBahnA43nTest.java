package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Blockbuchwerte;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Blocktat;
import de.freimarken.kern.Blockzeile;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rueckrollplan;
import de.freimarken.kern.Rueckweggrenzen;
import de.freimarken.kern.SpeicherBlockbuch;
import de.freimarken.kern.SpeicherTruhenbuch;
import de.freimarken.kern.Truhenzeile;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Blockbuch-Rest, Nacharbeit A43 [12.12.2026]: Schildtexte beim Zurueckrollen (Schritt
 * 117), Truhenbuch in Welten ohne Blockbuch, Trichter und Rahmen/Ruestungsstaender.
 */
@DisplayName("Blockbuch-Rest Bahn A43 Nacharbeit")
class BlockbuchBahnA43nTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final Instant JETZT = Instant.parse("2026-12-12T18:00:00Z");
    private static final UUID DIEB = Spielerprobe.kennungAus(7);
    private static final Blockort TRUHE = new Blockort(ALTFURT, 101, 70, 200);
    private static final String BESTAETIGT =
            "blockbuch zurueck 10 30 bei altfurt 100 70 200 bestaetigen";

    private final SpeicherBlockbuch bloecke = new SpeicherBlockbuch();
    private final SpeicherTruhenbuch truhen = new SpeicherTruhenbuch();
    private final Map<String, Integer> inhalt = new HashMap<>();
    private World altfurt;

    private final Weltgriff griff = new Weltgriff() {
        @Override
        public int unten() {
            return -64;
        }

        @Override
        public int oben(int x, int z) {
            return 64;
        }

        @Override
        public Material bei(int x, int y, int z) {
            return Material.STONE;
        }

        @Override
        public void setze(int x, int y, int z, Material block) {
        }
    };

    private final Truhenrueckweg.Hand truhenhand = new Truhenrueckweg.Hand() {
        @Override
        public boolean lege(Blockort ort, String gestalt, int menge) {
            inhalt.merge(gestalt, menge, Integer::sum);
            return true;
        }

        @Override
        public int nimm(Blockort ort, String gestalt, int menge) {
            int da = inhalt.getOrDefault(gestalt, 0);
            int weg = Math.min(da, menge);
            inhalt.put(gestalt, da - weg);
            return weg;
        }
    };

    private final Rueckrollung.Hand blockhand = new Rueckrollung.Hand() {
        @Override
        public Rueckrollung.Weltlage welt(String getippt) {
            if (getippt != null && (ALTFURT.equalsIgnoreCase(getippt)
                    || "altfurt".equalsIgnoreCase(getippt))) {
                return new Rueckrollung.Weltlage(ALTFURT, -64, 320);
            }
            return null;
        }

        @Override
        public boolean setze(Blockort ort, String zustand) {
            return true;
        }

        @Override
        public List<String> weltnamen() {
            return List.of("altfurt");
        }
    };

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        altfurt = Serverprobe.welt(ALTFURT, griff);
        inhalt.clear();
    }

    /** Werte, in denen altfurt KEINE Bloecke schreibt. */
    private static Blockbuchwerte ausWerte() {
        return new Blockbuchwerte(30, 500,
                new Blockbuchwerte.Auswahl(EnumSet.of(Blocktat.SETZEN,
                        Blocktat.ABBAUEN), true),
                Map.of(ALTFURT, new Blockbuchwerte.Auswahl(Set.of(), false)),
                Set.of("chest"), 6, 10);
    }

    private Befehlsprobe probe() {
        Logger protokoll = Logger.getLogger("Probe");
        BlockBefehle.Namenssuche suche = name -> "Dieb".equalsIgnoreCase(name) ? DIEB : null;
        BlockBefehle lesen = new BlockBefehle(bloecke, ausWerte(),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Sprachprobe.spracheAusDemJar(),
                (wer, reichweite) -> altfurt.getBlockAt(TRUHE.x(), TRUHE.y(), TRUHE.z()),
                suche, kennung -> "Dieb", protokoll, truhen);
        RueckrollBefehle zurueck = new RueckrollBefehle(
                new Rueckrollung(bloecke, Rueckweggrenzen.VORGABE, blockhand, protokoll),
                ausWerte(), Sprachprobe.spracheAusDemJar(), () -> JETZT, protokoll,
                new Truhenrueckweg(truhen, truhenhand, protokoll), suche);
        return new Befehlsprobe(List.of(lesen.blockbuch().then(zurueck.zurueck()).build()));
    }

    private Spielerprobe moderator() {
        return new Spielerprobe("Mod", Spielerprobe.kennungAus(9),
                BlockBefehle.RECHT, RueckrollBefehle.RECHT)
                .inWelt(altfurt)
                .anOrt(new Location(altfurt, 100, 70, 200));
    }

    private void schreibe(String ware, String gestalt, int menge) {
        truhen.schreibe(List.of(Truhenzeile.neu(JETZT.minusSeconds(60), DIEB, TRUHE,
                ware, gestalt, menge)));
    }

    // === (1) Schildtexte =====================================================

    private static Blockwache.Schildtext.Schrift schrift() {
        return new Blockwache.Schildtext.Schrift(
                new Blockwache.Schildtext.Seite("RED", true,
                        List.of("<b>Zu verkaufen</b>", "100;% Mark", "a\nb", "")),
                new Blockwache.Schildtext.Seite("BLACK", false,
                        List.of("", "Gr\u00fc\u00dfe", "", "")),
                true);
    }

    @Test
    @DisplayName("43a-n1: Schildtext geht hin und zurueck - Trennzeichen, Umlaut, Zeilenumbruch")
    void schildtextRundweg() {
        String text = Blockwache.Schildtext.alsText(schrift());

        assertFalse(text.isEmpty());
        assertFalse(text.contains("\n"), "eine Zeile in der Spalte: " + text);
        assertEquals(schrift(), Blockwache.Schildtext.aus(text));
    }

    @Test
    @DisplayName("43a-n2: leeres Schild und Ueberlaenge werden leer, Fremdtext ist kein Schild")
    void schildtextGrenzen() {
        Blockwache.Schildtext.Seite leer = new Blockwache.Schildtext.Seite(null, false,
                List.of());
        assertEquals("", Blockwache.Schildtext.alsText(
                new Blockwache.Schildtext.Schrift(leer, leer, false)));
        String lang = "x".repeat(Blockwache.Schildtext.HOECHSTENS);
        assertEquals("", Blockwache.Schildtext.alsText(new Blockwache.Schildtext.Schrift(
                new Blockwache.Schildtext.Seite("BLACK", false, List.of(lang)), leer,
                false)));
        assertNull(Blockwache.Schildtext.aus("minecraft:oak_sign"));
        assertNull(Blockwache.Schildtext.aus("s0;a;b"));
        assertNull(Blockwache.Schildtext.aus(""));
    }

    @Test
    @DisplayName("43a-n3: Rueckweg schreibt den Schildtext aus DERSELBEN Zeile; beschriftet"
            + " ist nicht leer, ohne Text bleibt es leer, Wegnehmen traegt nie Text")
    void rueckwegBeschriftet() {
        String welt = ALTFURT;
        SpeicherBlockbuch buch = new SpeicherBlockbuch();
        Blockort mitText = new Blockort(welt, 1, 70, 1);
        Blockort ohneText = new Blockort(welt, 2, 70, 1);
        String text = Blockwache.Schildtext.alsText(schrift());
        buch.schreibe(List.of(
                Blockzeile.neu(JETZT.minusSeconds(60), DIEB, mitText, Blocktat.ABBAUEN,
                        true, "oak_sign", "minecraft:oak_sign[rotation=0]").mitSchild(text),
                Blockzeile.neu(JETZT.minusSeconds(60), DIEB, ohneText, Blocktat.ABBAUEN,
                        true, "oak_sign", "minecraft:oak_sign[rotation=0]")));
        Map<Blockort, String> beschriftet = new HashMap<>();
        Rueckrollung.Hand hand = new Rueckrollung.Hand() {
            @Override
            public Rueckrollung.Weltlage welt(String getippt) {
                return new Rueckrollung.Weltlage(welt, -64, 320);
            }

            @Override
            public boolean setze(Blockort ort, String zustand) {
                return true;
            }

            @Override
            public List<String> weltnamen() {
                return List.of("altfurt");
            }

            @Override
            public boolean ohneInhalt(Blockort ort) {
                return true;
            }

            @Override
            public boolean beschrifte(Blockort ort, String schild) {
                beschriftet.put(ort, schild);
                return true;
            }
        };
        Rueckrollung rollung = new Rueckrollung(buch, Rueckweggrenzen.VORGABE, hand,
                Logger.getAnonymousLogger());
        Rueckrollung.Lauf lauf = rollung.fuehre(rollung.schau(new Quader(0, -64, 0, 10,
                320, 10), welt, JETZT.minusSeconds(3600), JETZT), welt, "Mod");

        assertEquals(2, lauf.gesetzt());
        assertEquals(Map.of(mitText, text), beschriftet);
        assertEquals(1, lauf.ohneInhalt(), "nur das Schild ohne gemerkten Text ist leer");
        assertEquals("", new Rueckrollplan.Setzung(mitText, Rueckrollplan.LUFT, true, text)
                .schild(), "eine Wegnahme schreibt nie einen Text");
    }

    @Test
    @DisplayName("43a-n4: Verdrahtung - Erfassen nur bei gelungener Tat ausser Setzen,"
            + " Bukkit-Hand schreibt ueber Schildtext")
    void schildVerdrahtet() throws Exception {
        String wache = Files.readString(quelle("Blockwache.java"));
        assertTrue(wache.contains("gelungen && tat != Blocktat.SETZEN ? Schildtext.vonBlock(block)"),
                "Erfassen am einen Hals");
        assertTrue(wache.contains("tat, gelungen, name, vorzustand).mitSchild(schild));"),
                "die Zeile traegt den Text");
        String rollung = Files.readString(quelle("Rueckrollung.java"));
        assertTrue(rollung.contains("Blockwache.Schildtext.schreibe("), "Bukkit-Hand");
    }

    // === (8) Truhenbuch in Welten ohne Blockbuch ==============================

    @Test
    @DisplayName("43a-n5: Anzeige am Ort in AUS-Welt - AUS-Satz UND Truhenzeilen")
    void ausWeltZeigtTruhen() throws CommandSyntaxException {
        schreibe("minecraft:diamond", "DIA", -3);
        Spielerprobe mod = moderator();

        assertEquals(1, probe().tippe("blockbuch", mod));

        String bild = String.join("|", mod.chatBild());
        assertTrue(bild.contains("schreibt das Blockbuch nichts"), bild);
        assertTrue(bild.contains("-3 minecraft:diamond"), bild);
    }

    @Test
    @DisplayName("43a-n6: Anzeige am Ort in AUS-Welt ohne Truhenzeilen - nur AUS, nie leer")
    void ausWeltOhneTruhen() throws CommandSyntaxException {
        Spielerprobe mod = moderator();

        assertEquals(0, probe().tippe("blockbuch", mod));

        List<String> bild = mod.chatBild();
        assertEquals(1, bild.size(), bild.toString());
        assertTrue(bild.get(0).contains("schreibt das Blockbuch nichts"), bild.get(0));
    }

    @Test
    @DisplayName("43a-n7: Truhen-Rueckweg laeuft in AUS-Welt, genau einmal")
    void ausWeltRolltTruhen() throws CommandSyntaxException {
        schreibe("minecraft:diamond", "DIA", -3);
        Befehlsprobe baum = probe();
        Spielerprobe mod = moderator();

        assertEquals(1, baum.tippe(BESTAETIGT + " Dieb", mod));

        assertEquals(3, inhalt.get("DIA"), inhalt.toString());
        assertTrue(String.join("|", mod.chatBild()).contains("schreibt das Blockbuch nichts"),
                mod.chatBild().toString());
        assertEquals(0, baum.tippe(BESTAETIGT + " Dieb", moderator()), "zweiter Lauf leer");
        assertEquals(3, inhalt.get("DIA"), "kein Dupe: " + inhalt);
    }

    @Test
    @DisplayName("43a-n8: AUS-Welt - Riegel gelten weiter (Radius), Vorschau nennt die"
            + " Bestaetigung")
    void ausWeltRiegelUndVorschau() throws CommandSyntaxException {
        schreibe("minecraft:diamond", "DIA", -3);
        Spielerprobe weit = moderator();

        assertEquals(0, probe().tippe(
                "blockbuch zurueck 99999 30 bei altfurt 100 70 200 bestaetigen Dieb", weit));

        assertFalse(inhalt.containsKey("DIA"), inhalt.toString());
        assertFalse(String.join("|", weit.chatBild()).contains("schreibt das Blockbuch"),
                "der Riegel kommt vor AUS: " + weit.chatBild());
        Spielerprobe schau = moderator();
        assertEquals(0, probe().tippe("blockbuch zurueck 10 30 bei altfurt 100 70 200",
                schau));
        String bild = String.join("|", schau.chatBild());
        assertTrue(bild.contains("schreibt das Blockbuch nichts"), bild);
        assertTrue(bild.contains("bestaetigen"), "die Bestaetigungszeile: " + bild);
    }

    // === (2) Trichter und (7) Rahmen ==========================================

    @Test
    @DisplayName("43a-n9: Trichter-Verdrahtung - nur Saugen aus Lagerbehaeltern, Fenster am"
            + " Takt und beim Abschalten, Zeilen unsicher mit Taeter NIEMAND")
    void trichterVerdrahtet() throws Exception {
        String wache = Files.readString(quelle("Behaelterwache.java"));
        assertTrue(wache.contains("if (buch.trichterAn()) {\n            saugt(ereignis);"),
                "VOR dem offen-Rueckweg");
        assertTrue(wache.contains("ereignis.getInitiator() != ziel || ziel.getType() != InventoryType.HOPPER"));
        assertTrue(wache.contains("if (!LAGER.contains(quelle.getType().name())) {"));
        assertEquals(Set.of("CHEST", "BARREL", "SHULKER_BOX"), Behaelterwache.LAGER);
        String takt = Files.readString(quelle("Blockwache.java"));
        assertTrue(takt.contains("buch.schliesseTrichter(uhr.instant(), false);\n        buch.gibAb();"),
                "am Takt");
        assertTrue(takt.contains("buch.schliesseTrichter(uhr.instant(), true);"),
                "beim Abschalten");
        String buch = Files.readString(quelle("Blockbuch.java"));
        assertTrue(buch.contains("Blockzeile.NIEMAND, eintrag.getKey().ort(),\n"
                + "                    Truhenzeile.unsicher(TRICHTER"), buch.length() + "");
        String plugin = Files.readString(quelle("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("buch.trichterSekunden(gelesen.trichterSekunden());"));
    }

    @Test
    @DisplayName("43a-n10: Trichterfenster wird aus der Datei gelesen, 0 erlaubt, Ueberlauf"
            + " abgewiesen")
    void trichterFensterGelesen() {
        org.bukkit.configuration.file.YamlConfiguration datei =
                new org.bukkit.configuration.file.YamlConfiguration();
        datei.set("blockbuch.trichter-sammeln-sekunden", 0);
        assertEquals(0, Blockbuchliste.ausKonfiguration(datei, Set.of(), name -> name)
                .trichterSekunden());
        datei.set("blockbuch.trichter-sammeln-sekunden", 120);
        assertEquals(120, Blockbuchliste.ausKonfiguration(datei, Set.of(), name -> name)
                .trichterSekunden());
        datei.set("blockbuch.trichter-sammeln-sekunden", 99999);
        var gelesen = Blockbuchliste.ausKonfiguration(datei, Set.of(), name -> name);
        assertEquals(Blockbuch.VORGABE_TRICHTER_SEKUNDEN, gelesen.trichterSekunden());
        assertFalse(gelesen.klagen().isEmpty(), "der Ueberlauf wird beklagt");
    }

    @Test
    @DisplayName("43a-n11: Rahmen und Ruestungsstaender - alle vier Wege, immer unsicher,"
            + " kein Rueckweg")
    void rahmenVerdrahtet() throws Exception {
        String wache = Files.readString(quelle("Behaelterwache.java"));
        List<String> fehlt = new ArrayList<>();
        for (String muss : List.of("void beimRahmenschlag(EntityDamageByEntityEvent",
                "void beimAbhaengen(HangingBreakByEntityEvent",
                "void beimStaendergriff(PlayerArmorStandManipulateEvent",
                "void beimStaenderende(EntityDeathEvent",
                "Truhenzeile.unsicher(ware.getType().getKey().toString()), gestalt(ware),")) {
            if (!wache.contains(muss)) {
                fehlt.add(muss);
            }
        }
        assertEquals(List.of(), fehlt);
        int monitor = wache.split("@EventHandler\\(priority = EventPriority.MONITOR,"
                + " ignoreCancelled = true\\)\n    void beim(Rahmenschlag|Abhaengen|"
                + "Staendergriff|Staenderende)", -1).length - 1;
        assertEquals(4, monitor, "alle vier auf MONITOR mit ignoreCancelled");
    }

    @Test
    @DisplayName("43a-n12: Trichter zaehlt nur, was er aufnimmt - der Riegel steht vor"
            + " sammleTrichter, ein voller Trichter erzeugt keine Entnahme")
    void trichterZaehltNurAufgenommenes() throws Exception {
        String wache = Files.readString(quelle("Behaelterwache.java"));
        int riegel = wache.indexOf("if (!nimmtAuf(ziel.getStorageContents(), ware)) {\n"
                + "            return;\n        }");
        int zaehlen = wache.indexOf("buch.sammleTrichter(");
        assertTrue(riegel > 0 && riegel < zaehlen, "Riegel VOR dem Zaehlen");
        assertTrue(wache.contains("block.getX(), block.getY(), block.getZ()), ware);"),
                "dieselbe Kopie, die geprueft wurde");
        String saugt = wache.substring(wache.indexOf("private void saugt("),
                wache.indexOf("static boolean nimmtAuf("));
        assertEquals(1, saugt.split("ereignis\\.getItem\\(\\)", -1).length - 1,
                "getItem nur einmal");
        String pruefung = wache.substring(wache.indexOf("static boolean nimmtAuf("),
                wache.indexOf("static final Set<String> LAGER"));
        assertTrue(pruefung.contains("platz == null || platz.getType().isAir()"));
        assertTrue(pruefung.contains("platz.getAmount() < platz.getMaxStackSize()"
                + " && platz.isSimilar(ware)"));
        assertTrue(Behaelterwache.nimmtAuf(new org.bukkit.inventory.ItemStack[5], null),
                "leere Plaetze nehmen auf");
        assertFalse(Behaelterwache.nimmtAuf(new org.bukkit.inventory.ItemStack[0], null),
                "ohne Platz nichts");
    }

    @Test
    @DisplayName("43a-n13: Trichterzeilen verdraengen die Diebstahlzeile nicht aus der"
            + " Anzeige am Ort - eigene Grenze je Art")
    void trichterVerdraengtDiebNicht() throws Exception {
        Blockort truhe = new Blockort("freimarken:altfurt", 5, -60, 7);
        Instant t0 = Instant.parse("2026-12-12T10:00:00Z");
        UUID dieb = new UUID(0L, 7L);
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        List<Truhenzeile> neu = new ArrayList<>();
        neu.add(Truhenzeile.neu(t0, dieb, truhe, "minecraft:diamond", "R0VTVEFMVA==", -64));
        for (int i = 0; i < 10; i++) {
            neu.add(Truhenzeile.neu(t0.plusSeconds(60L * (i + 1)), Blockzeile.NIEMAND, truhe,
                    Truhenzeile.unsicher("trichter/minecraft:cobblestone"), "R0VTVEFMVA==", -40));
        }
        buch.schreibe(neu);
        List<Truhenzeile> gezeigt = Behaelterwache.getrennt(
                List.of(buch.amOrt(truhe, 10, false)), List.of(buch.amOrt(truhe, 10, true)),
                10);
        assertEquals(11, gezeigt.size());
        assertEquals(dieb, gezeigt.get(10).spieler(), "Dieb sichtbar, als aelteste zuletzt");
        assertEquals(Blockzeile.NIEMAND, gezeigt.get(0).spieler(), "neueste zuerst");
        String befehle = Files.readString(quelle("BlockBefehle.java"));
        assertTrue(befehle.contains("truhen.amOrt(truhenort,\n"
                + "                        werte.zeilenJeAbfrage(), ohneTaeter)"));
        assertTrue(befehle.contains("Behaelterwache.getrennt(spielerTeile,"));
        assertFalse(befehle.contains("Behaelterwache.zusammen(teile,"),
                "keine gemeinsame Grenze mehr");
    }

    private static Path quelle(String datei) {
        Path hier = Path.of("").toAbsolutePath();
        for (Path p = hier; p != null; p = p.getParent()) {
            Path v = p.resolve("src/main/java/de/freimarken/paper").resolve(datei);
            if (Files.isRegularFile(v)) {
                return v;
            }
            v = p.resolve("paper/src/main/java/de/freimarken/paper").resolve(datei);
            if (Files.isRegularFile(v)) {
                return v;
            }
        }
        throw new AssertionError(datei + " nicht gefunden");
    }
}
