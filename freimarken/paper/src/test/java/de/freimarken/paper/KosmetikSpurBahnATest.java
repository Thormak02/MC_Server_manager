package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Wechselwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pfeil-, Flug- und Reitspur im Leser und im Takt [08.12.2026, E7, Bahn A Runde 2].
 */
@DisplayName("Spuren fuer Pfeil, Flug und Ritt - Leser und Takt (Bahn A)")
class KosmetikSpurBahnATest {

    private static Kosmetikliste.Ergebnis lies(String yaml) {
        return Kosmetikliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)), Set.of(),
                Wechselwerte.VORGABE);
    }

    @Test
    @DisplayName("31ka-32 - die ausgelieferte config.yml: vier neue Posten und die drei"
            + " Spurabschnitte ohne Klage, gleich der Vorgabe")
    void ausgeliefert() throws Exception {
        YamlConfiguration datei;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
        var ergebnis = Kosmetikliste.ausKonfiguration(datei, Set.of("kuerbishut",
                "blumenkiste", "musikscheibe", "rathausglocke"), Wechselwerte.VORGABE);
        assertEquals(List.of(), ergebnis.klagen());
        List<String> alle = ergebnis.werte().schluessel();
        // [R55 A55] dahinter steht seit 18.12.2026 die Aura (55a-7).
        assertEquals(List.of("pfeilspur-funken", "flugspur-wolke", "reitspur-staub",
                "pfeilspur-sternschnuppe"), alle.subList(alle.size() - 5, alle.size() - 1));
        assertEquals(Kosmetikwerte.VORGABE_PFEILSPUR, ergebnis.werte().pfeilspur());
        assertEquals(Kosmetikwerte.VORGABE_FLUGSPUR, ergebnis.werte().flugspur());
        assertEquals(Kosmetikwerte.VORGABE_REITSPUR, ergebnis.werte().reitspur());
        Kosmetikposten staub = ergebnis.werte().posten("reitspur-staub").orElseThrow();
        assertEquals(new Kosmetikposten.Laufspur(Kosmetikart.REITSPUR, "dust",
                Optional.of("#8b6b4a")), staub.merkmal());
        assertEquals("[8]", ergebnis.werte().posten("pfeilspur-sternschnuppe").orElseThrow()
                .monateText());
    }

    @Test
    @DisplayName("31ka-49 - eine alte config ohne neue Posten: EINE Hinweiszeile mit den"
            + " Namen, keine Klage; die ausgelieferte hat keine")
    void fehlendePosten() {
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten:
                      titel-buerger:
                        art: titel
                        preis: 2
                        text: "Buerger"
                """);
        List<String> hinweise = ergebnis.bericht().stream()
                .filter(z -> z.startsWith("Kosmetik: Die Vorgabe kennt ")).toList();
        assertEquals(1, hinweise.size(), ergebnis.bericht().toString());
        int fehlen = Kosmetikwerte.VORGABE.posten().size()
                - (Kosmetikwerte.VORGABE.posten("titel-buerger").isPresent() ? 1 : 0);
        assertTrue(hinweise.get(0).startsWith("Kosmetik: Die Vorgabe kennt " + fehlen
                + " Posten, die in der config fehlen: "), hinweise.get(0));
        assertTrue(hinweise.get(0).contains("pfeilspur-sternschnuppe"), hinweise.get(0));
        assertTrue(Kosmetikliste.fehlende(Kosmetikwerte.VORGABE.posten(),
                Kosmetikwerte.VORGABE.posten()).isEmpty());
    }

    @Test
    @DisplayName("31ka-33 - ein unbekanntes Reittier: Klage, der Eintrag faellt, die anderen"
            + " gelten")
    void unbekanntesReittier() {
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten: {}
                    reitspur:
                      reittiere: [horse, einhorn, minecraft:camel]
                """);
        assertEquals(Set.of("horse", "camel"), ergebnis.werte().reitspur().reittiere());
        assertEquals(1, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).startsWith(
                "muenzhaus.kosmetik.reitspur.reittiere: \"einhorn\" ist kein Wesen"),
                ergebnis.klagen().get(0));
    }

    @Test
    @DisplayName("31ka-34 - Werte ausserhalb des Bereichs: je eine Klage, es gilt die"
            + " Vorgabe")
    void ausserhalb() {
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten: {}
                    pfeilspur:
                      takt-ticks: 0
                      hoechstens-ticks: 1000
                    flugspur:
                      mindestweg: 9.5
                    reitspur:
                      anzahl: 11
                      mindestweg: weit
                """);
        assertEquals(5, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertEquals(Kosmetikwerte.VORGABE_PFEILSPUR, ergebnis.werte().pfeilspur());
        assertEquals(Kosmetikwerte.VORGABE_FLUGSPUR, ergebnis.werte().flugspur());
        assertEquals(Kosmetikwerte.VORGABE_REITSPUR, ergebnis.werte().reitspur());
        for (String pfad : List.of(Kosmetikwerte.PFAD_PFEILSPUR_TAKT,
                Kosmetikwerte.PFAD_PFEILSPUR_HOECHSTENS, Kosmetikwerte.PFAD_FLUGSPUR_MINDESTWEG,
                Kosmetikwerte.PFAD_REITSPUR_ANZAHL, Kosmetikwerte.PFAD_REITSPUR_MINDESTWEG)) {
            assertTrue(ergebnis.klagen().stream().anyMatch(k -> k.startsWith(pfad + " ist ")),
                    pfad + " fehlt in " + ergebnis.klagen());
        }
    }

    @Test
    @DisplayName("31ka-35 - die Spurarten im Leser: partikel und farbe erlaubt, ein"
            + " Pfeilspur-Posten wird gelesen")
    void leser() {
        for (Kosmetikart art : List.of(Kosmetikart.PFEILSPUR, Kosmetikart.FLUGSPUR,
                Kosmetikart.REITSPUR)) {
            assertEquals(Kosmetikliste.erlaubteSchluessel(Kosmetikart.LAUFSPUR),
                    Kosmetikliste.erlaubteSchluessel(art), art.toString());
        }
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten:
                      pfeil:
                        art: pfeilspur
                        partikel: flame
                        preis: 3
                """);
        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(Kosmetikart.PFEILSPUR, ergebnis.werte().posten("pfeil").orElseThrow()
                .merkmal().art());
    }

    @Test
    @DisplayName("31ka-36 - Spurtakt: in-rennen false und faehrt -> keine Reitspur;"
            + " unbekanntes Tier -> keine")
    void reitspurImRennen() {
        var mitRennen = Kosmetikwerte.VORGABE_REITSPUR;
        var ohneRennen = new Kosmetikwerte.Reitspurwerte(2, 4, 0.5, false,
                mitRennen.reittiere());
        assertTrue(Spurtakt.reitspurErlaubt(mitRennen, "horse", true));
        assertTrue(Spurtakt.reitspurErlaubt(ohneRennen, "horse", false));
        assertFalse(Spurtakt.reitspurErlaubt(ohneRennen, "horse", true));
        assertFalse(Spurtakt.reitspurErlaubt(mitRennen, "boat", false),
                "ein Boot ist kein Reittier");
        assertTrue(Kosmetikliste.istWesen("happy_ghast") && !Kosmetikliste.istWesen("einhorn"));
    }

    /** Der Text einer Quelldatei ohne Kommentare. */
    private static String quelle(String name) {
        return String.join(" ", Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError(name + " fehlt"))).split("\\s+"));
    }

    /** Der Koerper einer Methode bis zur schliessenden Klammer auf Ebene 4. */
    private static String koerper(String name, String kopf) {
        String roh = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals(name))
                .findFirst().orElseThrow());
        int anfang = roh.indexOf(kopf);
        assertTrue(anfang >= 0, kopf + " fehlt in " + name);
        int ende = roh.indexOf("\n    }\n", anfang);
        return String.join(" ", roh.substring(anfang, ende).split("\\s+"));
    }

    @Test
    @DisplayName("31ka-37 - verdrahtet: Takt und Wache in richteBahnAEin gebaut, angemeldet,"
            + " getaktet, in beendeBahnA gestoppt; die Laufspur fragt den Vorrang")
    void verdrahtet() {
        assertTrue(koerper("FreimarkenPlugin.java", "private void richteBahnAEin(")
                .contains("richteSpurenEin();"), "richteBahnAEin baut die Spuren nicht");
        assertTrue(koerper("FreimarkenPlugin.java", "private void beendeBahnA(")
                .contains("beendeSpuren();"), "beendeBahnA stoppt die Spuren nicht");
        String ein = koerper("FreimarkenPlugin.java", "private void richteSpurenEin(");
        for (String zeile : List.of("new Spurtakt(() -> kosmetikstand,",
                "new Pfeilwache(() -> kosmetikstand,",
                "() -> wirtschaft.werte().muenzhaus().kosmetik(), () -> spurhand,",
                "return leitung != null && leitung.faehrt(wer);",
                "registerEvents(spurtakt, this);", "registerEvents(pfeilwache, this);",
                "spurtaktLauf = getServer().getScheduler().runTaskTimer(this, spurtakt, 1L, 1L);",
                "pfeilwacheLauf = getServer().getScheduler().runTaskTimer(this, pfeilwache, 1L,"
                        + " 1L);")) {
            assertTrue(ein.contains(zeile), "richteSpurenEin: fehlt " + zeile);
        }
        String aus = koerper("FreimarkenPlugin.java", "private void beendeSpuren(");
        assertTrue(aus.contains("spurtaktLauf.cancel();")
                && aus.contains("pfeilwacheLauf.cancel();"), aus);
        assertTrue(koerper("FreimarkenPlugin.java", "private void richteSpielzeitEin(")
                .contains("Effekthand effekthand = Effekthand.ueberBukkit(feuerwerksmarke);"
                        + " spurhand = effekthand;"), "die Spuren bekommen die Hand nicht");
        assertTrue(quelle("Spurwache.java").contains("if (Spurregel.welcheArt("
                + "spieler.isGliding(), spieler.isInsideVehicle()) != Kosmetikart.LAUFSPUR) {"
                + " return; }"), "die Laufspur fragt den Vorrang nicht");
        String takt = quelle("Spurtakt.java");
        assertTrue(takt.contains("if (Spurregel.welcheArt("
                + "spieler.isGliding(), fahrzeug != null) != art) { continue; }"),
                "der Spurtakt fragt den Vorrang nicht");
        assertTrue(takt.contains("if (art == Kosmetikart.REITSPUR && !reitspurErlaubt(reit,"
                + " fahrzeug.getType().name().toLowerCase(Locale.ROOT), imRennen.test(wer)))"
                + " { continue; }"), "der Spurtakt fragt Reittier und Rennen nicht");
        assertTrue(takt.contains("if (!merker.weiter(wer, art,"),
                "der Spurtakt drosselt nicht nach dem Weg");
        String wache = quelle("Pfeilwache.java");
        assertTrue(wache.contains("liste.merke(geschoss.getUniqueId(), schuetze, spur, tick);")
                && wache.contains("liste.vergiss(ereignis.getEntity().getUniqueId());")
                && wache.contains("liste.verlasse(ereignis.getPlayer().getUniqueId());")
                && wache.contains("for (Pfeilmerkliste.Eintrag eintrag :"
                        + " liste.takt(tick, pfeil.hoechstensTicks())) {"),
                "die Pfeilwache merkt oder raeumt nicht");
        // Rest A2: die Lage gilt auch im Flug, nicht nur beim Abschuss - im Takt, NACH dem
        // Raeumen und VOR dem Zeichnen, mit derselben Frage wie beim Abschuss.
        String pfeiltakt = koerper("Pfeilwache.java", "public void run(");
        int lage = pfeiltakt.indexOf(
                "if (!Effekthand.lage(schuetze).erlaubtIn(erlaubt)) { continue; }");
        assertTrue(lage > pfeiltakt.indexOf("liste.vergiss(eintrag.geschoss());")
                        && lage < pfeiltakt.indexOf("malt.spur(schuetze,")
                        && pfeiltakt.contains("Set<String> erlaubt = welten.schluessel("
                        + "gilt.spur().welten());"),
                "die Pfeilwache fragt die Lage im Takt nicht (Wechsel im Flug zoege weiter)");
    }

    // ------------------------------------------------------------ die Aura [R55 A55]

    @Test
    @DisplayName("55a-7 - die ausgelieferte config.yml: aura-funken als letzter Posten, der"
            + " Abschnitt aura: gleich der Vorgabe, keine Klage")
    void auraAusgeliefert() throws Exception {
        YamlConfiguration datei;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
        var ergebnis = Kosmetikliste.ausKonfiguration(datei, Set.of("kuerbishut",
                "blumenkiste", "musikscheibe", "rathausglocke"), Wechselwerte.VORGABE);
        assertEquals(List.of(), ergebnis.klagen());
        List<String> alle = ergebnis.werte().schluessel();
        assertEquals("aura-funken", alle.get(alle.size() - 1));
        assertEquals(Kosmetikwerte.VORGABE_AURA, ergebnis.werte().aura());
        assertEquals(new Kosmetikposten.Laufspur(Kosmetikart.AURA, "electric_spark",
                Optional.empty()), ergebnis.werte().posten("aura-funken").orElseThrow()
                .merkmal());
        assertEquals(4, datei.getInt(Kosmetikwerte.PFAD_AURA_ANZAHL));
        assertEquals(10, datei.getInt(Kosmetikwerte.PFAD_AURA_TAKT));
        assertEquals(1000, datei.getInt(Kosmetikwerte.PFAD_AURA_STILLSTAND));
        // Die Mitgliedsstufen leihen sie NICHT - nur einzeln zu kaufen.
        assertFalse(String.valueOf(datei.get("mitgliedschaft.stufen")).contains("aura"),
                String.valueOf(datei.get("mitgliedschaft.stufen")));
    }

    @Test
    @DisplayName("55a-8 - falsche Aurawerte: je eine Klage mit dem Pfad, es gilt die Vorgabe;"
            + " aura: ohne Abschnitt klagt ebenso")
    void auraAusserhalb() {
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten: {}
                    aura:
                      anzahl: 11
                      takt-ticks: 0
                      stillstand-ms: lang
                """);
        assertEquals(3, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertEquals(Kosmetikwerte.VORGABE_AURA, ergebnis.werte().aura());
        for (String pfad : List.of(Kosmetikwerte.PFAD_AURA_ANZAHL, Kosmetikwerte.PFAD_AURA_TAKT,
                Kosmetikwerte.PFAD_AURA_STILLSTAND)) {
            assertTrue(ergebnis.klagen().stream().anyMatch(k -> k.startsWith(pfad + " ist ")),
                    pfad + " fehlt in " + ergebnis.klagen());
        }
        var zuLang = lies("""
                muenzhaus:
                  kosmetik:
                    posten: {}
                    aura:
                      stillstand-ms: 10001
                """);
        assertEquals(1, zuLang.klagen().size(), zuLang.klagen().toString());
        assertTrue(zuLang.klagen().get(0).startsWith(Kosmetikwerte.PFAD_AURA_STILLSTAND
                + " ist 10001 - erwartet wird eine ganze Zahl von 0 bis 10000"),
                zuLang.klagen().get(0));
        // DIE GEGENRICHTUNG: gute Werte gelten, die Grenzen eingeschlossen.
        var gut = lies("""
                muenzhaus:
                  kosmetik:
                    posten: {}
                    aura:
                      anzahl: 10
                      takt-ticks: 20
                      stillstand-ms: 0
                """);
        assertEquals(List.of(), gut.klagen());
        assertEquals(new Kosmetikwerte.Aurawerte(10, 20, 0), gut.werte().aura());
        var keinAbschnitt = lies("""
                muenzhaus:
                  kosmetik:
                    posten: {}
                    aura: aus
                """);
        assertEquals(1, keinAbschnitt.klagen().size(), keinAbschnitt.klagen().toString());
        assertTrue(keinAbschnitt.klagen().get(0).contains("muenzhaus.kosmetik.aura"),
                keinAbschnitt.klagen().get(0));
        assertEquals(Kosmetikwerte.VORGABE_AURA, keinAbschnitt.werte().aura());
    }

    @Test
    @DisplayName("55a-9 - der Aura-Posten im Leser: partikel und farbe wie die Laufspur; dust"
            + " ohne farbe faellt weg")
    void auraLeser() {
        assertEquals(Kosmetikliste.erlaubteSchluessel(Kosmetikart.LAUFSPUR),
                Kosmetikliste.erlaubteSchluessel(Kosmetikart.AURA));
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten:
                      kranz:
                        art: aura
                        partikel: dust
                        farbe: "#c6a15b"
                        preis: 4
                      ohne:
                        art: aura
                        partikel: dust
                        preis: 4
                """);
        assertEquals(1, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).contains("ohne"), ergebnis.klagen().get(0));
        assertEquals(new Kosmetikposten.Laufspur(Kosmetikart.AURA, "dust",
                Optional.of("#c6a15b")), ergebnis.werte().posten("kranz").orElseThrow()
                .merkmal());
        assertTrue(ergebnis.werte().posten("ohne").isEmpty());
        assertTrue(Kosmetikliste.betrieb(Kosmetikwerte.VORGABE).endsWith("; Aura alle 10 Ticks"
                + " mit 4 Partikeln nach 1000 ms Stillstand."), "die Betriebszeile nennt sie");
    }

    // --- Der Takt der Aura mit echten Probenspielern ---

    private static final Instant AM = Instant.parse("2026-12-18T10:00:00Z");

    /** Ein Takt der Aura nach dem anderen - die Werte ab Werk: 10 Ticks, 4 Partikel. */
    private static final class Auraprobe {

        final List<LogRecord> protokolliert = new ArrayList<>();
        final Kosmetikattrappe ablage = new Kosmetikattrappe();
        final Map<UUID, Player> da = new LinkedHashMap<>();
        final Kosmetikstand stand = new Kosmetikstand(ablage, () -> Kosmetikwerte.VORGABE,
                Sprachprobe.spracheAusDemJar(),
                new Namensschild(new Brettprobe()::brett,
                        NamensschildTest.faenger(protokolliert)),
                da::get, da::values, NamensschildTest.faenger(protokolliert));
        final long[] uhr = {0L};
        /** Was die Hand bekam, mit dem Ort auf zwei Stellen. */
        final List<String> gezeichnet = new ArrayList<>();
        final Effekthand hand = new Effekthand() {
            @Override
            public void spur(Player spieler, Location ort, Kosmetikposten.Laufspur spur,
                             int anzahl, int sichtweite) {
                gezeichnet.add(spieler.getName() + " " + spur.text() + " anzahl=" + anzahl
                        + " sichtweite=" + sichtweite + " bei " + String.format(Locale.ROOT,
                        "%.2f/%.2f/%.2f", ort.getX(), ort.getY(), ort.getZ()));
            }

            @Override
            public void feuerwerk(Player spieler, Kosmetikposten.Feuerwerk feuerwerk) {
                throw new AssertionError("der Spurtakt zuendet kein Feuerwerk");
            }
        };
        final Spurtakt takt = new Spurtakt(() -> stand, () -> Kosmetikwerte.VORGABE,
                () -> hand, name -> "freimarken:" + name, da::get, wer -> false,
                () -> uhr[0], NamensschildTest.faenger(protokolliert));

        Spielerprobe spieler(String name, int zahl, String welt, double x, double z) {
            Spielerprobe probe = new Spielerprobe(name, Spielerprobe.kennungAus(zahl))
                    .inWelt(welt);
            probe.anOrt(new Location(probe.spieler().getWorld(), x, 64, z));
            da.put(probe.kennung(), probe.spieler());
            return probe;
        }

        void traegtAura(Spielerprobe wer) {
            ablage.echte().erwirb(new Kosmetikstueck(wer.kennung(), Kosmetikart.AURA,
                    "aura-funken", wer.kennung(), 5L, AM));
            ablage.echte().waehle(wer.kennung(), Kosmetikart.AURA, "aura-funken");
            stand.erneuere(wer.spieler());
        }

        /** Laeuft bis zum naechsten Takt der Aura - zehn Ticks - bei dieser Uhr. */
        void takt(long ms) {
            uhr[0] = ms;
            for (int i = 0; i < Kosmetikwerte.VORGABE_AURA.taktTicks(); i++) {
                takt.run();
            }
        }
    }

    @Test
    @DisplayName("55a-10 - Spurtakt: still stehen -> nach stillstand-ms vier Funken im Kreis"
            + " auf Rumpfhoehe; ein Schritt beginnt neu; wer geht, wird vergessen")
    void auraImStand() {
        Auraprobe p = new Auraprobe();
        Spielerprobe anna = p.spieler("Anna", 5501, "freimarken:altfurt", 10.5, 10.5);
        p.traegtAura(anna);

        p.takt(0L);
        assertEquals(List.of(), p.gezeichnet, "der erste Blick ist kein Stillstand");
        p.takt(500L);
        assertEquals(List.of(), p.gezeichnet, "500 ms sind zu kurz");
        p.takt(1_000L);
        // Takt 3 (Tick 30): der Kreis um 3/16 gedreht, Halbmesser 0,6, Hoehe 64 + 1.
        assertEquals(List.of(
                "Anna partikel: electric_spark anzahl=1 sichtweite=32 bei 10.73/65.00/11.05",
                "Anna partikel: electric_spark anzahl=1 sichtweite=32 bei 9.95/65.00/10.73",
                "Anna partikel: electric_spark anzahl=1 sichtweite=32 bei 10.27/65.00/9.95",
                "Anna partikel: electric_spark anzahl=1 sichtweite=32 bei 11.05/65.00/10.27"),
                p.gezeichnet);

        // EIN SCHRITT: keine Aura - und die Zeit beginnt neu.
        anna.anOrt(new Location(anna.spieler().getWorld(), 12.5, 64, 10.5));
        p.takt(1_500L);
        p.takt(2_400L);
        assertEquals(4, p.gezeichnet.size(), "nach dem Schritt erst wieder nach 1000 ms: "
                + p.gezeichnet);
        p.takt(2_500L);
        assertEquals(8, p.gezeichnet.size(), p.gezeichnet.toString());
        assertTrue(p.gezeichnet.stream().skip(4).allMatch(z -> {
            String[] xyz = z.substring(z.lastIndexOf(' ') + 1).split("/");
            return Math.abs(Math.hypot(Double.parseDouble(xyz[0]) - 12.5,
                    Double.parseDouble(xyz[2]) - 10.5) - 0.6) < 0.01
                    && xyz[1].equals("65.00");
        }), "der Kreis folgt ihm an den neuen Ort: " + p.gezeichnet);

        // WER GEHT, WIRD VERGESSEN.
        assertEquals(1, p.takt.stillGemerkt());
        p.takt.beimVerlassen(new PlayerQuitEvent(anna.spieler(), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertEquals(0, p.takt.stillGemerkt());
    }

    @Test
    @DisplayName("55a-11 - Spurtakt: still im Gleitflug, im Sattel, als Zuschauer, unsichtbar,"
            + " versteckt oder in fremder Welt -> keine Aura; ohne Aura kein Merken")
    void auraNieDoppelt() {
        Auraprobe p = new Auraprobe();
        Entity pferd = (Entity) Proxy.newProxyInstance(Entity.class.getClassLoader(),
                new Class<?>[] {Entity.class}, (eigen, methode, werte) -> switch (
                        methode.getName()) {
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == werte[0];
                    case "toString" -> "Pferdeprobe";
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        List<Spielerprobe> alle = List.of(
                p.spieler("Gina", 5511, "freimarken:altfurt", 0.5, 0.5)
                        .mitAntworten(Map.of("isGliding", w -> Boolean.TRUE)),
                p.spieler("Rita", 5512, "freimarken:altfurt", 2.5, 0.5)
                        .mitAntworten(Map.of("getVehicle", w -> pferd)),
                p.spieler("Zoe", 5513, "freimarken:altfurt", 4.5, 0.5)
                        .imModus(GameMode.SPECTATOR),
                p.spieler("Uwe", 5514, "freimarken:altfurt", 6.5, 0.5).unsichtbar(),
                p.spieler("Vera", 5515, "freimarken:altfurt", 8.5, 0.5)
                        .mitMetadatum("vanished", true),
                p.spieler("Nora", 5516, "minecraft:altfurt", 10.5, 0.5));
        for (Spielerprobe wer : alle) {
            p.traegtAura(wer);
        }
        for (long ms = 0; ms <= 5_000L; ms += 500L) {
            p.takt(ms);
        }
        assertEquals(List.of(), p.gezeichnet);

        // DIE GEGENRICHTUNG: Mia steht still daneben und bekommt sie.
        Spielerprobe mia = p.spieler("Mia", 5517, "freimarken:altfurt", 12.5, 0.5);
        p.traegtAura(mia);
        p.takt(6_000L);
        p.takt(7_000L);
        assertEquals(4, p.gezeichnet.size(), p.gezeichnet.toString());
        assertTrue(p.gezeichnet.stream().allMatch(z -> z.startsWith("Mia ")),
                p.gezeichnet.toString());

        // Wer KEINE Aura traegt, wird nicht gemerkt - der Takt kostet ihn nichts.
        Auraprobe leer = new Auraprobe();
        leer.spieler("Otto", 5518, "freimarken:altfurt", 0.5, 0.5);
        leer.takt(0L);
        leer.takt(2_000L);
        assertEquals(0, leer.takt.stillGemerkt());
        assertEquals(List.of(), leer.gezeichnet);
    }

    @Test
    @DisplayName("55a-13 - eine alte Server-config ohne aura: und ohne aura-funken: keine"
            + " Klage, es gilt die Vorgabe; den Abschnitt nennt der Vorgabe-Abgleich, den"
            + " Posten der Leser - jeden genau einmal")
    void auraAlteConfig() throws Exception {
        String jar;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            jar = new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
        YamlConfiguration vorgabe = new YamlConfiguration();
        vorgabe.loadFromString(jar);
        // So liest das Plugin seine Datei: die Vorgabe des Jars als getDefaults().
        YamlConfiguration alt = new YamlConfiguration();
        alt.loadFromString(jar);
        alt.set("muenzhaus.kosmetik.aura", null);
        alt.set("muenzhaus.kosmetik.posten.aura-funken", null);
        alt.setDefaults(vorgabe);

        List<String> fehlen = Vorgabeabgleich.fehlende(alt);
        assertEquals(List.of("muenzhaus.kosmetik.aura.*"), fehlen.stream()
                .filter(p -> p.contains("aura")).toList(), fehlen.toString());

        var ergebnis = Kosmetikliste.ausKonfiguration(alt, Set.of("kuerbishut",
                "blumenkiste", "musikscheibe", "rathausglocke"), Wechselwerte.VORGABE);
        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(Kosmetikwerte.VORGABE_AURA, ergebnis.werte().aura());
        assertTrue(ergebnis.werte().posten("aura-funken").isEmpty(),
                "angelegt wird nichts - der Manager traegt den Posten beim Update nach");
        assertTrue(ergebnis.bericht().contains("Kosmetik: Die Vorgabe kennt 1 Posten, die in"
                + " der config fehlen: aura-funken. Sie sind nicht zu kaufen; angelegt wird"
                + " nichts (der Installer ergaenzt sie)."), ergebnis.bericht().toString());
        assertTrue(ergebnis.bericht().stream().noneMatch(z -> z.contains(".aura.")),
                "der Abschnitt steht nicht doppelt im Bericht: " + ergebnis.bericht());
    }

    @Test
    @DisplayName("55a-12 - verdrahtet: der Takt zeichnet die Aura im eigenen Takt, fragt den"
            + " Stand am Vorrang und bekommt die stetige Uhr; keine Bewegungswache")
    void auraVerdrahtet() {
        String takt = quelle("Spurtakt.java");
        assertTrue(takt.contains("if (tick % aura.taktTicks() == 0) { zeichneAura(jetzt, malt,"
                + " aura, sichtweite, erlaubt); }"), "der Takt zeichnet die Aura nicht");
        assertTrue(takt.contains("if (Spurregel.welcheArt(spieler.isGliding(),"
                + " spieler.getVehicle() != null, still) != Kosmetikart.AURA) { continue; }"),
                "die Aura fragt den Vorrang nicht");
        assertTrue(takt.contains("stillstand.vergiss(ereignis.getPlayer().getUniqueId());"),
                "der Stillstand wird beim Verlassen nicht vergessen");
        assertFalse(takt.contains("PlayerMoveEvent"), "die Aura misst nie je Bewegung");
        assertTrue(koerper("FreimarkenPlugin.java", "private void richteSpurenEin(")
                .contains("}, () -> System.nanoTime() / 1_000_000L, getLogger());"),
                "der Spurtakt bekommt die stetige Uhr nicht");
        assertTrue(quelle("Kosmetikstand.java").contains("Kosmetikart.REITSPUR,"
                + " Kosmetikart.AURA)) {"), "der Schnappschuss traegt die Aura nicht");
        assertEquals("glowstone_dust", Kosmetikmenue.gegenstand(Kosmetikart.AURA));
    }
}
