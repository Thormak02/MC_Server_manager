package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Kosmetikhaus - jeder Bescheid, und was in jedem Zweig NICHT passiert.
 *
 * <p><b>Die Posten stehen hier und nicht in der Vorgabe</b>: Eine Preisaenderung in der
 * ausgelieferten Datei soll keine dieser Proben brechen. Alle Erwartungen sind Zahlen und
 * Woerter, die hier stehen - keine kommt aus dem geprueften Haus.
 *
 * <p><b>Beide Mitschriften schreiben VOR dem Aufruf</b> - die der Ablage
 * ({@link Kosmetikattrappe}) und die der Kasse darunter. Ein Aufruf, der wirft, steht also
 * auch darin.
 */
@DisplayName("Das Kosmetikhaus")
class KosmetikhausTest {

    private static final UUID ANNA = UUID.nameUUIDFromBytes(
            "anna".getBytes(StandardCharsets.UTF_8));
    private static final UUID BERT = UUID.nameUUIDFromBytes(
            "bert".getBytes(StandardCharsets.UTF_8));

    /** Die Kasse von Annas Freistadt - der Traeger ihres Stadtschmucks. */
    private static final UUID KASSE = UUID.nameUUIDFromBytes(
            "kasse-annastadt".getBytes(StandardCharsets.UTF_8));

    private static final Instant JETZT = Instant.parse("2026-12-02T10:00:00Z");

    /** Zehn taetige Stunden in der Messeinheit - Sekunden. */
    private static final long ZEHN_STUNDEN = 36_000L;

    private static final List<Kosmetikposten> POSTEN = List.of(
            new Kosmetikposten("titel-wanderer", Kosmetikart.TITEL, 2L, Map.of(),
                    new Kosmetikposten.Titel()),
            new Kosmetikposten("titel-baumeister", Kosmetikart.TITEL, 3L,
                    Map.of(Bedingungsart.TAETIGE_STUNDEN, 10L), new Kosmetikposten.Titel()),
            new Kosmetikposten("titel-gratis", Kosmetikart.TITEL, 0L, Map.of(),
                    new Kosmetikposten.Titel()),
            new Kosmetikposten("namensfarbe-gold", Kosmetikart.NAMENSFARBE, 4L, Map.of(),
                    new Kosmetikposten.Namensfarbe("gold")),
            new Kosmetikposten("kartenfarbe-forst", Kosmetikart.KARTENFARBE, 4L,
                    Map.of(Bedingungsart.TAETIGE_STUNDEN, 10L),
                    new Kosmetikposten.Kartenfarbe("#395948")),
            new Kosmetikposten("kartenfarbe-see", Kosmetikart.KARTENFARBE, 4L, Map.of(),
                    new Kosmetikposten.Kartenfarbe("#2b6f9e")),
            // NUR ALS BELOHNUNG [05.12.2026]: Ohne Besitz steht er in keiner Tafel - die
            // uebrigen Proben sehen ihn darum nicht.
            Kosmetikposten.nurAlsBelohnung("titel-fund", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()));

    /**
     * Die Kasse unter der Goldkasse: schreibt VOR dem Buchen mit, und das Abbuchen kann
     * werfen oder nein sagen, waehrend das Lesen weiter den echten Stand nennt.
     */
    private static final class Buchkasse extends Kassenattrappe {

        private final List<String> mitschrift = new ArrayList<>();
        private Throwable abbuchenWirft;
        private boolean abbuchenSagtNein;
        private Runnable beimAbbuchen = () -> { };

        Buchkasse() {
            super(0L);
        }

        /** Wessen Stand gelesen wurde - getrennt von den Buchungen oben [R3]. */
        private final List<UUID> gelesen = new ArrayList<>();

        /** Auch das LESEN schreibt mit - der Riegel ohne Karte fragt die Kasse nicht [R3]. */
        @Override
        public long guthaben(UUID spieler) {
            gelesen.add(spieler);
            return super.guthaben(spieler);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            mitschrift.add("abbuchen " + spieler + " " + betrag + " " + grund);
            beimAbbuchen.run();
            if (abbuchenWirft instanceof RuntimeException laufzeit) {
                throw laufzeit;
            }
            if (abbuchenWirft instanceof Error fehler) {
                throw fehler;
            }
            if (abbuchenSagtNein) {
                return false;
            }
            return echte.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            mitschrift.add("gutschreiben " + spieler + " " + betrag + " " + grund);
            echte.gutschreiben(spieler, betrag, grund);
        }
    }

    /** Was ein Versuch braucht - Kasse, Ablage, Messung, Meldung und das Haus darauf. */
    private static final class Aufbau {

        private final Buchkasse kasse = new Buchkasse();
        private final Goldkasse gold = new Goldkasse(kasse);
        private final Kosmetikattrappe ablage = new Kosmetikattrappe();
        private final List<UUID> gemessenAn = new ArrayList<>();
        private final Map<Bedingungsart, Long> gemessen = new EnumMap<>(Bedingungsart.class);
        private final List<String> gemeldet = new ArrayList<>();
        private RuntimeException messungWirft;
        private RuntimeException meldungWirft;

        /** Ob eine Karte angemeldet ist - beim Gebrauch gefragt, wie im Plugin [R3]. */
        private boolean karte = true;

        /** Wie oft das Haus nach der Karte gefragt hat. */
        private int karteGefragt;
        private final Kosmetikhaus haus;

        Aufbau(boolean an) {
            Muenzwerte werte = new Muenzwerte(an, Muenzwerte.VORGABE_KATALOG,
                    Kosmetikwerte.VORGABE.mitPosten(POSTEN));
            Muenzhaus muenzhaus = new Muenzhaus(gold,
                    new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(werte)),
                    (wer, gebraucht) -> {
                        gemessenAn.add(wer);
                        if (messungWirft != null) {
                            throw messungWirft;
                        }
                        return gemessen;
                    }, new Speicherzug());
            haus = new Kosmetikhaus(muenzhaus, ablage, (traeger, art) -> {
                gemeldet.add(traeger + " " + art.schluessel());
                if (meldungWirft != null) {
                    throw meldungWirft;
                }
            }, () -> JETZT, () -> {
                karteGefragt++;
                return karte;
            });
        }

        /** Goldmark auf ein Konto - an der Mitschrift vorbei. */
        void gib(UUID wer, long goldmark) {
            kasse.echte.eroeffne(wer);
            kasse.echte.gutschreiben(wer, goldmark, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        }

        /** Ein Stueck in die echte Ablage - an der Mitschrift vorbei. */
        void besitzt(UUID traeger, Kosmetikart art, String posten) {
            assertTrue(ablage.echte().erwirb(new Kosmetikstueck(traeger, art, posten, ANNA,
                    1L, JETZT)), "die Vorbereitung");
        }

        /** Wie viele Zeilen "im Muenzhaus gekauft" dieses Konto im Goldbuch hat. */
        long kaufzeilen(UUID wer) {
            return gold.verlauf(wer, 100).stream()
                    .filter(zeile -> zeile.grund() == Buchungsgrund.MUENZHAUS_KAUF).count();
        }

        /** Die versuchten Abbuchungen - auch die, die geworfen haben. */
        List<String> abbuchungen() {
            return kasse.mitschrift.stream().filter(z -> z.startsWith("abbuchen")).toList();
        }

        /** Die versuchten Gutschriften - einen Erstattungsweg gibt es nicht. */
        List<String> gutschriften() {
            return kasse.mitschrift.stream().filter(z -> z.startsWith("gutschreiben"))
                    .toList();
        }

        /**
         * Es ist NICHTS passiert: nichts geschrieben, nichts abgebucht, nichts gutgeschrieben,
         * nichts gemeldet.
         */
        void nichtsGeschehen() {
            assertEquals(List.of(), ablage.schreibzugriffe(), "nichts geschrieben");
            assertEquals(List.of(), abbuchungen(), "nichts abgebucht");
            assertEquals(List.of(), gutschriften(), "nichts gutgeschrieben");
            assertEquals(List.of(), gemeldet, "nichts gemeldet");
        }
    }

    /** Annas Freistadt - mit Bert als MITBAUER, der trotzdem nichts kaufen darf. */
    private static Parzelle annastadt(Zustand zustand) {
        return new Parzelle(7L, "freimarken:freistaedte", 3, 4, ANNA, Set.of(BERT),
                400_000L, Instant.EPOCH, Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, zustand,
                "annastadt", Parzelle.KEINE_RECHTE, KASSE, Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
    }

    private static final Optional<Parzelle> KEINE = Optional.empty();

    // ------------------------------------------------------------- die Vorfragen

    @Test
    @DisplayName("Ist das Muenzhaus zu, wird nichts verkauft - und nichts gemessen")
    void ausVerkauftNichts() {
        Aufbau a = new Aufbau(false);
        a.gib(ANNA, 10L);

        assertEquals(Kosmetikhaus.Bescheid.AUS,
                a.haus.pruefe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.AUS,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());

        a.nichtsGeschehen();
        assertEquals(List.of(), a.gemessenAn, "und nicht gemessen");
        assertEquals(10L, a.gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("Einen Posten, den die Kosmetik nicht kennt, gibt es nicht - auch keinen Katalogposten")
    void unbekannterPosten() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);

        assertEquals(Kosmetikhaus.Bescheid.UNBEKANNT,
                a.haus.kaufe(ANNA, "titel-ritter", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.UNBEKANNT,
                a.haus.kaufe(ANNA, "kuerbishut", KEINE).bescheid(),
                "der Katalog gehoert dem Muenzhaus, nicht der Kosmetik");
        assertEquals(Kosmetikhaus.Bescheid.UNBEKANNT,
                a.haus.trage(ANNA, "titel-ritter", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.UNBEKANNT,
                a.haus.lege(ANNA, "titel-ritter", KEINE).bescheid());

        a.nichtsGeschehen();
    }

    @Test
    @DisplayName("Eine Belohnung wird nicht verkauft - auch nicht an ihren Besitzer, und nichts wird gefragt")
    void belohnungWirdNichtVerkauft() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);

        assertEquals(Kosmetikhaus.Bescheid.NUR_BELOHNUNG,
                a.haus.pruefe(ANNA, "titel-fund", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.NUR_BELOHNUNG,
                a.haus.kaufe(ANNA, "titel-fund", KEINE).bescheid());

        a.nichtsGeschehen();
        assertEquals(List.of(), a.gemessenAn, "keine Bedingung gemessen");
        assertEquals(List.of(), a.kasse.mitschrift, "die Kasse nicht einmal gefragt");
        assertEquals(10L, a.gold.guthaben(ANNA));

        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-fund");
        assertEquals(Kosmetikhaus.Bescheid.NUR_BELOHNUNG,
                a.haus.kaufe(ANNA, "titel-fund", KEINE).bescheid(),
                "auch dem Besitzer nicht - er legt ihn an, kaufen tut ihn niemand");
    }

    @Test
    @DisplayName("Eine Belohnung steht erst mit dem Besitz in der Tafel - und laesst sich dann anlegen")
    void belohnungErstMitBesitz() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);

        assertFalse(zeilen(a.haus.tafel(ANNA, KEINE).orElseThrow()).stream()
                        .anyMatch(zeile -> zeile.startsWith("titel-fund")),
                "ohne Besitz bietet die Tafel nichts an, was der Kauf gleich abweist");
        assertEquals(Kosmetikhaus.Bescheid.NICHT_IM_BESITZ,
                a.haus.trage(ANNA, "titel-fund", KEINE).bescheid());

        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-fund");

        assertTrue(zeilen(a.haus.tafel(ANNA, KEINE).orElseThrow())
                        .contains("titel-fund besessen - erfuellt bezahlbar"),
                zeilen(a.haus.tafel(ANNA, KEINE).orElseThrow()).toString());
        assertEquals(Kosmetikhaus.Bescheid.ANGELEGT,
                a.haus.trage(ANNA, "titel-fund", KEINE).bescheid());
        assertEquals(Map.of(Kosmetikart.TITEL, "titel-fund"),
                a.ablage.echte().auswahl(ANNA));
        assertEquals(Kosmetikhaus.Bescheid.ABGELEGT,
                a.haus.lege(ANNA, "titel-fund", KEINE).bescheid());
    }

    @Test
    @DisplayName("Eine Belohnung traegt weder Preis noch Bedingung - sie wirkten nie")
    void belohnungOhnePreis() {
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("titel-fund",
                Kosmetikart.TITEL, 1L, Map.of(), new Kosmetikposten.Titel(), true));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("titel-fund",
                Kosmetikart.TITEL, 0L, Map.of(Bedingungsart.TAETIGE_STUNDEN, 1L),
                new Kosmetikposten.Titel(), true));
        assertFalse(Kosmetikposten.nurAlsBelohnung("titel-fund", Kosmetikart.TITEL,
                new Kosmetikposten.Titel()).kaeuflich());
        assertTrue(POSTEN.getFirst().kaeuflich());
    }

    @Test
    @DisplayName("kennt sagt ja zur Kosmetik und nein zum Katalog - die Weiche im Befehl")
    void kenntNurDieKosmetik() {
        Aufbau a = new Aufbau(true);

        assertTrue(a.haus.kennt("titel-wanderer"));
        assertTrue(a.haus.kennt(" Titel-Wanderer "), "wie der Posten geschrieben wird");
        assertFalse(a.haus.kennt("kuerbishut"));
        assertFalse(a.haus.kennt("titel-ritter"));
        assertFalse(a.haus.kennt(null));
    }

    @Test
    @DisplayName("Stadtkosmetik ohne Stadt am Standort: KEINE_STADT")
    void stadtkosmetikOhneStadt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);

        assertEquals(Kosmetikhaus.Bescheid.KEINE_STADT,
                a.haus.pruefe(ANNA, "kartenfarbe-see", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.KEINE_STADT,
                a.haus.kaufe(ANNA, "kartenfarbe-see", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.KEINE_STADT,
                a.haus.trage(ANNA, "kartenfarbe-see", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.KEINE_STADT,
                a.haus.lege(ANNA, "kartenfarbe-see", KEINE).bescheid());

        a.nichtsGeschehen();
    }

    @Test
    @DisplayName("Stadtkosmetik in fremder Stadt: FREMDE_STADT - auch fuer einen Mitbauer")
    void stadtkosmetikInFremderStadt() {
        Aufbau a = new Aufbau(true);
        a.gib(BERT, 10L);
        a.besitzt(KASSE, Kosmetikart.KARTENFARBE, "kartenfarbe-see");
        Optional<Parzelle> hier = Optional.of(annastadt(Zustand.AKTIV));

        assertEquals(Kosmetikhaus.Bescheid.FREMDE_STADT,
                a.haus.pruefe(BERT, "kartenfarbe-see", hier).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.FREMDE_STADT,
                a.haus.kaufe(BERT, "kartenfarbe-see", hier).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.FREMDE_STADT,
                a.haus.trage(BERT, "kartenfarbe-see", hier).bescheid(),
                "anlegen darf er den Schmuck der Stadt auch nicht");
        assertEquals(Kosmetikhaus.Bescheid.FREMDE_STADT,
                a.haus.lege(BERT, "kartenfarbe-see", hier).bescheid());

        a.nichtsGeschehen();
        assertEquals(10L, a.gold.guthaben(BERT));
    }

    @Test
    @DisplayName("Stadtschmuck unter seiner Ausbaustufe: STUFE_ZU_NIEDRIG, Ablegen geht")
    void stadtschmuckUnterDerStufe() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.besitzt(KASSE, Kosmetikart.KARTENFARBE, "kartenfarbe-see");
        Optional<Parzelle> hier = Optional.of(annastadt(Zustand.AKTIV));
        a.haus.gibStufenregel((stadt, art) -> art != Kosmetikart.KARTENFARBE);

        assertEquals(Kosmetikhaus.Bescheid.STUFE_ZU_NIEDRIG,
                a.haus.pruefe(ANNA, "kartenfarbe-forst", hier).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.STUFE_ZU_NIEDRIG,
                a.haus.kaufe(ANNA, "kartenfarbe-forst", hier).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.STUFE_ZU_NIEDRIG,
                a.haus.trage(ANNA, "kartenfarbe-see", hier).bescheid());
        assertEquals(10L, a.gold.guthaben(ANNA), "nichts gebucht");
        assertTrue(a.haus.lege(ANNA, "kartenfarbe-see", hier).bescheid()
                != Kosmetikhaus.Bescheid.STUFE_ZU_NIEDRIG, "Ablegen geht immer");

        a.haus.gibStufenregel(Kosmetikhaus.Stufenregel.IMMER);
        assertEquals(Kosmetikhaus.Bescheid.BEDINGUNG_FEHLT,
                a.haus.pruefe(ANNA, "kartenfarbe-forst", hier).bescheid(),
                "reicht die Stufe, greift der naechste Riegel (forst hat eine Bedingung)");
    }

    @Test
    @DisplayName("Stadtkosmetik in einer verfallenen Stadt: STADT_VERFALLEN")
    void stadtkosmetikInVerfallenerStadt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.besitzt(KASSE, Kosmetikart.KARTENFARBE, "kartenfarbe-see");
        Optional<Parzelle> hier = Optional.of(annastadt(Zustand.VERFALLEN));

        assertEquals(Kosmetikhaus.Bescheid.STADT_VERFALLEN,
                a.haus.pruefe(ANNA, "kartenfarbe-forst", hier).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.STADT_VERFALLEN,
                a.haus.kaufe(ANNA, "kartenfarbe-forst", hier).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.STADT_VERFALLEN,
                a.haus.trage(ANNA, "kartenfarbe-see", hier).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.STADT_VERFALLEN,
                a.haus.lege(ANNA, "kartenfarbe-see", hier).bescheid());

        a.nichtsGeschehen();
    }

    @Test
    @DisplayName("Spielerkosmetik fragt keine Stadt - auch in einer fremden nicht")
    void spielerkosmetikFragtKeineStadt() {
        Aufbau a = new Aufbau(true);
        a.gib(BERT, 10L);

        Kosmetikhaus.Entscheid entscheid = a.haus.pruefe(BERT, "titel-wanderer",
                Optional.of(annastadt(Zustand.VERFALLEN)));

        assertEquals(Kosmetikhaus.Bescheid.BEREIT, entscheid.bescheid());
        assertEquals(Optional.empty(), entscheid.stadt(), "der Titel gehoert keiner Stadt");
    }

    @Test
    @DisplayName("Besitz sticht Bedingung und Geld - wer es hat, liest keine Absage dazu")
    void schonImBesitzStichtBedingungUndGeld() {
        Aufbau a = new Aufbau(true);
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-baumeister");

        Kosmetikhaus.Entscheid entscheid = a.haus.pruefe(ANNA, "titel-baumeister", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.SCHON_IM_BESITZ, entscheid.bescheid(),
                "0 Stunden und 0 Goldmark - und trotzdem die Antwort zum Besitz");
        a.nichtsGeschehen();
    }

    @Test
    @DisplayName("Den Besitz einer Stadtkosmetik liest pruefe an der KASSE")
    void stadtbesitzAnDerKasse() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.besitzt(KASSE, Kosmetikart.KARTENFARBE, "kartenfarbe-see");

        assertEquals(Kosmetikhaus.Bescheid.SCHON_IM_BESITZ, a.haus.pruefe(ANNA,
                "kartenfarbe-see", Optional.of(annastadt(Zustand.AKTIV))).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.BEREIT, a.haus.pruefe(ANNA, "titel-wanderer",
                KEINE).bescheid(), "die Gegenprobe: ANNA selbst besitzt nichts");
    }

    @Test
    @DisplayName("Angelegt wird nur unter DIESER Art - ein Stueck unter anderer Art legt sich nicht an")
    void besitzGiltNurUnterDerArt() {
        // Der Betreiber hat die Art eines Postens geaendert. Das alte Stueck liegt unter
        // der alten Art - und anlegen laesst es sich unter der neuen nicht, denn die Ablage
        // fragt Traeger, Art UND Posten. Das Namensbild zeigte einen Titel sonst als
        // Namensfarbe. Gekauft wird er trotzdem nicht noch einmal (siehe die Probe
        // darunter); der Startbericht nennt die Lage.
        Aufbau a = new Aufbau(true);
        a.besitzt(ANNA, Kosmetikart.NAMENSFARBE, "titel-wanderer");

        // [R2] Und der Satz dazu ist nicht "noch nicht gekauft": Gekauft IST er, nur unter
        // einer frueheren Art - ALTE_ART, und das Team hilft.
        assertEquals(Kosmetikhaus.Bescheid.ALTE_ART,
                a.haus.trage(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.NICHT_ANGELEGT,
                a.haus.lege(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Map.of(), a.ablage.echte().auswahl(ANNA));
        assertEquals(List.of(), a.gemeldet);

        // Die Gegenrichtung: unter der heutigen Art legt es sich an.
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-wanderer");
        assertEquals(Kosmetikhaus.Bescheid.ANGELEGT,
                a.haus.trage(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Map.of(Kosmetikart.TITEL, "titel-wanderer"),
                a.ablage.echte().auswahl(ANNA));
    }

    @Test
    @DisplayName("37d-i - Artwechsel Stadt -> Spieler: was er fuer seine Stadt bezahlt hat, zahlt er nicht noch einmal")
    void artwechselStadtZuSpieler() {
        // Bis 37d sah der Kauf nur den Besitz des HEUTIGEN Traegers (Anna) - der alte
        // liegt bei der Kasse, und Anna zahlte denselben Namen ein zweites Mal.
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        assertTrue(a.ablage.echte().erwirb(new Kosmetikstueck(KASSE, Kosmetikart.STADTBANNER,
                "titel-wanderer", ANNA, 5L, JETZT)), "die Vorbereitung");

        assertEquals(Kosmetikhaus.Bescheid.ALTE_ART,
                a.haus.pruefe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.ALTE_ART,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());
        a.nichtsGeschehen();
        assertEquals(10L, a.gold.guthaben(ANNA));
        assertEquals("titel-wanderer alte-art - erfuellt bezahlbar",
                zeilen(a.haus.tafel(ANNA, KEINE).orElseThrow()).get(0),
                "die Tafel sieht es wie die Rueckfrage");
        assertEquals(Kosmetikhaus.Bescheid.ALTE_ART,
                a.haus.trage(ANNA, "titel-wanderer", KEINE).bescheid(),
                "und Anlegen sagt nicht 'nicht gekauft'");

        // Das Gegenbeispiel: BERT hat den Banner bezahlt - Anna kauft und zahlt.
        Aufbau bert = new Aufbau(true);
        bert.gib(ANNA, 10L);
        assertTrue(bert.ablage.echte().erwirb(new Kosmetikstueck(KASSE,
                Kosmetikart.STADTBANNER, "titel-wanderer", BERT, 5L, JETZT)));
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                bert.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(8L, bert.gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("37d-j - Artwechsel Spieler -> Stadt: was er fuer sich bezahlt hat, zahlt er fuer seine Stadt nicht noch einmal")
    void artwechselSpielerZuStadt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.besitzt(ANNA, Kosmetikart.TITEL, "kartenfarbe-see");
        Optional<Parzelle> stadt = Optional.of(annastadt(Zustand.AKTIV));

        assertEquals(Kosmetikhaus.Bescheid.ALTE_ART,
                a.haus.pruefe(ANNA, "kartenfarbe-see", stadt).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.ALTE_ART,
                a.haus.kaufe(ANNA, "kartenfarbe-see", stadt).bescheid());
        a.nichtsGeschehen();
        assertEquals(10L, a.gold.guthaben(ANNA));
        assertEquals(List.of(), a.ablage.echte().besitz(KASSE), "die Kasse hat nichts");
    }

    @Test
    @DisplayName("37d-k - Dieselbe Seite bei einem anderen Traeger ist KEIN Artwechsel: der Banner seiner zweiten Stadt wird gekauft")
    void zweiteStadtKauftNeu() {
        // Das Gegenbeispiel zu 37d-i/j: Zaehlte jedes bezahlte Stueck desselben Namens,
        // kaeme Anna fuer ihre zweite Stadt nie mehr an dieselbe Kartenfarbe.
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        UUID andereKasse = UUID.nameUUIDFromBytes("andere-kasse".getBytes(
                StandardCharsets.UTF_8));
        assertTrue(a.ablage.echte().erwirb(new Kosmetikstueck(andereKasse,
                Kosmetikart.KARTENFARBE, "kartenfarbe-see", ANNA, 4L, JETZT)));

        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, a.haus.kaufe(ANNA, "kartenfarbe-see",
                Optional.of(annastadt(Zustand.AKTIV))).bescheid());
        assertEquals(6L, a.gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("Derselbe Name unter einer ANDEREN Art: ALTE_ART - nie zweimal zahlen, und kein Anlegen angeboten")
    void besitzUnterAndererArtWirdNichtNochEinmalBezahlt() {
        // Grundsatz 4: im Zweifel verliert der Server und nie der Spieler. Der Griff
        // fragt Traeger, Art UND Posten - er sagte zum selben Namen unter der neuen Art
        // noch einmal ja, und der Spieler zahlte zweimal fuer "titel-wanderer".
        //
        // [R2, R1-G2] Und es ist ALTE_ART, nicht SCHON_IM_BESITZ: Jenes bietet "anlegen"
        // an, und das antwortete gleich danach "nicht gekauft".
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.besitzt(ANNA, Kosmetikart.NAMENSFARBE, "titel-wanderer");

        assertEquals(Kosmetikhaus.Bescheid.ALTE_ART,
                a.haus.pruefe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.ALTE_ART,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());

        a.nichtsGeschehen();
        assertEquals(List.of(), a.kasse.mitschrift, "die Kasse nicht einmal gefragt");
        assertEquals(10L, a.gold.guthaben(ANNA));
        assertEquals("titel-wanderer alte-art - erfuellt bezahlbar",
                zeilen(a.haus.tafel(ANNA, KEINE).orElseThrow()).get(0),
                "die Tafel sieht es wie die Rueckfrage: besessen, aber NICHT anlegbar");

        // Die Gegenrichtung: ohne das alte Stueck wird gekauft und bezahlt.
        Aufbau ohne = new Aufbau(true);
        ohne.gib(ANNA, 10L);
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                ohne.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(8L, ohne.gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("Liegt der Name unter der heutigen UND einer frueheren Art, ist es SCHON_IM_BESITZ - er laesst sich anlegen")
    void besitzUnterBeidenArtenIstSchonImBesitz() {
        // Die Lage nach zwei Artwechseln. Unter der heutigen Art laesst sich der Posten
        // anlegen - der Satz "aus einem frueheren Angebot, nicht anlegbar" waere falsch.
        // Der Kauf liest hier vorab (eine andere Art haelt den Namen); ob es SCHON_IM_BESITZ
        // oder ALTE_ART heisst, sagt dieselbe Lesung.
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.besitzt(ANNA, Kosmetikart.NAMENSFARBE, "titel-wanderer");
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-wanderer");

        assertEquals(Kosmetikhaus.Bescheid.SCHON_IM_BESITZ,
                a.haus.pruefe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.SCHON_IM_BESITZ,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());
        a.nichtsGeschehen();
        assertEquals(10L, a.gold.guthaben(ANNA));
        assertEquals("titel-wanderer besessen - erfuellt bezahlbar",
                zeilen(a.haus.tafel(ANNA, KEINE).orElseThrow()).get(0),
                "besessen UND anlegbar");
    }

    @Test
    @DisplayName("Eine fehlende Bedingung sagt ab - an der Grenze genau")
    void bedingungFehlt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.gemessen.put(Bedingungsart.TAETIGE_STUNDEN, ZEHN_STUNDEN - 1);

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-baumeister", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.BEDINGUNG_FEHLT, entscheid.bescheid());
        assertEquals(1, entscheid.fehlend().size());
        assertEquals(Bedingungsart.TAETIGE_STUNDEN, entscheid.fehlend().get(0).art());
        assertEquals(10L, entscheid.stand(), "der Stand steht fuer die Absage dabei");
        a.nichtsGeschehen();

        a.gemessen.put(Bedingungsart.TAETIGE_STUNDEN, ZEHN_STUNDEN);
        assertEquals(Kosmetikhaus.Bescheid.BEREIT,
                a.haus.pruefe(ANNA, "titel-baumeister", KEINE).bescheid(),
                "genau zehn Stunden reichen");
    }

    @Test
    @DisplayName("Steuerschuld sperrt den Kosmetikkauf - nichts erworben, nichts gebucht [E3]")
    void steuerschuldSperrt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 100L);
        a.haus.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);
        assertEquals(Kosmetikhaus.Bescheid.STEUERSCHULD, entscheid.bescheid());
        a.haus.gibSteuersperre(Steuersperre.NIE);
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid(), "erst jetzt gekauft");
    }

    @Test
    @DisplayName("Zu wenig Goldmark sagt ab, BEVOR gegriffen wird - an der Grenze genau")
    void zuWenigGoldmark() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 1L);

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.ZU_WENIG_GOLDMARK, entscheid.bescheid());
        assertEquals(2L, entscheid.preis());
        assertEquals(1L, entscheid.stand());
        a.nichtsGeschehen();
        assertEquals(0L, a.kaufzeilen(ANNA), "keine Zeile im Buch");

        a.gib(ANNA, 1L);
        assertEquals(Kosmetikhaus.Bescheid.BEREIT,
                a.haus.pruefe(ANNA, "titel-wanderer", KEINE).bescheid(),
                "genau der Preis reicht");
    }

    @Test
    @DisplayName("BEREIT: alles stimmt, und nichts ist geschehen")
    void bereitTutNichts() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);

        Kosmetikhaus.Entscheid entscheid = a.haus.pruefe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.BEREIT, entscheid.bescheid());
        assertEquals("titel-wanderer", entscheid.posten().orElseThrow().schluessel());
        assertEquals(2L, entscheid.preis());
        assertEquals(10L, entscheid.stand());
        a.nichtsGeschehen();
        assertEquals(10L, a.gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("Schweigt die Messung, ist es GESTOERT - und nichts ist geschehen")
    void messungSchweigt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        IllegalStateException wurf = new IllegalStateException("die Datenbank antwortet nicht");
        a.messungWirft = wurf;

        Kosmetikhaus.Entscheid geprueft = a.haus.pruefe(ANNA, "titel-wanderer", KEINE);
        Kosmetikhaus.Entscheid gekauft = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.GESTOERT, geprueft.bescheid());
        assertEquals(Kosmetikhaus.Bescheid.GESTOERT, gekauft.bescheid());
        assertSame(wurf, gekauft.stoerung().orElseThrow(), "der Fehler geht mit");
        a.nichtsGeschehen();
    }

    @Test
    @DisplayName("Schweigt die Ablage beim Lesen des Besitzes, ist pruefe GESTOERT")
    void besitzSchweigt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.ablage.wirft(Kosmetikattrappe.Methode.BESITZ,
                new IllegalStateException("die Datenbank antwortet nicht"));

        assertEquals(Kosmetikhaus.Bescheid.GESTOERT,
                a.haus.pruefe(ANNA, "titel-wanderer", KEINE).bescheid());
        a.nichtsGeschehen();
    }

    // ------------------------------------------------------------- der Kauf

    @Test
    @DisplayName("Gekauft: ERST gegriffen, DANN abgebucht, dann angelegt - eine Zeile im Buch")
    void kaufenGreiftZahltLegtAn() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        List<List<String>> beimAbbuchen = new ArrayList<>();
        a.kasse.beimAbbuchen = () -> beimAbbuchen.add(a.ablage.schreibzugriffe());

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, entscheid.bescheid());
        assertEquals(8L, entscheid.stand(), "der Stand DANACH");
        assertEquals(8L, a.gold.guthaben(ANNA));
        assertEquals(1L, a.kaufzeilen(ANNA), "genau eine Kaufzeile");
        assertEquals(List.of(List.of("erwirb " + ANNA + " titel titel-wanderer " + ANNA
                        + " 2")), beimAbbuchen,
                "beim Abbuchen war schon gegriffen - und noch nicht angelegt");
        assertEquals(List.of("erwirb " + ANNA + " titel titel-wanderer " + ANNA + " 2",
                        "waehle " + ANNA + " titel titel-wanderer"),
                a.ablage.schreibzugriffe());
        assertEquals(List.of(new Kosmetikstueck(ANNA, Kosmetikart.TITEL, "titel-wanderer",
                ANNA, 2L, JETZT)), a.ablage.echte().besitz(ANNA), "mit Preis und Zeitpunkt");
        assertEquals(Map.of(Kosmetikart.TITEL, "titel-wanderer"),
                a.ablage.echte().auswahl(ANNA));
        assertEquals(List.of(ANNA + " titel"), a.gemeldet);
        assertEquals(Optional.empty(), entscheid.stoerung());
    }

    @Test
    @DisplayName("Sagt der Griff nein, wird NICHT abgebucht - kaufe fragt DIESE Art nur den Griff")
    void griffSagtNein() {
        // Kaufe fragt den Besitz unter derselben Art nicht vorab: Sonst waere der Zweig
        // "der Griff sagt nein" mit keiner Probe erreichbar. Darum steht hier der Versuch
        // in der Mitschrift. Vorab gefragt wird nur eine ANDERE Art - die sieht der Griff
        // nicht.
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-wanderer");

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.SCHON_IM_BESITZ, entscheid.bescheid());
        assertEquals(List.of("erwirb " + ANNA + " titel titel-wanderer " + ANNA + " 2"),
                a.ablage.schreibzugriffe(), "gegriffen wurde - und sonst nichts");
        assertEquals(List.of(), a.abbuchungen(), "0 Buchungen");
        assertEquals(0L, a.kaufzeilen(ANNA));
        assertEquals(10L, a.gold.guthaben(ANNA));
        assertEquals(List.of(), a.gemeldet);
    }

    @Test
    @DisplayName("Sagt die Kasse beim Abbuchen nein, wird der Griff zurueckgenommen")
    void abbuchenSagtNein() {
        // Der Stand reichte beim Lesen und nicht mehr beim Abbuchen - ein Wettlauf.
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.kasse.abbuchenSagtNein = true;

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.ZU_WENIG_GOLDMARK, entscheid.bescheid());
        assertEquals(List.of("erwirb " + ANNA + " titel titel-wanderer " + ANNA + " 2",
                        "nimmZurueck " + ANNA + " titel titel-wanderer"),
                a.ablage.schreibzugriffe());
        assertEquals(List.of(), a.ablage.echte().besitz(ANNA), "der Griff ist zurueck");
        assertEquals(0L, a.kaufzeilen(ANNA));
        // DIE GANZE KASSENMITSCHRIFT: die eine versuchte Abbuchung und sonst nichts. Eine
        // "Erstattung" hier schuefe Goldmark aus dem Nichts - es ist ja keine geflossen.
        assertEquals(List.of("abbuchen " + ANNA + " 2 MUENZHAUS_KAUF"), a.kasse.mitschrift);
        assertEquals(10L, a.gold.guthaben(ANNA));
        assertEquals(List.of(), a.gemeldet, "der Stand ist wie vorher - nichts zu melden");
    }

    @Test
    @DisplayName("37d-c - Sagt die Kasse nein, traegt die Absage den FRISCHEN Stand - nicht 'fehlen 0'")
    void abbuchenSagtNeinFrischerStand() {
        // Zwischen Lesen und Abbuchen gibt Anna 9 Goldmark aus: Es bleibt 1, der Preis ist
        // 2. Mit dem gelesenen Stand 10 rechnete der Satz "dir fehlen 0".
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.kasse.abbuchenSagtNein = true;
        a.kasse.beimAbbuchen = () -> a.kasse.echte.abbuchen(ANNA, 9L,
                Buchungsgrund.MUENZHAUS_KAUF);

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.ZU_WENIG_GOLDMARK, entscheid.bescheid());
        assertEquals(1L, entscheid.stand(), "frisch gelesen nach der Ruecknahme");
        assertEquals(2L, entscheid.preis());
        assertEquals(List.of(), a.ablage.echte().besitz(ANNA), "der Griff ist zurueck");
    }

    @Test
    @DisplayName("Wirft das Abbuchen, bleibt die Ware beim Spieler: ZAHLUNG_UNGEWISS")
    void abbuchenWirft() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        IllegalStateException wurf = new IllegalStateException("die Datenbank antwortet nicht");
        a.kasse.abbuchenWirft = wurf;

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.ZAHLUNG_UNGEWISS, entscheid.bescheid());
        assertSame(wurf, entscheid.stoerung().orElseThrow(), "fuer den Fehlertyp im Protokoll");
        assertEquals(List.of("abbuchen " + ANNA + " 2 MUENZHAUS_KAUF"), a.kasse.mitschrift,
                "versucht wurde es - und KEIN Rueckweg: Eine Gutschrift hier schuefe zwei"
                        + " Goldmark aus dem Nichts, falls die Abbuchung doch ankam");
        assertEquals(10L, a.gold.guthaben(ANNA), "die Probenkasse warf VOR dem Buchen");
        assertEquals(List.of("erwirb " + ANNA + " titel titel-wanderer " + ANNA + " 2"),
                a.ablage.schreibzugriffe(), "kein Rueckweg - und kein Anlegen");
        assertEquals(1, a.ablage.echte().besitz(ANNA).size(), "die Ware bleibt");
        assertEquals(List.of(ANNA + " titel"), a.gemeldet, "der Besitz hat sich geaendert");
    }

    @Test
    @DisplayName("Auch ein LinkageError beim Abbuchen laesst die Ware beim Spieler")
    void abbuchenWirftLinkageError() {
        // Eine Klasse der Kasse, die nach einem Austausch der Jar nicht mehr zu laden ist.
        // Fiele der Error aus dem Haus heraus, laese der Spieler "nichts passiert" - und
        // besaesse doch.
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        NoClassDefFoundError wurf = new NoClassDefFoundError("Probe");
        a.kasse.abbuchenWirft = wurf;

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.ZAHLUNG_UNGEWISS, entscheid.bescheid());
        assertSame(wurf, entscheid.stoerung().orElseThrow());
        assertEquals(1, a.ablage.echte().besitz(ANNA).size(), "die Ware bleibt");
    }

    @Test
    @DisplayName("Wirft die Ruecknahme, bleibt die Ware OHNE Zahlung - 0 Buchungen")
    void ruecknahmeWirft() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.kasse.abbuchenSagtNein = true;
        IllegalStateException wurf = new IllegalStateException("die Datenbank antwortet nicht");
        a.ablage.wirft(Kosmetikattrappe.Methode.NIMM_ZURUECK, wurf);

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.OHNE_ZAHLUNG, entscheid.bescheid());
        assertSame(wurf, entscheid.stoerung().orElseThrow());
        assertEquals(0L, a.kaufzeilen(ANNA), "genau 0 Buchungen");
        assertEquals(List.of("abbuchen " + ANNA + " 2 MUENZHAUS_KAUF"), a.kasse.mitschrift);
        assertEquals(10L, a.gold.guthaben(ANNA));
        assertEquals(1, a.ablage.echte().besitz(ANNA).size(), "die Ware bleibt - der Server"
                + " verliert");
        assertEquals(List.of(ANNA + " titel"), a.gemeldet);
    }

    @Test
    @DisplayName("Auch ein LinkageError bei der Ruecknahme ist OHNE_ZAHLUNG und kein Wurf")
    void ruecknahmeWirftLinkageError() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.kasse.abbuchenSagtNein = true;
        a.ablage.wirft(Kosmetikattrappe.Methode.NIMM_ZURUECK, new NoClassDefFoundError("Probe"));

        assertEquals(Kosmetikhaus.Bescheid.OHNE_ZAHLUNG,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(0L, a.kaufzeilen(ANNA));
    }

    @Test
    @DisplayName("Scheitert das Anlegen, ist es GEKAUFT_NICHT_ANGELEGT - bezahlt und besessen")
    void anlegenSagtNein() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.ablage.antwortet(Kosmetikattrappe.Methode.WAEHLE, false);

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT_NICHT_ANGELEGT, entscheid.bescheid());
        assertEquals(8L, entscheid.stand());
        assertEquals(1L, a.kaufzeilen(ANNA));
        // Bezahlt und besessen - eine Gutschrift hier gaebe die Ware gratis.
        assertEquals(List.of("abbuchen " + ANNA + " 2 MUENZHAUS_KAUF"), a.kasse.mitschrift);
        assertEquals(8L, a.gold.guthaben(ANNA));
        assertEquals(1, a.ablage.echte().besitz(ANNA).size());
        assertEquals(Map.of(), a.ablage.echte().auswahl(ANNA));
        assertEquals(Optional.empty(), entscheid.stoerung());
        assertEquals(List.of(ANNA + " titel"), a.gemeldet);
    }

    @Test
    @DisplayName("Wirft das Anlegen - auch ein LinkageError -, ist es GEKAUFT_NICHT_ANGELEGT")
    void anlegenWirft() {
        for (Throwable wurf : List.of(new IllegalStateException("die Datenbank antwortet"
                + " nicht"), new NoClassDefFoundError("Probe"))) {
            Aufbau a = new Aufbau(true);
            a.gib(ANNA, 10L);
            a.ablage.wirft(Kosmetikattrappe.Methode.WAEHLE, wurf);

            Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

            assertEquals(Kosmetikhaus.Bescheid.GEKAUFT_NICHT_ANGELEGT, entscheid.bescheid(),
                    wurf.toString());
            assertSame(wurf, entscheid.stoerung().orElseThrow(), wurf.toString());
            assertEquals(1L, a.kaufzeilen(ANNA), wurf.toString());
            assertEquals(List.of("abbuchen " + ANNA + " 2 MUENZHAUS_KAUF"), a.kasse.mitschrift,
                    wurf.toString());
            assertEquals(8L, a.gold.guthaben(ANNA), wurf.toString());
        }
    }

    @Test
    @DisplayName("Preis 0: die Kasse wird nicht angefasst - genau 0 Buchungen")
    void gratisBuchtNichts() {
        Aufbau a = new Aufbau(true);

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-gratis", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, entscheid.bescheid());
        assertEquals(List.of(), a.abbuchungen(), "nicht einmal versucht");
        assertEquals(0L, a.kaufzeilen(ANNA));
        assertEquals(List.of(new Kosmetikstueck(ANNA, Kosmetikart.TITEL, "titel-gratis",
                ANNA, 0L, JETZT)), a.ablage.echte().besitz(ANNA));
    }

    @Test
    @DisplayName("Wirft der Griff, ist es GESTOERT - nichts abgebucht")
    void griffWirft() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        IllegalStateException wurf = new IllegalStateException("die Datenbank antwortet nicht");
        a.ablage.wirft(Kosmetikattrappe.Methode.ERWIRB, wurf);

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "titel-wanderer", KEINE);

        assertEquals(Kosmetikhaus.Bescheid.GESTOERT, entscheid.bescheid());
        assertSame(wurf, entscheid.stoerung().orElseThrow());
        assertEquals(List.of(), a.abbuchungen());
        assertEquals(List.of(), a.gemeldet);
        assertEquals(10L, a.gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("Wirft die Meldung, bleibt es GEKAUFT")
    void meldungWirft() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.meldungWirft = new IllegalStateException("das Namensbild klemmt");

        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(List.of(ANNA + " titel"), a.gemeldet, "gemeldet wurde");
    }

    @Test
    @DisplayName("Stadtkosmetik: Traeger ist die KASSE, Zahler die Besitzerin")
    void stadtkosmetikTraegtDieKasse() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        Parzelle stadt = annastadt(Zustand.AKTIV);

        Kosmetikhaus.Entscheid entscheid = a.haus.kaufe(ANNA, "kartenfarbe-see",
                Optional.of(stadt));

        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, entscheid.bescheid());
        assertEquals(Optional.of(stadt), entscheid.stadt());
        assertEquals(List.of(new Kosmetikstueck(KASSE, Kosmetikart.KARTENFARBE,
                "kartenfarbe-see", ANNA, 4L, JETZT)), a.ablage.echte().besitz(KASSE));
        assertEquals(List.of(), a.ablage.echte().besitz(ANNA), "Anna selbst besitzt nichts");
        assertEquals(Map.of(Kosmetikart.KARTENFARBE, "kartenfarbe-see"),
                a.ablage.echte().auswahl(KASSE));
        assertEquals(List.of("abbuchen " + ANNA + " 4 MUENZHAUS_KAUF"), a.abbuchungen());
        assertEquals(6L, a.gold.guthaben(ANNA));
        assertEquals(List.of(KASSE + " kartenfarbe"), a.gemeldet);
    }

    @Test
    @DisplayName("Die Bedingung der Stadtkosmetik wird am ZAHLER gemessen")
    void bedingungAmZahler() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        Optional<Parzelle> hier = Optional.of(annastadt(Zustand.AKTIV));

        assertEquals(Kosmetikhaus.Bescheid.BEDINGUNG_FEHLT,
                a.haus.pruefe(ANNA, "kartenfarbe-forst", hier).bescheid());
        a.gemessen.put(Bedingungsart.TAETIGE_STUNDEN, ZEHN_STUNDEN);
        assertEquals(Kosmetikhaus.Bescheid.BEREIT,
                a.haus.pruefe(ANNA, "kartenfarbe-forst", hier).bescheid());

        assertEquals(List.of(ANNA, ANNA), a.gemessenAn, "gemessen an Anna, nie an der Kasse");
    }

    // ------------------------------------------------------------- anlegen und ablegen

    @Test
    @DisplayName("Anlegen UND Ablegen gehen auch, wenn das Muenzhaus zu ist - gekauft ist gekauft")
    void anlegenBeiAus() {
        Aufbau a = new Aufbau(false);
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-wanderer");

        assertEquals(Kosmetikhaus.Bescheid.ANGELEGT,
                a.haus.trage(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Map.of(Kosmetikart.TITEL, "titel-wanderer"),
                a.ablage.echte().auswahl(ANNA));
        assertEquals(List.of(ANNA + " titel"), a.gemeldet);
        assertEquals(List.of(), a.abbuchungen());

        // Und wieder ab: Ein geschlossenes Muenzhaus haelt niemanden in seinem Titel fest.
        assertEquals(Kosmetikhaus.Bescheid.ABGELEGT,
                a.haus.lege(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Map.of(), a.ablage.echte().auswahl(ANNA));
        assertEquals(List.of(ANNA + " titel", ANNA + " titel"), a.gemeldet);
    }

    @Test
    @DisplayName("Angelegt wird nur, was gekauft ist: NICHT_IM_BESITZ")
    void anlegenOhneBesitz() {
        Aufbau a = new Aufbau(true);

        assertEquals(Kosmetikhaus.Bescheid.NICHT_IM_BESITZ,
                a.haus.trage(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Map.of(), a.ablage.echte().auswahl(ANNA));
        assertEquals(List.of(), a.gemeldet);
    }

    @Test
    @DisplayName("Stadtkosmetik legt die Besitzerin an der KASSE an")
    void stadtkosmetikAnlegenUndAblegen() {
        Aufbau a = new Aufbau(true);
        a.besitzt(KASSE, Kosmetikart.KARTENFARBE, "kartenfarbe-see");
        Optional<Parzelle> hier = Optional.of(annastadt(Zustand.AKTIV));

        assertEquals(Kosmetikhaus.Bescheid.ANGELEGT,
                a.haus.trage(ANNA, "kartenfarbe-see", hier).bescheid());
        assertEquals(Map.of(Kosmetikart.KARTENFARBE, "kartenfarbe-see"),
                a.ablage.echte().auswahl(KASSE));
        assertEquals(Kosmetikhaus.Bescheid.ABGELEGT,
                a.haus.lege(ANNA, "kartenfarbe-see", hier).bescheid());
        assertEquals(Map.of(), a.ablage.echte().auswahl(KASSE));
        assertEquals(List.of(KASSE + " kartenfarbe", KASSE + " kartenfarbe"), a.gemeldet);
    }

    @Test
    @DisplayName("Wirft das Anlegen, ist es GESTOERT und nichts gemeldet")
    void anlegenGestoert() {
        Aufbau a = new Aufbau(true);
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-wanderer");
        a.ablage.wirft(Kosmetikattrappe.Methode.WAEHLE,
                new IllegalStateException("die Datenbank antwortet nicht"));

        assertEquals(Kosmetikhaus.Bescheid.GESTOERT,
                a.haus.trage(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(List.of(), a.gemeldet);
    }

    @Test
    @DisplayName("Abgelegt wird nur, was GENAU so angelegt ist - ein anderer Posten nicht")
    void ablegenMitFremdemPosten() {
        Aufbau a = new Aufbau(true);
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-wanderer");
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-gratis");
        assertTrue(a.ablage.echte().waehle(ANNA, Kosmetikart.TITEL, "titel-wanderer"),
                "die Vorbereitung");

        assertEquals(Kosmetikhaus.Bescheid.NICHT_ANGELEGT,
                a.haus.lege(ANNA, "titel-gratis", KEINE).bescheid());
        assertEquals(Map.of(Kosmetikart.TITEL, "titel-wanderer"),
                a.ablage.echte().auswahl(ANNA), "der angelegte bleibt");
        assertEquals(List.of(), a.gemeldet);

        assertEquals(Kosmetikhaus.Bescheid.ABGELEGT,
                a.haus.lege(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Map.of(), a.ablage.echte().auswahl(ANNA));
        assertEquals(2, a.ablage.echte().besitz(ANNA).size(), "und beide gehoeren ihr weiter");
        assertEquals(List.of(ANNA + " titel"), a.gemeldet);
    }

    @Test
    @DisplayName("Wirft das Ablegen, ist es GESTOERT und nichts gemeldet")
    void ablegenGestoert() {
        Aufbau a = new Aufbau(true);
        a.ablage.wirft(Kosmetikattrappe.Methode.LEGE_AB,
                new IllegalStateException("die Datenbank antwortet nicht"));

        assertEquals(Kosmetikhaus.Bescheid.GESTOERT,
                a.haus.lege(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(List.of(), a.gemeldet);
    }

    // ------------------------------------------------------------- die Tafel

    @Test
    @DisplayName("Die Tafel: je Posten eine Zeile, Spieler und eigene Stadt je EINMAL gelesen")
    void tafelInDerEigenenStadt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 3L);
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-wanderer");
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-gratis");
        assertTrue(a.ablage.echte().waehle(ANNA, Kosmetikart.TITEL, "titel-wanderer"));
        a.besitzt(KASSE, Kosmetikart.KARTENFARBE, "kartenfarbe-see");
        assertTrue(a.ablage.echte().waehle(KASSE, Kosmetikart.KARTENFARBE,
                "kartenfarbe-see"));
        Parzelle stadt = annastadt(Zustand.AKTIV);

        Kosmetikhaus.Kosmetiktafel tafel = a.haus.tafel(ANNA, Optional.of(stadt))
                .orElseThrow();

        assertEquals(3L, tafel.stand());
        assertEquals(Optional.of(stadt), tafel.stadt());
        assertEquals(List.of(
                "titel-wanderer besessen angelegt erfuellt bezahlbar",
                "titel-baumeister - - - bezahlbar",
                "titel-gratis besessen - erfuellt bezahlbar",
                "namensfarbe-gold - - erfuellt -",
                "kartenfarbe-forst - - - -",
                "kartenfarbe-see besessen angelegt erfuellt -"), zeilen(tafel));
        assertEquals(List.of("besitz " + ANNA, "auswahl " + ANNA, "bezahltVon " + ANNA,
                "besitz " + KASSE,
                "auswahl " + KASSE), a.ablage.mitschrift());
    }

    @Test
    @DisplayName("Die Tafel in einer FREMDEN Stadt liest deren Kasse nicht")
    void tafelInFremderStadt() {
        Aufbau a = new Aufbau(true);
        a.gib(BERT, 10L);
        a.besitzt(KASSE, Kosmetikart.KARTENFARBE, "kartenfarbe-see");

        Kosmetikhaus.Kosmetiktafel tafel = a.haus.tafel(BERT,
                Optional.of(annastadt(Zustand.AKTIV))).orElseThrow();

        assertEquals(Optional.empty(), tafel.stadt());
        assertEquals("kartenfarbe-see - - erfuellt bezahlbar", zeilen(tafel).get(5),
                "nicht besessen - die Kasse gehoert nicht ihm");
        assertEquals(List.of("besitz " + BERT, "auswahl " + BERT, "bezahltVon " + BERT),
                a.ablage.mitschrift());
    }

    @Test
    @DisplayName("Jede Stadtzeile traegt die Absage am Ort - dieselbe Frage wie vor dem Kauf")
    void tafelTraegtDieOrtsabsage() {
        // [K7] Die Tafel bot Stadtschmuck ausserhalb der eigenen Stadt und in einer
        // verfallenen wie zum Kauf an, und die Rueckfrage wies ihn gleich ab. Je Lage ein
        // Blick, die Erwartung als Wort je Zeile - Spielerposten tragen nie eine Absage.
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.gib(BERT, 10L);

        assertEquals(List.of("titel-wanderer -", "titel-baumeister -", "titel-gratis -",
                        "namensfarbe-gold -", "kartenfarbe-forst KEINE_STADT",
                        "kartenfarbe-see KEINE_STADT"),
                ortsabsagen(a.haus.tafel(ANNA, KEINE).orElseThrow()), "ohne Stadt");
        assertEquals(List.of("titel-wanderer -", "titel-baumeister -", "titel-gratis -",
                        "namensfarbe-gold -", "kartenfarbe-forst FREMDE_STADT",
                        "kartenfarbe-see FREMDE_STADT"),
                ortsabsagen(a.haus.tafel(BERT, Optional.of(annastadt(Zustand.AKTIV)))
                        .orElseThrow()), "in einer fremden Stadt - auch als Mitbauer");
        assertEquals(List.of("titel-wanderer -", "titel-baumeister -", "titel-gratis -",
                        "namensfarbe-gold -", "kartenfarbe-forst STADT_VERFALLEN",
                        "kartenfarbe-see STADT_VERFALLEN"),
                ortsabsagen(a.haus.tafel(ANNA, Optional.of(annastadt(Zustand.VERFALLEN)))
                        .orElseThrow()), "in der eigenen, aber verfallenen Stadt");
        // DIE GEGENRICHTUNG: in der eigenen, wachen Stadt keine Absage.
        assertEquals(List.of("titel-wanderer -", "titel-baumeister -", "titel-gratis -",
                        "namensfarbe-gold -", "kartenfarbe-forst -", "kartenfarbe-see -"),
                ortsabsagen(a.haus.tafel(ANNA, Optional.of(annastadt(Zustand.AKTIV)))
                        .orElseThrow()), "in der eigenen, wachen Stadt");
    }

    /** Je Zeile der Posten und seine Absage am Ort - oder ein Strich. */
    private static List<String> ortsabsagen(Kosmetikhaus.Kosmetiktafel tafel) {
        List<String> zeilen = new ArrayList<>();
        for (Kosmetikhaus.Zeile zeile : tafel.zeilen()) {
            zeilen.add(zeile.posten().schluessel() + " "
                    + zeile.ortsabsage().map(Enum::name).orElse("-"));
        }
        return zeilen;
    }

    @Test
    @DisplayName("Schweigt die Ablage, gibt es KEINE Tafel und keine halbe")
    void tafelGestoert() {
        Aufbau a = new Aufbau(true);
        a.ablage.wirft(Kosmetikattrappe.Methode.AUSWAHL,
                new IllegalStateException("die Datenbank antwortet nicht"));

        assertEquals(Optional.empty(), a.haus.tafel(ANNA, KEINE));
    }

    /**
     * Die Tafel als Zeilen aus Woertern - eine Zeile je Posten.
     *
     * <p>Der Besitz in DREI Gestalten [R2]: "besessen" heisst anlegbar (unter der heutigen
     * Art), "alte-art" besessen nur unter einer frueheren. Ein anlegbarer Posten, der
     * nicht als besessen gilt, waere ein Widerspruch - er steht als "anlegbar-ohne-besitz"
     * da, damit eine Probe ihn sieht.
     */
    private static List<String> zeilen(Kosmetikhaus.Kosmetiktafel tafel) {
        List<String> zeilen = new ArrayList<>();
        for (Kosmetikhaus.Zeile zeile : tafel.zeilen()) {
            zeilen.add(zeile.posten().schluessel()
                    + (zeile.anlegbar() ? (zeile.besessen() ? " besessen"
                            : " anlegbar-ohne-besitz")
                            : zeile.besessen() ? " alte-art" : " -")
                    + (zeile.angelegt() ? " angelegt" : " -")
                    + (zeile.erfuellt() ? " erfuellt" : " -")
                    + (zeile.bezahlbar() ? " bezahlbar" : " -"));
        }
        return zeilen;
    }

    // ------------------------------------------------------------- die Pflichten

    @Test
    @DisplayName("Ohne Muenzhaus, Ablage, Meldung, Uhr oder Kartenfrage gibt es kein Kosmetikhaus")
    void bauPflichten() {
        Aufbau a = new Aufbau(true);
        Muenzhaus muenzhaus = new Muenzhaus(a.gold,
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), (wer, gebraucht) -> Map.of(), new Speicherzug());
        Kosmetikablage ablage = new SpeicherKosmetik();

        assertThrows(IllegalArgumentException.class, () -> new Kosmetikhaus(null, ablage,
                Kosmetikwandel.NICHTS, () -> JETZT, () -> true));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikhaus(muenzhaus, null,
                Kosmetikwandel.NICHTS, () -> JETZT, () -> true));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikhaus(muenzhaus,
                ablage, null, () -> JETZT, () -> true));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikhaus(muenzhaus,
                ablage, Kosmetikwandel.NICHTS, null, () -> true));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikhaus(muenzhaus,
                ablage, Kosmetikwandel.NICHTS, () -> JETZT, null));
    }

    @Test
    @DisplayName("Ohne Spieler oder mit null statt keiner Stadt wirft jeder Weg")
    void aufrufPflichten() {
        Aufbau a = new Aufbau(true);

        assertThrows(IllegalArgumentException.class,
                () -> a.haus.pruefe(null, "titel-wanderer", KEINE));
        assertThrows(IllegalArgumentException.class,
                () -> a.haus.kaufe(ANNA, "titel-wanderer", null));
        assertThrows(IllegalArgumentException.class,
                () -> a.haus.trage(null, "titel-wanderer", KEINE));
        assertThrows(IllegalArgumentException.class,
                () -> a.haus.lege(ANNA, "titel-wanderer", null));
        assertThrows(IllegalArgumentException.class, () -> a.haus.tafel(null, KEINE));
        a.nichtsGeschehen();
    }

    // -------------------------------------------- Stadtschmuck ohne Karte [R3]

    @Test
    @DisplayName("Ohne Karte ist Stadtschmuck nicht zu kaufen: OHNE_KARTE, nichts gebucht, die Kasse nicht gefragt")
    void ohneKarteKeinStadtschmuck() {
        // [R3, K7-Fund 4, Entscheidung] Der Zustand, in dem der Riegel greift: Anna steht
        // in ihrer EIGENEN, wachen Stadt, hat genug Goldmark und die Bedingung erfuellt -
        // mit Karte waere das BEREIT. Nur die Karte fehlt.
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.gemessen.put(Bedingungsart.TAETIGE_STUNDEN, ZEHN_STUNDEN);
        a.karte = false;
        Optional<Parzelle> hier = Optional.of(annastadt(Zustand.AKTIV));
        // Die Goldkasse liest beim Bauen eine Probekennung - das ist nicht der Kauf.
        a.kasse.gelesen.clear();

        Kosmetikhaus.Entscheid frage = a.haus.pruefe(ANNA, "kartenfarbe-forst", hier);
        Kosmetikhaus.Entscheid kauf = a.haus.kaufe(ANNA, "kartenfarbe-forst", hier);

        assertEquals(Kosmetikhaus.Bescheid.OHNE_KARTE, frage.bescheid(), "die Rueckfrage");
        assertEquals(Kosmetikhaus.Bescheid.OHNE_KARTE, kauf.bescheid(), "das Bestaetigen");
        assertEquals("kartenfarbe-forst", kauf.posten().orElseThrow().schluessel());
        a.nichtsGeschehen();
        assertEquals(List.of(), a.kasse.gelesen, "die Kasse nicht einmal gefragt");
        assertEquals(List.of(), a.ablage.mitschrift(), "auch der Besitz nicht gelesen");
        assertEquals(List.of(), a.gemessenAn, "und nicht gemessen");
        assertEquals(2, a.karteGefragt, "je Weg EINMAL gefragt");
        // Auch ausserhalb der Stadt sagt der Kauf "keine Karte" und nicht "stell dich in
        // deine Stadt" - dort gaebe es ihn auch nicht.
        assertEquals(Kosmetikhaus.Bescheid.OHNE_KARTE,
                a.haus.pruefe(ANNA, "kartenfarbe-see", KEINE).bescheid());
        a.nichtsGeschehen();
        assertEquals(10L, a.gold.guthaben(ANNA));

        // DIE GEGENRICHTUNG: Kommt die Karte (BlueMap startet), kauft derselbe Befehl - die
        // Frage wird beim GEBRAUCH gestellt.
        a.karte = true;
        assertEquals(Kosmetikhaus.Bescheid.BEREIT,
                a.haus.pruefe(ANNA, "kartenfarbe-forst", hier).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                a.haus.kaufe(ANNA, "kartenfarbe-forst", hier).bescheid());
        assertEquals(List.of("abbuchen " + ANNA + " 4 MUENZHAUS_KAUF"), a.abbuchungen());
        assertEquals(6L, a.gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("Ohne Karte gilt der Riegel NUR fuer Stadtschmuck und nur fuer den Kauf - Spielerschmuck kauft, Gekauftes legt man an und ab")
    void ohneKarteNurDerKaufVonStadtschmuck() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.karte = false;
        a.besitzt(KASSE, Kosmetikart.KARTENFARBE, "kartenfarbe-see");
        Optional<Parzelle> hier = Optional.of(annastadt(Zustand.AKTIV));

        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid(),
                "ein Titel braucht keine Karte");
        assertEquals(0, a.karteGefragt, "beim Spielerschmuck nicht einmal gefragt");
        assertEquals(Kosmetikhaus.Bescheid.ANGELEGT,
                a.haus.trage(ANNA, "kartenfarbe-see", hier).bescheid(),
                "schon gekaufter Stadtschmuck laesst sich anlegen - das kostet nichts");
        assertEquals(Kosmetikhaus.Bescheid.ABGELEGT,
                a.haus.lege(ANNA, "kartenfarbe-see", hier).bescheid());
        assertEquals(0, a.karteGefragt, "Anlegen und Ablegen fragen nicht nach der Karte");
    }

    @Test
    @DisplayName("Die Tafel traegt ohne Karte bei jeder Stadtzeile ohneKarte - mit Karte bei keiner")
    void tafelTraegtOhneKarte() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        Optional<Parzelle> hier = Optional.of(annastadt(Zustand.AKTIV));
        a.karte = false;

        assertEquals(List.of("titel-wanderer false", "titel-baumeister false",
                        "titel-gratis false", "namensfarbe-gold false",
                        "kartenfarbe-forst true", "kartenfarbe-see true"),
                ohneKarte(a.haus.tafel(ANNA, hier).orElseThrow()));
        assertEquals(1, a.karteGefragt, "EINMAL je Tafel");

        a.karte = true;
        assertEquals(List.of("titel-wanderer false", "titel-baumeister false",
                        "titel-gratis false", "namensfarbe-gold false",
                        "kartenfarbe-forst false", "kartenfarbe-see false"),
                ohneKarte(a.haus.tafel(ANNA, hier).orElseThrow()));
    }

    /** Je Zeile der Posten und ob er ohne Karte steht. */
    private static List<String> ohneKarte(Kosmetikhaus.Kosmetiktafel tafel) {
        List<String> zeilen = new ArrayList<>();
        for (Kosmetikhaus.Zeile zeile : tafel.zeilen()) {
            zeilen.add(zeile.posten().schluessel() + " " + zeile.ohneKarte());
        }
        return zeilen;
    }

    @Test
    @DisplayName("44k-8 - ein gesperrter Titel ist unbekannt: nicht in der Tafel, nicht kaufbar, nicht anlegbar")
    void gesperrterTitelIstUnbekannt() {
        Aufbau a = new Aufbau(true);
        a.gib(ANNA, 10L);
        a.besitzt(ANNA, Kosmetikart.TITEL, "titel-fund");
        a.haus.gibTitelsperre(schluessel -> schluessel.equals("titel-wanderer")
                || schluessel.equals("titel-fund"));

        assertEquals(Kosmetikhaus.Bescheid.UNBEKANNT,
                a.haus.pruefe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.UNBEKANNT,
                a.haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.UNBEKANNT,
                a.haus.trage(ANNA, "titel-fund", KEINE).bescheid(),
                "auch ein schon besessener gesperrter Titel ist nicht anlegbar");
        assertFalse(a.haus.kennt("titel-wanderer"));
        List<String> tafel = zeilen(a.haus.tafel(ANNA, KEINE).orElseThrow());
        assertFalse(tafel.stream().anyMatch(zeile -> zeile.startsWith("titel-wanderer")),
                tafel.toString());
        // Gegenprobe: ein nicht gesperrter Titel bleibt kaufbar und in der Tafel.
        assertTrue(a.haus.kennt("titel-baumeister"));
        assertTrue(tafel.stream().anyMatch(zeile -> zeile.startsWith("titel-gratis")),
                tafel.toString());
        assertEquals(10L, a.gold.guthaben(ANNA), "nichts bezahlt");
        assertThrows(IllegalArgumentException.class, () -> a.haus.gibTitelsperre(null));
    }
}
