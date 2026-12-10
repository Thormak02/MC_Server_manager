package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Dienstweg am Kontorschreiber [10.12.2026, A25]: Meine Auftraege, fertig melden (Nehmer),
 * abnehmen (Geber) - je mit Ja-Seite, ohne Spielerbefehl.
 */
@DisplayName("Auftragsbrett - Dienstweg im Menue: Meine Auftraege, fertig melden, abnehmen"
        + " (Bahn A, A25)")
class AuftragDienstwegBahnATest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final UUID BERT = new UUID(0L, 0xB1L);
    private static final UUID DORA = new UUID(0L, 0xD1L);
    private static final long START = 10_000L;

    private final SpeicherAuftraege echt = new SpeicherAuftraege();
    /** Name der Ablage-Methode, die werfen soll (null: keine). */
    private final AtomicReference<String> wirft = new AtomicReference<>();
    private final SpeicherKasse kasse = new SpeicherKasse(START);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final AtomicReference<Instant> uhr =
            new AtomicReference<>(Instant.parse("2026-12-10T10:00:00Z"));
    private final Auftragsbuch buch = new Auftragsbuch(ablage(), kasse, treuhand,
            new Speicherzug(), () -> Auftragswerte.VORGABE, () -> 0, uhr::get);
    private final List<String> gesagt = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    /** Wer gerade da ist; der Bote schreibt jede Zeile mit, die er wirklich sendet. */
    private final Set<UUID> da = new HashSet<>();
    private final List<String> boten = new ArrayList<>();
    private final Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
            uhr::get, b -> b + " M", muster -> {
                if (muster == null) {
                    throw new NullPointerException("bild(null) - ein Dienst hat kein Muster");
                }
                return new Auftragmenue.Bild("Weizen", "wheat");
            }, (wer, satz, e) -> {
                if (!da.contains(wer)) {
                    return false;
                }
                boten.add(wer + ":" + satz);
                return true;
            }, klagen::add);

    private Auftragsablage ablage() {
        return (Auftragsablage) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Auftragsablage.class}, (proxy, m, args) -> {
                    if (m.getName().equals(wirft.get())) {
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

    private Menuetafel seite(UUID wer, String seite) {
        return menue.seite(wer, "Kontorschreiber", seite, () -> true, null, sag());
    }

    private static String ziel(Menuetafel t, int fach) {
        Menuetafel.Ziel z = t.imFach(fach).orElseThrow().ziel();
        return z instanceof Menuetafel.Ziel.Seite s ? s.name() : z.toString();
    }

    /** Ein Dienst des Gebers (Belohnung 1.000), wahlweise schon von {@code nehmer} angenommen. */
    private Auftrag dienst(UUID geber, UUID nehmer, String text) {
        Auftragsbuch.Ergebnis r = buch.einstellenDienst(geber, 1_000L, text);
        assertEquals(Auftragsbuch.Bescheid.GUT, r.bescheid());
        if (nehmer != null) {
            assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(nehmer, r.auftrag().id())
                    .bescheid());
        }
        return echt.hole(r.auftrag().id()).orElseThrow();
    }

    private Auftrag.Zustand zustand(Auftrag a) {
        return echt.hole(a.id()).orElseThrow().zustand();
    }

    private long belohnungen(UUID wer) {
        return kasse.verlauf(wer, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.AUFTRAG_BELOHNUNG).count();
    }

    @Test
    @DisplayName("31kc-79 - die Liste fuehrt zu Meine Auftraege (Fach 33, am:0); die Seite zeigt"
            + " beide Rollen mit ihrem Stand, nie einen fremden, offenen oder Ware-Auftrag")
    void meineAuftraege() {
        Auftrag nehmer = dienst(GEBER, BERT, "Zaun streichen");
        Auftrag geber = dienst(BERT, DORA, "Dach decken");
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(DORA, geber.id()).bescheid());
        dienst(GEBER, DORA, "fremd");
        dienst(BERT, null, "noch offen");
        buch.einstellen(BERT, "muster-weizen", 5, 500L, "");

        Menuetafel liste = menue.liste(BERT, "K", 0);
        assertEquals(AuftragSatz.MEINE_NAME, liste.imFach(33).orElseThrow().name());
        assertEquals("am:0", ziel(liste, 33));

        Menuetafel meine = seite(BERT, "am:0");
        assertEquals(AuftragSatz.DIENST_NAME, meine.imFach(0).orElseThrow().name());
        assertEquals(AuftragSatz.MEIN_ANGENOMMEN, meine.imFach(0).orElseThrow().erklaerung());
        assertEquals("ar:" + nehmer.id(), ziel(meine, 0));
        assertEquals(AuftragSatz.MEIN_FERTIG, meine.imFach(1).orElseThrow().erklaerung());
        assertEquals("ar:" + geber.id(), ziel(meine, 1));
        assertTrue(meine.imFach(2).isEmpty(), "nur die zwei eigenen");
        assertEquals(AuftragSatz.MEIN_ANGENOMMEN_GEBER,
                seite(GEBER, "am:0").imFach(0).orElseThrow().erklaerung());
        assertEquals(AuftragSatz.MEIN_FERTIG_NEHMER,
                seite(DORA, "am:0").imFach(0).orElseThrow().erklaerung());
        assertEquals(AuftragSatz.MEINE_LEER_NAME,
                seite(new UUID(0L, 0x99L), "am:0").imFach(13).orElseThrow().name());
        assertEquals(List.of(), gesagt);
    }

    @Test
    @DisplayName("31kc-80 - der ganze Weg: angenommen -> fertig (Nehmer) -> abnehmen (Geber);"
            + " genau EINE Auszahlung, Treuhand leer, der zweite Klick bucht nichts; je eine"
            + " Live-Zeile an die anwesende Gegenseite, danach wartet beim Beitritt nichts")
    void ganzerWeg() {
        da.add(GEBER);
        da.add(BERT);
        Auftrag a = dienst(GEBER, BERT, "Zaun streichen");
        Menuetafel detail = seite(BERT, "ar:" + a.id());
        assertEquals(AuftragSatz.FERTIG_NAME, detail.imFach(11).orElseThrow().name());
        assertEquals("af:" + a.id(), ziel(detail, 11));
        assertEquals("ag:" + a.id(), ziel(seite(BERT, "af:" + a.id()), 11));
        assertTrue(seite(GEBER, "ar:" + a.id()).imFach(11).isEmpty(),
                "der Geber eines angenommenen hat keinen Knopf");

        seite(BERT, "ag:" + a.id());
        assertEquals(List.of("FERTIG_GEMELDET"), gesagt);
        assertEquals(Auftrag.Zustand.FERTIG, zustand(a));
        assertEquals(List.of(GEBER + ":AN_GEBER_FERTIG"), boten);
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER), "live gesagt = gelesen");

        gesagt.clear();
        boten.clear();
        seite(BERT, "ag:" + a.id());
        assertEquals(List.of("NICHT_OFFEN"), gesagt, "Doppelklick beim Fertigmelden");
        assertEquals(List.of(), boten);

        Menuetafel ab = seite(GEBER, "ar:" + a.id());
        assertEquals(AuftragSatz.ABNEHMEN_NAME, ab.imFach(11).orElseThrow().name());
        assertEquals("ah:" + a.id(), ziel(ab, 11));
        assertEquals("ai:" + a.id(), ziel(seite(GEBER, "ah:" + a.id()), 11));
        assertTrue(seite(BERT, "ar:" + a.id()).imFach(11).isEmpty(),
                "der Nehmer eines fertigen hat keinen Knopf");

        gesagt.clear();
        long vorher = kasse.guthaben(BERT);
        seite(GEBER, "ai:" + a.id());
        assertEquals(List.of("ABGENOMMEN"), gesagt);
        assertEquals(Auftrag.Zustand.ABGENOMMEN, zustand(a));
        assertEquals(vorher + 1_000L, kasse.guthaben(BERT));
        assertEquals(1L, belohnungen(BERT));
        assertEquals(0L, treuhand.stand());
        assertEquals(List.of(BERT + ":NEHMER_ABGENOMMEN"), boten);
        assertEquals(List.of(), buch.ungeleseneFuerNehmer(BERT));

        gesagt.clear();
        boten.clear();
        assertNull(seite(GEBER, "ai:" + a.id()));
        assertEquals(List.of("NICHT_OFFEN"), gesagt, "Doppelklick beim Abnehmen");
        assertEquals(vorher + 1_000L, kasse.guthaben(BERT));
        assertEquals(1L, belohnungen(BERT));
        assertEquals(List.of(), boten);
        assertEquals(AuftragSatz.MEINE_LEER_NAME,
                seite(BERT, "am:0").imFach(13).orElseThrow().name(), "abgenommen = erledigt");
    }

    @Test
    @DisplayName("31kc-81 - fertig nur der Nehmer, abnehmen nur der Geber: vertauscht oder"
            + " fremd -> NICHT_DEINER, nichts gebucht, keine Zeile")
    void rollen() {
        da.add(GEBER);
        da.add(BERT);
        da.add(DORA);
        Auftrag a = dienst(GEBER, BERT, "Zaun streichen");
        for (UUID falsch : List.of(GEBER, DORA)) {
            gesagt.clear();
            assertNull(seite(falsch, "ag:" + a.id()));
            assertEquals(List.of("NICHT_DEINER"), gesagt, falsch.toString());
            assertEquals(Auftrag.Zustand.ANGENOMMEN, zustand(a));
        }
        assertTrue(buch.fertigMelden(BERT, a.id()).bescheid() == Auftragsbuch.Bescheid.GUT);
        for (UUID falsch : List.of(BERT, DORA)) {
            gesagt.clear();
            assertNull(seite(falsch, "ai:" + a.id()));
            assertEquals(List.of("NICHT_DEINER"), gesagt, falsch.toString());
            assertEquals(Auftrag.Zustand.FERTIG, zustand(a));
        }
        assertEquals(0L, belohnungen(BERT));
        assertEquals(1_000L, treuhand.stand());
        assertEquals(List.of(), boten);
        assertEquals(AuftragSatz.MEINE_LEER_NAME,
                seite(DORA, "ar:" + a.id()).imFach(13).orElseThrow().name(),
                "ein Fremder sieht den Dienst nicht, nur seine (leeren) Auftraege");
    }

    @Test
    @DisplayName("31kc-82 - die Gegenseite ist nicht da: keine Zeile, die Marke bleibt, beim"
            + " Beitritt genau einmal")
    void offline() {
        Auftrag a = dienst(GEBER, BERT, "Zaun streichen");
        seite(BERT, "ag:" + a.id());
        assertEquals(List.of(), boten);
        assertEquals(1, buch.ungeleseneFuer(GEBER).size());
        da.add(GEBER);
        menue.liefereHinweise(GEBER);
        menue.liefereHinweise(GEBER);
        assertEquals(List.of(GEBER + ":BEITRITT_FERTIG"), boten);

        boten.clear();
        seite(GEBER, "ai:" + a.id());
        assertEquals(List.of(), boten, "der Nehmer ist nicht da");
        da.add(BERT);
        menue.liefereHinweise(BERT);
        menue.liefereHinweise(BERT);
        assertEquals(List.of(BERT + ":NEHMER_ABGENOMMEN"), boten);
    }

    @Test
    @DisplayName("31kc-83 - ABGELAUFEN auf den Dienstwegen (annehmen, fertig melden): eigener"
            + " Satz ohne Ware-Wortlaut, nichts gebucht")
    void abgelaufen() {
        Auftrag offen = dienst(GEBER, null, "Zaun streichen");
        Auftrag angenommen = dienst(GEBER, BERT, "Dach decken");
        uhr.set(uhr.get().plus(Duration.ofDays(15)));
        assertNull(seite(DORA, "ao:" + offen.id()));
        assertNull(seite(BERT, "ag:" + angenommen.id()));
        assertEquals(List.of("DIENST_ABGELAUFEN", "DIENST_ABGELAUFEN"), gesagt);
        assertEquals(Auftrag.Zustand.OFFEN, zustand(offen));
        assertEquals(Auftrag.Zustand.ANGENOMMEN, zustand(angenommen));
        assertEquals("Dieser Dienst ist abgelaufen - nichts gebucht.", PlainTextComponentSerializer
                .plainText().serialize(Sprachprobe.spracheAusDemJar()
                        .bau(AuftragSatz.DIENST_ABGELAUFEN, 1L, Einsatz.keine()).get(0)));
    }

    @Test
    @DisplayName("31kc-84 - wirft die Ablage beim Fertigmelden oder Abnehmen: DIENST_UNGEWISS"
            + " (vielleicht, sieh unter Meine Auftraege nach) und je genau eine Klage")
    void ungewiss() {
        Auftrag a = dienst(GEBER, BERT, "Zaun streichen");
        wirft.set("meldeFertig");
        assertNull(seite(BERT, "ag:" + a.id()));
        assertEquals(List.of("DIENST_UNGEWISS"), gesagt);
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).contains("IllegalStateException"), klagen.get(0));

        wirft.set(null);
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(BERT, a.id()).bescheid());
        wirft.set("nimmAb");
        gesagt.clear();
        klagen.clear();
        assertNull(seite(GEBER, "ai:" + a.id()));
        assertEquals(List.of("DIENST_UNGEWISS"), gesagt);
        assertEquals(1, klagen.size(), klagen.toString());
        assertEquals(0L, belohnungen(BERT));
    }

    @Test
    @DisplayName("31kc-85 - fern vom Kontorschreiber: FERN, nichts gebucht")
    void fern() {
        Auftrag a = dienst(GEBER, BERT, "Zaun streichen");
        assertNull(menue.seite(BERT, "K", "ag:" + a.id(), () -> false, null, sag()));
        assertEquals(List.of("FERN"), gesagt);
        assertEquals(Auftrag.Zustand.ANGENOMMEN, zustand(a));
    }
}
