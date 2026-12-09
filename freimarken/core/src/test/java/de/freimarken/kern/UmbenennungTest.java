package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Umbenennen [J7] - Insel, Laden, Freistadt an EINER Stelle. */
class UmbenennungTest {

    private static final Clock UHR = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"),
            ZoneOffset.UTC);
    private static final String INSELWELT = "minecraft:hafenwerder";
    private static final String STADTWELT = "minecraft:freistadt";

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();

    private SpeicherLager lager;
    private SpeicherKasse kasse;
    private Wirtschaftsstand stand;
    private Umbenennung umbenennung;

    @BeforeEach
    void vorher() {
        lager = new SpeicherLager();
        kasse = new SpeicherKasse(100_000L, UHR);
        // Die Probe setzt ihre Zahlen selbst - eine Preisaenderung der Vorgabe bricht sie nicht.
        stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitUmbenennen(
                new Umbenennwerte(10_000L, 5_000L, 25_000L, 32)));
        merker = new SpeicherNamensmerker();
        umbenennung = new Umbenennung(kasse, stand, new Speicherzug(), merker);
    }

    private SpeicherNamensmerker merker;

    private Umbenennung.Ziel insel(Parzelle p) {
        Parzelle frisch = lager.finde(p.welt(), p.x(), p.z()).orElseThrow();
        return new Umbenennung.Ziel(Umbenennung.Was.INSEL, String.valueOf(frisch.id()),
                frisch.eigentuemer(), frisch.name());
    }

    private Umbenennung.Schreiber schreiber(Parzelle p) {
        return (alt, neu) -> lager.umbenennen(p.id(), alt, neu);
    }

    private long umbenennungsBuchungen(UUID wer) {
        return kasse.verlauf(wer, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.UMBENENNUNG).count();
    }

    private String nameVon(Parzelle p) {
        return lager.finde(p.welt(), p.x(), p.z()).orElseThrow().name();
    }

    @Test
    @DisplayName("Der erste Inselname ist frei, jede Aenderung kostet genau einmal")
    void ersterNameFreiDannGenauEinmal() {
        Parzelle p = lager.werderAnlegen(INSELWELT, 1, 1, anna, 0L);
        assertNull(p.name());
        Umbenennung.Entscheid angebot = umbenennung.biete(anna, insel(p), "Nordkap", n -> false);
        assertEquals(Umbenennung.Bescheid.ANGEBOT, angebot.bescheid());
        assertEquals(0L, angebot.preis());
        assertEquals(Umbenennung.Bescheid.UMBENANNT, umbenennung.bestaetige(anna, insel(p),
                "Nordkap", n -> false, schreiber(p)).bescheid());
        assertEquals("nordkap", nameVon(p));
        assertEquals(0L, umbenennungsBuchungen(anna), "der erste Name bucht nichts");
        assertEquals(100_000L, kasse.guthaben(anna));

        Umbenennung.Ziel alt = insel(p);
        assertEquals(10_000L, umbenennung.biete(anna, alt, "suedkap", n -> false).preis());
        assertEquals(Umbenennung.Bescheid.UMBENANNT, umbenennung.bestaetige(anna, alt,
                "suedkap", n -> false, schreiber(p)).bescheid());
        // Doppel-Bestaetigen mit demselben (veralteten) Ziel: das Angebot ist verbraucht.
        assertEquals(Umbenennung.Bescheid.KEIN_ANGEBOT, umbenennung.bestaetige(anna, alt,
                "suedkap", n -> false, schreiber(p)).bescheid());
        assertEquals("suedkap", nameVon(p));
        assertEquals(1L, umbenennungsBuchungen(anna));
        assertEquals(90_000L, kasse.guthaben(anna));
    }

    @Test
    @DisplayName("Ein zweites Angebot mit altem Stand faellt am Riegel - keine Buchung")
    void riegelAufDenAltenNamen() {
        Parzelle p = lager.werderAnlegen(INSELWELT, 1, 1, anna, 0L);
        lager.umbenennen(p.id(), null, "nordkap");
        Umbenennung.Ziel gelesen = insel(p);
        umbenennung.biete(anna, gelesen, "westkap", n -> false);
        // Dazwischen aendert ein zweiter Weg den Namen (Riegelzustand hergestellt).
        assertTrue(lager.umbenennen(p.id(), "nordkap", "ostkap"));
        assertEquals(Umbenennung.Bescheid.KEIN_ANGEBOT, umbenennung.bestaetige(anna, gelesen,
                "westkap", n -> false, schreiber(p)).bescheid());
        assertEquals("ostkap", nameVon(p));
        assertEquals(0L, umbenennungsBuchungen(anna));
    }

    @Test
    @DisplayName("Ein vergebener Name: Absage ohne Buchung, Name unveraendert")
    void nameVergeben() {
        Parzelle a = lager.werderAnlegen(INSELWELT, 1, 1, anna, 0L);
        Parzelle b = lager.werderAnlegen(INSELWELT, 2, 1, bert, 0L);
        lager.umbenennen(a.id(), null, "nordkap");
        lager.umbenennen(b.id(), null, "suedkap");
        Umbenennung.Ziel ziel = insel(b);
        // Das Angebot steht, BEVOR der Name vergeben ist - das Rennen faellt am Riegel.
        assertEquals(Umbenennung.Bescheid.ANGEBOT,
                umbenennung.biete(bert, ziel, "westkap", n -> false).bescheid());
        lager.umbenennen(a.id(), "nordkap", "westkap");
        assertEquals(Umbenennung.Bescheid.NAME_VERGEBEN, umbenennung.bestaetige(bert, ziel,
                "westkap", n -> false, schreiber(b)).bescheid());
        assertEquals("suedkap", nameVon(b));
        assertEquals(0L, umbenennungsBuchungen(bert));
        assertEquals(100_000L, kasse.guthaben(bert));
    }

    @Test
    @DisplayName("Unerlaubte Zeichen und Laengen - auch die eingestellte Hoechstlaenge")
    void namensregel() {
        Parzelle p = lager.werderAnlegen(INSELWELT, 1, 1, anna, 0L);
        for (String roh : new String[] {"a<b", "nord&kap", "\u00a7cnord", "1nord", "nord_kap",
                "nord.kap", "nord kap"}) {
            assertEquals(Umbenennung.Bescheid.NAME_ZEICHEN,
                    umbenennung.biete(anna, insel(p), roh, n -> false).bescheid(), roh);
        }
        assertEquals(Umbenennung.Bescheid.NAME_LAENGE,
                umbenennung.biete(anna, insel(p), "ab", n -> false).bescheid());
        stand.uebernimm(stand.werte().mitUmbenennen(new Umbenennwerte(10_000L, 5_000L,
                25_000L, 5)));
        assertEquals(Umbenennung.Bescheid.NAME_LAENGE,
                umbenennung.biete(anna, insel(p), "abcdef", n -> false).bescheid());
        assertEquals(Umbenennung.Bescheid.ANGEBOT,
                umbenennung.biete(anna, insel(p), "abcde", n -> false).bescheid());
    }

    @Test
    @DisplayName("Steuerschuld des Besitzers sperrt ein BEZAHLTES Umbenennen [E3]")
    void steuerschuldSperrt() {
        Parzelle p = lager.werderAnlegen(INSELWELT, 1, 1, anna, 0L);
        lager.umbenennen(p.id(), null, "nordkap");
        Umbenennung.Ziel ziel = insel(p);
        long vorher = kasse.guthaben(anna);
        umbenennung.gibSteuersperre(GesperrteSteuer.spieler(anna));
        Umbenennung.Entscheid e = umbenennung.biete(anna, ziel, "suedkap", n -> false);
        assertTrue(e.preis() > 0L, "der Fall ist ein bezahlter");
        assertEquals(Umbenennung.Bescheid.STEUERSCHULD, e.bescheid());
        assertEquals(Umbenennung.Bescheid.STEUERSCHULD, umbenennung.bestaetige(anna, ziel,
                "suedkap", n -> false, schreiber(p)).bescheid());
        assertEquals("nordkap", nameVon(p));
        assertEquals(vorher, kasse.guthaben(anna));
    }

    @Test
    @DisplayName("Fehlt Geld, bleibt der Name; aendert sich der Preis, gibt es ein neues Angebot")
    void zuWenigUndNeuesAngebot() {
        Parzelle p = lager.werderAnlegen(INSELWELT, 1, 1, anna, 0L);
        lager.umbenennen(p.id(), null, "nordkap");
        kasse.abbuchen(anna, 95_000L, Buchungsgrund.WERDER_GEKAUFT);
        Umbenennung.Ziel ziel = insel(p);
        umbenennung.biete(anna, ziel, "suedkap", n -> false);
        assertEquals(Umbenennung.Bescheid.ZU_WENIG_MARK, umbenennung.bestaetige(anna, ziel,
                "suedkap", n -> false, schreiber(p)).bescheid());
        assertEquals("nordkap", nameVon(p), "der Name ist zurueckgesetzt");
        assertEquals(5_000L, kasse.guthaben(anna));

        umbenennung.biete(anna, ziel, "suedkap", n -> false);
        stand.uebernimm(stand.werte().mitUmbenennen(new Umbenennwerte(1_000L, 5_000L,
                25_000L, 32)));
        Umbenennung.Entscheid neu = umbenennung.bestaetige(anna, ziel, "suedkap",
                n -> false, schreiber(p));
        assertEquals(Umbenennung.Bescheid.NEUES_ANGEBOT, neu.bescheid());
        assertEquals(1_000L, neu.preis());
        assertEquals("nordkap", nameVon(p));
        assertEquals(0L, umbenennungsBuchungen(anna));
    }

    @Test
    @DisplayName("Freistadt: kostet immer, zahlt das KONTO des Besitzers, nicht die Stadtkasse")
    void freistadtZahltBesitzer() {
        Parzelle stadt = lager.freistadtAnlegen(STADTWELT, 0, 0, anna, 0L, "altstadt");
        Parzelle insel = lager.werderAnlegen(STADTWELT, 5, 5, bert, 0L);
        lager.umbenennen(insel.id(), null, "seehafen");
        long stadtkasseVorher = kasse.guthaben(stadt.kasse());
        Umbenennung.Ziel ziel = new Umbenennung.Ziel(Umbenennung.Was.FREISTADT,
                String.valueOf(stadt.id()), anna, "altstadt");
        assertEquals(25_000L, umbenennung.biete(anna, ziel, "neustadt", n -> false).preis());
        assertEquals(Umbenennung.Bescheid.UMBENANNT, umbenennung.bestaetige(anna, ziel,
                "neustadt", n -> false, schreiber(stadt)).bescheid());
        assertEquals(75_000L, kasse.guthaben(anna));
        assertEquals(stadtkasseVorher, kasse.guthaben(stadt.kasse()));
        // Was /warp freistadt fragt: nur FREISTADT, mit dem NEUEN Namen - nie die Insel.
        assertEquals(java.util.List.of("neustadt"), lager.besitzIn(STADTWELT, Art.FREISTADT)
                .stream().map(Parzelle::name).toList());
        assertEquals(Umbenennung.Bescheid.NAME_RESERVIERT, umbenennung.biete(anna,
                new Umbenennung.Ziel(Umbenennung.Was.FREISTADT, String.valueOf(stadt.id()),
                        anna, "neustadt"), "kornmark", "kornmark"::equals).bescheid());
    }

    @Test
    @DisplayName("Laden: erster Name frei, ein vergebener Ladenname wird abgewiesen")
    void laden() {
        SpeicherMiete miete = new SpeicherMiete();
        LocalDate heute = LocalDate.of(2026, 12, 8);
        miete.schreibe(new Mietvertrag("halle-1", anna, heute, heute.plusDays(7), 500L, 0L));
        miete.schreibe(new Mietvertrag("halle-2", bert, heute, heute.plusDays(7), 500L, 0L));
        Umbenennung.Ziel a = new Umbenennung.Ziel(Umbenennung.Was.LADEN, "halle-1", anna, null);
        assertEquals(0L, umbenennung.biete(anna, a, "kramladen", n -> false).preis());
        assertEquals(Umbenennung.Bescheid.UMBENANNT, umbenennung.bestaetige(anna, a,
                "kramladen", n -> false, (alt, neu) -> miete.umbenennen("halle-1", anna, alt,
                        neu)).bescheid());
        assertEquals("kramladen", miete.fuerEinheit("halle-1").name());
        // Der Name ueberlebt das Verlaengern (schreibe raeumt und fuegt neu ein).
        assertEquals("kramladen", miete.fuerEinheit("halle-1")
                .bis(heute.plusDays(14)).name());
        Umbenennung.Ziel b = new Umbenennung.Ziel(Umbenennung.Was.LADEN, "halle-2", bert, null);
        umbenennung.biete(bert, b, "kramladen", n -> false);
        assertEquals(Umbenennung.Bescheid.NAME_VERGEBEN, umbenennung.bestaetige(bert, b,
                "kramladen", n -> false, (alt, neu) -> miete.umbenennen("halle-2", bert, alt,
                        neu)).bescheid());
        assertNull(miete.fuerEinheit("halle-2").name());
        // Fremder Laden: der Riegel am Mieter schreibt nichts.
        assertEquals(false, miete.umbenennen("halle-1", bert, "kramladen", "fremd"));
    }

    @Test
    @DisplayName("Laden kuendigen und neu mieten: der naechste Name KOSTET (einmal je Spieler)")
    void kuendigenUndNeuMietenKostet() {
        SpeicherMiete miete = new SpeicherMiete();
        LocalDate heute = LocalDate.of(2026, 12, 8);
        miete.schreibe(new Mietvertrag("halle-1", anna, heute, heute.plusDays(7), 500L, 0L));
        Umbenennung.Ziel a = new Umbenennung.Ziel(Umbenennung.Was.LADEN, "halle-1", anna, null);
        assertEquals(0L, umbenennung.biete(anna, a, "kramladen", n -> false).preis());
        assertEquals(Umbenennung.Bescheid.UMBENANNT, umbenennung.bestaetige(anna, a,
                "kramladen", n -> false, (alt, neu) -> miete.umbenennen("halle-1", anna, alt,
                        neu)).bescheid());
        assertTrue(merker.hatSchon(anna, Umbenennung.Was.LADEN));
        // Kuendigen: die Zeile und der Name verschwinden. Neu mieten: name = null.
        miete.loesche("halle-1");
        miete.schreibe(new Mietvertrag("halle-1", anna, heute, heute.plusDays(7), 500L, 0L));
        assertNull(miete.fuerEinheit("halle-1").name());
        Umbenennung.Ziel neu = new Umbenennung.Ziel(Umbenennung.Was.LADEN, "halle-1", anna,
                null);
        assertEquals(5_000L, umbenennung.biete(anna, neu, "beta", n -> false).preis());
        assertEquals(Umbenennung.Bescheid.UMBENANNT, umbenennung.bestaetige(anna, neu,
                "beta", n -> false, (alt, x) -> miete.umbenennen("halle-1", anna, alt, x))
                .bescheid());
        assertEquals(1L, umbenennungsBuchungen(anna));
        assertEquals(95_000L, kasse.guthaben(anna));
        // Ein anderer Spieler hat seinen ersten Ladennamen weiter frei; die Insel ist eine
        // eigene Art.
        assertEquals(0L, umbenennung.preis(new Umbenennung.Ziel(Umbenennung.Was.LADEN, "x",
                bert, null)));
        assertEquals(0L, umbenennung.preis(new Umbenennung.Ziel(Umbenennung.Was.INSEL, "1",
                anna, null)));
    }

    @Test
    @DisplayName("Insel abgeben und neu nehmen: der Name der neuen Insel KOSTET")
    void neueInselKostet() {
        Parzelle p = lager.werderAnlegen(INSELWELT, 1, 1, anna, 0L);
        umbenennung.biete(anna, insel(p), "nordkap", n -> false);
        assertEquals(Umbenennung.Bescheid.UMBENANNT, umbenennung.bestaetige(anna, insel(p),
                "nordkap", n -> false, schreiber(p)).bescheid());
        Parzelle zweite = lager.werderAnlegen(INSELWELT, 2, 2, anna, 0L);
        assertNull(zweite.name());
        assertEquals(10_000L, umbenennung.biete(anna, insel(zweite), "suedkap", n -> false)
                .preis());
    }

    @Test
    @DisplayName("Merker stumm: GESTOERT, nie ein freier Name")
    void merkerStumm() {
        Umbenennung stumm = new Umbenennung(kasse, stand, new Speicherzug(),
                new Namensmerker() {
                    @Override
                    public boolean hatSchon(UUID spieler, Umbenennung.Was was) {
                        throw new IllegalStateException("Netz weg");
                    }

                    @Override
                    public void merke(UUID spieler, Umbenennung.Was was) {
                        throw new IllegalStateException("Netz weg");
                    }
                });
        Umbenennung.Ziel a = new Umbenennung.Ziel(Umbenennung.Was.LADEN, "halle-1", anna, null);
        assertEquals(Umbenennung.Bescheid.GESTOERT, stumm.biete(anna, a, "kramladen",
                n -> false).bescheid());
    }
}
