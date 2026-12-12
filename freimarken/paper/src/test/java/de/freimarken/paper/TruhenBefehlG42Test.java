package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Blockbuchwerte;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Blocktat;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rueckweggrenzen;
import de.freimarken.kern.SpeicherBlockbuch;
import de.freimarken.kern.SpeicherTruhenbuch;
import de.freimarken.kern.Truhenzeile;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Instant;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Truhenbuch am Befehl [12.12.2026, G42 Nacharbeit]: Rueckweg ueber
 * {@code /freimarken blockbuch zurueck ... bestaetigen [spieler]} und die Anzeige.
 */
@DisplayName("Truhenbuch am Befehl Bahn G42")
class TruhenBefehlG42Test {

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

    private static Blockbuchwerte werte() {
        return new Blockbuchwerte(30, 500,
                new Blockbuchwerte.Auswahl(EnumSet.of(Blocktat.SETZEN,
                        Blocktat.ABBAUEN), true),
                Map.of(), Set.of("chest"), 6, 10);
    }

    private Befehlsprobe probe() {
        Logger protokoll = Logger.getLogger("Probe");
        BlockBefehle.Namenssuche suche = name -> "Dieb".equalsIgnoreCase(name) ? DIEB : null;
        BlockBefehle lesen = new BlockBefehle(bloecke, werte(),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Sprachprobe.spracheAusDemJar(), (wer, reichweite) -> null, suche,
                kennung -> "Dieb", protokoll, truhen);
        RueckrollBefehle zurueck = new RueckrollBefehle(
                new Rueckrollung(bloecke, Rueckweggrenzen.VORGABE, blockhand, protokoll),
                werte(), Sprachprobe.spracheAusDemJar(), () -> JETZT, protokoll,
                new Truhenrueckweg(truhen, truhenhand, protokoll), suche);
        return new Befehlsprobe(List.of(lesen.blockbuch().then(zurueck.zurueck()).build()));
    }

    private Spielerprobe moderator() {
        return new Spielerprobe("Mod", Spielerprobe.kennungAus(9),
                BlockBefehle.RECHT, RueckrollBefehle.RECHT)
                .inWelt(altfurt)
                .anOrt(new Location(altfurt, 100, 70, 200));
    }

    private void schreibe(String ware, String gestalt, int menge, int sekunden) {
        truhen.schreibe(List.of(Truhenzeile.neu(JETZT.minusSeconds(sekunden), DIEB, TRUHE,
                ware, gestalt, menge)));
    }

    private int offen() {
        return truhen.offene(ALTFURT, new Quader(0, -64, 0, 400, 100, 400),
                JETZT.minusSeconds(7200), JETZT, null, 100).size();
    }

    @Test
    @DisplayName("42g-n1: ohne Spieler geht keine Truhenzeile zurueck, beide werden gemeldet")
    void ohneSpielerNurEinlage() throws CommandSyntaxException {
        inhalt.put("ERDE", 2);
        schreibe("minecraft:diamond", "DIA", -3, 60);
        schreibe("minecraft:dirt", "ERDE", 2, 50);
        Spielerprobe mod = moderator();

        assertEquals(1, probe().tippe(BESTAETIGT, mod));

        assertEquals(2, inhalt.get("ERDE"), "die Einlage bleibt ohne Spieler: " + inhalt);
        assertFalse(inhalt.containsKey("DIA"), "keine Entnahme ohne Spieler: " + inhalt);
        String bild = String.join("|", mod.chatBild());
        assertTrue(bild.contains("0 zurueck"), bild);
        assertTrue(bild.contains("2 Zeilen nur gemeldet"), bild);
        assertEquals(2, offen(), "beide bleiben offen");
    }

    @Test
    @DisplayName("42g-n2: mit Spieler geht die Entnahme genau einmal zurueck")
    void mitSpielerGenauEinmal() throws CommandSyntaxException {
        schreibe("minecraft:diamond", "DIA", -3, 60);
        Befehlsprobe baum = probe();

        assertEquals(1, baum.tippe(BESTAETIGT + " Dieb", moderator()));
        assertEquals(3, inhalt.get("DIA"), inhalt.toString());

        Spielerprobe zweiter = moderator();
        assertEquals(0, baum.tippe(BESTAETIGT + " Dieb", zweiter),
                "der zweite Lauf findet nichts mehr");
        assertEquals(3, inhalt.get("DIA"), "kein Dupe: " + inhalt);
        assertEquals(0, offen());
    }

    @Test
    @DisplayName("42g-n3: ein unbekannter Spieler bricht VOR jedem Lauf ab")
    void unbekannterSpielerTutNichts() throws CommandSyntaxException {
        schreibe("minecraft:dirt", "ERDE", 2, 50);
        inhalt.put("ERDE", 2);
        Spielerprobe mod = moderator();

        assertEquals(0, probe().tippe(BESTAETIGT + " Niemand", mod));

        assertEquals(2, inhalt.get("ERDE"), "nichts genommen: " + inhalt);
        assertEquals(1, offen());
        assertEquals(1, mod.chatBild().size(), mod.chatBild().toString());
    }

    @Test
    @DisplayName("42g-n4: eine unsichere Entnahme geht auch mit Spieler nicht zurueck")
    void unsichereEntnahmeNurGemeldet() throws CommandSyntaxException {
        schreibe(Truhenzeile.unsicher("minecraft:diamond"), "DIA", -3, 60);
        Spielerprobe mod = moderator();

        assertEquals(1, probe().tippe(BESTAETIGT + " Dieb", mod));

        assertFalse(inhalt.containsKey("DIA"), inhalt.toString());
        assertTrue(String.join("|", mod.chatBild()).contains("1 Zeilen nur gemeldet"),
                mod.chatBild().toString());
    }

    @Test
    @DisplayName("42g-n5: Anzeige nach Spieler nennt Truhenzeilen, unsichere kenntlich")
    void anzeigeNachSpieler() throws CommandSyntaxException {
        schreibe("minecraft:diamond", "DIA", -3, 60);
        schreibe(Truhenzeile.unsicher("minecraft:emerald"), "SMA", -1, 50);
        Spielerprobe mod = moderator();

        assertEquals(1, probe().tippe("blockbuch spieler Dieb", mod));

        List<String> bild = mod.chatBild();
        assertEquals(3, bild.size(), bild.toString());
        assertTrue(bild.get(0).contains("2 Eintraege"), bild.get(0));
        String alles = String.join("|", bild);
        assertTrue(alles.contains("-3 minecraft:diamond"), alles);
        assertTrue(alles.contains("-1 minecraft:emerald (unsicher)"), alles);
        assertFalse(alles.contains(Truhenzeile.UNSICHER), "die Marke selbst nie: " + alles);
    }

    @Test
    @DisplayName("42g-n6: Anzeige am Ort zaehlt Truhenzeilen mit und nennt den Spieler")
    void anzeigeAmOrt() {
        List<Truhenzeile> zeilen = List.of(Truhenzeile.neu(JETZT, DIEB, TRUHE,
                "minecraft:dirt", "ERDE", 4));

        List<Component> gebaut = Blocktext.amOrtZeilen(Sprachprobe.spracheAusDemJar(), TRUHE,
                List.of(), zeilen, ZoneId.of("UTC"), kennung -> "Dieb");

        assertEquals(2, gebaut.size());
        String zeile = Sprachprobe.bild(gebaut.get(1));
        assertTrue(zeile.contains("Dieb Behaelter +4 minecraft:dirt"), zeile);
        assertTrue(Sprachprobe.bild(gebaut.get(0)).contains("1 Eintraege"),
                Sprachprobe.bild(gebaut.get(0)));
    }
}
