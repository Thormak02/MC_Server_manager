package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Besitzbuch;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtgrenze;
import de.freimarken.kern.Tat;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Hausschutz in der Ortsregel-Kette [08.12.2026, B3]: 31ln bis 31lp. */
class HausschutzBahnBTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final String MARKTSTADT = "freimarken:marktstadt";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 7);
    private static final UUID MIETER = Spielerprobe.kennungAus(31);
    private static final UUID GAST = Spielerprobe.kennungAus(32);
    private static final UUID FREMD = Spielerprobe.kennungAus(33);
    private static final UUID TEAM = Spielerprobe.kennungAus(34);
    private static final Schutzwache.Ortsregel.Urteil JA = Schutzwache.Ortsregel.Urteil.ERLAUBT;
    private static final Schutzwache.Ortsregel.Urteil NEIN = Schutzwache.Ortsregel.Urteil.VERBOTEN;
    private static final Schutzwache.Ortsregel.Urteil WEG =
            Schutzwache.Ortsregel.Urteil.NICHT_ZUSTAENDIG;

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Anker", "altfurt",
                    List.of(new Haus.Punkt(2, 60, -1)),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private Hausbuch buch;
    private Hausschutz schutz;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
        Serverprobe.nenne(GAST, "Gero");
        Serverprobe.nenne(FREMD, "Fritz");
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        Hauswerte werte = new Hauswerte(true, 3, 1, 1, 8, stufen);
        buch = new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(), () -> werte,
                () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        schutz = new Hausschutz(buch, ALTFURT, Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger());
    }

    private Hausvertrag vermiete(int ausfaelle) {
        Hausvertrag v = new Hausvertrag("anker", MIETER, 1_000L, 1_000L, TAG.plusDays(6),
                ausfaelle, false, "", Instant.parse("2026-12-07T11:00:00Z"), 0L);
        assertTrue(ablage.lege(v));
        buch.frischeAuf("anker");
        return v;
    }

    private static Location ort(String welt, int x, int y, int z) {
        return new Location(Serverprobe.welt(welt), x, y, z);
    }

    private Schutzwache.Ortsregel.Urteil urteil(UUID wer, Tat tat) {
        return schutz.pruefe(new Spielerprobe("X", wer).spieler(), tat, ort(ALTFURT, 2, 61, 2));
    }

    @Test
    @DisplayName("31ln - Hausschutz: Mieter, Gast, Fremder, gesperrt, unvermietet, BAUEN")
    void lagenAmHaus() {
        // Unvermietet: Besichtigung - Tuer ja, Truhe und Bauen nein.
        assertEquals(JA, urteil(FREMD, Tat.BENUTZEN), "unvermietet ist offen");
        assertEquals(NEIN, urteil(FREMD, Tat.BEHAELTER), "unvermietet: keine Truhe");
        assertEquals(NEIN, urteil(FREMD, Tat.BAUEN), "unvermietet: nicht bauen");

        Hausvertrag v = vermiete(0);
        assertTrue(ablage.fuegeGastHinzu(v, GAST));
        buch.frischeAuf("anker");
        assertEquals(NEIN, urteil(FREMD, Tat.BENUTZEN), "Fremder an der Tuer");
        assertEquals(JA, urteil(GAST, Tat.BENUTZEN), "Gast an der Tuer");
        assertEquals(NEIN, urteil(GAST, Tat.BEHAELTER), "Gast nicht an der Truhe");
        assertEquals(JA, urteil(MIETER, Tat.BENUTZEN), "Mieter an der Tuer");
        assertEquals(JA, urteil(MIETER, Tat.BEHAELTER), "Mieter an der Truhe");
        assertEquals(NEIN, urteil(MIETER, Tat.BAUEN), "BAUEN nein bis B4");
        // Die Tuer steht ausserhalb des Bauraums und zaehlt mit beiden Haelften.
        var fritz = new Spielerprobe("Fritz", FREMD).spieler();
        assertEquals(NEIN, schutz.pruefe(fritz, Tat.BENUTZEN, ort(ALTFURT, 2, 60, -1)));
        assertEquals(NEIN, schutz.pruefe(fritz, Tat.BENUTZEN, ort(ALTFURT, 2, 61, -1)));
        assertEquals(WEG, schutz.pruefe(fritz, Tat.BENUTZEN, ort(ALTFURT, 2, 62, -1)));
        assertEquals(WEG, schutz.pruefe(fritz, Tat.BENUTZEN, ort(ALTFURT, 6, 61, 2)),
                "neben dem Haus");
        assertEquals(WEG, schutz.pruefe(fritz, Tat.BENUTZEN, ort(MARKTSTADT, 2, 61, 2)),
                "andere Welt");
        String fremd = Sprachprobe.bild(schutz.grund(fritz, Tat.BENUTZEN,
                ort(ALTFURT, 2, 61, 2)));
        assertTrue(fremd.contains("Haus Anker - bewohnt von Mira"), fremd);
    }

    @Test
    @DisplayName("31lo - Gesperrter Mieter und seine Gaeste: abgewiesen, Satz Miete offen")
    void gesperrtIstZu() {
        Hausvertrag v = vermiete(2);
        assertTrue(ablage.fuegeGastHinzu(v, GAST));
        buch.frischeAuf("anker");
        assertEquals(NEIN, urteil(MIETER, Tat.BENUTZEN));
        assertEquals(NEIN, urteil(MIETER, Tat.BEHAELTER));
        assertEquals(NEIN, urteil(GAST, Tat.BENUTZEN));
        String satz = Sprachprobe.bild(schutz.grund(new Spielerprobe("Mira", MIETER).spieler(),
                Tat.BENUTZEN, ort(ALTFURT, 2, 61, 2)));
        assertTrue(satz.contains("Miete offen: ") && satz.contains("Haus Anker bleibt zu"),
                satz);
        // Gegenprobe im selben Aufbau: Nach dem Nachzahlen ist die Tuer wieder offen.
        assertTrue(ablage.setzeMiete(ablage.vonHaus("anker").orElseThrow(), TAG.plusDays(6),
                0));
        buch.frischeAuf("anker");
        assertEquals(JA, urteil(MIETER, Tat.BENUTZEN));
    }

    @Test
    @DisplayName("31lp - Team immer, ueber die Schutzwache mit der echten Kette")
    void teamImmer() {
        vermiete(0);
        Schutzwache wache = new Schutzwache(new Besitzbuch(Stadtgrenze.marktstadt(),
                new SpeicherLager(), new SpeicherKasse(Wirtschaftswerte.VORGABE_STARTGUTHABEN),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Speicherzug()),
                MARKTSTADT, Sprachprobe.spracheAusDemJar(),
                Schutzwache.Ortsregel.nacheinander(Schutzwache.KEINE_ORTSREGEL, schutz),
                Schutzwache.KEIN_HANDEL);
        Location tuer = ort(ALTFURT, 2, 60, -1);
        assertTrue(wache.darfHandeln(new Spielerprobe("Tina", TEAM, Schutzwache.UEBERALL)
                .spieler(), Tat.BENUTZEN, tuer), "das Team");
        assertFalse(wache.darfHandeln(new Spielerprobe("Fritz", FREMD).spieler(),
                Tat.BENUTZEN, tuer), "derselbe Ort ohne Teamrecht");
        assertTrue(wache.darfHandeln(new Spielerprobe("Mira", MIETER).spieler(),
                Tat.BENUTZEN, tuer), "der Mieter");
    }

    @Test
    @DisplayName("31lq - die EINE Ortsregel-Kette reicht an Schutzwache, Stadtfrieden und"
            + " Einrichtungswache")
    void dieKetteReichtAnAlleDrei() {
        // Dass jede Ortsregel IN der Kette steht, haelt GrenzeTest 31aq. Hier: dieselbe
        // Kette (Feld ortsregeln) an allen drei Wachen - sonst wirkt eine Erlaubnis des
        // Hausschutzes an der Tuer, aber nicht an der Truhe.
        Path plugin = null;
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals("FreimarkenPlugin.java")) {
                plugin = datei;
            }
        }
        String text = Quellen.text(plugin);
        String wache = argumente(text, "new Schutzwache(");
        assertTrue(wache.contains("ortsregeln = Schutzwache.Ortsregel.nacheinander(")
                && wache.contains("-> hausschutz)"), wache);
        assertTrue(argumente(text, "Stadtfrieden.baue(").contains("-> ortsregeln)"),
                "der Stadtfrieden fragt die Kette");
        assertTrue(argumente(text, "new Einrichtungswache(").contains("-> ortsregeln)"),
                "die Einrichtungswache fragt die Kette");
    }

    /** Der Argumenttext ab dem Muster bis zur passenden Klammer. */
    private static String argumente(String text, String muster) {
        int anfang = text.indexOf(muster);
        assertTrue(anfang >= 0, "nicht gefunden: " + muster);
        int lauf = anfang + muster.length();
        int tiefe = 1;
        while (lauf < text.length() && tiefe > 0) {
            char c = text.charAt(lauf);
            if (c == '(') {
                tiefe++;
            } else if (c == ')') {
                tiefe--;
            }
            lauf++;
        }
        return String.join(" ", text.substring(anfang + muster.length(), lauf).split("\\s+"));
    }
}
