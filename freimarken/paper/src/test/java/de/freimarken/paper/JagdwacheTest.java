package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Jagdbuch;
import de.freimarken.kern.Jagdplan;
import de.freimarken.kern.Jagdstation;
import de.freimarken.kern.Jagdwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.SpeicherJagd;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.Speicherzug;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was ein Klick auf das Startschild und auf eine Station tut - durch die echten Ereignisse
 * [06.12.2026].
 *
 * <p>Die tragende Zusage: Die Wache sitzt auf LOWEST und bricht ihren EIGENEN Klick ab - so
 * schluckt der Stadtfrieden (HIGHEST, ignoreCancelled) keinen Stempel und schreibt keine
 * Absage daneben, und das Startschild oeffnet kein Bearbeiten. Jede andere Station bleibt
 * ein gewoehnlicher Block.
 */
@DisplayName("Die Jagdwache")
class JagdwacheTest {

    private static final Clock UHR = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"),
            ZoneOffset.UTC);
    private static final Jagdstation GLOCKE = new Jagdstation("glocke", "Die Glocke",
            Fundstelle.Bereich.STADT, 10, -59, 10, List.of("Ich laeute"), "Am Markt");
    private static final Jagdstation BRUNNEN = new Jagdstation("brunnen", "Der Brunnen",
            Fundstelle.Bereich.UMLAND, 30, -59, 30, List.of("Ich spruedele", "im Wald"),
            "Im Wald");
    private static final Jagdliste.Knopf SCHILD = new Jagdliste.Knopf(27, -53, 33);

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private World altfurt;
    private Jagdbuch buch;
    private Jagdwache wache;
    private Spielerprobe anna;
    private final List<Component> mitschrift = new ArrayList<>();

    @BeforeEach
    void aufbauen() {
        altfurt = Serverprobe.welt("freimarken:altfurt");
        buch = new Jagdbuch(new SpeicherJagd(), Jagdplan.ausStationen(List.of(GLOCKE, BRUNNEN)),
                new Jagdwerte(true, 2, 0, 5, 0, new Fundwerte.Belohnung(100L),
                        new Fundwerte.Belohnung(0L), 220), new SpeicherKasse(0L),
                new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE, new Speicherzug(),
                () -> ZoneOffset.UTC, UHR, new Random(3L));
        wache = new Jagdwache(buch, altfurt, SCHILD, Sprachprobe.spracheAusDemJar(),
                (wer, antwort) -> { }, UHR, List::of, wer -> null, wer -> "?",
                Logger.getLogger("JagdwacheTest"));
        mitschrift.clear();
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1)).inWelt(altfurt)
                .schreibtNach(mitschrift);
    }

    private PlayerInteractEvent klick(int x, int y, int z, EquipmentSlot hand) {
        return new PlayerInteractEvent(anna.spieler(), Action.RIGHT_CLICK_BLOCK, null,
                altfurt.getBlockAt(x, y, z), null, hand);
    }

    private static boolean abgebrochen(PlayerInteractEvent ereignis) {
        return ereignis.useInteractedBlock() == Event.Result.DENY
                && ereignis.useItemInHand() == Event.Result.DENY;
    }

    private List<String> chat() {
        return mitschrift.stream().map(Sprachprobe::nurText).toList();
    }

    @Test
    @DisplayName("1 - LOWEST und ignoreCancelled = false: vor dem Stadtfrieden, trotz Schutz")
    void prioritaet() throws Exception {
        EventHandler griff = Jagdwache.class.getMethod("beimKlicken",
                PlayerInteractEvent.class).getAnnotation(EventHandler.class);

        assertEquals(EventPriority.LOWEST, griff.priority());
        assertFalse(griff.ignoreCancelled());
    }

    @Test
    @DisplayName("2 - das Startschild: abgebrochen fuer beide Haende, die Haupthand startet")
    void startschild() {
        var haupt = klick(27, -53, 33, EquipmentSlot.HAND);
        wache.beimKlicken(haupt);
        var neben = klick(27, -53, 33, EquipmentSlot.OFF_HAND);
        wache.beimKlicken(neben);

        assertTrue(abgebrochen(haupt), "sonst oeffnet sich das Schild zum Bearbeiten");
        assertTrue(abgebrochen(neben));
        assertTrue(chat().get(0).startsWith("Die Schnitzeljagd beginnt!"), chat().toString());
        assertEquals(Jagdbuch.Bescheid.LAEUFT, buch.stand(anna.spieler().getUniqueId())
                .bescheid(), "die Nebenhand startet nicht noch einmal");
    }

    @Test
    @DisplayName("3 - die aktuelle Station: gestempelt und abgebrochen, auch wenn ein Schutz"
            + " vorher abgebrochen hat; die Nebenhand desselben Blocks mit")
    void stempel() {
        wache.beimKlicken(klick(27, -53, 33, EquipmentSlot.HAND));
        Jagdstation erste = buch.dieseWoche().get(0);
        mitschrift.clear();
        var haupt = klick(erste.x(), erste.y(), erste.z(), EquipmentSlot.HAND);
        haupt.setCancelled(true); // ein Schutz davor hat schon abgebrochen
        wache.beimKlicken(haupt);
        var neben = klick(erste.x(), erste.y(), erste.z(), EquipmentSlot.OFF_HAND);
        wache.beimKlicken(neben);

        assertTrue(abgebrochen(haupt));
        assertTrue(abgebrochen(neben), "sonst laeutet die Glocke beim Stempel doch");
        assertTrue(chat().get(0).startsWith("Gestempelt: " + erste.ort()), chat().toString());
        assertEquals(1, buch.stand(anna.spieler().getUniqueId()).stempel());
    }

    @Test
    @DisplayName("4 - eine andere Station bleibt ein gewoehnlicher Block: nicht abgebrochen, still")
    void andereStation() {
        wache.beimKlicken(klick(27, -53, 33, EquipmentSlot.HAND));
        Jagdstation zweite = buch.dieseWoche().get(1);
        mitschrift.clear();
        var haupt = klick(zweite.x(), zweite.y(), zweite.z(), EquipmentSlot.HAND);
        wache.beimKlicken(haupt);

        assertFalse(abgebrochen(haupt), "der Stadtfrieden entscheidet wie bei jedem Block");
        assertEquals(List.of(), chat(), "die Wache verraet nichts");
        assertEquals(0, buch.stand(anna.spieler().getUniqueId()).stempel());
    }

    private static final String ZWEITLAUF =
            "Dieser Lauf zaehlt nicht fuer den Wochenbesten - du kanntest schon Stationen.";

    private List<String> standImChat() {
        return Jagdwache.zeilen(Sprachprobe.spracheAusDemJar(),
                buch.stand(anna.spieler().getUniqueId())).stream()
                .map(Sprachprobe::nurText).toList();
    }

    @Test
    @DisplayName("5 - nach dem Zuruecksetzen mit einem Stempel: das Startschild und /jagd sagen,"
            + " dass der Lauf nicht fuer den Wochenbesten zaehlt - mit der Mark aus der Konfig")
    void zweitlaufHinweis() {
        wache.beimKlicken(klick(27, -53, 33, EquipmentSlot.HAND));
        Jagdstation erste = buch.dieseWoche().get(0);
        wache.beimKlicken(klick(erste.x(), erste.y(), erste.z(), EquipmentSlot.HAND));
        assertTrue(buch.setzeZurueck(anna.spieler().getUniqueId()).zweitlauf());
        mitschrift.clear();

        wache.beimKlicken(klick(27, -53, 33, EquipmentSlot.HAND));

        assertTrue(chat().get(0).startsWith("Die Schnitzeljagd beginnt!"), chat().toString());
        assertTrue(chat().get(1).startsWith(ZWEITLAUF), chat().toString());
        assertTrue(chat().get(1).contains("100"), "der Betrag aus den Werten: " + chat());
        assertTrue(chat().get(2).startsWith("Raetsel 1"), "erst der Hinweis, dann das Raetsel");
        assertTrue(standImChat().get(1).startsWith(ZWEITLAUF), standImChat().toString());
    }

    @Test
    @DisplayName("6 - nach dem Zuruecksetzen OHNE Stempel: kein Hinweis, weder am Schild noch in"
            + " /jagd")
    void ohneStempelKeinHinweis() {
        wache.beimKlicken(klick(27, -53, 33, EquipmentSlot.HAND));
        assertFalse(buch.setzeZurueck(anna.spieler().getUniqueId()).zweitlauf());
        mitschrift.clear();

        wache.beimKlicken(klick(27, -53, 33, EquipmentSlot.HAND));

        assertTrue(chat().get(0).startsWith("Die Schnitzeljagd beginnt!"), chat().toString());
        assertTrue(chat().stream().noneMatch(zeile -> zeile.startsWith(ZWEITLAUF)),
                chat().toString());
        assertTrue(standImChat().stream().noneMatch(zeile -> zeile.startsWith(ZWEITLAUF)),
                standImChat().toString());
    }

    @Test
    @DisplayName("7 - Zweitlauf ohne offene Mark (schon bezahlt): der Satz ohne Betrag")
    void zweitlaufOhneBelohnung() {
        Jagdbuch.Antwort laeuft = new Jagdbuch.Antwort(Jagdbuch.Bescheid.LAEUFT, 1, 2,
                java.util.Optional.empty(), java.util.Optional.of(BRUNNEN), 0L, 0L,
                java.util.Optional.empty(), 0, List.of(), java.util.Optional.empty(),
                java.util.OptionalLong.of(0L));

        List<String> zeilen = Jagdwache.zeilen(Sprachprobe.spracheAusDemJar(), laeuft).stream()
                .map(Sprachprobe::nurText).toList();

        assertEquals(ZWEITLAUF, zeilen.get(1), zeilen.toString());
    }

    @Test
    @DisplayName("31kd-29 [A33] der Haken am Ende: nur bei GESCHAFFT, einmal, mit dem Spieler;"
            + " wirft er, laeuft die Jagd normal weiter")
    void geschafftHakenWirft() {
        List<org.bukkit.entity.Player> gerufen = new ArrayList<>();
        wache.gibGeschafftHaken(wer -> {
            gerufen.add(wer);
            throw new IllegalStateException("Konfetti kaputt");
        });
        wache.beimKlicken(klick(27, -53, 33, EquipmentSlot.HAND));
        Jagdstation erste = buch.dieseWoche().get(0);
        Jagdstation zweite = buch.dieseWoche().get(1);
        wache.beimKlicken(klick(erste.x(), erste.y(), erste.z(), EquipmentSlot.HAND));
        assertEquals(List.of(), gerufen, "ein Stempel ist noch kein Ende");
        mitschrift.clear();
        var letzter = klick(zweite.x(), zweite.y(), zweite.z(), EquipmentSlot.HAND);
        wache.beimKlicken(letzter);

        assertEquals(List.of(anna.spieler()), gerufen);
        assertTrue(abgebrochen(letzter));
        assertTrue(chat().stream().anyMatch(zeile -> zeile.startsWith("Geschafft! Alle 2")),
                chat().toString());
        assertEquals(2, buch.stand(anna.spieler().getUniqueId()).stempel(),
                "beide Stempel stehen");
    }
}
