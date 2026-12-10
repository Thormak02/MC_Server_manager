package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Auftragsbrett: config auftraege:, Leser und Neuladen [09.12.2026, E8, A10]. */
@DisplayName("Auftragsbrett - config auftraege und Leser (Bahn A)")
class AuftraglisteBahnATest {

    private static final UUID GEBER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static Auftragsliste.Ergebnis lies(String yaml, int handel) {
        return Auftragsliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)), handel);
    }

    @Test
    @DisplayName("31ka-89 - die ausgelieferte config.yml: auftraege ohne Klage, gleich der"
            + " Vorgabe, gegen die ausgelieferte Handelsgebuehr")
    void ausgeliefert() throws Exception {
        YamlConfiguration datei;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
        int handel = datei.getInt("spielerhandel.marktgebuehr-prozent", -1);
        assertEquals(5, handel, "die ausgelieferte Handelsgebuehr");
        var ergebnis = Auftragsliste.ausKonfiguration(datei, handel);
        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(Auftragswerte.VORGABE, ergebnis.werte());
        assertEquals(List.of("Auftragsbrett: an, Gebuehr 5 % (Handel 5 %, die hoehere gilt),"
                + " mindestens 100 Mark, Belohnung ab 100, 14 Tage offen, kein Deckel,"
                + " hoechstens 3 angenommene Dienste je Spieler, fertig binnen 7 Tagen nach"
                + " der Annahme -"
                + " Rechenprobe: der kleinste Auftrag kostet 100 + 100 Mark."),
                ergebnis.bericht());
        assertEquals("", datei.getString("wirtschaft.sprung-bestaetigt.auftrag-gebuehr"));
        assertEquals("", datei.getString("wirtschaft.sprung-bestaetigt.auftrag-belohnung"));
    }

    @Test
    @DisplayName("31ka-90 - 0, -1 und x: je eine Klage, es gilt die Vorgabe (die 0 der"
            + " Belohnung ist bestaetigt und laeuft trotzdem nicht durch)")
    void ausserhalb() {
        var ergebnis = lies("""
                auftraege:
                  an: ja
                  gebuehr-prozent: -1
                  gebuehr-mindestens: x
                  belohnung-mindestens: 0
                  laufzeit-tage: 0
                  hoechstens-offen-je-spieler: -1
                wirtschaft:
                  sprung-bestaetigt:
                    auftrag-belohnung: "100 -> 0"
                """, 0);
        List<String> k = ergebnis.klagen();
        assertEquals(6, k.size(), k.toString());
        assertTrue(k.get(0).startsWith("auftraege.an ist "), k.get(0));
        assertTrue(k.get(1).startsWith("auftraege.gebuehr-prozent ist -1"), k.get(1));
        assertTrue(k.get(2).startsWith("auftraege.gebuehr-mindestens ist keine Zahl"), k.get(2));
        assertTrue(k.get(3).startsWith("auftraege.belohnung-mindestens ist 0 - verworfen."
                + " Erlaubt ist ab 1"), k.get(3));
        assertTrue(k.get(4).startsWith("auftraege.laufzeit-tage ist 0"), k.get(4));
        assertTrue(k.get(5).startsWith("auftraege.hoechstens-offen-je-spieler ist -1"),
                k.get(5));
        assertEquals(Auftragswerte.VORGABE, ergebnis.werte());
    }

    @Test
    @DisplayName("31ka-91 - Sprungschutz: gebuehr-mindestens 0 ohne Bestaetigung Vorgabe,"
            + " mit auftrag-gebuehr \"100 -> 0\" gilt die 0")
    void sprungschutz() {
        var ohne = lies("""
                auftraege:
                  gebuehr-mindestens: 0
                """, 0);
        assertEquals(100L, ohne.werte().gebuehrMindestens());
        assertTrue(ohne.klagen().get(0).contains("wirtschaft.sprung-bestaetigt"
                + ".auftrag-gebuehr"), ohne.klagen().toString());
        var mit = lies("""
                auftraege:
                  gebuehr-mindestens: 0
                  belohnung-mindestens: 1000
                wirtschaft:
                  sprung-bestaetigt:
                    auftrag-gebuehr: "100 -> 0"
                    auftrag-belohnung: "100 -> 1000"
                """, 0);
        assertEquals(List.of(), mit.klagen());
        assertEquals(0L, mit.werte().gebuehrMindestens());
        assertEquals(1000L, mit.werte().belohnungMindestens());
    }

    @Test
    @DisplayName("31ka-92 - Gebuehr unter der Handelsgebuehr: der Leser KLAGT und behaelt den"
            + " eigenen Satz, das Buch nimmt je Aufruf die hoehere - auch nach einem"
            + " Neuladen von spielerhandel allein")
    void hoehereGiltImBuch() {
        var ergebnis = lies("""
                auftraege:
                  gebuehr-prozent: 3
                  gebuehr-mindestens: 0
                wirtschaft:
                  sprung-bestaetigt:
                    auftrag-gebuehr: "100 -> 0"
                """, 10);
        assertEquals(1, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).startsWith("auftraege.gebuehr-prozent ist 3 und"
                + " liegt unter spielerhandel.marktgebuehr-prozent (10)"),
                ergebnis.klagen().get(0));
        assertEquals(3, ergebnis.werte().gebuehrProzent(), "der Leser rechnet kein Maximum");
        AtomicInteger handel = new AtomicInteger(10);
        Auftragsbuch buch = new Auftragsbuch(new SpeicherAuftraege(), new SpeicherKasse(0L),
                new Treuhand(new SpeicherKasse(0L)), new Speicherzug(), ergebnis::werte,
                handel::get, () -> Instant.parse("2026-12-09T20:00:00Z"));
        assertEquals(1_000L, buch.gebuehr(10_000L), "10 % Handel schlaegt 3 %");
        handel.set(2);
        assertEquals(300L, buch.gebuehr(10_000L), "Handel neu geladen: jetzt gilt 3 %");
        assertTrue(lies("auftraege:\n  gebuehr-prozent: 5\n", 5).klagen().isEmpty(),
                "gleich ist keine Klage");
    }

    @Test
    @DisplayName("31ka-93 - an: false: die Liste zeigt \"geschlossen\" statt Einstellen, der"
            + " Klick sagt AUS; Liefern geht weiter")
    void geschlossen() {
        AtomicReference<Auftragswerte> werte = new AtomicReference<>(Auftragswerte.VORGABE);
        SpeicherKasse kasse = new SpeicherKasse(10_000L);
        Auftragsbuch buch = new Auftragsbuch(new SpeicherAuftraege(), kasse,
                new Treuhand(new SpeicherKasse(0L)), new Speicherzug(), werte::get, () -> 0,
                () -> Instant.parse("2026-12-09T20:00:00Z"));
        Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
                () -> Instant.parse("2026-12-09T20:00:00Z"), b -> b + " M",
                muster -> new Auftragmenue.Bild("Weizen", "wheat"), (wer, satz, e) -> true,
                k -> { });
        Auftrag a = buch.einstellen(GEBER, "muster", 10, 1_000L, "").auftrag();
        assertEquals(AuftragSatz.EINSTELLEN_NAME,
                menue.liste(GEBER, "K", 0).imFach(29).orElseThrow().name());

        werte.set(lies("auftraege:\n  an: false\n", 0).werte());
        assertFalse(menue.einstellbar());
        var fach = menue.liste(GEBER, "K", 0).imFach(29).orElseThrow();
        assertEquals(AuftragSatz.GESCHLOSSEN_NAME, fach.name());
        assertEquals(AuftragSatz.AUS, fach.erklaerung());
        List<String> gesagt = new ArrayList<>();
        var tafel = menue.seite(GEBER, "K", Auftragmenue.EINSTELLEN, () -> true, null,
                (satz, e) -> gesagt.add(satz.toString()));
        assertEquals(List.of("AUS"), gesagt);
        assertEquals(AuftragSatz.GESCHLOSSEN_NAME, tafel.imFach(29).orElseThrow().name());
        assertEquals(Auftragsbuch.Bescheid.AUS,
                buch.einstellen(GEBER, "muster", 1, 1_000L, "").bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.liefern(BERT, a.id(), "muster", 10).bescheid(), "Liefern geht weiter");
        assertEquals(11_000L, kasse.guthaben(BERT), "die Belohnung kam an");
    }

    @Test
    @DisplayName("31ka-94 - Neuladezeile je Pfad; Klagen und Fehlt-Zeilen kommen in die"
            + " Antwort; Start liest auftraege")
    void neuladen() {
        Auftragswerte v = Auftragswerte.VORGABE;
        assertEquals(List.of(), Auftragsliste.neuladezeilen(v, v));
        assertEquals(List.of(), Auftragsliste.neuladezeilen(null, v));
        assertEquals(List.of("auftraege.an: true -> false",
                        "auftraege.gebuehr-prozent: 5 -> 7",
                        "auftraege.gebuehr-mindestens: 100 -> 150",
                        "auftraege.belohnung-mindestens: 100 -> 120",
                        "auftraege.laufzeit-tage: 14 -> 7",
                        "auftraege.hoechstens-offen-je-spieler: 0 -> 3"),
                Auftragsliste.neuladezeilen(v,
                        new Auftragswerte(false, 7, 150L, 120L, 7, 3, 3, 3, 7)));
        String neu = koerper("private List<String> uebernimmBahnA(");
        assertTrue(neu.contains("Auftragsliste.neuladezeilen(auftragswerte, auftraege.werte())")
                && neu.indexOf("Auftragsliste.neuladezeilen(")
                < neu.indexOf("auftragswerte = auftraege.werte();")
                && neu.contains("leserzeilen(wappen.klagen(), wappen.bericht())")
                && neu.contains("leserzeilen(auftraege.klagen(), auftraege.bericht())")
                && neu.contains("return zeilen;"), neu);
        String zeilen = koerper("private static List<String> leserzeilen(");
        assertTrue(zeilen.contains("klagen.forEach(k -> zeilen.add(\"Klage: \" + k));")
                && zeilen.contains("steht nicht in deiner config.yml"), zeilen);
        String ein = koerper("private void richteAuftraegeEin(");
        assertTrue(ein.indexOf("auftragswerte = liste.werte();")
                < ein.indexOf("new de.freimarken.kern.Auftragsbuch(")
                && ein.contains("Auftragsliste.ausKonfiguration(getConfig(),"), ein);
    }

    private static String koerper(String kopf) {
        String roh = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        int anfang = roh.indexOf(kopf);
        assertTrue(anfang >= 0, kopf + " fehlt");
        int ende = roh.indexOf("\n    }\n", anfang);
        return String.join(" ", roh.substring(anfang, ende).split("\\s+"));
    }
}
