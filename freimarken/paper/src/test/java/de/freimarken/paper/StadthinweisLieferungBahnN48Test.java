package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Blockecke;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.SpeicherStadthinweise;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtfeldplan;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Sendeweg des Stadthinweises [13.12.2026, N48, Nutzerentscheid]: Verlor die Freistadt ihr
 * letztes vergebenes Grundstueck, liest der Besitzer es sofort, wenn er online ist, sonst beim
 * naechsten Beitritt - EINMAL, mit dem Stand von heute, und mit dem Weg zurueck.
 */
@DisplayName("48n Stadthinweis: Lieferung sofort oder beim Beitritt")
class StadthinweisLieferungBahnN48Test {

    private static final String WELT = "freimarken:freistaedte";
    private static final int FELD_X = 2;
    private static final int FELD_Z = 1;

    private final Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(4801));
    private final UUID bert = Spielerprobe.kennungAus(4802);
    private final Map<UUID, Player> online = new HashMap<>();

    private SpeicherLager lager;
    private SpeicherGrundstuecke grundstuecke;
    private Freistadtbuch freistaedte;
    private Grundstuecksbuch buch;
    private SpeicherStadthinweise hinweise;
    private FreistadtBefehle befehle;
    private Parzelle annastadt;

    @BeforeEach
    void aufbauen() {
        Serverprobe.niemandMehrDa();
        lager = new SpeicherLager();
        grundstuecke = new SpeicherGrundstuecke();
        SpeicherKasse kasse = new SpeicherKasse(10_000_000L);
        Stadtkasse stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
        Speicherzug zug = new Speicherzug();
        freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(), lager, kasse, stadtkasse,
                Warpverzeichnis.ausWelten(List.of("freistaedte")), stand,
                new SpeicherKosmetik(), zug);
        freistaedte.gibGrundstuecke(grundstuecke);
        buch = new Grundstuecksbuch(Feldgrenze.freistaedte(), lager, grundstuecke, kasse,
                stadtkasse, stand, zug);
        // Die Verdrahtung des Plugins: die Wache ins Grundstuecksbuch, die Sofortlieferung
        // ueber denselben Sendeweg wie beim Beitritt.
        buch.gibAuflagenwache(freistaedte.auflagenwache());
        befehle = new FreistadtBefehle(freistaedte, kasse, Sprachprobe.spracheAusDemJar(),
                WELT, () -> 99, () -> stand.werte().rangWerbung(), buch, new Absteckbuch(),
                () -> java.time.ZoneId.of("Europe/Berlin"),
                Logger.getLogger("StadthinweisLieferungBahnN48Test"));
        hinweise = new SpeicherStadthinweise();
        freistaedte.gibStadthinweise(hinweise, () -> Instant.parse("2026-12-13T12:00:00Z"),
                wer -> {
                    Player da = online.get(wer);
                    if (da != null) {
                        befehle.liefereStadthinweise(da);
                    }
                }, zeile -> { }, zeile -> { });
        annastadt = lager.freistadtAnlegen(WELT, FELD_X, FELD_Z, anna.kennung(), 400_000L,
                "annastadt");
        lager.regelnSetzen(annastadt.id(), "Kein PvP.");
        // Anna verkauft ein Grundstueck an Bert - die Auflage ist erfuellt.
        Blockecke e = ecke();
        buch.schneideZu(WELT, anna.kennung(), e, e);
        buch.biete(WELT, anna.kennung(), e.x(), e.z(), 1_000L);
        assertEquals(Grundstuecksbuch.Bescheid.GEKAUFT,
                buch.kaufe(WELT, bert, e.x(), e.z()).bescheid());
    }

    private Blockecke ecke() {
        Stadtfeldplan plan = buch.plan();
        return new Blockecke(plan.zellenAnfang(plan.ersteZelle(FELD_X)) + 3,
                plan.zellenAnfang(plan.ersteZelle(FELD_Z)) + 3);
    }

    /** Bert loest sein Grundstueck auf - der letzte Stadtbuerger geht. */
    private void bertGeht() {
        Blockecke e = ecke();
        assertEquals(Grundstuecksbuch.Bescheid.ERTEILT,
                buch.loeseAuf(WELT, bert, e.x(), e.z()).bescheid());
    }

    private String gelesen() {
        return String.join("\n", anna.chatBild());
    }

    @Test
    @DisplayName("48n-L1 Offline: nichts gesendet, der Hinweis wartet; beim Beitritt EINE"
            + " Meldung mit Mangel, Folge und dem Weg zurueck; danach nie wieder")
    void beimBeitritt() {
        bertGeht();
        assertEquals("", gelesen(), "abwesend liest niemand");
        assertEquals(1, hinweise.ungelesen(anna.kennung()).size());

        assertEquals(1, befehle.liefereStadthinweise(anna.spieler()));

        String bild = gelesen();
        assertTrue(bild.contains("annastadt erfuellt die Auflage nicht mehr"), bild);
        assertTrue(bild.contains("Es fehlt: ein vergebenes Grundstueck."), bild);
        assertTrue(bild.contains("/freistadt grundstueck anbieten"), bild);
        assertEquals(List.of(), hinweise.ungelesen(anna.kennung()), "gelesen vermerkt");
        assertEquals(0, befehle.liefereStadthinweise(anna.spieler()), "nur einmal");
    }

    @Test
    @DisplayName("48n-L2 Online: sofort gelesen und vermerkt - der Beitritt danach bringt"
            + " nichts doppelt")
    void sofort() {
        online.put(anna.kennung(), anna.spieler());
        bertGeht();

        assertTrue(gelesen().contains("annastadt erfuellt die Auflage nicht mehr"), gelesen());
        assertEquals(List.of(), hinweise.ungelesen(anna.kennung()));
        assertEquals(0, befehle.liefereStadthinweise(anna.spieler()));
    }

    @Test
    @DisplayName("48n-L3 Bis zum Beitritt wieder erfuellt: kein Satz, der Hinweis ist erledigt")
    void wiederErfuellt() {
        bertGeht();
        Blockecke e = ecke();
        buch.schneideZu(WELT, anna.kennung(), e, e);
        buch.biete(WELT, anna.kennung(), e.x(), e.z(), 1_000L);
        buch.kaufe(WELT, bert, e.x(), e.z());
        assertTrue(freistaedte.auflage(lager.finde(WELT, FELD_X, FELD_Z).orElseThrow())
                .erfuellt());

        assertEquals(0, befehle.liefereStadthinweise(anna.spieler()));
        assertEquals("", gelesen());
        assertEquals(List.of(), hinweise.ungelesen(anna.kennung()));
    }

    @Test
    @DisplayName("48n-L4 Mehrere Hinweise zu derselben Stadt: eine Meldung, alle erledigt")
    void eineMeldungJeStadt() {
        bertGeht();
        hinweise.lege(anna.kennung(), annastadt.id(), "annastadt",
                de.freimarken.kern.Stadthinweis.Art.AUFLAGE, Instant.now());

        assertEquals(1, befehle.liefereStadthinweise(anna.spieler()));
        assertEquals(List.of(), hinweise.ungelesen(anna.kennung()));
    }

    @Test
    @DisplayName("48n-L5 Quelltext: Sofortlieferung und Beitritt laufen durch denselben"
            + " Sendeweg, die Ablage kommt aus Maria oder Speicher")
    void verdrahtung() {
        java.nio.file.Path ordner = Quellen.ordner();
        assertTrue(ordner != null, "Quellordner nicht gefunden");
        String plugin = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("FreimarkenPlugin.java")));
        assertEquals(2, zaehle(plugin, "befehle.liefereStadthinweise("),
                "sofort UND beim Beitritt");
        assertEquals(1, zaehle(plugin, "richteStadthinweiseEin();"), "einmal gerufen");
        assertEquals(1, zaehle(plugin, "new de.freimarken.daten.MariaStadthinweise("));
    }

    private static int zaehle(String text, String nadel) {
        int n = 0;
        for (int i = text.indexOf(nadel); i >= 0; i = text.indexOf(nadel, i + 1)) {
            n++;
        }
        return n;
    }
}
