package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Wechselwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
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
        assertEquals(List.of("pfeilspur-funken", "flugspur-wolke", "reitspur-staub",
                "pfeilspur-sternschnuppe"), alle.subList(alle.size() - 4, alle.size()));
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
}
