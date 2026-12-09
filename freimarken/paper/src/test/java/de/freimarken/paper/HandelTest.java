package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Handelswerte;
import de.freimarken.kern.Kassenattrappe;
import de.freimarken.kern.Spielerhandel.Zustand;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der direkte Handel vom Befehl bis in beide Rucksaecke, gespielt in {@link Handelsprobe}. */
@DisplayName("Der direkte Handel")
class HandelTest {

    private static final Handelswerte GESCHLOSSEN =
            new Handelswerte(false, 10, Handelswerte.UEBERALL, 3L, 60L, List.of());

    private final Handelsprobe p = new Handelsprobe(new Kassenattrappe(1_000L));
    private final Handelsprobe.Handelnder anna = p.anna;
    private final Handelsprobe.Handelnder ben = p.ben;

    private static void las(Handelsprobe.Handelnder wer, String stueck) {
        String chat = wer.probe.chatBild().toString();
        assertTrue(chat.contains(stueck), chat);
    }

    private void stehen(double annasX, double bensX) {
        var welt = Serverprobe.welt("freimarken:altfurt");
        anna.probe.inWelt(welt).anOrt(new Location(welt, annasX, 64.0, 0.0));
        ben.probe.inWelt(welt).anOrt(new Location(welt, bensX, 64.0, 0.0));
    }

    @Test
    @DisplayName("Einer fragt, der andere nimmt an - und dann gehen beide Fenster auf")
    void anfrage() {
        p.tippt(anna, "handel Ben");
        las(anna, "Du hast Ben gefragt. Die Anfrage gilt 60 Sekunden");
        las(ben, "/handel Anna");
        p.tippt(anna, "handel Ben");
        las(anna, "steht noch");
        assertEquals(List.of(), p.mitschrift);

        p.tippt(ben, "handel Anna");
        // Erst BEIDE zu: Was einer am Mauszeiger haelt, fehlte sonst in der Rechnung.
        assertEquals(List.of("Anna zu", "Ben zu", "Anna auf", "Ben auf"), p.mitschrift);
        assertSame(p.handel(), Handelshalter.von(ben.fenster).orElseThrow().handel());
    }

    @Test
    @DisplayName("Die Anfrage gilt fuer EINEN Handel und so lange, wie eingestellt")
    void anfrageVerbraucht() {
        p.offen();
        anna.schliesst();
        p.takt();
        p.tippt(ben, "handel Anna");
        las(ben, "Du hast Anna gefragt");

        p.werte = new Handelswerte(true, 10, Handelswerte.UEBERALL, 3L, 90L, List.of());
        p.uhr += 90_000_000_000L;
        p.tippt(anna, "handel Ben");
        las(anna, "Du hast Ben gefragt. Die Anfrage gilt 90 Sekunden");
    }

    @Test
    @DisplayName("Fiele einem beim Oeffnen etwas auf den Boden, bleiben Fenster und Anfrage stehen")
    void haendeVoll() {
        p.tippt(ben, "handel Anna");
        for (int platz = 0; platz < 36; platz++) {
            ben.hat(platz, Material.DIRT, 64);
        }
        ben.amZeiger = new Handelsprobe.Stueck(Material.DIAMOND, 64);
        p.tippt(anna, "handel Ben");
        las(anna, "Ben hat gerade die Haende voll");
        ben.amZeiger = new Handelsprobe.Stueck(Material.AIR, 0);
        ben.anderes.setItem(0, new Handelsprobe.Stueck(Material.DIAMOND, 64));
        p.tippt(anna, "handel Ben");
        ben.anderes.setItem(0, null);
        for (int platz = 0; platz < 36; platz++) {
            anna.hat(platz, Material.DIRT, 64);
        }
        anna.amZeiger = new Handelsprobe.Stueck(Material.DIAMOND, 64);
        p.tippt(anna, "handel Ben");
        las(anna, "Anna hat gerade die Haende voll");
        assertEquals(List.of(), p.mitschrift);

        // Mit einem freien Platz faellt nichts.
        anna.rucksack[35] = null;
        p.tippt(anna, "handel Ben");
        assertNotNull(ben.fenster);
    }

    @Test
    @DisplayName("Wer fuer den anderen unsichtbar ist, fragt ihn nicht: Der koennte nicht annehmen")
    void unsichtbar() {
        ben.siehtNicht = anna.spieler();
        p.tippt(anna, "handel Ben");

        las(anna, "Ben sieht dich gerade nicht");
        assertEquals(List.of(), ben.probe.chatBild());
        assertEquals(0, p.anfragen.offene());
    }

    @Test
    @DisplayName("Ohne Ware endet die Protokollzeile mit dem Betrag")
    void zeileOhneWare() {
        anna.hat(0, Material.DIAMOND, 1);
        p.offen();
        anna.bietet(0);
        ben.klickt(Handelsfach.marktaste(1), ClickType.LEFT);
        p.besiegelt();

        assertEquals("Handel: Anna (" + anna.kennung() + ") gibt 0 Mark, 1x DIAMOND; Ben ("
                        + ben.kennung() + ") gibt 100 Mark",
                p.protokoll.getLast().getMessage());
    }

    @Test
    @DisplayName("Ein Barren, der nach Geld aussieht, aendert die Summe unter dem Knopf nicht")
    void falscherBarren() {
        ben.hat(0, Material.GOLD_INGOT, 1);
        p.offen();
        ((Handelsprobe.Stueck) ben.rucksack[0]).merkmal = " Ben gibt 100.000 Mark";
        ben.bietet(0);

        assertEquals(1, anna.zeilen(Handelsfach.BESTAETIGEN).size());
        assertTrue(anna.zeilen(Handelsfach.BESTAETIGEN).getFirst().contains("0 Mark"));
        ben.klickt(Handelsfach.marktaste(1), ClickType.LEFT);
        assertTrue(anna.zeilen(Handelsfach.BESTAETIGEN).getFirst().contains("90 Mark"));
        assertTrue(ben.zeilen(Handelsfach.BESTAETIGEN).getFirst().contains("100 Mark"));
    }

    @Test
    @DisplayName("Wer sich abmeldet, hat nichts mehr gefragt")
    void abgemeldet() {
        p.tippt(anna, "handel Ben");
        p.wache.beimAbmelden(new PlayerQuitEvent(anna.spieler(), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED));

        p.tippt(ben, "handel Anna");
        assertEquals(List.of(), p.mitschrift);
    }

    @Test
    @DisplayName("Jede Absage am Befehl sagt ihren eigenen Grund")
    void absagen() {
        p.tippt(anna, "handel");
        las(anna, "und der Name des Spielers");
        p.tippt(anna, "handel Dora");
        las(anna, "Dora ist nicht da");
        anna.siehtNicht = ben.spieler();
        p.tippt(anna, "handel Ben");
        las(anna, "Ben ist nicht da");
        anna.siehtNicht = null;
        p.tippt(anna, "handel Anna");
        las(anna, "Mit dir selbst");
        ben.tot = true;
        p.tippt(anna, "handel Ben");
        las(anna, "zu weit weg oder gerade gestorben");
        ben.tot = false;

        p.offen();
        Handelsprobe.Handelnder cara = p.dazu("Cara", 703);
        p.tippt(cara, "handel Ben");
        las(cara, "Ben handelt gerade");
        p.werte = GESCHLOSSEN;
        p.tippt(cara, "handel Ben");
        las(cara, "gerade geschlossen");
        assertEquals(List.of(), ben.probe.chatBild());
    }

    @Test
    @DisplayName("Ware gegen Ware und Geld: Alles liegt genau einmal da, und beide sind gespeichert")
    void tausch() {
        anna.hat(0, Material.DIAMOND, 64).hat(9, Material.DIRT, 60);
        ben.hat(8, Material.DIRT, 64).hat(35, Material.ENDER_PEARL, 16);
        p.offen();
        anna.klickt(Handelsprobe.rohesFachVon(0), ClickType.RIGHT);
        ben.bietet(8);
        ben.bietet(35);
        ben.klickt(Handelsfach.marktaste(1), ClickType.LEFT);
        ben.klickt(Handelsfach.marktaste(0), ClickType.SHIFT_RIGHT);
        p.besiegelt();

        assertEquals(List.of("63x DIAMOND", "60x DIRT", "16x ENDER_PEARL", "64x DIRT"),
                List.of(anna.rucksack[0] + "", anna.rucksack[1] + "", anna.rucksack[2] + "",
                        anna.rucksack[9] + ""));
        assertEquals(List.of("1x DIAMOND"), ben.inhalt());
        // 10 Prozent von 99 sind 9,9 - aufgerundet 10 [08.12.2026, E2].
        assertEquals(List.of(1_000L + 99L - 10L, 1_000L - 99L), p.guthaben());
        for (Handelsprobe.Handelnder wer : List.of(anna, ben)) {
            assertEquals(Arrays.asList(wer.rucksack), Arrays.asList(wer.gespeichert));
            assertNull(wer.fenster);
            assertEquals(1, wer.probe.chatBild().size());
            las(wer, "Der Handel ist abgeschlossen");
        }
        assertEquals("Handel: Anna (" + anna.kennung() + ") gibt 0 Mark, 1x DIAMOND; Ben ("
                        + ben.kennung() + ") gibt 99 Mark, 64x DIRT, 16x ENDER_PEARL",
                p.protokoll.getLast().getMessage());
    }

    @Test
    @DisplayName("Im Angebot und in beiden Fenstern liegen Kopien")
    void kopien() {
        anna.hat(0, Material.DIAMOND, 64);
        p.offen();
        anna.bietet(0);

        assertEquals("64x DIAMOND", anna.fach(Handelsfach.meinPosten(0)));
        assertEquals("64x DIAMOND", ben.fach(Handelsfach.seinPosten(0)));
        var posten = p.handel().posten(anna.kennung()).getFirst().ware();
        assertNotSame(anna.rucksack[0], posten);
        for (Handelsprobe.Handelnder wer : List.of(anna, ben)) {
            for (int fach = 0; fach < Handelsfach.FAECHER; fach++) {
                assertNotSame(anna.rucksack[0], wer.fenster.getItem(fach));
                assertNotSame(posten, wer.fenster.getItem(fach));
            }
        }
    }

    @Test
    @DisplayName("Veraendert sich der Gegenstand nach dem Anbieten, wird er nicht uebergeben")
    void veraendert() {
        anna.hat(0, Material.DIAMOND, 1);
        p.offen();
        anna.bietet(0);
        ((Handelsprobe.Stueck) anna.rucksack[0]).merkmal = " beschaedigt";
        p.besiegelt();

        las(ben, "Anna hat einen angebotenen Gegenstand nicht mehr");
        assertEquals(List.of("1x DIAMOND beschaedigt"), anna.inhalt());
        assertEquals(List.of(), ben.inhalt());
        assertEquals(List.of(), p.handel().posten(anna.kennung()));
        assertEquals(Zustand.OFFEN, p.handel().zustand());
    }

    @Test
    @DisplayName("Fehlt beim ersten Versuch das Geld, stimmt der zweite aufs Stueck")
    void zweiterVersuch() {
        anna.hat(0, Material.DIAMOND, 64);
        p.offen();
        anna.bietet(0);
        ben.klickt(Handelsfach.marktaste(1), ClickType.LEFT);
        p.kasse.abbuchen(ben.kennung(), 1_000L, Buchungsgrund.SHOP_GEKAUFT);
        p.besiegelt();
        las(anna, "Das Guthaben von Ben reicht nicht");
        assertEquals(List.of("64x DIAMOND"), anna.inhalt());

        ben.klickt(Handelsfach.marktaste(1), ClickType.RIGHT);
        p.besiegelt();
        assertEquals(List.of(), anna.inhalt());
        assertEquals(List.of("64x DIAMOND"), ben.inhalt());
        assertEquals(List.of(1_000L, 0L), p.guthaben());
    }

    @Test
    @DisplayName("Wirft der zweite Rucksack beim Setzen, hat jeder genau das, was er vorher hatte")
    void rucksackWirft() {
        anna.hat(0, Material.DIAMOND, 64);
        ben.hat(0, Material.DIRT, 10);
        p.offen();
        anna.bietet(0);
        ben.bietet(0);
        anna.klickt(Handelsfach.marktaste(1), ClickType.LEFT);
        ben.setzenWirft = true;
        p.besiegelt();

        assertEquals(List.of("64x DIAMOND"), anna.inhalt());
        assertEquals(List.of("10x DIRT"), ben.inhalt());
        assertEquals(List.of(1_000L, 1_000L), p.guthaben());
        las(ben, "es hat nichts den Besitzer gewechselt");
    }

    @Test
    @DisplayName("Ein Rucksack, der nur 16 je Platz fasst, bekommt auch nicht mehr")
    void rucksackgrenze() {
        anna.hat(0, Material.DIAMOND, 64);
        ben.jePlatz = 16;
        p.offen();
        anna.bietet(0);
        p.besiegelt();

        assertEquals(List.of("16x DIAMOND", "16x DIAMOND", "16x DIAMOND", "16x DIAMOND"),
                ben.inhalt());
    }

    @Test
    @DisplayName("JEDER Klick wird abgesagt, und nur vier Arten wirken")
    void klickarten() {
        anna.hat(0, Material.DIAMOND, 64);
        p.offen();
        Set<ClickType> wirken = EnumSet.noneOf(ClickType.class);
        for (ClickType art : ClickType.values()) {
            for (int fach : List.of(Handelsprobe.rohesFachVon(0), Handelsfach.marktaste(1),
                    Handelsfach.MEIN_GELD, -999)) {
                assertTrue(anna.klickt(fach, art).isCancelled(), art + " auf " + fach);
            }
            if (!p.handel().posten(anna.kennung()).isEmpty()) {
                wirken.add(art);
            }
            p.handel().nimmWeg(anna.kennung(), 0, p.uhr);
        }
        assertEquals(EnumSet.of(ClickType.LEFT, ClickType.SHIFT_LEFT, ClickType.RIGHT,
                ClickType.SHIFT_RIGHT), wirken);
        assertEquals(List.of("64x DIAMOND"), anna.inhalt());
    }

    @Test
    @DisplayName("Abgesagt ist der Klick auch, wenn das Auswerten wirft")
    void erstAbsagen() {
        p.offen();
        anna.rucksack[0] = new Handelsprobe.Stueck(Material.DIAMOND, 1) {
            @Override
            public Handelsprobe.Stueck clone() {
                throw new IllegalStateException("kaputt");
            }
        };
        InventoryClickEvent klick = anna.klick(Handelsprobe.rohesFachVon(0), ClickType.LEFT);

        assertThrows(IllegalStateException.class, () -> p.wache.beimKlicken(klick));
        assertTrue(klick.isCancelled());
    }

    @Test
    @DisplayName("Ziehen wird abgesagt, und in einer fremden Kiste bleibt alles, wie es ist")
    void ziehenUndFremdeKiste() {
        p.offen();
        assertTrue(zieht(anna).isCancelled());

        anna.fenster = Handelsprobe.kiste(null, Handelsfach.FAECHER);
        assertFalse(zieht(anna).isCancelled());
        assertFalse(anna.klickt(0, ClickType.LEFT).isCancelled());
    }

    private InventoryDragEvent zieht(Handelsprobe.Handelnder wer) {
        InventoryDragEvent ereignis = new InventoryDragEvent(wer.sicht(), null,
                new Handelsprobe.Stueck(Material.DIRT, 1), false, new HashMap<>());
        p.wache.beimZiehen(ereignis);
        return ereignis;
    }

    @Test
    @DisplayName("Wer in das Fenster eines anderen geraet, bewegt darin nichts")
    void fremderKlicker() {
        ben.hat(0, Material.DIRT, 1);
        p.offen();
        ben.fenster = anna.fenster;

        assertTrue(ben.klickt(Handelsprobe.rohesFachVon(0), ClickType.LEFT).isCancelled());
        assertEquals(List.of(), p.handel().posten(anna.kennung()));
        assertEquals(List.of(), p.handel().posten(ben.kennung()));
    }

    @Test
    @DisplayName("Ein Klick auf den eigenen Posten nimmt ihn heraus, einer auf den fremden nicht")
    void herausnehmen() {
        anna.hat(0, Material.DIAMOND, 64).hat(1, Material.DIRT, 1);
        p.offen();
        anna.bietet(0);
        anna.bietet(1);
        anna.bietet(20);
        ben.klickt(Handelsfach.seinPosten(0), ClickType.LEFT);
        ben.klickt(Handelsfach.meinPosten(0), ClickType.LEFT);
        assertEquals(2, p.handel().posten(anna.kennung()).size());

        anna.klickt(Handelsfach.meinPosten(0), ClickType.LEFT);
        assertEquals("1x DIRT", anna.fach(Handelsfach.meinPosten(0)));
        assertEquals("1x DIRT", ben.fach(Handelsfach.seinPosten(0)));
        assertEquals("null", ben.fach(Handelsfach.seinPosten(1)));
    }

    @Test
    @DisplayName("Schliesst einer, gehen beide Fenster zu, und beide lesen es EINMAL")
    void schliessen() {
        anna.hat(0, Material.DIAMOND, 64);
        p.offen();
        anna.bietet(0);
        p.warte();
        anna.bestaetigt();
        ben.bestaetigt();
        assertEquals(Zustand.BESIEGELT, p.handel().zustand());

        ben.schliesst();
        p.takt();
        p.takt();
        assertNull(anna.fenster);
        assertEquals(List.of("64x DIAMOND"), anna.inhalt());
        for (Handelsprobe.Handelnder wer : List.of(anna, ben)) {
            assertEquals(1, wer.probe.chatBild().size());
            las(wer, "Der Handel ist abgebrochen");
        }
    }

    @Test
    @DisplayName("Abbrechen wirkt sofort, die Fenster gehen im naechsten Takt zu")
    void abbrechen() {
        p.offen();
        p.mitschrift.clear();
        var handel = p.handel();

        anna.klickt(Handelsfach.ABBRECHEN, ClickType.LEFT);
        assertEquals(Zustand.ZU, handel.zustand());
        assertEquals(List.of(), p.mitschrift);

        p.takt();
        assertEquals(List.of("Anna zu", "Ben zu"), p.mitschrift);
    }

    @Test
    @DisplayName("Das Ende des einen Handels schliesst das Fenster des naechsten nicht")
    void naechsterHandel() {
        Handelsprobe.Handelnder cara = p.dazu("Cara", 703);
        p.offen();
        anna.schliesst();
        p.tippt(cara, "handel Anna");
        p.tippt(anna, "handel Cara");
        p.takt();

        assertNull(ben.fenster);
        assertNotNull(anna.fenster);
        assertNotNull(cara.fenster);
    }

    @Test
    @DisplayName("Auch was aus dem Rucksack gelesen wird, sind Kopien")
    void gelesenWerdenKopien() {
        anna.hat(0, Material.DIAMOND, 64);
        var gelesen = new Handelsgepaeck(wer -> anna.spieler(), () -> p.werte)
                .inhalt(anna.kennung()).get(0);

        assertEquals(64, gelesen.menge());
        assertEquals("1x DIAMOND", gelesen.muster().toString());
        assertEquals("64x DIAMOND", anna.rucksack[0].toString());
    }

    @Test
    @DisplayName("Uebergeben wird nicht im Klick, sondern im Takt danach")
    void naechsterTakt() {
        anna.hat(0, Material.DIAMOND, 64);
        p.offen();
        anna.bietet(0);
        p.warte();
        anna.bestaetigt();
        ben.bestaetigt();
        assertEquals(List.of("64x DIAMOND"), anna.inhalt());

        p.takt();
        assertEquals(List.of("64x DIAMOND"), ben.inhalt());
    }

    @Test
    @DisplayName("Laesst sich ein Fenster nicht oeffnen, ist der Handel zu Ende")
    void oeffnetNicht() {
        ben.oeffnetNicht = true;
        p.offen();
        p.takt();

        assertNull(anna.fenster);
        assertEquals(0, p.geplant());
    }

    @Test
    @DisplayName("Beim Abschalten gehen alle Handelsfenster sofort zu - und nur die")
    void abschalten() {
        p.offen();
        var handel = p.handel();
        Handelsprobe.Handelnder cara = p.dazu("Cara", 703);
        cara.fenster = Handelsprobe.kiste(null, 27);

        p.fenster.brichAllesAb(List.of(anna.spieler(), ben.spieler(), cara.spieler()));
        assertEquals(Zustand.ZU, handel.zustand());
        assertNull(anna.fenster);
        assertNull(ben.fenster);
        assertNotNull(cara.fenster);
        las(anna, "Der Handel ist abgebrochen");
    }

    @Test
    @DisplayName("Laeuft die Sperre ab, geht der Knopf ohne Klick auf - und nach dem Ende ruht der Takt")
    void sperreLaeuftAb() {
        anna.hat(0, Material.DIAMOND, 64);
        p.offen();
        anna.bietet(0);
        assertTrue(anna.fach(Handelsfach.BESTAETIGEN).contains("Kurz warten"));

        p.warte();
        for (int i = 0; i < 10; i++) {
            p.takt();
        }
        assertTrue(anna.fach(Handelsfach.BESTAETIGEN).contains("du bekommst NICHTS"));
        assertTrue(ben.fach(Handelsfach.BESTAETIGEN).endsWith("Bestaetigen"));

        anna.schliesst();
        for (int i = 0; i < 10; i++) {
            p.takt();
        }
        assertEquals(0, p.geplant());
    }

    @Test
    @DisplayName("Schalter, Reichweite und Tod gelten auch noch bei der Uebergabe")
    void hindernisBeiDerUebergabe() {
        anna.hat(0, Material.DIAMOND, 64);
        p.offen();
        anna.bietet(0);
        p.werte = GESCHLOSSEN;
        p.besiegelt();
        las(ben, "Es hat nichts den Besitzer gewechselt");

        p.werte = new Handelswerte(true, 10, 16L, 3L, 60L, List.of());
        stehen(0.0, 0.0);
        p.offen();
        anna.bietet(0);
        stehen(0.0, 16.5);
        p.besiegelt();
        las(ben, "nicht mehr beisammen");

        stehen(0.0, 0.0);
        p.offen();
        anna.bietet(0);
        ben.tot = true;
        p.besiegelt();
        las(ben, "nicht mehr beisammen");
        assertEquals(List.of("64x DIAMOND"), anna.inhalt());
    }

    @Test
    @DisplayName("Nah ist: dieselbe Welt und hoechstens so viele Bloecke; 0 heisst ueberall")
    void reichweite() {
        stehen(0.0, 16.0);
        assertTrue(Handelsgepaeck.beisammen(anna.spieler(), ben.spieler(), 16L));
        assertFalse(Handelsgepaeck.beisammen(anna.spieler(), ben.spieler(), 15L));
        assertTrue(Handelsgepaeck.beisammen(anna.spieler(), ben.spieler(), Long.MAX_VALUE));

        var werder = Serverprobe.welt("freimarken:hafenwerder");
        ben.probe.inWelt(werder).anOrt(new Location(werder, 0.0, 64.0, 0.0));
        assertFalse(Handelsgepaeck.beisammen(anna.spieler(), ben.spieler(), Long.MAX_VALUE));
        assertTrue(Handelsgepaeck.beisammen(anna.spieler(), ben.spieler(),
                Handelswerte.UEBERALL));
        assertFalse(Handelsgepaeck.beisammen(anna.spieler(), null, Handelswerte.UEBERALL));
    }

    @Test
    @DisplayName("Schweigt die Datenbank beim Oeffnen, wechselt nur Ware - und kein Klick fragt sie")
    void ohneGuthaben() {
        Handelsprobe stumm = new Handelsprobe(new Kassenattrappe(1_000L) {
            @Override
            public long guthaben(UUID spieler) {
                throw new IllegalStateException("keine Verbindung");
            }
        });
        stumm.anna.hat(0, Material.DIAMOND, 64);
        stumm.offen();
        stumm.anna.klickt(Handelsfach.marktaste(1), ClickType.LEFT);
        assertTrue(stumm.anna.fach(Handelsfach.marktaste(1)).contains("Geld geht gerade nicht"));

        stumm.anna.bietet(0);
        stumm.besiegelt();
        assertEquals(List.of("64x DIAMOND"), stumm.ben.inhalt());
    }

    @Test
    @DisplayName("Ohne Betragstasten wechselt nur Ware, und ihre Faecher sind leer")
    void ohneTasten() {
        p.werte = new Handelswerte(true, 10, Handelswerte.UEBERALL, 3L, 60L, List.of());
        p.offen();
        for (int taste = 0; taste < Handelswerte.HOECHSTENS_TASTEN; taste++) {
            assertEquals("null", anna.fach(Handelsfach.marktaste(taste)));
            anna.klickt(Handelsfach.marktaste(taste), ClickType.LEFT);
        }
        assertEquals(0L, p.handel().mark(anna.kennung()));
    }

    @Test
    @DisplayName("Ein Neuladen aendert an einem offenen Handel weder Tasten noch Gebuehr")
    void einstellungenStehenFest() {
        p.offen();
        p.werte = new Handelswerte(true, 50, Handelswerte.UEBERALL, 3L, 60L,
                List.of(500L, 500L));
        anna.klickt(Handelsfach.marktaste(1), ClickType.LEFT);

        assertEquals(100L, p.handel().mark(anna.kennung()));
        assertEquals(10, p.handel().prozent());
    }

    @Test
    @DisplayName("Zufaellige Handel: Von jeder Ware ist danach gleich viel da")
    void zufaellig() {
        Random zufall = new Random(7L);
        List<Material> arten = List.of(Material.DIRT, Material.DIAMOND, Material.ENDER_PEARL);
        int vollzogen = 0;
        for (int runde = 0; runde < 100; runde++) {
            Handelsprobe q = new Handelsprobe(new Kassenattrappe(1_000L));
            for (var wer : List.of(q.anna, q.ben)) {
                for (int platz = 0; platz < 36; platz++) {
                    Material art = arten.get(zufall.nextInt(arten.size()));
                    if (zufall.nextInt(10) < 8) {
                        wer.hat(platz, art, 1 + zufall.nextInt(art == Material.ENDER_PEARL
                                ? 16 : 64));
                    }
                }
            }
            List<Integer> vorher = arten.stream().map(q::stueck).toList();
            q.offen();
            for (int klick = 0; klick < 12; klick++) {
                (zufall.nextBoolean() ? q.anna : q.ben).klickt(
                        Handelsprobe.rohesFachVon(zufall.nextInt(36)),
                        zufall.nextBoolean() ? ClickType.LEFT : ClickType.RIGHT);
            }
            q.besiegelt();
            assertEquals(vorher, arten.stream().map(q::stueck).toList(), "Runde " + runde);
            vollzogen += q.anna.fenster == null ? 1 : 0;
        }
        assertTrue(vollzogen > 50, "fast nichts wurde uebergeben: " + vollzogen);
    }
}
