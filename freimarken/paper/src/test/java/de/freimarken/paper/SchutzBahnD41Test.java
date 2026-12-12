package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Adressablage;
import de.freimarken.kern.Adresshash;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Blocktat;
import de.freimarken.kern.Blockzeile;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rueckweggrenzen;
import de.freimarken.kern.SpeicherBlockbuch;
import de.freimarken.kern.SpeicherAdressen;
import de.freimarken.kern.Zweitkontenwerte;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Schutz-Rest [D41]: Zweitkonten bei langem Bann, leere Behaelter beim Zurueckrollen. */
class SchutzBahnD41Test {

    private static Sprache sprache;
    private static final UUID ANNA = Spielerprobe.kennungAus(4101);
    private static final UUID BERT = Spielerprobe.kennungAus(4102);
    private static final byte[] SALZ = new byte[32];
    private static final Instant JETZT = Instant.parse("2026-12-12T10:00:00Z");

    @BeforeAll
    static void laden() {
        sprache = Sprachprobe.spracheAusDemJar();
    }

    @Test
    @DisplayName("41d-1 Zweitkonten: ein Gebannter frischt nur seinen vorhandenen Eintrag"
            + " auf, eine neue Adresse wird nicht gemerkt, kein Hinweis ans Team")
    void gebannterFrischtNurAuf() throws Exception {
        SpeicherAdressen ablage = new SpeicherAdressen();
        List<Component> team = new ArrayList<>();
        Spielerprobe mod = new Spielerprobe("Mod", Spielerprobe.kennungAus(4109),
                Zweitkontenwache.RECHT).schreibtNach(team);
        List<Runnable> spaeter = new ArrayList<>();
        Instant[] uhr = {JETZT.minusSeconds(40L * 86_400)};
        Zweitkontenwache w = new Zweitkontenwache(() -> ablage,
                () -> Zweitkontenwerte.VORGABE, () -> SALZ, sprache,
                Logger.getAnonymousLogger(), spaeter::add, () -> List.of(mod.spieler()),
                u -> u.equals(ANNA) ? "Anna" : "Bert", () -> uhr[0]);
        InetAddress alt = InetAddress.getByName("198.51.100.41");
        InetAddress neu = InetAddress.getByName("203.0.113.41");
        String hashAlt = Adresshash.von(SALZ, alt);
        String hashNeu = Adresshash.von(SALZ, neu);
        w.angemeldet(ANNA, "Anna", alt);
        spaeter.forEach(Runnable::run);
        spaeter.clear();
        // 40 Tage spaeter, gebannt: Die alte Adresse wird aufgefrischt, die neue nicht.
        uhr[0] = JETZT;
        w.abgewiesen(ANNA, "Anna", alt);
        w.abgewiesen(ANNA, "Anna", neu);
        assertEquals(2, spaeter.size(), "auch das Auffrischen laeuft im Hauptfaden");
        spaeter.forEach(Runnable::run);
        spaeter.clear();
        assertEquals(0, team.size(), "ein abgewiesener Gebannter loest keinen Hinweis aus");
        // Die Loeschfrist (30 Tage) nimmt den aufgefrischten Eintrag nicht.
        assertEquals(0, w.raeumeAuf());
        ablage.merke(hashAlt, BERT, JETZT);
        assertEquals(List.of(new Adressablage.Eintrag(ANNA, JETZT)), ablage.teilen(BERT));
        // Die neue Adresse des Gebannten wurde nie angelegt.
        ablage.merke(hashNeu, BERT, JETZT);
        assertEquals(1, ablage.teilen(BERT).size());
    }

    @Test
    @DisplayName("41d-2 Zweitkonten: beimAnmelden schickt KICK_BANNED an abgewiesen, ALLOWED"
            + " an angemeldet, alles andere nirgends hin")
    void verdrahtet() throws Exception {
        String w = Files.readString(quelle("Zweitkontenwache.java"));
        int ab = w.indexOf("public void beimAnmelden(");
        String rumpf = w.substring(ab, w.indexOf("\n    }\n", ab));
        assertTrue(rumpf.contains("Result.ALLOWED) {\n            angemeldet("), rumpf);
        assertTrue(rumpf.contains("Result.KICK_BANNED) {\n            abgewiesen("), rumpf);
        assertEquals(2, rumpf.split("Result[.]", -1).length - 1, rumpf);
        int fr = w.indexOf("void abgewiesen(");
        String abw = w.substring(fr, w.indexOf("\n    }\n", fr));
        assertTrue(abw.contains(".frische(hash, wer, uhr.get())"), abw);
        assertTrue(!abw.contains(".merke("), abw);
    }

    @Test
    @DisplayName("41d-3 Zurueckrollen: hergestellte Behaelter und Schilder werden als leer"
            + " gezaehlt und genannt, weggenommene nie; ohne sie keine Zeile")
    void leereBehaelterWerdenGenannt() {
        String welt = "freimarken:altfurt";
        SpeicherBlockbuch buch = new SpeicherBlockbuch();
        Blockort truhe = new Blockort(welt, 1, 70, 1);
        Blockort schild = new Blockort(welt, 2, 70, 1);
        Blockort stamm = new Blockort(welt, 3, 70, 1);
        Blockort gesetzt = new Blockort(welt, 4, 70, 1);
        buch.schreibe(List.of(
                Blockzeile.neu(JETZT.minusSeconds(60), BERT, truhe, Blocktat.ABBAUEN, true,
                        "chest", "minecraft:chest[facing=north,type=single,waterlogged=false]"),
                Blockzeile.neu(JETZT.minusSeconds(60), BERT, schild, Blocktat.ABBAUEN, true,
                        "oak_sign", "minecraft:oak_sign[rotation=0,waterlogged=false]"),
                Blockzeile.neu(JETZT.minusSeconds(60), BERT, stamm, Blocktat.ABBAUEN, true,
                        "oak_log", "minecraft:oak_log[axis=y]"),
                Blockzeile.neu(JETZT.minusSeconds(60), BERT, gesetzt, Blocktat.SETZEN, true,
                        "chest", "minecraft:air")));
        List<Blockort> gefragt = new ArrayList<>();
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
                gefragt.add(ort);
                // Der Server sagt "Behaelter" auch fuer die weggenommene Truhe - gezaehlt
                // werden darf sie trotzdem nicht, sie kommt ja gar nicht zurueck.
                return ort.equals(truhe) || ort.equals(schild) || ort.equals(gesetzt);
            }
        };
        Rueckrollung rollung = new Rueckrollung(buch, Rueckweggrenzen.VORGABE, hand,
                Logger.getAnonymousLogger());
        Rueckrollung.Schau schau = rollung.schau(new Quader(0, -64, 0, 10, 320, 10), welt,
                JETZT.minusSeconds(3600), JETZT);
        Rueckrollung.Lauf lauf = rollung.fuehre(schau, welt, "Mod");
        assertEquals(4, lauf.gesetzt());
        assertEquals(2, lauf.ohneInhalt());
        assertTrue(!gefragt.contains(gesetzt), "eine weggenommene Stelle wird nicht gefragt");
        String bild = Sprachprobe.bild(Blocktext.laufZeilen(sprache, lauf));
        assertTrue(bild.contains("Leer zurueck: 2"), bild);
        String ohne = Sprachprobe.bild(Blocktext.laufZeilen(sprache,
                new Rueckrollung.Lauf(3, 0, 3, 0)));
        assertTrue(!ohne.contains("Leer zurueck"), ohne);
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
