package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Abholstueck;
import de.freimarken.kern.Bankfachbuch;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rueckbaueintrag;
import de.freimarken.kern.Rueckbaujournal;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherRueckbau;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Tat;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Innenausbau im Spiel [09.12.2026, B9]: 31pd bis 31pi. */
class HausBahnBAusbauTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 9);
    private static final UUID MIETER = Spielerprobe.kennungAus(41);
    private static final UUID GAST = Spielerprobe.kennungAus(42);
    private static final Instant AM = Instant.parse("2026-12-09T10:00:00Z");
    private static final Schutzwache.Ortsregel.Urteil JA = Schutzwache.Ortsregel.Urteil.ERLAUBT;
    private static final Schutzwache.Ortsregel.Urteil NEIN = Schutzwache.Ortsregel.Urteil.VERBOTEN;

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Anker", "altfurt",
                    List.of(new Haus.Punkt(2, 60, -1)),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private boolean innenausbau;
    private Hausbuch buch;
    private Hausschutz schutz;
    private Rueckbaujournal journal;
    private final Set<Location> mitInhalt = new HashSet<>();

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
        innenausbau = true;
        buch = new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 1, 8, stufen, 15, innenausbau),
                () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        schutz = new Hausschutz(buch, ALTFURT, Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger());
        journal = new Rueckbaujournal();
        schutz.gibAusbau(journal, mitInhalt::contains);
    }

    private Hausvertrag vermiete(int ausfaelle) {
        Hausvertrag v = new Hausvertrag("anker", MIETER, 1_000L, 1_000L, TAG.plusDays(6),
                ausfaelle, false, "", Instant.parse("2026-12-09T09:00:00Z"), 0L);
        assertTrue(ablage.lege(v));
        buch.frischeAuf("anker");
        return v;
    }

    private static Location ort(int x, int y, int z) {
        return new Location(Serverprobe.welt(ALTFURT), x, y, z);
    }

    private Schutzwache.Ortsregel.Urteil bauen(UUID wer, Location wo) {
        return schutz.pruefe(new Spielerprobe("X", wer).spieler(), Tat.BAUEN, wo);
    }

    @Test
    @DisplayName("31pd - BAUEN: Mieter im Bauraum ja; Tuer, Gast, gesperrt, Schalter aus,"
            + " fester Ursprungsblock nein")
    void bauenImBauraum() {
        Hausvertrag v = vermiete(0);
        assertTrue(ablage.fuegeGastHinzu(v, GAST));
        buch.frischeAuf("anker");
        Location innen = ort(2, 61, 2);
        assertEquals(JA, bauen(MIETER, innen), "Mieter im Bauraum");
        assertEquals(NEIN, bauen(MIETER, ort(2, 60, -1)), "die Tuer liegt ausserhalb");
        assertEquals(NEIN, bauen(GAST, innen), "Gast");
        // Fest: Ursprungsblock mit Inhalt oder Text - nicht gemerkt.
        Location kiste = ort(3, 61, 3);
        mitInhalt.add(kiste);
        assertEquals(NEIN, bauen(MIETER, kiste), "fester Ursprungsblock");
        String satz = Sprachprobe.bild(schutz.grund(new Spielerprobe("Mira", MIETER).spieler(),
                Tat.BAUEN, kiste));
        assertTrue(satz.contains("Das gehoert zum Haus Anker"), satz);
        // Gemerkt: dort steht schon ein Block des Mieters - auch seine Kiste darf er abbauen.
        assertTrue(journal.merke("anker", MIETER, new Haus.Punkt(3, 61, 3), "minecraft:air"));
        assertEquals(JA, bauen(MIETER, kiste), "gemerkter Ort ist nie fest");
        innenausbau = false;
        assertEquals(NEIN, bauen(MIETER, innen), "Schalter aus");
        innenausbau = true;
        schutz.gibAusbau(null, null);
        assertEquals(NEIN, bauen(MIETER, innen), "ohne Journal (Speicherbetrieb) nie");
        schutz.gibAusbau(journal, mitInhalt::contains);
        assertTrue(ablage.setzeMiete(ablage.vonHaus("anker").orElseThrow(), TAG.plusDays(6),
                2));
        buch.frischeAuf("anker");
        assertEquals(NEIN, bauen(MIETER, innen), "gesperrt");
    }

    @Test
    @DisplayName("31pe - Drop-Sperre: erster Abbau eines Nicht-Luft-Ursprungs ohne Drops,"
            + " zweiter normal; Shulker erkannt")
    void dropSperre() {
        assertTrue(Ausbauwache.ohneDrops(false, "minecraft:stone"), "erster Abbau Stein");
        assertFalse(Ausbauwache.ohneDrops(true, "minecraft:oak_planks"),
                "zweiter Abbau: der Block des Mieters faellt");
        assertFalse(Ausbauwache.ohneDrops(false, "minecraft:air"), "Luft hat nichts");
        assertTrue(Ausbauwache.istShulker("RED_SHULKER_BOX"));
        assertTrue(Ausbauwache.istShulker("SHULKER_BOX"));
        assertFalse(Ausbauwache.istShulker("CHEST"));
    }

    /** Die Welt als Attrappe: ein Text je Ort, Inhalt je Ort; setze schreibt mit. */
    private static final class Attrappe implements Rueckbau.Welt {
        final Map<Haus.Punkt, String> bloecke = new HashMap<>();
        final Map<Haus.Punkt, List<Abholgut>> inhalt = new HashMap<>();
        final List<String> mitschrift = new ArrayList<>();

        @Override
        public String jetzt(Haus.Punkt ort) {
            return bloecke.getOrDefault(ort, "minecraft:air");
        }

        @Override
        public boolean setzbar(Haus.Punkt ort, String ursprung) {
            return !ursprung.contains("kaputt");
        }

        @Override
        public List<Abholgut> gut(Haus.Punkt ort) {
            List<Abholgut> g = new ArrayList<>();
            g.add(new Abholgut(jetzt(ort), jetzt(ort)));
            g.addAll(inhalt.getOrDefault(ort, List.of()));
            return g;
        }

        @Override
        public void setze(Haus.Punkt ort, String ursprung) {
            mitschrift.add("setze " + ort.x());
            inhalt.remove(ort);
            bloecke.put(ort, ursprung);
        }
    }

    /** Ein Abholfach, das beim Legen mitschreibt - VOR dem Aufruf (Wurf sichtbar). */
    private static final class Fach implements Abholablage {
        final SpeicherAbholfach echt = new SpeicherAbholfach();
        final List<String> mitschrift;
        boolean wirft;

        @Override
        public List<Abholstueck> fuerSpieler(UUID empfaenger) {
            return echt.fuerSpieler(empfaenger);
        }

        @Override
        public int anzahlFuer(UUID empfaenger) {
            return echt.anzahlFuer(empfaenger);
        }

        @Override
        public int nimm(UUID empfaenger, List<Long> ids) {
            return echt.nimm(empfaenger, ids);
        }

        Fach(List<String> mitschrift) {
            this.mitschrift = mitschrift;
        }

        @Override
        public void lege(UUID empfaenger, String herkunft, Instant wann, List<Abholgut> s) {
            mitschrift.add("lege " + s.size());
            if (wirft) {
                throw new IllegalStateException("Fach stumm");
            }
            echt.lege(empfaenger, herkunft, wann, s);
        }
    }

    private static final Haus.Punkt LUFT_BRETTER = new Haus.Punkt(1, 60, 1);
    private static final Haus.Punkt STEIN_LUFT = new Haus.Punkt(2, 60, 1);
    private static final Haus.Punkt LUFT_KISTE = new Haus.Punkt(3, 61, 1);

    private record Aufbau(Rueckbau rueckbau, Attrappe welt, Fach fach, SpeicherRueckbau ablage,
                          List<UUID> fertig) {
    }

    private Aufbau aufbau(Rueckbaujournal j, SpeicherRueckbau zeilen) {
        Attrappe welt = new Attrappe();
        welt.bloecke.put(LUFT_BRETTER, "minecraft:oak_planks");
        welt.bloecke.put(LUFT_KISTE, "minecraft:chest[facing=north]");
        welt.inhalt.put(LUFT_KISTE, List.of(new Abholgut("Brot", "brot"),
                new Abholgut("Kohle", "kohle")));
        Fach fach = new Fach(welt.mitschrift);
        List<UUID> fertig = new ArrayList<>();
        Rueckbau r = new Rueckbau(j, zeilen, fach, buch::vertrag, () -> AM, Runnable::run,
                (wer, haus) -> fertig.add(wer), Logger.getAnonymousLogger());
        return new Aufbau(r, welt, fach, zeilen, fertig);
    }

    private static List<Rueckbaueintrag> dreiZeilen() {
        return List.of(new Rueckbaueintrag("anker", LUFT_BRETTER, "minecraft:air", AM, MIETER),
                new Rueckbaueintrag("anker", STEIN_LUFT, "minecraft:stone", AM, MIETER),
                new Rueckbaueintrag("anker", LUFT_KISTE, "minecraft:air", AM, MIETER));
    }

    @Test
    @DisplayName("31pf - Rueckbau ohne Vertrag: Ursprung zurueck, Gut und Kisteninhalt beim"
            + " Kaemmerer, Journal leer, zweiter Lauf tut nichts")
    void rueckbau() {
        SpeicherRueckbau zeilen = new SpeicherRueckbau();
        dreiZeilen().forEach(zeilen::merke);
        // Der Neustart: das Journal aus der Ablage.
        Rueckbaujournal j = Rueckbaujournal.aus(zeilen.alle());
        Aufbau a = aufbau(j, zeilen);
        Hausvertrag v = vermiete(0);
        assertEquals(0, a.rueckbau().schlag(a.welt(), 64), "bewohnt: nichts");
        assertTrue(a.rueckbau().imRueckbau("anker"));
        assertTrue(ablage.loesche(v));
        assertEquals(2, a.rueckbau().schlag(a.welt(), 2), "hoechstens 2 je Schlag");
        assertEquals(1, a.rueckbau().schlag(a.welt(), 64));
        assertEquals("minecraft:air", a.welt().jetzt(LUFT_BRETTER));
        assertEquals("minecraft:stone", a.welt().jetzt(STEIN_LUFT));
        assertEquals("minecraft:air", a.welt().jetzt(LUFT_KISTE));
        List<Abholstueck> imFach = a.fach().fuerSpieler(MIETER);
        List<String> namen = new ArrayList<>();
        for (Abholstueck s : imFach) {
            assertTrue(Bankfachbuch.ausBankfach(s), "nur beim Kaemmerer: " + s.herkunft());
            namen.add(s.gut().beschriftung());
        }
        assertEquals(List.of("minecraft:oak_planks", "minecraft:chest[facing=north]", "Brot",
                "Kohle"), namen, "Stein->Luft gibt nichts");
        assertTrue(zeilen.vonHaus("anker").isEmpty(), "Journal in der Ablage leer");
        assertFalse(j.hatOrte("anker"));
        assertEquals(List.of(MIETER), a.fertig());
        assertFalse(a.rueckbau().imRueckbau("anker"));
        assertEquals(0, a.rueckbau().schlag(a.welt(), 64), "zweiter Lauf tut nichts");
        assertEquals(4, a.fach().fuerSpieler(MIETER).size());
    }

    @Test
    @DisplayName("31pg - Absturzprobe: Fach stumm -> Welt und Journal unveraendert;"
            + " Fach vor dem Ursprung")
    void fachVorUrsprung() {
        SpeicherRueckbau zeilen = new SpeicherRueckbau();
        dreiZeilen().forEach(zeilen::merke);
        Rueckbaujournal j = Rueckbaujournal.aus(zeilen.alle());
        Aufbau a = aufbau(j, zeilen);
        a.fach().wirft = true;
        assertEquals(0, a.rueckbau().schlag(a.welt(), 64));
        assertEquals("minecraft:oak_planks", a.welt().jetzt(LUFT_BRETTER), "nichts gesetzt");
        assertEquals(3, zeilen.vonHaus("anker").size());
        assertEquals(3, j.orte("anker").size());
        a.fach().wirft = false;
        assertEquals(3, a.rueckbau().schlag(a.welt(), 64));
        // Je Ort: ERST das Fach, DANN der Ursprung.
        List<String> nachher = a.welt().mitschrift.subList(1, a.welt().mitschrift.size());
        assertEquals(List.of("lege 1", "setze 1", "lege 0", "setze 2", "lege 3", "setze 3"),
                nachher, "Reihenfolge");
    }

    @Test
    @DisplayName("31ph - Ungelesener Ursprung bleibt stehen, ohne etwas zu legen")
    void unlesbarBleibt() {
        SpeicherRueckbau zeilen = new SpeicherRueckbau();
        zeilen.merke(new Rueckbaueintrag("anker", LUFT_BRETTER, "minecraft:kaputt", AM,
                MIETER));
        Rueckbaujournal j = Rueckbaujournal.aus(zeilen.alle());
        Aufbau a = aufbau(j, zeilen);
        assertEquals(0, a.rueckbau().schlag(a.welt(), 64));
        assertTrue(a.welt().mitschrift.isEmpty(), a.welt().mitschrift.toString());
        assertTrue(j.hatOrte("anker"), "die Mietsperre bleibt");
    }

    @Test
    @DisplayName("31pi - Verdrahtung: eigener Takt, Wache, Mietsperre; Ausbauwache schreibt"
            + " nicht im Hauptfaden")
    void verdrahtung() {
        String plugin = null;
        String wache = null;
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString();
            if (name.equals("FreimarkenPlugin.java")) {
                plugin = Quellen.text(datei);
            } else if (name.equals("Ausbauwache.java")) {
                wache = Quellen.text(datei);
            }
        }
        int von = plugin.indexOf("private void richteAusbauEin()");
        String methode = plugin.substring(von, plugin.indexOf("\n    }\n", von));
        assertTrue(plugin.contains("richteHaushinweiseEin();\n        richteAusbauEin();"));
        assertTrue(methode.contains("hausbuch.gibRueckbau(rueckbau::imRueckbau);"), methode);
        assertTrue(methode.contains("schutz.gibAusbau(journal, null);"), methode);
        assertTrue(methode.contains("registerEvents(new Ausbauwache("), methode);
        assertTrue(methode.contains("runTaskTimer(this,"), methode);
        assertTrue(methode.contains("Rueckbaujournal.aus(ablage.alle())"), methode);
        assertFalse(methode.contains("gibMitlaeufer"), "nie der Bankfach-Mitlaeufer");
        // Die Ablage nur im Schreiber: genau ein ablage.merke, und das in schreibe().
        assertEquals(1, wache.split("ablage\\.merke\\(", -1).length - 1, wache);
        int schreibe = wache.indexOf("private void schreibe(");
        assertTrue(schreibe > 0 && wache.indexOf("ablage.merke(") > schreibe);
        assertTrue(wache.contains("schreiber.execute(() -> schreibe(zeile));"));
        // Die Drop-Sperre haengt am Handler auf HIGHEST (VOR den Drops), nie auf MONITOR.
        int hoch = wache.indexOf("public void vorDemAbbau(");
        String vorher = wache.substring(Math.max(0, hoch - 90), hoch);
        String rumpf = wache.substring(hoch, wache.indexOf("public void vorDemSetzen(", hoch));
        assertTrue(vorher.contains("priority = EventPriority.HIGHEST"), vorher);
        assertTrue(rumpf.contains("ohneDrops(") && rumpf.contains("setDropItems(false)"), rumpf);
        assertEquals(wache.indexOf("setDropItems("), wache.lastIndexOf("setDropItems("),
                "setDropItems nur einmal, im Handler auf HIGHEST");
    }
}
