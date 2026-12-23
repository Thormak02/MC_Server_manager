package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Besitzbuch;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Inselbuch;
import de.freimarken.kern.Inselgrenze;
import de.freimarken.kern.Muenzhaus;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Reisekostenwerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtgrenze;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Dorfbewohnermenue der Ankunftshaeuser und seine Befehle [R61b]. */
class AnkunftR61bTest {

    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final String HAFEN = "freimarken:hafenwerder";
    private static final String STADT = "freimarken:markstadt";
    private static final long REICH = 1_000_000L;

    /** Wohin der Chunk geladen wurde - das ist das Reiseziel. */
    private final List<int[]> geladen = new ArrayList<>();
    /** Je versuchter Reise ein Eintrag; der Zutritt sagt danach ab. */
    private final List<String> gereist = new ArrayList<>();
    private boolean imHaus;
    private boolean chunkDa;
    private final Set<String> fest = new HashSet<>();
    private Reise reise;
    private Grundwahl wahl;
    private SpeicherKasse kasse;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        WELTEN.clear();
        kasse = new SpeicherKasse(REICH);
        reise = new Reise(Logger.getAnonymousLogger(), new Rueckweg(),
                new Aufwaermzeit(null, SPRACHE), SPRACHE, (wer, welt) -> {
                    gereist.add(welt.key().asString());
                    return Optional.of(new Zutrittsregel.Absage(
                            Zutrittsregel.Grund.NUR_FUER_MITGLIEDER, ""));
                });
        reise.gibAnkunftshaus(ort -> imHaus);
        // Nicht geladen: Dann sieht die Grundwahl nicht nach Boden und reist zur Mitte.
        wahl = new Grundwahl(reise, SPRACHE, kasse::guthaben, (welt, x, z, weiter) -> {
            geladen.add(new int[] {x, z});
            weiter.accept(chunkDa);
        }, welt -> griff(fest), bis -> bis - 1);
    }

    private static final Map<String, World> WELTEN = new HashMap<>();

    /** Je Schluessel EINE Welt - die Weltproben vergleichen sich nach dem Exemplar. */
    private static World welt(String schluessel) {
        return WELTEN.computeIfAbsent(schluessel, Serverprobe::welt);
    }

    // --- Parzellen ---------------------------------------------------------------------

    private Besitzbuch besitz;

    private ParzellenBefehle parzellen(int hoechstzahl) {
        Wirtschaftsstand stand = new Wirtschaftsstand(
                Wirtschaftswerte.VORGABE.mitHoechstzahl(hoechstzahl));
        besitz = new Besitzbuch(Stadtgrenze.alt(), new SpeicherLager(), kasse, stand,
                new Speicherzug());
        besitz.gibReservierung((x, z) -> x == 0 && z == 0);
        Goldkasse gold = new Goldkasse(new SpeicherKasse(0L));
        Muenzhaus haus = new Muenzhaus(gold, stand, (wer, was) -> Map.of(), new Speicherzug());
        ParzellenBefehle befehle = new ParzellenBefehle(besitz, welt(STADT), stand,
                Logger.getAnonymousLogger(), SPRACHE, wer -> null, null, haus, wer -> null,
                null, wer -> Optional.empty());
        befehle.gibWahl(wahl);
        return befehle;
    }

    private Spielerprobe anna(String welt, String... rechte) {
        List<String> alle = new ArrayList<>(List.of(rechte));
        alle.add(WarpBefehle.RECHT_REISEN);
        return ohneReiserecht(welt, alle.toArray(String[]::new));
    }

    private Spielerprobe ohneReiserecht(String welt, String... rechte) {
        Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1), rechte);
        kasse.eroeffne(anna.kennung());
        World da = welt(welt);
        return anna.inWelt(da).anOrt(new Location(da, 7, 64, 7));
    }

    @Test
    @DisplayName("R61b - /parzelle zufall fragt nur; bestaetigt nimmt es EINE nahe der Mitte und"
            + " reist hin; derselbe Klick noch einmal kauft keine zweite")
    void zufallKauftNieDoppelt() throws CommandSyntaxException {
        Befehlsprobe probe = new Befehlsprobe(List.of(parzellen(5).parzelle()));
        Spielerprobe anna = anna(STADT);

        probe.tippe("parzelle zufall", anna);
        assertEquals(0, besitz.anzahlVon(STADT, anna.kennung()), "die Frage nimmt nichts");
        assertTrue(anna.chatBild().toString().contains("kostet dich nichts"));

        probe.tippe("parzelle zufall bestaetigen 0 0", anna);
        List<Parzelle> meine = besitz.parzellenVon(STADT, anna.kennung());
        assertEquals(1, meine.size());
        assertTrue(Math.max(Math.abs(meine.get(0).x()), Math.abs(meine.get(0).z())) <= 2,
                "die zwanzig naechsten liegen in den ersten zwei Ringen");
        assertEquals(REICH, kasse.guthaben(anna.kennung()));
        assertEquals(List.of(STADT), gereist, "und gleich hin");
        assertEquals(besitz.plan().mitteX(meine.get(0).x()), geladen.get(0)[0]);
        assertEquals(besitz.plan().mitteZ(meine.get(0).z()), geladen.get(0)[1]);

        probe.tippe("parzelle zufall bestaetigen 0 0", anna);
        assertEquals(1, besitz.anzahlVon(STADT, anna.kennung()), "der Doppelklick");
        assertEquals(REICH, kasse.guthaben(anna.kennung()));
        assertTrue(anna.chatBild().toString().contains("gilt nicht mehr"));
        assertEquals(1, gereist.size());

        long preis = besitz.preisDerNaechsten(STADT, anna.kennung());
        probe.tippe("parzelle zufall bestaetigen 1 " + (preis - 1), anna);
        assertEquals(1, besitz.anzahlVon(STADT, anna.kennung()), "falscher Preis");
        probe.tippe("parzelle zufall bestaetigen 1 " + preis, anna);
        assertEquals(2, besitz.anzahlVon(STADT, anna.kennung()));
        assertEquals(REICH - preis, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("R61b - an der Obergrenze fragt niemand mehr, und die alte Frage kauft nichts")
    void obergrenze() throws CommandSyntaxException {
        Befehlsprobe probe = new Befehlsprobe(List.of(parzellen(1).parzelle()));
        Spielerprobe anna = anna(STADT);
        probe.tippe("parzelle zufall bestaetigen 0 0", anna);
        int vorher = anna.chatBild().size();
        probe.tippe("parzelle zufall", anna);
        assertFalse(anna.chatBild().subList(vorher, anna.chatBild().size()).toString()
                .contains("Ja, nehmen"));
        probe.tippe("parzelle zufall bestaetigen 1 "
                + besitz.preisDerNaechsten(STADT, anna.kennung()), anna);
        assertEquals(1, besitz.anzahlVon(STADT, anna.kennung()));
        assertEquals(REICH, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("R61b - heim: ohne Parzelle eine Absage, auf fremde nie, auf eigene ja")
    void heim() throws CommandSyntaxException {
        Befehlsprobe probe = new Befehlsprobe(List.of(parzellen(5).parzelle()));
        Spielerprobe anna = anna(STADT);
        probe.tippe("parzelle heim", anna);
        assertTrue(anna.chatBild().toString().contains("noch keine Parzelle"));
        UUID bert = Spielerprobe.kennungAus(2);
        kasse.eroeffne(bert);
        besitz.nehmen(STADT, bert, besitz.plan().mitteX(2), besitz.plan().mitteZ(1), 5);
        probe.tippe("parzelle heim 2 1", anna);
        assertTrue(anna.chatBild().toString().contains("gehoert dir nicht"));
        assertEquals(List.of(), gereist);
        besitz.nehmen(STADT, anna.kennung(), besitz.plan().mitteX(-1),
                besitz.plan().mitteZ(1), 5);
        probe.tippe("parzelle heim", anna);
        probe.tippe("parzelle heim -1 1", anna);
        assertEquals(2, gereist.size());
        assertEquals(besitz.plan().mitteX(-1), geladen.get(1)[0]);
    }

    @Test
    @DisplayName("R61b - genommen wird nur in der Welt selbst, und ohne Reiserecht gar nicht")
    void zufallNurInDerWeltUndMitReiserecht() throws CommandSyntaxException {
        Befehlsprobe probe = new Befehlsprobe(List.of(parzellen(5).parzelle()));
        Spielerprobe fern = anna(HAFEN);
        probe.tippe("parzelle zufall", fern);
        probe.tippe("parzelle zufall bestaetigen 0 0", fern);
        assertEquals(2, fern.chatBild().size(), "je eine Absage");
        Spielerprobe ohne = ohneReiserecht(STADT);
        probe.tippe("parzelle zufall", ohne);
        probe.tippe("parzelle zufall bestaetigen 0 0", ohne);
        probe.tippe("parzelle heim", ohne);
        assertEquals(3, ohne.chatBild().size());
        assertEquals(0, besitz.anzahlVon(STADT, ohne.kennung()));
        assertEquals(List.of(), gereist);
    }

    @Test
    @DisplayName("R61b - bebaute Mitte: Der Weg und die Ecken der Suche sind geladen, bevor"
            + " jemand dort nach Boden sieht")
    void bebauteMitteLaedtVorher() throws CommandSyntaxException {
        Befehlsprobe probe = new Befehlsprobe(List.of(parzellen(5).parzelle()));
        Spielerprobe anna = anna(STADT);
        int x = besitz.plan().mitteX(1);
        int z = besitz.plan().mitteZ(1);
        besitz.nehmen(STADT, anna.kennung(), x, z, 5);
        chunkDa = true;
        probe.tippe("parzelle heim", anna);
        assertEquals(1, geladen.size(), "freie Mitte: nur ihr Chunk");
        geladen.clear();
        fest.add(x + "/63/" + z);
        probe.tippe("parzelle heim", anna);
        assertEquals(6, geladen.size(), "Mitte, Weg, vier Ecken");
        assertEquals(z + besitz.plan().parzellenTiefe() / 2 + 1, geladen.get(1)[1], 1.0);
        assertEquals(2, gereist.size());
    }

    // --- Meerinseln --------------------------------------------------------------------

    @Test
    @DisplayName("R61b - /werder zufall: ohne das Recht zu nehmen gibt es den Weg nicht; mit ihm"
            + " wird genau einmal der genannte Preis gebucht")
    void werderZufall() throws CommandSyntaxException {
        Inselbuch buch = new Inselbuch(Inselgrenze.hafenwerder(), new SpeicherLager(), kasse,
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Speicherzug());
        World welt = welt(HAFEN);
        Befehlsprobe probe = new Befehlsprobe(List.of(new WerderBefehle(buch, kasse, SPRACHE,
                HAFEN, "hafenwerder", () -> 3, () -> "").mitWahl(wahl, () -> welt).werder()));

        Spielerprobe ohne = anna(HAFEN, WerderBefehle.RECHT);
        assertThrows(CommandSyntaxException.class,
                () -> probe.tippe("werder zufall bestaetigen 0 " + buch.preis(), ohne));
        assertEquals(REICH, kasse.guthaben(ohne.kennung()));

        Spielerprobe anna = anna(HAFEN, WerderBefehle.RECHT, WerderBefehle.RECHT_NEHMEN);
        probe.tippe("werder zufall bestaetigen 0 " + buch.preis(), anna);
        probe.tippe("werder zufall bestaetigen 0 " + buch.preis(), anna);
        assertEquals(1, buch.anzahlVon(HAFEN, anna.kennung()));
        assertEquals(REICH - buch.preis(), kasse.guthaben(anna.kennung()));
        assertEquals(List.of(HAFEN), gereist);
    }

    @Test
    @DisplayName("R61b - ohne Hafenwerder sagt jeder neue Zweig, dass die Welt fehlt")
    void werderOhneWelt() throws CommandSyntaxException {
        Befehlsprobe probe = new Befehlsprobe(List.of(new WerderBefehle(null, kasse, SPRACHE,
                "", "hafenwerder", () -> 3, () -> "").mitWahl(wahl, () -> null).werder()));
        Spielerprobe anna = anna(STADT, WerderBefehle.RECHT, WerderBefehle.RECHT_NEHMEN);
        probe.tippe("werder heim", anna);
        probe.tippe("werder zufall", anna);
        assertEquals(2, anna.chatBild().size());
        assertEquals(List.of(), gereist);
    }

    // --- Preis und Stand ---------------------------------------------------------------

    @Test
    @DisplayName("R61b - zum Eigenen frei nur aus dem Ankunftshaus DERSELBEN Welt")
    void preisZumEigenen() {
        Spielerprobe anna = anna(STADT);
        World stadt = anna.spieler().getWorld();
        World hafen = welt(HAFEN);
        var bezahlt = List.of(new Reise.Zahler(anna.spieler(), Reisekostenwerte.Weg.HEIM));
        assertEquals(bezahlt, reise.zumEigenen(anna.spieler(), stadt,
                Reisekostenwerte.Weg.HEIM), "draussen");
        imHaus = true;
        assertEquals(Reise.FREI, reise.zumEigenen(anna.spieler(), stadt,
                Reisekostenwerte.Weg.HEIM));
        assertEquals(bezahlt, reise.zumEigenen(anna.spieler(), hafen,
                Reisekostenwerte.Weg.HEIM), "andere Welt");
    }

    @Test
    @DisplayName("R61b - der Stand: die Mitte, sonst die Ausweichstelle, erst dann das Dach")
    void standNebenDemHaus() {
        Ankunftspunkt.Weltgriff griff = griff(fest);
        World welt = welt(STADT);
        Location mitte = new Location(welt, 10.5, 63, 10.5);
        List<int[]> weg = List.of(new int[] {10, 40});
        assertEquals(63, Grundwahl.stand(griff, mitte, weg).orElseThrow().getBlockY());
        for (int y = 63; y < 70; y++) {
            fest.add("10/" + y + "/10");
        }
        Location neben = Grundwahl.stand(griff, mitte, weg).orElseThrow();
        assertEquals(40, neben.getBlockZ());
        assertEquals(63, neben.getBlockY());
        fest.add("10/63/40");
        assertEquals(70, Grundwahl.stand(griff, mitte, weg).orElseThrow().getBlockY());
    }

    /** Ebener Boden auf 62, dazu die genannten festen Bloecke. */
    private static Ankunftspunkt.Weltgriff griff(Set<String> fest) {
        return new Ankunftspunkt.Weltgriff() {
            @Override
            public Material bei(int x, int y, int z) {
                return fest(x, y, z) ? Material.STONE : Material.AIR;
            }

            @Override
            public boolean fest(int x, int y, int z) {
                return y <= 62 || fest.contains(x + "/" + y + "/" + z);
            }

            @Override
            public int bodenHoehe(int x, int z) {
                int y = 80;
                while (!fest(x, y, z)) {
                    y--;
                }
                return y;
            }
        };
    }

    // --- Weit hinaus -------------------------------------------------------------------

    @Test
    @DisplayName("R61b - gewuerfelt wird im Ring: nie nahe der Mitte, nie nahe am Rand, auf allen"
            + " vier Seiten")
    void wuerfeltImRing() {
        Random zufall = new Random(61);
        Set<String> seiten = new HashSet<>();
        for (int i = 0; i < 5_000; i++) {
            int[] ort = Weitreise.wuerfle(100, -200, 4_000.0, zufall::nextDouble);
            int dx = ort[0] - 100;
            int dz = ort[1] + 200;
            int weit = Math.max(Math.abs(dx), Math.abs(dz));
            assertTrue(weit >= 1_399 && weit <= 3_600, "Abstand " + weit);
            seiten.add(Math.abs(dx) >= Math.abs(dz) ? "x" + Integer.signum(dx)
                    : "z" + Integer.signum(dz));
        }
        assertEquals(4, seiten.size(), seiten.toString());
    }

    @Test
    @DisplayName("R61b - gesucht wird nur im geladenen Chunk, und Baumkronen erst spaet")
    void suchtNurImChunk() {
        Ankunftspunkt.Weltgriff krone = new Ankunftspunkt.Weltgriff() {
            @Override
            public Material bei(int x, int y, int z) {
                assertEquals(-3, x >> 4);
                assertEquals(5, z >> 4);
                return y == 90 ? Material.OAK_LEAVES : y < 90 ? Material.DIRT : Material.AIR;
            }

            @Override
            public boolean fest(int x, int y, int z) {
                return bei(x, y, z) != Material.AIR;
            }

            @Override
            public int bodenHoehe(int x, int z) {
                return 90;
            }
        };
        assertEquals(Optional.empty(), Weitreise.imChunk(krone, -3, 5, false));
        assertEquals(91, Weitreise.imChunk(krone, -3, 5, true).orElseThrow().y());
    }

    private final List<Consumer<Boolean>> offen = new ArrayList<>();
    private boolean farm = true;
    private boolean vergeben;
    private boolean stoerung;
    private long uhr = 1_000_000L;

    private Weitreise weitreise() {
        return new Weitreise(reise, SPRACHE, ort -> imHaus, welt -> farm,
                (welt, ort) -> {
                    if (stoerung) {
                        throw new IllegalStateException("nicht gelesen");
                    }
                    return vergeben;
                }, (welt, x, z, weiter) -> {
                    geladen.add(new int[] {x, z});
                    offen.add(weiter);
                }, welt -> griff(Set.of()), new Random(7)::nextDouble, () -> uhr,
                Logger.getAnonymousLogger());
    }

    private void alleChunks(boolean da) {
        while (!offen.isEmpty()) {
            offen.remove(0).accept(da);
        }
    }

    /** Eine Farmwelt mit ebenem Boden und einer Grenze von 4.000 Bloecken Kante. */
    private static World farmwelt() {
        World vorlage = welt("freimarken:kornmark");
        World[] ich = new World[1];
        WorldBorder rand = (WorldBorder) Proxy.newProxyInstance(
                AnkunftR61bTest.class.getClassLoader(), new Class<?>[] {WorldBorder.class},
                (selbst, m, a) -> switch (m.getName()) {
                    case "getCenter" -> new Location(ich[0], 0, 0, 0);
                    case "getSize" -> 4_000.0;
                    case "isInside" -> true;
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        ich[0] = (World) Proxy.newProxyInstance(AnkunftR61bTest.class.getClassLoader(),
                new Class<?>[] {World.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "getWorldBorder" -> rand;
                    case "equals" -> selbst == a[0];
                    default -> m.invoke(vorlage, a);
                });
        return ich[0];
    }

    private Spielerprobe farmer() {
        Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1));
        World da = farmwelt();
        return anna.inWelt(da).anOrt(new Location(da, 7, 71, 7));
    }

    @Test
    @DisplayName("R61b - /warp weit nur aus dem Haus einer Farmwelt; sonst wird kein Chunk geladen")
    void weitNurAusDemHaus() {
        Spielerprobe anna = farmer();
        weitreise().los(anna.spieler());
        imHaus = true;
        farm = false;
        weitreise().los(anna.spieler());
        assertEquals(2, anna.chatBild().size());
        assertTrue(anna.chatBild().toString().contains("nur aus dem Ankunftshaus"));
        assertEquals(List.of(), geladen);
    }

    @Test
    @DisplayName("R61b - eine Suche je Spieler; ein guter Platz fuehrt zur Reise, fremder Boden nie")
    void weitSuchtUndReist() {
        imHaus = true;
        Weitreise weit = weitreise();
        Spielerprobe anna = farmer();
        weit.los(anna.spieler());
        weit.los(anna.spieler());
        assertEquals(1, offen.size(), "der zweite Klick sucht nicht noch einmal");
        alleChunks(true);
        assertEquals(List.of("freimarken:kornmark"), gereist);

        weit.los(anna.spieler());
        assertEquals(0, offen.size(), "auch nach dem Fund gilt der Abstand");
        uhr += Weitreise.ABSTAND_MS;
        vergeben = true;
        geladen.clear();
        weit.los(anna.spieler());
        alleChunks(true);
        assertEquals(Weitreise.VERSUCHE, geladen.size());
        assertEquals(1, gereist.size(), "auf vergebenen Boden fuehrt keine Reise");
        assertTrue(anna.chatBild().toString().contains("kein guter Platz"));
    }

    @Test
    @DisplayName("R61b - scheitert das Laden, ist nach zwoelf Versuchen Schluss; wer das Haus"
            + " verlaesst, wird nicht geholt")
    void weitGibtAuf() {
        imHaus = true;
        Weitreise weit = weitreise();
        Spielerprobe anna = farmer();
        weit.los(anna.spieler());
        alleChunks(false);
        assertEquals(Weitreise.VERSUCHE, geladen.size());
        weit.los(anna.spieler());
        assertEquals(0, offen.size(), "auch eine vergebliche Suche zaehlt");
        uhr += Weitreise.ABSTAND_MS;
        weit.los(anna.spieler());
        imHaus = false;
        alleChunks(true);
        assertEquals(List.of(), gereist);
        imHaus = true;
        uhr += Weitreise.ABSTAND_MS;
        weit.los(anna.spieler());
        assertEquals(1, offen.size(), "danach darf er wieder");
        stoerung = true;
        alleChunks(true);
        assertEquals(List.of(), gereist);
        assertTrue(anna.chatBild().toString().contains("gerade nicht lesbar"));
    }

    // --- Das Menue ---------------------------------------------------------------------

    private final Ankunftsort ort = new Ankunftsort(-7, 63, -9);

    private Ankunftsmenue menue(Grundwahl.Grund grund, List<String> eigene,
                                List<String> offene, List<Parzelle> wolken) {
        return new Ankunftsmenue(() -> grund, () -> grund,
                () -> Optional.of(new Ankunftsmenue.Wolken(wer -> wolken, () -> 0L)),
                () -> Optional.of(new Ankunftsmenue.Staedte(wer -> eigene, () -> offene,
                        () -> 150L, () -> 400_000L, (wer, figur) -> gereist.add("fenster"))),
                figur -> !figur.welt().equals("end"), "altfurt", "Altfurt", SPRACHE);
    }

    private static List<String> befehle(Menuetafel tafel) {
        return tafel.eintraege().stream().map(Menuetafel.Eintrag::ziel)
                .filter(Menuetafel.Ziel.Befehl.class::isInstance)
                .map(z -> ((Menuetafel.Ziel.Befehl) z).text()).toList();
    }

    private static List<String> seiten(Menuetafel tafel) {
        return tafel.eintraege().stream().map(Menuetafel.Eintrag::ziel)
                .filter(Menuetafel.Ziel.Seite.class::isInstance)
                .map(z -> ((Menuetafel.Ziel.Seite) z).name()).toList();
    }

    private Menuetafel zeige(Ankunftsmenue menue, Spielerprobe wer, Ankunftshaus haus,
                             String seite) {
        return menue.seite(wer.spieler(), Ankunftsfiguren.figur(haus, ort), seite);
    }

    @Test
    @DisplayName("R61b - Markstadt: vor dem Kauf steht eine Ja-Seite mit Anzahl und Preis; mit"
            + " Parzellen fuehrt der Knopf heim, bei mehreren ueber die Liste")
    void menueMarkstadt() {
        ParzellenBefehle befehle = parzellen(5);
        Ankunftsmenue menue = menue(befehle.grund(), List.of(), List.of(), List.of());
        Spielerprobe anna = anna(STADT);
        Menuetafel start = zeige(menue, anna, Ankunftshaus.MARKSTADT, Figurmenue.START);
        assertEquals(List.of("warp altfurt"), befehle(start), "kein Kauf auf der Startseite");
        assertEquals(List.of(Ankunftsmenue.JA_ZUFALL), seiten(start));
        assertEquals(List.of("parzelle zufall bestaetigen 0 0"), befehle(
                zeige(menue, anna, Ankunftshaus.MARKSTADT, Ankunftsmenue.JA_ZUFALL)));

        besitz.nehmen(STADT, anna.kennung(), besitz.plan().mitteX(1), besitz.plan().mitteZ(0),
                5);
        assertTrue(befehle(zeige(menue, anna, Ankunftshaus.MARKSTADT, Figurmenue.START))
                .contains("parzelle heim 1 0"));
        long preis = besitz.preisDerNaechsten(STADT, anna.kennung());
        assertEquals(List.of("parzelle zufall bestaetigen 1 " + preis), befehle(
                zeige(menue, anna, Ankunftshaus.MARKSTADT, Ankunftsmenue.JA_ZUFALL)));
        besitz.nehmen(STADT, anna.kennung(), besitz.plan().mitteX(-1), besitz.plan().mitteZ(0),
                5);
        assertTrue(seiten(zeige(menue, anna, Ankunftshaus.MARKSTADT, Figurmenue.START))
                .contains("liste:0"));
        assertEquals(Set.of("parzelle heim 1 0", "parzelle heim -1 0"), Set.copyOf(befehle(
                zeige(menue, anna, Ankunftshaus.MARKSTADT, "liste:0"))));
    }

    @Test
    @DisplayName("R61b - an der Obergrenze und ohne Recht fuehrt auch die Ja-Seite zu keinem Kauf")
    void menueOhneKauf() {
        ParzellenBefehle befehle = parzellen(1);
        Ankunftsmenue menue = menue(befehle.grund(), List.of(), List.of(), List.of());
        Spielerprobe voll = anna(STADT);
        besitz.nehmen(STADT, voll.kennung(), besitz.plan().mitteX(1), besitz.plan().mitteZ(0),
                1);
        assertEquals(Set.of("warp altfurt", "parzelle heim 1 0"), Set.copyOf(befehle(zeige(menue,
                voll, Ankunftshaus.MARKSTADT, Ankunftsmenue.JA_ZUFALL))));
        assertEquals(List.of("warp altfurt"), befehle(zeige(menue, anna(STADT),
                Ankunftshaus.WOLKENWERDER, Ankunftsmenue.JA_WOLKE)));
        assertEquals(List.of("wolke nehmen"), befehle(zeige(menue,
                anna(STADT, WolkeBefehle.RECHT_NEHMEN), Ankunftshaus.WOLKENWERDER,
                Ankunftsmenue.JA_WOLKE)));
        assertNotNull(zeige(menue, anna(STADT), Ankunftshaus.FREISTAEDTE,
                Ankunftsmenue.GRUENDEN), "ohne Recht kein Fenster");
        assertEquals(List.of(), gereist);
    }

    @Test
    @DisplayName("R61b - Freistaedte: eigene Stadt, blaetterbare Liste, Fenster fuer den Namen")
    void menueFreistaedte() {
        List<String> viele = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            viele.add("stadt" + i);
        }
        Ankunftsmenue menue = menue(null, List.of("stadt3"), viele, List.of());
        Spielerprobe anna = anna(STADT, FreistadtBefehle.RECHT_GRUENDEN);
        Menuetafel start = zeige(menue, anna, Ankunftshaus.FREISTAEDTE, Figurmenue.START);
        assertTrue(befehle(start).contains("warp freistadt stadt3"));
        assertEquals(Set.of("gruenden", "staedte:0"), Set.copyOf(seiten(start)));
        Menuetafel zweite = zeige(menue, anna, Ankunftshaus.FREISTAEDTE, "staedte:1");
        assertEquals(5, befehle(zweite).size());
        assertTrue(seiten(zweite).contains("staedte:0"));
        assertEquals(null, zeige(menue, anna, Ankunftshaus.FREISTAEDTE, "gruenden"));
        assertEquals(List.of("fenster"), gereist);
        assertEquals(Texteingabe.Bescheid.GUT,
                Ankunftsmenue.stadtnamenfrage().pruefe("Rabenau").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN,
                Ankunftsmenue.stadtnamenfrage().pruefe("rabenau bestaetigen").bescheid(),
                "ein zweites Wort waere die Bestaetigung - und die kostet");
    }

    @Test
    @DisplayName("R61b - Farmwelten: Weit hinaus; im End nicht")
    void menueFarmwelten() {
        Ankunftsmenue menue = menue(null, List.of(), List.of(), List.of());
        Spielerprobe anna = anna(STADT);
        for (Ankunftshaus haus : List.of(Ankunftshaus.HOCHWALD, Ankunftshaus.KORNMARK,
                Ankunftshaus.STOLLENBERG, Ankunftshaus.NETHER, Ankunftshaus.VOGTEI)) {
            assertEquals(Set.of("warp altfurt", "warp weit"),
                    Set.copyOf(befehle(zeige(menue, anna, haus, Figurmenue.START))));
        }
        assertEquals(List.of("warp altfurt"),
                befehle(zeige(menue, anna, Ankunftshaus.END, Figurmenue.START)));
    }

    @Test
    @DisplayName("R61b - je Haus eine Figur mit eigenem Namen, am Figurenplatz")
    void figuren() {
        Set<String> namen = new HashSet<>();
        for (Ankunftshaus haus : Ankunftshaus.values()) {
            Figurenliste.Figur figur = Ankunftsfiguren.figur(haus, ort);
            assertEquals("ankunft-" + haus.welt(), figur.id());
            assertEquals(ort.figurX(), figur.x());
            assertTrue(namen.add(figur.name()), figur.name());
            assertFalse(figur.name().matches(".*(Friedrich|Wilhelm|Johann).*"));
        }
        assertEquals(10, namen.size());
    }
}
