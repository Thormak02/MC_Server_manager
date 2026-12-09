package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsangabe;
import de.freimarken.kern.Berufsstufenbuch;
import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Buchung;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.SpeicherBerufe;
import de.freimarken.kern.SpeicherBerufsstufen;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Meisterbuch am Zunftmeister [08.12.2026, J1-Rest] - Seiten, Merken, genau eine Buchung. */
class MeisterbuchTest {

    private static final Instant T0 = Instant.parse("2026-12-08T10:00:00Z");
    /** Eigene Zahlen - die Probe haengt nicht an der Vorgabe. */
    private static final Berufsstufenwerte WERTE = new Berufsstufenwerte(true, List.of(
            new Berufsstufenwerte.Stufe(1, "geselle", 100L, 5),
            new Berufsstufenwerte.Stufe(2, "meister", 300L, 10),
            new Berufsstufenwerte.Stufe(3, "altmeister", 700L, 15)));
    private static final Berufsverzeichnis VERZEICHNIS = Berufsverzeichnis.ausAngaben(List.of(
            new Berufsangabe("bergmann", null), new Berufsangabe("steinmetz", "bergmann"),
            new Berufsangabe("fischer", null)));
    private static final UUID CARA = Spielerprobe.kennungAus(7);

    private final SpeicherKasse kasse = new SpeicherKasse(10_000L);
    private final SpeicherBerufe berufsablage = new SpeicherBerufe();
    private final Berufsstufenbuch stufen = new Berufsstufenbuch(new SpeicherBerufsstufen(),
            kasse, new Speicherzug(), () -> WERTE, () -> T0);
    private final BerufeBefehle befehle = new BerufeBefehle(berufsablage, VERZEICHNIS,
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitStartguthaben(10_000L)), kasse,
            Clock.fixed(T0, ZoneOffset.UTC), Logger.getLogger(MeisterbuchTest.class.getName()),
            Sprachprobe.spracheAusDemJar(), new Speicherzug(), stufen);

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private long buchungen() {
        return kasse.verlauf(CARA, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.BERUFSSTUFE).count();
    }

    private static Figurmenue.Meisterberuf beruf(int stufe) {
        return new Figurmenue.Meisterberuf("bergmann", "Bergmann", stufe, "-", 0, List.of(
                new Figurmenue.Meisterstufe(1, "Geselle", "100", 5, "Erzspuersinn"),
                new Figurmenue.Meisterstufe(2, "Meister", "300", 10, null),
                new Figurmenue.Meisterstufe(3, "Altmeister", "700", 15, "Grubenlicht")));
    }

    @Test
    @DisplayName("Stufenname aus der Sprachdatei, ohne Zeile der Config-Name; ohne Zeile keine"
            + " Faehigkeit")
    void stufennameRueckfall() throws Exception {
        // Config-Namen, die die Sprachdatei NICHT sagt: "Geselle" kann nur aus der Datei
        // kommen, "Grossmeister" nur aus dem Rueckfall (beruf.stufe.name.4 fehlt).
        Berufsstufenwerte eigen = new Berufsstufenwerte(true, List.of(
                new Berufsstufenwerte.Stufe(1, "lehrling", 100L, 5),
                new Berufsstufenwerte.Stufe(2, "meister", 300L, 10),
                new Berufsstufenwerte.Stufe(3, "altmeister", 700L, 15),
                new Berufsstufenwerte.Stufe(4, "grossmeister", 900L, 20)));
        Berufsstufenbuch vier = new Berufsstufenbuch(new SpeicherBerufsstufen(), kasse,
                new Speicherzug(), () -> eigen, () -> T0);
        BerufeBefehle bb = new BerufeBefehle(berufsablage, VERZEICHNIS,
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitStartguthaben(10_000L)),
                kasse, Clock.fixed(T0, ZoneOffset.UTC),
                Logger.getLogger(MeisterbuchTest.class.getName()),
                Sprachprobe.spracheAusDemJar(), new Speicherzug(), vier);
        Befehlsprobe baum = new Befehlsprobe(List.of(bb.beruf()));
        assertEquals(1, baum.tippe("beruf waehlen bergmann", new Spielerprobe("Cara", CARA,
                BerufeBefehle.RECHT, BerufeBefehle.RECHT_STUFE)));
        Figurmenue.Meisterberuf b = bb.meisterlage(CARA, "Z").berufe().get(0);
        assertEquals("Geselle", b.stufen().get(0).name());
        assertEquals("Grossmeister", b.stufen().get(3).name());
        assertNull(b.stufen().get(3).faehigkeit());
    }

    @Test
    @DisplayName("Lage: Stufennamen und Faehigkeiten aus der Sprachdatei, auch die dritte")
    void lageAusDerSprachdatei() throws Exception {
        Befehlsprobe baum = new Befehlsprobe(List.of(befehle.beruf()));
        Spielerprobe cara = new Spielerprobe("Cara", CARA, BerufeBefehle.RECHT,
                BerufeBefehle.RECHT_STUFE);
        assertEquals(1, baum.tippe("beruf waehlen bergmann", cara));
        Figurmenue.Meisterlage lage = befehle.meisterlage(CARA, "Zunftmeister Albrecht");
        assertEquals(1, lage.berufe().size());
        Figurmenue.Meisterberuf b = lage.berufe().get(0);
        assertEquals("bergmann", b.schluessel());
        assertEquals("-", b.stufenname());
        assertEquals("Geselle", b.stufen().get(0).name());
        assertEquals("Altmeister", b.stufen().get(2).name());
        assertEquals(15, b.stufen().get(2).lohn());
        assertTrue(b.stufen().get(0).faehigkeit().startsWith("Erzspuersinn"),
                b.stufen().get(0).faehigkeit());
        assertTrue(b.stufen().get(2).faehigkeit().startsWith("Grubenlicht"),
                b.stufen().get(2).faehigkeit());
    }

    @Test
    @DisplayName("Ja tippt GENAU den Kaufbefehl; doppelt bestaetigt bucht genau einmal")
    void jaBuchtGenauEinmal() throws Exception {
        Befehlsprobe baum = new Befehlsprobe(List.of(befehle.beruf()));
        Spielerprobe cara = new Spielerprobe("Cara", CARA, BerufeBefehle.RECHT,
                BerufeBefehle.RECHT_STUFE);
        assertEquals(1, baum.tippe("beruf waehlen bergmann", cara));
        Figurmenue.Meisterlage lage = befehle.meisterlage(CARA, "Zunftmeister Albrecht");
        Menuetafel ja = Figurmenue.stufeJa(lage, "bergmann");
        assertEquals(new Menuetafel.Ziel.Befehl("beruf stufe kaufen bergmann bestaetigen"),
                ja.imFach(Schmiedmenue.FACH_JA).orElseThrow().ziel());
        // Ohne Merken findet das Ja kein Angebot und bucht nichts.
        assertFalse(befehle.hatAngebot(CARA));
        assertTrue(befehle.frageStufe(CARA, "bergmann").isEmpty());
        assertTrue(befehle.hatAngebot(CARA));
        assertEquals(1, baum.tippe("beruf stufe kaufen bergmann bestaetigen", cara));
        assertEquals(1, baum.tippe("beruf stufe kaufen bergmann bestaetigen", cara));
        assertEquals(1L, buchungen());
        assertEquals(1, stufen.stufen(CARA).get("bergmann"));
        assertEquals(100L, kasse.verlauf(CARA, 100).stream()
                .filter(x -> x.grund() == Buchungsgrund.BERUFSSTUFE)
                .mapToLong(Buchung::betragsgroesse).sum());
    }

    @Test
    @DisplayName("Lesepult und Aushang: Orte aus der Welt; Tafel Kopf, je Stufe, Fuss")
    void pultUndAushang() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration y =
                new org.bukkit.configuration.file.YamlConfiguration();
        y.loadFromString("berufsstufen:" + System.lineSeparator()
                + "  welt: altfurt" + System.lineSeparator()
                + "  meisterbuch: [-28, -54, 46]" + System.lineSeparator()
                + "  aushang: [-28, -52, 46, 180]" + System.lineSeparator());
        Meisterbuchpult.Orte orte = Meisterbuchpult.ausKonfiguration(y);
        assertTrue(orte.klagen().isEmpty(), orte.klagen().toString());
        assertTrue(orte.pult().orElseThrow().liegtAuf(-28, -54, 46));
        assertEquals(180.0F, orte.aushang().orElseThrow().blick());
        assertTrue(Meisterbuchpult.ausKonfiguration(
                new org.bukkit.configuration.file.YamlConfiguration()).pult().isEmpty());
        List<net.kyori.adventure.text.Component> zeilen = Meisteraushang.zeilen(
                Sprachprobe.spracheAusDemJar(), WERTE);
        assertEquals(5, zeilen.size());
        String dritte = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(zeilen.get(3));
        assertTrue(dritte.contains("Altmeister") && dritte.contains("700")
                && dritte.contains("+15 %"), dritte);
    }

    @Test
    @DisplayName("Absage beim Fragen: kein Grundberuf gehalten - nichts gemerkt")
    void absageMerktNichts() {
        assertFalse(befehle.frageStufe(CARA, "bergmann").isEmpty());
        assertFalse(befehle.hatAngebot(CARA));
    }

    @Test
    @DisplayName("Seiten: Kaufknopf nur mit naechster Stufe; ohne Faehigkeitszeile der Lohnsatz")
    void seiten() {
        Figurmenue.Meisterlage offen = new Figurmenue.Meisterlage("Z", List.of(beruf(1)));
        Menuetafel seite = Figurmenue.berufseite(offen, "bergmann");
        assertEquals(new Menuetafel.Ziel.Seite(Figurmenue.MB_JA + "bergmann"),
                seite.imFach(22).orElseThrow().ziel());
        assertEquals(MenueSatz.MB_STUFE_OHNE, seite.imFach(11).orElseThrow().erklaerung());
        assertEquals(MenueSatz.MB_STUFE_ERKLAERUNG, seite.imFach(12).orElseThrow()
                .erklaerung());
        Figurmenue.Meisterlage voll = new Figurmenue.Meisterlage("Z", List.of(beruf(3)));
        assertTrue(Figurmenue.berufseite(voll, "bergmann").imFach(22).isEmpty());
        assertNull(beruf(3).naechste());
        // Ja zur hoechsten Stufe: zurueck zur Berufsseite, kein Befehl.
        assertEquals(new Menuetafel.Ziel.Nichts(), Figurmenue.stufeJa(voll, "bergmann")
                .imFach(Schmiedmenue.FACH_JA).orElseThrow().ziel());
        assertEquals(new Menuetafel.Ziel.Seite(Figurmenue.MB_BERUF + "bergmann"),
                Figurmenue.meisterbuch(voll).imFach(10).orElseThrow().ziel());
    }
    @Test
    @DisplayName("Kaufort: genau am Radius ja, einen Block weiter nein, andere Welt nein, keiner = ueberall")
    void kaufReichweite() {
        List<Meisterbuchpult.Kaufort> orte = List.of(new Meisterbuchpult.Kaufort("altfurt",
                10, 64, 10));
        assertTrue(Meisterbuchpult.inReichweite(orte, "altfurt", 18.5, 64, 10.5, 8));
        assertFalse(Meisterbuchpult.inReichweite(orte, "altfurt", 19.5, 64, 10.5, 8));
        assertFalse(Meisterbuchpult.inReichweite(orte, "kornmark", 10.5, 64, 10.5, 8));
        assertFalse(Meisterbuchpult.inReichweite(orte, null, 10.5, 64, 10.5, 8));
        assertTrue(Meisterbuchpult.inReichweite(List.of(), "kornmark", 0, 0, 0, 8));
        assertEquals(Meisterbuchpult.VORGABE_KAUF_RADIUS, Meisterbuchpult.ausKonfiguration(
                new org.bukkit.configuration.file.YamlConfiguration()).kaufRadius());
    }
    @Test
    @DisplayName("Kauf aus der Ferne: Absage, Angebot bleibt, nichts gebucht; zurueck beim Meister bucht")
    void kaufNurBeimZunftmeister() throws Exception {
        Befehlsprobe baum = new Befehlsprobe(List.of(befehle.beruf()));
        Spielerprobe cara = new Spielerprobe("Cara", CARA, BerufeBefehle.RECHT,
                BerufeBefehle.RECHT_STUFE);
        assertEquals(1, baum.tippe("beruf waehlen bergmann", cara));
        assertTrue(befehle.frageStufe(CARA, "bergmann").isEmpty());
        boolean[] nah = {false};
        befehle.setzeKaufort(wer -> nah[0]);
        cara.vergessen();
        assertEquals(1, baum.tippe("beruf stufe kaufen bergmann bestaetigen", cara));
        assertEquals(0L, buchungen());
        assertTrue(befehle.hatAngebot(CARA), "das Angebot bleibt stehen");
        assertTrue(String.join(" ", cara.chatBild()).contains("Zunftmeister"),
                cara.chatBild().toString());
        assertEquals(1, baum.tippe("beruf stufe", cara), "der Stand geht ueberall");
        nah[0] = true;
        assertEquals(1, baum.tippe("beruf stufe kaufen bergmann bestaetigen", cara));
        assertEquals(1L, buchungen());
    }
}
