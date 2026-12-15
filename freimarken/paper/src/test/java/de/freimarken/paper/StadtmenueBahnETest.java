package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bahn E [09.12.2026, E12]: die Anker und die Haken der Bahn E. */
@DisplayName("Stadtmenue - Anker und Haken (Bahn E)")
class StadtmenueBahnETest {

    /** Je Datei die Zahl der Anker von Bahn D - Bahn E hat genau so viele (Stand Merge 11). */
    private static final Map<String, Integer> ANKER = Map.ofEntries(
            Map.entry("core/src/main/java/de/freimarken/kern/Buchungsgrund.java", 3),
            Map.entry("core/src/main/java/de/freimarken/kern/Wirtschaftsgruppe.java", 2),
            Map.entry("core/src/test/java/de/freimarken/kern/WirtschaftsgruppeTest.java", 1),
            Map.entry("daten/src/main/java/de/freimarken/daten/Datenbank.java", 2),
            Map.entry("daten/src/test/java/de/freimarken/daten/SchemaTest.java", 1),
            Map.entry("paper/src/main/java/de/freimarken/paper/Einzeiler.java", 2),
            Map.entry("paper/src/main/java/de/freimarken/paper/Figurenliste.java", 1),
            // [N49] +6 R49-Anker (Felder, Anmeldung, Leser, Bericht, Beenden, Methoden).
            Map.entry("paper/src/main/java/de/freimarken/paper/FreimarkenPlugin.java", 10),
            Map.entry("paper/src/main/java/de/freimarken/paper/Hilfeplan.java", 7),
            Map.entry("paper/src/main/java/de/freimarken/paper/MarkSatz.java", 1),
            Map.entry("paper/src/main/java/de/freimarken/paper/Sprachschluessel.java", 1),
            // [N49] +1 R49-Anker im Abschnitt farmschutz.
            Map.entry("paper/src/main/resources/config.yml", 2),
            Map.entry("paper/src/main/resources/plugin.yml", 1),
            // [N49] +1 R49-Anker (eigener Satzbereich je Bahn).
            Map.entry("paper/src/main/resources/sprache-vorlage.yml", 3),
            Map.entry("paper/src/test/java/de/freimarken/paper/BildGleichTest.java", 1),
            Map.entry("paper/src/test/java/de/freimarken/paper/GrenzeTest.java", 8),
            Map.entry("paper/src/test/java/de/freimarken/paper/HilfeBefehlTest.java", 3),
            Map.entry("paper/src/test/java/de/freimarken/paper/SprachstandTest.java", 1),
            Map.entry("paper/src/test/java/de/freimarken/paper/VorlageTest.java", 2),
            // [N49] +1 R49-Anker auf der Seite farmschutz.
            Map.entry("../app/assets/freimarken_felder.yml", 15));

    /**
     * Die Ankerworte zusammengesetzt: Stuende das Wort im Klartext hier, faende die
     * Ankersuche (grep) diese Probe als Ankerdatei, und eine naechste Bahn verdoppelte es.
     */
    private static final String ANKERWORT = "BAHN-";
    private static final String D = ANKERWORT + "D";
    private static final String E = ANKERWORT + "E";

    /** .../freimarken/paper/src/main/java/de/freimarken/paper -> .../freimarken */
    private static Path wurzel() {
        Path ordner = Quellen.ordner();
        assertTrue(ordner != null, "Quellordner nicht gefunden");
        Path wurzel = ordner;
        for (int schritt = 0; schritt < 7; schritt++) {
            wurzel = wurzel.getParent();
        }
        return wurzel;
    }

    private static int zaehle(String text, String folge) {
        int zahl = 0;
        for (int i = text.indexOf(folge); i >= 0; i = text.indexOf(folge, i + 1)) {
            zahl++;
        }
        return zahl;
    }

    @Test
    @DisplayName("31ua-01 - Ankertafel: je Datei so viele Anker der Bahn E wie der Bahn D, E als"
            + " naechster Anker unter D")
    void ankertafel() throws Exception {
        Path wurzel = wurzel();
        List<String> falsch = new ArrayList<>();
        for (var eintrag : ANKER.entrySet()) {
            Path datei = wurzel.resolve(eintrag.getKey()).normalize();
            assertTrue(Files.isRegularFile(datei), "fehlt: " + datei);
            String text = Files.readString(datei, StandardCharsets.UTF_8);
            int d = zaehle(text, D);
            int e = zaehle(text, E);
            if (d != eintrag.getValue() || e != d) {
                falsch.add(eintrag.getKey() + ": D=" + d + " E=" + e + " erwartet "
                        + eintrag.getValue());
            }
            // Je D-Anker ist der naechste Anker darunter sein E-Anker (gleiche Einrueckung);
            // Bahn E baut nur darueber.
            String[] zeilen = text.split("\n", -1);
            for (int i = 0; i < zeilen.length; i++) {
                if (!zeilen[i].contains(D)) {
                    continue;
                }
                String erwartet = zeilen[i].replace(D, E);
                int k = i + 1;
                while (k < zeilen.length && !zeilen[k].contains(ANKERWORT)) {
                    k++;
                }
                if (k >= zeilen.length || !zeilen[k].equals(erwartet)) {
                    falsch.add(eintrag.getKey() + ":" + (i + 1) + " ohne E-Anker darunter");
                }
            }
        }
        assertEquals(List.of(), falsch);
    }

    @Test
    @DisplayName("31ua-02 - die drei Haken der Bahn E werden je genau einmal aufgerufen")
    void hakenEinmal() {
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(p -> p.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(plugin, "richteBahnEEin();"));
        assertEquals(1, Quellen.zaehle(plugin, "geaendert.addAll(uebernimmBahnE(getConfig()));"));
        assertEquals(1, Quellen.zaehle(plugin, "this::beendeBahnE"));
    }

    // --- Block 1: das Stadtmenue -----------------------------------------------------------

    private static String datei(String name) {
        return Quellen.text(Quellen.alle().stream()
                .filter(p -> p.getFileName().toString().equals(name))
                .findFirst().orElseThrow());
    }

    @Test
    @DisplayName("31ua-03 - /freistadt ohne Argument: die Wurzel fragt erst das Stadtmenue,"
            + " sonst die Liste; liste bleibt die Liste; das Plugin schliesst es an")
    void wurzelOeffnetMenue() {
        String befehle = datei("FreistadtBefehle.java");
        assertEquals(1, Quellen.zaehle(befehle, ".executes(this::wurzel)"));
        // liste und raeumen ohne Namen zeigen weiter die Liste - die Wurzel nicht mehr.
        assertEquals(2, Quellen.zaehle(befehle, ".executes(this::zeigeListe)"));
        int wurzel = befehle.indexOf("int wurzel(CommandContext");
        assertTrue(wurzel > 0);
        String rumpf = befehle.substring(wurzel, befehle.indexOf("\n    }\n", wurzel));
        assertTrue(rumpf.contains("stadtmenue.test(spieler)"), rumpf);
        assertTrue(rumpf.indexOf("stadtmenue.test(spieler)")
                < rumpf.indexOf("return zeigeListe(zusammenhang);"), rumpf);
        String plugin = datei("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(plugin,
                ".mitStadtmenue(b -> freistadtBefehle = b, this::oeffneStadtmenue)"));
        assertEquals(1, Quellen.zaehle(plugin,
                "ortsmenues.melde(Stadtmenue.MENUE, stadtmenue, FreistadtBefehle.RECHT);"));
        assertEquals(1, Quellen.zaehle(plugin, "ortsfiguren.gibZweiteQuelle(this::stadtfigur);"));
        assertEquals(1, Quellen.zaehle(datei("Ortsfiguren.java"), "return zweiteQuelle.apply(id);"));
        assertTrue(Figurenliste.MENUES.contains(Stadtmenue.MENUE));
    }

    @Test
    @DisplayName("31ua-04 - Befehl und Menue rufen dieselbe Naht; das Buch wird je Tat nur in"
            + " der Naht gerufen")
    void dieselbeNaht() {
        String befehle = datei("FreistadtBefehle.java");
        for (String befehl : List.of("sende(spieler, baueAus(spieler,",
                "sende(spieler, hebeAb(spieler,", "sende(spieler, kasse(spieler,",
                "sende(spieler, setzeGebuehr(spieler,",
                "benenne(spieler, spieler.getLocation().getBlockX(),")) {
            assertEquals(1, Quellen.zaehle(befehle, befehl), befehl);
        }
        for (String buch : List.of("buch.baueAus(", "buch.hebeAb(", "buch.setzeGebuehr(",
                "buch.kassenverlauf(")) {
            assertEquals(1, Quellen.zaehle(befehle, buch), buch);
        }
        String menue = datei("Stadtmenue.java");
        for (String naht : List.of("b.baueAus(wer, x, z, zahl(", "b.setzeGebuehr(wer, x, z, zahl(",
                "b.kasse(wer, x, z)", "b.hebeAb(wer, figur.x(), figur.z(),",
                "b.benenne(wer, figur.x(), figur.z(), text, false)")) {
            assertEquals(1, Quellen.zaehle(menue, naht), naht);
        }
        // Kein eigener Weg ins Buch aus dem Menue.
        for (String verboten : List.of("buch().baueAus(", "buch().hebeAb(",
                "buch().setzeGebuehr(", "buch().umbenennen(")) {
            assertEquals(0, Quellen.zaehle(menue, verboten), verboten);
        }
    }

    @Test
    @DisplayName("31ua-05 - Ausbau-Ja traegt die Zielstufe im Seitennamen; ein zweites Ja"
            + " ist dieselbe Zielstufe")
    void ausbauMitZielstufe() {
        String menue = datei("Stadtmenue.java");
        assertEquals(1, Quellen.zaehle(menue, "new Menuetafel.Ziel.Seite(TU_AUSBAU + ziel)"));
        assertEquals(1, Quellen.zaehle(menue, "int ziel = ent.stufe() + 1;"));
        assertEquals(3, Stadtmenue.zahl("3"));
        assertEquals(-1, Stadtmenue.zahl(""));
        assertEquals(-1, Stadtmenue.zahl("-2"));
        assertEquals(-1, Stadtmenue.zahl("1234567"));
        // Das Buch kauft nur bisher+1, sonst STUFE_VERALTET - die Zielstufe geht unveraendert
        // hinein (kein "naechste Stufe" im Menue gerechnet).
        String buch = Quellen.text(wurzel().resolve(
                "core/src/main/java/de/freimarken/kern/Freistadtbuch.java"));
        assertTrue(buch.contains("if (zielstufe != bisher + 1) {"));
    }

    @Test
    @DisplayName("31ua-06 - ein Fremder sieht keine Tat: graue Knoepfe ohne Ziel")
    void fremderOhneTat() {
        Menuetafel.Eintrag grau = Stadtmenue.tat(20, false, StadtmenueSatz.AUSBAU_NAME,
                StadtmenueSatz.AUSBAU_ERKLAERUNG, "bricks", Stadtmenue.AUSBAU);
        assertTrue(grau.ziel() instanceof Menuetafel.Ziel.Nichts, grau.toString());
        assertEquals(StadtmenueSatz.NUR_BESITZER, grau.erklaerung());
        Menuetafel.Eintrag knopf = Stadtmenue.tat(20, true, StadtmenueSatz.AUSBAU_NAME,
                StadtmenueSatz.AUSBAU_ERKLAERUNG, "bricks", Stadtmenue.AUSBAU);
        assertEquals(new Menuetafel.Ziel.Seite(Stadtmenue.AUSBAU), knopf.ziel());
        String menue = datei("Stadtmenue.java");
        for (String tat : List.of("tat(20, besitzer && fenster != null,", "tat(22, besitzer,",
                "tat(24, besitzer,", "tat(24, s.gehoert(wer.getUniqueId()) && fenster != null,")) {
            assertEquals(1, Quellen.zaehle(menue, tat), tat);
        }
    }

    @Test
    @DisplayName("31ua-07 - Abheben: die Naht fragt RECHT_KASSE vor dem Buch; Betrag nur"
            + " Ziffern ueber null")
    void abhebenMitRecht() {
        String befehle = datei("FreistadtBefehle.java");
        int naht = befehle.indexOf("List<Component> hebeAb(Player spieler, int x, int z,");
        assertTrue(naht > 0);
        String rumpf = befehle.substring(naht, befehle.indexOf("\n    }\n", naht));
        int recht = rumpf.indexOf("if (!spieler.hasPermission(RECHT_KASSE)) {");
        assertTrue(recht > 0, rumpf);
        assertTrue(recht < rumpf.indexOf("buch.hebeAb("), rumpf);
        assertTrue(Stadtmenue.betragBrauchbar("250"));
        assertTrue(Stadtmenue.betragBrauchbar(" 7 "));
        assertTrue(!Stadtmenue.betragBrauchbar("0"));
        assertTrue(!Stadtmenue.betragBrauchbar("-5"));
        assertTrue(!Stadtmenue.betragBrauchbar("1e3"));
        assertTrue(!Stadtmenue.betragBrauchbar("1234567890123"));
    }

    @Test
    @DisplayName("31ua-08 - die Stadtfigur: Kennung aus der Stadtkasse, nie aus der"
            + " Parzellennummer; fremde Kennungen kennt sie nicht")
    void kennungAusKasse() {
        String menue = datei("Stadtmenue.java");
        assertEquals(1, Quellen.zaehle(menue, "return KENNUNG + stadt.kasse();"));
        assertEquals(0, Quellen.zaehle(menue, "KENNUNG + stadt.id()"));
        assertEquals(null, Stadtmenue.figurZu("schmied-1", List.of(), null, "w",
                Ratsherrliste.Werte.VORGABE, de.freimarken.kern.Ratsherrorte.leer()));
        assertEquals(null, Stadtmenue.figurZu(Stadtmenue.KENNUNG + "x", List.of(), null, "w",
                Ratsherrliste.Werte.VORGABE, de.freimarken.kern.Ratsherrorte.leer()));
        assertEquals(null, Stadtmenue.figurZu(null, List.of(), null, "w",
                Ratsherrliste.Werte.VORGABE, de.freimarken.kern.Ratsherrorte.leer()));
    }
}
