package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Mitgliedsbeleg;
import de.freimarken.kern.Mitgliedsweissliste;
import de.freimarken.kern.Rangwerte;
import de.freimarken.kern.SpeicherBerufe;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.SpeicherMitglieder;
import de.freimarken.kern.SpeicherRaenge;
import de.freimarken.kern.SpeicherSpielzeit;
import de.freimarken.kern.SpeicherTeam;
import de.freimarken.kern.Teamwerte;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn C, Runde 2 [08.12.2026, Teil 8 M2]: Die Mitgliedsrechte WIRKEN - dritte Quelle im
 * einen Anhaengsel, Ablauf im Takt, sofortiges Setzen, Vogtei-Absage, Erinnerung - und die
 * C1-Reste. Tafeln 31ml-31mn.
 */
class MitgliedsrechteBahnCTest {

    private static final Instant JETZT = Instant.parse("2026-12-08T12:00:00Z");
    private static final String STIFTER = "freimarken.mitgliedsstufe.stifter";
    private static final String FOERDERER = "freimarken.mitgliedsstufe.foerderer";
    private static final String VOGTEI = "freimarken.welt.vogtei";
    private static final String EXTRA = "freimarken.extra.parzellen.2";

    private final AtomicReference<Instant> uhr = new AtomicReference<>(JETZT);
    private SpeicherMitglieder ablage;
    private Griff griff;
    private List<String> heimgeholt;
    private int erinnerungTage;

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void frisch() {
        uhr.set(JETZT);
        ablage = new SpeicherMitglieder();
        griff = new Griff();
        heimgeholt = new ArrayList<>();
        erinnerungTage = 7;
    }

    // --- Rechtebuendel ---------------------------------------------------------------

    @Test
    @DisplayName("C2: drei Quellen in EINER Menge - Rang, Team und Mitglied")
    void dreiQuellen() {
        Set<String> ohne = Rechtebuendel.fuer(Rangwerte.VORGABE, null,
                Teamwerte.VORGABE, null);
        Set<String> mit = Rechtebuendel.fuer(Rangwerte.VORGABE, null,
                Teamwerte.VORGABE, null, Set.of(STIFTER, EXTRA));
        assertTrue(mit.containsAll(ohne), "Rangrechte muessen bleiben: " + mit);
        assertTrue(mit.contains(STIFTER) && mit.contains(EXTRA), mit.toString());
        assertEquals(ohne.size() + 2, mit.size());
        assertEquals(ohne, Rechtebuendel.fuer(Rangwerte.VORGABE, null,
                Teamwerte.VORGABE, null, null));
    }

    // --- Mitgliedsfrage --------------------------------------------------------------

    @Test
    @DisplayName("C2: Mitgliedsfrage - hoechste Stufe nach der LISTE, nicht alphabetisch")
    void hoechsteStufe() {
        assertEquals(Optional.of("stifter"), Mitgliedsfrage.hoechste(
                Set.of(FOERDERER, STIFTER), List.of("foerderer", "stifter")));
        // Umgekehrte Liste: Jetzt ist foerderer die hoechste - alphabetisch-letzt waere
        // stifter, alphabetisch-erst ebenfalls foerderer, darum beide Richtungen.
        assertEquals(Optional.of("foerderer"), Mitgliedsfrage.hoechste(
                Set.of(FOERDERER, STIFTER), List.of("stifter", "foerderer")));
        assertEquals(Optional.of("stifter"), Mitgliedsfrage.hoechste(
                Set.of(STIFTER, FOERDERER), List.of("stifter", "foerderer").reversed()));
        assertEquals(Optional.empty(), Mitgliedsfrage.hoechste(Set.of(EXTRA),
                List.of("foerderer", "stifter")));
        assertEquals(Optional.empty(), Mitgliedsfrage.hoechste(
                Set.of("freimarken.mitgliedsstufe.gold"), List.of("foerderer", "stifter")));
    }

    // --- Rangwache + Mitgliederstand -------------------------------------------------

    @Test
    @DisplayName("C2: Beitritt gibt die gueltigen Knoten, ein abgelaufener fehlt")
    void beitrittGueltigeKnoten() {
        setze("FM-1", 1, STIFTER, JETZT.plus(Duration.ofDays(20)));
        setze("FM-2", 1, EXTRA, JETZT.minusSeconds(1));
        Spielerprobe anna = spieler(1);
        Rangwache wache = wache();
        wache.beimBeitritt(new PlayerJoinEvent(anna.spieler(), Component.empty()));
        assertTrue(griff.von(anna).contains(STIFTER), griff.von(anna).toString());
        assertFalse(griff.von(anna).contains(EXTRA), griff.von(anna).toString());
        assertTrue(griff.von(anna).contains("freimarken.stufe.reisender"),
                "die Rangrechte bleiben: " + griff.von(anna));
        assertEquals(1, griff.anhaengsel, "EIN Anhaengsel, kein zweites");
    }

    @Test
    @DisplayName("C2: Ablauf im Takt - Knoten weg, Satz einmal, holeHeim GENAU einmal")
    void ablaufImTakt() {
        setze("FM-1", 2, STIFTER, JETZT.plusSeconds(90));
        setze("FM-1", 2, VOGTEI, JETZT.plusSeconds(90));
        Spielerprobe anna = spieler(2);
        Rangwache wache = wache();
        wache.beimBeitritt(new PlayerJoinEvent(anna.spieler(), Component.empty()));
        assertTrue(griff.von(anna).contains(VOGTEI));
        wache.imTakt(anna.spieler());
        assertEquals(List.of(), heimgeholt, "solange es gilt, holt niemand heim");

        uhr.set(JETZT.plusSeconds(120));
        wache.imTakt(anna.spieler());
        assertFalse(griff.von(anna).contains(VOGTEI), griff.von(anna).toString());
        assertFalse(griff.von(anna).contains(STIFTER));
        assertTrue(griff.von(anna).contains("freimarken.stufe.reisender"));
        assertEquals(List.of(anna.spieler().getName()), heimgeholt);
        assertEquals(1, anna.chatBild().stream()
                .filter(zeile -> zeile.contains("abgelaufen")).count(), anna.chatBild()
                .toString());

        wache.imTakt(anna.spieler());
        assertEquals(1, heimgeholt.size(), "der naechste Takt holt nicht noch einmal");
        assertEquals(1, anna.chatBild().stream()
                .filter(zeile -> zeile.contains("abgelaufen")).count());
    }

    @Test
    @DisplayName("C2: nur ein Extra-Knoten laeuft ab - heimholen ja, Satz nein")
    void teilverlustOhneSatz() {
        setze("FM-1", 3, STIFTER, JETZT.plus(Duration.ofDays(20)));
        setze("FM-2", 3, EXTRA, JETZT.plusSeconds(30));
        Spielerprobe anna = spieler(3);
        Rangwache wache = wache();
        wache.beimBeitritt(new PlayerJoinEvent(anna.spieler(), Component.empty()));
        uhr.set(JETZT.plusSeconds(60));
        wache.imTakt(anna.spieler());
        assertEquals(1, heimgeholt.size());
        assertTrue(anna.chatBild().stream().noneMatch(z -> z.contains("abgelaufen")),
                anna.chatBild().toString());
    }

    @Test
    @DisplayName("C2: Verlassen leert den Speicher")
    void verlassenLeert() {
        setze("FM-1", 4, STIFTER, JETZT.plus(Duration.ofDays(20)));
        Spielerprobe anna = spieler(4);
        Mitgliederstand stand = stand();
        Rangwache wache = wache(stand);
        wache.beimBeitritt(new PlayerJoinEvent(anna.spieler(), Component.empty()));
        assertEquals(Set.of(STIFTER), stand.knoten(anna.spieler().getUniqueId()));
        wache.beimVerlassen(new PlayerQuitEvent(anna.spieler(), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertEquals(Set.of(), stand.knoten(anna.spieler().getUniqueId()));
    }

    @Test
    @DisplayName("31qu-09 Neustart mit Anwesenden: je Spieler ein Lesen VOR dem ersten Zeichnen,"
            + " Leihe und Rechte da; Startschleife vor zeigeKosmetikAllen")
    void neustartLaedtAnwesende() {
        Spielerprobe anna = spieler(11);
        Spielerprobe bert = spieler(12);
        setze("FM-11", 11, STIFTER, JETZT.plus(Duration.ofDays(30)));
        setze("FM-12", 12, FOERDERER, JETZT.plus(Duration.ofDays(30)));
        Mitgliederstand stand = stand();
        // Das Zeichnen schreibt mit, welche Stufe es in diesem Augenblick sieht - genau die
        // Frage, die Kosmetikstand ueber mitgliedsstufeVon stellt.
        List<String> gezeichnet = new ArrayList<>();
        stand.gibNeuzeichner(wer -> gezeichnet.add(wer.getName() + ":" + Mitgliedsfrage
                .stufeAus(stand.knoten(wer.getUniqueId()),
                        de.freimarken.kern.Mitgliedswerte.VORGABE)
                .map(s -> s.name() + s.leihe()).orElse("-")));
        Rangwache wache = wache(stand);
        // Vor der Schleife: leerer Speicher, wie nach jedem Plugin-Neustart.
        assertEquals(Set.of(), stand.knoten(anna.spieler().getUniqueId()));
        wache.anwesendeNeu(List.of(anna.spieler(), bert.spieler()));
        assertEquals(List.of("Spieler11:stifter[namensfarbe-gold, laufspur-glut, haustier-ferkel]",
                "Spieler12:foerderer[namensfarbe-gruen, laufspur-glut]"), gezeichnet);
        assertTrue(griff.von(anna).contains(STIFTER), griff.von(anna).toString());
        assertTrue(griff.von(bert).contains(FOERDERER), griff.von(bert).toString());
        assertEquals(List.of(), heimgeholt, "der erste Stand holt niemanden heim");
        // Ohne Mitgliedschaft (alte Wache) tut die Schleife nichts und wirft nicht.
        wache(null).anwesendeNeu(List.of(anna.spieler()));
        // Verdrahtung: im Start NACH richteSpielzeitEin (Rangwache und Kosmetikstand stehen)
        // und VOR dem Zeichnen aller.
        String plugin = Quellen.text(datei("FreimarkenPlugin.java"));
        int start = plugin.indexOf("public void onEnable() {");
        int bau = plugin.indexOf("richteSpielzeitEin();", start);
        int schleife = plugin.indexOf("ladeMitgliederDerAnwesenden();", start);
        int zeichnen = plugin.indexOf("zeigeKosmetikAllen();", start);
        assertTrue(start >= 0 && bau > start && schleife > bau && zeichnen > schleife,
                "Reihenfolge im Start: " + bau + " / " + schleife + " / " + zeichnen);
        assertTrue(plugin.contains("wache.anwesendeNeu(getServer().getOnlinePlayers());"));
        int kosmetik = plugin.indexOf("kosmetikstand = new Kosmetikstand(");
        int rang = plugin.indexOf("rangwache = new Rangwache(");
        int zweig = plugin.indexOf("private void richteSpielzeitEin() {");
        assertTrue(zweig >= 0 && rang > zweig && kosmetik > zweig,
                "Rangwache und Kosmetikstand entstehen in richteSpielzeitEin");
    }

    @Test
    @DisplayName("C2: setze aus der Konsole wirkt SOFORT fuer einen Anwesenden")
    void setzeWirktSofort() {
        Spielerprobe anna = spieler(5);
        Rangwache wache = wache();
        wache.beimBeitritt(new PlayerJoinEvent(anna.spieler(), Component.empty()));
        assertFalse(griff.von(anna).contains(STIFTER));
        Mitgliedskonsole konsole = new Mitgliedskonsole(ablage, () -> Set.of("vogtei"),
                () -> List.of("foerderer", "stifter"), uhr::get,
                Logger.getLogger("C2Konsole"))
                .nachNeu(kennung -> {
                    if (kennung.equals(anna.spieler().getUniqueId())) {
                        wache.mitgliedGeaendert(anna.spieler());
                    }
                });
        konsole.setze(anna.spieler(), "Konsole", "FM-5", anna.spieler().getUniqueId()
                .toString(), STIFTER, JETZT.plus(Duration.ofDays(30)).getEpochSecond());
        assertTrue(griff.von(anna).contains(STIFTER), griff.von(anna).toString());
        // GLEICH ruft den Haken nicht - und schadet auch nicht.
        konsole.setze(anna.spieler(), "Konsole", "FM-5", anna.spieler().getUniqueId()
                .toString(), STIFTER, JETZT.plus(Duration.ofDays(30)).getEpochSecond());
        assertTrue(griff.von(anna).contains(STIFTER));
    }

    @Test
    @DisplayName("C2: Erinnerung - 3 Tage ja, 10 Tage nein, erinnerung-tage 0 nie")
    void erinnerung() {
        setze("FM-6", 6, STIFTER, JETZT.plus(Duration.ofDays(3)));
        Spielerprobe anna = spieler(6);
        wache().beimBeitritt(new PlayerJoinEvent(anna.spieler(), Component.empty()));
        assertEquals(1, anna.chatBild().stream()
                .filter(z -> z.contains("endet am 11.12.2026")).count(),
                anna.chatBild().toString());

        setze("FM-7", 7, STIFTER, JETZT.plus(Duration.ofDays(10)));
        Spielerprobe bert = spieler(7);
        wache().beimBeitritt(new PlayerJoinEvent(bert.spieler(), Component.empty()));
        assertTrue(bert.chatBild().stream().noneMatch(z -> z.contains("endet am")),
                bert.chatBild().toString());

        erinnerungTage = 0;
        setze("FM-8", 8, STIFTER, JETZT.plus(Duration.ofDays(1)));
        Spielerprobe cara = spieler(8);
        wache().beimBeitritt(new PlayerJoinEvent(cara.spieler(), Component.empty()));
        assertTrue(cara.chatBild().stream().noneMatch(z -> z.contains("endet am")),
                cara.chatBild().toString());
    }

    // --- Vogtei: Anzeigename ---------------------------------------------------------

    @Test
    @DisplayName("C2: Absage nennt den Anzeigenamen und den Shop, ohne Preis")
    void absageMitAnzeigename() {
        String bild = String.join("\n", Reise.zutrittZeilen(Sprachprobe.spracheAusDemJar(),
                new Zutrittsregel.Absage(Zutrittsregel.Grund.NUR_FUER_MITGLIEDER, "",
                        "Vogtei - Farmwelt der Foerderer"), "vogtei").stream()
                .map(Sprachprobe::bild).toList());
        assertTrue(bild.contains("Vogtei - Farmwelt der Foerderer steht nur Mitgliedern"),
                bild);
        assertTrue(bild.contains("Shop der Spielerseite"), bild);
        String ohne = String.join("\n", Reise.zutrittZeilen(Sprachprobe.spracheAusDemJar(),
                new Zutrittsregel.Absage(Zutrittsregel.Grund.NUR_FUER_MITGLIEDER, ""),
                "vogtei").stream().map(Sprachprobe::bild).toList());
        assertTrue(ohne.contains("- vogtei steht nur Mitgliedern"), ohne);
    }

    @Test
    @DisplayName("C2: Weltenliste - anzeigename leer oder zu lang -> Klage, Schluessel gilt")
    void anzeigenameLeser() {
        List<String> klagen = new ArrayList<>();
        assertEquals("", Weltenliste.anzeigename(yaml(""), "vogtei", klagen));
        assertEquals(List.of(), klagen);
        assertEquals("Vogtei", Weltenliste.anzeigename(yaml("anzeigename: \" Vogtei \""),
                "vogtei", klagen));
        assertEquals(List.of(), klagen);
        assertEquals("", Weltenliste.anzeigename(yaml("anzeigename: \"\""), "vogtei",
                klagen));
        assertEquals(1, klagen.size());
        assertTrue(klagen.get(0).contains("welten.vogtei.anzeigename ist leer"), klagen
                .toString());
        assertEquals("", Weltenliste.anzeigename(yaml("anzeigename: \"" + "x".repeat(49)
                + "\""), "vogtei", klagen));
        assertEquals(2, klagen.size());
        assertTrue(klagen.get(1).contains("laenger als 48"), klagen.toString());
        assertEquals("x".repeat(48), Weltenliste.anzeigename(yaml("anzeigename: \""
                + "x".repeat(48) + "\""), "vogtei", klagen));
        assertEquals(2, klagen.size());
    }

    @Test
    @DisplayName("C2: die Jar-Vorgabe gibt der Vogtei ihren Anzeigenamen")
    void jarVogtei() {
        var datei = Sprachprobe.class.getResourceAsStream("/config.yml");
        assertTrue(datei != null);
        YamlConfiguration jar = YamlConfiguration.loadConfiguration(
                new java.io.InputStreamReader(datei, java.nio.charset.StandardCharsets.UTF_8));
        List<String> klagen = new ArrayList<>();
        assertEquals("Vogtei - Farmwelt der Foerderer", Weltenliste.anzeigename(
                jar.getConfigurationSection("welten.vogtei"), "vogtei", klagen));
        assertEquals(List.of(), klagen);
        assertEquals(7, Mitgliedschaftsliste.ausKonfiguration(jar).erinnerungTage());
    }

    // --- Mitgliedschaftsliste (C1-Rest 1 + erinnerung-tage) --------------------------

    @Test
    @DisplayName("C2: Stufe ohne Map -> Klage statt stillem Wegfall")
    void stufeOhneMap() {
        var ergebnis = Mitgliedschaftsliste.ausKonfiguration(wurzel(
                "mitgliedschaft:\n  stufen:\n    - foerderer\n    - { name: stifter }\n"));
        assertEquals(List.of("stifter"), ergebnis.werte().namen());
        assertEquals(1, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).startsWith("mitgliedschaft.stufen[1]: ist"
                + " keine Stufe mit name (foerderer)"), ergebnis.klagen().toString());
    }

    @Test
    @DisplayName("C2: erinnerung-tage 0..30, sonst Klage und 7")
    void erinnerungTageLeser() {
        String stufen = "mitgliedschaft:\n  stufen:\n    - { name: foerderer }\n";
        assertEquals(0, Mitgliedschaftsliste.ausKonfiguration(wurzel(stufen
                + "  erinnerung-tage: 0\n")).erinnerungTage());
        assertEquals(30, Mitgliedschaftsliste.ausKonfiguration(wurzel(stufen
                + "  erinnerung-tage: 30\n")).erinnerungTage());
        var zuViel = Mitgliedschaftsliste.ausKonfiguration(wurzel(stufen
                + "  erinnerung-tage: 31\n"));
        assertEquals(7, zuViel.erinnerungTage());
        assertTrue(zuViel.klagen().stream().anyMatch(k -> k.startsWith(
                "mitgliedschaft.erinnerung-tage muss")), zuViel.klagen().toString());
        var wort = Mitgliedschaftsliste.ausKonfiguration(wurzel(stufen
                + "  erinnerung-tage: sieben\n"));
        assertEquals(7, wort.erinnerungTage());
        assertEquals(1, wort.klagen().size());
        assertEquals(7, Mitgliedschaftsliste.ausKonfiguration(wurzel(stufen))
                .erinnerungTage());
    }

    // --- Tafeln ----------------------------------------------------------------------

    /** Die Zonen aller {@code "freimarken.extra.<zone>."}-Literale im Quelltext. */
    private static final Pattern EXTRA_LITERAL =
            Pattern.compile("\"freimarken\\.extra\\.([a-z]+)\\.\"");

    static Set<String> zonenAus(List<String> texte) {
        Set<String> zonen = new TreeSet<>();
        for (String text : texte) {
            Matcher treffer = EXTRA_LITERAL.matcher(text);
            while (treffer.find()) {
                zonen.add(treffer.group(1));
            }
        }
        return zonen;
    }

    @Test
    @DisplayName("31ml - die Extra-Zonen der Befehlsklassen = Mitgliedsweissliste.ZONEN")
    void abgleichExtraZonen() {
        List<String> texte = new ArrayList<>();
        for (Path datei : Quellen.alle()) {
            texte.add(Quellen.text(datei));
        }
        assertEquals(new TreeSet<>(Mitgliedsweissliste.ZONEN), zonenAus(texte),
                "Eine Befehlsklasse fragt eine Extra-Zone, die der Manager nicht setzen"
                        + " darf (oder umgekehrt): Mitgliedsweissliste.ZONEN nachziehen.");
        // Die Tafel muss eine falsche Zone SEHEN: ein Vertipper in einem Literal.
        List<String> falsch = new ArrayList<>(texte);
        falsch.add("String x = \"freimarken.extra.parzelen.\";");
        assertNotEquals(new TreeSet<>(Mitgliedsweissliste.ZONEN), zonenAus(falsch));
    }

    @Test
    @DisplayName("31mm - die Mitgliedsrechte sind verdrahtet (Rangwache, Konsole, Heimholen)")
    void verdrahtung() {
        String plugin = Quellen.text(datei("FreimarkenPlugin.java"));
        for (String muss : List.of("rangwache.mitgliedschaft(mitgliederstand);",
                "mitgliederstand = new Mitgliederstand(mitgliedsablage,",
                "wache.holeHeim(wer);",
                ".nachNeu(kennung -> {",
                "rangwache.mitgliedGeaendert(anwesend);",
                "ankunftswache = new Ankunftswache(",
                "registerEvents(ankunftswache, this);",
                "mitgliedErinnerungTage = liste.erinnerungTage();")) {
            assertTrue(plugin.contains(muss), "FreimarkenPlugin: es fehlt " + muss);
        }
        String wache = Quellen.text(datei("Rangwache.java"));
        for (String muss : List.of("wirtschaft.werte().team(), rollen, mitglied));",
                "mitstand.nachVergabe(spieler, mitglied);",
                "stand.lade(spieler, true, () -> hebeUndVergib(spieler));",
                "stand.vergiss(ereignis.getPlayer().getUniqueId());")) {
            assertTrue(wache.contains(muss), "Rangwache: es fehlt " + muss);
        }
        // Die Reihenfolge: erst setzen, dann den Wechsel fragen (hasPermission).
        assertTrue(wache.indexOf("griff.setze(spieler, Rechtebuendel.fuer(")
                < wache.indexOf("mitstand.nachVergabe(spieler, mitglied);"));
        String konsole = Quellen.text(datei("Mitgliedskonsole.java"));
        assertTrue(konsole.contains("if (ergebnis == Mitgliedsablage.Ergebnis.NEU) {"),
                "der Haken nur nach NEU");
        assertTrue(konsole.contains("nachNeu.accept(kennung);"));
        String reise = Quellen.text(datei("Reise.java"));
        assertTrue(reise.contains("absage.welt().isEmpty() ? ziel : absage.welt()"));
        String regel = Quellen.text(datei("Zutrittsregel.java"));
        assertTrue(regel.contains("new Absage(Grund.NUR_FUER_MITGLIEDER, \"\","
                + " welt.anzeige())"));
    }

    /**
     * C3-Rest aus C2: {@code holeHeim} selbst (der Weg beim ABLAUF, nicht beim Beitritt) laesst
     * einen Spieler in einer OFFENEN Welt stehen. Das Gegenbeispiel in derselben Probe: in der
     * Premiumwelt ohne Recht holt derselbe Aufruf heim - sonst waere "bleibt" auch gruen,
     * wenn holeHeim nie etwas taete.
     */
    @Test
    @DisplayName("C3: holeHeim - offene Welt bleibt, Premiumwelt ohne Recht kommt heim")
    void holeHeimNurInDerPremiumwelt() {
        Ankunftswache wache = new Ankunftswache(Serverprobe.welt("minecraft:altfurt"), Map.of(
                "minecraft:marktstadt", new Weltangabe("marktstadt",
                        org.bukkit.World.Environment.NORMAL, Weltangabe.Art.GEWOEHNLICH, null,
                        0, null, org.bukkit.GameMode.SURVIVAL, false, "", false),
                "minecraft:vogtei", new Weltangabe("vogtei",
                        org.bukkit.World.Environment.NORMAL, Weltangabe.Art.GEWOEHNLICH, null,
                        0, null, org.bukkit.GameMode.SURVIVAL, true, "", false)),
                new SpeicherKasse(0L), Logger.getLogger("MitgliedsrechteBahnCTest"),
                Sprachprobe.spracheAusDemJar(), Runnable::run);
        Spielerprobe offen = new Spielerprobe("Olaf", Spielerprobe.kennungAus(301))
                .inWelt("minecraft:marktstadt")
                .anOrt(new org.bukkit.Location(Serverprobe.welt("minecraft:marktstadt"),
                        0.5, 64, 0.5));
        Spielerprobe premium = new Spielerprobe("Pia", Spielerprobe.kennungAus(302))
                .inWelt("minecraft:vogtei")
                .anOrt(new org.bukkit.Location(Serverprobe.welt("minecraft:vogtei"),
                        0.5, 64, 0.5));

        wache.holeHeim(offen.spieler());
        wache.holeHeim(premium.spieler());

        assertEquals("minecraft:marktstadt",
                offen.spieler().getLocation().getWorld().key().asString());
        assertEquals(List.of(), offen.chatBild());
        assertEquals("minecraft:altfurt",
                premium.spieler().getLocation().getWorld().key().asString(),
                "das Gegenbeispiel: derselbe Aufruf holt aus der Premiumwelt heim");
    }

    // --- Hilfen ----------------------------------------------------------------------

    private static Path datei(String name) {
        return Quellen.alle().stream()
                .filter(pfad -> pfad.getFileName().toString().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError("nicht gefunden: " + name));
    }

    private void setze(String beleg, int nummer, String knoten, Instant bis) {
        ablage.setze(new Mitgliedsbeleg(beleg, knoten, Spielerprobe.kennungAus(nummer),
                bis, JETZT));
    }

    private Mitgliederstand stand() {
        return new Mitgliederstand(ablage, uhr::get, Mitgliederstand.SOFORT,
                wer -> heimgeholt.add(wer.getName()), () -> List.of("foerderer", "stifter"),
                () -> erinnerungTage, Sprachprobe.spracheAusDemJar(),
                Logger.getLogger("C2Stand"));
    }

    private Rangwache wache() {
        return wache(stand());
    }

    private Rangwache wache(Mitgliederstand stand) {
        var wirtschaft = new Wirtschaftsstand(Wirtschaftswerte.VORGABE
                .mitRaengen(Rangwerte.VORGABE).mitTeam(Teamwerte.VORGABE.mitRollen(List.of())));
        SpeicherRaenge raenge = new SpeicherRaenge();
        Aufstiegslauf lauf = new Aufstiegslauf(wirtschaft, raenge, new SpeicherSpielzeit(),
                new SpeicherLager(), new SpeicherBerufe(), new SpeicherKasse(0L),
                new de.freimarken.kern.Rundgang(new de.freimarken.kern.SpeicherRundgang(),
                        de.freimarken.kern.Rundgangsverzeichnis.ohneStationen(),
                        java.time.Clock.systemUTC()),
                "freimarken:marktstadt", java.time.Clock.systemUTC(),
                Logger.getLogger("C2Lauf"));
        Rangwache wache = new Rangwache(raenge, new SpeicherTeam(), wirtschaft, griff, lauf,
                Sprachprobe.spracheAusDemJar(), Logger.getLogger("C2Wache"));
        wache.mitgliedschaft(stand);
        return wache;
    }

    private static Spielerprobe spieler(int nummer) {
        return new Spielerprobe("Spieler" + nummer, Spielerprobe.kennungAus(nummer));
    }

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration datei = new YamlConfiguration();
        try {
            datei.loadFromString(text);
        } catch (org.bukkit.configuration.InvalidConfigurationException kaputt) {
            throw new AssertionError(kaputt);
        }
        return datei;
    }

    private static YamlConfiguration wurzel(String text) {
        return yaml(text);
    }

    /** Ein Griff, der mitschreibt - setzen ERSETZT, wie die echte Fassung. */
    private static final class Griff implements Rechtegriff {
        private final Map<UUID, Set<String>> gehalten = new LinkedHashMap<>();
        private int anhaengsel;

        @Override
        public void setze(Player spieler, Set<String> rechte) {
            if (!gehalten.containsKey(spieler.getUniqueId())) {
                anhaengsel++;
            }
            gehalten.put(spieler.getUniqueId(), Set.copyOf(rechte));
        }

        @Override
        public void loese(Player spieler) {
            gehalten.remove(spieler.getUniqueId());
        }

        Set<String> von(Spielerprobe wer) {
            return gehalten.getOrDefault(wer.spieler().getUniqueId(), Set.of());
        }
    }
}
