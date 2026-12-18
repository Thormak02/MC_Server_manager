package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Lotteriebuch;
import de.freimarken.kern.Lotteriewerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLose;
import de.freimarken.kern.SpeicherWettbewerb;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Wettbewerbsbuch;
import de.freimarken.kern.Wettbewerbswerte;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zeitwerte;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [R50 F50] Die Orts-Menues der Lotterie und des Angelwettbewerbs: Seiten, Knoepfe, der
 * EINE Weg (Befehl) und die Anschluesse (Kontorschreiber, Figurenliste, Plugin).
 *
 * <p>Die Uhr ist festgenagelt, der Wuerfel auch: jede Probe sagt, in welcher Lage sie steht.
 */
@DisplayName("Orts-Menues Lotterie und Angelwettbewerb [R50 F50]")
class OrtsspieleBahnF50Test {

    private static final UUID ANNA = Spielerprobe.kennungAus(5001);
    private static final UUID BERT = Spielerprobe.kennungAus(5002);
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 20);
    private static final Instant MITTAGS = TAG.atTime(12, 0).atZone(BERLIN).toInstant();
    private static final Instant IM_FENSTER = TAG.atTime(18, 30).atZone(BERLIN).toInstant();

    private SpeicherKasse mark;
    private SpeicherLose lose;
    private Wirtschaftsstand stand;
    private SpeicherWettbewerb ablage;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static Lotteriewerte lotto(boolean an) {
        return new Lotteriewerte(an, 1, 3, 500L, 200, 250_000L, List.of(
                new Lotteriewerte.Gewinn("a-mark", Lotteriewerte.Art.MARK, 1, 700L, "", ""),
                new Lotteriewerte.Gewinn("b-ding", Lotteriewerte.Art.GEGENSTAND, 1, 4L,
                        "diamond", "Schoener Stein")));
    }

    private static Wettbewerbswerte angeln(boolean an) {
        return new Wettbewerbswerte(an, LocalTime.of(18, 0), Duration.ofMinutes(60),
                EnumSet.allOf(DayOfWeek.class), 250L, 0L, List.of(50, 30, 20), 1,
                Map.of("heart_of_the_sea", 100), 0);
    }

    @BeforeEach
    void vorher() {
        mark = new SpeicherKasse(0L);
        lose = new SpeicherLose();
        ablage = new SpeicherWettbewerb();
        mark.eroeffne(ANNA);
        mark.eroeffne(BERT);
        stand = standMit(lotto(true), angeln(true));
    }

    private static Wirtschaftsstand standMit(Lotteriewerte l, Wettbewerbswerte w) {
        return new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitLotterie(l).mitWettbewerb(w)
                .mitZeit(new Zeitwerte(BERLIN, Zeitwerte.VORGABE.takt(),
                        Zeitwerte.VORGABE.untaetigNach())));
    }

    private Lotteriebuch lotteriebuch() {
        return new Lotteriebuch(mark, lose, stand, new Speicherzug());
    }

    private Lotterieseite lotterieseite() {
        Lotteriebuch b = lotteriebuch();
        return new Lotterieseite(() -> b, () -> MITTAGS, m -> m + " Mark");
    }

    private static Optional<Menuetafel.Eintrag> imFach(Menuetafel t, int fach) {
        return t.eintraege().stream().filter(e -> e.fach() == fach).findFirst();
    }

    private static String text(Menuetafel.Eintrag e) {
        return Sprachprobe.nurText(Sprachprobe.spracheAusDemJar()
                .bau(e.erklaerung(), 1L, e.einsatz()).get(0));
    }

    // ------------------------------------------------------------------ Lotterie

    @Test
    @DisplayName("F50-1 Lotterie: gratis, mit Preis, genug und aus - je ein Stand, der Knopf nur"
            + " wenn ein Zug geht")
    void lotterieStand() {
        // Gratis: noch kein Los heute.
        Menuetafel t = lotterieseite().seite(ANNA, false);
        assertSame(LotterieSatz.MENUE_LOS_GRATIS, imFach(t, Lotterieseite.LOS).orElseThrow()
                .erklaerung());
        assertEquals(new Menuetafel.Ziel.Befehl("lotterie ziehen"),
                imFach(t, Lotterieseite.ZIEHEN).orElseThrow().ziel());
        assertEquals("Dein naechstes Los ist gratis. Heute gezogen: 0 von 3.",
                text(imFach(t, Lotterieseite.LOS).orElseThrow()));
        // Mit Preis: das erste Los ist gezogen.
        lose.zaehleEins(ANNA, TAG);
        t = lotterieseite().seite(ANNA, false);
        Menuetafel.Eintrag los = imFach(t, Lotterieseite.LOS).orElseThrow();
        assertSame(LotterieSatz.MENUE_LOS_PREIS, los.erklaerung());
        assertEquals("Dein naechstes Los kostet 500 Mark. Heute gezogen: 1 von 3.", text(los));
        assertTrue(imFach(t, Lotterieseite.ZIEHEN).isPresent());
        // Genug: die Tagesgrenze ist erreicht - kein Knopf.
        lose.zaehleEins(ANNA, TAG);
        lose.zaehleEins(ANNA, TAG);
        t = lotterieseite().seite(ANNA, false);
        assertSame(LotterieSatz.MENUE_LOS_GENUG, imFach(t, Lotterieseite.LOS).orElseThrow()
                .erklaerung());
        assertTrue(imFach(t, Lotterieseite.ZIEHEN).isEmpty(), "bei Tagesgrenze kein Knopf");
        // Aus: lotterie.an false - ein Eintrag, kein Knopf, keine Gewinnliste.
        stand = standMit(lotto(false), angeln(true));
        t = lotterieseite().seite(ANNA, false);
        assertEquals(1, t.eintraege().size());
        assertSame(LotterieSatz.MENUE_LOS_AUS, t.eintraege().get(0).erklaerung());
    }

    @Test
    @DisplayName("F50-2 Lotterie: ein Wechsel der Einstellung wirkt beim naechsten Zeichnen"
            + " (nichts wird beim Bauen der Seite gemerkt)")
    void lotterieLiestBeimZeichnen() {
        Lotterieseite seite = lotterieseite();
        assertSame(LotterieSatz.MENUE_LOS_GRATIS, imFach(seite.seite(ANNA, false),
                Lotterieseite.LOS).orElseThrow().erklaerung());
        stand.uebernimm(Wirtschaftswerte.VORGABE.mitLotterie(lotto(false))
                .mitZeit(new Zeitwerte(BERLIN, Zeitwerte.VORGABE.takt(),
                        Zeitwerte.VORGABE.untaetigNach())));
        assertSame(LotterieSatz.MENUE_LOS_AUS, imFach(seite.seite(ANNA, false),
                Lotterieseite.LOS).orElseThrow().erklaerung());
    }

    @Test
    @DisplayName("F50-3 Lotterie: Zurueck nur beim Kontorschreiber; der Auszug nennt die"
            + " haeufigsten fuenf und zeigt mit ... auf den Rest")
    void lotterieZurueckUndAuszug() {
        assertTrue(imFach(lotterieseite().seite(ANNA, false), Lotterieseite.ZURUECK).isEmpty());
        assertEquals(new Menuetafel.Ziel.Seite(Figurmenue.START),
                imFach(lotterieseite().seite(ANNA, true), Lotterieseite.ZURUECK).orElseThrow()
                        .ziel());
        List<Lotteriewerte.Gewinn> sieben = new java.util.ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            sieben.add(new Lotteriewerte.Gewinn("g" + i, Lotteriewerte.Art.MARK, i, 100L * i,
                    "", ""));
        }
        Lotteriewerte w = new Lotteriewerte(true, 1, 3, 500L, 200, 250_000L, sieben);
        assertEquals("700 Mark, 600 Mark, 500 Mark, 400 Mark, 300 Mark ...",
                lotterieseite().auszug(w));
        assertEquals("700 Mark, 4 x Schoener Stein", lotterieseite().auszug(lotto(true)));
    }

    @Test
    @DisplayName("F50-4 Lotterie: der Knopf ist der Befehl - getippt zieht er EIN Los ueber den"
            + " Befehlsweg, im Fenster auch bei Doppelklick nur einmal")
    void lotterieKnopfIstDerBefehl() throws CommandSyntaxException {
        Menuetafel.Eintrag knopf = imFach(lotterieseite().seite(ANNA, false),
                Lotterieseite.ZIEHEN).orElseThrow();
        // Der Weg: derselbe Text wie von Hand, durch LotterieBefehle (Riegel, Wurf, Zug).
        Spielerprobe anna = new Spielerprobe("Anna", ANNA, LotterieBefehle.RECHT);
        Lotteriebuch buch = lotteriebuch();
        Befehlsprobe baum = new Befehlsprobe(List.of(new LotterieBefehle(buch,
                Sprachprobe.spracheAusDemJar(), () -> MITTAGS, new java.util.Random() {
                    @Override
                    public long nextLong(long grenze) {
                        return 0L;
                    }
                }, spieler -> null).lotterie()));
        assertEquals(1, baum.tippe(knopf.befehl(), anna));
        assertEquals(1, lose.lies(ANNA, TAG).loseHeute(), "ein Los gezogen");
        assertEquals(700L, mark.guthaben(ANNA), "das gratis Los zahlte 700 aus");
        // Im Fenster: LEFT, LEFT, DOUBLE_CLICK auf den Knopf tippt genau EINEN Befehl.
        Spielerprobe gerd = new Spielerprobe("Gerd", ANNA);
        Menuehalter halter = new Menuehalter(lotterieseite().seite(ANNA, false), ANNA,
                "lotterie", "l");
        Menuewache wache = new Menuewache(Logger.getLogger("probe"));
        Inventory oben = inventar(halter, 27);
        Inventory unten = inventar(null, 36);
        for (ClickType art : List.of(ClickType.LEFT, ClickType.LEFT, ClickType.DOUBLE_CLICK,
                ClickType.SHIFT_LEFT)) {
            wache.beimKlicken(new InventoryClickEvent(sicht(gerd.spieler(), oben, unten),
                    InventoryType.SlotType.CONTAINER, Lotterieseite.ZIEHEN, art,
                    InventoryAction.PICKUP_ALL));
        }
        assertEquals(List.of(Spielerprobe.INVENTAR_ZU, "/lotterie ziehen"), gerd.gefuehrt());
    }

    @Test
    @DisplayName("F50-5 Lotterie: der Knopf auf der Liste des Kontorschreibers - nur bei"
            + " laufender Lotterie, vier Reihen, freies Fach")
    void lotterieKnopfAmKontor() {
        Menuetafel liste = new Menuetafel(GegnerSatz.MENUE_TITEL, 4, List.of());
        Menuetafel mit = lotterieseite().mitKnopf(liste);
        Menuetafel.Eintrag e = imFach(mit, Lotterieseite.KNOPF).orElseThrow();
        assertEquals(new Menuetafel.Ziel.Seite(Lotterieseite.START), e.ziel());
        assertSame(LotterieSatz.MENUE_KNOPF_NAME, e.name());
        // Drei Reihen: unveraendert.
        Menuetafel klein = new Menuetafel(GegnerSatz.MENUE_TITEL, 3, List.of());
        assertSame(klein, lotterieseite().mitKnopf(klein));
        // Fach belegt: unveraendert.
        Menuetafel belegt = new Menuetafel(GegnerSatz.MENUE_TITEL, 4, List.of(
                new Menuetafel.Eintrag(Lotterieseite.KNOPF, MenueSatz.FG_ZURUECK_NAME,
                        MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow", "")));
        assertSame(belegt, lotterieseite().mitKnopf(belegt));
        // Lotterie aus: kein Knopf - und nach dem Wiedereinschalten wieder da (gelesen je Zeichnen).
        Lotterieseite seite = lotterieseite();
        stand.uebernimm(Wirtschaftswerte.VORGABE.mitLotterie(lotto(false))
                .mitZeit(new Zeitwerte(BERLIN, Zeitwerte.VORGABE.takt(),
                        Zeitwerte.VORGABE.untaetigNach())));
        assertSame(liste, seite.mitKnopf(liste));
        stand.uebernimm(Wirtschaftswerte.VORGABE.mitLotterie(lotto(true))
                .mitZeit(new Zeitwerte(BERLIN, Zeitwerte.VORGABE.takt(),
                        Zeitwerte.VORGABE.untaetigNach())));
        assertNotSame(liste, seite.mitKnopf(liste));
    }

    @Test
    @DisplayName("F50-6 Ortsmenues: der Kontor-Ort zeigt den Knopf auf Start und Liste, die"
            + " Lotterieseite mit Zurueck, andere Seiten unberuehrt; Figur mit menue lotterie"
            + " ist ein gemeldeter Ort")
    void kontorAnschluss() {
        Ortsmenues o = new Ortsmenues(null, null, id -> null, Figurenliste.Klaenge::vorgabe,
                null, (ticks, was) -> () -> { }, null);
        Menuetafel liste = new Menuetafel(GegnerSatz.MENUE_TITEL, 4, List.of());
        o.melde("auftragsbrett", (wer, figur, seite) -> liste, "freimarken.auftrag");
        Lotterieseite seite = lotterieseite();
        assertTrue(o.gibLotterieseite("auftragsbrett", seite));
        assertFalse(o.gibLotterieseite("gibt-es-nicht", seite), "ohne Ort bleibt alles");
        Player p = new Spielerprobe("Anna", ANNA).spieler();
        Ortsmenues.Ortsseite k = o.gemeldet().get("auftragsbrett").seite();
        for (String s : new String[] {null, Figurmenue.START, Auftragmenue.LISTE + "0",
                Auftragmenue.LISTE + "2"}) {
            assertTrue(imFach(k.seite(p, null, s), Lotterieseite.KNOPF).isPresent(),
                    "Knopf auf " + s);
        }
        assertSame(liste, k.seite(p, null, Auftragmenue.AUFTRAG + "5"), "andere Seiten bleiben");
        Menuetafel lo = k.seite(p, null, Lotterieseite.START);
        assertSame(LotterieSatz.MENUE_TITEL, lo.titel());
        assertTrue(imFach(lo, Lotterieseite.ZURUECK).isPresent());
        // Die eigene Figur: melde + Recht + Figurenliste kennt den Namen.
        assertTrue(Figurenliste.MENUES.contains("lotterie"));
        assertTrue(Figurenliste.MENUES.contains("wettbewerb"));
    }

    // ------------------------------------------------------------------ Wettbewerb

    private Wettbewerbsseite wettbewerbsseite(Instant jetzt) {
        Wettbewerbsbuch b = new Wettbewerbsbuch(mark, ablage, stand, new Speicherzug());
        WettbewerbBefehle befehle = new WettbewerbBefehle(b, Sprachprobe.spracheAusDemJar(),
                () -> jetzt, w -> w.equals(ANNA) ? "Anna" : "Bert");
        return new Wettbewerbsseite(() -> b, () -> jetzt, m -> m + " Mark",
                befehle::naechsterBeginn, befehle::uhrzeit,
                w -> w.equals(ANNA) ? "Anna" : "Bert");
    }

    @Test
    @DisplayName("F50-7 Wettbewerb: Fenster in Ortszeit, Startgeld/Topf, Knopf nur im Fenster"
            + " und ohne Anmeldung")
    void wettbewerbStand() {
        Menuetafel t = wettbewerbsseite(IM_FENSTER).seite(ANNA);
        Menuetafel.Eintrag fenster = imFach(t, Wettbewerbsseite.FENSTER).orElseThrow();
        assertSame(WettbewerbSatz.MENUE_FENSTER_OFFEN, fenster.erklaerung());
        assertEquals("Der Wettbewerb laeuft bis 19:00.", text(fenster));
        assertEquals("Startgeld 250 Mark. Im Topf liegen 0 Mark, dabei sind 0.",
                text(imFach(t, Wettbewerbsseite.TOPF).orElseThrow()));
        assertEquals(new Menuetafel.Ziel.Befehl("wettbewerb anmelden"),
                imFach(t, Wettbewerbsseite.ANMELDEN).orElseThrow().ziel());
        assertSame(WettbewerbSatz.MENUE_RANG_LEER,
                imFach(t, Wettbewerbsseite.RANGLISTE).orElseThrow().erklaerung());
        // Vor dem Fenster: der naechste Beginn, kein Knopf.
        Menuetafel davor = wettbewerbsseite(MITTAGS).seite(ANNA);
        assertEquals("Gerade laeuft keiner. Der naechste beginnt um 18:00.",
                text(imFach(davor, Wettbewerbsseite.FENSTER).orElseThrow()));
        assertTrue(imFach(davor, Wettbewerbsseite.ANMELDEN).isEmpty());
        // Aus: ein Eintrag.
        stand = standMit(lotto(true), angeln(false));
        Menuetafel aus = wettbewerbsseite(IM_FENSTER).seite(ANNA);
        assertEquals(1, aus.eintraege().size());
        assertSame(WettbewerbSatz.MENUE_FENSTER_AUS, aus.eintraege().get(0).erklaerung());
    }

    @Test
    @DisplayName("F50-8 Wettbewerb: der Knopf meldet ueber den Befehl an (Startgeld, EIN Mal), danach"
            + " steht dort der eigene Stand und die Rangliste nennt Plaetze")
    void wettbewerbAnmeldenUndRangliste() throws CommandSyntaxException {
        mark.gutschreiben(ANNA, 1_000L, Buchungsgrund.BESTAND);
        mark.gutschreiben(BERT, 1_000L, Buchungsgrund.BESTAND);
        Menuetafel.Eintrag knopf = imFach(wettbewerbsseite(IM_FENSTER).seite(ANNA),
                Wettbewerbsseite.ANMELDEN).orElseThrow();
        Wettbewerbsbuch buch = new Wettbewerbsbuch(mark, ablage, stand, new Speicherzug());
        Spielerprobe anna = new Spielerprobe("Anna", ANNA, WettbewerbBefehle.RECHT);
        Befehlsprobe baum = new Befehlsprobe(List.of(new WettbewerbBefehle(buch,
                Sprachprobe.spracheAusDemJar(), () -> IM_FENSTER, w -> "Anna").wettbewerb()));
        assertEquals(1, baum.tippe(knopf.befehl(), anna));
        assertEquals(750L, mark.guthaben(ANNA), "250 Startgeld");
        assertTrue(buch.dabei(ANNA, IM_FENSTER));
        buch.meldeAn(BERT, IM_FENSTER);
        buch.zaehleFang(ANNA, IM_FENSTER, "heart_of_the_sea");
        Menuetafel t = wettbewerbsseite(IM_FENSTER).seite(ANNA);
        Menuetafel.Eintrag dabei = imFach(t, Wettbewerbsseite.ANMELDEN).orElseThrow();
        assertSame(WettbewerbSatz.MENUE_DABEI_ERKLAERUNG, dabei.erklaerung());
        assertFalse(dabei.tut(), "wer dabei ist, hat keinen Knopf mehr");
        assertEquals("Platz 1, Punkte: 100.", text(dabei));
        assertEquals("1. Anna (100), 2. Bert (0)",
                text(imFach(t, Wettbewerbsseite.RANGLISTE).orElseThrow()));
    }

    // ------------------------------------------------------------------ Anschluss im Plugin

    @Test
    @DisplayName("F50-9 Plugin: richteSpielseitenEin wird aufgerufen und meldet beide Orte und"
            + " den Kontor-Knopf (Quelltext, denn das Plugin ist ohne Server nicht zu betreten)")
    void pluginRuftDieSeiten() throws Exception {
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("        richteSpielseitenEin();"),
                "richteSpielseitenEin() wird in onEnable gerufen");
        assertTrue(plugin.contains("ortsmenues.melde(\"lotterie\""));
        assertTrue(plugin.contains("ortsmenues.melde(\"wettbewerb\""));
        assertTrue(plugin.contains("ortsmenues.gibLotterieseite(\"auftragsbrett\", lotterie)"));
        // Die Reihenfolge: die Spielseiten NACH dem Kontorschreiber (richteBahnAEin meldet ihn).
        assertTrue(plugin.indexOf("        richteBahnAEin();")
                < plugin.indexOf("        richteSpielseitenEin();"));
        // Beide Seiten haengen an den Befehlen, nie an buch.ziehe / buch.meldeAn.
        for (String datei : new String[] {"Lotterieseite.java", "Wettbewerbsseite.java"}) {
            String q = Quellen.text(Quellen.ordner().resolve(datei));
            assertFalse(q.contains(".ziehe(") || q.contains(".meldeAn("),
                    datei + " darf nicht selbst buchen - nur der Befehl");
        }
        assertTrue(Files.exists(Quellen.ordner().resolve("Lotterieseite.java")));
    }

    // ------------------------------------------------------------------ Hilfen (wie MenuewacheTest)

    private static Inventory inventar(Object halter, int groesse) {
        return (Inventory) Proxy.newProxyInstance(
                OrtsspieleBahnF50Test.class.getClassLoader(), new Class<?>[] {Inventory.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getHolder" -> halter;
                    case "getSize" -> groesse;
                    case "getType" -> InventoryType.CHEST;
                    case "toString" -> "Inventar von " + halter;
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    private static InventoryView sicht(org.bukkit.entity.HumanEntity wer, Inventory oben,
                                       Inventory unten) {
        return (InventoryView) Proxy.newProxyInstance(
                OrtsspieleBahnF50Test.class.getClassLoader(),
                new Class<?>[] {InventoryView.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getPlayer" -> wer;
                    case "getTopInventory" -> oben;
                    case "getBottomInventory" -> unten;
                    case "getType" -> InventoryType.CHEST;
                    case "convertSlot" -> {
                        int roh = (int) werte[0];
                        yield roh < oben.getSize() ? roh : roh - oben.getSize();
                    }
                    case "getInventory" -> {
                        int roh = (int) werte[0];
                        yield roh < 0 ? null : roh < oben.getSize() ? oben : unten;
                    }
                    case "getSlotType" -> InventoryType.SlotType.CONTAINER;
                    case "toString" -> "Sicht von " + wer.getName();
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }
}
