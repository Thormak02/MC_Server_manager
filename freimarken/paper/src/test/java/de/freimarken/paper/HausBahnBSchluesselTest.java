package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Hausname neben dem Schluessel [09.12.2026, B16 Block 1, Gutachten 7-1]: Mietangebot,
 * Kuendigungsfrage und die Liste freier Haeuser nennen im TEXT den Anzeigenamen; der
 * Schluessel steht nur im Befehl (bzw. in Klammern neben dem Namen), damit der Spieler ihn
 * tippen kann. Ein Haus ohne Anzeigenamen zeigt den Schluessel.
 */
class HausBahnBSchluesselTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 9);
    private static final UUID MIETER = Spielerprobe.kennungAus(81);
    private static final UUID NEU = Spielerprobe.kennungAus(82);
    private static final UUID KAHLMIETER = Spielerprobe.kennungAus(83);
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    /** anker (vermietet) und kate tragen einen Namen, kahl keinen; oede ohne Namen, frei. */
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Am Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0),
            new Haus("kate", "patrizier", "Kate am Bach", "altfurt", List.of(),
                    List.of(new Quader(10, 60, 10, 15, 65, 15)), null, null, 0),
            new Haus("kahl", "patrizier", null, "altfurt", List.of(),
                    List.of(new Quader(20, 60, 20, 25, 65, 25)), null, null, 0),
            new Haus("oede", "patrizier", null, "altfurt", List.of(),
                    List.of(new Quader(30, 60, 30, 35, 65, 35)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private Hausbuch buch;
    private HausBefehle befehle;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
        Serverprobe.nenne(NEU, "Nele");
        Serverprobe.nenne(KAHLMIETER, "Kai");
    }

    @BeforeEach
    void vorher() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        buch = new Hausbuch(ablage, kasse, new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 1, 8, stufen, 15, true),
                () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        befehle = new HausBefehle(buch, SPRACHE, Logger.getAnonymousLogger(),
                name -> null, id -> null, id -> null);
        assertTrue(ablage.lege(new Hausvertrag("anker", MIETER, 1_000L, 1_000L,
                TAG.plusDays(6), 0, false, "", Instant.parse("2026-12-09T09:00:00Z"), 0L)));
        assertTrue(ablage.lege(new Hausvertrag("kahl", KAHLMIETER, 1_000L, 1_000L,
                TAG.plusDays(6), 0, false, "", Instant.parse("2026-12-09T09:00:00Z"), 0L)));
        kasse.gutschreiben(NEU, 10_000L, Buchungsgrund.TAGESBONUS);
    }

    private static String text(List<Component> zeilen) {
        List<String> t = new ArrayList<>();
        zeilen.forEach(z -> t.add(Sprachprobe.nurText(z)));
        return String.join("\n", t);
    }

    @Test
    @DisplayName("31rv - /haus mieten: das Angebot nennt den Anzeigenamen im Text und den"
            + " Schluessel nur im Befehl; nach dem Bestaetigen dieselbe Bezeichnung")
    void angebotNenntNamen() {
        Player nele = new Spielerprobe("Nele", NEU).spieler();
        String angebot = text(befehle.mieten(nele, "KATE", false));
        assertEquals("Haus Kate am Bach (patrizier): 1.000 Mark je Woche plus 1.000 Mark"
                + " Kaution - zusammen 2.000 Mark sofort. Bestaetigen: /haus mieten kate"
                + " bestaetigen", angebot);
        assertEquals(1, zaehle(angebot, "kate"), "der Schluessel genau einmal - im Befehl");
        String gemietet = text(befehle.mieten(nele, "kate", true));
        assertTrue(gemietet.startsWith("Haus Kate am Bach gemietet - 2.000 Mark gezahlt"),
                gemietet);
        assertEquals(8_000L, kasse.guthaben(NEU), "wirklich gebucht");
    }

    @Test
    @DisplayName("31rw - /haus mieten an einem Haus ohne Anzeigenamen: der Schluessel steht"
            + " im Text und im Befehl")
    void angebotOhneNamen() {
        Player nele = new Spielerprobe("Nele", NEU).spieler();
        String angebot = text(befehle.mieten(nele, "oede", false));
        assertTrue(angebot.startsWith("Haus oede (patrizier): 1.000 Mark je Woche"), angebot);
        assertTrue(angebot.endsWith("Bestaetigen: /haus mieten oede bestaetigen"), angebot);
    }

    @Test
    @DisplayName("31rx - /haus kuendigen: die Frage nennt den Anzeigenamen im Text und den"
            + " Schluessel nur im Befehl; das Bestaetigen nennt denselben Namen; ohne Namen"
            + " der Schluessel")
    void kuendigungsfrageNenntNamen() {
        Player mira = new Spielerprobe("Mira", MIETER).spieler();
        String frage = text(befehle.kuendigen(mira, "Anker", false));
        assertEquals("Haus Am Anker kuendigen? Es bleibt dein bis 15.12.2026, dann kommt die"
                + " Kaution (1.000 Mark) zurueck. Bestaetigen: /haus kuendigen anker"
                + " bestaetigen", frage);
        String erledigt = text(befehle.kuendigen(mira, "anker", true));
        assertTrue(erledigt.startsWith("Haus Am Anker gekuendigt - dein bis 15.12.2026"),
                erledigt);
        assertTrue(ablage.vonHaus("anker").orElseThrow().gekuendigt(), "wirklich gekuendigt");
        Player kai = new Spielerprobe("Kai", KAHLMIETER).spieler();
        String kahl = text(befehle.kuendigen(kai, "kahl", false));
        assertTrue(kahl.startsWith("Haus kahl kuendigen?"), kahl);
        assertTrue(kahl.endsWith("Bestaetigen: /haus kuendigen kahl bestaetigen"), kahl);
    }

    @Test
    @DisplayName("31ry - Liste freier Haeuser: \"{name} ({haus}, {stufe})\" - Name zum Lesen,"
            + " Schluessel zum Tippen; ohne Namen zweimal der Schluessel")
    void freieHaeuserMitNameUndSchluessel() {
        Player nele = new Spielerprobe("Nele", NEU).spieler();
        String liste = text(befehle.liste(nele));
        assertTrue(liste.contains("\n  Kate am Bach (kate, patrizier): 1.000 Mark je Woche"),
                liste);
        assertTrue(liste.contains("\n  oede (oede, patrizier): 1.000 Mark je Woche"), liste);
        assertFalse(liste.contains("Am Anker"), "vermietet ist nicht frei");
    }

    @Test
    @DisplayName("31rz - Tafel: die drei Saetze bekommen {name} aus DER Namensregel"
            + " (anzeigename), {haus} bleibt der Schluessel; die Vorlage nennt {haus} nur im"
            + " Befehl bzw. in der Klammer")
    void tafelNameNebenSchluessel() {
        String quelle = quelle("HausBefehle.java");
        List<String> namen = new ArrayList<>();
        String marke = ".mit(\"name\", ";
        for (int i = quelle.indexOf(marke); i >= 0; i = quelle.indexOf(marke, i + 1)) {
            int satz = quelle.lastIndexOf("HausSatz.", i) + "HausSatz.".length();
            int ende = satz;
            while (Character.isUpperCase(quelle.charAt(ende)) || quelle.charAt(ende) == '_') {
                ende++;
            }
            namen.add(quelle.substring(satz, ende) + "="
                    + quelle.substring(i + marke.length(), quelle.indexOf('\n', i)));
        }
        assertEquals(List.of(
                "ANGEBOT=anzeigename(haus))",
                "FREI=anzeigename(haeuser, h.schluessel()))",
                "KUENDIGEN_FRAGE=name)",
                "GAST_WEG=name));"), namen, "GAST_WEG: der Gastname, kein Haus");
        assertEquals(1, zaehle(quelle, "return new Antwort(kuendigZeilen(sprache, e, name,"
                + " anzeigename(name), vollzogen),"), "name ist der Anzeigename");
        String vorlage = ausgeliefert("sprache-vorlage.yml");
        assertTrue(vorlage.contains("    frei: \"<fliesstext>  {name} ({haus}, {stufe}):"));
        assertTrue(vorlage.contains("    angebot: \"<fliesstext>Haus {name} ({stufe}):"));
        assertTrue(vorlage.contains("Bestaetigen: /haus mieten {haus} bestaetigen</fliesstext>\""));
        assertTrue(vorlage.contains("    frage: \"<fliesstext>Haus {name} kuendigen? "));
        assertTrue(vorlage.contains(
                "Bestaetigen: /haus kuendigen {haus} bestaetigen</fliesstext>\""));
    }

    private static String ausgeliefert(String name) {
        try (var strom = HausBahnBSchluesselTest.class.getClassLoader()
                .getResourceAsStream(name)) {
            assertTrue(strom != null, name + " muss im Jar liegen");
            return new String(strom.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException nichtLesbar) {
            throw new IllegalStateException(name + " nicht lesbar", nichtLesbar);
        }
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    private static int zaehle(String text, String stueck) {
        int n = 0;
        for (int i = text.indexOf(stueck); i >= 0; i = text.indexOf(stueck, i + 1)) {
            n++;
        }
        return n;
    }
}
