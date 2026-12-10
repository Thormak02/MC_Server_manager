package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Pferdestand;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * C16 Block 1: der Decken-Hinweis (keine Sperre), der EINE Auswahl-Speicher der Anwesenden
 * im Kosmetikstand und der Verwandlungsriegel am Begleiter (Pruefer 15).
 */
@DisplayName("C16: Decken-Hinweis, Auswahl-Speicher, Verwandlungsriegel")
class DeckeSpeicherBahnCTest {

    private static final Instant AM = Instant.parse("2026-12-09T12:00:00Z");
    private static final String DECKE = "pferdedecke-weinrot";

    private final Sprache sprache = Sprachprobe.spracheAusDemJar();

    // --- a) Decken-Hinweis ----------------------------------------------------------------

    private static Kosmetikhaus.Entscheid entscheid(Kosmetikhaus.Bescheid bescheid,
                                                    String posten) {
        Optional<Kosmetikposten> p = Kosmetikwerte.VORGABE.posten(posten);
        assertTrue(p.isPresent(), posten);
        return new Kosmetikhaus.Entscheid(bescheid, p, 5L, 10L, List.of(), Optional.empty(),
                Optional.empty());
    }

    private List<String> hinweis(Kosmetikhaus.Bescheid bescheid, String posten,
                                 boolean leder, int[] gefragt) {
        List<String> bilder = new ArrayList<>();
        for (Component zeile : Kosmetiktext.deckenhinweis(sprache, entscheid(bescheid, posten),
                () -> {
                    gefragt[0]++;
                    return leder;
                })) {
            bilder.add(Sprachprobe.bild(zeile));
        }
        return bilder;
    }

    @Test
    @DisplayName("31qu-30 Decke ohne Leder: Hinweis einmal nach Anlegen und Kauf; mit Leder,"
            + " beim Ablegen und bei anderer Art keiner; der Stall wird nur bei der Decke"
            + " gefragt")
    void deckenhinweis() {
        int[] gefragt = {0};
        List<String> ohne = hinweis(Kosmetikhaus.Bescheid.ANGELEGT, DECKE, false, gefragt);
        assertEquals(1, ohne.size(), "genau ein Hinweis: " + ohne);
        assertTrue(ohne.get(0).contains("Die Decke ruht, bis dein Pferd Lederruestung"
                + " traegt."), ohne.get(0));
        assertEquals(1, hinweis(Kosmetikhaus.Bescheid.GEKAUFT, DECKE, false, gefragt).size(),
                "nach dem Kauf (gekauft heisst angelegt)");
        assertEquals(List.of(), hinweis(Kosmetikhaus.Bescheid.ANGELEGT, DECKE, true, gefragt),
                "mit Lederruestung kein Hinweis");
        assertEquals(3, gefragt[0]);
        assertEquals(List.of(), hinweis(Kosmetikhaus.Bescheid.ABGELEGT, DECKE, false,
                gefragt), "Ablegen");
        assertEquals(List.of(), hinweis(Kosmetikhaus.Bescheid.ZU_WENIG_GOLDMARK, DECKE, false,
                gefragt), "nicht gekauft");
        assertEquals(List.of(), hinweis(Kosmetikhaus.Bescheid.ANGELEGT, "pferdename-gold", false,
                gefragt), "andere Pferdekosmetik");
        assertEquals(3, gefragt[0], "der Stall wird nur bei einer angelegten Decke gefragt");
    }

    @Test
    @DisplayName("31qu-31 Die eine Lederfrage aus dem Stand: Leder ja; Eisen, keine Ruestung"
            + " und kein Pferd nein")
    void lederfrage() {
        UUID anna = UUID.randomUUID();
        Pferdestand neu = Pferdestand.neu(anna, "white", "none", AM);
        assertFalse(Pferdekosmetik.traegtLeder(Optional.empty()), "kein Pferd");
        assertFalse(Pferdekosmetik.traegtLeder(Optional.of(neu)), "keine Ruestung");
        assertFalse(Pferdekosmetik.traegtLeder(Optional.of(
                neu.mitRuestung("iron_horse_armor", AM))), "Eisen");
        assertTrue(Pferdekosmetik.traegtLeder(Optional.of(
                neu.mitRuestung("leather_horse_armor", AM))), "Leder");
    }

    // --- b) Auswahl-Speicher --------------------------------------------------------------

    private final Brettprobe brett = new Brettprobe();
    private final List<LogRecord> protokolliert = new ArrayList<>();
    private final Kosmetikattrappe ablage = new Kosmetikattrappe();
    private final Spielerprobe annaProbe = new Spielerprobe("Anna",
            Spielerprobe.kennungAus(1631));
    private final Map<UUID, Player> da = new LinkedHashMap<>();
    private final Kosmetikstand stand = new Kosmetikstand(ablage,
            () -> Kosmetikwerte.VORGABE, sprache,
            new Namensschild(brett::brett, NamensschildTest.faenger(protokolliert)),
            da::get, da::values, NamensschildTest.faenger(protokolliert));

    private void traegt(Kosmetikart art, String posten) {
        UUID wer = annaProbe.kennung();
        ablage.echte().erwirb(new Kosmetikstueck(wer, art, posten, wer, 3L, AM));
        ablage.echte().waehle(wer, art, posten);
    }

    private long lesungen() {
        return ablage.mitschrift().stream().filter(z -> z.startsWith("auswahl ")).count();
    }

    @Test
    @DisplayName("31qu-32 Speicher: 100 Fragen nach dem Beitritt = 1 Lesung; Anlegen erneuert;"
            + " Gehen leert; Ablage wirft -> alter Stand und Klage mit Typ")
    void speicher() {
        UUID anna = annaProbe.kennung();
        da.put(anna, annaProbe.spieler());
        traegt(Kosmetikart.PFERDEDECKE, DECKE);
        stand.erneuere(annaProbe.spieler());
        assertEquals(1, lesungen());
        for (int i = 0; i < 100; i++) {
            assertEquals(Optional.of("#7b2335"), stand.pferdeschmuck(anna).decke());
            assertEquals(Optional.empty(), stand.haustier(anna));
        }
        assertEquals(1, lesungen(), "Pferdeschmuck und Haustier lesen nur den Speicher");

        // Anlegen (ueber den Kosmetikwandel -> erneuere): neues Ergebnis, eine Lesung mehr.
        traegt(Kosmetikart.HAUSTIER, "haustier-hase");
        assertEquals(Optional.empty(), stand.haustier(anna), "ohne Meldung noch der alte");
        stand.erneuere(anna);
        assertEquals(Optional.of("rabbit"), stand.haustier(anna));
        assertEquals(2, lesungen());

        // Ablage wirft: der alte Speicher bleibt, Klage mit Typname.
        ablage.wirft(Kosmetikattrappe.Methode.AUSWAHL, new IllegalStateException("weg"));
        stand.erneuere(anna);
        assertEquals(Optional.of("rabbit"), stand.haustier(anna), "alter Stand bleibt");
        assertEquals(Optional.of("#7b2335"), stand.pferdeschmuck(anna).decke());
        assertTrue(protokolliert.stream().anyMatch(s -> s.getLevel() == Level.WARNING
                && s.getMessage().contains("IllegalStateException")
                && s.getMessage().contains("Anna")), "Klage mit Typname");

        // Gehen leert.
        stand.verlasse(annaProbe.spieler());
        da.remove(anna);
        assertEquals(Pferdekosmetik.Stand.KEINE, stand.pferdeschmuck(anna));
        assertEquals(Optional.empty(), stand.haustier(anna));
        assertEquals(3, lesungen(), "nach dem Gehen keine Lesung mehr");
    }

    // --- Nachtrag: Verwandlung --------------------------------------------------------------

    private static <T> T leer(Class<T> art) {
        return art.cast(Proxy.newProxyInstance(DeckeSpeicherBahnCTest.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, m, a) -> switch (m.getName()) {
                    case "hashCode" -> 1;
                    case "equals" -> eigen == a[0];
                    default -> null;
                }));
    }

    @Test
    @DisplayName("31qu-33 Verwandlung abgesagt: Blitz am Ferkel (EntityZapEvent) und jede"
            + " Verwandlung eines Begleiters; ein fremdes Tier bleibt frei")
    void verwandlung() {
        Begleiterwache wache = new Begleiterwache(() -> AM, () -> 120,
                java.util.logging.Logger.getLogger("probe"));
        HaustierBahnCTest.Tier ferkel = new HaustierBahnCTest.Tier();
        Begleiterwache.statteTier(ferkel.wesen, Begleiterwache.marke(UUID.randomUUID(),
                wache.neueGeneration()));
        HaustierBahnCTest.Tier fremd = new HaustierBahnCTest.Tier();
        org.bukkit.entity.LightningStrike blitz = leer(org.bukkit.entity.LightningStrike.class);
        org.bukkit.entity.PigZombie piglin = leer(org.bukkit.entity.PigZombie.class);

        // [C18] Das Ereignis, auf das der Hoerer hoert - zugestellt nach seiner Liste.
        var zap = new com.destroystokyo.paper.event.entity.EntityZapEvent(ferkel.wesen, blitz,
                piglin);
        LeihrennenTest.zustellen(zap, wache);
        assertTrue(zap.isCancelled(), "Blitz am Begleiter");
        var wandel = new org.bukkit.event.entity.EntityTransformEvent(ferkel.wesen,
                List.of(piglin),
                org.bukkit.event.entity.EntityTransformEvent.TransformReason.LIGHTNING);
        wache.beimVerwandeln(wandel);
        assertTrue(wandel.isCancelled(), "Verwandlung des Begleiters");

        var fremdZap = new com.destroystokyo.paper.event.entity.EntityZapEvent(fremd.wesen,
                blitz, piglin);
        LeihrennenTest.zustellen(fremdZap, wache);
        assertFalse(fremdZap.isCancelled(), "ein fremdes Ferkel darf verwandelt werden");
        var fremdWandel = new org.bukkit.event.entity.EntityTransformEvent(fremd.wesen,
                List.of(piglin),
                org.bukkit.event.entity.EntityTransformEvent.TransformReason.LIGHTNING);
        wache.beimVerwandeln(fremdWandel);
        assertFalse(fremdWandel.isCancelled());
    }

    @Test
    @DisplayName("31qu-34 Tafel: Auswahl nur in erneuere gelesen; Decken-Hinweis im Befehl und"
            + " Lederfrage im Plugin angeschlossen; beide Verwandlungsriegel")
    void tafel() throws Exception {
        String standText = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Kosmetikstand.java"));
        String befehle = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/ParzellenBefehle.java"));
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        String wache = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Begleiterwache.java"));
        assertEquals(1, zaehle(standText, "ablage.auswahl("), "eine Lesestelle");
        int erneuere = standText.indexOf("void erneuere(Player spieler)");
        int lesung = standText.indexOf("ablage.auswahl(");
        int speichern = standText.indexOf("auswahlSpeicher.put(wer, auswahl);");
        assertTrue(erneuere > 0 && lesung > erneuere && speichern > lesung,
                "erst Ablage, dann Speicher - in erneuere");
        assertEquals(2, zaehle(standText, "gespeicherteAuswahl(wer)"),
                "Pferdeschmuck und Haustier lesen den Speicher");
        assertEquals(1, zaehle(befehle, "Kosmetiktext.deckenhinweis("));
        assertTrue(befehle.indexOf("Kosmetiktext.deckenhinweis(")
                > befehle.indexOf("private List<Component> antwort("));
        assertEquals(1, zaehle(plugin,
                "gibLederfrage(wer -> Pferdekosmetik.traegtLeder(stall.stand(wer)))"));
        // Die Befehle stehen schon, wenn richteBahnCEin die Frage setzt - sonst fiele der
        // Hinweis im Spiel still weg (if != null).
        int bau = plugin.indexOf("befehle = new ParzellenBefehle(");
        int spielzeit = plugin.indexOf("        richteSpielzeitEin();");
        int spielzeitMethode = plugin.indexOf("private void richteSpielzeitEin() {");
        int bahnC = plugin.indexOf("        richteBahnCEin();");
        assertTrue(bau > 0 && spielzeit > bau && bahnC > spielzeitMethode,
                "Befehle vor richteSpielzeitEin, richteBahnCEin darin: " + bau + " / "
                        + spielzeit + " / " + bahnC);
        assertTrue(wache.contains("public void beimVerwandeln("));
        assertTrue(wache.contains("public void beimBlitz("));
    }

    private static int zaehle(String text, String muster) {
        int n = 0;
        for (int i = text.indexOf(muster); i >= 0; i = text.indexOf(muster, i + 1)) {
            n++;
        }
        return n;
    }
}
