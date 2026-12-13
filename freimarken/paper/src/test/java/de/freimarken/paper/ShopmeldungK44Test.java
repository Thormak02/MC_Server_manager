package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Handelsart;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Shopmeldeart;
import de.freimarken.kern.Shopmeldesammler;
import de.freimarken.kern.Shopregel;
import de.freimarken.kern.SpeicherShopmeldungen;
import de.freimarken.kern.Warenprobe;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Shopbesitzer-Meldung im Spiel [13.12.2026, K44 Nacharbeit] - ohne Server. */
@DisplayName("Shopmeldung (K44 Nacharbeit)")
class ShopmeldungK44Test {

    private static final UUID BESITZER = UUID.fromString("00000000-0000-0000-0000-0000044a0001");
    private static final UUID KUNDE = UUID.fromString("00000000-0000-0000-0000-0000044a0002");

    private final Map<UUID, Audience> online = new HashMap<>();
    private final List<String> mitschrift = new ArrayList<>();
    private final SpeicherShopmeldungen ablage = new SpeicherShopmeldungen();
    private final Shopmeldesammler sammler = new Shopmeldesammler(ablage);
    private int takt = 10;

    private final Shopmeldung meldung = new Shopmeldung(sammler,
            Sprachprobe.spracheAusDemJar(), new Shopmeldung.Anwesende() {
                @Override
                public Audience da(UUID wer) {
                    return online.get(wer);
                }

                @Override
                public Collection<UUID> alle() {
                    return List.copyOf(online.keySet());
                }
            }, new Shopmeldung.Faeden() {
                @Override
                public void hintergrund(Runnable arbeit) {
                    arbeit.run();
                }

                @Override
                public void haupt(Runnable arbeit) {
                    arbeit.run();
                }
            }, wer -> wer.equals(KUNDE) ? "Anna" : "?", () -> takt,
            Logger.getLogger("ShopmeldungK44Test"));

    private void kommt() {
        online.put(BESITZER, new Audience() {
            @Override
            public void sendMessage(Component zeile) {
                mitschrift.add(Sprachprobe.nurText(zeile));
            }
        });
    }

    private static Kistenshop shop(UUID besitzer) {
        return new Kistenshop("freimarken:altfurt", 1, 64, 1, 1, 63, 1, besitzer, 16, 100L, 80L,
                new Warenprobe("Diamant", "inhalt"), Set.of());
    }

    @Test
    @DisplayName("44k-n10 SOFORT online: eine Zeile je Handel mit Kunde, Ware, Erloes; nichts gesammelt")
    void sofortOnline() {
        ablage.setzeArt(BESITZER, Shopmeldeart.SOFORT);
        sammler.lade(BESITZER);
        kommt();
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_KAUFT,
                new Shopregel.Handel(100L, 5L, 95L, 16));
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_VERKAUFT,
                new Shopregel.Handel(80L, 4L, 76L, 16));
        assertEquals(2, mitschrift.size(), String.join("\n", mitschrift));
        assertTrue(mitschrift.get(0).startsWith("Anna hat an deinem Shop 16x Diamant gekauft - +95"),
                mitschrift.get(0));
        assertTrue(mitschrift.get(1).startsWith("Anna hat deinem Shop 16x Diamant verkauft - -80"),
                "angekauft zahlt der Besitzer den vollen Preis: " + mitschrift.get(1));
        meldung.liefere(BESITZER, false);
        assertEquals(2, mitschrift.size(), "SOFORT sammelt online nichts");
    }

    @Test
    @DisplayName("44k-n11 SAMMEL (ab Werk): offline gesammelt, beim Beitritt nur die Zeile der Richtung mit Umsatz")
    void sammelBeimBeitritt() {
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_KAUFT,
                new Shopregel.Handel(100L, 5L, 95L, 16));
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_KAUFT,
                new Shopregel.Handel(100L, 5L, 95L, 16));
        assertTrue(mitschrift.isEmpty());
        kommt();
        meldung.liefere(BESITZER, true);
        assertEquals(1, mitschrift.size(), String.join("\n", mitschrift));
        assertTrue(mitschrift.get(0).startsWith(
                "Deine Shops haben seit der letzten Meldung 32 Stueck verkauft - +190"),
                mitschrift.get(0));
        meldung.liefere(BESITZER, false);
        assertEquals(1, mitschrift.size(), "gemeldet ist gemeldet");
    }

    @Test
    @DisplayName("44k-n12 Bundshop und AUS melden nichts; weg beim Senden -> zurueck in den Sammelstand")
    void bundAusUndWeg() {
        kommt();
        meldung.gehandelt(shop(null), KUNDE, Handelsart.KUNDE_KAUFT,
                new Shopregel.Handel(100L, 0L, 100L, 16));
        meldung.liefere(BESITZER, false);
        assertTrue(mitschrift.isEmpty(), "der Bund hat keinen Besitzer");
        // weg zwischen Nehmen und Senden: Faeden.haupt laeuft, wenn er schon fort ist
        online.clear();
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_VERKAUFT,
                new Shopregel.Handel(80L, 0L, 80L, 16));
        meldung.liefere(BESITZER, true);
        kommt();
        meldung.liefere(BESITZER, false);
        assertEquals(1, mitschrift.size(), "zurueckgelegt und beim naechsten Mal gemeldet");
        assertTrue(mitschrift.get(0).contains("16 Stueck angekauft"), mitschrift.get(0));
        // AUS: gar nichts
        ablage.setzeArt(BESITZER, Shopmeldeart.AUS);
        sammler.lade(BESITZER);
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_KAUFT,
                new Shopregel.Handel(100L, 0L, 100L, 16));
        meldung.liefere(BESITZER, false);
        assertEquals(1, mitschrift.size());
    }

    @Test
    @DisplayName("44k-n13 Takt: erst nach takt-minuten Takten gemeldet, 0 = nie im Takt; geschrieben wird jeden Takt")
    void takt() {
        kommt();
        takt = 2;
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_KAUFT,
                new Shopregel.Handel(100L, 0L, 100L, 16));
        meldung.takt();
        assertTrue(mitschrift.isEmpty(), "erste Minute: nur geschrieben");
        assertEquals(de.freimarken.kern.Shopumsatz.verkauft(16, 100), ablage.nimm(BESITZER),
                "der Takt hat gebuendelt geschrieben");
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_KAUFT,
                new Shopregel.Handel(100L, 0L, 100L, 16));
        meldung.takt();
        assertEquals(1, mitschrift.size(), "zweite Minute: gemeldet");
        takt = 0;
        meldung.gehandelt(shop(BESITZER), KUNDE, Handelsart.KUNDE_KAUFT,
                new Shopregel.Handel(100L, 0L, 100L, 16));
        meldung.takt();
        meldung.takt();
        meldung.takt();
        assertEquals(1, mitschrift.size(), "0 = nur beim Beitritt");
    }

    @Test
    @DisplayName("44k-n14 Menue: drei Knoepfe tippen /shop meldung sammel|sofort|aus")
    void menue() {
        Menuetafel tafel = Shopmeldung.tafel();
        assertEquals(List.of("shop meldung sammel", "shop meldung sofort", "shop meldung aus"),
                tafel.eintraege().stream().map(Menuetafel.Eintrag::befehl).toList());
        assertEquals(1, tafel.zeilen());
        // Der Befehlsbaum nennt die Literale als Text (Tafel 31eg) - sie muessen die Woerter
        // der Art bleiben, sonst tippt ein Knopf einen Befehl, den es nicht gibt.
        assertEquals(List.of("sammel", "sofort", "aus"), java.util.Arrays.stream(
                Shopmeldeart.values()).map(Shopmeldeart::wort).toList());
    }

    @Test
    @DisplayName("44k-n9 Quelltext: Melder, Beitritt, Takt, Befehl und Herunterfahren sind im Plugin verdrahtet")
    void verdrahtet() throws Exception {
        String text = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        for (String zeile : List.of("shophandel.gibMelder(shopmeldung);",
                "registerEvents(shopmeldung, this);",
                "runTaskTimer(this, shopmeldung::takt, 1200L, 1200L);",
                ".mitMeldung(() -> shopmeldung,",
                "shopmeldung.beimHerunterfahren();",
                "new de.freimarken.daten.MariaShopmeldungen(datenbank)")) {
            assertTrue(text.contains(zeile), "fehlt im Plugin: " + zeile);
        }
        String handel = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/Shophandel.java"));
        assertTrue(handel.contains("if (sorte == Sorte.SHOP) {\n                    melde(shop, kunde, art, handel);"),
                "der Melder haengt am VOLLZOGEN des Spielershops");
    }
}
