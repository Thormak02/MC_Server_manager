package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausablage;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherBlockmarken;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Tat;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Last und Setzlohn [09.12.2026, B12]: 31py, 31pz, 31ra, 31rb. */
class HausBahnBLastTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 9);
    private static final UUID MIETER = Spielerprobe.kennungAus(61);
    private static final UUID GAST = Spielerprobe.kennungAus(62);

    private static final Weltgriff STEIN = new Weltgriff() {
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
            throw new UnsupportedOperationException("Diese Probe setzt keine Bloecke");
        }
    };

    private final SpeicherHausmiete echt = new SpeicherHausmiete();
    /** Jede LESENDE Frage an die Ablage nach Vertrag oder Gaesten - VOR dem Aufruf notiert. */
    private final List<String> zugriffe = new ArrayList<>();
    /** Schreibt entferneGast durch und wirft DANACH - die ungewisse Antwort. */
    private boolean entferneWirft;
    private final Hausablage ablage = (Hausablage) Proxy.newProxyInstance(
            HausBahnBLastTest.class.getClassLoader(), new Class<?>[] {Hausablage.class},
            (eigen, methode, werte) -> {
                if (methode.getName().equals("vonHaus") || methode.getName().equals("gaeste")) {
                    zugriffe.add(methode.getName());
                }
                if (entferneWirft && methode.getName().equals("entferneGast")) {
                    methode.invoke(echt, werte);
                    throw new IllegalStateException("Antwort verloren");
                }
                try {
                    return methode.invoke(echt, werte);
                } catch (InvocationTargetException wurf) {
                    throw wurf.getCause();
                }
            });
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Anker", "altfurt",
                    List.of(new Haus.Punkt(2, 60, -1)),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private LocalDate heute = TAG;
    private Hausbuch buch;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
        Serverprobe.nenne(GAST, "Gero");
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        buch = new Hausbuch(ablage, kasse, new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 1, 8, stufen, 15, false),
                () -> verzeichnis, () -> heute.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
    }

    private void mieten() {
        long betrag = buch.bieteMieten(MIETER, "anker").betrag();
        kasse.gutschreiben(MIETER, betrag, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(MIETER, "anker", betrag).bescheid());
    }

    /** Liest den Speicher und haelt fest, dass dabei die Ablage nicht gefragt wurde. */
    private de.freimarken.kern.Hausvertrag speicher(String schritt) {
        zugriffe.clear();
        de.freimarken.kern.Hausvertrag v = buch.vertragImSpeicher("anker");
        buch.gaesteImSpeicher("anker");
        assertEquals(List.of(), zugriffe, schritt + ": der Speicher fragt die Ablage nicht");
        return v;
    }

    private static Location ort(World welt, int x, int y, int z) {
        return new Location(welt, x, y, z);
    }

    @Test
    @DisplayName("31py - last-2: der Speicher stimmt nach Anlegen, Gastwechsel, Sperren,"
            + " Entsperren, Kuendigen, Ende und Raeumung - aufgefrischt beim Schreiben")
    void speicherNachJederSchreibart() {
        assertNull(buch.vertragImSpeicher("anker"), "frei, beim ersten Fragen gelesen");
        mieten();
        assertEquals(MIETER, speicher("Anlegen").mieter());
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(MIETER, "anker", GAST).bescheid());
        speicher("Einladen");
        assertEquals(List.of(GAST), buch.gaesteImSpeicher("anker"), "Gast im Speicher");
        assertEquals(Hausbuch.Bescheid.GUT,
                buch.entferneGast(MIETER, "anker", GAST).bescheid());
        speicher("Ausladen");
        assertEquals(List.of(), buch.gaesteImSpeicher("anker"), "Gast heraus");
        // Sperren: der Lauf findet kein Geld.
        heute = TAG.plusDays(7);
        assertEquals(Hausbuch.Ausgang.GESPERRT, buch.laufe(heute).get(0).ausgang());
        assertTrue(speicher("Sperren").gesperrt(), "gesperrt im Speicher");
        kasse.gutschreiben(MIETER, 10_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.zahle(MIETER).bescheid());
        assertFalse(speicher("Entsperren").gesperrt(), "entsperrt im Speicher");
        de.freimarken.kern.Hausvertrag v = buch.vertrag("anker");
        assertEquals(Hausbuch.Bescheid.GUT,
                buch.kuendige(MIETER, "anker", v.gemietetAm()).bescheid());
        assertTrue(speicher("Kuendigen").gekuendigt(), "gekuendigt im Speicher");
        heute = TAG.plusDays(30);
        assertEquals(Hausbuch.Ausgang.BEENDET, buch.laufe(heute).get(0).ausgang());
        assertNull(speicher("Ende"), "frei nach dem Ende");
        mieten();
        assertNotNull(speicher("neu angelegt"));
        assertEquals(Hausbuch.Bescheid.GUT, buch.raeume("anker", "Probe").bescheid());
        assertNull(speicher("Raeumung"), "frei nach der Raeumung");
    }

    @Test
    @DisplayName("31rd - last-2: wirft das Ausladen nach dem Schreiben, ist der Gast trotzdem"
            + " aus dem Speicher - ungewiss heisst vielleicht geschrieben")
    void ausladenUngewiss() {
        mieten();
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(MIETER, "anker", GAST).bescheid());
        assertEquals(List.of(GAST), buch.gaesteImSpeicher("anker"));
        entferneWirft = true;
        // [B25] Der Wurf beim Schreiben ist jetzt der Bescheid UNGEWISS, kein Wurf mehr.
        assertEquals(Hausbuch.Bescheid.UNGEWISS,
                buch.entferneGast(MIETER, "anker", GAST).bescheid());
        assertEquals(List.of(), buch.gaesteImSpeicher("anker"), "Gast nicht mehr im Speicher");
    }

    @Test
    @DisplayName("31pz - last-2: Hausschutz.pruefe und grund fragen die Ablage nie;"
            + " Hausschutz und Ausbauwache lesen nur den Speicher")
    void schutzfrageOhneAblage() throws Exception {
        mieten();
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(MIETER, "anker", GAST).bescheid());
        Hausschutz schutz = new Hausschutz(buch, ALTFURT, Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger());
        World welt = Serverprobe.welt(ALTFURT);
        org.bukkit.entity.Player gast = new Spielerprobe("Gero", GAST).spieler();
        org.bukkit.entity.Player fremd = new Spielerprobe("Fritz", Spielerprobe.kennungAus(63))
                .spieler();
        zugriffe.clear();
        for (int i = 0; i < 50; i++) {
            assertEquals(Schutzwache.Ortsregel.Urteil.ERLAUBT,
                    schutz.pruefe(gast, Tat.BENUTZEN, ort(welt, 1, 61, 1)));
            assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN,
                    schutz.pruefe(fremd, Tat.BENUTZEN, ort(welt, 1, 61, 1)));
            assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN,
                    schutz.pruefe(gast, Tat.BAUEN, ort(welt, 1, 61, 1)));
            assertNotNull(schutz.grund(fremd, Tat.BENUTZEN, ort(welt, 1, 61, 1)));
        }
        assertEquals(List.of(), zugriffe, "0 Ablagezugriffe je Schutzfrage");
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString();
            if (name.equals("Hausschutz.java") || name.equals("Ausbauwache.java")) {
                String text = Quellen.text(datei);
                assertFalse(text.contains("buch.vertrag(") || text.contains("buch.gaeste("),
                        name + " liest nur den Speicher");
                assertTrue(text.contains("buch.vertragImSpeicher("), name);
            }
        }
    }

    @Test
    @DisplayName("31ra - Setzlohn: im Haus markiert, aber kein Lohn; draussen Lohn;"
            + " die Hausfrage ist neben der Verdienstwache verdrahtet")
    void setzlohnImHaus() throws Exception {
        Hausschutz schutz = new Hausschutz(buch, ALTFURT, Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger());
        World welt = Serverprobe.welt(ALTFURT, STEIN);
        SpeicherBlockmarken marken = new SpeicherBlockmarken();
        List<String> gezahlt = new ArrayList<>();
        Setzwache wache = new Setzwache(marken, Set.of(ALTFURT),
                (wer, art, neue) -> gezahlt.add(art + " x" + neue), art -> false);
        wache.gibHausfrage(schutz::imHaus);
        org.bukkit.entity.Player mira = new Spielerprobe("Mira", MIETER).spieler();
        wache.beimSetzen(new BlockPlaceEvent(welt.getBlockAt(1, 61, 1), null,
                welt.getBlockAt(1, 60, 1), null, mira, true, EquipmentSlot.HAND));
        assertEquals(List.of(), gezahlt, "im Haus kein Setzlohn");
        assertTrue(marken.istMarkiert(new de.freimarken.kern.Blockort(ALTFURT, 1, 61, 1)),
                "aber markiert - der spaetere Abbau zahlt auch nichts");
        wache.beimSetzen(new BlockPlaceEvent(welt.getBlockAt(20, 61, 20), null,
                welt.getBlockAt(20, 60, 20), null, mira, true, EquipmentSlot.HAND));
        assertEquals(List.of("STONE x1"), gezahlt, "draussen Lohn");
        String plugin = null;
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals("FreimarkenPlugin.java")) {
                plugin = Quellen.text(datei);
            }
        }
        assertNotNull(plugin);
        assertTrue(plugin.contains("            verdienstwache.gibHausfrage(schutz::imHaus);\n"
                + "        }\n        if (setzwache != null) {\n"
                + "            setzwache.gibHausfrage(schutz::imHaus);\n        }"), "Verdrahtung");
        assertTrue(plugin.contains("setzwache = new Setzwache("), "die Wache ist gehalten");
    }

    @Test
    @DisplayName("31rb - last-4: Gehen leert Angebot und Kuendigungsfrage; die Neulade-Antwort"
            + " traegt die fehlt-Zeilen ohne Rechenprobe")
    void gehenUndFehltZeilen() throws Exception {
        HausBefehle befehle = new HausBefehle(buch, Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger(), name -> null, id -> null, id -> null);
        org.bukkit.entity.Player mira = new Spielerprobe("Mira", MIETER).spieler();
        kasse.gutschreiben(MIETER, 10_000L, Buchungsgrund.TAGESBONUS);
        befehle.merke(mira, "anker");
        assertTrue(befehle.gemerkt(MIETER, "anker") > 0, "das Angebot steht");
        new Haushinweiswache(befehle).beimGehen(new PlayerQuitEvent(mira,
                (net.kyori.adventure.text.Component) null,
                PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertEquals(-1L, befehle.gemerkt(MIETER, "anker"), "nach dem Gehen vergessen");
        String befehleText = null;
        String plugin = null;
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString();
            if (name.equals("HausBefehle.java")) {
                befehleText = Quellen.text(datei);
            } else if (name.equals("FreimarkenPlugin.java")) {
                plugin = Quellen.text(datei);
            }
        }
        assertNotNull(befehleText);
        assertNotNull(plugin);
        int von = befehleText.indexOf("void vergiss(UUID wer) {");
        String rumpf = befehleText.substring(von, befehleText.indexOf("\n    }\n", von));
        assertTrue(rumpf.contains("angebote.remove(wer);")
                && rumpf.contains("kuendigungen.remove(wer);"), rumpf);
        // Die fehlt-Zeilen: jede nennt einen fehlenden Wert, die Rechenprobe ist nicht dabei.
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString("hausmiete:\n  an: true\n");
        Hausliste.Ergebnis e = Hausliste.ausKonfiguration(datei);
        List<String> fehlt = Hausliste.fehltzeilen(e);
        assertEquals(e.bericht().size() - 1, fehlt.size(), "alles ausser der Rechenprobe");
        assertFalse(fehlt.isEmpty());
        for (String zeile : fehlt) {
            assertTrue(zeile.contains("steht nicht in deiner config.yml"), zeile);
        }
        int neu = plugin.indexOf("private List<String> uebernimmBahnB(");
        assertTrue(plugin.substring(neu, plugin.indexOf("return zeilen;", neu))
                .contains("zeilen.addAll(Hausliste.fehltzeilen(liste));"));
    }
}
