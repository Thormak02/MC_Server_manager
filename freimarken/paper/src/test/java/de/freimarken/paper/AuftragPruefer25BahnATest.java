package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.Mitgliedseinstellungsablage;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherMitgliedseinstellungen;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.World;
import org.bukkit.entity.TextDisplay;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruefer 25 fuer Bahn A [10.12.2026, A27]: die Stiftertafel liest aus /mitglied gebremst,
 * [Ablehnen] nur vor dem Ende der Abnahmefrist, der eigene Dienst am letzten Tag und die
 * Takt-Abnahme live an beide Seiten.
 */
@DisplayName("Auftragsbrett/Stiftertafel - Pruefer 25: Bremse, Abnahmefrist (Bahn A, A27)")
class AuftragPruefer25BahnATest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final UUID BERT = new UUID(0L, 0xB1L);
    private static final Instant JETZT = Instant.parse("2026-12-10T10:00:00Z");

    private final SpeicherAuftraege echt = new SpeicherAuftraege();
    private final SpeicherKasse kasse = new SpeicherKasse(100_000L);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final AtomicReference<Instant> uhr = new AtomicReference<>(JETZT);
    private final Auftragsbuch buch = new Auftragsbuch(echt, kasse, treuhand,
            new Speicherzug(), () -> Auftragswerte.VORGABE, () -> 0, uhr::get);
    private final Set<UUID> da = new HashSet<>();
    private final List<String> boten = new ArrayList<>();
    private final Auftragmenue.Bote bote = (wer, satz, e) -> {
        if (!da.contains(wer)) {
            return false;
        }
        boten.add((wer.equals(GEBER) ? "Geber:" : "Nehmer:") + satz + ":" + text(satz, e));
        return true;
    };
    private final Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
            uhr::get, b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"), bote,
            k -> { });

    private static String text(Satz satz, Einsatz e) {
        StringBuilder b = new StringBuilder();
        Sprachprobe.spracheAusDemJar().bau(satz, 1L, e).forEach(z -> b.append(
                PlainTextComponentSerializer.plainText().serialize(z)));
        return b.toString();
    }

    private Auftrag dienst() {
        Auftragsbuch.Ergebnis r = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen");
        assertEquals(Auftragsbuch.Bescheid.GUT, r.bescheid());
        return r.auftrag();
    }

    private Auftrag fertig() {
        Auftrag a = dienst();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, a.id()).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(BERT, a.id()).bescheid());
        return echt.hole(a.id()).orElseThrow();
    }

    private Auftrag frisch(Auftrag a) {
        return echt.hole(a.id()).orElseThrow();
    }

    // --- 1a: die Bremse der Stiftertafel ------------------------------------------------

    /** Eine Uhr, die die Probe stellt. */
    private static final class Stelluhr extends Clock {
        final AtomicLong ms = new AtomicLong(JETZT.toEpochMilli());

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(ms.get());
        }
    }

    private static World welt() {
        TextDisplay anzeige = (TextDisplay) Proxy.newProxyInstance(
                AuftragPruefer25BahnATest.class.getClassLoader(),
                new Class<?>[] {TextDisplay.class}, (eigen, m, a) -> leer(m.getReturnType(),
                        m.getName()));
        return (World) Proxy.newProxyInstance(AuftragPruefer25BahnATest.class.getClassLoader(),
                new Class<?>[] {World.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "spawn" -> anzeige;
                    case "isChunkLoaded" -> true;
                    case "hashCode" -> 1;
                    case "equals" -> eigen == a[0];
                    default -> leer(m.getReturnType(), m.getName());
                });
    }

    private static Object leer(Class<?> typ, String name) {
        if (typ == boolean.class) {
            return "isValid".equals(name);
        }
        if (typ == int.class) {
            return 0;
        }
        if (typ == long.class) {
            return 0L;
        }
        if (typ == float.class) {
            return 0.0F;
        }
        if (typ == double.class) {
            return 0.0;
        }
        return null;
    }

    @Test
    @DisplayName("31kc-103 - /mitglied-Weg zehnmal binnen 10 s: genau 1 Lesen, danach liest"
            + " der naechste Schlag genau einmal; Start und Neuladen (erneuereJetzt) lesen"
            + " immer; nach 10 s liest der Befehl wieder selbst")
    void bremse() {
        assertEquals(10_000L, Stiftertafel.BEFEHL_MS);
        Stelluhr zeit = new Stelluhr();
        int[] gelesen = {0};
        SpeicherMitgliedseinstellungen ablage = new SpeicherMitgliedseinstellungen();
        java.util.function.Supplier<Mitgliedseinstellungsablage> zaehler = () -> {
            gelesen[0]++;
            return ablage;
        };
        Stiftertafel t = new Stiftertafel(welt(), new de.freimarken.kern.Rennstrecke.Punkt(0,
                -60, 0, 0.0F), zaehler, wer -> List.of(), () -> List.of("stifter"),
                Sprachprobe.spracheAusDemJar(), wer -> "Fred", Logger.getLogger("A27"), zeit);
        t.schlag();
        assertEquals(1, gelesen[0], "der erste Schlag (Start) liest");
        zeit.ms.addAndGet(60_000L);
        for (int i = 0; i < 10; i++) {
            t.erneuere();
            zeit.ms.addAndGet(900L);
        }
        assertEquals(2, gelesen[0], "zehn Befehle binnen 10 s: genau EIN Lesen");
        t.schlag();
        assertEquals(3, gelesen[0], "der naechste Schlag liest das Faellige");
        t.schlag();
        assertEquals(3, gelesen[0], "danach wieder erst nach ERNEUERN_MS");
        t.erneuereJetzt();
        t.erneuereJetzt();
        assertEquals(5, gelesen[0], "Neuladen liest immer");
        zeit.ms.addAndGet(Stiftertafel.BEFEHL_MS);
        t.erneuere();
        assertEquals(6, gelesen[0], "10 s nach dem letzten Lesen liest der Befehl selbst");
        t.erneuere();
        assertEquals(6, gelesen[0]);
    }

    @Test
    @DisplayName("31kc-104 - Quelltext: in der Stiftertafel liest und stellt genau EINE Stelle"
            + " (erneuereJetzt); das Neuladen ruft erneuereJetzt, kein ungebremstes erneuere"
            + " im Plugin; ablehnbar nur mit vier Argumenten")
    void quelltext() throws Exception {
        String tafel = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Stiftertafel.java"));
        assertEquals(1, zaehle(tafel, "lies();"), "eine Lesestelle");
        String jetzt = tafel.substring(tafel.indexOf("void erneuereJetzt() {"));
        jetzt = jetzt.substring(0, jetzt.indexOf("\n    }\n"));
        assertTrue(jetzt.contains("lies();") && jetzt.contains("setze();"), jetzt);
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(0, zaehle(plugin, "stiftertafel.erneuere();"));
        assertEquals(1, zaehle(plugin, "stiftertafel.erneuereJetzt();"));
        String menueQuelle = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Auftragmenue.java"));
        assertEquals(0, zaehle(menueQuelle, "static boolean ablehnbar(UUID wer, Auftrag a)"));
        // Jede Stelle (Erklaerung, Klick, Stand, Detailseite) mit vier Argumenten.
        List<Integer> argumente = new ArrayList<>();
        for (int i = menueQuelle.indexOf("ablehnbar("); i >= 0;
                i = menueQuelle.indexOf("ablehnbar(", i + 1)) {
            argumente.add(argumente(menueQuelle, i + "ablehnbar(".length()));
        }
        assertEquals(List.of(4, 4, 4, 4), argumente);
    }

    /** Zaehlt die Argumente ab der offenen Klammer - Kommas nur auf der ersten Ebene. */
    private static int argumente(String q, int ab) {
        int tiefe = 0;
        int kommas = 0;
        for (int i = ab; i < q.length(); i++) {
            char c = q.charAt(i);
            if (c == '(') {
                tiefe++;
            } else if (c == ')') {
                if (tiefe == 0) {
                    return kommas + 1;
                }
                tiefe--;
            } else if (c == ',' && tiefe == 0) {
                kommas++;
            }
        }
        return -1;
    }

    private static int zaehle(String text, String was) {
        return text.split(Pattern.quote(was), -1).length - 1;
    }

    // --- 1b: kein [Ablehnen] nach der Abnahmefrist ---------------------------------------

    @Test
    @DisplayName("31kc-105 - [Ablehnen] steht vor der Abnahmefrist und ist danach weg; die"
            + " Kachel sagt dann den Um-Satz (ohne {); [Abnehmen] bleibt; die alte"
            + " Ablehnen-Seite zeigt nur noch die Detailseite ohne [Ablehnen]")
    void ablehnenNachFrist() {
        Auftrag a = fertig();
        Menuetafel vor = menue.mein(GEBER, "K", a);
        assertEquals(AuftragSatz.ABLEHNEN_NAME, vor.imFach(13).orElseThrow().name());
        assertEquals(AuftragSatz.MEIN_FERTIG, vor.imFach(4).orElseThrow().erklaerung());
        assertTrue(Auftragmenue.ablehnbar(GEBER, a, buch, uhr.get()));

        uhr.set(JETZT.plus(Duration.ofDays(3)).minusSeconds(1));
        Menuetafel.Eintrag letzte = menue.mein(GEBER, "K", a).imFach(4).orElseThrow();
        assertEquals("Fertig gemeldet - Klick: abnehmen (1000 M an den Nehmer). Noch 1 Tage,"
                + " danach gilt er als abgenommen.", text(letzte.erklaerung(), letzte.einsatz()));

        uhr.set(buch.abnahmeBis(a));
        Menuetafel nach = menue.mein(GEBER, "K", a);
        assertTrue(nach.imFach(13).isEmpty(), "kein [Ablehnen] mehr");
        assertFalse(Auftragmenue.ablehnbar(GEBER, a, buch, uhr.get()));
        assertEquals(AuftragSatz.ABNEHMEN_NAME, nach.imFach(Schmiedmenue.FACH_JA).orElseThrow()
                .name());
        Menuetafel.Eintrag kachel = nach.imFach(4).orElseThrow();
        assertEquals(AuftragSatz.MEIN_FERTIG_HEUTE, kachel.erklaerung());
        String bild = text(kachel.erklaerung(), kachel.einsatz());
        assertEquals("Fertig gemeldet - die Abnahmefrist ist um, er gilt gleich als abgenommen"
                + " (1000 M an den Nehmer).", bild);
        assertFalse(bild.contains("{"));
        Menuetafel alt = menue.seite(GEBER, "K", Auftragmenue.ABLEHNEN + a.id(), () -> true,
                null, (satz, e) -> { });
        assertEquals(AuftragSatz.MEIN_FERTIG_HEUTE, alt.imFach(4).orElseThrow().erklaerung());
        assertTrue(alt.imFach(13).isEmpty(), "die alte Seite ohne [Ablehnen]");
        // Der Nehmer und ein Fremder lehnen nie ab - auch vor der Frist nicht.
        uhr.set(JETZT);
        assertFalse(Auftragmenue.ablehnbar(BERT, a, buch, uhr.get()));
        assertFalse(Auftragmenue.ablehnbar(GEBER, dienst(), buch, uhr.get()),
                "ein offener Dienst fragt die Frist gar nicht erst");
    }

    // --- 1c: der eigene Dienst am letzten Tag ---------------------------------------------

    @Test
    @DisplayName("31kc-106 - der eigene offene Dienst am Brett: noch N Tage, mit abgelaufener"
            + " Laufzeit der eigene Um-Satz statt noch 0 Tage (ohne {)")
    void eigenerDienstUm() {
        Auftrag a = dienst();
        Menuetafel.Eintrag vor = menue.liste(GEBER, "K", 0).imFach(0).orElseThrow();
        assertEquals(AuftragSatz.EIGENER_DIENST_ERKLAERUNG, vor.erklaerung());
        assertTrue(text(vor.erklaerung(), vor.einsatz()).contains("noch 14 Tage"));
        uhr.set(a.frist());
        Menuetafel.Eintrag um = menue.liste(GEBER, "K", 0).imFach(0).orElseThrow();
        assertEquals(AuftragSatz.EIGENER_DIENST_UM_ERKLAERUNG, um.erklaerung());
        String bild = text(um.erklaerung(), um.einsatz());
        assertEquals("1000 M hinterlegt - die Laufzeit ist um, das Brett gibt es dir gleich"
                + " zurueck. Klick: zurueckziehen", bild);
        assertFalse(bild.contains("{") || bild.contains("0 Tage"), bild);
        assertEquals(AuftragSatz.DIENST_UM_ERKLAERUNG, menue.liste(BERT, "K", 0).imFach(0)
                .orElseThrow().erklaerung(), "der Fremde sieht den Satz aus A26");
    }

    // --- 1d: die Takt-Abnahme live ---------------------------------------------------------

    @Test
    @DisplayName("31kc-107 - Takt-Abnahme nach der Frist: beide da - genau EINE Zeile je Seite,"
            + " danach wartet beim Beitritt nichts; ein zweiter Takt sendet nichts")
    void taktLive() {
        Auftrag a = fertig();
        buch.gelesen(a.id(), GEBER, Auftrag.Zustand.FERTIG);
        da.add(GEBER);
        da.add(BERT);
        uhr.set(buch.abnahmeBis(a));
        List<Auftragsbuch.Ergebnis> r = buch.abnahmefrist(uhr.get());
        assertEquals(1, r.size());
        r.forEach(e -> Auftragmenue.nachAbnahmefrist(buch, bote, b -> b + " M", e.auftrag()));
        assertEquals(List.of("Geber:BEITRITT_ABGENOMMEN:Dein Dienst " + a.id() + " ist"
                        + " abgenommen - 1000 M gingen aus der Treuhand an den Nehmer.",
                "Nehmer:NEHMER_ABGENOMMEN:Dein Dienst " + a.id() + " ist abgenommen - 1000 M"
                        + " sind auf deinem Konto."), boten);
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
        assertEquals(List.of(), buch.ungeleseneFuerNehmer(BERT));
        buch.abnahmefrist(uhr.get()).forEach(e -> Auftragmenue.nachAbnahmefrist(buch, bote,
                b -> b + " M", e.auftrag()));
        assertEquals(2, boten.size(), "doppelt? " + boten);
    }

    @Test
    @DisplayName("31kc-108 - Takt-Abnahme, beide abwesend: keine Zeile; der Geber bekommt seine"
            + " Marke im Zug (auch wenn er die Fertigmeldung schon gelesen hatte), der Nehmer"
            + " seine - beim Beitritt je der Abgenommen-Satz")
    void taktAbwesend() {
        Auftrag a = fertig();
        assertTrue(buch.gelesen(a.id(), GEBER, Auftrag.Zustand.FERTIG));
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
        uhr.set(buch.abnahmeBis(a));
        buch.abnahmefrist(uhr.get()).forEach(e -> Auftragmenue.nachAbnahmefrist(buch, bote,
                b -> b + " M", e.auftrag()));
        assertEquals(List.of(), boten);
        assertEquals(Auftrag.Zustand.ABGENOMMEN, frisch(a).zustand());
        assertEquals(1, buch.ungeleseneFuer(GEBER).size());
        assertEquals(AuftragSatz.BEITRITT_ABGENOMMEN,
                menue.hinweisFuerGeber(buch.ungeleseneFuer(GEBER).get(0)).satz());
        assertEquals(1, buch.ungeleseneFuerNehmer(BERT).size());
        assertEquals(AuftragSatz.NEHMER_ABGENOMMEN,
                menue.hinweisFuerNehmer(buch.ungeleseneFuerNehmer(BERT).get(0)).satz());
        da.add(GEBER);
        da.add(BERT);
        menue.liefereHinweise(GEBER);
        menue.liefereHinweise(BERT);
        assertEquals(2, boten.size(), boten.toString());
    }

    @Test
    @DisplayName("31kc-109 - von Hand abgenommen: der Geber bekommt KEINE Marke (er hat es"
            + " selbst getan); der Plugin-Takt ruft nachAbnahmefrist genau einmal, im GUT-Zweig"
            + " der Abnahmefrist")
    void vonHandOhneGebermarke() throws Exception {
        Auftrag a = fertig();
        assertTrue(buch.gelesen(a.id(), GEBER, Auftrag.Zustand.FERTIG));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.abnehmen(GEBER, a.id()).bescheid());
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
        String q = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        String ruf = "Auftragmenue.nachAbnahmefrist(buch, auftragBote, sprache::betrag, a);";
        assertEquals(1, zaehle(q, ruf));
        int abnahme = q.indexOf("buch.abnahmefrist(uhr.instant())");
        int stelle = q.indexOf(ruf);
        int gut = q.indexOf("case GUT -> {", abnahme);
        assertTrue(abnahme > 0 && abnahme < gut && gut < stelle
                && q.indexOf("case VERALTET", gut) > stelle, abnahme + " " + gut + " " + stelle);
    }
}
