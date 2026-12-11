package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruefer 28 [10.12.2026]: die Wege im Plugin, die die EINE Regel "Text ist sichtbar
 * brauchbar" (Klartext) fragen - die Fenster des Auftragsbretts (Warentext, Ablehnen-Grund),
 * der Entwurf, der Ware-Deckel bei Grenze 1 und die Tafel ueber den Quelltext.
 */
@DisplayName("Klartext - die Wege im Plugin (Pruefer 28)")
class KlartextWegeTest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);

    private final AtomicReference<Instant> uhr =
            new AtomicReference<>(Instant.parse("2026-12-10T10:00:00Z"));
    private final AtomicReference<Auftragswerte> werte =
            new AtomicReference<>(Auftragswerte.VORGABE);
    private final Auftragsbuch buch = new Auftragsbuch(new SpeicherAuftraege(),
            new SpeicherKasse(100_000L), new Treuhand(new SpeicherKasse(0L)),
            new Speicherzug(), werte::get, () -> 0, uhr::get);
    private final List<Satz> gesagt = new ArrayList<>();
    private final List<Einsatz> gesagtWerte = new ArrayList<>();
    private final Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(),
            uhr::get, b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"),
            (wer, satz, e) -> false, k -> { });

    private Auftragmenue.Sager sag() {
        return (satz, e) -> {
            gesagt.add(satz);
            gesagtWerte.add(e);
        };
    }

    private static String mal(int zeichen, int anzahl) {
        return new String(Character.toChars(zeichen)).repeat(anzahl);
    }

    @Test
    @DisplayName("31uf-7 - Fenster: Warentext mit Umkehrzeichen oder nur Fueller und"
            + " Ablehnen-Grund aus NBSP oder U+3164 sind FALSCHE_ZEICHEN; echter Text geht")
    void fenster() {
        Texteingabe ware = Auftragmenue.texteingabe();
        for (String t : List.of("Holz\u202etlaz", mal(0x3164, 1), mal(0x2800, 3),
                mal(0x0301, 2), "Holz\u200bBau")) {
            assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, ware.pruefe(t).bescheid(),
                    t.codePoints().mapToObj(Integer::toHexString).toList().toString());
        }
        assertEquals(Texteingabe.Bescheid.GUT, ware.pruefe("Holz fuer den Bau").bescheid());
        assertEquals(Texteingabe.Bescheid.GUT, ware.pruefe("M\u00fchle" + mal(0x3164, 1))
                .bescheid());
        assertEquals(Texteingabe.Bescheid.GUT, ware.pruefe("\u2764\ufe0f Rosen").bescheid());
        Texteingabe grund = Auftragmenue.grundeingabe();
        for (String t : List.of(mal(0x00A0, 3), mal(0x3164, 3), mal(0xFE0F, 3),
                "Fehlt\u202e noch")) {
            assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, grund.pruefe(t).bescheid(),
                    t.codePoints().mapToObj(Integer::toHexString).toList().toString());
        }
        assertEquals(Texteingabe.Bescheid.GUT, grund.pruefe("Fehlt noch").bescheid());
        assertEquals(Texteingabe.Bescheid.GUT, grund.pruefe("\ud55c\uad6d\uc5b4").bescheid());
        // Zu kurz sagt das Buch mit seinem eigenen Satz (OHNE_GRUND), nicht das Fenster.
        assertEquals(Texteingabe.Bescheid.GUT, grund.pruefe("ab").bescheid());
    }

    @Test
    @DisplayName("31uf-8 - Entwurf: ein Warentext, der nichts zeigt oder dreht, aendert den"
            + " Entwurf nicht; ein echter wird uebernommen")
    void entwurf() {
        menue.dienstBegonnen(GEBER);
        assertFalse(menue.textGesetzt(GEBER, mal(0x3164, 2)));
        assertFalse(menue.textGesetzt(GEBER, "Holz\u202etlaz"));
        assertEquals("", menue.entwurf(GEBER).orElseThrow().text());
        assertTrue(menue.textGesetzt(GEBER, "Holz" + mal(0x3164, 1)));
        assertEquals("Holz" + mal(0x3164, 1), menue.entwurf(GEBER).orElseThrow().text());
        assertTrue(menue.textGesetzt(GEBER, ""));
        assertEquals("", menue.entwurf(GEBER).orElseThrow().text());
        assertFalse(menue.textGesetzt(UUID.randomUUID(), "Holz"), "ohne Entwurf");
    }

    private String einstellenUeberDasMenue(String text) {
        menue.dienstBegonnen(GEBER);
        assertTrue(menue.dienstTextGesetzt(GEBER, text, sag()));
        assertTrue(menue.belohnungGesetzt(GEBER, "1000", sag()));
        long preis = 1_000L + buch.gebuehr(1_000L);
        gesagt.clear();
        gesagtWerte.clear();
        assertNull(menue.seite(GEBER, "Kontorschreiber", Auftragmenue.EINSTELLEN_JA + preis,
                () -> true, null, sag()));
        assertEquals(1, gesagt.size(), gesagt.toString());
        StringBuilder b = new StringBuilder();
        Sprachprobe.spracheAusDemJar().bau(gesagt.get(0), 1L, gesagtWerte.get(0)).forEach(
                z -> b.append(PlainTextComponentSerializer.plainText().serialize(z)));
        return b.toString();
    }

    @Test
    @DisplayName("31uf-9 - Deckel offener Auftraege: bei Grenze 1 der eigene Satz ohne Zahl"
            + " (gerendert, kein {), bei Grenze 2 der alte mit der Zahl")
    void deckelGrenzeEins() {
        Auftragswerte v = Auftragswerte.VORGABE;
        werte.set(new Auftragswerte(v.an(), v.gebuehrProzent(), v.gebuehrMindestens(),
                v.belohnungMindestens(), v.laufzeitTage(), 1, v.abnahmeTage(),
                v.hoechstensAngenommenJeSpieler(), v.fertigFristTage()));
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").bescheid());
        String eins = einstellenUeberDasMenue("Dach decken");
        assertEquals(List.of(AuftragSatz.HOECHSTZAHL_EINS), gesagt);
        assertEquals("Du hast schon einen offenen Auftrag - mehr nimmt das Brett nicht.", eins);
        werte.set(new Auftragswerte(v.an(), v.gebuehrProzent(), v.gebuehrMindestens(),
                v.belohnungMindestens(), v.laufzeitTage(), 2, v.abnahmeTage(),
                v.hoechstensAngenommenJeSpieler(), v.fertigFristTage()));
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.einstellenDienst(GEBER, 1_000L, "Heu wenden").bescheid());
        String zwei = einstellenUeberDasMenue("Brunnen putzen");
        assertEquals(List.of(AuftragSatz.HOECHSTZAHL), gesagt);
        assertEquals("Du hast schon 2 offene Auftraege - mehr nimmt das Brett nicht.", zwei);
        assertFalse((eins + zwei).contains("{"));
    }

    @Test
    @DisplayName("31uf-10 - Quelltext: die Fuellmenge steht nur in Klartext; jeder Eingabeweg"
            + " fragt die zentrale Regel an genau einer Stelle")
    void tafel() {
        Map<String, Integer> fueller = new TreeMap<>();
        for (Path datei : Quellen.alleDateien()) {
            int m = Quellen.zaehle(Quellen.text(datei), "0x3164");
            if (m > 0) {
                fueller.put(datei.getFileName().toString(), m);
            }
        }
        assertEquals(Map.of("Klartext.java", 1), fueller);
        Map<String, List<String>> wege = Map.of(
                "Auftragsbuch.java", List.of(
                        "return Klartext.eingabeBrauchbar(text, 1, TEXT_HOECHSTENS);",
                        "return Klartext.eingabeBrauchbar(text, 0, TEXT_HOECHSTENS);",
                        "return Klartext.eingabeBrauchbar(grund, kuerzestens, GRUND_HOECHSTENS);",
                        ": !warenTextBrauchbar(text)) {",
                        "if (!grundBrauchbar(text, 1)) {",
                        "if (!grundBrauchbar(grund, GRUND_KUERZESTENS)) {",
                        "|| !grundBrauchbar(zusatz, 0)) {"),
                "Auftragmenue.java", List.of(
                        "Auftragsbuch.TEXT_HOECHSTENS, Auftragsbuch::warenTextBrauchbar, \"\");",
                        "text -> Auftragsbuch.grundBrauchbar(text, 1), \"\");",
                        "if (!Auftragsbuch.warenTextBrauchbar(neu)) {"),
                "Hausbuch.java", List.of("Klartext.sichtbaresZeichen(z)"),
                "Meldebuch.java", List.of(
                        "return Klartext.eingabeBrauchbar(grund, Meldung.KUERZESTER_GRUND,",
                        "!Klartext.eingabeBrauchbar(vermerk, 0, Meldung.LAENGSTER_VERMERK)"),
                "Strafe.java", List.of(
                        "return Klartext.eingabeBrauchbar(grund, KUERZESTER_GRUND,"
                                + " LAENGSTER_GRUND);"),
                "Terminbuch.java", List.of("return Klartext.eingabeBrauchbar(text, 1,"
                        + " hoechstens);"),
                "Gedenkbuch.java", List.of("etwas |= Klartext.hatSichtbares(zeile);",
                        "Klartext.eingabeBrauchbar(gedeckelt, 1,"),
                "Gedenkseiten.java", List.of("Einsatz.von(\"nr\", nr), GRUND_HOECHSTENS,",
                        "text -> Klartext.eingabeBrauchbar(text, 1, GRUND_HOECHSTENS), \"\");"));
        Map<String, String> texte = new TreeMap<>();
        for (Path datei : Quellen.alleDateien()) {
            texte.put(datei.getFileName().toString(), Quellen.text(datei));
        }
        wege.forEach((datei, nadeln) -> {
            for (String nadel : nadeln) {
                assertEquals(1, Quellen.zaehle(texte.get(datei), nadel), datei + ": " + nadel);
            }
        });
    }
}
