package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.SpeicherGedenken;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.StringReader;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Gutachten 5 Befund 0 [09.12.2026, D14]: Plaetze und Sockel aus EINER Quelle - nur mit
 * lesbarem Ort. Der kaputte Platz steht jeweils ZUERST, sonst naehme die Freigabe den guten
 * auch ohne Riegel (Lehre gegenbeispiel-muss-ankommen).
 */
class GedenkBahnDOrteTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    private static final long TAFEL = 40_000L;
    private static final long STATUE = 600_000L;

    private SpeicherKasse kasse;
    private SpeicherGedenken ablage;
    private AtomicReference<Gedenkwerte> werte;
    private Gedenkbuch buch;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        ablage = new SpeicherGedenken();
        werte = new AtomicReference<>();
        buch = new Gedenkbuch(ablage, werte::get, kasse, new Speicherzug());
    }

    private static YamlConfiguration yaml(String text) {
        return YamlConfiguration.loadConfiguration(new StringReader(text));
    }

    private static final String DATEI = """
            gedenken:
              welt: altfurt
              tafeln:
                t1: [1, 2]
                t2: [1, 2, 3, 90]
              sockel:
                s1: { ort: [8, -51, -79], drehung: 45, inschrift: [8, -52, -77, 0] }
                s2: { ort: [8, -51], drehung: 180, inschrift: [8, -52, -77, 0] }
                s3: { ort: [8, -51, -79], drehung: 180 }
                s4: { ort: [17, -51, -72], drehung: 0, inschrift: [17, -52, -74, 180] }
            """;

    /** Was eine Seite als "frei" zeigt - der Knopf "Stiften" des Spendenverwalters. */
    private String freiAufDerSeite() {
        Gedenkseiten seiten = new Gedenkseiten(buch, Sprachprobe.spracheAusDemJar(), null,
                null, null, () -> true, () -> true, wer -> "Anna", () -> T0, null);
        return seiten.knoepfe(false).get(0).einsatz().werte().get("frei");
    }

    @Test
    @DisplayName("31na-42 - Tafelplatz ohne lesbaren Ort: faellt aus den Plaetzen, Freigabe nie"
            + " dorthin, frei zaehlt 1")
    void tafelOhneOrt() {
        Gedenkliste.Ergebnis liste = Gedenkliste.ausKonfiguration(yaml(DATEI));
        assertEquals(List.of("t2"), liste.werte().plaetze());
        assertTrue(liste.klagen().contains("gedenken.tafeln.t1 ist [1, 2] - erwartet wird"
                + " [x, y, z, blick]. Kein Aushang."), liste.klagen().toString());
        Gedenkliste.Tafelorte orte = Gedenkliste.tafelorte(yaml(DATEI), new java.util.ArrayList<>(),
                new java.util.ArrayList<>());
        assertEquals(liste.werte().plaetze(), List.copyOf(orte.orte().keySet()));
        werte.set(new Gedenkwerte(true, TAFEL, true, false, liste.werte().plaetze()));
        assertEquals("1", freiAufDerSeite());
        kasse.gutschreiben(ANNA, TAFEL, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long nr = buch.stifte(ANNA, "Von Anna", TAFEL, T0).eintrag().orElseThrow().id();
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, buch.freigeben(nr, TEAM, T0).bescheid());
        assertEquals("t2", ablage.lies(nr).orElseThrow().platz());
        assertEquals("0", freiAufDerSeite());
    }

    @Test
    @DisplayName("31na-43 - Sockel nur mit lesbarem ort, drehung 0|90|180|270 und inschrift;"
            + " Freigabe nie auf einen kaputten, frei zaehlt 1")
    void sockelOhneOrt() {
        Gedenkliste.Ergebnis liste = Gedenkliste.ausKonfiguration(yaml(DATEI));
        assertEquals(List.of("s4"), liste.werte().sockel());
        assertTrue(liste.klagen().contains("gedenken.sockel.s1.drehung ist 45 - erwartet wird"
                + " 0, 90, 180 oder 270. Der Sockel faellt weg."), liste.klagen().toString());
        assertTrue(liste.klagen().contains("gedenken.sockel.s2.ort ist keine Liste aus DREI"
                + " Zahlen ([8, -51]) - die Stelle wird uebersprungen."),
                liste.klagen().toString());
        assertTrue(liste.klagen().contains("gedenken.sockel.s3.inschrift fehlt - erwartet wird"
                + " [x, y, z, blick]. Der Sockel faellt weg."), liste.klagen().toString());
        assertEquals(4, liste.klagen().size(), liste.klagen().toString());
        Gedenkliste.Tafelorte orte = Gedenkliste.tafelorte(yaml(DATEI), new java.util.ArrayList<>(),
                new java.util.ArrayList<>());
        assertEquals(List.of("s4"), List.copyOf(orte.sockel().keySet()));
        Gedenkliste.Sockelort s4 = orte.sockel().get("s4");
        assertEquals(List.of(17, -51, -72, 0, 17, -52, -74), List.of(s4.x(), s4.y(), s4.z(),
                s4.drehung(), s4.inschrift().x(), s4.inschrift().y(), s4.inschrift().z()));
        werte.set(new Gedenkwerte(true, TAFEL, true, false, List.of(), STATUE,
                liste.werte().sockel(), List.of("statue_wilhelm_seefahrer")));
        assertEquals(1, buch.frei(Gedenkwerte.STATUE));
        kasse.gutschreiben(ANNA, STATUE, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long nr = buch.stifteStatue(ANNA, "statue_wilhelm_seefahrer", "", STATUE, T0)
                .eintrag().orElseThrow().id();
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, buch.freigeben(nr, TEAM, T0).bescheid());
        assertEquals("s4", ablage.lies(nr).orElseThrow().platz());
        assertEquals(0, buch.frei(Gedenkwerte.STATUE));
    }

    @Test
    @DisplayName("31na-44 - Neuladen behaelt Tafelplaetze UND Sockel vom Start, ohne Zeile")
    void neuladenBehaeltSockel() {
        Gedenkwerte alt = Gedenkliste.ausKonfiguration(yaml(DATEI)).werte();
        Gedenkwerte neu = Gedenkliste.ausKonfiguration(yaml("""
                gedenken:
                  tafel-preis: 50000
                """)).werte().mitBauseite(alt);
        assertEquals(List.of("t2"), neu.plaetze());
        assertEquals(List.of("s4"), neu.sockel());
        assertEquals(List.of(), Gedenkliste.neuladezeilen(alt, neu));
    }

    @Test
    @DisplayName("31na-45 - Stehender Eintrag auf verschwundenem Platz: Klage beim Start, frei"
            + " zaehlt ihn nicht")
    void verwaisterEintrag() {
        werte.set(new Gedenkwerte(true, TAFEL, true, false, List.of("t1", "t2")));
        kasse.gutschreiben(ANNA, TAFEL, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long nr = buch.stifte(ANNA, "Von Anna", TAFEL, T0).eintrag().orElseThrow().id();
        buch.freigeben(nr, TEAM, T0);
        assertEquals("t1", ablage.lies(nr).orElseThrow().platz());
        // Die Bauseite nennt t1 nicht mehr (kaputter Ort nach dem Einspielen).
        werte.set(new Gedenkwerte(true, TAFEL, true, false, List.of("t2")));
        assertEquals("1", freiAufDerSeite());
        assertEquals(List.of("Gedenken: Nr. " + nr + " (tafel) steht auf Platz t1, den die"
                        + " Bauseite (gedenken.tafeln / gedenken.sockel) nicht mehr lesbar nennt"
                        + " - er bleibt bezahlt und ist unsichtbar. Das Team entfernt ihn"
                        + " (Erstattung nach gedenken.erstatten-bei-entfernung) oder stellt den"
                        + " Platz wieder her."),
                Gedenkliste.verwaiste(werte.get(), buch.stehende(Gedenkwerte.TAFEL)));
        assertEquals(List.of(), Gedenkliste.verwaiste(new Gedenkwerte(true, TAFEL, true, false,
                List.of("t1")), buch.stehende(Gedenkwerte.TAFEL)));
    }
}
