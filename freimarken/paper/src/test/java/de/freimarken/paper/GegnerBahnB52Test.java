package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.SpeicherGegner;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Drachenabend nach einem VERFALLENEN Sieg [18.12.2026, R52 Bahn B52]: Ist der Drache im
 * Fenster gefallen, der Topf aber verfallen (unter 70 % Spielerschaden), zeigen /termine und
 * die Drachenwartin "heute vorbei" und den naechsten Termin statt "Geh ins Ende!" - an diesem
 * Abend weckt der Takt keinen zweiten Drachen. Solange ein Drache da ist oder ein Kampf
 * laeuft, bleibt "laeuft"; der gueltige Sieg bleibt "besiegt".
 */
@DisplayName("Drachenabend verfallen (Bahn B52)")
class GegnerBahnB52Test {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    /** Samstag, 19.12.2026, 20:30 Ortszeit - im Fenster (60 Minuten). */
    private static final Instant SAMSTAG_ABEND = Instant.parse("2026-12-19T19:30:00Z");
    /** Samstag, 19.12.2026, 21:05 Ortszeit - nach dem Fenster. */
    private static final Instant SAMSTAG_SPAET = Instant.parse("2026-12-19T20:05:00Z");
    /** Der naechste Drachenabend, wie /termine und die Wartin ihn nennen. */
    private static final String NAECHSTER = "Samstag, 26.12., 20:00";

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    private static Gegnerwerte werte() {
        return Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), lade("gegner.yml"))
                .werte();
    }

    private static String quelle(String datei) {
        return Quellen.ohneKommentare(Quellen.text(Quellen.ordner().resolve(datei)));
    }

    /** Der Rumpf einer Methode (vom Kopf bis zum naechsten Kopf). */
    private static String rumpf(String text, String kopf, String naechster) {
        int von = text.indexOf(kopf);
        assertTrue(von >= 0, kopf);
        int bis = text.indexOf(naechster, von + kopf.length());
        assertTrue(bis > von, naechster);
        return text.substring(von, bis);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ) {
        return (T) java.lang.reflect.Proxy.newProxyInstance(typ.getClassLoader(),
                new Class<?>[] {typ}, (selbst, m, a) -> switch (m.getName()) {
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == a[0];
                    case "toString" -> typ.getSimpleName();
                    default -> null;
                });
    }

    private static String klar(net.kyori.adventure.text.Component c) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(c);
    }

    /** Eine Drachenwache wie im Plugin - mit echtem Gegnerbuch und stellbarer Uhr. */
    private static Drachenwache wache(Gegnerwerte w, Gegnerbuch buch, Instant[] uhr) {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        return new Drachenwache(null, () -> w, buch, welt -> "end", () -> uhr[0],
                () -> BERLIN, log);
    }

    private static Gegnerbuch buch(SpeicherGegner ablage) {
        return new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
    }

    // ------------------------------------------------------------ 1. die reine Entscheidung

    @Test
    @DisplayName("52b-1 Tafel: laeuft / besiegt / vorbei / kein Fenster")
    void tafel() {
        // fenster, verbraucht, geweckt, gefallen, kampf, drache -> Lage
        Object[][] tafel = {
            {false, false, false, false, false, false, Drachenwache.Abendlage.KEIN_FENSTER},
            {false, true, true, true, false, false, Drachenwache.Abendlage.KEIN_FENSTER},
            {false, false, true, true, false, false, Drachenwache.Abendlage.KEIN_FENSTER},
            {true, false, false, false, false, false, Drachenwache.Abendlage.LAEUFT},
            {true, false, true, false, false, true, Drachenwache.Abendlage.LAEUFT},
            {true, false, true, false, true, true, Drachenwache.Abendlage.LAEUFT},
            // Flucht: geweckt, nicht gefallen, kein Kampf, Drache entladen - er lebt noch.
            {true, false, true, false, false, false, Drachenwache.Abendlage.LAEUFT},
            {true, true, true, false, true, true, Drachenwache.Abendlage.BESIEGT},
            {true, true, true, true, false, false, Drachenwache.Abendlage.BESIEGT},
            // Der Fall dieser Bahn.
            {true, false, true, true, false, false, Drachenwache.Abendlage.VORBEI},
            // Ein zweiter Drache (Ritual) oder ein Kampf: laeuft wieder.
            {true, false, true, true, false, true, Drachenwache.Abendlage.LAEUFT},
            {true, false, true, true, true, false, Drachenwache.Abendlage.LAEUFT},
            {true, false, true, true, true, true, Drachenwache.Abendlage.LAEUFT},
            // Gefallen, bevor ein Takt ihn sah: der Takt weckte noch einen - laeuft.
            {true, false, false, true, false, false, Drachenwache.Abendlage.LAEUFT},
        };
        for (Object[] z : tafel) {
            assertEquals(z[6], Drachenwache.lage((boolean) z[0], (boolean) z[1],
                    (boolean) z[2], (boolean) z[3], (boolean) z[4], (boolean) z[5]),
                    java.util.Arrays.toString(z));
        }
        // VORBEI gibt es in genau einem der 64 Faelle.
        int vorbei = 0;
        for (int i = 0; i < 64; i++) {
            if (Drachenwache.lage((i & 1) != 0, (i & 2) != 0, (i & 4) != 0, (i & 8) != 0,
                    (i & 16) != 0, (i & 32) != 0) == Drachenwache.Abendlage.VORBEI) {
                vorbei++;
            }
        }
        assertEquals(1, vorbei);
    }

    @Test
    @DisplayName("52b-2 Stand aus gegner.yml: vorbei nennt den naechsten Termin, ausserhalb des Fensters fragt er nichts")
    void standAusDerLage() {
        Gegnerwerte w = werte();
        Drachenwache.Abendstand vorbei = Drachenwache.stand(w, SAMSTAG_ABEND, BERLIN,
                a -> new Drachenwache.Abendwissen(false, true, true, false, false));
        assertTrue(vorbei.vorbei());
        assertFalse(vorbei.besiegt());
        assertNull(vorbei.laeuft(), "kein 'Geh ins Ende!' mehr");
        assertEquals(NAECHSTER, Drachenwache.terminText(vorbei.termin(), BERLIN));
        assertEquals(1300L, vorbei.topf());
        Drachenwache.Abendstand besiegt = Drachenwache.stand(w, SAMSTAG_ABEND, BERLIN,
                a -> new Drachenwache.Abendwissen(true, true, true, false, false));
        assertTrue(besiegt.besiegt());
        assertFalse(besiegt.vorbei());
        Drachenwache.Abendstand laeuft = Drachenwache.stand(w, SAMSTAG_ABEND, BERLIN,
                a -> new Drachenwache.Abendwissen(false, true, true, false, true));
        assertNotNull(laeuft.laeuft(), "ein Drache ist da - der Abend laeuft");
        assertFalse(laeuft.vorbei() || laeuft.besiegt());
        Drachenwache.Abendstand spaet = Drachenwache.stand(w, SAMSTAG_SPAET, BERLIN, a -> {
            throw new AssertionError("ausserhalb des Fensters nicht gefragt");
        });
        assertFalse(spaet.vorbei() || spaet.besiegt());
        assertNull(spaet.laeuft());
        // Der B50-Weg (nur "verbraucht") geht durch dieselbe Lage und kennt kein "vorbei".
        assertFalse(Drachenwache.abendstand(w, SAMSTAG_ABEND, BERLIN, a -> false).vorbei());
        assertTrue(Drachenwache.abendstand(w, SAMSTAG_ABEND, BERLIN, a -> true).besiegt());
    }

    // ------------------------------------------------------------ 2. am echten Gegnerbuch

    @Test
    @DisplayName("52b-3 Gegnerbuch: Flucht = laeuft, verfallen + gefallen = vorbei, zweiter Drache = laeuft, nach dem Fenster normal, neustartfest")
    void amBuch() {
        Gegnerwerte w = werte();
        Gegnerwerte.Auftritt au = w.welten().get("end").get("enderdrache");
        Gegnerwerte.Fenster f = au.takt().termin().fenster(SAMSTAG_ABEND, BERLIN,
                au.kampfHoechstensMinuten());
        assertNotNull(f);
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = buch(ablage);
        Instant[] uhr = {SAMSTAG_ABEND};
        Drachenwache dw = wache(w, buch, uhr);
        World ende = proxy(World.class);
        assertNotNull(dw.abendstand().laeuft());
        // Der Drache lebt (der Takt merkt ihn), ein Kampf belegt den Platz.
        Drachenwache.merkeDrache(buch, "end", "enderdrache", SAMSTAG_ABEND, f.ende());
        dw.merkeDrachenDa("end", true, f.ende());
        UUID flucht = buch.beginne("end", "enderdrache", Gegnerablage.Weg.UEBERNAHME, null, 0L,
                SAMSTAG_ABEND);
        assertTrue(buch.belege(flucht, au, SAMSTAG_ABEND, BERLIN));
        assertFalse(dw.abendstand().vorbei());
        // Alle fliehen: Rueckzug, der Platz ist frei, der Drache entladen (der Takt sieht
        // keinen) - er lebt aber noch: KEIN "vorbei".
        assertTrue(buch.rueckzug(flucht));
        dw.merkeDrachenDa("end", false, f.ende());
        Drachenwache.Abendstand nachFlucht = dw.abendstand();
        assertNotNull(nachFlucht.laeuft(), "nach einer Flucht laeuft der Abend weiter");
        assertFalse(nachFlucht.vorbei());
        // Neuer Kampf, Sieg unter 70 %: VERFALLEN, dann Phase DYING (Reihenfolge wie
        // beimPhasenwechsel: erst siegOhneTod, dann der Merker).
        dw.merkeDrachenDa("end", true, f.ende());
        uhr[0] = SAMSTAG_ABEND.plusSeconds(300);
        UUID kampf = buch.beginne("end", "enderdrache", Gegnerablage.Weg.UEBERNAHME, null, 0L,
                uhr[0]);
        assertTrue(buch.belege(kampf, au, uhr[0], BERLIN));
        assertTrue(buch.sieg(kampf, List.of(), Gegnerablage.Stand.VERFALLEN));
        assertEquals(Gegnerbuch.Platzstand.FREI, buch.platz(au, uhr[0], BERLIN),
                "verfallen verbraucht den Platz nicht");
        dw.merkeGefallen(ende);
        assertTrue(Drachenwache.schonGefallen(buch, "end", "enderdrache", uhr[0]));
        Drachenwache.Abendstand vorbei = dw.abendstand();
        assertTrue(vorbei.vorbei(), "der Sterbende zaehlt nicht mehr als Drache");
        assertFalse(vorbei.besiegt());
        assertNull(vorbei.laeuft());
        assertEquals(NAECHSTER, Drachenwache.terminText(vorbei.termin(), BERLIN));
        assertTrue(dw.heuteVorbei());
        assertFalse(dw.heuteBesiegt());
        assertEquals(NAECHSTER, dw.terminZeile());
        // Der Takt sieht den Sterbenden bzw. keinen mehr: vorbei bleibt.
        dw.merkeDrachenDa("end", false, f.ende());
        assertTrue(dw.heuteVorbei());
        // Ein zweiter Drache (Ritual) oder ein Kampf: laeuft wieder.
        dw.merkeDrachenDa("end", true, f.ende());
        assertNotNull(dw.abendstand().laeuft());
        assertFalse(dw.heuteVorbei());
        dw.merkeDrachenDa("end", false, f.ende());
        UUID zweiter = buch.beginne("end", "enderdrache", Gegnerablage.Weg.UEBERNAHME, null, 0L,
                uhr[0]);
        assertTrue(buch.belege(zweiter, au, uhr[0], BERLIN));
        assertFalse(dw.heuteVorbei(), "ein Kampf haelt den Platz - laeuft");
        buch.gibPlatzFrei(zweiter);
        assertTrue(dw.heuteVorbei());
        // Neustart im Fenster: der Merker steht in der Ablage (wie #geweckt).
        Drachenwache neu = wache(w, buch(ablage), uhr);
        assertTrue(neu.heuteVorbei(), "neustartfest");
        // Nach dem Fenster: wieder die normale Zeile.
        uhr[0] = SAMSTAG_SPAET;
        Drachenwache.Abendstand spaet = dw.abendstand();
        assertFalse(spaet.vorbei() || spaet.besiegt());
        assertNull(spaet.laeuft());
        assertEquals(NAECHSTER, Drachenwache.terminText(spaet.termin(), BERLIN));
        // Ausserhalb des Fensters merkt DYING nichts (Vanilla-Drache).
        SpeicherGegner leer = new SpeicherGegner();
        Gegnerbuch buch2 = buch(leer);
        wache(w, buch2, uhr).merkeGefallen(ende);
        assertTrue(leer.abklingzeiten().isEmpty(), String.valueOf(leer.abklingzeiten()));
    }

    @Test
    @DisplayName("52b-4 Gegnerbuch: der gueltige Sieg bleibt 'besiegt', auch mit dem Merker")
    void gueltigerSieg() {
        Gegnerwerte w = werte();
        Gegnerwerte.Auftritt au = w.welten().get("end").get("enderdrache");
        Gegnerwerte.Fenster f = au.takt().termin().fenster(SAMSTAG_ABEND, BERLIN,
                au.kampfHoechstensMinuten());
        Gegnerbuch buch = buch(new SpeicherGegner());
        Instant[] uhr = {SAMSTAG_ABEND};
        Drachenwache dw = wache(w, buch, uhr);
        Drachenwache.merkeDrache(buch, "end", "enderdrache", SAMSTAG_ABEND, f.ende());
        UUID kampf = buch.beginne("end", "enderdrache", Gegnerablage.Weg.UEBERNAHME, null, 0L,
                SAMSTAG_ABEND);
        assertTrue(buch.belege(kampf, au, SAMSTAG_ABEND, BERLIN));
        assertTrue(buch.verbrauchePlatz(kampf, SAMSTAG_ABEND.plusSeconds(60), BERLIN));
        assertTrue(buch.sieg(kampf, List.of(), Gegnerablage.Stand.SIEG));
        dw.merkeGefallen(proxy(World.class));
        assertTrue(dw.heuteBesiegt());
        assertFalse(dw.heuteVorbei(), "VERBRAUCHT geht vor");
    }

    // ------------------------------------------------------------ 3. dieselbe Frage

    @Test
    @DisplayName("52b-5 /termine und Drachenwartin fragen dieselbe Lage der Drachenwache")
    void dieselbeFrage() {
        Gegnerwerte w = werte();
        Gegnerwerte.Auftritt au = w.welten().get("end").get("enderdrache");
        Gegnerwerte.Fenster f = au.takt().termin().fenster(SAMSTAG_ABEND, BERLIN,
                au.kampfHoechstensMinuten());
        Gegnerbuch buch = buch(new SpeicherGegner());
        Instant[] uhr = {SAMSTAG_ABEND};
        Drachenwache dw = wache(w, buch, uhr);
        Drachenwache.merkeDrache(buch, "end", "enderdrache", SAMSTAG_ABEND, f.ende());
        dw.merkeGefallen(proxy(World.class));
        // Verdrahtet wie im Plugin.
        TerminBefehle befehle = new TerminBefehle(null, Sprachprobe.spracheAusDemJar(), null,
                null, null, null, null, null);
        befehle.gibDrachenabend(dw::terminZeile);
        befehle.gibDrachenBesiegt(dw::heuteBesiegt);
        befehle.gibDrachenVorbei(dw::heuteVorbei);
        Drachenabendseite seite = new Drachenabendseite(dw::abendstand, () -> BERLIN,
                b -> b + " Mark");
        String zeile = klar(befehle.drachenabendZeilen().get(0));
        assertEquals("Drachenabend - heute vorbei: der Drache ist gefallen, der Topf verfallen."
                + " Naechster Drachenabend " + NAECHSTER + ", im Ende.", zeile);
        Menuetafel.Eintrag termin = seite.seite(Drachenabendseite.START)
                .imFach(Drachenabendseite.TERMIN).orElseThrow();
        assertSame(GegnerSatz.DRACHE_MENUE_VORBEI_ERKLAERUNG, termin.erklaerung());
        assertEquals(NAECHSTER, termin.einsatz().werte().get("termin"));
        // Der Knopf der Wartin nennt wie bei "besiegt" den naechsten Termin.
        Menuetafel start = seite.mitKnopf(new Menuetafel(DrachenSatz.MENUE_TITEL, 1,
                List.of()));
        Menuetafel.Eintrag knopf = start.imFach(13).orElseThrow();
        assertSame(GegnerSatz.DRACHE_MENUE_KNOPF_ERKLAERUNG, knopf.erklaerung());
        assertEquals(NAECHSTER, knopf.einsatz().werte().get("termin"));
        // Ein Drache ist wieder da: BEIDE zeigen "laeuft".
        dw.merkeDrachenDa("end", true, f.ende());
        String laeuft = klar(befehle.drachenabendZeilen().get(0));
        assertFalse(laeuft.contains("vorbei"), laeuft);
        assertTrue(laeuft.contains("Jede Woche"), laeuft);
        assertSame(GegnerSatz.DRACHE_MENUE_LAEUFT_ERKLAERUNG, seite.seite(
                Drachenabendseite.START).imFach(Drachenabendseite.TERMIN).orElseThrow()
                .erklaerung());
        // Eine Stoerung heisst: die alte Zeile.
        dw.merkeDrachenDa("end", false, f.ende());
        befehle.gibDrachenVorbei(() -> {
            throw new IllegalStateException("gestoert");
        });
        assertFalse(klar(befehle.drachenabendZeilen().get(0)).contains("vorbei"));
        // Im Plugin: beide Haken an DERSELBEN Drachenwache; heuteVorbei fragt abendstand().
        String plugin = quelle("FreimarkenPlugin.java");
        assertTrue(plugin.contains("terminBefehle.gibDrachenVorbei(dw::heuteVorbei);"));
        assertTrue(plugin.contains("new Drachenabendseite(dw::abendstand,"));
        String dwq = quelle("Drachenwache.java");
        assertTrue(rumpf(dwq, "boolean heuteVorbei() {", "}").contains("abendstand()"));
        String stand = rumpf(dwq, "Abendstand abendstand() {", "String terminZeile()");
        assertTrue(stand.contains("stand(werte.get(), nun, z,"), stand);
        assertTrue(stand.contains("schonGefallen(buch, a.welt(), a.art(), nun)"), stand);
        assertTrue(stand.contains("buch.platz(a, nun, z) == Gegnerbuch.Platzstand.BELEGT"),
                stand);
        assertTrue(stand.contains("drachenDa(a.welt(), nun)"), stand);
        assertFalse(stand.contains("Bukkit") || stand.contains("getEnderDragon"),
                "die Anzeige fragt die Welt nicht");
    }

    @Test
    @DisplayName("52b-6 Merker: DYING merkt nach siegOhneTod, der Takt merkt kampffaehigen Drachen oder Weckablauf")
    void merkerVerdrahtet() {
        String dwq = quelle("Drachenwache.java");
        String phase = rumpf(dwq, "public void beimPhasenwechsel(", "List<String> bericht()");
        int sieg = phase.indexOf("gegnerwache.siegOhneTod(ereignis.getEntity());");
        int merk = phase.indexOf("merkeGefallen(ereignis.getEntity().getWorld());");
        assertTrue(sieg > 0 && merk > sieg, phase);
        String takt = rumpf(dwq, "private void taktWelt(", "private static boolean"
                + " spielerImKampfgebiet(");
        int da = takt.indexOf("merkeDrachenDa(name,");
        assertTrue(da > 0, takt);
        assertTrue(takt.contains("getPhase() != EnderDragon.Phase.DYING"), takt);
        assertTrue(takt.contains("kampf.getRespawnPhase() != DragonBattle.RespawnPhase.NONE,"
                + " fenster.ende());"), takt);
        assertTrue(da > takt.indexOf("if (kampf == null || fenster == null) {"),
                "nur im Fenster");
        // Der Merker liegt neben #geweckt im Gegnerbuch (Abklingzeile bis Fensterende).
        assertEquals("enderdrache#gefallen", Drachenwache.gefallen("enderdrache"));
        assertTrue(Drachenwache.gefallen("enderdrache").length() <= 64,
                "gegner_abklingzeit.art VARCHAR(64)");
    }
}
