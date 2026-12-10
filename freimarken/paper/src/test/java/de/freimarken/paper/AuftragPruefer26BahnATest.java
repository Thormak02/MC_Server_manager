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
 * Pruefer 26 [10.12.2026, A28]: Fuellbuchstaben im Dienst-Text (Buch, Fenster, Entwurf und
 * der gekuerzte Text der Auftragstafel), der eigene Satz bei Annahmegrenze 1 und die
 * Nahtprobe der Zeile an den Geber.
 */
@DisplayName("Auftragsbrett - Pruefer 26: Fuellbuchstaben, Grenze 1, Naht der Geberzeile"
        + " (Bahn A, A28)")
class AuftragPruefer26BahnATest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final UUID BERT = new UUID(0L, 0xB1L);
    private static final long START = 100_000L;
    /** Die fuenf Fuellbuchstaben aus dem Befund, als Codepunkte. */
    private static final int[] FUELLER = {0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800};
    private static final Pattern KLAMMER = Pattern.compile("\\{");

    private final SpeicherAuftraege echt = new SpeicherAuftraege();
    private final SpeicherKasse kasse = new SpeicherKasse(START);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final AtomicReference<Instant> uhr =
            new AtomicReference<>(Instant.parse("2026-12-10T10:00:00Z"));
    private final AtomicReference<Auftragswerte> werte =
            new AtomicReference<>(Auftragswerte.VORGABE);
    private final Auftragsbuch buch = new Auftragsbuch(echt, kasse, treuhand,
            new Speicherzug(), werte::get, () -> 0, uhr::get);
    private final List<Satz> gesagt = new ArrayList<>();
    private final List<Einsatz> gesagtWerte = new ArrayList<>();
    private final Set<UUID> da = new HashSet<>();
    private final List<Satz> botenSaetze = new ArrayList<>();
    private final List<Einsatz> botenWerte = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    private final Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
            uhr::get, b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"),
            (wer, satz, e) -> {
                if (!da.contains(wer)) {
                    return false;
                }
                botenSaetze.add(satz);
                botenWerte.add(e);
                return true;
            }, klagen::add);

    private Auftragmenue.Sager sag() {
        return (satz, e) -> {
            gesagt.add(satz);
            gesagtWerte.add(e);
        };
    }

    private Menuetafel seite(UUID wer, String seite) {
        return menue.seite(wer, "Kontorschreiber", seite, () -> true, null, sag());
    }

    private Auftrag dienst(String text) {
        Auftragsbuch.Ergebnis r = buch.einstellenDienst(GEBER, 1_000L, text);
        assertEquals(Auftragsbuch.Bescheid.GUT, r.bescheid(), text);
        return r.auftrag();
    }

    private static String fueller(int c, int mal) {
        return String.valueOf((char) c).repeat(mal);
    }

    /** Satz und Einsatz durch die Sprache aus dem Jar; SEVERE-Zeilen in {@code protokoll}. */
    private static String gerendert(Satz satz, Einsatz e, List<LogRecord> protokoll) {
        Logger logger = Logger.getLogger(Sprache.class.getName());
        Handler h = new Handler() {
            @Override
            public void publish(LogRecord r) {
                protokoll.add(r);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(h);
        try {
            StringBuilder b = new StringBuilder();
            Sprachprobe.spracheAusDemJar().bau(satz, 1L, e).forEach(z -> b.append(
                    PlainTextComponentSerializer.plainText().serialize(z)));
            return b.toString();
        } finally {
            logger.removeHandler(h);
        }
    }

    private static long schwere(List<LogRecord> protokoll) {
        return protokoll.stream().filter(r -> r.getLevel() == Level.SEVERE).count();
    }

    @Test
    @DisplayName("31kc-119 - Dienst-Text nur aus EINEM Fuellbuchstaben (0x115F, 0x1160, 0x3164,"
            + " 0xFFA0, 0x2800), allein, doppelt und mit Leerzeichen gemischt: Buch, Fenster"
            + " und Entwurf weisen ab, nichts gebucht")
    void fuellerAbgewiesen() {
        List<String> schlecht = new ArrayList<>();
        for (int c : FUELLER) {
            schlecht.add(fueller(c, 1));
            schlecht.add(fueller(c, 3));
            schlecht.add(fueller(c, 1) + " " + fueller(c, 1) + " ");
            schlecht.add(" " + fueller(c, 2) + (char) 0x00A0 + fueller(0x3164, 1));
        }
        assertEquals(20, schlecht.size());
        for (String t : schlecht) {
            String wo = t.codePoints().boxed().toList().toString();
            assertFalse(Auftragsbuch.dienstTextBrauchbar(t), "Regel: " + wo);
            assertEquals(Auftragsbuch.Bescheid.UNGUELTIG, buch.einstellenDienst(GEBER, 1_000L,
                    t).bescheid(), "Buch: " + wo);
            assertTrue(Auftragmenue.dienstTexteingabe().pruefe(t).bescheid()
                    != Texteingabe.Bescheid.GUT, "Fenster: " + wo);
            menue.dienstBegonnen(GEBER);
            gesagt.clear();
            assertFalse(menue.dienstTextGesetzt(GEBER, t, sag()), "Entwurf: " + wo);
            assertEquals(List.of(AuftragSatz.DIENST_OHNE_TEXT), gesagt, wo);
        }
        assertEquals(START, kasse.guthaben(GEBER));
        assertEquals(0L, treuhand.stand());
        assertEquals(List.of(), buch.offene());
    }

    @Test
    @DisplayName("31kc-120 - ein sichtbares Wort neben Fuellbuchstaben ist brauchbar: \"Zaun\""
            + " + 0x3164 geht durch Regel, Fenster, Entwurf und Buch")
    void mitWortBrauchbar() {
        for (int c : FUELLER) {
            String t = "Zaun" + fueller(c, 1);
            assertTrue(Auftragsbuch.dienstTextBrauchbar(t), "Regel " + c);
        }
        String t = "Zaun" + fueller(0x3164, 1);
        assertEquals(Texteingabe.Bescheid.GUT, Auftragmenue.dienstTexteingabe().pruefe(t)
                .bescheid());
        menue.dienstBegonnen(GEBER);
        assertTrue(menue.dienstTextGesetzt(GEBER, t, sag()));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.einstellenDienst(GEBER, 1_000L, t)
                .bescheid());
    }

    @Test
    @DisplayName("31kc-121 - Auftragstafel: 30x 0x3164 + \"Zaun\" besteht als Ganzes, sein"
            + " Schnitt nicht - keine Zeile; voller Text schlecht hinter der Schnittstelle"
            + " (0x202E): keine Zeile; ein langer brauchbarer Text bleibt, gekuerzt")
    void tafelSchnitt() {
        Instant t0 = uhr.get();
        String fuellLang = fueller(0x3164, 30) + "Zaun";
        assertTrue(Auftragsbuch.dienstTextBrauchbar(fuellLang), "als Ganzes brauchbar");
        assertFalse(Auftragsbuch.dienstTextBrauchbar(Auftragstafel.schnitt(fuellLang)),
                "der Schnitt nicht");
        String hintenSchlecht = "Den grossen Zaun am Hafen " + (char) 0x202E + "streichen";
        assertTrue(Auftragsbuch.dienstTextBrauchbar(Auftragstafel.schnitt(hintenSchlecht)),
                "der Schnitt ist brauchbar");
        assertFalse(Auftragsbuch.dienstTextBrauchbar(hintenSchlecht), "das Ganze nicht");
        String gut = "Den grossen Zaun am Hafen streichen, bitte gruen";
        Auftrag fuell = new Auftrag(9L, GEBER, Auftrag.DIENST, null, 0, 0, fuellLang, 100L,
                100L, 0L, Auftrag.Zustand.OFFEN, t0, t0, null, null);
        Auftrag hinten = new Auftrag(10L, GEBER, Auftrag.DIENST, null, 0, 0, hintenSchlecht,
                100L, 100L, 0L, Auftrag.Zustand.OFFEN, t0, t0, null, null);
        Auftrag lang = new Auftrag(8L, GEBER, Auftrag.DIENST, null, 0, 0, gut, 100L, 100L, 0L,
                Auftrag.Zustand.OFFEN, t0, t0, null, null);
        assertEquals(List.of(lang), Auftragstafel.auswahl(List.of(lang, fuell), 5));
        assertEquals(List.of(lang), Auftragstafel.auswahl(List.of(lang, hinten), 5));
        assertEquals("Den grossen Zaun am H...", Auftragstafel.kurz(gut));
        assertEquals("Den grossen Zaun am H", Auftragstafel.schnitt(gut));
        assertEquals("Dienst 4", Auftragstafel.schnitt("  Dienst 4 "));
        // Das Buch nimmt den Fuelltext mit Wort an - die Tafel ist der Riegel dahinter.
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.einstellenDienst(GEBER, 1_000L,
                fuellLang).bescheid());
        assertEquals(List.of(), Auftragstafel.auswahl(buch.offene(), 5));
    }

    @Test
    @DisplayName("31kc-122 - Grenze 1: die zweite Annahme sagt den EIGENEN Satz (gerendert,"
            + " kein {, 0 SEVERE); Grenze 3 sagt den alten mit der Zahl; der Startbericht sagt"
            + " \"1 angenommener Dienst\"")
    void grenzeEins() {
        Auftragswerte v = Auftragswerte.VORGABE;
        werte.set(new Auftragswerte(v.an(), v.gebuehrProzent(), v.gebuehrMindestens(),
                v.belohnungMindestens(), v.laufzeitTage(), v.hoechstensOffenJeSpieler(),
                v.abnahmeTage(), 1, v.fertigFristTage()));
        Auftrag a = dienst("Zaun streichen");
        Auftrag b = dienst("Dach decken");
        seite(BERT, Auftragmenue.ANNEHMEN_JA + a.id());
        gesagt.clear();
        gesagtWerte.clear();
        assertNull(seite(BERT, Auftragmenue.ANNEHMEN_JA + b.id()));
        assertEquals(List.of(AuftragSatz.DIENST_HOECHSTZAHL_EINS), gesagt);
        List<LogRecord> protokoll = new ArrayList<>();
        String eins = gerendert(gesagt.get(0), gesagtWerte.get(0), protokoll);
        assertEquals("Du hast schon einen angenommenen Dienst - melde ihn erst fertig.", eins);
        assertEquals(Auftrag.Zustand.OFFEN, echt.hole(b.id()).orElseThrow().zustand());

        // Grenze 3: der alte Satz, die Zahl an der Naht eingesetzt.
        werte.set(Auftragswerte.VORGABE);
        Auftrag c = dienst("Brunnen putzen");
        Auftrag d = dienst("Heu wenden");
        seite(BERT, Auftragmenue.ANNEHMEN_JA + b.id());
        seite(BERT, Auftragmenue.ANNEHMEN_JA + c.id());
        gesagt.clear();
        gesagtWerte.clear();
        assertNull(seite(BERT, Auftragmenue.ANNEHMEN_JA + d.id()));
        assertEquals(List.of(AuftragSatz.DIENST_HOECHSTZAHL), gesagt);
        String drei = gerendert(gesagt.get(0), gesagtWerte.get(0), protokoll);
        assertEquals("Du hast schon 3 angenommene Dienste - melde erst einen fertig.", drei);
        assertFalse(KLAMMER.matcher(eins + drei).find());
        assertEquals(0L, schwere(protokoll), protokoll.toString());
        assertEquals(AuftragSatz.DIENST_HOECHSTZAHL, Auftragmenue.hoechstzahlSatz(2L));
        assertEquals(AuftragSatz.DIENST_HOECHSTZAHL_EINS, Auftragmenue.hoechstzahlSatz(1L));
        assertEquals(List.of(), klagen);

        var bericht = Auftragsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                new StringReader("auftraege:\n  hoechstens-angenommen-je-spieler: 1\n")), 5)
                .bericht();
        assertTrue(bericht.stream().anyMatch(z -> z.contains(
                ", hoechstens 1 angenommener Dienst je Spieler,")), bericht.toString());
    }

    @Test
    @DisplayName("31kc-123 - Naht der Geberzeile: der Einsatz, den der BOTE beim Annehmen"
            + " bekommt, gerendert durch die Jar-Sprache - die Nummer steht drin, kein {,"
            + " 0 SEVERE")
    void nahtGeberzeile() {
        Auftrag a = dienst("Zaun streichen");
        Auftrag vorher = dienst("Dach decken");
        assertTrue(a.id() != vorher.id());
        da.add(GEBER);
        seite(BERT, Auftragmenue.ANNEHMEN_JA + a.id());
        assertEquals(List.of(AuftragSatz.AN_GEBER_ANGENOMMEN), botenSaetze);
        List<LogRecord> protokoll = new ArrayList<>();
        String zeile = gerendert(botenSaetze.get(0), botenWerte.get(0), protokoll);
        assertEquals("Dein Dienst " + a.id() + " wurde angenommen - unter Meine Auftraege am"
                + " Kontorschreiber siehst du den Stand.", zeile);
        assertFalse(KLAMMER.matcher(zeile).find());
        assertEquals(0L, schwere(protokoll), protokoll.toString());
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
    @DisplayName("31kc-124 - Quelltext: die Fuellmenge und die Regel stehen EINMAL im Buch;"
            + " die Tafel fragt die Regel fuer den ganzen UND den geschnittenen Text; der Satz"
            + " zur Grenze wird an EINER Stelle gewaehlt")
    void quelltext() throws Exception {
        String kern = Files.readString(Path.of(
                "../core/src/main/java/de/freimarken/kern/Auftragsbuch.java"));
        String tafel = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Auftragstafel.java"));
        String menueQuelle = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Auftragmenue.java"));
        assertEquals(1, zaehle(kern, "static boolean dienstTextBrauchbar("));
        // [Pruefer 28] Die Fuellmenge steht seit der zentralen Regel in Klartext (31kc-128).
        assertEquals(0, zaehle(kern, "FUELLZEICHEN"));
        assertEquals(1, zaehle(kern,
                "return Klartext.eingabeBrauchbar(text, 1, TEXT_HOECHSTENS);"));
        assertEquals(1, zaehle(tafel, "Auftragsbuch.dienstTextBrauchbar(a.text())"));
        assertEquals(1, zaehle(tafel, "Auftragsbuch.dienstTextBrauchbar(schnitt(a.text()))"));
        assertEquals(0, zaehle(tafel, "boolean dienstTextBrauchbar("));
        assertEquals(1, zaehle(menueQuelle, "AuftragSatz.DIENST_HOECHSTZAHL_EINS"));
        assertEquals(1, zaehle(menueQuelle, "sag.sag(hoechstzahlSatz(r.zahl())"));
        assertEquals(0, zaehle(menueQuelle, "sag.sag(AuftragSatz.DIENST_HOECHSTZAHL"));
    }
}
