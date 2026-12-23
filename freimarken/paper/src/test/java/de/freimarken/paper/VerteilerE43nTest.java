package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Grundstueck;
import de.freimarken.kern.Grundstuecksattrappe;
import de.freimarken.kern.Lagerattrappe;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Art;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtfeldplan;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zellquader;
import de.freimarken.kern.Zustand;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Proben 43e-n: der Verteiler auf dem Ankunftsfeld der Freistaedte. */
class VerteilerE43nTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    private static Parzelle stadt(long id, String name) {
        return new Parzelle(id, "freimarken:freistaedte", (int) id, 0, ANNA, Set.of(), 400_000L,
                Instant.EPOCH, Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV,
                name, Parzelle.KEINE_RECHTE, UUID.randomUUID(), "Regeln",
                Parzelle.NIE_BESUCHT);
    }

    private static String klar(Component zeile) {
        return PlainTextComponentSerializer.plainText().serialize(zeile);
    }

    @Test
    @DisplayName("43e-n1 - nur Staedte mit erfuellter Teleporter-Auflage, nach Namen sortiert")
    void nurOeffentlicheSortiert() {
        Parzelle zeta = stadt(1, "Zeta");
        Parzelle alpha = stadt(2, "alpha");
        Parzelle beta = stadt(3, "Beta");
        Parzelle zu = stadt(4, "Geschlossen");
        Map<Parzelle, Freistadtbuch.Auflage> stand = Map.of(
                zeta, Freistadtbuch.Auflage.ERFUELLT, alpha, Freistadtbuch.Auflage.ERFUELLT,
                beta, Freistadtbuch.Auflage.ERFUELLT, zu, Freistadtbuch.Auflage.OHNE_BUERGER);
        // Reihenfolge der Eingabe bewusst weder alphabetisch noch umgekehrt.
        List<String> namen = Verteiler.oeffentliche(List.of(zeta, zu, alpha, beta), stand::get);
        assertEquals(List.of("alpha", "Beta", "Zeta"), namen);
    }

    @Test
    @DisplayName("43e-n2 - eine nicht lesbare Auflage laesst die Stadt weg statt alles")
    void unlesbareAuflageFaelltWeg() {
        Parzelle gut = stadt(1, "Gut");
        Parzelle kaputt = stadt(2, "Kaputt");
        List<String> namen = Verteiler.oeffentliche(List.of(kaputt, gut), s -> {
            if (s == kaputt) {
                throw new IllegalStateException("Datenbank stumm");
            }
            return Freistadtbuch.Auflage.ERFUELLT;
        });
        assertEquals(List.of("Gut"), namen);
    }

    @Test
    @DisplayName("43e-n3 - Tafel: Kopf, hoechstens N Staedte, Hinweis; leer sagt es")
    void tafelzeilen() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        List<String> viele = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            viele.add("Stadt" + (char) ('a' + i));
        }
        List<Component> zeilen = Verteiler.zeilen(sprache, viele, 3);
        assertEquals(5, zeilen.size());
        assertEquals("Offene Freistaedte", klar(zeilen.get(0)));
        assertEquals("  Stadta", klar(zeilen.get(1)));
        assertEquals("  Stadtc", klar(zeilen.get(3)));
        assertEquals("Rechtsklick: Liste zum Anklicken", klar(zeilen.get(4)));

        List<Component> leer = Verteiler.zeilen(sprache, List.of(), 3);
        assertEquals(2, leer.size());
        assertEquals("  Noch hat keine Stadt einen Teleporter.", klar(leer.get(1)));
    }

    @Test
    @DisplayName("43e-n4 - Chat: jede Stadt klickbar, der Klick tippt /warp freistadt NAME")
    void chatKlickbar() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        List<Component> zeilen = Verteiler.chatzeilen(sprache, List.of("Anna Burg", "Berg"));
        assertEquals(3, zeilen.size());
        assertNull(zeilen.get(0).clickEvent());
        ClickEvent<?> klick = zeilen.get(1).clickEvent();
        assertEquals(ClickEvent.Action.RUN_COMMAND, klick.action());
        assertEquals("/warp freistadt Anna Burg",
                ((ClickEvent.Payload.Text) klick.payload()).value());
        assertEquals("/warp freistadt Berg",
                ((ClickEvent.Payload.Text) zeilen.get(2).clickEvent().payload()).value());
    }

    @Test
    @DisplayName("43e-n5 - Ort aus freistaedte.verteiler; fehlt er, keine Tafel und keine Klage")
    void ortAusDerDatei() {
        List<String> klagen = new ArrayList<>();
        YamlConfiguration datei = new YamlConfiguration();
        datei.set("freistaedte.verteiler", List.of(1, 2, -6));
        assertArrayEquals(new int[] {1, 2, -6}, Verteiler.abstand(datei, klagen));
        assertTrue(klagen.isEmpty());

        assertNull(Verteiler.abstand(new YamlConfiguration(), klagen));
        assertTrue(klagen.isEmpty());

        datei.set("freistaedte.verteiler", List.of(1, 2));
        assertNull(Verteiler.abstand(datei, klagen));
        assertEquals(1, klagen.size());
    }

    @Test
    @DisplayName("43e-n6 - die ausgelieferte config.yml stellt den Verteiler auf")
    void vorgabeHatOrt() throws Exception {
        YamlConfiguration jar = new YamlConfiguration();
        try (var rein = VerteilerE43nTest.class.getResourceAsStream("/config.yml")) {
            jar.loadFromString(new String(rein.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
        }
        List<String> klagen = new ArrayList<>();
        assertArrayEquals(new int[] {5, 0, 6}, Verteiler.abstand(jar, klagen));
        // [23.12.2026] Der alte Abstand stuende vor der Tuer des Ankunftshauses.
        assertArrayEquals(new int[] {5, 0, 6}, Verteiler.nebenDerTuer(new int[] {0, 0, 6}));
        assertArrayEquals(new int[] {0, 0, 7}, Verteiler.nebenDerTuer(new int[] {0, 0, 7}));
        assertNull(Verteiler.nebenDerTuer(null));
        assertTrue(klagen.isEmpty());
    }

    private static final String WELT = "freimarken:freistaedte";
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000000b2");

    /** Eine Welt ohne Server: Erscheinungspunkt da, kein Chunk geladen - also nichts gestellt. */
    private static World welt() {
        return (World) Proxy.newProxyInstance(VerteilerE43nTest.class.getClassLoader(),
                new Class<?>[] {World.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getSpawnLocation" -> new Location(null, 0, 64, 0);
                    case "isChunkLoaded" -> false;
                    case "hashCode" -> 1;
                    case "equals" -> eigen == a[0];
                    default -> null;
                });
    }

    @Test
    @DisplayName("43e-n8 - der Schlag liest nebenher mit EINER Abfrage, hoechstens ein Auftrag, Fehler gibt frei, nach beende verfaellt das Ergebnis")
    void liestImNebenfaden() {
        // [E43n, Prueferbefund] Bis hierher las schlag() im Hauptfaden je Stadt die Auflage.
        // Die Mitschrift entsteht VOR dem Aufruf, damit auch ein Wurf sichtbar ist.
        List<String> gefragt = new ArrayList<>();
        boolean[] stumm = {false};
        Lagerattrappe lager = new Lagerattrappe() {
            @Override
            public List<Parzelle> besitzIn(String welt, Art art) {
                gefragt.add("besitzIn " + welt);
                if (stumm[0]) {
                    throw new IllegalStateException("Datenbank stumm");
                }
                return super.besitzIn(welt, art);
            }
        };
        Freistadtbuch buch = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
                Warpverzeichnis.ausWelten(List.of("altfurt", "freistaedte")),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new SpeicherKosmetik(),
                new Speicherzug());
        Grundstuecksattrappe grundstuecke = new Grundstuecksattrappe() {
            @Override
            public List<Grundstueck> alle(String welt) {
                gefragt.add("alle " + welt);
                return super.alle(welt);
            }

            @Override
            public List<Grundstueck> inStadt(long stadtId) {
                gefragt.add("inStadt " + stadtId);
                return super.inStadt(stadtId);
            }
        };
        buch.gibGrundstuecke(grundstuecke);
        Parzelle stadt = buch.gruende(WELT, ANNA, "annaburg", 99).stadt().orElseThrow();
        lager.regelnSetzen(stadt.id(), "Kein PvP.");
        Stadtfeldplan plan = buch.plan();
        grundstuecke.anlegen(WELT, stadt.id(), Zellquader.eineZelle(
                plan.ersteZelle(stadt.x()), plan.ersteZelle(stadt.z())), BERT, 1L);
        gefragt.clear();

        List<Runnable> nebenher = new ArrayList<>();
        List<Runnable> zurueck = new ArrayList<>();
        Platzfeuerwerk.Ausfuehrer ausfuehrer = new Platzfeuerwerk.Ausfuehrer() {
            @Override
            public void nebenher(Runnable auftrag) {
                nebenher.add(auftrag);
            }

            @Override
            public void zurueck(Runnable rueckweg) {
                zurueck.add(rueckweg);
            }
        };
        SpielzeitbuchTest.StellUhr uhr = new SpielzeitbuchTest.StellUhr(Instant.EPOCH);
        Duration takt = Duration.ofMillis(Verteiler.ERNEUERN_MS);
        Verteiler verteiler = new Verteiler(welt(), WELT, new int[] {0, 0, 6}, () -> buch,
                Sprachprobe.spracheAusDemJar(), null, uhr, ausfuehrer);

        verteiler.schlag();
        assertEquals(List.of(), gefragt, "im Hauptfaden wird nichts gelesen");
        assertEquals(1, nebenher.size());
        uhr.weiter(takt);
        verteiler.schlag();
        assertEquals(1, nebenher.size(), "hoechstens ein Auftrag unterwegs");

        nebenher.get(0).run();
        assertEquals(List.of("besitzIn " + WELT, "alle " + WELT), gefragt,
                "EINE Abfrage fuer alle Staedte - kein inStadt je Stadt");
        assertEquals(List.of(), verteiler.namen(), "erst der Rueckweg setzt");
        zurueck.get(0).run();
        assertEquals(List.of("annaburg"), verteiler.namen());

        // Ein Fehler im Auftrag: die alte Liste bleibt, der naechste Schlag ist frei.
        stumm[0] = true;
        uhr.weiter(takt);
        verteiler.schlag();
        assertEquals(2, nebenher.size());
        nebenher.get(1).run();
        zurueck.get(1).run();
        assertEquals(List.of("annaburg"), verteiler.namen(), "die alte Tafel bleibt");
        stumm[0] = false;
        uhr.weiter(takt);
        verteiler.schlag();
        assertEquals(3, nebenher.size(), "nach dem Fehler wieder frei");

        // Nach beende verfaellt das Ergebnis - es waere jetzt LEER (Regeln weg).
        lager.regelnSetzen(stadt.id(), null);
        nebenher.get(2).run();
        verteiler.beende();
        zurueck.get(2).run();
        assertEquals(List.of("annaburg"), verteiler.namen(),
                "nach beende verfaellt das Ergebnis");
    }

    @Test
    @DisplayName("47z-1 - ein Error im Nebenfaden-Auftrag gibt \"unterwegs\" trotzdem frei")
    void errorGibtFrei() {
        Lagerattrappe lager = new Lagerattrappe() {
            @Override
            public List<Parzelle> besitzIn(String welt, Art art) {
                throw new LinkageError("Klasse fehlt");
            }
        };
        Freistadtbuch buch = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
                Warpverzeichnis.ausWelten(List.of("altfurt", "freistaedte")),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new SpeicherKosmetik(),
                new Speicherzug());
        List<Runnable> nebenher = new ArrayList<>();
        List<Runnable> zurueck = new ArrayList<>();
        Platzfeuerwerk.Ausfuehrer ausfuehrer = new Platzfeuerwerk.Ausfuehrer() {
            @Override
            public void nebenher(Runnable auftrag) {
                nebenher.add(auftrag);
            }

            @Override
            public void zurueck(Runnable rueckweg) {
                zurueck.add(rueckweg);
            }
        };
        SpielzeitbuchTest.StellUhr uhr = new SpielzeitbuchTest.StellUhr(Instant.EPOCH);
        Duration takt = Duration.ofMillis(Verteiler.ERNEUERN_MS);
        Verteiler verteiler = new Verteiler(welt(), WELT, new int[] {0, 0, 6}, () -> buch,
                Sprachprobe.spracheAusDemJar(), null, uhr, ausfuehrer);
        verteiler.schlag();
        assertThrows(LinkageError.class, () -> nebenher.get(0).run());
        assertEquals(1, zurueck.size(), "der Rueckweg ist trotz Error angemeldet");
        zurueck.get(0).run();
        uhr.weiter(takt);
        verteiler.schlag();
        assertEquals(2, nebenher.size(), "nach dem Error wieder frei");
    }
}
