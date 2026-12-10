package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsablage;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Dienste am Kontorschreiber [10.12.2026, A24]: einstellen (Wahl, Belohnung, Text Pflicht,
 * Ja-Seite) und annehmen (Detailseite, Ja-Seite) - ohne Spielerbefehl.
 */
@DisplayName("Auftragsbrett - Dienst einstellen und annehmen im Menue (Bahn A, A24)")
class AuftragDienstMenueBahnATest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final UUID BERT = new UUID(0L, 0xB1L);
    private static final UUID DORA = new UUID(0L, 0xD1L);
    private static final UUID TEAM = new UUID(0L, 0xE1L);
    private static final long START = 10_000L;

    private final SpeicherAuftraege echt = new SpeicherAuftraege();
    private final AtomicBoolean nimmAnWirft = new AtomicBoolean();
    private final SpeicherKasse kasse = new SpeicherKasse(START);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final Instant jetzt = Instant.parse("2026-12-10T10:00:00Z");
    private final Auftragsbuch buch = new Auftragsbuch(ablage(), kasse, treuhand,
            new Speicherzug(), () -> Auftragswerte.VORGABE, () -> 0, () -> jetzt);
    private final List<String> gesagt = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    /** Ein Dienst hat kein Muster: das Bild darf fuer ihn nie gefragt werden. */
    private final Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
            () -> jetzt, b -> b + " M", muster -> {
                if (muster == null) {
                    throw new NullPointerException("bild(null)");
                }
                return new Auftragmenue.Bild("Weizen", "wheat");
            }, (wer, satz, e) -> true, klagen::add);

    /** Die echte Ablage; nimmAn wirft auf Wunsch (ein Speicher, der stoert). */
    private Auftragsablage ablage() {
        return (Auftragsablage) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Auftragsablage.class}, (proxy, m, args) -> {
                    if ("nimmAn".equals(m.getName()) && nimmAnWirft.get()) {
                        throw new IllegalStateException("Speicher weg");
                    }
                    try {
                        return m.invoke(echt, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private Auftragmenue.Sager sag() {
        return (satz, werte) -> gesagt.add(satz.toString());
    }

    private Menuetafel seite(UUID wer, String seite, boolean nah) {
        return menue.seite(wer, "Kontorschreiber", seite, () -> nah, null, sag());
    }

    /** Der Dienst-Entwurf ueber die Fenster: Belohnung, dann Text. */
    private void entwurf(String belohnung, String text) {
        menue.dienstBegonnen(GEBER);
        assertTrue(menue.belohnungGesetzt(GEBER, belohnung, sag()), gesagt.toString());
        if (text != null) {
            assertTrue(menue.dienstTextGesetzt(GEBER, text, sag()), gesagt.toString());
        }
    }

    private Auftrag dienst() {
        entwurf("1000", "Zaun streichen");
        seite(GEBER, "aj:1100", true);
        assertEquals(List.of("EINGESTELLT"), gesagt);
        gesagt.clear();
        return echt.offene().get(0);
    }

    private static String ziel(Menuetafel t, int fach) {
        Menuetafel.Ziel z = t.imFach(fach).orElseThrow().ziel();
        return z instanceof Menuetafel.Ziel.Seite s ? s.name() : z.toString();
    }

    @Test
    @DisplayName("31kc-70 - die Liste fuehrt zur Wahl Ware oder Dienst; Ware geht den alten"
            + " Weg (ae), Dienst den neuen (ak)")
    void wahl() {
        Menuetafel liste = menue.liste(GEBER, "K", 0);
        assertEquals(AuftragSatz.EINSTELLEN_NAME, liste.imFach(29).orElseThrow().name());
        assertEquals(AuftragSatz.NEU_ERKLAERUNG, liste.imFach(29).orElseThrow().erklaerung());
        assertEquals("aw", ziel(liste, 29));
        Menuetafel wahl = seite(GEBER, "aw", true);
        assertEquals(AuftragSatz.WAHL_WARE_NAME, wahl.imFach(11).orElseThrow().name());
        assertEquals("ae", ziel(wahl, 11));
        assertEquals(AuftragSatz.WAHL_DIENST_NAME, wahl.imFach(15).orElseThrow().name());
        assertEquals("ak", ziel(wahl, 15));
        assertEquals(List.of(), gesagt);
    }

    @Test
    @DisplayName("31kc-71 - Dienst mit Text: Ja-Seite (Belohnung 1.000 + Gebuehr 100), Ja bucht"
            + " genau einen Dienst, Treuhand = Belohnung; ein Doppelklick findet keinen Entwurf")
    void einstellen() {
        entwurf("1000", "  Zaun streichen ");
        Menuetafel ja = seite(GEBER, "ab", true);
        assertEquals(AuftragSatz.DIENST_NAME, ja.imFach(4).orElseThrow().name());
        assertEquals(AuftragSatz.BESTAETIGUNG_ERKLAERUNG, ja.imFach(4).orElseThrow()
                .erklaerung());
        assertEquals("aj:1100", ziel(ja, 11));
        assertTrue(ja.imFach(13).isEmpty(), "kein Text-Knopf: der Text kam als Pflicht");

        seite(GEBER, "aj:1100", true);
        assertEquals(List.of("EINGESTELLT"), gesagt);
        assertEquals(1, echt.alle().size());
        Auftrag a = echt.alle().get(0);
        assertEquals(Auftrag.DIENST, a.art());
        assertEquals("Zaun streichen", a.text());
        assertEquals(1_000L, a.rest());
        assertEquals(1_000L, treuhand.stand());
        assertEquals(START - 1_100L, kasse.guthaben(GEBER));
        assertEquals(List.of(Buchungsgrund.AUFTRAG_GEBUEHR, Buchungsgrund.AUFTRAG_HINTERLEGT),
                kasse.verlauf(GEBER, 10).stream().map(b -> b.grund())
                        .filter(g -> g != Buchungsgrund.EROEFFNUNG).toList());
        assertTrue(menue.entwurf(GEBER).isEmpty());

        gesagt.clear();
        seite(GEBER, "aj:1100", true);
        assertEquals(List.of("KEIN_ENTWURF"), gesagt);
        assertEquals(1, echt.alle().size());
        assertEquals(START - 1_100L, kasse.guthaben(GEBER));
    }

    @Test
    @DisplayName("31kc-72 - Dienst ohne Text: das Fenster sagt DIENST_OHNE_TEXT; wer trotzdem"
            + " bucht, bekommt vom Buch UNGUELTIG - nichts gebucht, der Entwurf bleibt")
    void ohneText() {
        entwurf("1000", null);
        assertFalse(menue.dienstTextGesetzt(GEBER, "   ", sag()));
        assertEquals(List.of("DIENST_OHNE_TEXT"), gesagt);
        gesagt.clear();
        assertNull(seite(GEBER, "aj:1100", true));
        assertEquals(List.of("UNGUELTIG"), gesagt);
        assertEquals(0, echt.alle().size());
        assertEquals(START, kasse.guthaben(GEBER));
        assertEquals(0L, treuhand.stand());
        assertTrue(menue.entwurf(GEBER).isPresent(), "eine Absage ohne Buchung legt zurueck");
        assertEquals(Auftragsbuch.Bescheid.UNGUELTIG,
                buch.einstellenDienst(GEBER, 1_000L, " ").bescheid(), "der Kern selbst");
    }

    @Test
    @DisplayName("31kc-73 - gezeigter Preis veraltet: NEUER_PREIS und eine neue Ja-Seite,"
            + " nichts gebucht")
    void neuerPreis() {
        entwurf("1000", "Zaun streichen");
        Menuetafel neu = seite(GEBER, "aj:1049", true);
        assertEquals(List.of("NEUER_PREIS"), gesagt);
        assertEquals("aj:1100", ziel(neu, 11));
        assertEquals(0, echt.alle().size());
        assertEquals(START, kasse.guthaben(GEBER));
        assertTrue(menue.entwurf(GEBER).isPresent());
    }

    @Test
    @DisplayName("31kc-74 - am Brett: Dienst mit eigenem Bild, fremd zur Detailseite mit"
            + " [Annehmen] und ohne Liefern, der Geber zum Zurueckziehen und ohne Knopf;"
            + " Liefern auf einen Dienst greift nie in den Rucksack")
    void brett() {
        Auftrag a = dienst();
        buch.einstellen(GEBER, "muster-weizen", 5, 500L, "");
        Menuetafel fremd = menue.liste(BERT, "K", 0);
        assertEquals(AuftragSatz.DIENST_NAME, fremd.imFach(0).orElseThrow().name());
        assertEquals("writable_book", fremd.imFach(0).orElseThrow().gegenstand());
        assertEquals("aa:" + a.id(), ziel(fremd, 0));
        assertEquals(AuftragSatz.AUFTRAG_NAME, fremd.imFach(1).orElseThrow().name(),
                "die Ware bleibt, wie sie war");
        Menuetafel eigen = menue.liste(GEBER, "K", 0);
        assertEquals(AuftragSatz.EIGENER_DIENST_NAME, eigen.imFach(0).orElseThrow().name());
        assertEquals("az:" + a.id(), ziel(eigen, 0));
        assertEquals(AuftragSatz.DIENST_NAME,
                seite(GEBER, "az:" + a.id(), true).imFach(4).orElseThrow().name());

        Menuetafel detail = seite(BERT, "aa:" + a.id(), true);
        assertEquals(AuftragSatz.ANNEHMEN_NAME, detail.imFach(11).orElseThrow().name());
        assertEquals("an:" + a.id(), ziel(detail, 11));
        for (int f = 0; f < 27; f++) {
            detail.imFach(f).ifPresent(e -> assertTrue(e.name() != AuftragSatz.LIEFERN_NAME));
        }
        Menuetafel geber = seite(GEBER, "aa:" + a.id(), true);
        assertTrue(geber.imFach(11).isEmpty(), "der Geber bekommt keinen Knopf");

        List<String> griff = new ArrayList<>();
        menue.liefern(BERT, a, new Auftragmenue.Rucksack() {
            @Override
            public Auftragmenue.Ware nimm(String muster, int hoechstens) {
                griff.add("nimm");
                return new Auftragmenue.Ware(0, List.of());
            }

            @Override
            public List<de.freimarken.kern.Abholgut> gib(
                    List<de.freimarken.kern.Abholgut> stapel) {
                griff.add("gib");
                return List.of();
            }
        }, sag());
        assertEquals(List.of(), griff);
        assertEquals(List.of("UNGUELTIG"), gesagt);
    }

    @Test
    @DisplayName("31kc-75 - annehmen: Ja-Seite, Fremder GUT (nichts gebucht, vom Brett), ein"
            + " zweiter NICHT_OFFEN, der Geber EIGENER, fern FERN")
    void annehmen() {
        Auftrag a = dienst();
        Menuetafel ja = seite(BERT, "an:" + a.id(), true);
        assertEquals("ao:" + a.id(), ziel(ja, 11));

        assertNull(seite(BERT, "ao:" + a.id(), false));
        assertEquals(List.of("FERN"), gesagt);
        assertEquals(Auftrag.Zustand.OFFEN, echt.hole(a.id()).orElseThrow().zustand());

        gesagt.clear();
        seite(GEBER, "ao:" + a.id(), true);
        assertEquals(List.of("EIGENER"), gesagt);
        assertEquals(Auftrag.Zustand.OFFEN, echt.hole(a.id()).orElseThrow().zustand());

        gesagt.clear();
        long vorher = kasse.guthaben(BERT);
        Menuetafel danach = seite(BERT, "ao:" + a.id(), true);
        assertEquals(List.of("ANGENOMMEN"), gesagt);
        Auftrag b = echt.hole(a.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ANGENOMMEN, b.zustand());
        assertEquals(BERT, b.nehmer());
        assertEquals(vorher, kasse.guthaben(BERT));
        assertEquals(1_000L, treuhand.stand());
        assertEquals(AuftragSatz.LEER_NAME, danach.imFach(13).orElseThrow().name(),
                "angenommen haengt er nicht mehr am Brett");

        gesagt.clear();
        seite(DORA, "ao:" + a.id(), true);
        assertEquals(List.of("NICHT_OFFEN"), gesagt);
        assertEquals(BERT, echt.hole(a.id()).orElseThrow().nehmer());
    }

    @Test
    @DisplayName("31kc-76 - der im Menue angenommene Dienst ist fuer /auftrag entfernen"
            + " (A22) greifbar: entfernt, Belohnung an den Geber")
    void entfernen() {
        Auftrag a = dienst();
        seite(BERT, "ao:" + a.id(), true);
        AuftragBefehle befehle = new AuftragBefehle(() -> buch,
                wer -> wer.equals(GEBER) ? "Gerd" : "Bert", Sprachprobe.spracheAusDemJar(),
                Logger.getLogger("A24"), (wer, satz, einsatz) -> false);
        long vorher = kasse.guthaben(GEBER);
        String antwort = text(befehle.alsTeam(AuftragBefehle.RECHT::equals, TEAM,
                wer -> befehle.entferne(wer, a.id(), "Werbung im Text")));
        assertEquals(Auftrag.Zustand.ZURUECK, echt.hole(a.id()).orElseThrow().zustand(),
                antwort);
        assertEquals(vorher + 1_000L, kasse.guthaben(GEBER));
        assertEquals(0L, treuhand.stand());
    }

    @Test
    @DisplayName("31kc-77 - annehmen gestoert: eigener Satz vielleicht angenommen, eine Zeile"
            + " ins Protokoll")
    void ungewiss() {
        Auftrag a = dienst();
        nimmAnWirft.set(true);
        assertNull(seite(BERT, "ao:" + a.id(), true));
        assertEquals(List.of("ANNEHMEN_UNGEWISS"), gesagt);
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).contains("IllegalStateException"), klagen.get(0));
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(PlainTextComponentSerializer.plainText().serialize(z))
                .append('|'));
        return s.toString();
    }
}
