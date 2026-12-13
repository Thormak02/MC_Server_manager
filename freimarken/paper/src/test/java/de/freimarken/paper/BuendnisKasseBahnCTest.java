package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Buendnisablage;
import de.freimarken.kern.Buendnisbuch;
import de.freimarken.kern.Buendniskasse;
import de.freimarken.kern.Buendniswerte;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherBuendnisse;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Buendnis Teil 2 [11.12.2026, C40]: Buendniskasse ueber den echten Befehlsbaum,
 * Buendnis-Teleporter, Einladung beim Beitritt und die Buendnis-Seite beim Ratsherrn.
 */
@DisplayName("Buendnisse Teil 2 - Kasse, Teleporter, Beitritt, Ratsherr (Bahn C, C40)")
class BuendnisKasseBahnCTest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final UUID ANNA = new UUID(0L, 0xC1L);
    private static final UUID BERT = new UUID(0L, 0xC2L);
    private static final UUID CARL = new UUID(0L, 0xC3L);
    private static final Instant JETZT = Instant.parse("2026-12-11T12:00:00Z");

    private final AtomicBoolean kaputt = new AtomicBoolean();
    private final SpeicherBuendnisse lager = new SpeicherBuendnisse();
    private final Buendnisablage ablage = (Buendnisablage) Proxy.newProxyInstance(
            Buendnisablage.class.getClassLoader(), new Class<?>[] {Buendnisablage.class},
            (eigen, m, a) -> {
                if (kaputt.get()) {
                    throw new IllegalStateException("Verbindung weg");
                }
                try {
                    return m.invoke(lager, a);
                } catch (InvocationTargetException wurf) {
                    throw wurf.getCause();
                }
            });
    private final SpeicherKasse kasse = new SpeicherKasse(10_000_000L);
    private final Stadtkasse stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
    private final Speicherzug zug = new Speicherzug();
    private final Freistadtbuch freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(),
            new SpeicherLager(), kasse, stadtkasse,
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte")),
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Kosmetikattrappe(), zug);
    private final Buendnisbuch buch = new Buendnisbuch(ablage, kasse, zug,
            () -> new Buendniswerte(true, 5_000L, 1_000L, 3, 24, 3, 30), () -> JETZT);
    private final List<Component> annaLiest = new ArrayList<>();
    private final List<Component> bertLiest = new ArrayList<>();
    private final List<Component> carlLiest = new ArrayList<>();
    private final List<String> gereist = new ArrayList<>();

    private final Parzelle annastadt = stadt(ANNA, "annastadt");
    private final Parzelle bertstadt = stadt(BERT, "bertstadt");
    private final Parzelle carlstadt = stadt(CARL, "carlstadt");
    private final Spielerprobe anna = new Spielerprobe("Anna", ANNA, BuendnisBefehle.RECHT)
            .anOrt(mitte(annastadt)).schreibtNach(annaLiest);
    private final Spielerprobe bert = new Spielerprobe("Bert", BERT, BuendnisBefehle.RECHT)
            .anOrt(mitte(bertstadt)).schreibtNach(bertLiest);
    private final Spielerprobe carl = new Spielerprobe("Carl", CARL, BuendnisBefehle.RECHT)
            .anOrt(mitte(carlstadt)).schreibtNach(carlLiest);
    /** Bert ist NICHT online - fuer die Einladung an einen Abwesenden. */
    private final BuendnisBefehle befehle = new BuendnisBefehle(() -> buch, () -> freistaedte,
            () -> WELT, SPRACHE, wer -> List.of(), Runnable::run,
            () -> List.of(anna.spieler(), carl.spieler()), Logger.getAnonymousLogger(),
            wer -> { });

    {
        buch.gibKasse(new Buendniskasse(stadtkasse, konto -> freistaedte.staedte(WELT).stream()
                .filter(s -> s.kasse().equals(konto)).findFirst()));
        befehle.gibReise((spieler, stadt) -> gereist.add(spieler.getName() + ">" + stadt));
    }

    private Parzelle stadt(UUID wer, String name) {
        freistaedte.gruende(WELT, wer, name, 99);
        return freistaedte.staedte(WELT).stream().filter(s -> s.gehoert(wer)).findFirst()
                .orElseThrow();
    }

    private Location mitte(Parzelle stadt) {
        return new Location(null, freistaedte.plan().feldMitte(stadt.x()), 64,
                freistaedte.plan().feldMitte(stadt.z()));
    }

    private static String letzte(List<Component> zeilen) {
        return Sprachprobe.bild(zeilen.get(zeilen.size() - 1));
    }

    private static String bild(BuendnisSatz satz, Einsatz einsatz) {
        return Sprachprobe.bild(SPRACHE.bau(satz, 1L, einsatz).get(0));
    }

    private Befehlsprobe probe() {
        return new Befehlsprobe(List.of(befehle.buendnis()));
    }

    /** Anna gruendet "Hanse", Bert tritt bei; Carl bleibt draussen. */
    private UUID hanse() {
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET,
                buch.gruende(annastadt, ANNA, "Hanse").bescheid());
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN,
                buch.ladeEin(annastadt, ANNA, bertstadt).bescheid());
        assertEquals(Buendnisbuch.Bescheid.BEIGETRETEN,
                buch.nimmAn(bertstadt, BERT, null).bescheid());
        return buch.vonStadt(annastadt.kasse()).orElseThrow().kennung();
    }

    @Test
    @DisplayName("40c-11 Befehlsbaum: einzahlen aus der Stadtkasse, spenden, Stand in der"
            + " Auskunft, auszahlen nennt die Zielstadt; Nicht-Fuehrung zahlt nicht aus")
    void kasseUeberDenBefehl() throws Exception {
        UUID kennung = hanse();
        stadtkasse.einzahlen(annastadt, 2_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        Befehlsprobe p = probe();
        p.tippe("buendnis einzahlen 500", anna);
        assertEquals(bild(BuendnisSatz.EINGEZAHLT, Einsatz.von("buendnis", "Hanse")
                .mit("betrag", SPRACHE.betrag(500L))), letzte(annaLiest));
        assertEquals(1_500L, stadtkasse.stand(annastadt));
        long konto = kasse.guthaben(CARL);
        carl.anOrt(mitte(bertstadt));
        p.tippe("buendnis spenden 300", carl);
        assertEquals(konto - 300L, kasse.guthaben(CARL));
        assertEquals(800L, buch.kassenstand(kennung));
        assertEquals(300L, lager.vonStadt(bertstadt.kasse()).orElseThrow().eingezahlt(),
                "die Spende zaehlt fuer die Stadt, in der Carl steht");
        p.tippe("buendnis", anna);
        assertTrue(annaLiest.stream().map(Sprachprobe::bild).anyMatch(z -> z.equals(
                bild(BuendnisSatz.KASSE_STAND, Einsatz.von("stand", SPRACHE.betrag(800L))))));
        p.tippe("buendnis auszahlen bertstadt 200", anna);
        assertEquals(bild(BuendnisSatz.AUSGEZAHLT, Einsatz.von("stadt", "bertstadt")
                .mit("buendnis", "Hanse").mit("betrag", SPRACHE.betrag(200L))),
                letzte(annaLiest));
        assertEquals(200L, stadtkasse.stand(bertstadt));
        p.tippe("buendnis auszahlen bertstadt 100", bert);
        assertEquals(bild(BuendnisSatz.NICHT_FUEHRUNG, Einsatz.keine()), letzte(bertLiest));
        p.tippe("buendnis auszahlen annastadt 99999", anna);
        assertEquals(bild(BuendnisSatz.KASSE_REICHT_NICHT,
                Einsatz.von("betrag", SPRACHE.betrag(99_999L))), letzte(annaLiest));
        assertEquals(600L, buch.kassenstand(kennung));
    }

    @Test
    @DisplayName("40c-12 Teleporter: Buerger einer Mitgliedsstadt reisen in jede Buendnisstadt -"
            + " ueber den Weg von /warp freistadt; fremde Stadt und ohne Buendnis nicht")
    void teleporter() throws Exception {
        Befehlsprobe p = probe();
        p.tippe("buendnis reise bertstadt", anna);
        assertEquals(bild(BuendnisSatz.CHAT_KEIN_BUENDNIS, Einsatz.keine()), letzte(annaLiest));
        hanse();
        p.tippe("buendnis reise bertstadt", anna);
        p.tippe("buendnis reise annastadt", bert);
        assertEquals(List.of("Anna>bertstadt", "Bert>annastadt"), gereist);
        p.tippe("buendnis reise carlstadt", anna);
        assertEquals(bild(BuendnisSatz.REISE_FREMD, Einsatz.von("stadt", "carlstadt")
                .mit("buendnis", "Hanse")), letzte(annaLiest));
        p.tippe("buendnis reise annastadt", carl);
        assertEquals(bild(BuendnisSatz.CHAT_KEIN_BUENDNIS, Einsatz.keine()), letzte(carlLiest));
        assertEquals(2, gereist.size());
    }

    /**
     * Der ECHTE Weg wie im Plugin: /buendnis reise -> WarpBefehle.reiseInStadt -> Reise.
     * Die Reise schreibt in ihrer Zutrittsfrage mit (VOR jeder Absage) und sagt dann ab -
     * dahinter fragte Reise.pruefe die Bukkit-Registry, und die wirft ohne Server.
     */
    private List<String> echterWeg() {
        // MIT Grundstuecksablage: Ohne sie faellt die Auflage aus (Freistadtbuch.darfReisen).
        freistaedte.gibGrundstuecke(new SpeicherGrundstuecke());
        List<String> zutritt = new ArrayList<>();
        Reise reise = new Reise(Logger.getAnonymousLogger(), new Rueckweg(),
                new Aufwaermzeit(null, SPRACHE), SPRACHE, (wer, welt) -> {
                    zutritt.add(wer.getName());
                    return Optional.of(new Zutrittsregel.Absage(
                            Zutrittsregel.Grund.NUR_FUER_MITGLIEDER, ""));
                });
        WarpBefehle warp = new WarpBefehle(Warpverzeichnis.ausWelten(List.of("freistaedte")),
                Map.of(), reise, SPRACHE, freistaedte, Serverprobe.welt(WELT));
        befehle.gibReise(warp::reiseInStadt);
        return zutritt;
    }

    @Test
    @DisplayName("40c-19 Teleporter ueber den echten Weg: die Zielstadt ohne Auflage weist den"
            + " Buendnisbuerger einer anderen Stadt ab; die Buergerin der Zielstadt reist")
    void teleporterMitAuflage() throws Exception {
        hanse();
        List<String> zutritt = echterWeg();
        Spielerprobe reisende = new Spielerprobe("Anna", ANNA, BuendnisBefehle.RECHT,
                WarpBefehle.RECHT_REISEN).anOrt(mitte(annastadt)).schreibtNach(annaLiest);
        Befehlsprobe p = probe();
        int vorher = annaLiest.size();
        p.tippe("buendnis reise bertstadt", reisende);
        List<String> neu = annaLiest.subList(vorher, annaLiest.size()).stream()
                .map(Sprachprobe::bild).toList();
        assertTrue(neu.stream().anyMatch(z -> z.contains("noch keinen Teleporter")),
                neu.toString());
        assertEquals(List.of(), zutritt, "abgewiesen VOR der Reise");
        p.tippe("buendnis reise annastadt", reisende);
        assertEquals(List.of("Anna"), zutritt, "ihre eigene Stadt: bis in die Reise");
    }

    @Test
    @DisplayName("40c-20 Ohne freimarken.reisen keine Buendnisreise - dieselbe Regel wie /warp")
    void teleporterBrauchtDasReiserecht() throws Exception {
        hanse();
        List<String> zutritt = echterWeg();
        probe().tippe("buendnis reise annastadt", anna);
        assertEquals(Sprachprobe.bild(SPRACHE.bau(ReiseSatz.WARP_STADT_KEIN_RECHT, 1L,
                Einsatz.keine()).get(0)), letzte(annaLiest));
        assertEquals(List.of(), zutritt, "keine Reise ohne das Recht");
    }

    @Test
    @DisplayName("40c-13 Einladung an einen Abwesenden: beim Beitritt liest er sie; nach dem"
            + " Annehmen nicht mehr; andere lesen nichts")
    void einladungBeimBeitritt() {
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET,
                buch.gruende(annastadt, ANNA, "Hanse").bescheid());
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN,
                buch.ladeEin(annastadt, ANNA, bertstadt).bescheid());
        assertTrue(bertLiest.isEmpty(), "Bert war nicht da");
        List<Component> beim = befehle.einladungenBeimBeitritt(BERT);
        assertEquals(List.of(bild(BuendnisSatz.EINLADUNG_WARTET,
                Einsatz.von("buendnis", "Hanse"))), beim.stream().map(Sprachprobe::bild).toList());
        assertEquals(List.of(), befehle.einladungenBeimBeitritt(CARL));
        assertEquals(Buendnisbuch.Bescheid.BEIGETRETEN,
                buch.nimmAn(bertstadt, BERT, null).bescheid());
        assertEquals(List.of(), befehle.einladungenBeimBeitritt(BERT));
    }

    @Test
    @DisplayName("42j-n3 Einladung nach Besitzerwechsel: der Hinweis geht an den JETZIGEN"
            + " Besitzer der Stadt, nicht an den beim Einladen")
    void einladungAnDenJetzigenBesitzer() {
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET,
                buch.gruende(annastadt, ANNA, "Hanse").bescheid());
        UUID hanse = buch.vonStadt(annastadt.kasse()).orElseThrow().kennung();
        // Beim Einladen gehoerte bertstadt Carl (Spalte besitzer); heute gehoert sie Bert.
        ablage.ladeEin(new Buendnisablage.Einladung(bertstadt.kasse(), hanse, ANNA, CARL,
                JETZT.plus(java.time.Duration.ofDays(3))));
        buch.ladeEinladungen();
        assertEquals(List.of(bild(BuendnisSatz.EINLADUNG_WARTET,
                Einsatz.von("buendnis", "Hanse"))), befehle.einladungenBeimBeitritt(BERT)
                .stream().map(Sprachprobe::bild).toList());
        assertEquals(List.of(), befehle.einladungenBeimBeitritt(CARL));
        // [B43] Der Beitritt zieht den Besitzer im Abbild nach: Die Vervollstaendigung von
        // annehmen/ablehnen nennt die Einladung jetzt Bert, nicht mehr Carl.
        assertEquals(List.of("Hanse"), buch.einladungsnamen(BERT));
        assertEquals(List.of(), buch.einladungsnamen(CARL));
    }

    @Test
    @DisplayName("42j-n5 Beitritt ohne offene Einladung fragt das Freistadtbuch nicht (keine"
            + " DB-Runde im Hauptfaden); mit Einladung schon")
    void beitrittOhneEinladungOhneStaedte() {
        java.util.concurrent.atomic.AtomicInteger gefragt =
                new java.util.concurrent.atomic.AtomicInteger();
        BuendnisBefehle zaehlend = new BuendnisBefehle(() -> buch, () -> {
            gefragt.incrementAndGet();
            return freistaedte;
        }, () -> WELT, SPRACHE, wer -> List.of(), Runnable::run,
                () -> List.of(anna.spieler(), carl.spieler()), Logger.getAnonymousLogger(),
                wer -> { });
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET,
                buch.gruende(annastadt, ANNA, "Hanse").bescheid());
        assertEquals(List.of(), zaehlend.einladungenBeimBeitritt(BERT));
        assertEquals(0, gefragt.get(), "leeres Abbild: kein Freistadtbuch");
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN,
                buch.ladeEin(annastadt, ANNA, bertstadt).bescheid());
        assertEquals(List.of(bild(BuendnisSatz.EINLADUNG_WARTET,
                Einsatz.von("buendnis", "Hanse"))), zaehlend.einladungenBeimBeitritt(BERT)
                .stream().map(Sprachprobe::bild).toList());
        assertEquals(1, gefragt.get(), "offene Einladung: die Staedte werden gelesen");
    }

    @Test
    @DisplayName("40c-14 Ratsherr: die Buendnis-Seite zeigt dem Besitzer Gruenden bzw. (als"
            + " Fuehrung) Umbenennen, Fremden grau; die Eingabe fuehrt zur Rueckfrage des Befehls")
    void ratsherr() {
        Stadtmenue menue = new Stadtmenue(() -> null, SPRACHE);
        List<Runnable> geplant = new ArrayList<>();
        menue.gibEingabe(new Dialogeingabe(SPRACHE, (t, r) -> r, Logger.getAnonymousLogger()),
                (t, r) -> {
                    geplant.add(r);
                    return r;
                }, (wer, figur, seite) -> true);
        menue.gibBuendnis(() -> buch);
        Figurenliste.Figur figur = new Figurenliste.Figur("rat", WELT, 0, 64, 0, 0f, "librarian",
                "ratsherr", "Ratsherr", "stadt", List.of());

        assertEquals(Optional.of(new Menuetafel.Ziel.Seite(Stadtmenue.BUENDNIS_NAME)),
                ziel(menue.buendnisSeite(anna.spieler(), figur, annastadt), 15,
                        BuendnisSatz.SEITE_GRUENDEN_NAME));
        Menuetafel fremd = menue.buendnisSeite(bert.spieler(), figur, annastadt);
        assertEquals(Optional.of(new Menuetafel.Ziel.Nichts()),
                ziel(fremd, 15, BuendnisSatz.SEITE_GRUENDEN_NAME), "Fremde: grau");
        assertEquals(Optional.of(new Menuetafel.Ziel.Seite(Stadtmenue.BUENDNIS_AUSKUNFT)),
                ziel(fremd, 11, BuendnisSatz.SEITE_AUSKUNFT_NAME), "Auskunft fuer jeden");

        hanse();
        assertEquals(Optional.of(new Menuetafel.Ziel.Seite(Stadtmenue.BUENDNIS_NAME)),
                ziel(menue.buendnisSeite(anna.spieler(), figur, annastadt), 15,
                        BuendnisSatz.SEITE_UMBENENNEN_NAME), "Fuehrung: umbenennen");
        assertFalse(menue.buendnisSeite(bert.spieler(), figur, bertstadt).eintraege().stream()
                .anyMatch(e -> e.fach() == 15), "Mitglied ohne Fuehrung: kein Namensknopf");

        // Die Eingabe: das Fenster kommt einen Tick spaeter (geplant, hier nicht gezeigt).
        assertEquals(null, menue.buendnisName(anna.spieler(), figur, null, annastadt));
        assertEquals(1, geplant.size());
        // Was nach dem Fenster kommt - dieselbe Rueckfrage wie der Befehl.
        assertEquals(bild(BuendnisSatz.FRAGE_UMBENENNEN, Einsatz.von("buendnis", "Bund")
                .mit("kosten", SPRACHE.betrag(1_000L))), Sprachprobe.bild(
                BuendnisBefehle.rueckfrageName(SPRACHE, buch, annastadt, "Bund").get(0)));
        assertEquals(bild(BuendnisSatz.FRAGE_GRUENDEN, Einsatz.von("buendnis", "Neu")
                .mit("kosten", SPRACHE.betrag(5_000L))), Sprachprobe.bild(
                BuendnisBefehle.rueckfrageName(SPRACHE, buch, carlstadt, "Neu").get(0)));
        kaputt.set(true);
        assertEquals(bild(BuendnisSatz.GESTOERT, Einsatz.keine()), Sprachprobe.bild(
                BuendnisBefehle.rueckfrageName(SPRACHE, buch, carlstadt, "Neu").get(0)));
        kaputt.set(false);
        assertTrue(BuendnisBefehle.nameTippbar("Hanse_2"));
        assertFalse(BuendnisBefehle.nameTippbar("Neue Hanse"));
        assertFalse(BuendnisBefehle.nameTippbar("M\u00fcnster"));
        assertFalse(BuendnisBefehle.nameTippbar(""));
    }

    private static Optional<Menuetafel.Ziel> ziel(Menuetafel tafel, int fach, Satz name) {
        return tafel.eintraege().stream().filter(e -> e.fach() == fach && e.name() == name)
                .map(Menuetafel.Eintrag::ziel).findFirst();
    }

    @Test
    @DisplayName("40c-15 Verdrahtung: Kasse und Teleporter im Plugin, der Teleporter faehrt ueber"
            + " WarpBefehle.reiseInStadt (eine Auflage, ein Weg), Beitritt hoert")
    void verdrahtung() {
        String plugin = quelle("FreimarkenPlugin.java");
        assertTrue(plugin.contains(
                "        neu.gibKasse(new de.freimarken.kern.Buendniskasse(stadtkasse,\n"));
        assertTrue(plugin.contains("        buendnisBefehle.gibReise((spieler, stadt) -> {\n"
                + "            WarpBefehle warp = warpBefehle;\n"
                + "            if (warp != null) {\n"
                + "                warp.reiseInStadt(spieler, stadt);\n"));
        String befehl = quelle("BuendnisBefehle.java");
        assertTrue(befehl.contains("    public void beimBeitritt(PlayerJoinEvent ereignis) {"));
        String warp = quelle("WarpBefehle.java");
        assertTrue(warp.contains("Freistadtbuch.Auflage auflage = freistadtbuch.darfReisen(stadt,"),
                "der Weg fragt die Auflage der Zielstadt");
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError("Quelle fehlt: " + name);
    }
}
