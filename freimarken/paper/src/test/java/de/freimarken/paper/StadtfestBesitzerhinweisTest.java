package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festwerte;
import de.freimarken.kern.SpeicherFeste;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Hinweis an den Stadtbesitzer [10.12.2026, Abschluss 34, Nutzer]: hielt die Drossel die
 * Erinnerung an sein Fest an, liest er es - sofort, wenn er online ist, sonst beim naechsten
 * Beitritt; je Fest einmal, abschaltbar. Die Drossel ist die ECHTE, ihr Haken der des Plugins.
 */
@DisplayName("Stadtfest - Hinweis an den Stadtbesitzer (Abschluss 34)")
class StadtfestBesitzerhinweisTest {

    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String UHRZEIT = "11.12. 00:00";
    private static final String TEXT = "Die Erinnerung an dein Stadtfest (gross) in annastadt am "
            + UHRZEIT + " ging nicht an alle - deine Stadt hatte kurz davor schon eine Ansage."
            + " Das Fest bleibt gebucht.";

    private final Sprache sprache = Sprachprobe.spracheAusDemJar();
    private final UUID kasse = UUID.randomUUID();
    private final Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(3401));
    private final Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(3402));
    private final Map<UUID, Player> online = new HashMap<>();
    private final Instant[] uhr = {JETZT};
    private final List<String> protokoll = new ArrayList<>();
    private final SpeicherFeste feste = new SpeicherFeste();
    private Festwerte werte = werte(true);
    /** [43c] Ob es die Stadt der Kasse noch gibt - sonst hat sie keinen Besitzer. */
    private boolean stadtDa = true;
    /** [43c-n] Ob unklar ist, ob die Stadt noch steht (kein Buch, anderer Weltschluessel). */
    private boolean unklar = false;

    private static Festwerte werte(boolean hinweis) {
        Map<String, Festwerte.Paket> pakete = new LinkedHashMap<>();
        pakete.put("klein", new Festwerte.Paket(25_000L, 5, 0, 0));
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, 24, 24));
        return new Festwerte(true, 30, 90, 60, pakete, 48, 6, List.of(0, 1, 2), 12, hinweis);
    }

    private Festhinweis hinweis() {
        return new Festhinweis(feste, sprache, () -> werte,
                k -> unklar ? Festhinweis.Besitz.UNKLAR
                        : k.equals(kasse) && stadtDa
                        ? Festhinweis.Besitz.von(anna.spieler().getUniqueId())
                        : Festhinweis.Besitz.WEG,
                online::get, zeit -> UHRZEIT);
    }

    /** Ein Fest der Kasse, 30 Std. voraus - Erinnerung 24 Std. vorher, also bei JETZT + 6 h. */
    private Festablage.Fest fest() {
        long id = feste.lege(kasse, "annastadt", "gross", 100_000L, "freimarken:freistaedte",
                1, 64, 1, JETZT.plus(Duration.ofHours(30)), JETZT.plus(Duration.ofHours(31)));
        return feste.lies(id).orElseThrow();
    }

    /**
     * Die Erinnerung an {@code fest} trifft die Drossel: Lauf bei JETZT (merkt), eine Ansage
     * der Kasse bei +5 h, Lauf bei +6 h 1 s - innerhalb von 6 Std. nach der Ansage.
     *
     * @return was der Lauf an alle gab (gedrosselt: nichts)
     */
    private List<Festablage.Fest> drossele(Festdrossel drossel, Festablage.Fest fest) {
        uhr[0] = JETZT;
        drossel.erinnerungen(feste.offene(), werte, protokoll::add);
        uhr[0] = JETZT.plus(Duration.ofHours(5));
        assertTrue(drossel.buchung(fest, 6, protokoll::add), "die Ansage davor");
        drossel.gesendet(fest.id());
        uhr[0] = JETZT.plus(Duration.ofHours(6)).plusSeconds(1);
        return drossel.erinnerungen(feste.offene(), werte, protokoll::add);
    }

    private Festdrossel drossel(Festhinweis h) {
        Festdrossel d = new Festdrossel(() -> uhr[0]);
        d.gibErinnerungGedrosselt(h::gedrosselt);
        return d;
    }

    private List<String> chat(Spielerprobe wer) {
        return wer.chatBild();
    }

    @Test
    @DisplayName("31ub-2 Besitzer online: der Hinweis kommt SOFORT, woertlich, einmal; danach"
            + " wartet keiner mehr; Bert hoert nichts")
    void onlineSofort() {
        online.put(anna.spieler().getUniqueId(), anna.spieler());
        online.put(bert.spieler().getUniqueId(), bert.spieler());
        Festhinweis h = hinweis();
        Festablage.Fest fest = fest();
        assertEquals(List.of(), drossele(drossel(h), fest), "die Erinnerung an alle faellt aus");
        assertEquals(TEXT, PlainTextComponentSerializer.plainText().serialize(
                h.zeilen(fest).get(0)));
        assertEquals(1, chat(anna).size(), String.valueOf(chat(anna)));
        assertTrue(chat(anna).get(0).endsWith(TEXT), chat(anna).get(0));
        assertEquals(List.of(), chat(bert));
        assertEquals(List.of(), feste.besitzerhinweise(), "gelesen vermerkt");
        assertEquals(0, h.liefere(anna.spieler()), "beim Beitritt danach nichts mehr");
        assertEquals(1, chat(anna).size());
    }

    @Test
    @DisplayName("31ub-3 Besitzer offline: nichts gesendet; beim Beitritt GENAU einmal; ein"
            + " Fremder bekommt ihn beim Beitritt nicht")
    void offlineBeimBeitritt() {
        Festhinweis h = hinweis();
        Festablage.Fest fest = fest();
        drossele(drossel(h), fest);
        assertEquals(List.of(), chat(anna));
        assertEquals(1, feste.besitzerhinweise().size(), "wartet");
        assertEquals(0, h.liefere(bert.spieler()), "nicht seine Stadt");
        assertEquals(List.of(), chat(bert));
        assertEquals(1, feste.besitzerhinweise().size());
        // Der Beitritt: dieselbe Methode wie das Plugin.
        assertEquals(1, h.liefere(anna.spieler()));
        assertEquals(1, chat(anna).size());
        assertTrue(chat(anna).get(0).endsWith(TEXT), chat(anna).get(0));
        assertEquals(0, h.liefere(anna.spieler()), "zweiter Beitritt");
        assertEquals(1, chat(anna).size());
    }

    @Test
    @DisplayName("43c-n1 Ist UNKLAR, ob die Stadt noch steht, bleibt der Hinweis wartend -"
            + " auch fuer ihren Besitzer; erst SICHER weg erledigt ihn ohne Senden")
    void unklarBleibtWartend() {
        Festhinweis h = hinweis();
        Festablage.Fest fest = fest();
        drossele(drossel(h), fest);
        assertEquals(1, feste.besitzerhinweise().size(), "wartet");
        unklar = true;
        stadtDa = false;
        assertEquals(0, h.liefere(bert.spieler()));
        assertEquals(0, h.liefere(anna.spieler()));
        assertEquals(List.of(), chat(bert));
        assertEquals(List.of(), chat(anna));
        assertEquals(1, feste.besitzerhinweise().size(), "unklar ist nicht weg - wartet weiter");
        unklar = false;
        assertEquals(0, h.liefere(bert.spieler()), "jetzt sicher weg: an niemanden gesendet");
        assertEquals(List.of(), chat(bert));
        assertEquals(List.of(), feste.besitzerhinweise(), "erledigt");
    }

    @Test
    @DisplayName("43c-n4 Ein Besitz ist ein Besitzer, weg oder unklar - nie weg MIT Besitzer")
    void besitzDreiZustaende() {
        UUID wer = anna.spieler().getUniqueId();
        assertEquals(Optional.of(wer), Festhinweis.Besitz.von(wer).wer());
        assertEquals(Festhinweis.Besitz.UNKLAR, Festhinweis.Besitz.von(null),
                "eine Stadt ohne Eigentuemer ist unklar, nicht weg");
        assertThrows(IllegalArgumentException.class,
                () -> new Festhinweis.Besitz(Optional.of(wer), true));
    }

    @Test
    @DisplayName("43c-2 Stadt ohne Besitzer: der wartende Hinweis wird beim naechsten Beitritt"
            + " erledigt vermerkt, ohne Senden; gibt es die Stadt noch, bleibt er stehen")
    void ohneBesitzerErledigt() {
        Festhinweis h = hinweis();
        Festablage.Fest fest = fest();
        drossele(drossel(h), fest);
        assertEquals(1, feste.besitzerhinweise().size(), "wartet");
        assertEquals(0, h.liefere(bert.spieler()), "die Stadt ist noch da - nicht seine");
        assertEquals(1, feste.besitzerhinweise().size(), "bleibt fuer Anna stehen");
        stadtDa = false;
        assertEquals(0, h.liefere(bert.spieler()), "an niemanden gesendet");
        assertEquals(List.of(), chat(bert));
        assertEquals(List.of(), feste.besitzerhinweise(), "erledigt - wartet nicht ewig");
        assertEquals(0, h.liefere(anna.spieler()));
        assertEquals(List.of(), chat(anna));
    }

    @Test
    @DisplayName("31ub-4 Zweite Drosselung desselben Fests (neue Drossel = Neustart, dieselbe"
            + " Ablage): kein zweiter Hinweis - weder wartend noch nach dem Lesen")
    void zweiteDrosselung() {
        Festhinweis h = hinweis();
        Festablage.Fest fest = fest();
        drossele(drossel(h), fest);
        drossele(drossel(h), fest);
        assertEquals(1, feste.besitzerhinweise().size());
        assertEquals(1, h.liefere(anna.spieler()));
        assertEquals(1, chat(anna).size());
        online.put(anna.spieler().getUniqueId(), anna.spieler());
        drossele(drossel(h), fest);
        assertEquals(1, chat(anna).size(), "nach dem Lesen: keiner mehr, auch online");
        assertEquals(3L, protokoll.stream().filter(z -> z.startsWith(
                "Stadtfest-Ansage gedrosselt: annastadt")).count(),
                "drei Laeufe, drei gedrosselte Erinnerungen: " + protokoll);
    }

    @Test
    @DisplayName("31ub-5 Schalter aus: kein Hinweis - nicht sofort, nicht beim Beitritt;"
            + " Gegenprobe an: einer")
    void schalterAus() {
        werte = werte(false);
        online.put(anna.spieler().getUniqueId(), anna.spieler());
        Festhinweis h = hinweis();
        Festablage.Fest fest = fest();
        drossele(drossel(h), fest);
        assertEquals(List.of(), chat(anna));
        assertEquals(List.of(), feste.besitzerhinweise());
        assertEquals(0, h.liefere(anna.spieler()));
        werte = werte(true);
        drossele(drossel(h), fest);
        assertEquals(1, chat(anna).size(), "Schalter an: der Hinweis kommt");
    }

    @Test
    @DisplayName("31ub-6 Nicht gedrosselt: kein Hinweis; ein werfender Haken nimmt der"
            + " Erinnerung nichts (eine Protokollzeile)")
    void ohneDrosselUndWurf() {
        online.put(anna.spieler().getUniqueId(), anna.spieler());
        Festhinweis h = hinweis();
        Festablage.Fest fest = fest();
        Festdrossel d = drossel(h);
        uhr[0] = JETZT;
        d.erinnerungen(feste.offene(), werte, protokoll::add);
        uhr[0] = JETZT.plus(Duration.ofHours(6)).plusSeconds(1);
        assertEquals(List.of(fest), d.erinnerungen(feste.offene(), werte, protokoll::add),
                "frei: die Erinnerung geht an alle");
        assertEquals(List.of(), chat(anna), "kein Hinweis");
        assertEquals(List.of(), feste.besitzerhinweise());
        // Ein zweites Fest einer anderen Kasse ist frei, das erste gedrosselt; der Haken wirft.
        Festdrossel w = new Festdrossel(() -> uhr[0]);
        w.gibErinnerungGedrosselt(f -> {
            throw new IllegalStateException("kaputt");
        });
        UUID andere = UUID.randomUUID();
        long zweit = feste.lege(andere, "bertstadt", "gross", 100_000L,
                "freimarken:freistaedte", 2, 64, 2, JETZT.plus(Duration.ofHours(30)),
                JETZT.plus(Duration.ofHours(31)));
        protokoll.clear();
        uhr[0] = JETZT;
        w.erinnerungen(feste.offene(), werte, protokoll::add);
        uhr[0] = JETZT.plus(Duration.ofHours(5));
        assertTrue(w.buchung(fest, 6, protokoll::add));
        w.gesendet(fest.id());
        uhr[0] = JETZT.plus(Duration.ofHours(6)).plusSeconds(1);
        assertEquals(List.of(zweit), w.erinnerungen(feste.offene(), werte, protokoll::add)
                .stream().map(Festablage.Fest::id).toList(), "die andere Stadt hoert sie");
        assertEquals(1, protokoll.stream().filter(z -> z.equals(
                "Stadtfest-Hinweis an den Besitzer gestoert: annastadt, Fest " + fest.id()
                        + " (IllegalStateException: kaputt).")).count(), String.valueOf(protokoll));
    }

    @Test
    @DisplayName("31ub-7 stadtfest.besitzer-hinweis: Vorgabe an, gelesen, Neuladezeile; falscher"
            + " Wert klagt und laesst die Vorgabe")
    void schalterInDerDatei() throws InvalidConfigurationException {
        assertTrue(Festwerte.VORGABE.besitzerHinweis());
        YamlConfiguration aus = new YamlConfiguration();
        aus.loadFromString("stadtfest:\n  besitzer-hinweis: false\n");
        Festliste.Ergebnis e = Festliste.ausKonfiguration(aus);
        assertEquals(false, e.werte().besitzerHinweis());
        assertEquals(List.of("stadtfest.besitzer-hinweis: true -> false"),
                Festliste.neuladezeilen(Festwerte.VORGABE, e.werte()).stream()
                        .filter(z -> z.startsWith("stadtfest.besitzer-hinweis")).toList());
        assertTrue(e.bericht().stream().anyMatch(z -> z.contains(
                "Hinweis an den Besitzer aus")), String.valueOf(e.bericht()));
        YamlConfiguration falsch = new YamlConfiguration();
        falsch.loadFromString("stadtfest:\n  besitzer-hinweis: vielleicht\n");
        Festliste.Ergebnis f = Festliste.ausKonfiguration(falsch);
        assertTrue(f.werte().besitzerHinweis());
        assertTrue(f.klagen().stream().anyMatch(k -> k.contains("stadtfest.besitzer-hinweis")),
                String.valueOf(f.klagen()));
    }

    @Test
    @DisplayName("31ub-8 Quelltext: der Haken im Plugin genau einmal verdrahtet, der Beitritt"
            + " liefert ueber dieselbe Methode; Schalter nur beim Merken; senden VOR vermerken")
    void verdrahtung() throws Exception {
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(1, Quellen.zaehle(plugin,
                "drossel.gibErinnerungGedrosselt(besitzerhinweis::gedrosselt);"));
        assertEquals(1, Quellen.zaehle(plugin, "gibErinnerungGedrosselt("));
        assertEquals(1, Quellen.zaehle(plugin, "besitzerhinweis.liefere(da.getPlayer());"));
        assertEquals(1, Quellen.zaehle(plugin, "new Festhinweis("));
        String h = Quellen.text(Path.of("src/main/java/de/freimarken/paper/Festhinweis.java"));
        assertEquals(1, Quellen.zaehle(h, "besitzerHinweis()"), "Schalter nur beim Merken");
        assertEquals(1, Quellen.zaehle(h, "liefere(da);"), "sofort ueber DENSELBEN Weg");
        int senden = h.indexOf("zeilen(fest).forEach(wer::sendMessage);");
        int vermerken = h.indexOf("ablage.besitzerhinweisGelesen(fest.id(), fest.kasse())");
        assertTrue(senden > 0 && vermerken > senden, "lesen, senden, DANACH vermerken");
    }
}
