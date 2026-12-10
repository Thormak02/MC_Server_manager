package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Fertig-Frist nach der Annahme [10.12.2026, A26] und die eigenen Saetze statt
 * "noch 0 Tage" (A25-Offen).
 */
@DisplayName("Auftragsbrett - Fertig-Frist nach der Annahme, Frist um (Bahn A, A26)")
class AuftragFertigFristBahnATest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final UUID BERT = new UUID(0L, 0xB1L);
    private static final long START = 100_000L;
    private static final Instant JETZT = Instant.parse("2026-12-10T10:00:00Z");

    private final SpeicherAuftraege echt = new SpeicherAuftraege();
    private final SpeicherKasse kasse = new SpeicherKasse(START);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final AtomicReference<Instant> uhr = new AtomicReference<>(JETZT);
    private final AtomicReference<Auftragswerte> werte =
            new AtomicReference<>(Auftragswerte.VORGABE);
    private final Auftragsbuch buch = new Auftragsbuch(echt, kasse, treuhand,
            new Speicherzug(), werte::get, () -> 0, uhr::get);
    private final List<String> gesagt = new ArrayList<>();
    private final Set<UUID> da = new HashSet<>();
    private final List<String> boten = new ArrayList<>();
    private final Auftragmenue.Bote bote = (wer, satz, e) -> {
        if (!da.contains(wer)) {
            return false;
        }
        boten.add(wer + ":" + satz);
        return true;
    };
    private final Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
            uhr::get, b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"), bote,
            k -> { });

    private Auftragmenue.Sager sag() {
        return (satz, e) -> gesagt.add(satz.toString());
    }

    private Auftrag dienst() {
        Auftragsbuch.Ergebnis r = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen");
        assertEquals(Auftragsbuch.Bescheid.GUT, r.bescheid());
        return r.auftrag();
    }

    private Auftrag frisch(Auftrag a) {
        return echt.hole(a.id()).orElseThrow();
    }

    private void fertigFrist(int tage) {
        Auftragswerte v = Auftragswerte.VORGABE;
        werte.set(new Auftragswerte(v.an(), v.gebuehrProzent(), v.gebuehrMindestens(),
                v.belohnungMindestens(), v.laufzeitTage(), v.hoechstensOffenJeSpieler(),
                v.abnahmeTage(), v.hoechstensAngenommenJeSpieler(), tage));
    }

    private static String text(Satz satz, Einsatz e) {
        StringBuilder b = new StringBuilder();
        Sprachprobe.spracheAusDemJar().bau(satz, 1L, e).forEach(z -> b.append(
                PlainTextComponentSerializer.plainText().serialize(z)));
        return b.toString();
    }

    @Test
    @DisplayName("31kc-97 - Annahme setzt frist auf jetzt + 7 Tage; eine kuerzere Laufzeit"
            + " bleibt stehen; fertig-frist-tage 0 laesst die frist unveraendert")
    void fristBeimAnnehmen() {
        assertEquals(7, Auftragswerte.VORGABE.fertigFristTage());
        Auftrag a = dienst();
        assertEquals(JETZT.plus(Duration.ofDays(14)), a.frist());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, a.id()).bescheid());
        assertEquals(JETZT.plus(Duration.ofDays(7)), frisch(a).frist());

        Auftrag kurz = dienst();
        uhr.set(JETZT.plus(Duration.ofDays(10)));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, kurz.id()).bescheid());
        assertEquals(JETZT.plus(Duration.ofDays(14)), frisch(kurz).frist(),
                "die kuerzere Laufzeit bleibt");

        fertigFrist(0);
        Auftrag aus = dienst();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, aus.id()).bescheid());
        assertEquals(aus.frist(), frisch(aus).frist());
    }

    @Test
    @DisplayName("31kc-98 - ohne Fertigmeldung nach der Frist: der Rest geht genau einmal an"
            + " den Geber; der anwesende Nehmer hoert genau EINE Zeile, der abwesende die Marke"
            + " beim Beitritt; der Geber hat seine Marke")
    void ablaufOhneFertig() {
        Auftrag a = dienst();
        Auftrag b = dienst();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, a.id()).bescheid());
        long geberVorher = kasse.guthaben(GEBER);
        uhr.set(JETZT.plus(Duration.ofDays(7)).plusSeconds(1));
        List<Auftragsbuch.Ergebnis> erste = buch.ablaufen(uhr.get());
        assertEquals(1, erste.size(), "nur der angenommene; der offene laeuft 14 Tage");
        assertEquals(Auftragsbuch.Bescheid.GUT, erste.get(0).bescheid());
        assertEquals(Auftrag.Zustand.ABGELAUFEN, frisch(a).zustand());
        assertEquals(Auftrag.Zustand.OFFEN, frisch(b).zustand());
        assertEquals(geberVorher + 1_000L, kasse.guthaben(GEBER));
        assertEquals(List.of(), buch.ablaufen(uhr.get()), "ein zweiter Lauf findet nichts");
        assertEquals(geberVorher + 1_000L, kasse.guthaben(GEBER));
        assertEquals(1L, kasse.verlauf(GEBER, 50).stream()
                .filter(x -> x.grund() == Buchungsgrund.AUFTRAG_ERSTATTET).count());
        assertEquals(1, buch.ungeleseneFuer(GEBER).size(), "Geber: Marke/Live im Takt");

        // Der Nehmer ist da: genau eine Zeile, danach wartet beim Beitritt nichts.
        da.add(BERT);
        Auftragmenue.nehmerNachAblauf(buch, bote, erste.get(0).auftrag());
        assertEquals(List.of(BERT + ":NEHMER_ABGELAUFEN"), boten);
        assertEquals(List.of(), buch.ungeleseneFuerNehmer(BERT));
        // Der naechste Takt findet nichts mehr - der Plugin-Takt ruft je Ergebnis einmal.
        buch.ablaufen(uhr.get()).forEach(x -> Auftragmenue.nehmerNachAblauf(buch, bote,
                x.auftrag()));
        assertEquals(1, boten.size(), "Doppelt? die Zeile kam zweimal");
    }

    @Test
    @DisplayName("31kc-98a - Quelltext: der Plugin-Takt ruft nehmerNachAblauf genau einmal,"
            + " im GUT-Zweig des Ablaufs (nach buch.ablaufen, vor buch.abnahmefrist)")
    void taktRuftNehmer() throws Exception {
        String q = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        String ruf = "Auftragmenue.nehmerNachAblauf(buch, auftragBote, a);";
        assertEquals(1, q.split(java.util.regex.Pattern.quote(ruf), -1).length - 1);
        int ablauf = q.indexOf("buch.ablaufen(uhr.instant())");
        int abnahme = q.indexOf("buch.abnahmefrist(uhr.instant())");
        int stelle = q.indexOf(ruf);
        assertTrue(ablauf > 0 && ablauf < stelle && stelle < abnahme,
                ablauf + " < " + stelle + " < " + abnahme);
    }

    @Test
    @DisplayName("31kc-99 - der abwesende Nehmer: keine Zeile, die Marke bleibt fuer den"
            + " Beitritt")
    void nehmerAbwesend() {
        Auftrag a = dienst();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, a.id()).bescheid());
        uhr.set(JETZT.plus(Duration.ofDays(8)));
        List<Auftragsbuch.Ergebnis> r = buch.ablaufen(uhr.get());
        Auftragmenue.nehmerNachAblauf(buch, bote, r.get(0).auftrag());
        assertEquals(List.of(), boten);
        assertEquals(1, buch.ungeleseneFuerNehmer(BERT).size());
        assertEquals(AuftragSatz.NEHMER_ABGELAUFEN,
                menue.hinweisFuerNehmer(buch.ungeleseneFuerNehmer(BERT).get(0)).satz());
    }

    @Test
    @DisplayName("31kc-100 - die Ja-Seite des Annehmens nennt die Frist (7 Tage, bei kuerzerer"
            + " Laufzeit die Laufzeit); bei 0 der Satz ohne Frist; kein { uebrig")
    void jaSeiteNenntFrist() {
        Auftrag a = dienst();
        Menuetafel.Eintrag e = menue.annehmenJa("K", a).imFach(13).orElseThrow();
        assertEquals(AuftragSatz.ANNEHMEN_FRIST_ERKLAERUNG, e.erklaerung());
        assertEquals("Du uebernimmst den Dienst - melde ihn binnen 7 Tagen fertig, sonst geht er"
                + " an den Geber zurueck. 1000 M bekommst du, wenn der Geber ihn abnimmt.",
                text(e.erklaerung(), e.einsatz()));
        uhr.set(JETZT.plus(Duration.ofDays(11)));
        e = menue.annehmenJa("K", a).imFach(13).orElseThrow();
        assertTrue(text(e.erklaerung(), e.einsatz()).contains("binnen 3 Tagen"),
                text(e.erklaerung(), e.einsatz()));
        fertigFrist(0);
        e = menue.annehmenJa("K", a).imFach(13).orElseThrow();
        assertEquals(AuftragSatz.ANNEHMEN_ERKLAERUNG, e.erklaerung());
        assertFalse(text(e.erklaerung(), e.einsatz()).contains("{"));
    }

    @Test
    @DisplayName("31kc-101 - Frist um, Takt noch nicht gelaufen: eigene Saetze statt"
            + " noch 0 Tage (Nehmer, Geber, Brett); Ablehnen nach der Abnahmefrist sagt"
            + " ABNAHMEFRIST_UM und bucht nichts")
    void fristUm() {
        Auftrag offen = dienst();
        Auftrag a = dienst();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, a.id()).bescheid());
        uhr.set(JETZT.plus(Duration.ofDays(7)));
        assertEquals(AuftragSatz.MEIN_ANGENOMMEN_UM, menue.stand(BERT, frisch(a)).satz());
        assertEquals(AuftragSatz.MEIN_ANGENOMMEN_GEBER_UM, menue.stand(GEBER, frisch(a)).satz());
        assertEquals(AuftragSatz.DIENST_ERKLAERUNG, menue.annehmenJa("K", frisch(offen))
                .imFach(4).orElseThrow().erklaerung(), "der offene hat noch 7 Tage");
        uhr.set(JETZT.plus(Duration.ofDays(14)));
        Menuetafel.Eintrag kachel = menue.annehmenJa("K", frisch(offen)).imFach(4)
                .orElseThrow();
        assertEquals(AuftragSatz.DIENST_UM_ERKLAERUNG, kachel.erklaerung());
        for (var h : List.of(menue.stand(BERT, frisch(a)), menue.stand(GEBER, frisch(a)))) {
            assertFalse(text(h.satz(), h.werte()).contains("{"), h.toString());
        }
        assertFalse(text(kachel.erklaerung(), kachel.einsatz()).contains("{"));

        // Ablehnen nach der Abnahmefrist.
        uhr.set(JETZT);
        Auftrag f = dienst();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, f.id()).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(BERT, f.id()).bescheid());
        uhr.set(JETZT.plus(Duration.ofDays(3)).plusSeconds(1));
        long treuhandVorher = treuhand.stand();
        assertFalse(menue.ablehnen(GEBER, f.id(), "Zaun ist schief", sag()));
        assertEquals(List.of("ABNAHMEFRIST_UM"), gesagt);
        assertEquals(Auftrag.Zustand.FERTIG, frisch(f).zustand());
        assertEquals(treuhandVorher, treuhand.stand());
    }

    @Test
    @DisplayName("31kc-102 - config auftraege.fertig-frist-tage: unter 0 klagt (es gilt 7),"
            + " 0 und 30 ohne Klage; Neuladezeile")
    void konfiguration() {
        var falsch = Auftragsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                new StringReader("auftraege:\n  fertig-frist-tage: -1\n")), 5);
        assertEquals(7, falsch.werte().fertigFristTage());
        assertEquals(1, falsch.klagen().stream().filter(k -> k.startsWith(
                "auftraege.fertig-frist-tage ist ")).count(), falsch.klagen().toString());
        for (int gut : new int[] {0, 30}) {
            var e = Auftragsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                    new StringReader("auftraege:\n  fertig-frist-tage: " + gut + "\n")), 5);
            assertEquals(gut, e.werte().fertigFristTage());
            assertFalse(e.klagen().stream().anyMatch(k -> k.contains("fertig-frist")));
        }
        Auftragswerte v = Auftragswerte.VORGABE;
        fertigFrist(0);
        assertEquals(List.of("auftraege.fertig-frist-tage: 7 -> 0"),
                Auftragsliste.neuladezeilen(v, werte.get()));
    }
}
