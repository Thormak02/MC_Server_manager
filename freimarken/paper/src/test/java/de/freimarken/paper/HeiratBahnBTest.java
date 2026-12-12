package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Eheablage;
import de.freimarken.kern.Ehebuch;
import de.freimarken.kern.Ehewerte;
import de.freimarken.kern.Heimatablage;
import de.freimarken.kern.Heimatwerte;
import de.freimarken.kern.SpeicherEhe;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Heirat im Paper-Teil [11.12.2026, B39]: Leser, Naht zur Heimatreise, Verdrahtung. */
@DisplayName("Heirat - Leser und Verdrahtung (Bahn B, B39)")
class HeiratBahnBTest {

    private static String quelle(String name) {
        return Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError("nicht gefunden: " + name)));
    }

    @Test
    @DisplayName("39b-20 Leser: die ausgelieferte config.yml ergibt genau die Vorgabe, ohne Klage")
    void jarGleichVorgabe() throws Exception {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString(new String(HeiratBahnBTest.class.getResourceAsStream(
                "/config.yml").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        Heiratliste.Ergebnis e = Heiratliste.ausKonfiguration(datei);
        assertEquals(List.of(), e.klagen());
        assertEquals(Ehewerte.VORGABE, e.werte());
    }

    @Test
    @DisplayName("39b-21 Leser: eigene Werte gelten, ein falscher klagt und nimmt die Vorgabe;"
            + " das Neuladen nennt jeden geaenderten Wert")
    void eigeneUndFalscheWerte() {
        YamlConfiguration datei = new YamlConfiguration();
        datei.set("heirat.an", false);
        datei.set("heirat.antrag-minuten", 3);
        datei.set("heirat.verlobung-minuten", 0);
        datei.set("heirat.trauung-gebuehr", 8_000);
        datei.set("heirat.trauung-zahlt", "annehmender");
        datei.set("heirat.anwesend-bloecke", 0);
        datei.set("heirat.scheidung-gebuehr", 7_000);
        datei.set("heirat.bedenkzeit-stunden", 0);
        datei.set("heirat.partner-beitritt", false);
        Heiratliste.Ergebnis e = Heiratliste.ausKonfiguration(datei);
        Ehewerte w = e.werte();
        assertFalse(w.an());
        assertEquals(3, w.antragMinuten());
        assertEquals(Ehewerte.VORGABE.verlobungMinuten(), w.verlobungMinuten());
        assertEquals(8_000L, w.trauungGebuehr());
        assertEquals(Ehewerte.Zahler.ANNEHMENDER, w.zahler());
        assertEquals(0, w.anwesendBloecke());
        assertEquals(7_000L, w.scheidungGebuehr());
        assertEquals(0, w.bedenkzeitStunden());
        assertFalse(w.partnerBeitritt());
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).startsWith(Heiratliste.PFAD_VERLOBUNG), e.klagen().get(0));
        List<String> zeilen = Heiratliste.neuladezeilen(Ehewerte.VORGABE, w);
        assertEquals(8, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.contains("heirat.trauung-zahlt: teilen -> annehmender"), zeilen.toString());
        datei.set("heirat.trauung-zahlt", "beide");
        assertEquals(Ehewerte.Zahler.TEILEN, Heiratliste.ausKonfiguration(datei).werte().zahler());
    }

    @Test
    @DisplayName("39b-22 Trauung: der Partner muss da sein - online reicht bei 0, sonst"
            + " dieselbe Welt und hoechstens so weit")
    void partnerDa() {
        assertFalse(HeiratBefehle.partnerDa(null, null, 0));
        org.bukkit.Location hier = new org.bukkit.Location(null, 0, 0, 0);
        assertTrue(HeiratBefehle.partnerDa(hier, new org.bukkit.Location(null, 500, 0, 0), 0));
        // Ohne Welt (null) ist es nie dieselbe Welt - bei einer Grenze ueber 0 also nicht da.
        assertFalse(HeiratBefehle.partnerDa(hier, new org.bukkit.Location(null, 1, 0, 0), 16));
    }

    @Test
    @DisplayName("39b-23 Gemeinsames Zuhause: der Punkt gehoert dem Setzer und reist als"
            + " Heimatpunkt - dieselbe Fahrt wie /zuhause mit Weg.HEIM")
    void heimAlsPunkt() {
        UUID setzer = UUID.randomUUID();
        Instant t = Instant.parse("2026-12-11T10:00:00Z");
        Heimatablage.Punkt p = HeiratBefehle.punkt(new Eheablage.Heim(setzer,
                "minecraft:altfurt", 1.5, -60, 2.5, 90f, 0f, t), "Gemeinsames Zuhause");
        assertEquals(setzer, p.besitzer());
        assertEquals("Gemeinsames Zuhause", p.name());
        assertEquals(Heimatwerte.Art.HEIM, p.art());
        assertEquals("minecraft:altfurt", p.welt());
        String heimat = quelle("HeimatBefehle.java");
        assertTrue(heimat.contains("void fahreGemeinsam(Player spieler, Heimatablage.Punkt"
                + " punkt, String aufschrift) {\n        fahre(spieler, punkt, aufschrift,"
                + " Reisekostenwerte.Weg.HEIM);"), "fahreGemeinsam geht nicht ueber fahre/HEIM");
    }

    @Test
    @DisplayName("39b-24 Verdrahtung: Ehebuch mit Steuersperre, Pfarrer-Menue gemeldet,"
            + " Beitritt angemeldet, Heimreise ueber HeimatBefehle, Neuladen liest heirat:")
    void verdrahtung() {
        String plugin = quelle("FreimarkenPlugin.java");
        assertTrue(plugin.contains("ehebuch.gibSteuersperre(steuerweiche);"));
        assertTrue(plugin.contains("ortsmenues.melde(\"trauung\", new Trauungmenue("));
        assertTrue(plugin.contains("registerEvents(heiratBefehle, this);"));
        assertTrue(plugin.contains("heimat.fahreGemeinsam(spieler, punkt, aufschrift);"));
        assertTrue(plugin.contains("zeilen.addAll(Heiratliste.neuladezeilen(ehewerte,"
                + " heirat.werte()));"));
        assertTrue(plugin.contains("        richteHeiratEin();\n"));
        assertTrue(Figurenliste.MENUES.contains("trauung"));
    }

    // --- Naht der Befehle [B39-Behebung]: wer hoert welchen Satz -------------------------

    private static final UUID A = Spielerprobe.kennungAus(3901);
    private static final UUID B = Spielerprobe.kennungAus(3902);
    private static final Instant T = Instant.parse("2026-12-11T10:00:00Z");

    private final Map<UUID, Player> anwesend = new HashMap<>();
    private Ehewerte w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 300L, 0,
            true);
    private final SpeicherEhe ablage = new SpeicherEhe();
    private final SpeicherKasse kasse = new SpeicherKasse(10_000L);
    private final Ehebuch buch = new Ehebuch(ablage, () -> w, kasse, new Speicherzug());
    private final Sprache sprache = Sprachprobe.spracheAusDemJar();
    private final HeiratBefehle befehle = new HeiratBefehle(buch, sprache, () -> T,
            () -> ZoneId.of("Europe/Berlin"), wer -> wer.equals(A) ? "Anna" : "Bert",
            name -> anwesend.values().stream().filter(p -> p.getName().equals(name))
                    .findFirst().orElse(null),
            anwesend::get, Logger.getLogger("HeiratBahnBTest"));
    private final World welt = Serverprobe.welt("altfurt");
    private final Spielerprobe anna = new Spielerprobe("Anna", A)
            .anOrt(new Location(welt, 0, -60, 0));
    private final Spielerprobe bert = new Spielerprobe("Bert", B)
            .anOrt(new Location(welt, 3, -60, 0));

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(Sprachprobe.nurText(z)).append('\n'));
        return s.toString();
    }

    private static String chat(Spielerprobe wer) {
        return String.join("\n", wer.chatBild());
    }

    @Test
    @DisplayName("39b-30 Naht Trauung: A bestaetigt - A hoert 'wartet', B hoert Preis und"
            + " SEINEN Anteil, bei B ist nichts gebucht; erst B traut beide")
    void nahtTrauung() {
        Player pa = anna.spieler();
        Player pb = bert.spieler();
        anwesend.put(A, pa);
        anwesend.put(B, pb);
        befehle.antrag(pa, "Bert");
        String erhalten = chat(bert);
        assertTrue(erhalten.contains("binnen 5 Minuten"), erhalten);
        assertTrue(erhalten.contains("dein Anteil " + sprache.betrag(500L)), erhalten);
        bert.vergessen();
        String verlobtB = text(befehle.annehmen(pb));
        assertTrue(verlobtB.contains("dein Anteil " + sprache.betrag(500L)), verlobtB);
        assertTrue(chat(anna).contains("dein Anteil " + sprache.betrag(501L)), chat(anna));
        anna.vergessen();
        String wartet = text(befehle.traue(pa, 501L));
        assertTrue(wartet.contains("Deine Zusage steht"), wartet);
        String zusage = chat(bert);
        assertTrue(zusage.contains("Anna hat die Trauung bestaetigt"), zusage);
        assertTrue(zusage.contains("dein Anteil " + sprache.betrag(500L)), zusage);
        assertEquals(10_000L, kasse.guthaben(A));
        assertEquals(10_000L, kasse.guthaben(B));
        assertEquals(Optional.empty(), buch.ehe(A));
        bert.vergessen();
        String getraut = text(befehle.traue(pb, 500L));
        assertTrue(getraut.contains("Ihr seid verheiratet: du und Anna"), getraut);
        assertTrue(chat(anna).contains("Ihr seid verheiratet: du und Bert"), chat(anna));
        assertEquals(10_000L - 501L, kasse.guthaben(A));
        assertEquals(10_000L - 500L, kasse.guthaben(B));
    }

    @Test
    @DisplayName("39b-31 Naht Scheidung: ein abwesender Partner hoert sie beim naechsten"
            + " Beitritt GENAU einmal; ein anwesender sofort und beim Beitritt nicht noch einmal")
    void nahtScheidungAbwesend() {
        Player pa = anna.spieler();
        Player pb = bert.spieler();
        assertTrue(ablage.schliesse(A, B, T));
        anwesend.put(A, pa);
        befehle.reicheEin(pa);
        String geschieden = text(befehle.vollziehe(pa, 300L));
        assertTrue(geschieden.contains("Du bist von Bert geschieden"), geschieden);
        assertEquals(List.of(), bert.chatBild());
        anwesend.put(B, pb);
        assertEquals(List.of(), befehle.beitritt(pb));
        List<String> erst = bert.chatBild();
        assertEquals(1, erst.size(), erst.toString());
        assertTrue(erst.get(0).contains("Anna hat die Scheidung vollzogen"), erst.get(0));
        assertTrue(erst.get(0).contains("gemeinsames Zuhause ist weg"), erst.get(0));
        bert.vergessen();
        befehle.beitritt(pb);
        assertEquals(List.of(), bert.chatBild());

        // Anwesend: sofort, und danach wartet nichts mehr.
        assertTrue(ablage.schliesse(A, B, T));
        befehle.reicheEin(pa);
        bert.vergessen();
        befehle.vollziehe(pa, 300L);
        assertEquals(1, bert.chatBild().size(), bert.chatBild().toString());
        bert.vergessen();
        befehle.beitritt(pb);
        assertEquals(List.of(), bert.chatBild());
    }

    @Test
    @DisplayName("39b-32 Gemeinsames Zuhause: der Name des Punkts in der Reise kommt aus der"
            + " Sprachdatei, nicht 'ehe'")
    void heimNameAusSprache() {
        assertTrue(ablage.schliesse(A, B, T));
        buch.setzeHeim(A, "minecraft:altfurt", 1, 2, 3, 0f, 0f, T);
        List<Heimatablage.Punkt> gefahren = new ArrayList<>();
        befehle.gibHeimreise((spieler, punkt, aufschrift) -> gefahren.add(punkt));
        befehle.reiseHeim(anna.spieler());
        assertEquals(1, gefahren.size());
        assertEquals(sprache.wort(HeiratSatz.HEIM_AUFSCHRIFT, Einsatz.keine()),
                gefahren.get(0).name());
    }

    @Test
    @DisplayName("39b-33 Trauung ohne Partner: bei anwesend-bloecke 0 der Satz 'online', bei 1"
            + " die Einzahl 'Block', nie '0 Bloecke'")
    void partnerFehltGezaehlt() {
        Player pa = anna.spieler();
        anwesend.put(A, pa);
        anwesend.put(B, bert.spieler());
        befehle.antrag(pa, "Bert");
        befehle.annehmen(anwesend.get(B));
        anwesend.remove(B);
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 0, 300L, 0, true);
        String offline = text(befehle.traue(pa, 501L));
        assertTrue(offline.contains("Bert muss zur Trauung online sein"), offline);
        assertFalse(offline.contains("Bloecke"), offline);
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 1, 300L, 0, true);
        String eins = text(befehle.traue(pa, 501L));
        assertTrue(eins.contains("hoechstens 1 Block entfernt"), eins);
    }

    @Test
    @DisplayName("39b-34 Kein Sackgassen-Text: jeder Satz, der zum Pfarrer schickt, nennt auch"
            + " /heirat trauung - der Pfarrer traut nur, wo seine Figur das Menue traegt")
    void pfarrerMitRueckfall() throws Exception {
        YamlConfiguration vorlage = new YamlConfiguration();
        vorlage.loadFromString(new String(HeiratBahnBTest.class.getResourceAsStream(
                "/sprache-vorlage.yml").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        // Ausgenommen: die Lagemeldung 'aus' und das Menue selbst (es steht beim Pfarrer).
        List<String> geprueft = new ArrayList<>();
        for (String pfad : vorlage.getConfigurationSection("heirat").getKeys(true)) {
            String satz = vorlage.getString("heirat." + pfad);
            if (vorlage.isConfigurationSection("heirat." + pfad) || satz == null
                    || !satz.contains("Pfarrer") || pfad.equals("aus")
                    || pfad.startsWith("menue.")) {
                continue;
            }
            geprueft.add(pfad);
            assertTrue(satz.contains("/heirat trauung"), "heirat." + pfad + ": " + satz);
        }
        assertTrue(geprueft.containsAll(List.of("status.ledig", "status.verlobt",
                "verlobt.eins", "verlobt.viele", "trauung.preis-geaendert")), geprueft.toString());
        String hilfe = vorlage.getString("befehl.beschreibung.heirat");
        assertTrue(hilfe.contains("/heirat trauung"), hilfe);
    }

    // --- 41f [Nutzer 12.12.2026]: nur beim Pfarrer, Ansage an alle -------------------------

    private static final UUID C = Spielerprobe.kennungAus(4103);

    /** Verlobt Anna und Bert ueber die Befehle. */
    private void verlobeUeberBefehle(Player pa, Player pb) {
        anwesend.put(A, pa);
        anwesend.put(B, pb);
        befehle.antrag(pa, "Bert");
        befehle.annehmen(pb);
    }

    @Test
    @DisplayName("41f-4 Leser: heirat.ansage und heirat.pfarrer-bloecke gelten; 65 klagt und"
            + " nimmt die Vorgabe; das Neuladen nennt beide")
    void leserAnsageUndPfarrer() {
        YamlConfiguration datei = new YamlConfiguration();
        datei.set("heirat.ansage", false);
        datei.set("heirat.pfarrer-bloecke", 0);
        Heiratliste.Ergebnis e = Heiratliste.ausKonfiguration(datei);
        assertFalse(e.werte().ansage());
        assertEquals(0, e.werte().pfarrerBloecke());
        assertEquals(List.of(), e.klagen());
        List<String> zeilen = Heiratliste.neuladezeilen(Ehewerte.VORGABE, e.werte());
        assertTrue(zeilen.contains("heirat.ansage: true -> false"), zeilen.toString());
        assertTrue(zeilen.contains("heirat.pfarrer-bloecke: 8 -> 0"), zeilen.toString());
        datei.set("heirat.pfarrer-bloecke", 65);
        e = Heiratliste.ausKonfiguration(datei);
        assertEquals(Ehewerte.VORGABE_PFARRER_BLOECKE, e.werte().pfarrerBloecke());
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).startsWith(Heiratliste.PFAD_PFARRER), e.klagen().get(0));
    }

    @Test
    @DisplayName("41f-5 Trauung fern vom Pfarrer: abgewiesen, nichts gebucht, keine Zusage -"
            + " ohne Verlobung bleibt es 'nicht verlobt'; beim Pfarrer geht es weiter")
    void nurBeimPfarrer() {
        Player pa = anna.spieler();
        Player pb = bert.spieler();
        List<UUID> nah = new ArrayList<>();
        befehle.gibTrauort(nah::contains);
        // Ohne Verlobung verdeckt der Riegel die Antwort nicht.
        String ohne = text(befehle.traue(pa, 501L));
        assertTrue(ohne.contains("Ohne Verlobung keine Trauung"), ohne);
        verlobeUeberBefehle(pa, pb);
        anna.vergessen();
        bert.vergessen();
        String fern = text(befehle.traue(pa, 501L));
        assertTrue(fern.contains("beim Pfarrer in der Stadtkirche - geh zu ihm"), fern);
        assertTrue(chat(bert).isEmpty(), chat(bert));
        assertEquals(10_000L, kasse.guthaben(A));
        // Die abgewiesene Bestaetigung hat KEINE Zusage hinterlassen: B beim Pfarrer wartet.
        nah.add(B);
        String wartet = text(befehle.traue(pb, 500L));
        assertTrue(wartet.contains("Deine Zusage steht"), wartet);
        assertEquals(Optional.empty(), buch.ehe(A));
        nah.add(A);
        String getraut = text(befehle.traue(pa, 501L));
        assertTrue(getraut.contains("Ihr seid verheiratet"), getraut);
        assertEquals(10_000L - 501L, kasse.guthaben(A));
        assertEquals(10_000L - 500L, kasse.guthaben(B));
    }

    @Test
    @DisplayName("41f-6 Ansage: nach der Trauung hoert jeder andere Anwesende sie GENAU einmal,"
            + " das Paar nicht; mit heirat.ansage false niemand")
    void ansageAnAlle() {
        Spielerprobe carl = new Spielerprobe("Carl", C).anOrt(new Location(welt, 90, -60, 0));
        Player pa = anna.spieler();
        Player pb = bert.spieler();
        Player pc = carl.spieler();
        befehle.gibAlle(() -> List.of(pa, pb, pc));
        verlobeUeberBefehle(pa, pb);
        befehle.traue(pa, 501L);
        assertTrue(chat(carl).isEmpty(), chat(carl));
        befehle.traue(pb, 500L);
        String c = chat(carl);
        assertEquals(1, c.split("haben sich in der Stadtkirche trauen lassen", -1).length - 1, c);
        assertTrue(c.contains("Anna und Bert haben sich") || c.contains("Bert und Anna haben sich"),
                c);
        assertFalse(chat(anna).contains("trauen lassen"), chat(anna));
        assertFalse(chat(bert).contains("trauen lassen"), chat(bert));
        // Aus: niemand hoert etwas.
        carl.vergessen();
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 300L, 0, true, false,
                8);
        befehle.sageAn(A, B);
        assertTrue(chat(carl).isEmpty(), chat(carl));
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 300L, 0, true, true,
                8);
        befehle.sageAn(A, B);
        assertTrue(chat(carl).contains("Anna und Bert haben sich"), chat(carl));
    }

    @Test
    @DisplayName("41f-7 Verdrahtung: Trauort aus den Figuren mit menue trauung und der Reichweite"
            + " aus heirat.pfarrer-bloecke, Ansage an die Anwesenden")
    void verdrahtung41f() {
        String plugin = quelle("FreimarkenPlugin.java");
        assertTrue(plugin.contains("heiratBefehle.gibTrauort(wer -> {"), "gibTrauort fehlt");
        assertTrue(plugin.contains("int radius = ehewerte.pfarrerBloecke();"));
        assertTrue(plugin.contains(".filter(f -> \"trauung\".equals(f.menue()))"));
        assertTrue(plugin.contains("heiratBefehle.gibAlle(getServer()::getOnlinePlayers);"));
        // Rundgang Pflicht fuer den Siedler [Nutzer 12.12.2026]: ohne Stationen klagt der Start.
        assertTrue(plugin.contains("if (rundgangsstationen.leer()) {\n            for (de.freimarken"
                + ".kern.Rangwerte.Stufe stufe\n                    : wirtschaft.werte().raenge()"
                + ".leiter()) {"), "Rundgang-Klage beim Start fehlt");
        assertTrue(plugin.contains("de.freimarken.kern.Bedingungsart.RUNDGANG)) {\n"
                + "                    getLogger().severe(\"Rundgang: Die Rangstufe \""));
    }
}
