package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Shopwerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherShops;
import de.freimarken.kern.Warenprobe;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [R50 D50] Der Anzeigename der Welt in den Zeilen von {@code /markt} und {@code /shop liste}.
 *
 * <p>Vorher stand in jeder Zeile der Schluessel mit Namensraum ({@code freimarken:altfurt
 * 104/-60/19}) - den liest kein Spieler, und er steht nirgends sonst. Jetzt kommt der Name
 * aus {@code welten.<welt>.anzeigename}, wie bei den Saetzen der Ankunft [37d].
 */
class WeltanzeigeBahnD50Test {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final Clock UHR = Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"),
            ZoneOffset.UTC);
    private static final UUID BESITZER = Spielerprobe.kennungAus(5002);

    private SpeicherShops shops;
    private World altfurt;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        altfurt = Serverprobe.welt(ALTFURT);
        shops = new SpeicherShops();
    }

    private static Kistenshop bundstand(int x) {
        return new Kistenshop(ALTFURT, x, -60, 19, x, -60, 20, null, 1, 30L, 0L,
                new Warenprobe("DIAMOND", "inhalt-von-DIAMOND"), Set.of());
    }

    private static Kistenshop annasLaden(int x) {
        return new Kistenshop(ALTFURT, x, -60, 19, x, -60, 20, BESITZER, 16, 100L, 80L,
                new Warenprobe("STONE", "inhalt-von-STONE"), Set.of());
    }

    private MarktBefehle markt(java.util.function.Function<String, String> weltname) {
        var befehle = new MarktBefehle(shops, new Wirtschaftsstand(Wirtschaftswerte.VORGABE
                .mitHandel(Shopwerte.VORGABE.mitZeilen(10))), new SpeicherKasse(0L, UHR), UHR,
                Sprachprobe.spracheAusDemJar(), Logger.getAnonymousLogger(), () -> null,
                ware -> ware.inhalt().substring("inhalt-von-".length()));
        return weltname == null ? befehle : befehle.mitWeltnamen(weltname);
    }

    private Spielerprobe anna(String recht) {
        return new Spielerprobe("Anna", Spielerprobe.kennungAus(1), recht).inWelt(altfurt);
    }

    @Test
    @DisplayName("D50-w1 /markt und /markt suchen nennen den Anzeigenamen der Welt - nicht den"
            + " Schluessel mit Namensraum")
    void marktNenntDenAnzeigenamen() throws Exception {
        shops.schreibe(bundstand(104));
        Spielerprobe liste = anna(MarktBefehle.RECHT);
        new Befehlsprobe(List.of(markt(w -> "Altfurt-Anzeige").markt())).tippe("markt", liste);
        String text = String.join("\n", liste.chatBild());
        assertTrue(text.contains("Altfurt-Anzeige 104/-60/19"), text);
        assertFalse(text.contains("freimarken:"), text);

        Spielerprobe suche = anna(MarktBefehle.RECHT);
        new Befehlsprobe(List.of(markt(w -> "Altfurt-Anzeige").markt()))
                .tippe("markt suchen diamond", suche);
        String sucheText = String.join("\n", suche.chatBild());
        assertTrue(sucheText.contains("Altfurt-Anzeige 104/-60/19"), sucheText);
        assertFalse(sucheText.contains("freimarken:"), sucheText);
    }

    @Test
    @DisplayName("D50-w2 die Gegenprobe: ohne Hereingabe bleibt der Schluessel - die Zeile"
            + " nimmt WIRKLICH das, was hereinkommt")
    void ohneHereingabeDerSchluessel() throws Exception {
        shops.schreibe(bundstand(104));
        Spielerprobe liste = anna(MarktBefehle.RECHT);
        new Befehlsprobe(List.of(markt(null).markt())).tippe("markt", liste);
        assertTrue(String.join("\n", liste.chatBild()).contains(ALTFURT + " 104/-60/19"),
                liste.chatBild().toString());
    }

    @Test
    @DisplayName("D50-w3 /shop liste nennt den Anzeigenamen der Welt")
    void shopListeNenntDenAnzeigenamen() throws Exception {
        shops.schreibe(annasLaden(60));
        ShopBefehle befehle = new ShopBefehle(shops, Sprachprobe.spracheAusDemJar(),
                (wer, reichweite) -> null, name -> null, kennung -> "Anna",
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitHandel(
                        new Shopwerte(0, 0, 0, "Bund", 10))),
                (wer, radius) -> null, Logger.getLogger("Probe"))
                .mitWeltnamen(w -> "Altfurt-Anzeige");
        Spielerprobe anna = new Spielerprobe("Anna", BESITZER, ShopBefehle.RECHT)
                .inWelt(altfurt);
        new Befehlsprobe(List.of(befehle.shop())).tippe("shop liste", anna);
        String text = String.join("\n", anna.chatBild());
        assertTrue(text.contains("Altfurt-Anzeige 60/-60/19"), text);
        assertFalse(text.contains("freimarken:"), text);
    }

    @Test
    @DisplayName("D50-w4 die Haendler-Tipps (Markttext.tippZeilen) nennen ebenfalls den"
            + " Anzeigenamen")
    void tippsNennenDenAnzeigenamen() {
        String text = Sprachprobe.bild(Markttext.tippZeilen(Sprachprobe.spracheAusDemJar(),
                List.of(bundstand(104)), w -> "Altfurt-Anzeige"));
        assertTrue(text.contains("Altfurt-Anzeige 104/-60/19"), text);
        assertFalse(text.contains("freimarken:"), text);
    }

    @Test
    @DisplayName("D50-w5 die Anmeldung gibt die Anzeigenamen an BEIDE Befehle herein"
            + " (Regel ohne Anschluss)")
    void anmeldungGibtWeltnamenHerein() throws Exception {
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));
        assertEquals(2, Quellen.zaehle(plugin, ".mitWeltnamen(this::weltAnzeigeFuer)"),
                "/markt UND /shop brauchen die Anzeigenamen - sonst stehen im Spiel wieder"
                        + " Schluessel mit Namensraum in den Zeilen");
        int start = plugin.indexOf("private String weltAnzeigeFuer(String schluessel)");
        assertTrue(start > 0, "die Naht der Anzeigenamen fehlt");
        String koerper = plugin.substring(start, plugin.indexOf("\n    }\n", start));
        assertTrue(koerper.contains("Ankunftswache.weltanzeige("),
                "die Anzeige geht ueber DIE EINE Stelle [37d]: " + koerper);
    }
}
