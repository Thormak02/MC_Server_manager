package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherPferde;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stallbuch;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Zug;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Tierarzt beim Stallmeister [09.12.2026, C9]. Kennungen 31oz, 31qa ff. */
@DisplayName("C9: der Tierarzt im Stallmenue")
class StallTierarztBahnCTest {

    private static final UUID ANNA = new UUID(0L, 19L);
    private static final Instant T0 = Instant.parse("2026-12-09T05:00:00Z");

    private SpeicherKasse kasse;
    private SpeicherPferde ablage;
    private AtomicReference<Pferdewerte> werte;
    private Stallbuch buch;
    private Stallmenue menue;
    private List<String> gesagt;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        kasse.gutschreiben(ANNA, 50_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        ablage = new SpeicherPferde();
        ablage.lege(Pferdestand.neu(ANNA, "black", "none", T0));
        werte = new AtomicReference<>(Pferdewerte.VORGABE);
        buch = new Stallbuch(ablage, werte::get, kasse, new Speicherzug());
        menue = baue(buch);
        gesagt = new ArrayList<>();
    }

    private Stallmenue baue(Stallbuch b) {
        return new Stallmenue(b, werte::get, x -> x + " M", Pferdestand.Eigenschaft::schluessel,
                () -> T0);
    }

    private Menuetafel seite(Stallmenue m, String seite) {
        return m.seite(ANNA, "Stallmeister Ulrich", seite, () -> true,
                (satz, einsatz) -> gesagt.add(satz.pfad()));
    }

    private Menuetafel seite(String seite) {
        return seite(menue, seite);
    }

    private static List<String> ziele(Menuetafel t) {
        List<String> z = new ArrayList<>();
        for (Menuetafel.Eintrag e : t.eintraege()) {
            if (e.ziel() instanceof Menuetafel.Ziel.Seite s) {
                z.add(s.name());
            }
        }
        return z;
    }

    private long gebucht() {
        return kasse.verlauf(ANNA, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.PFERD_TIERARZT).count();
    }

    @Test
    @DisplayName("31oz - Knopf nur bei verletzt, Pferd zeigt verletzt; Ja bucht einmal, Doppelklick nicht")
    void knopfUndJa() {
        Menuetafel gesund = seite(Stallmenue.START);
        assertFalse(ziele(gesund).contains(Stallmenue.TIERARZT));
        assertEquals(StallSatz.PFERD_ERKLAERUNG, gesund.eintraege().get(0).erklaerung());
        buch.verletze(ANNA, T0);
        Menuetafel verletzt = seite(Stallmenue.START);
        assertTrue(ziele(verletzt).contains(Stallmenue.TIERARZT), ziele(verletzt).toString());
        assertEquals(StallSatz.PFERD_ERKLAERUNG_VERLETZT,
                verletzt.eintraege().get(0).erklaerung());
        assertEquals(List.of("ptj:1000", Stallmenue.START), ziele(seite(Stallmenue.TIERARZT)));
        Menuetafel danach = seite("ptj:1000");
        assertNotNull(danach);
        assertEquals(List.of(StallSatz.GEHEILT.pfad()), gesagt);
        assertFalse(ziele(danach).contains(Stallmenue.TIERARZT));
        assertEquals(1L, gebucht());
        assertEquals(49_000L, kasse.guthaben(ANNA));
        gesagt.clear();
        assertNull(seite("ptj:1000"));
        assertEquals(List.of(StallSatz.NICHT_VERLETZT.pfad()), gesagt);
        assertEquals(1L, gebucht());
        assertEquals(StallSatz.NICHT_VERLETZT,
                Stallmenue.absage(Stallbuch.Bescheid.NICHT_VERLETZT));
    }

    @Test
    @DisplayName("31qa - Preis geaendert -> neue Ja-Seite, nichts gebucht; Steuerschuld sperrt nicht")
    void neuesAngebotUndSteuer() {
        buch.verletze(ANNA, T0);
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return ANNA.equals(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        Pferdewerte v = Pferdewerte.VORGABE;
        werte.set(new Pferdewerte(v.an(), v.kaufpreis(), v.stufenHoechstens(), v.stufe0(),
                v.stufe5(), v.stufenpreis(), v.ruestung(), v.felle(), v.abzeichen(), 1_200L,
                v.tierarztJeStufe(), v.umbenennen(), v.reichweite()));
        Menuetafel neu = seite("ptj:1000");
        assertEquals(List.of("ptj:1200", Stallmenue.START), ziele(neu));
        assertEquals(List.of(StallSatz.NEUES_ANGEBOT.pfad()), gesagt);
        assertEquals(0L, gebucht());
        assertNotNull(seite("ptj:1200"));
        assertEquals(1L, gebucht());
        assertFalse(ablage.stand(ANNA).orElseThrow().istVerletzt());
    }

    @Test
    @DisplayName("31qb - Ungewiss: eigener Satz (vielleicht gebucht), Startseite aus dem frischen Stand")
    void ungewiss() throws Exception {
        buch.verletze(ANNA, T0);
        Zug kamAn = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
        };
        Stallmenue m = baue(new Stallbuch(ablage, werte::get, kasse, kamAn));
        Menuetafel t = seite(m, "ptj:1000");
        assertEquals(List.of(StallSatz.TIERARZT_UNGEWISS.pfad()), gesagt);
        assertNotNull(t);
        assertFalse(ziele(t).contains(Stallmenue.TIERARZT), "frisch gelesen: gesund");
        String satz = Sprachprobe.nurText(Sprachprobe.spracheAusDemJar()
                .bau(StallSatz.TIERARZT_UNGEWISS, 1L, Einsatz.keine()).get(0));
        assertTrue(satz.contains("vielleicht gebucht"), satz);
    }

    @Test
    @DisplayName("31qc - angeschlossen: richteBahnCEin gibt der Wache die Verletzung ueber das Stallbuch")
    void angeschlossen() throws Exception {
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int ein = plugin.indexOf("private void richteBahnCEin()");
        int aus = plugin.indexOf("private List<String> uebernimmBahnC(");
        assertTrue(ein > 0 && aus > ein);
        String rumpf = plugin.substring(ein, aus);
        assertTrue(rumpf.contains("begleiterwache.gibVerletzung(wer -> {"), rumpf);
        assertTrue(rumpf.contains("if (stall.verletze(wer, uhr.instant())) {"), rumpf);
        assertTrue(rumpf.contains("pferdSaetze.verletzt().forEach(anwesend::sendMessage);"),
                rumpf);
        assertTrue(rumpf.contains("pferdSaetze.gibStand(stall::stand);"), rumpf);
    }
}
