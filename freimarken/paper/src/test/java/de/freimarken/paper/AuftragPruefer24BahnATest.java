package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruefer 24 [10.12.2026, A26]: der preisfreie Ja-Knopf, die Grenze je Nehmer, die Live-Zeile
 * an den Geber beim Annehmen und EINE Regel fuer den Dienst-Text.
 */
@DisplayName("Auftragsbrett - Pruefer 24: Ja ohne Preis, Annahmegrenze, Zeile an den Geber,"
        + " Dienst-Text (Bahn A, A26)")
class AuftragPruefer24BahnATest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final UUID BERT = new UUID(0L, 0xB1L);
    private static final long START = 100_000L;

    private final SpeicherAuftraege echt = new SpeicherAuftraege();
    private final SpeicherKasse kasse = new SpeicherKasse(START);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final AtomicReference<Instant> uhr =
            new AtomicReference<>(Instant.parse("2026-12-10T10:00:00Z"));
    private final AtomicReference<Auftragswerte> werte =
            new AtomicReference<>(Auftragswerte.VORGABE);
    private final Auftragsbuch buch = new Auftragsbuch(echt, kasse, treuhand,
            new Speicherzug(), werte::get, () -> 0, uhr::get);
    private final List<String> gesagt = new ArrayList<>();
    private final List<de.freimarken.paper.Einsatz> gesagtWerte = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    private final Set<UUID> da = new HashSet<>();
    private final List<String> boten = new ArrayList<>();
    private final Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
            uhr::get, b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"),
            (wer, satz, e) -> {
                if (!da.contains(wer)) {
                    return false;
                }
                boten.add(wer + ":" + satz);
                return true;
            }, klagen::add);

    private Auftragmenue.Sager sag() {
        return (satz, e) -> {
            gesagt.add(satz.toString());
            gesagtWerte.add(e);
        };
    }

    private Menuetafel seite(UUID wer, String seite) {
        return menue.seite(wer, "Kontorschreiber", seite, () -> true, null, sag());
    }

    private Auftrag dienst(String text) {
        Auftragsbuch.Ergebnis r = buch.einstellenDienst(GEBER, 1_000L, text);
        assertEquals(Auftragsbuch.Bescheid.GUT, r.bescheid());
        return r.auftrag();
    }

    private Auftrag frisch(Auftrag a) {
        return echt.hole(a.id()).orElseThrow();
    }

    private static final Pattern KLAMMER = Pattern.compile("\\{");

    /** Jeder Eintrag einer Tafel, Name UND Erklaerung, durch die Sprache aus dem Jar. */
    private static List<String> gerendert(Menuetafel t, List<LogRecord> protokoll) {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Logger logger = Logger.getLogger(Sprache.class.getName());
        Handler h = new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokoll.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(h);
        List<String> texte = new ArrayList<>();
        try {
            for (Menuetafel.Eintrag e : t.eintraege()) {
                for (Satz s : List.of(e.name(), e.erklaerung())) {
                    StringBuilder b = new StringBuilder();
                    sprache.bau(s, 1L, e.einsatz()).forEach(z -> b.append(
                            PlainTextComponentSerializer.plainText().serialize(z)));
                    texte.add(e.fach() + ":" + b);
                }
            }
        } finally {
            logger.removeHandler(h);
        }
        return texte;
    }

    @Test
    @DisplayName("31kc-90 - JEDE Ja-Seite des Bretts (annehmen, fertig, abnehmen, zurueck Ware"
            + " und Dienst, einstellen Ware und Dienst) durch die Sprache: kein { uebrig,"
            + " 0 SEVERE; annehmen/fertig/abnehmen tragen den preisfreien Ja-Satz")
    void jaSeiten() {
        Auftrag offen = dienst("Zaun streichen");
        Auftrag angenommen = dienst("Dach decken");
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, angenommen.id())
                .bescheid());
        Auftrag fertig = dienst("Brunnen putzen");
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, fertig.id()).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(BERT, fertig.id())
                .bescheid());
        Auftrag ware = buch.einstellen(GEBER, "muster-weizen", 5, 500L, "").auftrag();

        List<Menuetafel> preisfrei = List.of(
                menue.annehmenJa("K", frisch(offen)),
                menue.fertigJa(BERT, "K", frisch(angenommen)),
                menue.abnehmenJa(GEBER, "K", frisch(fertig)));
        List<Menuetafel> mitPreis = List.of(
                menue.zurueckJa("K", frisch(offen)),
                menue.zurueckJa("K", ware),
                menue.einstellenJa("K", new Auftragmenue.Entwurf("muster-weizen", 5, 500L, "")),
                menue.einstellenJa("K", new Auftragmenue.Entwurf(Auftrag.DIENST, null, 0,
                        700L, "Zaun streichen")));
        List<LogRecord> protokoll = new ArrayList<>();
        List<String> alle = new ArrayList<>();
        for (Menuetafel t : preisfrei) {
            assertEquals(AuftragSatz.JA_NAME, t.imFach(Schmiedmenue.FACH_JA).orElseThrow()
                    .name());
            List<String> texte = gerendert(t, protokoll);
            assertTrue(texte.contains(Schmiedmenue.FACH_JA + ":Ja"), texte.toString());
            alle.addAll(texte);
        }
        for (Menuetafel t : mitPreis) {
            assertEquals(MenueSatz.ORT_JA_NAME, t.imFach(Schmiedmenue.FACH_JA).orElseThrow()
                    .name());
            List<String> texte = gerendert(t, protokoll);
            assertTrue(texte.stream().anyMatch(x -> x.startsWith(Schmiedmenue.FACH_JA
                    + ":Ja, fuer ") && x.endsWith(" M")), texte.toString());
            alle.addAll(texte);
        }
        int eintraege = 0;
        for (Menuetafel t : preisfrei) {
            eintraege += t.eintraege().size();
        }
        for (Menuetafel t : mitPreis) {
            eintraege += t.eintraege().size();
        }
        assertTrue(eintraege >= 7 * 3, "zu wenig Eintraege: " + eintraege);
        assertEquals(2 * eintraege, alle.size(), alle.toString());
        assertEquals(List.of(), alle.stream().filter(x -> KLAMMER.matcher(x).find()).toList());
        assertEquals(0L, protokoll.stream().filter(r -> r.getLevel() == Level.SEVERE).count(),
                protokoll.stream().map(LogRecord::getMessage).toList().toString());
    }

    @Test
    @DisplayName("31kc-91 - Grenze 3: die vierte Annahme sagt den Satz woertlich, bucht nichts,"
            + " der Dienst bleibt OFFEN; ein fertig gemeldeter zaehlt nicht; 0 = frei")
    void grenze() {
        assertEquals(3, Auftragswerte.VORGABE.hoechstensAngenommenJeSpieler());
        List<Auftrag> d = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            d.add(dienst("Dienst " + i));
        }
        for (int i = 0; i < 3; i++) {
            seite(BERT, Auftragmenue.ANNEHMEN_JA + d.get(i).id());
        }
        assertEquals(List.of("ANGENOMMEN", "ANGENOMMEN", "ANGENOMMEN"), gesagt);
        gesagt.clear();
        gesagtWerte.clear();
        long kasseVorher = kasse.guthaben(BERT);
        long treuhandVorher = treuhand.stand();
        assertNull(seite(BERT, Auftragmenue.ANNEHMEN_JA + d.get(3).id()));
        assertEquals(List.of("DIENST_HOECHSTZAHL"), gesagt);
        assertEquals("Du hast schon 3 angenommene Dienste - melde erst einen fertig.",
                PlainTextComponentSerializer.plainText().serialize(Sprachprobe
                        .spracheAusDemJar().bau(AuftragSatz.DIENST_HOECHSTZAHL, 1L,
                                gesagtWerte.get(0)).get(0)));
        assertEquals(Auftrag.Zustand.OFFEN, frisch(d.get(3)).zustand());
        assertNull(frisch(d.get(3)).nehmer());
        assertEquals(kasseVorher, kasse.guthaben(BERT));
        assertEquals(treuhandVorher, treuhand.stand());
        assertEquals(List.of(), klagen);

        // FERTIG zaehlt nicht mehr: einer fertig gemeldet, dann geht die vierte durch.
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(BERT, d.get(0).id())
                .bescheid());
        gesagt.clear();
        seite(BERT, Auftragmenue.ANNEHMEN_JA + d.get(3).id());
        assertEquals(List.of("ANGENOMMEN"), gesagt);
        assertEquals(Auftrag.Zustand.ANGENOMMEN, frisch(d.get(3)).zustand());
        assertEquals(Auftragsbuch.Bescheid.HOECHSTZAHL, buch.annehmen(BERT, d.get(4).id())
                .bescheid());
        assertEquals(3L, buch.annehmen(BERT, d.get(4).id()).zahl());

        // 0 = keine Grenze.
        Auftragswerte v = Auftragswerte.VORGABE;
        werte.set(new Auftragswerte(v.an(), v.gebuehrProzent(), v.gebuehrMindestens(),
                v.belohnungMindestens(), v.laufzeitTage(), v.hoechstensOffenJeSpieler(),
                v.abnahmeTage(), 0));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, d.get(4).id()).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(BERT, d.get(5).id()).bescheid());
    }

    @Test
    @DisplayName("31kc-92 - Annehmen: der anwesende Geber hoert genau EINE Zeile, der"
            + " abwesende keine; keine Marke fuer den Beitritt")
    void zeileAnDenGeber() {
        Auftrag a = dienst("Zaun streichen");
        da.add(GEBER);
        seite(BERT, Auftragmenue.ANNEHMEN_JA + a.id());
        assertEquals(List.of(GEBER + ":AN_GEBER_ANGENOMMEN"), boten);
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
        assertEquals("Dein Dienst " + a.id() + " wurde angenommen - unter Meine Auftraege am"
                + " Kontorschreiber siehst du den Stand.", PlainTextComponentSerializer
                .plainText().serialize(Sprachprobe.spracheAusDemJar().bau(
                        AuftragSatz.AN_GEBER_ANGENOMMEN, 1L,
                        de.freimarken.paper.Einsatz.von("nr", a.id())).get(0)));

        boten.clear();
        da.clear();
        Auftrag b = dienst("Dach decken");
        seite(BERT, Auftragmenue.ANNEHMEN_JA + b.id());
        assertEquals(List.of(), boten);
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
        assertEquals(List.of("ANGENOMMEN", "ANGENOMMEN"), gesagt);
    }

    @Test
    @DisplayName("31kc-93 - Dienst-Text nur aus (char) 0x200B, nur aus (char) 0x00A0 oder mit"
            + " (char) 0x202E: Buch, Fenster und Entwurf weisen ab, nichts gebucht; ein echter"
            + " Text geht ueberall durch")
    void dienstText() {
        List<String> schlecht = List.of(String.valueOf((char) 0x200B),
                String.valueOf((char) 0x00A0) + (char) 0x00A0,
                "Zaun " + (char) 0x202E + "streichen", " ", "");
        for (String t : schlecht) {
            assertFalse(Auftragsbuch.dienstTextBrauchbar(t), "Regel: " + t.codePoints()
                    .boxed().toList());
            assertEquals(Auftragsbuch.Bescheid.UNGUELTIG, buch.einstellenDienst(GEBER, 1_000L,
                    t).bescheid());
            assertTrue(Auftragmenue.dienstTexteingabe().pruefe(t).bescheid()
                    != Texteingabe.Bescheid.GUT, "Fenster: " + t.codePoints().boxed().toList());
            menue.dienstBegonnen(GEBER);
            gesagt.clear();
            assertFalse(menue.dienstTextGesetzt(GEBER, t, sag()));
            assertEquals(List.of("DIENST_OHNE_TEXT"), gesagt);
        }
        assertEquals(START, kasse.guthaben(GEBER));
        assertEquals(0L, treuhand.stand());
        assertEquals(List.of(), buch.offene());

        assertTrue(Auftragsbuch.dienstTextBrauchbar("Zaun streichen"));
        assertEquals(Texteingabe.Bescheid.GUT,
                Auftragmenue.dienstTexteingabe().pruefe("Zaun streichen").bescheid());
        menue.dienstBegonnen(GEBER);
        assertTrue(menue.dienstTextGesetzt(GEBER, "Zaun streichen", sag()));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.einstellenDienst(GEBER, 1_000L,
                "Zaun streichen").bescheid());
        // Die Ware darf ohne Text bleiben.
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.einstellen(GEBER, "muster-weizen", 5,
                500L, "").bescheid());
    }

    private static int zaehle(String text, String nadel) {
        Matcher m = Pattern.compile(Pattern.quote(nadel)).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    @Test
    @DisplayName("31kc-94 - Quelltext: die Dienst-Text-Regel ist EINMAL gebaut (Auftragsbuch)"
            + " und wird von stelleEin, dem Fenster und dem Entwurf gefragt; kein isBlank mehr"
            + " im Entwurf")
    void eineRegel() throws Exception {
        String kern = Files.readString(Path.of(
                "../core/src/main/java/de/freimarken/kern/Auftragsbuch.java"));
        String menueQuelle = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Auftragmenue.java"));
        assertEquals(1, zaehle(kern, "static boolean dienstTextBrauchbar("));
        assertEquals(1, zaehle(kern, "!dienstTextBrauchbar(text)"));
        assertEquals(1, zaehle(menueQuelle, "Auftragsbuch::dienstTextBrauchbar"));
        assertEquals(1, zaehle(menueQuelle, "!Auftragsbuch.dienstTextBrauchbar(text)"));
        int von = menueQuelle.indexOf("boolean dienstTextGesetzt(");
        int bis = menueQuelle.indexOf("boolean belohnungGesetzt(", von);
        assertTrue(von > 0 && bis > von);
        assertFalse(menueQuelle.substring(von, bis).contains("isBlank"));
        int fenster = menueQuelle.indexOf("static Texteingabe dienstTexteingabe(");
        assertTrue(menueQuelle.substring(fenster, menueQuelle.indexOf("}", fenster))
                .contains("Auftragsbuch::dienstTextBrauchbar"));
    }

    private static Auftragsliste.Ergebnis lies(String yaml) {
        return Auftragsliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)), 5);
    }

    @Test
    @DisplayName("31kc-95 - config auftraege.hoechstens-angenommen-je-spieler: unter 0 klagt"
            + " (es gilt 3), 0 und 5 ohne Klage; Neuladezeile; Startbericht nennt die Grenze")
    void konfiguration() {
        var falsch = lies("auftraege:\n  hoechstens-angenommen-je-spieler: -1\n");
        assertEquals(3, falsch.werte().hoechstensAngenommenJeSpieler());
        assertEquals(1, falsch.klagen().stream().filter(k -> k.startsWith(
                "auftraege.hoechstens-angenommen-je-spieler ist ")).count(), falsch.klagen()
                .toString());
        for (int gut : new int[] {0, 5}) {
            var e = lies("auftraege:\n  hoechstens-angenommen-je-spieler: " + gut + "\n");
            assertEquals(gut, e.werte().hoechstensAngenommenJeSpieler());
            assertFalse(e.klagen().stream().anyMatch(k -> k.contains("angenommen")),
                    e.klagen().toString());
        }
        assertTrue(lies("auftraege:\n  hoechstens-angenommen-je-spieler: 0\n").bericht()
                .stream().anyMatch(z -> z.contains(", Dienste ohne Annahmegrenze,")));
        assertTrue(lies("auftraege:\n  an: true\n").bericht().stream().anyMatch(z -> z
                .contains(", hoechstens 3 angenommene Dienste je Spieler,")));
        Auftragswerte v = Auftragswerte.VORGABE;
        Auftragswerte neu = new Auftragswerte(v.an(), v.gebuehrProzent(),
                v.gebuehrMindestens(), v.belohnungMindestens(), v.laufzeitTage(),
                v.hoechstensOffenJeSpieler(), v.abnahmeTage(), 5, v.fertigFristTage());
        assertEquals(List.of("auftraege.hoechstens-angenommen-je-spieler: 3 -> 5"),
                Auftragsliste.neuladezeilen(v, neu));
        assertEquals(List.of(), Auftragsliste.neuladezeilen(v, v));
    }
}
