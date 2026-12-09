package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherMitglieder;
import de.freimarken.kern.SpeicherPferde;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stallbuch;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ruf-Knopf und Mitglied-Rest [09.12.2026, C12]: der Knopf ruft ueber dieselbe Naht wie
 * {@code /pferd rufen}; ein Stufenwechsel zeichnet neu; das Neuladen zeichnet nach
 * uebernimmBahnC.
 */
@DisplayName("C12: Ruf-Knopf, Neuzeichnen beim Stufenwechsel")
class MitgliedRestBahnCTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-09T12:00:00Z");
    /** Ein Spaeter, der sofort laeuft - fuer den Ruf einen Tick nach dem Klick. */
    private static final Spaeter SOFORT = (ticks, was) -> {
        was.run();
        return () -> { };
    };

    /** Ein Spieler, der mitschreibt: Inventar zu, gesendete Zeilen. */
    private static Player spieler(List<String> mitschrift) {
        return (Player) Proxy.newProxyInstance(MitgliedRestBahnCTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "isOnline" -> true;
                    case "closeInventory" -> {
                        mitschrift.add("zu");
                        yield null;
                    }
                    case "sendMessage" -> {
                        mitschrift.add("zeile");
                        yield null;
                    }
                    case "hashCode" -> ANNA.hashCode();
                    case "equals" -> eigen == a[0];
                    default -> throw new UnsupportedOperationException("Player." + m.getName());
                });
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError("nicht gefunden: " + name);
    }

    @Test
    @DisplayName("31qu-03 Ruf-Knopf: auf der Startseite mit Pferd; der Klick schliesst und ruft"
            + " genau einmal ueber den Rufer; Plugin reicht PferdBefehle.rufe herein")
    void rufKnopf() {
        SpeicherPferde ablage = new SpeicherPferde();
        ablage.lege(Pferdestand.neu(ANNA, "black", "none", T0));
        Stallbuch buch = new Stallbuch(ablage, () -> Pferdewerte.VORGABE, new SpeicherKasse(0L),
                new Speicherzug());
        Stallmenue menue = new Stallmenue(buch, () -> Pferdewerte.VORGABE, x -> x + " M",
                Pferdestand.Eigenschaft::schluessel, () -> T0);
        Menuetafel start = menue.start(new Stallmenue.Lage("Hinrich", buch.stand(ANNA),
                Pferdewerte.VORGABE));
        Menuetafel.Eintrag knopf = start.eintraege().stream()
                .filter(e -> e.name() == StallSatz.RUFEN_NAME).findFirst().orElseThrow();
        assertEquals(new Menuetafel.Ziel.Seite(Stallmenue.RUFEN), knopf.ziel());
        // Ohne Pferd kein Knopf.
        Menuetafel ohne = menue.start(new Stallmenue.Lage("Hinrich", java.util.Optional.empty(),
                Pferdewerte.VORGABE));
        assertFalse(ohne.eintraege().stream().anyMatch(e -> e.name() == StallSatz.RUFEN_NAME));
        // Der Klick: zu, EIN Ruf, die Antwort in den Chat.
        List<String> mitschrift = new ArrayList<>();
        int[] rufe = {0};
        assertNull(Stallmenue.rufe(spieler(mitschrift), wer -> {
            mitschrift.add("ruf");
            rufe[0]++;
            return List.of(Component.text("da"));
        }, SOFORT));
        assertEquals(1, rufe[0]);
        assertEquals(List.of("zu", "ruf", "zeile"), mitschrift);
        // Die Ortsseite leitet den Knopf an den Rufer (Fenster und Figur braucht er
        // nicht - nur der Namenszweig).
        List<String> ort = new ArrayList<>();
        Ortsmenues.Ortsseite seite = menue.alsOrtsseite(welt -> null,
                Sprachprobe.spracheAusDemJar(), null, SOFORT, (wer, figur, s) -> true, wer -> {
                    ort.add("ruf");
                    return List.of();
                });
        assertNull(seite.seite(spieler(ort), null, Stallmenue.RUFEN));
        assertEquals(List.of("zu", "ruf"), ort, "der Knopf ruft genau einmal");
        // Quelltext: EIN Rufweg - der Knopf bekommt PferdBefehle.rufe, das Menue kennt die
        // Wache nicht, und PferdBefehle.rufe fragt wache.rufe.
        String plugin = quelle("FreimarkenPlugin.java");
        assertTrue(plugin.contains("menues::oeffneSeite, pferdSaetze::rufe),"), "Knopf verdrahtet");
        assertTrue(plugin.contains("PferdBefehle pferdSaetze = pferdBefehle;"));
        assertFalse(quelle("Stallmenue.java").contains("Begleiterwache"),
                "kein zweiter Rufweg im Menue");
        String befehle = quelle("PferdBefehle.java");
        assertTrue(befehle.contains("Begleiterwache.Rufantwort a = wache.rufe(spieler);"));
        assertTrue(befehle.contains("rufe(spieler).forEach(spieler::sendMessage);"),
                "der Befehl ruft dieselbe Methode");
    }

    @Test
    @DisplayName("31qu-04 Stufenwechsel zeichnet neu: Gewinn 1, gleicher Stand 0, Ablauf 1;"
            + " im Plugin verdrahtet")
    void neuzeichnenBeimWechsel() {
        Mitgliederstand stand = new Mitgliederstand(new SpeicherMitglieder(), () -> T0,
                Mitgliederstand.SOFORT, wer -> { }, () -> List.of("foerderer"), () -> 0,
                Sprachprobe.spracheAusDemJar(), Logger.getLogger("C12"));
        List<String> mitschrift = new ArrayList<>();
        Player anna = spieler(mitschrift);
        int[] gezeichnet = {0};
        stand.gibNeuzeichner(wer -> gezeichnet[0]++);
        // Erster Stand der Sitzung ohne Knoten: nichts zu zeichnen.
        stand.nachVergabe(anna, Set.of());
        assertEquals(0, gezeichnet[0]);
        // mitglied setze: Gewinn.
        stand.nachVergabe(anna, Set.of("freimarken.mitgliedsstufe.foerderer"));
        assertEquals(1, gezeichnet[0], "Gewinn zeichnet");
        // Taktschlag mit gleichem Stand.
        stand.nachVergabe(anna, Set.of("freimarken.mitgliedsstufe.foerderer"));
        assertEquals(1, gezeichnet[0], "gleicher Stand zeichnet nicht");
        // Ablauf im Takt: Verlust.
        stand.nachVergabe(anna, Set.of());
        assertEquals(2, gezeichnet[0], "Ablauf zeichnet");
        // Verdrahtung: derselbe Weg wie nach Kauf/Anlegen.
        String plugin = quelle("FreimarkenPlugin.java");
        assertTrue(plugin.contains("mitgliederstand.gibNeuzeichner(wer -> {"));
        assertTrue(plugin.contains("stand.erneuere(wer);"));
    }

    @Test
    @DisplayName("31qu-05 Neuladen: das Zeichnen aller laeuft NACH uebernimmBahnC"
            + " (wirtschaftAntwort vor zeigeKosmetikAllen)")
    void neuladenZeichnetNachBahnC() {
        String plugin = quelle("FreimarkenPlugin.java");
        int anfang = plugin.indexOf("private void neulade(Audience empfaenger, String wer) {");
        int ende = plugin.indexOf("private void sprachAntwort(", anfang);
        assertTrue(anfang >= 0 && ende > anfang, "neulade gefunden");
        String neulade = plugin.substring(anfang, ende);
        int wirtschaft = neulade.indexOf("wirtschaftAntwort(empfaenger, wer);");
        int zeichnen = neulade.indexOf("zeigeKosmetikAllen();");
        assertTrue(wirtschaft >= 0 && zeichnen > wirtschaft, "erst die Datei, dann zeichnen");
        int w = plugin.indexOf("private void wirtschaftAntwort(");
        int c = plugin.indexOf("geaendert.addAll(uebernimmBahnC(getConfig()));", w);
        assertTrue(w >= 0 && c > w, "uebernimmBahnC steht in wirtschaftAntwort");
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        for (Component z : zeilen) {
            s.append(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(z)).append('|');
        }
        return s.toString();
    }

    @Test
    @DisplayName("31qu-07 /mitglied: Stand mit Stufe und Ende; abzeichen aus und tafel an"
            + " speichern (Rundweg), nur das Abzeichen zeichnet neu; verdrahtet")
    void mitgliedBefehl() {
        de.freimarken.kern.SpeicherMitgliedseinstellungen ablage =
                new de.freimarken.kern.SpeicherMitgliedseinstellungen();
        de.freimarken.kern.Mitgliedswerte.Stufe stifter = new de.freimarken.kern
                .Mitgliedswerte.Stufe("stifter", List.of(), "<gold>Stifter</gold>");
        int[] gezeichnet = {0};
        MitgliedBefehle befehle = new MitgliedBefehle(wer -> java.util.Optional.of(stifter),
                wer -> java.util.Optional.of("31.12.2026"), () -> ablage,
                wer -> gezeichnet[0]++, Sprachprobe.spracheAusDemJar(), Logger.getLogger("C12"));
        String stand = text(befehle.stand(ANNA));
        assertTrue(stand.contains("stifter bis 31.12.2026"), stand);
        assertTrue(stand.contains("Abzeichen vor dem Namen: an"), stand);
        Player anna = spieler(new ArrayList<>());
        befehle.abzeichen(anna, false);
        assertEquals(1, gezeichnet[0], "Abzeichen zeichnet neu");
        assertFalse(ablage.lies(ANNA).orElseThrow().abzeichen());
        befehle.tafel(anna, true);
        assertEquals(1, gezeichnet[0], "die Tafel zeichnet nicht");
        assertFalse(ablage.lies(ANNA).orElseThrow().abzeichen(), "Tafel laesst Abzeichen");
        assertTrue(ablage.lies(ANNA).orElseThrow().tafel());
        assertTrue(text(befehle.stand(ANNA)).contains("Abzeichen vor dem Namen: aus"));
        MitgliedBefehle ohne = new MitgliedBefehle(wer -> java.util.Optional.empty(),
                wer -> java.util.Optional.empty(), () -> ablage, wer -> { },
                Sprachprobe.spracheAusDemJar(), Logger.getLogger("C12"));
        assertTrue(text(ohne.stand(ANNA)).contains("keine Mitgliedsstufe"));
        // Verdrahtung: der Schalter am Kosmetikstand, die Frage ueber Namensbild.
        assertTrue(quelle("FreimarkenPlugin.java").contains(
                "kosmetikstand.gibAbzeichenschalter(this::abzeichenAn);"));
        assertTrue(quelle("Kosmetikstand.java").contains(
                "Namensbild.abzeichen(stufe, abzeichenAn.test(wer))"));
    }

    @Test
    @DisplayName("31qu-08 Erinnerungs-Stempel: einmal je Fenster - neue Sitzung still,"
            + " nach Verlaengerung im neuen Fenster wieder; verdrahtet")
    void erinnerungsStempel() {
        SpeicherMitglieder rechte = new SpeicherMitglieder();
        de.freimarken.kern.SpeicherMitgliedseinstellungen einstellungen =
                new de.freimarken.kern.SpeicherMitgliedseinstellungen();
        String knoten = Mitgliedsfrage.VORSILBE + "foerderer";
        rechte.setze(new de.freimarken.kern.Mitgliedsbeleg("b1", knoten, ANNA,
                T0.plus(java.time.Duration.ofDays(3)), T0));
        Instant[] jetzt = {T0};
        Mitgliederstand stand = new Mitgliederstand(rechte, () -> jetzt[0],
                Mitgliederstand.SOFORT, wer -> { }, () -> List.of("foerderer"), () -> 7,
                Sprachprobe.spracheAusDemJar(), Logger.getLogger("C12"));
        stand.gibStempel(einstellungen);
        List<String> erste = new ArrayList<>();
        stand.lade(spieler(erste), true, () -> { });
        assertTrue(erste.contains("zeile"), "im Fenster erinnert");
        assertEquals(java.util.Optional.of(T0),
                einstellungen.lies(ANNA).orElseThrow().erinnertAm(), "Stempel gesetzt");
        // Neue Sitzung, dasselbe Fenster: still.
        stand.vergiss(ANNA);
        List<String> zweite = new ArrayList<>();
        stand.lade(spieler(zweite), true, () -> { });
        assertFalse(zweite.contains("zeile"), "dasselbe Fenster erinnert nicht zweimal");
        // Verlaengert um 30 Tage, Zeit im neuen Fenster: wieder erinnert.
        rechte.setze(new de.freimarken.kern.Mitgliedsbeleg("b2", knoten, ANNA,
                T0.plus(java.time.Duration.ofDays(33)), T0));
        jetzt[0] = T0.plus(java.time.Duration.ofDays(28));
        stand.vergiss(ANNA);
        List<String> dritte = new ArrayList<>();
        stand.lade(spieler(dritte), true, () -> { });
        assertTrue(dritte.contains("zeile"), "nach Verlaengerung im neuen Fenster wieder");
        assertTrue(quelle("FreimarkenPlugin.java").contains(
                "mitgliederstand.gibStempel(mitgliedseinstellungen);"));
    }
}
