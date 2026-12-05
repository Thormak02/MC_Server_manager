package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Fundbuch;
import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundverzeichnis;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherFunde;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.Speicherzug;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was ein Klick und ein Schritt mit einem Fundstueck tun - durch die echten Ereignisse.
 *
 * <p>Die tragenden Zusagen: Der Klick auf eine Stelle wird ABGEBROCHEN (fuer beide Haende
 * und beim Drauftreten), gezaehlt wird nur der Rechtsklick der Haupthand - und ein Schutz,
 * der vorher abgebrochen hat, verhindert den Fund nicht.
 */
@DisplayName("Die Fundwache")
class FundwacheTest {

    private static final Clock UHR = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"),
            ZoneOffset.UTC);

    private static final Fundwerte WERTE = new Fundwerte(Map.of(
            Fundstelle.Stufe.LEICHT, new Fundwerte.Belohnung(250L),
            Fundstelle.Stufe.MITTEL, new Fundwerte.Belohnung(0L),
            Fundstelle.Stufe.SCHWER, new Fundwerte.Belohnung(2_000L,
                    Optional.of("titel-spurensucher"))),
            new Fundwerte.Belohnung(5_000L, Optional.of("titel-entdecker")));

    private static final Fundstelle EI = new Fundstelle("brunnenei", Fundstelle.Art.KLICK,
            Fundstelle.Stufe.LEICHT, Fundstelle.Bereich.STADT, new Quader(23, -57, 0, 23, -57,
            0), "Ein Ei im Brunnen");

    private static final Fundstelle TURM = new Fundstelle("kirchturm", Fundstelle.Art.ORT,
            Fundstelle.Stufe.SCHWER, Fundstelle.Bereich.STADT, new Quader(55, 60, -60, 61, 66,
            -54), "Ueber den Daechern");

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private World altfurt;
    private World anderswo;
    private SpeicherKasse kasse;
    private Fundbuch buch;
    private Fundwache wache;
    private Spielerprobe anna;
    private final List<String> effekte = new ArrayList<>();
    private final List<Component> mitschrift = new ArrayList<>();

    @BeforeEach
    void aufbauen() {
        altfurt = Serverprobe.welt("freimarken:altfurt");
        anderswo = Serverprobe.welt("freimarken:kornmark");
        kasse = new SpeicherKasse(0L);
        buch = new Fundbuch(new SpeicherFunde(), Fundverzeichnis.ausStellen(List.of(EI, TURM)),
                WERTE, kasse, new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE,
                new Speicherzug(), UHR);
        effekte.clear();
        wache = new Fundwache(buch, altfurt, Sprachprobe.spracheAusDemJar(),
                (wer, fund) -> effekte.add(wer.getName() + ":" + fund.stelle().schluessel()),
                Logger.getLogger("FundwacheTest"));
        mitschrift.clear();
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1)).inWelt(altfurt)
                .schreibtNach(mitschrift);
    }

    private PlayerInteractEvent klick(World welt, int x, int y, int z, Action art,
                                      EquipmentSlot hand) {
        return new PlayerInteractEvent(anna.spieler(), art, null, welt.getBlockAt(x, y, z),
                null, hand);
    }

    /** Was Anna im Chat gelesen hat - als reiner Text, ohne Farben. */
    private List<String> chat() {
        return mitschrift.stream().map(Sprachprobe::nurText).toList();
    }

    /** Abgebrochen heisst: weder der Block noch der Gegenstand in der Hand wirkt. */
    private static boolean abgebrochen(PlayerInteractEvent ereignis) {
        return ereignis.useInteractedBlock() == Event.Result.DENY
                && ereignis.useItemInHand() == Event.Result.DENY;
    }

    @Test
    @DisplayName("1 - ein Rechtsklick mit der Haupthand findet, bucht und bricht ab")
    void rechtsklickFindet() {
        var ereignis = klick(altfurt, 23, -57, 0, Action.RIGHT_CLICK_BLOCK,
                EquipmentSlot.HAND);

        wache.beimKlicken(ereignis);

        assertTrue(abgebrochen(ereignis), "die Kerze geht nicht aus");
        assertEquals(250L, kasse.guthaben(anna.kennung()));
        assertEquals(List.of("Fundstueck entdeckt: Ein Ei im Brunnen (leicht, 1 von 2)",
                "  Belohnung: 250 Mark"), chat());
        assertEquals(List.of("Anna:brunnenei"), effekte);
    }

    @Test
    @DisplayName("2 - die zweite Hand und das Drauftreten brechen ab, zaehlen aber nicht")
    void andereHandUndTreten() {
        var nebenhand = klick(altfurt, 23, -57, 0, Action.RIGHT_CLICK_BLOCK,
                EquipmentSlot.OFF_HAND);
        var getreten = new PlayerInteractEvent(anna.spieler(), Action.PHYSICAL, null,
                altfurt.getBlockAt(23, -57, 0), null);

        wache.beimKlicken(nebenhand);
        wache.beimKlicken(getreten);

        assertTrue(abgebrochen(nebenhand), "sonst zuendet die Zweithand die Kerze an");
        assertTrue(abgebrochen(getreten), "sonst wird das Ei zertreten");
        assertEquals(0L, kasse.guthaben(anna.kennung()));
        assertEquals(List.of(), chat());
    }

    @Test
    @DisplayName("3 - ein Schutz, der vorher abgebrochen hat, verhindert den Fund nicht")
    void schutzVerhindertNichts() throws Exception {
        var ereignis = klick(altfurt, 23, -57, 0, Action.RIGHT_CLICK_BLOCK,
                EquipmentSlot.HAND);
        ereignis.setCancelled(true);

        wache.beimKlicken(ereignis);

        assertEquals(250L, kasse.guthaben(anna.kennung()));
        // UND DIE ANMELDUNG: Ohne ignoreCancelled = false kaeme das abgebrochene
        // Ereignis gar nicht an - der Aufruf oben prueft nur die Methode.
        EventHandler anmeldung = Fundwache.class.getMethod("beimKlicken",
                PlayerInteractEvent.class).getAnnotation(EventHandler.class);
        assertFalse(anmeldung.ignoreCancelled());
        assertEquals(EventPriority.LOWEST, anmeldung.priority(),
                "vor jedem Schutz - sonst schreibt er eine Absage in den Handbalken");
    }

    @Test
    @DisplayName("4 - Linksklick, fremder Block und fremde Welt bleiben unberuehrt")
    void unberuehrt() {
        var links = klick(altfurt, 23, -57, 0, Action.LEFT_CLICK_BLOCK, EquipmentSlot.HAND);
        var daneben = klick(altfurt, 23, -56, 0, Action.RIGHT_CLICK_BLOCK,
                EquipmentSlot.HAND);
        var fremd = klick(anderswo, 23, -57, 0, Action.RIGHT_CLICK_BLOCK,
                EquipmentSlot.HAND);

        wache.beimKlicken(links);
        wache.beimKlicken(daneben);
        wache.beimKlicken(fremd);

        assertFalse(abgebrochen(links), "der Linksklick gehoert dem Schutz und dem Abbau");
        assertFalse(abgebrochen(daneben));
        assertFalse(abgebrochen(fremd));
        assertEquals(List.of(), chat());
    }

    @Test
    @DisplayName("5 - ein zweiter Klick zahlt nichts und sagt es kurz")
    void zweiterKlick() {
        wache.beimKlicken(klick(altfurt, 23, -57, 0, Action.RIGHT_CLICK_BLOCK,
                EquipmentSlot.HAND));
        mitschrift.clear();
        effekte.clear();

        var nochmal = klick(altfurt, 23, -57, 0, Action.RIGHT_CLICK_BLOCK,
                EquipmentSlot.HAND);
        wache.beimKlicken(nochmal);

        assertTrue(abgebrochen(nochmal));
        assertEquals(250L, kasse.guthaben(anna.kennung()));
        assertEquals(List.of("Dieses Fundstueck hast du schon."), chat());
        assertEquals(List.of(), effekte);
    }

    @Test
    @DisplayName("6 - ein Ort zaehlt beim Betreten - mit Kosmetik und alle gefunden")
    void ortUndAlle() {
        wache.beimKlicken(klick(altfurt, 23, -57, 0, Action.RIGHT_CLICK_BLOCK,
                EquipmentSlot.HAND));
        mitschrift.clear();

        wache.beimSchritt(new PlayerMoveEvent(anna.spieler(),
                new Location(altfurt, 54.5, 60, -57.5), new Location(altfurt, 55.5, 60, -57.5)));

        assertEquals(List.of(
                "Fundstueck entdeckt: Ueber den Daechern (schwer, 2 von 2)",
                "  Belohnung: 2.000 Mark",
                "  Freigeschaltet: Spurensucher - anlegen mit /mark muenzhaus tragen"
                        + " titel-spurensucher",
                "Du hast alle 2 Fundstuecke von Altfurt gefunden!",
                "  Belohnung: 5.000 Mark",
                "  Freigeschaltet: Entdecker von Altfurt - anlegen mit /mark muenzhaus tragen"
                        + " titel-entdecker"), chat());
        assertEquals(250L + 2_000L + 5_000L, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("7 - wer im Ort herumgeht oder ihn schon hat, liest nichts")
    void imOrtUndSchonGefunden() {
        wache.beimSchritt(new PlayerMoveEvent(anna.spieler(),
                new Location(altfurt, 54.5, 60, -57.5), new Location(altfurt, 55.5, 60, -57.5)));
        mitschrift.clear();

        wache.beimSchritt(new PlayerMoveEvent(anna.spieler(),
                new Location(altfurt, 55.5, 60, -57.5), new Location(altfurt, 56.5, 60, -57.5)));
        wache.beimSchritt(new PlayerMoveEvent(anna.spieler(),
                new Location(altfurt, 56.5, 60, -57.5), new Location(altfurt, 62.5, 60, -57.5)));
        wache.beimSchritt(new PlayerMoveEvent(anna.spieler(),
                new Location(altfurt, 62.5, 60, -57.5), new Location(altfurt, 61.5, 60, -57.5)));

        assertEquals(List.of(), chat(), "ein betretener Ort, den er schon hat, schweigt");
        assertEquals(2_000L, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("8 - ohne Welt oder ohne Stellen meldet sich die Wache nicht an")
    void anmeldung() {
        assertTrue(wache.hatStellen());
        assertFalse(new Fundwache(buch, null, Sprachprobe.spracheAusDemJar(), (w, f) -> { },
                Logger.getLogger("FundwacheTest")).hatStellen());
        Fundbuch leer = new Fundbuch(new SpeicherFunde(), Fundverzeichnis.ohneStellen(), WERTE,
                kasse, new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE, new Speicherzug(),
                UHR);
        assertFalse(new Fundwache(leer, altfurt, Sprachprobe.spracheAusDemJar(), (w, f) -> { },
                Logger.getLogger("FundwacheTest")).hatStellen());
    }

    @Test
    @DisplayName("9 - ein gestoerter Fund sagt es dem Spieler")
    void gestoert() {
        var fund = new Fundbuch.Fund(Fundbuch.Bescheid.GESTOERT, EI, 0, 2, 0L,
                Optional.empty(), false, 0L, Optional.empty(), List.of(),
                Optional.of(new IllegalStateException("weg")));

        assertEquals(List.of("Das Fundbuch hat gerade nicht geantwortet - versuch es gleich"
                + " noch einmal. Ob der Fund eingetragen ist, zeigt /funde."),
                wache.zeilen(fund, false).stream().map(Sprachprobe::nurText).toList());
    }
}
