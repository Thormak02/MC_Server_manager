package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Drosselablage;
import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festwerte;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.SpeicherDrossel;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherVorrat;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Vorratsart;
import de.freimarken.kern.Vorratsbuch;
import de.freimarken.kern.Vorratskauf;
import de.freimarken.kern.Vorratswerte;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Drosseln ueber den Neustart [11.12.2026, A37]: Ausruf-Abstand und Fest-Drossel lesen und
 * schreiben die {@link Drosselablage}. Ein "Neustart" ist hier ein NEUES Exemplar auf
 * DERSELBEN Ablage - so wie das Plugin nach dem Start auf dieselbe Tabelle trifft.
 */
@DisplayName("Drosseln ueber den Neustart (Bahn A, A37)")
class DrosselNeustartBahnATest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BERT = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-11T12:00:00Z");
    private static final Logger LOG = Logger.getLogger(DrosselNeustartBahnATest.class.getName());

    private final Sprache sprache = Sprachprobe.spracheAusDemJar();
    private final Vorratsbuch buch = new Vorratsbuch(new SpeicherVorrat(), () -> T0);
    private final Vorratskauf kauf = new Vorratskauf(buch, new Goldkasse(new SpeicherKasse(0L)),
            new Speicherzug(), () -> Vorratswerte.VORGABE, () -> true);

    private static String text(List<Component> zeilen) {
        StringBuilder b = new StringBuilder();
        zeilen.forEach(z -> b.append(Sprachprobe.nurText(z)).append('\n'));
        return b.toString();
    }

    private VorratBefehle ausrufer(AtomicReference<Instant> uhr, Drosselablage ablage) {
        return new VorratBefehle(() -> kauf, sprache, LOG, Set::of, () -> null, uhr::get,
                wer -> List.of(), () -> ablage);
    }

    /** Eine Ablage, die beim Lesen und/oder Merken wirft - sonst wie der Speicher. */
    private static Drosselablage wirft(boolean lesen, boolean merken) {
        SpeicherDrossel innen = new SpeicherDrossel();
        return new Drosselablage() {
            @Override
            public Optional<Instant> lies(String art, String schluessel) {
                if (lesen) {
                    throw new IllegalStateException("Probe: Lesen");
                }
                return innen.lies(art, schluessel);
            }

            @Override
            public Map<String, Instant> alle(String art) {
                if (lesen) {
                    throw new IllegalStateException("Probe: Laden");
                }
                return innen.alle(art);
            }

            @Override
            public void merke(String art, String schluessel, Instant zeit) {
                if (merken) {
                    throw new IllegalStateException("Probe: Merken");
                }
                innen.merke(art, schluessel, zeit);
            }

            @Override
            public void vergiss(String art, String schluessel) {
                innen.vergiss(art, schluessel);
            }
        };
    }

    /** Faengt die Warnzeilen von {@link #LOG}. */
    private static Handler warnfaenger(List<String> warnungen) {
        return new Handler() {
            @Override
            public void publish(LogRecord r) {
                if (r.getLevel() == Level.WARNING) {
                    warnungen.add(r.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
    }

    // --- Der Ausruf ---------------------------------------------------------------------

    @Test
    @DisplayName("37a-6 Ausruf ueber den Neustart: das neue Exemplar auf derselben Ablage sagt"
            + " \"zu frueh\" und nimmt keine Ladung; am Ende des Abstands geht er")
    void ausrufUeberNeustart() {
        buch.fuegeHinzu(ANNA, Vorratsart.AUSRUF, 1);
        buch.fuegeHinzu(BERT, Vorratsart.AUSRUF, 2);
        SpeicherDrossel ablage = new SpeicherDrossel();
        AtomicReference<Instant> uhr = new AtomicReference<>(T0);
        List<String> anAlle = new ArrayList<>();
        assertTrue(text(ausrufer(uhr, ablage).ausruf(ANNA, "Anna", "Eins",
                z -> anAlle.add(text(z)))).contains("verkuendet"));
        assertEquals(Optional.of(T0), ablage.lies(Drosselablage.AUSRUF, Drosselablage.SERVER));
        // Neustart: neues Exemplar, dieselbe Ablage.
        VorratBefehle nachher = ausrufer(uhr, ablage);
        uhr.set(T0.plusSeconds(60));
        String frueh = text(nachher.ausruf(BERT, "Bert", "Zwei", z -> anAlle.add(text(z))));
        assertTrue(frueh.contains("in 60 Sek."), frueh);
        assertEquals(2, buch.ladungen(BERT, Vorratsart.AUSRUF));
        assertEquals(1, anAlle.size());
        uhr.set(T0.plus(Vorratswerte.VORGABE.ausruf().abstand()));
        assertTrue(text(nachher.ausruf(BERT, "Bert", "Zwei", z -> anAlle.add(text(z))))
                .contains("verkuendet"));
        assertEquals(1, buch.ladungen(BERT, Vorratsart.AUSRUF));
        assertEquals(Optional.of(uhr.get()),
                ablage.lies(Drosselablage.AUSRUF, Drosselablage.SERVER));
    }

    @Test
    @DisplayName("37a-7 Ausruf: liest die Ablage nicht, ist er gestoert und nimmt KEINE Ladung;"
            + " merkt sie nicht, geht er hinaus, die Ladung ist weg, EINE Warnzeile")
    void ausrufAblageGestoert() {
        buch.fuegeHinzu(ANNA, Vorratsart.AUSRUF, 2);
        AtomicReference<Instant> uhr = new AtomicReference<>(T0);
        List<String> anAlle = new ArrayList<>();
        List<String> warnungen = new ArrayList<>();
        Handler faenger = warnfaenger(warnungen);
        LOG.addHandler(faenger);
        try {
            String gestoert = text(ausrufer(uhr, wirft(true, false)).ausruf(ANNA, "Anna",
                    "Eins", z -> anAlle.add(text(z))));
            assertTrue(gestoert.contains("nicht erreichbar"), gestoert);
            assertEquals(2, buch.ladungen(ANNA, Vorratsart.AUSRUF));
            assertEquals(List.of(), anAlle);
            assertEquals(1, warnungen.size(), warnungen.toString());
            assertTrue(warnungen.get(0).contains("IllegalStateException"), warnungen.get(0));
            warnungen.clear();
            VorratBefehle ohneMerken = ausrufer(uhr, wirft(false, true));
            assertTrue(text(ohneMerken.ausruf(ANNA, "Anna", "Eins",
                    z -> anAlle.add(text(z)))).contains("verkuendet"));
            assertEquals(1, buch.ladungen(ANNA, Vorratsart.AUSRUF));
            assertEquals(1, anAlle.size());
            assertEquals(1, warnungen.size(), warnungen.toString());
            assertTrue(warnungen.get(0).startsWith("Vorrat: Ausruf-Abstand nicht abgelegt -"
                    + " IllegalStateException"), warnungen.get(0));
            // Im selben Lauf gilt der Abstand trotzdem - aus dem Speicher.
            uhr.set(T0.plusSeconds(1));
            assertTrue(text(ohneMerken.ausruf(ANNA, "Anna", "Zwei", z -> anAlle.add(text(z))))
                    .contains("Sek."));
            assertEquals(1, buch.ladungen(ANNA, Vorratsart.AUSRUF));
        } finally {
            LOG.removeHandler(faenger);
        }
    }

    // --- Die Festdrossel ----------------------------------------------------------------

    private static Festablage.Fest fest(long id, UUID kasse, Instant beginn) {
        return new Festablage.Fest(id, kasse, "Stadt" + id, "gross", 100_000L,
                "freimarken:freistaedte", 0, 64, 0, beginn, beginn.plus(Duration.ofMinutes(15)),
                Festablage.GEPLANT);
    }

    private static Festwerte werte(int abstand) {
        Map<String, Festwerte.Paket> pakete = new LinkedHashMap<>();
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, 0, 24));
        return new Festwerte(true, 30, 90, 60, pakete, 48, abstand);
    }

    @Test
    @DisplayName("37a-8 Festdrossel ueber den Neustart: die neue Drossel auf derselben Ablage"
            + " drosselt die zweite Ansage DERSELBEN Kasse, eine andere Kasse nicht, nach dem"
            + " Abstand wieder frei")
    void festUeberNeustart() {
        SpeicherDrossel ablage = new SpeicherDrossel();
        Instant[] uhr = {T0};
        List<String> protokoll = new ArrayList<>();
        UUID kasse = UUID.randomUUID();
        UUID andere = UUID.randomUUID();
        Festdrossel vorher = new Festdrossel(() -> uhr[0], ablage, protokoll::add);
        assertTrue(vorher.buchung(fest(1, kasse, T0.plusSeconds(36_000)), 6, protokoll::add));
        assertEquals(Map.of(kasse.toString(), T0), ablage.alle(Drosselablage.FEST_ANSAGE));
        // Neustart.
        uhr[0] = T0.plus(Duration.ofHours(1));
        Festdrossel nachher = new Festdrossel(() -> uhr[0], ablage, protokoll::add);
        assertFalse(nachher.buchung(fest(2, kasse, T0.plusSeconds(72_000)), 6, protokoll::add));
        assertTrue(nachher.gedrosselt(2));
        assertEquals(1, protokoll.size(), protokoll.toString());
        assertTrue(protokoll.get(0).startsWith("Stadtfest-Ansage gedrosselt: Stadt2, Fest 2"),
                protokoll.get(0));
        assertTrue(nachher.buchung(fest(3, andere, T0.plusSeconds(72_000)), 6, protokoll::add));
        uhr[0] = T0.plus(Duration.ofHours(6));
        assertTrue(nachher.buchung(fest(4, kasse, T0.plusSeconds(72_000)), 6, protokoll::add));
        assertEquals(Map.of(kasse.toString(), uhr[0], andere.toString(),
                T0.plus(Duration.ofHours(1))), ablage.alle(Drosselablage.FEST_ANSAGE));
    }

    @Test
    @DisplayName("37a-10 Festdrossel: die Buchungszeit steht unter kasse:id in der Ablage, kommt"
            + " beim Bau zurueck und wird vergessen, sobald das Fest nicht mehr offen ist")
    void buchungszeitAbgelegt() {
        SpeicherDrossel ablage = new SpeicherDrossel();
        Instant[] uhr = {T0};
        List<String> klage = new ArrayList<>();
        UUID kasse = UUID.randomUUID();
        Festablage.Fest sieben = fest(7, kasse, T0.plus(Duration.ofHours(30)));
        Festablage.Fest acht = fest(8, kasse, T0.plus(Duration.ofHours(30)));
        Festdrossel vorher = new Festdrossel(() -> uhr[0], ablage, klage::add);
        vorher.gebucht(sieben);
        vorher.gebucht(acht);
        String s7 = Festdrossel.buchungsschluessel(kasse, 7);
        assertEquals(kasse + ":7", s7);
        assertEquals(Map.of(s7, T0, kasse + ":8", T0), ablage.alle(Drosselablage.FEST_GEBUCHT));
        // Ein kaputter Eintrag: EINE Zeile, der Bau laeuft weiter.
        ablage.merke(Drosselablage.FEST_GEBUCHT, "kaputt", T0);
        ablage.merke(Drosselablage.FEST_ANSAGE, "keine-kasse", T0);
        uhr[0] = T0.plusSeconds(60);
        Festdrossel nachher = new Festdrossel(() -> uhr[0], ablage, klage::add);
        assertEquals(2, klage.size(), klage.toString());
        assertTrue(klage.get(0).contains("keine-kasse") && klage.get(1).contains("kaputt"),
                klage.toString());
        // Der erste Lauf: 8 ist nicht mehr offen -> auch in der Ablage vergessen.
        nachher.erinnerungen(List.of(sieben), werte(6), klage::add);
        assertEquals(Map.of(s7, T0, "kaputt", T0), ablage.alle(Drosselablage.FEST_GEBUCHT));
        assertEquals(2, klage.size(), klage.toString());
    }

    @Test
    @DisplayName("37a-11 Festdrossel: wirft die Ablage beim Laden, beginnt sie leer mit EINER"
            + " Zeile; wirft sie beim Merken, EINE Zeile je Wurf, und im Lauf drosselt sie"
            + " trotzdem")
    void festAblageGestoert() {
        Instant[] uhr = {T0};
        List<String> klage = new ArrayList<>();
        UUID kasse = UUID.randomUUID();
        Festdrossel leer = new Festdrossel(() -> uhr[0], wirft(true, false), klage::add);
        assertEquals(1, klage.size(), klage.toString());
        assertTrue(klage.get(0).startsWith("Stadtfest-Drossel: Zeiten nicht geladen -"
                + " IllegalStateException"), klage.get(0));
        assertTrue(leer.buchung(fest(1, kasse, T0.plusSeconds(36_000)), 6, z -> { }));
        klage.clear();
        Festdrossel ohneMerken = new Festdrossel(() -> uhr[0], wirft(false, true), klage::add);
        assertTrue(klage.isEmpty(), klage.toString());
        ohneMerken.gebucht(fest(1, kasse, T0.plusSeconds(36_000)));
        assertTrue(ohneMerken.buchung(fest(1, kasse, T0.plusSeconds(36_000)), 6, z -> { }));
        assertEquals(2, klage.size(), klage.toString());
        assertTrue(klage.get(0).contains("fest_gebucht") && klage.get(1).contains("fest_ansage"),
                klage.toString());
        assertTrue(klage.get(1).contains("IllegalStateException"), klage.get(1));
        assertFalse(ohneMerken.buchung(fest(2, kasse, T0.plusSeconds(72_000)), 6, z -> { }),
                "im Lauf drosselt der Speicher");
    }

    // --- Die Verdrahtung ----------------------------------------------------------------

    @Test
    @DisplayName("37a-9 Quelltext: das Plugin baut EINE Drosselablage (MariaDB, sonst Speicher)"
            + " und gibt sie dem Ausruf UND der Festdrossel - keiner nimmt den Probenaufbau")
    void verdrahtet() {
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(1, Quellen.zaehle(plugin,
                "drosselzeiten = new de.freimarken.daten.MariaDrossel(datenbank);"));
        assertEquals(1, Quellen.zaehle(plugin,
                "drosselzeiten = new de.freimarken.kern.SpeicherDrossel();"));
        assertEquals(1, Quellen.zaehle(plugin, "this::drosselzeiten)"));
        assertEquals(1, Quellen.zaehle(plugin, "new Festdrossel(uhr::instant, drosselzeiten(),\n"
                + "                getLogger()::warning);"));
        assertEquals(1, Quellen.zaehle(plugin, "new Festdrossel("));
        assertEquals(1, Quellen.zaehle(plugin, "new VorratBefehle("));
        assertEquals(0, Quellen.zaehle(plugin, "new Festdrossel(uhr::instant)"));
    }

    // --- Behebung (Pruefer A37) ---------------------------------------------------------

    /**
     * Ein Lauf ohne Feste (merkt nur), dann die Buchung von Fest 5 durch {@code gebuchtVon} VOR
     * dem Erinnerungszeitpunkt, dann ein Lauf, in dem Fest 5 der Kasse {@code offenBei} offen
     * ist, ohne im vorherigen Lauf offen gewesen zu sein. Gibt die Erinnerungen zurueck.
     */
    private static List<Festablage.Fest> erinnerungNachBuchung(UUID gebuchtVon, UUID offenBei) {
        Instant[] uhr = {T0};
        Instant beginn = T0.plus(Duration.ofHours(25));
        Festdrossel drossel = new Festdrossel(() -> uhr[0], new SpeicherDrossel(), z -> { });
        assertTrue(drossel.erinnerungen(List.of(), werte(6), z -> { }).isEmpty());
        uhr[0] = T0.plusSeconds(60);
        drossel.gebucht(fest(5, gebuchtVon, beginn));
        uhr[0] = T0.plus(Duration.ofHours(2));
        return drossel.erinnerungen(List.of(fest(5, offenBei, beginn)), werte(6), z -> { });
    }

    @Test
    @DisplayName("37a-12 Festdrossel: dieselbe Nummer mit ANDERER Kasse zaehlt nicht als vorher"
            + " gebucht - keine Erinnerung; mit derselben Kasse kommt sie")
    void gleicheNummerAndereKasse() {
        UUID kasse = UUID.randomUUID();
        UUID andere = UUID.randomUUID();
        assertEquals(List.of(5L), erinnerungNachBuchung(kasse, kasse).stream()
                .map(Festablage.Fest::id).toList(), "Gegenstueck: dieselbe Kasse erinnert");
        assertTrue(erinnerungNachBuchung(kasse, andere).isEmpty(),
                "eine wiedergekommene Nummer einer anderen Kasse erinnert nicht");
    }

    @Test
    @DisplayName("37a-13 config.yml: der Abschnitt vorrat sagt, dass der Ausruf-Abstand in"
            + " drossel_zeit steht und den Neustart ueberlebt - nicht mehr, dass er zuruecksetzt")
    void configSagtDieAblage() {
        String yml = Quellen.mitKommentaren(Path.of("src/main/resources/config.yml"))
                .replace("\n# ", " ");
        assertEquals(1, Quellen.zaehle(yml, "Der Abstand steht in der Datenbank (drossel_zeit)"
                + " und gilt auch ueber einen Neustart; ohne Datenbank nur im Speicher."));
        assertEquals(0, Quellen.zaehle(yml, "Neustart setzt ihn zurueck"));
    }
}
