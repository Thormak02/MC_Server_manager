package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchung;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherShops;
import de.freimarken.kern.SpeicherWerbung;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Warenprobe;
import de.freimarken.kern.Werbebuch;
import de.freimarken.kern.Werbewerte;
import de.freimarken.kern.Werbung;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@code /werbung} und der Marktvogt [07.12.2026, C4] - ohne Server. */
class WerbungBefehleTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Warenprobe STEIN = new Warenprobe("STONE", "ZWVpbi1zdGVpbg==");
    private static final Instant T0 = Instant.parse("2026-12-07T11:00:00Z");

    private final SpeicherWerbung ablage = new SpeicherWerbung();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final SpeicherShops shops = new SpeicherShops();
    // Eigene Zahlen, nicht die Vorgabe: Die Probe haengt nicht an der Preisliste.
    private final Werbewerte werte = new Werbewerte(true, 100L, 10, 2, 300L, 3, 2, 30, 0);
    private final AtomicInteger neuGezeichnet = new AtomicInteger();

    private WerbungBefehle befehle() {
        Werbebuch buch = new Werbebuch(ablage, kasse, new Speicherzug(), () -> werte,
                () -> T0);
        WerbungBefehle b = new WerbungBefehle(buch, shops, Sprachprobe.spracheAusDemJar(),
                () -> ZoneOffset.UTC, id -> "Anna", Logger.getLogger("probe"));
        b.nachAushang(neuGezeichnet::incrementAndGet);
        return b;
    }

    private static Kistenshop shop(UUID wer, int x) {
        return new Kistenshop("altfurt", x, -60, 5, x, -61, 5, wer, 16, 100L, 0L, STEIN,
                Set.of());
    }

    private List<Long> werbebuchungen(UUID wer) {
        return kasse.verlauf(wer, 100).stream().filter(b -> b.grund() == Buchungsgrund.WERBUNG)
                .map(Buchung::betrag).toList();
    }

    private static String text(List<Component> zeilen) {
        List<String> t = new ArrayList<>();
        zeilen.forEach(z -> t.add(Sprachprobe.nurText(z)));
        return String.join("\n", t);
    }

    @Test
    @DisplayName("1 - Hervorhebung: Fragen bucht nichts, Bestaetigen GENAU einmal, die zweite Bestaetigung fragt neu")
    void genauEineBuchung() {
        shops.schreibe(shop(ANNA, -10));
        kasse.gutschreiben(ANNA, 1_000L, Buchungsgrund.TAGESBONUS);
        WerbungBefehle b = befehle();
        String frage = text(b.markt(ANNA, 1, 3, false));
        assertTrue(frage.contains("/werbung markt 1 3 bestaetigen"), frage);
        assertTrue(werbebuchungen(ANNA).isEmpty(), "Fragen bucht nichts");
        String gebucht = text(b.markt(ANNA, 1, 3, true));
        assertTrue(gebucht.startsWith("Werbung gebucht"), gebucht);
        assertEquals(List.of(-300L), werbebuchungen(ANNA));
        // Ein zweites Ja (Doppelklick, Befehl wiederholt): kein Merker mehr - neue Frage.
        String nochmal = text(b.markt(ANNA, 1, 3, true));
        assertTrue(nochmal.contains("bestaetigen"), nochmal);
        assertEquals(List.of(-300L), werbebuchungen(ANNA), "keine zweite Buchung");
    }

    @Test
    @DisplayName("2 - Nummer zeigt beim Bestaetigen auf einen anderen Shop: neue Frage, keine Buchung; fremder Shop: Absage")
    void andererShopFragtNeu() {
        shops.schreibe(shop(ANNA, 10));
        shops.schreibe(shop(BERT, 20));
        kasse.gutschreiben(ANNA, 1_000L, Buchungsgrund.TAGESBONUS);
        WerbungBefehle b = befehle();
        assertEquals(1, b.eigeneShops(ANNA).size(), "nur eigene Shops");
        b.markt(ANNA, 1, 2, false);
        // Ein neuer eigener Shop VOR dem alten in der Ordnung: Nummer 1 ist jetzt ein anderer.
        shops.schreibe(shop(ANNA, -30));
        String r = text(b.markt(ANNA, 1, 2, true));
        assertTrue(r.contains("bestaetigen"), r);
        assertTrue(werbebuchungen(ANNA).isEmpty());
        assertTrue(text(b.markt(ANNA, 3, 2, false)).contains("nicht dein eigener"));
    }

    @Test
    @DisplayName("3 - Aushang: Text mit spitzer Klammer abgewiesen; sonst eine Buchung, und die Tafel zeichnet neu")
    void aushangEineBuchung() {
        kasse.gutschreiben(ANNA, 1_000L, Buchungsgrund.TAGESBONUS);
        WerbungBefehle b = befehle();
        String nein = text(b.aushang(ANNA, 1, "<red>Hallo", false));
        assertTrue(nein.startsWith("Der Text geht so nicht"), nein);
        b.aushang(ANNA, 2, "Frische  Fische bei Anna", false);
        String ja = text(b.aushang(ANNA, 2, "Frische Fische bei Anna", true));
        assertTrue(ja.startsWith("Werbung gebucht"), ja);
        assertEquals(List.of(-600L), werbebuchungen(ANNA));
        assertEquals(1, neuGezeichnet.get());
        b.aushang(ANNA, 2, "Frische Fische bei Anna", true);
        assertEquals(List.of(-600L), werbebuchungen(ANNA), "keine zweite Buchung");
    }

    @Test
    @DisplayName("4 - Aushangzeile ohne MiniMessage-Wirkung: der Text kommt woertlich an, ohne Klick")
    void aushangOhneMiniMessage() {
        String roh = "<red>x<click:run_command:/op Anna>y";
        Werbung w = new Werbung(1L, Werbebuch.AUSHANG, ANNA, null, 0, 0, 0, roh, T0,
                T0.plusSeconds(60), 300L, null);
        List<Component> z = Werbeaushang.zeilen(Sprachprobe.spracheAusDemJar(), List.of(w),
                "300 Mark", id -> "Anna");
        String alles = text(z);
        assertTrue(alles.contains("Anna: " + roh), alles);
        z.forEach(WerbungBefehleTest::ohneKlick);
    }

    private static void ohneKlick(Component c) {
        assertNull(c.clickEvent(), "ein Spielertext darf keinen Klick tragen");
        c.children().forEach(WerbungBefehleTest::ohneKlick);
    }

    private static Werbemenue.Lage lage(boolean an, boolean verwalter, int marktTage) {
        return new Werbemenue.Lage("Marktvogt Konrad", an, "100 Mark", "300 Mark", marktTage,
                3, List.of(new Werbemenue.Shop(1, "1 2 3"), new Werbemenue.Shop(2, "4 5 6")),
                List.of(new Werbemenue.Laufend(false, 7L, 0, "Fische", "08.12.2026")),
                verwalter, List.of(new Werbemenue.Zeile(7L, "Anna", "Fische")));
    }

    private static String befehl(Menuetafel t, int fach) {
        return Menuetafel.getippt(t.imFach(fach).orElseThrow().ziel());
    }

    @Test
    @DisplayName("5 - Menue: Dauerknoepfe bis zur Hoechstdauer, Ja tippt genau den Befehl, Team-Knopf nur fuer Verwalter")
    void menueSeiten() {
        Menuetafel tage = Werbemenue.tage(lage(true, false, 7), 2, 100L, b -> b + " Mark");
        assertTrue(tage.imFach(11).isPresent() && tage.imFach(12).isPresent()
                && tage.imFach(13).isPresent());
        assertFalse(tage.imFach(14).isPresent(), "14 Tage liegt ueber der Hoechstdauer 7");
        Menuetafel ja = Werbemenue.marktJa(lage(true, false, 7), 2, 7, "700 Mark");
        assertEquals("werbung markt 2 7 bestaetigen", befehl(ja, Schmiedmenue.FACH_JA));
        Menuetafel aus = Werbemenue.aushangJa(lage(true, false, 7), 2, "Fische bei Anna",
                "600 Mark");
        assertEquals("werbung aushang 2 Fische bei Anna bestaetigen",
                befehl(aus, Schmiedmenue.FACH_JA));
        assertFalse(Werbemenue.start(lage(true, false, 7)).imFach(8).isPresent());
        assertTrue(Werbemenue.start(lage(true, true, 7)).imFach(8).isPresent());
        // Ohne Recht keine Entfernen-Seite, auch nicht ueber einen getippten Seitennamen.
        assertFalse(Werbemenue.entfernenJa(lage(true, false, 7), 7L)
                .imFach(Schmiedmenue.FACH_JA).isPresent());
        assertEquals("werbung entfernen 7", befehl(Werbemenue.entfernenJa(lage(true, true, 7),
                7L), Schmiedmenue.FACH_JA));
        // Abgeschaltet: keine Buchungsknoepfe.
        assertFalse(Werbemenue.start(lage(false, false, 7)).imFach(20).isPresent());
        assertTrue(Werbemenue.start(lage(true, false, 7)).imFach(20).isPresent());
    }

    @Test
    @DisplayName("43f-1 - /werbung: die Wurzel haengt im echten Befehlsbaum, und Wurzel und liste laufen ihre Zweige")
    void wurzelDispatcht() throws Exception {
        Befehlsprobe baum = new Befehlsprobe(List.of(befehle().werbung()));
        Spielerprobe wer = new Spielerprobe("Anna", ANNA, WerbungBefehle.RECHT);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, wer),
                "werbung", "werbung", "werbung liste", "werbung liste");
    }
}
