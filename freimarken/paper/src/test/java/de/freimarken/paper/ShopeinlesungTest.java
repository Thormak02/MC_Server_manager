package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Marktwerte;
import de.freimarken.kern.SpeicherShops;
import de.freimarken.kern.Warenprobe;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.event.block.SignChangeEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /shop bund einlesen} - aus fertig beschrifteten Schildern werden Bundstaende.
 *
 * <p>Eine kleine Welt aus Schildern und Faessern. Ihre Schilder nehmen Text erst mit
 * {@code update} an, wie die echten - ein vergessenes {@code update} bliebe sonst gruen.
 * Die Stellen sind NEGATIV wie in Altfurt: Dort faellt eine falsche Chunkrechnung auf.
 */
@DisplayName("Shopwache: Bundschilder einlesen")
class ShopeinlesungTest {

    private static final String WELT = "freimarken:altfurt";
    private static final UUID CHEF = Spielerprobe.kennungAus(1);
    private static final UUID BERT = Spielerprobe.kennungAus(2);

    private final Map<String, Material> bloecke = new LinkedHashMap<>();
    private final Map<String, Schild> schilder = new LinkedHashMap<>();
    private final Set<String> ungeladen = new HashSet<>();

    /** Was im naechsten Takt dran ist - im Spiel ist der Text dann schon geschrieben. */
    private final List<Runnable> naechsterTakt = new ArrayList<>();

    private SpeicherShops ablage;
    private World welt;
    private Shopwache wache;
    private Spielerprobe chef;

    /** Ein Schild: was darauf steht, und ob es gewachst ist. */
    private static final class Schild {
        private final int x;
        private final int y;
        private final int z;
        private List<Component> zeilen;
        private boolean gewachst;

        private Schild(int x, int y, int z, String... zeilen) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.zeilen = Arrays.stream(zeilen).map(t -> (Component) Component.text(t))
                    .toList();
        }

        private List<String> text() {
            return zeilen.stream().map(PlainTextComponentSerializer.plainText()::serialize)
                    .toList();
        }
    }

    @BeforeAll
    static void serverSetzen() {
        Serverprobe.einmalSetzen();
        Serverprobe.gruppe("all_signs", Set.of(Material.OAK_SIGN));
    }

    @BeforeEach
    void bauen() {
        ablage = new SpeicherShops();
        welt = stellvertreter(World.class, (eigen, methode, werte) ->
                switch (methode.getName()) {
                    case "key", "getKey" -> NamespacedKey.fromString(WELT);
                    case "isChunkLoaded" -> !ungeladen.contains(werte[0] + "/" + werte[1]);
                    case "getChunkAt" -> chunk((Integer) werte[0], (Integer) werte[1]);
                    case "getBlockAt" -> {
                        // Ein ungeladener Chunk wuerde hier geladen - und erzeugt.
                        assertFalse(ungeladen.contains(((Integer) werte[0] >> 4) + "/"
                                + ((Integer) werte[2] >> 4)), "getBlockAt im ungeladenen Chunk");
                        yield block((Integer) werte[0], (Integer) werte[1],
                                (Integer) werte[2]);
                    }
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        wache = new Shopwache(new Shopbuch(ablage, new Leser(), (wer, w, x, y, z) -> true,
                // Der Lohnriegel ist hier aus: Diese Proben pruefen das Einlesen, nicht
                // den Preis (der Riegel hat ShopbuchTest 40b-9/40b-18).
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMarkt(
                        Marktwerte.VORGABE.mitLohnProzent(0))), null,
                (w, x, y, z) -> true, (w, x, z) -> false, Logger.getAnonymousLogger()),
                null, Sprachprobe.spracheAusDemJar(), naechsterTakt::add,
                Logger.getAnonymousLogger());
        chef = new Spielerprobe("Chef", CHEF, Shopwache.RECHT_BUNDSHOP).inWelt(welt)
                .anOrt(new Location(welt, -20.5, -60, -20.5));
    }

    @Test
    @DisplayName("Ein Bundschild am Fass wird ein Stand - beschriftet, gewachst, einmal")
    void bundschildWirdStand() {
        bloecke.put("-30/-61/-30", Material.BARREL);
        Schild schild = schild(-30, -60, -30, "bund", "16", "s 80", "stone");

        assertEquals(new Shopwache.Einlesung(1, List.of()),
                wache.liesBundschilderEin(chef.spieler(), 16));
        naechsterTakt.forEach(Runnable::run);

        Kistenshop shop = ablage.anDemSchild(WELT, -30, -60, -30);
        assertTrue(shop.demBund(), "ein Stand des Bundes und nicht des Betreibers");
        assertEquals(80L, shop.verkaufpreis());
        assertEquals(-61, shop.kisteY(), "die Kistensuche ist die vom Schreiben");
        assertEquals(List.of("Bund", "16", "S 80", "STONE"), schild.text());
        assertTrue(schild.gewachst, "sonst schreibt der naechste den Preis um");

        assertEquals(new Shopwache.Einlesung(0, List.of()),
                wache.liesBundschilderEin(chef.spieler(), 16),
                "ein zweiter Lauf legt nichts an und klagt ueber nichts");
    }

    @Test
    @DisplayName("Andere Schilder, der Umkreis und ungeladene Chunks bleiben unberuehrt")
    void uebrigesBleibt() {
        for (int[] wo : new int[][] {{-30, -30}, {-31, -30}, {-40, -20}, {-2, -20}}) {
            bloecke.put(wo[0] + "/-61/" + wo[1], Material.BARREL);
        }
        schild(-30, -60, -30, "", "16", "B 100", "STONE");
        schild(-31, -60, -30, "Bund", "Rathaus", "Zimmer 4", "");
        // Einer zu weit: Der Betreiber steht bei -21, der Umkreis endet bei -37.
        schild(-40, -60, -20, "Bund", "16", "S 80", "STONE");
        // Im Umkreis, aber der Chunk schlaeft.
        schild(-10, -60, -20, "Bund", "16", "S 80", "STONE");
        ungeladen.add("-1/-2");

        assertEquals(new Shopwache.Einlesung(0, List.of()),
                wache.liesBundschilderEin(chef.spieler(), 16));
        assertEquals(List.of(), List.copyOf(ablage.alle()));
    }

    @Test
    @DisplayName("Ein Bundschild ohne Kiste steht mit Stelle und Grund in der Antwort")
    void absageNenntDieStelle() {
        Schild schild = schild(-30, -60, -30, "Bund", "16", "S 80", "STONE");

        Shopwache.Einlesung einlesung = wache.liesBundschilderEin(chef.spieler(), 16);

        assertEquals(0, einlesung.neu());
        assertEquals(1, einlesung.absagen().size());
        Shopwache.Absage absage = einlesung.absagen().get(0);
        assertEquals(List.of(-30, -60, -30),
                List.of(absage.x(), absage.y(), absage.z()));
        assertEquals(Shopbuch.Bescheid.KEINE_KISTE, absage.anlage().bescheid());
        assertFalse(schild.gewachst, "es bleibt berichtigbar");
    }

    @Test
    @DisplayName("Ein Spieler kann kein Bundschild fuer das naechste Einlesen hinterlegen")
    void keinUntergeschobenesBundschild() {
        // DER WEG ZU UNBEGRENZTEM GELD: Er schreibt "Bund" und seinen Preis, liest die
        // Absage und wartet, bis der Betreiber das Viertel einliest.
        bloecke.put("-30/-61/-30", Material.BARREL);
        Schild schild = schild(-30, -60, -30, "", "", "", "");
        Spielerprobe bert = new Spielerprobe("Bert", BERT).inWelt(welt);

        SignChangeEvent ereignis = new SignChangeEvent(block(-30, -60, -30),
                bert.spieler(), new ArrayList<>(List.of(Component.text("Bund"),
                        Component.text("1"), Component.text("S 1000000"),
                        Component.text("STONE"))), Side.FRONT);
        wache.beimSchildSchreiben(ereignis);
        schild.zeilen = List.copyOf(ereignis.lines());

        assertEquals(List.of("", "1", "S 1000000", "STONE"), schild.text(),
                "nur das Bundwort faellt - der Rest bleibt fuer seinen eigenen Shop");
        assertEquals(new Shopwache.Einlesung(0, List.of()),
                wache.liesBundschilderEin(chef.spieler(), 16));
        assertNull(ablage.anDemSchild(WELT, -30, -60, -30));
    }

    // --- Ohne Spieler: der Startlauf nach einem Altfurt-Einspielen [R59] ------------

    @Test
    @DisplayName("R59: Der Kern ohne Spieler legt Bundstaende an und uebergeht vorhandene")
    void ohneSpielerLegtAnUndUebergeht() {
        bloecke.put("-30/-61/-30", Material.BARREL);
        bloecke.put("-28/-61/-30", Material.BARREL);
        Schild eins = schild(-30, -60, -30, "Bund", "16", "S 80", "stone");
        schild(-28, -60, -30, "bund", "8", "B 100", "STONE");

        assertEquals(new Shopwache.Einlesung(2, List.of()),
                wache.liesBundschilderEin(welt, -20, -60, -20, 16));
        naechsterTakt.forEach(Runnable::run);

        Kistenshop shop = ablage.anDemSchild(WELT, -30, -60, -30);
        assertTrue(shop.demBund(), "ein Stand des Bundes - kein Besitzer, auch nicht die"
                + " leere Kennung des Startlaufs");
        assertEquals(List.of("Bund", "16", "S 80", "STONE"), eins.text(),
                "die erste Zeile ist das Bundwort und kein Spielername");
        assertTrue(eins.gewachst);
        assertEquals(new Shopwache.Einlesung(0, List.of()),
                wache.liesBundschilderEin(welt, -20, -60, -20, 16),
                "der zweite Lauf ist der Normalfall: nichts neu, nichts abgesagt");
        assertEquals(2, ablage.alle().size());
    }

    @Test
    @DisplayName("R59: Ohne Spieler haengt sich kein Bundschild an die Kiste eines Spielershops")
    void ohneSpielerKeinBundschildAnFremderKiste() {
        // Mit dem Teamrecht waere das erlaubt (offenFuer gibt dem Team jede Kiste) - der
        // Startlauf hat es absichtlich nicht. Ein Mensch soll das entscheiden.
        bloecke.put("-30/-61/-30", Material.BARREL);
        ablage.schreibe(new Kistenshop(WELT, -31, -61, -30, -30, -61, -30, BERT, 16, 100L,
                0L, new Warenprobe("STONE", "inhalt-von-stein"), Set.of()));
        Schild schild = schild(-30, -60, -30, "Bund", "16", "S 80", "stone");

        Shopwache.Einlesung einlesung = wache.liesBundschilderEin(welt, -20, -60, -20, 16);

        assertEquals(0, einlesung.neu());
        assertEquals(1, einlesung.absagen().size());
        assertEquals(Shopbuch.Bescheid.FREMDER_SHOP,
                einlesung.absagen().get(0).anlage().bescheid());
        assertNull(ablage.anDemSchild(WELT, -30, -60, -30));
        assertFalse(schild.gewachst);
    }

    @Test
    @DisplayName("[26.12.2026] Ein zu teurer Ankauf wird im Startlauf gesenkt, der Verkauf bleibt")
    void startlaufSenktAufDenArbeitslohn() {
        Shopwache streng = strengeWache();
        bloecke.put("-30/-61/-30", Material.BARREL);
        bloecke.put("-28/-61/-30", Material.BARREL);
        Schild zuTeuer = schild(-30, -60, -30, "Bund", "64", "B 150 : S 120", "stone");
        Schild passt = schild(-28, -60, -30, "Bund", "64", "S 25", "stone");

        // 64 Stein zu 40 Pfennigen: hoechstens 25 Mark.
        assertEquals(new Shopwache.Einlesung(2, List.of(), List.of(
                        new Shopwache.Preisstellung("stone", 120L, 25L))),
                streng.liesBundschilderEin(welt, -20, -60, -20, 16));

        assertEquals(List.of("Bund", "64", "B 150 : S 25", "STONE"), zuTeuer.text());
        assertEquals(List.of("Bund", "64", "S 25", "STONE"), passt.text());
        Kistenshop shop = ablage.anDemSchild(WELT, -30, -60, -30);
        assertEquals(List.of(150L, 25L), List.of(shop.kaufpreis(), shop.verkaufpreis()));
        assertEquals(0, streng.raeumeAlteBundshops(welt, -20, -60, -20, 16),
                "das gesenkte Schild passt zu seinem Shop");
    }

    @Test
    @DisplayName("[26.12.2026] Der Befehl senkt nicht - dort liest ein Mensch die Absage")
    void befehlSenktNicht() {
        bloecke.put("-30/-61/-30", Material.BARREL);
        Schild zuTeuer = schild(-30, -60, -30, "Bund", "64", "S 120", "stone");

        Shopwache.Einlesung einlesung = strengeWache().liesBundschilderEin(chef.spieler(), 16);

        assertEquals(Shopbuch.Bescheid.MEHR_ALS_DIE_ARBEIT,
                einlesung.absagen().get(0).anlage().bescheid());
        assertEquals(List.of("Bund", "64", "S 120", "stone"), zuTeuer.text());
        assertEquals(List.of(), List.copyOf(ablage.alle()));
    }

    @Test
    @DisplayName("[26.12.2026] Haelt den Startlauf etwas anderes auf, bleibt das Schild, wie es war")
    void ohneKisteKeineSenkung() {
        Schild ohneKiste = schild(-30, -60, -30, "Bund", "64", "S 120", "stone");

        Shopwache.Einlesung einlesung = strengeWache()
                .liesBundschilderEin(welt, -20, -60, -20, 16);

        assertEquals(List.of(), einlesung.gestellt());
        assertEquals(Shopbuch.Bescheid.KEINE_KISTE,
                einlesung.absagen().get(0).anlage().bescheid());
        assertEquals(List.of("Bund", "64", "S 120", "stone"), ohneKiste.text());
    }

    @Test
    @DisplayName("[26.12.2026] Neulesen auf dem laufenden Server: Bestehendes bleibt, Abgewiesenes kommt dazu")
    void neulesenNebenBestehenden() {
        Shopwache streng = strengeWache();
        bloecke.put("-30/-61/-30", Material.BARREL);
        bloecke.put("-28/-61/-30", Material.BARREL);
        // Ein stehender Shop, dessen gekuerzter Name (CONCRETE) sich nicht zuruecklesen
        // laesst, neben einem Schild, das der Riegel bis heute abwies.
        Kistenshop alt = bund(-30, -60, -30, new Warenprobe("CONCRETE", "hellblauer-beton"));
        ablage.schreibe(alt);
        schild(-30, -60, -30, de.freimarken.kern.Shopschild.schreibe(null, "Bund", alt));
        schild(-28, -60, -30, "Bund", "64", "S 20", "stone");

        assertEquals(0, streng.raeumeAlteBundshops(welt, -20, -60, -20, 16));
        assertEquals(new Shopwache.Einlesung(1, List.of()),
                streng.liesBundschilderEin(welt, -20, -60, -20, 16));

        assertEquals(alt, ablage.anDemSchild(WELT, -30, -60, -30));
        assertEquals(20L, ablage.anDemSchild(WELT, -28, -60, -30).verkaufpreis());
    }

    @Test
    @DisplayName("[26.12.2026] Ein Bundschild auf einer Mietflaeche uebergeht der Startlauf")
    void mietflaecheBleibtUnberuehrt() {
        Shopwache streng = strengeWache();
        streng.setzeMietflaeche((welt, x, y, z) -> WELT.equals(welt) && x == -30);
        bloecke.put("-30/-61/-30", Material.BARREL);
        bloecke.put("-28/-61/-30", Material.BARREL);
        Schild untergeschoben = schild(-30, -60, -30, "Bund", "64", "S 1000000", "stone");
        schild(-28, -60, -30, "Bund", "64", "S 20", "stone");

        assertEquals(new Shopwache.Einlesung(1, List.of()),
                streng.liesBundschilderEin(welt, -20, -60, -20, 16));
        assertNull(ablage.anDemSchild(WELT, -30, -60, -30));
        assertEquals(List.of("Bund", "64", "S 1000000", "stone"), untergeschoben.text());
    }

    // --- Die Preisliste [26.12.2026] ---------------------------------------------

    @Test
    @DisplayName("Preisliste: laufender Stand und neues Schild werden gestellt, hinauf wie hinunter")
    void preislisteStelltSchilder() {
        Shopwache wache = wacheMitListe(100L);
        bloecke.put("-30/-61/-30", Material.BARREL);
        bloecke.put("-28/-61/-30", Material.BARREL);
        bloecke.put("-26/-61/-30", Material.BARREL);
        // Ein laufender Stand zu 80 fuer 16, dessen gekuerzter Name nicht zuruecklesbar ist.
        Kistenshop alt = bund(-30, -60, -30, new Warenprobe("CONCRETE", "hellblauer-beton"));
        ablage.schreibe(alt);
        Schild laufend = schild(-30, -60, -30,
                de.freimarken.kern.Shopschild.schreibe(null, "Bund", alt));
        Schild zuBillig = schild(-28, -60, -30, "Bund", "64", "B 150 : S 13", "stone");
        Schild zuTeuer = schild(-26, -60, -30, "Bund", "16", "S 500", "stone");

        assertEquals(0, wache.raeumeAlteBundshops(welt, -20, -60, -20, 16));
        assertEquals(new Shopwache.Einlesung(2, List.of(), List.of(
                        new Shopwache.Preisstellung("CONCRETE", alt.verkaufpreis(), 16L),
                        new Shopwache.Preisstellung("stone", 13L, 64L),
                        new Shopwache.Preisstellung("stone", 500L, 16L))),
                wache.leseStartlauf(welt, -20, -60, -20, 16));

        assertEquals("S 16", laufend.text().get(2));
        assertEquals("CONCRETE", laufend.text().get(3));
        assertEquals("B 150 : S 64", zuBillig.text().get(2));
        assertEquals("S 16", zuTeuer.text().get(2));
        Kistenshop neu = ablage.anDemSchild(WELT, -30, -60, -30);
        assertEquals(16L, neu.verkaufpreis());
        assertEquals(alt.ware(), neu.ware(), "die genaue Ware bleibt");
        // Der naechste Lauf findet nichts mehr zu tun.
        assertEquals(0, wache.raeumeAlteBundshops(welt, -20, -60, -20, 16));
        assertEquals(new Shopwache.Einlesung(0, List.of()),
                wache.leseStartlauf(welt, -20, -60, -20, 16));
    }

    @Test
    @DisplayName("Preisliste: nie mehr Ankauf als Verkauf am selben Schild, Spielershops bleiben")
    void preislisteOhneKreislauf() {
        Shopwache wache = wacheMitListe(1_000L);
        bloecke.put("-30/-61/-30", Material.BARREL);
        Schild schild = schild(-30, -60, -30, "Bund", "64", "B 150 : S 13", "stone");
        Kistenshop spieler = new Kistenshop(WELT, -26, -60, -30, -26, -61, -30, BERT, 16, 0L,
                5L, new Warenprobe("STONE", "inhalt-von-stein"), Set.of());
        ablage.schreibe(spieler);
        schild(-26, -60, -30, de.freimarken.kern.Shopschild.schreibe("Bert", "Bund", spieler));

        wache.leseStartlauf(welt, -20, -60, -20, 16);

        assertEquals("B 150 : S 150", schild.text().get(2), "640 waere ein Kreislauf");
        assertEquals(spieler, ablage.anDemSchild(WELT, -26, -60, -30));
    }

    @Test
    @DisplayName("Preisliste: der Befehl stellt keinen Preis - er lehnt nur ab, was darueber liegt")
    void befehlStelltKeinenPreis() {
        Shopwache wache = wacheMitListe(100L);
        bloecke.put("-30/-61/-30", Material.BARREL);
        bloecke.put("-28/-61/-30", Material.BARREL);
        Schild darunter = schild(-30, -60, -30, "Bund", "16", "S 5", "stone");
        schild(-28, -60, -30, "Bund", "16", "S 17", "stone");

        Shopwache.Einlesung einlesung = wache.liesBundschilderEin(chef.spieler(), 16);

        assertEquals(1, einlesung.neu());
        assertEquals("S 5", darunter.text().get(2));
        assertEquals(16L, einlesung.absagen().get(0).anlage().gebuehr());
    }

    /** Eine Wache, deren Preisliste nur Stein kennt; Stein bringt keinen Lohn. */
    private Shopwache wacheMitListe(long pfennigeJeStueck) {
        return wacheMit(new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMarkt(
                Marktwerte.VORGABE.mitGrundpreisen(
                        java.util.Map.of("stone", pfennigeJeStueck)))));
    }

    /** Dieselbe Wache mit laufendem Lohnriegel, ohne Preisliste: Stein bringt 40 Pfennige. */
    private Shopwache strengeWache() {
        Wirtschaftswerte werte = Wirtschaftswerte.VORGABE.mitMarkt(
                Marktwerte.VORGABE.mitGrundpreisen(java.util.Map.of()));
        return wacheMit(new Wirtschaftsstand(werte.mitVerdienst(
                werte.verdienst().mitLoehnen(de.freimarken.kern.Lohntafel.ausLoehnen(List.of(
                        new de.freimarken.kern.Lohntafel.Lohn("bergmann",
                                de.freimarken.kern.Taetigkeit.ABBAUEN, "stone", 40L)))))));
    }

    private Shopwache wacheMit(Wirtschaftsstand wirtschaft) {
        return new Shopwache(new Shopbuch(ablage, new Leser() {
            @Override
            public String gegenstandsname(Warenprobe ware) {
                return "stone";
            }
        }, (wer, w, x, y, z) -> true, wirtschaft, null,
                (w, x, y, z) -> true, (w, x, z) -> false, Logger.getAnonymousLogger()),
                null, Sprachprobe.spracheAusDemJar(), naechsterTakt::add,
                Logger.getAnonymousLogger());
    }

    // --- Veraltete Bundshops vor dem Startlauf [R59] --------------------------------

    @Test
    @DisplayName("R59: Ein neu geliefertes Schild an alter Stelle bekommt seinen neuen Preis")
    void geaendertesSchildBekommtNeuenPreis() {
        bloecke.put("-30/-61/-30", Material.BARREL);
        ablage.schreibe(bund(-30, -60, -30, new Warenprobe("STONE", "inhalt-von-stein")));
        Schild schild = schild(-30, -60, -30, "Bund", "16", "S 90", "stone");

        assertEquals(1, wache.raeumeAlteBundshops(welt, -20, -60, -20, 16));
        assertEquals(new Shopwache.Einlesung(1, List.of()),
                wache.liesBundschilderEin(welt, -20, -60, -20, 16));

        assertEquals(List.of("Bund", "16", "S 90", "STONE"), schild.text());
        assertEquals("S 90", de.freimarken.kern.Shopschild.schreibe(null, "Bund",
                ablage.anDemSchild(WELT, -30, -60, -30))[2], "der Preis der neuen Lieferung");
    }

    @Test
    @DisplayName("R59: Ein Bundshop ohne Schild in der neuen Welt wird abgebaut")
    void bundshopOhneSchildWirdAbgebaut() {
        ablage.schreibe(bund(-26, -60, -30, new Warenprobe("STONE", "inhalt-von-stein")));

        assertEquals(1, wache.raeumeAlteBundshops(welt, -20, -60, -20, 16));
        assertNull(ablage.anDemSchild(WELT, -26, -60, -30));
    }

    @Test
    @DisplayName("R59: Ein roh getipptes Schild mit gleichem Inhalt behaelt seinen Shop")
    void rohesSchildGleichenInhalts() {
        // Die Lieferung traegt "stone", der fertige Shop schriebe "STONE" -
        // derselbe Inhalt, also kein Abbau.
        Kistenshop alt = bund(-30, -60, -30, new Warenprobe("STONE", "inhalt-von-stein"));
        ablage.schreibe(alt);
        String[] fertig = de.freimarken.kern.Shopschild.schreibe(null, "Bund", alt);
        schild(-30, -60, -30, "Bund", fertig[1], fertig[2], "stone");

        assertEquals(0, wache.raeumeAlteBundshops(welt, -20, -60, -20, 16));
        assertEquals(alt, ablage.anDemSchild(WELT, -30, -60, -30));
    }

    @Test
    @DisplayName("R59: Ein Bundshop im ungeladenen Chunk gilt als ohne Schild - nichts erzeugt")
    void ungeladenerChunk() {
        ablage.schreibe(bund(-30, -60, -30, new Warenprobe("STONE", "inhalt-von-stein")));
        ungeladen.add((-30 >> 4) + "/" + (-30 >> 4));

        assertEquals(1, wache.raeumeAlteBundshops(welt, -20, -60, -20, 16));
        assertNull(ablage.anDemSchild(WELT, -30, -60, -30));
    }

    @Test
    @DisplayName("R59: Unveraenderte Bundshops, Spielershops und Shops ausserhalb bleiben")
    void unveraendertesBleibt() {
        // Eine Warenprobe, die aus dem Schildtext nie entstuende: Wuerde der Shop neu
        // gelesen, waere sie weg - genau das darf nach einer Ruecklieferung nicht sein.
        Kistenshop gleich = bund(-30, -60, -30, new Warenprobe("STONE", "aus-der-kiste"));
        ablage.schreibe(gleich);
        String[] fertig = de.freimarken.kern.Shopschild.schreibe(null, "Bund", gleich);
        schild(-30, -60, -30, fertig);
        // Ein geaendertes Bundwort ist kein neues Schild: Die erste Zeile zaehlt nicht.
        Kistenshop altesWort = bund(-28, -60, -30, new Warenprobe("STONE", "aus-der-kiste"));
        ablage.schreibe(altesWort);
        String[] alt = de.freimarken.kern.Shopschild.schreibe(null, "Staat", altesWort);
        schild(-28, -60, -30, alt);
        ablage.schreibe(new Kistenshop(WELT, -26, -60, -30, -26, -61, -30, BERT, 16, 100L,
                0L, new Warenprobe("STONE", "inhalt-von-stein"), Set.of()));
        ablage.schreibe(bund(100, -60, 100, new Warenprobe("STONE", "inhalt-von-stein")));

        assertEquals(0, wache.raeumeAlteBundshops(welt, -20, -60, -20, 16));

        assertEquals(gleich, ablage.anDemSchild(WELT, -30, -60, -30));
        assertEquals(altesWort, ablage.anDemSchild(WELT, -28, -60, -30));
        assertEquals(4, ablage.alle().size(), "der Spielershop ohne Schild und der Bundshop"
                + " ausserhalb des Kastens bleiben");
    }

    // --- Werkzeug -------------------------------------------------------------

    /** Ein Bundshop (ohne Besitzer) mit der Kiste unter dem Schild. */
    private static Kistenshop bund(int x, int y, int z, Warenprobe ware) {
        return new Kistenshop(WELT, x, y, z, x, y - 1, z, null, 16, 0L, 80L, ware, Set.of());
    }

    private Schild schild(int x, int y, int z, String... zeilen) {
        Schild neu = new Schild(x, y, z, zeilen);
        schilder.put(x + "/" + y + "/" + z, neu);
        bloecke.put(x + "/" + y + "/" + z, Material.OAK_SIGN);
        return neu;
    }

    private Chunk chunk(int chunkX, int chunkZ) {
        return stellvertreter(Chunk.class, (eigen, methode, werte) -> {
            if (!methode.getName().equals("getTileEntities") || werte.length != 2) {
                throw new UnsupportedOperationException(methode.getName());
            }
            @SuppressWarnings("unchecked")
            Predicate<Block> frage = (Predicate<Block>) werte[0];
            List<BlockState> staende = new ArrayList<>();
            for (Schild schild : schilder.values()) {
                if (schild.x >> 4 == chunkX && schild.z >> 4 == chunkZ
                        && frage.test(block(schild.x, schild.y, schild.z))) {
                    staende.add(tafel(schild));
                }
            }
            return staende;
        });
    }

    private Block block(int x, int y, int z) {
        String stelle = x + "/" + y + "/" + z;
        return stellvertreter(Block.class, (eigen, methode, werte) ->
                switch (methode.getName()) {
                    case "getWorld" -> welt;
                    case "getX" -> x;
                    case "getY" -> y;
                    case "getZ" -> z;
                    case "getType" -> bloecke.getOrDefault(stelle, Material.AIR);
                    case "getBlockData" -> stellvertreter(BlockData.class, (e, m, w) -> {
                        throw new UnsupportedOperationException(m.getName());
                    });
                    case "getRelative" -> {
                        BlockFace seite = (BlockFace) werte[0];
                        yield block(x + seite.getModX(), y + seite.getModY(),
                                z + seite.getModZ());
                    }
                    case "getState" -> schilder.containsKey(stelle)
                            ? tafel(schilder.get(stelle))
                            : stellvertreter(Container.class, (e, m, w) -> {
                                throw new UnsupportedOperationException(m.getName());
                            });
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    /** Ein frischer Blockstand: Text und Wachs kommen erst mit {@code update} an. */
    private Sign tafel(Schild schild) {
        List<Component> entwurf = new ArrayList<>(schild.zeilen);
        boolean[] wachs = {schild.gewachst};
        SignSide seite = stellvertreter(SignSide.class, (eigen, methode, werte) ->
                switch (methode.getName()) {
                    case "lines" -> List.copyOf(entwurf);
                    case "line" -> {
                        entwurf.set((Integer) werte[0], (Component) werte[1]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        return stellvertreter(Sign.class, (eigen, methode, werte) -> {
            switch (methode.getName()) {
                case "getBlock" -> {
                    return block(schild.x, schild.y, schild.z);
                }
                case "getSide" -> {
                    assertEquals(Side.FRONT, werte[0]);
                    return seite;
                }
                case "setWaxed" -> {
                    wachs[0] = (Boolean) werte[0];
                    return null;
                }
                case "update" -> {
                    schild.zeilen = List.copyOf(entwurf);
                    schild.gewachst = wachs[0];
                    return true;
                }
                default -> throw new UnsupportedOperationException(methode.getName());
            }
        });
    }

    private static <T> T stellvertreter(Class<T> art, InvocationHandler hand) {
        return art.cast(Proxy.newProxyInstance(ShopeinlesungTest.class.getClassLoader(),
                new Class<?>[] {art}, hand));
    }

    /** Faesser taugen, und STONE ist eine Ware. */
    private class Leser implements Shopbuch.Warenleser {

        @Override
        public Warenprobe ausNamen(String getippt) {
            return getippt.equalsIgnoreCase("stone")
                    ? new Warenprobe("STONE", "inhalt-von-stein") : null;
        }

        @Override
        public Warenprobe ausKiste(String welt, int x, int y, int z) {
            return null;
        }

        @Override
        public boolean taugtAlsShopkiste(String welt, int x, int y, int z) {
            return bloecke.get(x + "/" + y + "/" + z) == Material.BARREL;
        }

        @Override
        public String gegenstandsname(Warenprobe ware) {
            return null;
        }
    }
}
