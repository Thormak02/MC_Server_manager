package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Abschnitt {@code fundstuecke:} - Belohnungen und Stellen aus der Datei.
 *
 * <p>Die Probenumgebung setzt ihre Zahlen selbst, wo sie Werte prueft; nur Probe 1 haelt
 * die ausgelieferte Datei gegen die Vorgabe.
 */
@DisplayName("Die Fundliste")
class FundlisteTest {

    /** Altfurt mit einer Kante, die alles aufnimmt, was diese Proben tippen. */
    private static final Map<String, Integer> KANTEN = Map.of("altfurt", 800);

    private static YamlConfiguration datei(String... zeilen) {
        var inhalt = new StringBuilder();
        for (String zeile : zeilen) {
            inhalt.append(zeile).append('\n');
        }
        var gelesen = new YamlConfiguration();
        try {
            gelesen.loadFromString(inhalt.toString());
        } catch (org.bukkit.configuration.InvalidConfigurationException kaputt) {
            throw new IllegalStateException("Die Probe tippt kein gueltiges YAML", kaputt);
        }
        return gelesen;
    }

    /** Ein Abschnitt mit eigenen Betraegen und diesen Stellen darunter. */
    private static YamlConfiguration mitStellen(String... stellen) {
        String[] kopf = {
            "fundstuecke:",
            "  welt: altfurt",
            "  stufen:",
            "    leicht: { mark: 10 }",
            "    mittel: { mark: 20 }",
            "    schwer: { mark: 30, kosmetik: titel-wanderer }",
            "  alle: { mark: 40, kosmetik: titel-baumeister }",
            "  stellen:"};
        String[] alles = new String[kopf.length + stellen.length];
        System.arraycopy(kopf, 0, alles, 0, kopf.length);
        System.arraycopy(stellen, 0, alles, kopf.length, stellen.length);
        return datei(alles);
    }

    private static Fundliste.Ergebnis lies(YamlConfiguration datei) {
        return Fundliste.ausKonfiguration(datei, KANTEN, Kosmetikwerte.VORGABE);
    }

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt genau die Vorgabe, klaglos und ohne Stellen")
    void ausgelieferteDatei() throws Exception {
        try (var strom = Fundliste.class.getResourceAsStream("/config.yml")) {
            var gelesen = lies(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));

            assertEquals(List.of(), gelesen.klagen());
            assertEquals(Fundwerte.VORGABE, gelesen.werte());
            assertEquals("altfurt", gelesen.welt());
            assertTrue(gelesen.verzeichnis().leer(), "ab Werk keine Stelle");
            assertEquals(List.of("Keine Fundstuecke: fundstuecke.stellen ist leer. Die"
                    + " Bauseite traegt sie ein, sobald Altfurt steht. Belohnungen: leicht 250"
                    + " Mark, mittel 750 Mark, schwer 2000 Mark + titel-spurensucher, alle"
                    + " 5000 Mark + titel-entdecker. NUR BEIM START gelesen."),
                    gelesen.bericht());
        }
    }

    @Test
    @DisplayName("2 - die Form der Bauseite: Klick und Ort in einer Zeile, Umlaut im Titel")
    void formDerBauseite() {
        var gelesen = lies(mitStellen(
                "    brunnenei: { art: klick, stufe: leicht, bereich: stadt,"
                        + " block: [23, -57, 0], titel: \"Ein Ei im Brunnen\" }",
                "    kirchturm: { art: ort, stufe: schwer, bereich: umland,"
                        + " von: [61, 66, -54], bis: [55, 60, -60], titel: \"\u00dcber den D\u00e4chern\" }"));

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(new Fundstelle("brunnenei", Fundstelle.Art.KLICK, Fundstelle.Stufe.LEICHT,
                Fundstelle.Bereich.STADT, new Quader(23, -57, 0, 23, -57, 0),
                "Ein Ei im Brunnen"), gelesen.verzeichnis().mitNamen("brunnenei"));
        assertEquals(new Fundstelle("kirchturm", Fundstelle.Art.ORT, Fundstelle.Stufe.SCHWER,
                Fundstelle.Bereich.UMLAND, new Quader(55, 60, -60, 61, 66, -54),
                "\u00dcber den D\u00e4chern"), gelesen.verzeichnis().mitNamen("kirchturm"));
        assertEquals(new Fundwerte.Belohnung(30L, Optional.of("titel-wanderer")),
                gelesen.werte().fuer(Fundstelle.Stufe.SCHWER));
        assertEquals(new Fundwerte.Belohnung(40L, Optional.of("titel-baumeister")),
                gelesen.werte().alle());
        assertEquals(new Fundwerte.Belohnung(10L), gelesen.werte().fuer(Fundstelle.Stufe.LEICHT));
        assertTrue(gelesen.bericht().getFirst().startsWith("Fundstuecke in altfurt: 2 ("),
                gelesen.bericht().getFirst());
    }

    @Test
    @DisplayName("3 - ein kaputter Eintrag faellt GANZ weg, mit einer Klage, die ihn nennt")
    void kaputteEintraege() {
        var gelesen = lies(mitStellen(
                "    ohneart: { stufe: leicht, bereich: stadt, block: [1, -60, 1], titel: A }",
                "    falschestufe: { art: klick, stufe: knifflig, bereich: stadt,"
                        + " block: [2, -60, 1], titel: B }",
                "    falscherbereich: { art: klick, stufe: leicht, bereich: wald,"
                        + " block: [3, -60, 1], titel: C }",
                "    ohnetitel: { art: klick, stufe: leicht, bereich: stadt, block: [4, -60, 1] }",
                "    zweibloecke: { art: klick, stufe: leicht, bereich: stadt,"
                        + " block: [5, -60], titel: D }",
                "    kommazahl: { art: klick, stufe: leicht, bereich: stadt,"
                        + " block: [6.5, -60, 1], titel: E }",
                "    ohnebis: { art: ort, stufe: leicht, bereich: stadt, von: [7, -60, 1],"
                        + " titel: F }",
                "    riese: { art: ort, stufe: leicht, bereich: stadt, von: [0, -60, 100],"
                        + " bis: [40, -20, 140], titel: G }",
                "    1ei: { art: klick, stufe: leicht, bereich: stadt, block: [8, -60, 1],"
                        + " titel: H }",
                "    gut: { art: klick, stufe: mittel, bereich: umland, block: [9, -60, 1],"
                        + " titel: I }"));

        assertEquals(List.of("gut"), gelesen.verzeichnis().alle().stream()
                .map(Fundstelle::schluessel).toList(), gelesen.klagen().toString());
        assertEquals(9, gelesen.klagen().size(), gelesen.klagen().toString());
        for (String name : List.of("ohneart.art", "falschestufe.stufe",
                "falscherbereich.bereich", "ohnetitel", "zweibloecke.block",
                "kommazahl.block", "ohnebis.bis", "riese", "1ei")) {
            assertTrue(gelesen.klagen().stream().anyMatch(klage ->
                    klage.startsWith("fundstuecke.stellen." + name)),
                    name + " fehlt in " + gelesen.klagen());
        }
    }

    @Test
    @DisplayName("4 - zwei Klicks auf einem Block und zwei sich schneidende Orte fallen BEIDE weg")
    void doppelteUndUeberschneidungen() {
        var gelesen = lies(mitStellen(
                "    ei1: { art: klick, stufe: leicht, bereich: stadt, block: [1, -60, -1],"
                        + " titel: A }",
                "    ei2: { art: klick, stufe: mittel, bereich: stadt, block: [1, -60, -1],"
                        + " titel: B }",
                "    turm1: { art: ort, stufe: schwer, bereich: stadt, von: [10, -60, 0],"
                        + " bis: [12, -58, 2], titel: C }",
                "    turm2: { art: ort, stufe: schwer, bereich: stadt, von: [12, -58, 2],"
                        + " bis: [14, -56, 4], titel: D }",
                "    eiimturm: { art: klick, stufe: leicht, bereich: stadt,"
                        + " block: [11, -59, 1], titel: E }"));

        assertEquals(List.of("eiimturm"), gelesen.verzeichnis().alle().stream()
                .map(Fundstelle::schluessel).toList(),
                "ein Klick in einem Ort ist erlaubt - das sind zwei Taten");
        assertEquals(2, gelesen.klagen().size(), gelesen.klagen().toString());
    }

    @Test
    @DisplayName("5 - hinter der Weltgrenze und ohne bekannte Welt gilt keine Stelle")
    void weltUndGrenze() {
        var aussen = Fundliste.ausKonfiguration(mitStellen(
                "    weit: { art: klick, stufe: leicht, bereich: umland,"
                        + " block: [5000, -60, 0], titel: A }",
                "    nah: { art: klick, stufe: leicht, bereich: umland,"
                        + " block: [-50, -60, -50], titel: B }"),
                Map.of("altfurt", 200), Kosmetikwerte.VORGABE);

        assertEquals(List.of("nah"), aussen.verzeichnis().alle().stream()
                .map(Fundstelle::schluessel).toList());
        assertEquals(1, aussen.klagen().size(), aussen.klagen().toString());

        var ohneWelt = Fundliste.ausKonfiguration(mitStellen(
                "    nah: { art: klick, stufe: leicht, bereich: umland,"
                        + " block: [-50, -60, -50], titel: B }"),
                Map.of("marktstadt", 200), Kosmetikwerte.VORGABE);

        assertTrue(ohneWelt.verzeichnis().leer());
        assertTrue(ohneWelt.klagen().getFirst().startsWith("fundstuecke.welt ist \"altfurt\""),
                ohneWelt.klagen().toString());
    }

    @Test
    @DisplayName("6 - eine Kosmetik, die es nicht gibt oder die einer Stadt gehoert, faellt weg")
    void kosmetikGeprueft() {
        var gelesen = lies(datei(
                "fundstuecke:",
                "  welt: altfurt",
                "  stufen:",
                "    leicht: { mark: 10, kosmetik: gibt-es-nicht }",
                "    mittel: { mark: 20, kosmetik: stadtbanner-kreuz }",
                "    schwer: { mark: 30, kosmetik: \"\" }",
                "  alle: { mark: 40, kosmetik: [titel-wanderer] }",
                "  stellen: {}"));

        assertEquals(new Fundwerte.Belohnung(10L), gelesen.werte().fuer(Fundstelle.Stufe.LEICHT),
                "die Mark bleiben, die Kosmetik faellt weg");
        assertEquals(new Fundwerte.Belohnung(20L), gelesen.werte().fuer(Fundstelle.Stufe.MITTEL));
        assertEquals(new Fundwerte.Belohnung(30L), gelesen.werte().fuer(Fundstelle.Stufe.SCHWER),
                "eine leere Kosmetik ist keine - und keine Klage");
        assertEquals(new Fundwerte.Belohnung(40L), gelesen.werte().alle());
        assertEquals(3, gelesen.klagen().size(), gelesen.klagen().toString());
        assertTrue(gelesen.klagen().get(0).startsWith("fundstuecke.alle.kosmetik ist"),
                gelesen.klagen().toString());
        assertTrue(gelesen.klagen().get(1).contains("\"gibt-es-nicht\""),
                gelesen.klagen().toString());
        assertTrue(gelesen.klagen().get(2).contains("Schmuck einer Freistadt"),
                gelesen.klagen().toString());
    }

    @Test
    @DisplayName("7 - die Vorgabe geht durch dieselben Riegel: fehlt der Titel im Muenzhaus, klagt der Start")
    void werkswertGeprueft() {
        Kosmetikwerte ohneFundtitel = Kosmetikwerte.VORGABE.mitPosten(
                Kosmetikwerte.VORGABE.posten().stream()
                        .filter(posten -> !posten.schluessel().equals("titel-entdecker"))
                        .toList());

        var gelesen = Fundliste.ausKonfiguration(datei("andere: 1"), KANTEN, ohneFundtitel);

        assertEquals(new Fundwerte.Belohnung(5_000L), gelesen.werte().alle());
        assertEquals(1, gelesen.klagen().size(), gelesen.klagen().toString());
        assertTrue(gelesen.klagen().getFirst().contains("\"titel-entdecker\""),
                gelesen.klagen().toString());
    }

    @Test
    @DisplayName("8 - eine kaputte Belohnung gilt ab Werk und wird genannt")
    void kaputteBelohnung() {
        var gelesen = lies(datei(
                "fundstuecke:",
                "  welt: altfurt",
                "  stufen:",
                "    leicht: { mark: -5 }",
                "    mittel: { mark: 2.5 }",
                "  alle: { kosmetik: titel-entdecker }",
                "  stellen: {}"));

        assertEquals(Fundwerte.VORGABE.fuer(Fundstelle.Stufe.LEICHT),
                gelesen.werte().fuer(Fundstelle.Stufe.LEICHT));
        assertEquals(Fundwerte.VORGABE.fuer(Fundstelle.Stufe.MITTEL),
                gelesen.werte().fuer(Fundstelle.Stufe.MITTEL));
        assertEquals(Fundwerte.VORGABE.fuer(Fundstelle.Stufe.SCHWER),
                gelesen.werte().fuer(Fundstelle.Stufe.SCHWER), "fehlt ganz - Vorgabe");
        assertEquals(Fundwerte.VORGABE.alle(), gelesen.werte().alle(),
                "mark fehlt - Vorgabe; die Kosmetik bleibt");
        // KLAGE nur fuer einen Wert, der DA ist und nicht taugt; eine FEHLENDE Zeile ist
        // eine Berichtzeile - ein Update ueberschreibt die config.yml nie.
        assertEquals(List.of("fundstuecke.stufen.leicht.mark", "fundstuecke.stufen.mittel.mark"),
                gelesen.klagen().stream().map(klage -> klage.substring(0, klage.indexOf(' ')))
                        .toList());
        assertTrue(gelesen.bericht().contains("fundstuecke.stufen.schwer steht nicht in deiner"
                + " config.yml - es gilt 2000 Mark + titel-spurensucher. Eine vorhandene Datei"
                + " wird beim Update nie ueberschrieben; die Zeile muss von Hand hinein, sonst"
                + " ist der Wert nicht einstellbar."), gelesen.bericht().toString());
        assertTrue(gelesen.bericht().stream().anyMatch(zeile -> zeile.startsWith(
                "fundstuecke.alle.mark steht nicht in deiner config.yml - es gilt 5000 Mark.")),
                gelesen.bericht().toString());
    }

    @Test
    @DisplayName("9 - die Form des Installers: nur die Stellen - Welt und Belohnungen ab Werk, klaglos")
    void nurDieStellen() {
        var gelesen = lies(datei(
                "fundstuecke:",
                "  stellen:",
                "    brunnenei: { art: klick, stufe: leicht, bereich: stadt,"
                        + " block: [23, -57, 0], titel: \"Ein Ei im Brunnen\" }"));

        assertEquals(List.of(), gelesen.klagen(), "eine aeltere Datei ist nicht kaputt");
        assertEquals("altfurt", gelesen.welt());
        assertEquals(Fundwerte.VORGABE, gelesen.werte());
        assertEquals(List.of("brunnenei"), gelesen.verzeichnis().alle().stream()
                .map(Fundstelle::schluessel).toList());
        assertEquals(List.of("fundstuecke.welt", "fundstuecke.stufen.leicht",
                "fundstuecke.stufen.mittel", "fundstuecke.stufen.schwer", "fundstuecke.alle",
                "Fundstuecke"), gelesen.bericht().stream()
                        .map(zeile -> zeile.substring(0, zeile.indexOf(' '))).toList(),
                "je fehlende Zeile eine Berichtzeile, dann die Rechenprobe");
    }

    @Test
    @DisplayName("10 - fehlt der ganze Abschnitt, gilt die Vorgabe ohne Stellen - und der Bericht sagt es")
    void ohneAbschnitt() {
        var gelesen = lies(datei("andere: 1"));

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Fundwerte.VORGABE, gelesen.werte());
        assertTrue(gelesen.verzeichnis().leer());
        assertTrue(gelesen.bericht().getFirst().startsWith("fundstuecke steht nicht in deiner"
                + " config.yml"), gelesen.bericht().toString());
    }
}
