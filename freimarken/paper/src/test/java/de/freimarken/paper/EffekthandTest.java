package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Effektlage;
import de.freimarken.kern.Kosmetikposten;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Naht zu Bukkit fuer Laufspur und Feuerwerk - was aus einem Merkmal wird, was Bukkit
 * ueber einen Spieler sagt, und was die Hand der Welt uebergibt.
 *
 * <p><b>Die Hand selbst laeuft hier durch</b>, nicht nur ihre Helfer: Ihr Weg endet in
 * {@code World.spawnParticle} und {@code World.spawn}, und die Welt ist eine Schnittstelle.
 * Eine Weltprobe schreibt mit, was dort ankommt - Anzahl, Streuung, Sichtweite, Traeger,
 * Farbe, und bei der Rakete jeder Handgriff in seiner Reihenfolge. Ob Paper es dann auch
 * so zeichnet, sagt erst der Probeserver.
 */
@DisplayName("Die Effekthand")
class EffekthandTest {

    private static final NamespacedKey MARKE =
            new NamespacedKey("freimarken", "kosmetik-feuerwerk");

    private final Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1801))
            .inWelt("freimarken:altfurt");

    /** Was bei der Welt ankam, in der Reihenfolge. */
    private final List<String> beiDerWelt = new ArrayList<>();

    /** Die Argumente des letzten spawnParticle. */
    private Object[] partikelruf;

    private final List<Player> naheSpieler = new ArrayList<>();
    private final Raketenprobe rakete = new Raketenprobe();

    /** Eine Welt, die beantwortet, was die Hand fragt - und sonst wirft. */
    @SuppressWarnings("unchecked")
    private World welt() {
        return (World) Proxy.newProxyInstance(EffekthandTest.class.getClassLoader(),
                new Class<?>[] {World.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getNearbyPlayers" -> {
                        beiDerWelt.add("nahe " + werte[1] + "/" + werte[2] + "/" + werte[3]);
                        yield new ArrayList<>(naheSpieler);
                    }
                    case "spawnParticle" -> {
                        beiDerWelt.add("partikel " + werte[0]);
                        partikelruf = werte;
                        yield null;
                    }
                    case "spawn" -> {
                        Location ort = (Location) werte[0];
                        beiDerWelt.add("erscheint " + ((Class<?>) werte[1]).getSimpleName()
                                + " bei " + ort.getX() + "/" + ort.getY() + "/" + ort.getZ());
                        ((Consumer<Object>) werte[2]).accept(rakete.rakete());
                        yield rakete.rakete();
                    }
                    case "toString" -> "Effektweltprobe";
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Die Effektweltprobe beantwortet World." + methode.getName()
                                    + " nicht");
                });
    }

    @Test
    @DisplayName("1 - die Lage aus Bukkit: Welt als Schluessel, und jede Frage einzeln")
    void lage() {
        assertEquals(new Effektlage("freimarken:altfurt", false, false, false),
                Effekthand.lage(anna.spieler()));

        Spielerprobe zuschauer = new Spielerprobe("Zoe", Spielerprobe.kennungAus(1802))
                .inWelt("freimarken:altfurt").imModus(GameMode.SPECTATOR);
        assertEquals(new Effektlage("freimarken:altfurt", true, false, false),
                Effekthand.lage(zuschauer.spieler()));
        Spielerprobe unsichtbar = new Spielerprobe("Uwe", Spielerprobe.kennungAus(1803))
                .inWelt("freimarken:altfurt").unsichtbar();
        assertEquals(new Effektlage("freimarken:altfurt", false, true, false),
                Effekthand.lage(unsichtbar.spieler()));
        Spielerprobe versteckt = new Spielerprobe("Vera", Spielerprobe.kennungAus(1804))
                .inWelt("freimarken:altfurt").mitMetadatum("vanished", true);
        assertEquals(new Effektlage("freimarken:altfurt", false, false, true),
                Effekthand.lage(versteckt.spieler()));
        // Ein Kreativspieler ist kein Zuschauer.
        Spielerprobe kreativ = new Spielerprobe("Kai", Spielerprobe.kennungAus(1805))
                .inWelt("freimarken:altfurt").imModus(GameMode.CREATIVE);
        assertFalse(Effekthand.lage(kreativ.spieler()).zuschauer());
    }

    @Test
    @DisplayName("2 - versteckt heisst: das Metadatum vanished mit dem Wert WAHR")
    void versteckt() {
        assertFalse(Effekthand.versteckt(anna.spieler()), "ohne Metadatum");
        assertFalse(Effekthand.versteckt(new Spielerprobe("A", Spielerprobe.kennungAus(1811))
                .mitMetadatum("vanished", false).spieler()), "das Metadatum mit falsch");
        assertFalse(Effekthand.versteckt(new Spielerprobe("B", Spielerprobe.kennungAus(1812))
                .mitMetadatum("afk", true).spieler()), "ein anderes Metadatum");
        assertTrue(Effekthand.versteckt(new Spielerprobe("C", Spielerprobe.kennungAus(1813))
                .mitMetadatum("vanished", false).mitMetadatum("vanished", true).spieler()),
                "zwei Plugins, eines versteckt ihn - dann ist er versteckt");
    }

    @Test
    @DisplayName("3 - aus dem Merkmal: Partikel, Staub nur bei dust, der Effekt Stueck fuer Stueck")
    void ausDemMerkmal() {
        var herzen = new Kosmetikposten.Laufspur("heart", Optional.empty());
        var glut = new Kosmetikposten.Laufspur("dust", Optional.of("#ff7a1a"));
        assertSame(Particle.HEART, Effekthand.partikel(herzen));
        assertSame(Particle.DUST, Effekthand.partikel(glut));
        assertEquals(Optional.empty(), Effekthand.staub(herzen));
        Particle.DustOptions staub = Effekthand.staub(glut).orElseThrow();
        assertEquals(0xff7a1a, staub.getColor().asRGB());
        assertEquals(1f, staub.getSize());

        // Zwei Feuerwerke, die sich in JEDER Angabe unterscheiden - ein vertauschtes
        // Funkeln und Schweifen faellt nur so auf.
        assertEquals("STAR farben=[#c6a15b] verblassen=[#ffffff] funkeln=true schweif=false",
                Raketenprobe.bild(Effekthand.effekt(new Kosmetikposten.Feuerwerk("star",
                        List.of("#c6a15b"), List.of("#ffffff"), true, false))));
        assertEquals("BALL_LARGE farben=[#102030, #405060] verblassen=[] funkeln=false"
                        + " schweif=true",
                Raketenprobe.bild(Effekthand.effekt(new Kosmetikposten.Feuerwerk(
                        "large_ball", List.of("#102030", "#405060"), List.of(), false,
                        true))));
        assertEquals(FireworkEffect.Type.BALL, Effekthand.effekt(new Kosmetikposten.Feuerwerk(
                "small_ball", List.of("#ffffff"), List.of(), false, false)).getType());
    }

    @Test
    @DisplayName("4 - die Spur: an diesem Ort, so viele, so weit, nur fuer wer ihn sieht")
    void spurUeberBukkit() {
        World welt = welt();
        naheSpieler.add(anna.spieler());
        Location ort = new Location(welt, 1.5, -60.0, 2.5);

        Effekthand.ueberBukkit(MARKE).spur(anna.spieler(), ort,
                new Kosmetikposten.Laufspur("dust", Optional.of("#ff7a1a")), 3, 24);

        assertEquals(List.of("nahe 24.0/24.0/24.0", "partikel DUST"), beiDerWelt,
                "erst die Empfaenger in der Sichtweite, dann der Partikel");
        assertEquals(List.of(anna.spieler()), partikelruf[1], "die Empfaenger");
        assertSame(anna.spieler(), partikelruf[2], "der Traeger - nur wer ihn sieht,"
                + " bekommt die Spur");
        assertEquals(List.of(1.5, -60.0, 2.5, 3), List.of(partikelruf[3], partikelruf[4],
                partikelruf[5], partikelruf[6]), "Ort und Anzahl");
        assertEquals(List.of(0.15, 0.0, 0.15, 0.0, 0.0, 0.0), List.of(partikelruf[7],
                partikelruf[8], partikelruf[9], partikelruf[10], partikelruf[11],
                partikelruf[12]), "die Streuung zur Seite, keine Geschwindigkeit");
        Particle.DustOptions staub = (Particle.DustOptions) partikelruf[13];
        assertEquals(0xff7a1a, staub.getColor().asRGB(), "die Farbe von dust");
        assertEquals(Boolean.FALSE, partikelruf[14], "nicht erzwungen - wer wenige"
                + " Partikel will, bekommt wenige; darum sieht niemand die Spur weiter als 32"
                + " Bloecke, und mehr erlaubt Kosmetikwerte.SPUR_SICHTWEITE_BIS nicht [R3]");

        // Ohne Farbe kein Staub - ein Partikel ohne Angaben bekommt keine.
        Effekthand.ueberBukkit(MARKE).spur(anna.spieler(), ort,
                new Kosmetikposten.Laufspur("heart", Optional.empty()), 1, 8);
        assertEquals(Particle.HEART, partikelruf[0]);
        assertEquals(null, partikelruf[13]);
        assertEquals("nahe 8.0/8.0/8.0", beiDerWelt.get(2));
    }

    @Test
    @DisplayName("5 - die Rakete: ueber dem Kopf, markiert, ungespeichert, sofort gezuendet")
    void feuerwerkUeberBukkit() {
        anna.anOrt(new Location(welt(), 10.5, -60.0, 20.5));

        Effekthand.ueberBukkit(MARKE).feuerwerk(anna.spieler(),
                new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b"), List.of("#ffffff"),
                        true, false));

        assertEquals(List.of("erscheint Firework bei 10.5/" + (-60.0 + 1.8) + "/20.5"),
                beiDerWelt, "eine Rakete ueber dem Kopf");
        assertEquals(List.of("meta holen",
                "effekt STAR farben=[#c6a15b] verblassen=[#ffffff] funkeln=true schweif=false",
                "kraft 0", "meta setzen", "marke freimarken:kosmetik-feuerwerk = 1",
                "gespeichert false", "gezuendet"), rakete.mitschrift(),
                "jeder Handgriff, und gezuendet wird ZULETZT - nach der Marke");

        // DIE NAHT ZUR WACHE: Die Marke, die die Hand schreibt, erkennt die Wache.
        assertTrue(Feuerwerkwache.istKosmetikfeuerwerk(rakete.rakete(), MARKE));
    }

    @Test
    @DisplayName("7 - das Konfetti [A34]: am Ende der Jagd nur fuer ihn, im Ziel fuer alle in"
            + " der Naehe - dieselben Funken")
    void konfettiNurFuerIhn() {
        List<Object[]> beimSpieler = new ArrayList<>();
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(1802))
                .mitAntworten(java.util.Map.of("spawnParticle", werte -> {
                    beimSpieler.add(werte);
                    return null;
                }));
        bert.anOrt(new Location(welt(), 4.5, -60.0, 8.5));

        Effekthand.konfetti(bert.spieler(), true);
        assertEquals(List.of(), beiDerWelt, "nur fuer ihn - die Welt bekommt nichts, sonst"
                + " saehen Umstehende die letzte Station");
        assertEquals(1, beimSpieler.size(), "genau ein Bild fuer den Spieler");
        Object[] ruf = beimSpieler.get(0);
        assertEquals(Particle.TOTEM_OF_UNDYING, ruf[0]);
        Location ort = (Location) ruf[1];
        assertEquals(List.of(4.5, -60.0 + 1.8, 8.5), List.of(ort.getX(), ort.getY(),
                ort.getZ()), "ueber dem Kopf");
        assertEquals(List.of(60, 0.6, 0.4, 0.6, 0.35), List.of(ruf[2], ruf[3], ruf[4], ruf[5],
                ruf[6]), "Anzahl, Streuung, Tempo");

        Effekthand.konfetti(bert.spieler(), false);
        assertEquals(1, beimSpieler.size(), "im Ziel nichts nur fuer ihn");
        assertEquals(List.of("partikel TOTEM_OF_UNDYING"), beiDerWelt, "im Ziel fuer alle");
        assertEquals(List.of(60, 0.6, 0.4, 0.6, 0.35), List.of(partikelruf[2], partikelruf[3],
                partikelruf[4], partikelruf[5], partikelruf[6]), "dieselben Funken");
    }

    @Test
    @DisplayName("6 - die Anzeige von /weg: die naechste Balkenfarbe zu jeder Torfarbe")
    void balkenfarbe() {
        // Die sieben Torfarben aus wegweiser.yml (Vorgabe Orientierung, 06.12.2026).
        assertEquals(BossBar.Color.YELLOW, Effekthand.balkenfarbe("#ffd84a"), "Kornmark");
        assertEquals(BossBar.Color.GREEN, Effekthand.balkenfarbe("#7fd34e"), "Hochwald");
        // Hellblau: im RGB-Wuerfel laege es naeher am Weiss - der Farbton entscheidet.
        assertEquals(BossBar.Color.BLUE, Effekthand.balkenfarbe("#7fd0ff"), "Wolkenwerder");
        assertEquals(BossBar.Color.BLUE, Effekthand.balkenfarbe("#6c8cff"), "Hafenwerder");
        assertEquals(BossBar.Color.RED, Effekthand.balkenfarbe("#ff5a4a"), "Tor Nord");
        // Orange gibt es nicht - der Balken in RED ist rotorange, naeher als das Gelb.
        assertEquals(BossBar.Color.RED, Effekthand.balkenfarbe("#ff9a2e"), "Tor West");
        assertEquals(BossBar.Color.PURPLE, Effekthand.balkenfarbe("#c77dff"), "Tor Ost");

        // Grau hat keinen Farbton: WEISS. Und die Reinfarben finden sich selbst.
        assertEquals(BossBar.Color.WHITE, Effekthand.balkenfarbe("#808080"));
        assertEquals(BossBar.Color.WHITE, Effekthand.balkenfarbe("#000000"));
        assertEquals(BossBar.Color.PINK, Effekthand.balkenfarbe("#ff55ff"));
        assertEquals(BossBar.Color.GREEN, Effekthand.balkenfarbe("#00ff00"));
    }
}
