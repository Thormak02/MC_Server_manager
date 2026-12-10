package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.Buchung;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Teamwerte;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Streit um Dienste: Verdrahtung und das Team-Werkzeug /auftrag [09.12.2026, A13/A14]. */
@DisplayName("Auftragsbrett - Streit, Verdrahtung und /auftrag (Bahn A, A13/A14)")
class AuftragStreitBahnATest {

    private static final UUID GEBER = new UUID(0L, 41L);
    private static final UUID NEHMER = new UUID(0L, 42L);
    private static final UUID TEAM = new UUID(0L, 43L);

    private final SpeicherKasse kasse = new SpeicherKasse(10_000L);
    private final SpeicherAuftraege ablage = new SpeicherAuftraege();
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final Instant jetzt = Instant.parse("2026-12-09T10:00:00Z");
    private final Auftragsbuch buch = new Auftragsbuch(ablage, kasse, treuhand,
            new Speicherzug(), () -> Auftragswerte.VORGABE, () -> 0, () -> jetzt);
    private final AuftragBefehle befehle = new AuftragBefehle(() -> buch,
            wer -> wer.equals(GEBER) ? "Gerd" : "Nora", Sprachprobe.spracheAusDemJar(),
            Logger.getLogger("A14"), (wer, satz, einsatz) -> false);

    @Test
    @DisplayName("31kc-11 - der Meldehaken steckt im Plugin und nimmt die Meldeablage (kein"
            + " eigener INSERT, nicht das Meldebuch mit seiner Abklingzeit)")
    void verdrahtung() throws Exception {
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(1, zaehle(plugin, "auftragsbuch.gibStreitmelder(this::meldeStreit,"));
        int melde = plugin.indexOf("private void meldeStreit(");
        assertTrue(melde > 0);
        String methode = plugin.substring(melde, plugin.indexOf("\n    }\n", melde));
        assertEquals(2, zaehle(methode, "ablage.lege("), methode);
        assertTrue(!methode.contains("INSERT") && !methode.contains("Meldebuch"), methode);
    }

    private long streit() {
        Auftragsbuch.Ergebnis e = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen");
        long nr = e.auftrag().id();
        buch.annehmen(NEHMER, nr);
        buch.fertigMelden(NEHMER, nr);
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.ablehnen(GEBER, nr, "nur halb gestrichen").bescheid());
        return nr;
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(PlainTextComponentSerializer.plainText().serialize(z))
                .append('|'));
        return s.toString();
    }

    @Test
    @DisplayName("31kc-13 - ohne Recht abgewiesen (Naht direkt): das Buch wird nicht gefragt,"
            + " der Streit steht, nichts gebucht")
    void ohneRecht() {
        long nr = streit();
        long nehmerVorher = kasse.guthaben(NEHMER);
        long geberVorher = kasse.guthaben(GEBER);
        assertTrue(text(befehle.alsTeam(r -> false, TEAM, wer -> befehle.entscheide(wer, nr,
                30, ""))).contains("dir fehlt das Recht"));
        assertTrue(text(befehle.alsTeam(r -> false, TEAM, wer -> befehle.streitfaelle()))
                .contains("dir fehlt das Recht"));
        assertEquals(Auftrag.Zustand.STREIT, ablage.hole(nr).orElseThrow().zustand());
        assertEquals(nehmerVorher, kasse.guthaben(NEHMER));
        assertEquals(geberVorher, kasse.guthaben(GEBER));
        assertEquals(1_000L, treuhand.stand());
    }

    @Test
    @DisplayName("31kc-14 - mit Recht: streitfaelle listet nur STREIT; teilen 30 bucht zwei"
            + " Betraege (300 Nehmer, 700 Geber), ein zweites Mal nichts")
    void teilen() {
        long nr = streit();
        Auftragsbuch.Ergebnis anderer = buch.einstellenDienst(GEBER, 500L, "Holz hacken");
        long offen = anderer.auftrag().id();
        String liste = text(befehle.alsTeam(AuftragBefehle.RECHT::equals, TEAM,
                wer -> befehle.streitfaelle()));
        assertTrue(liste.contains("Auftrag " + nr + ": Gerd gegen Nora")
                && liste.contains("nur halb gestrichen"), liste);
        assertTrue(!liste.contains("Auftrag " + offen + ":"), liste);
        assertEquals(1, zaehle(liste, "|"), liste);

        long nehmerVorher = kasse.guthaben(NEHMER);
        long geberVorher = kasse.guthaben(GEBER);
        String gut = text(befehle.alsTeam(AuftragBefehle.RECHT::equals, TEAM,
                wer -> befehle.entscheide(wer, nr, 30, "halb")));
        assertTrue(gut.contains("Auftrag " + nr + " entschieden"), gut);
        assertEquals(Auftrag.Zustand.ENTSCHIEDEN, ablage.hole(nr).orElseThrow().zustand());
        assertEquals(nehmerVorher + 300L, kasse.guthaben(NEHMER));
        assertEquals(geberVorher + 700L, kasse.guthaben(GEBER));
        Buchung n = kasse.verlauf(NEHMER, 1).get(0);
        Buchung g = kasse.verlauf(GEBER, 1).get(0);
        assertEquals(Buchungsgrund.AUFTRAG_BELOHNUNG, n.grund());
        assertEquals(300L, n.betrag());
        assertEquals(Buchungsgrund.AUFTRAG_ERSTATTET, g.grund());
        assertEquals(700L, g.betrag());
        assertEquals(java.util.Optional.of(TEAM), ablage.entschiedenVon(nr));
        assertEquals(500L, treuhand.stand());

        assertTrue(text(befehle.entscheide(TEAM, nr, 30, "")).contains("nicht (mehr) im Streit"));
        assertEquals(nehmerVorher + 300L, kasse.guthaben(NEHMER));
        assertTrue(text(befehle.streitfaelle()).contains("Kein Auftrag steht im Streit"));
    }

    @Test
    @DisplayName("31kc-15 - Konsole entscheidet: entschieden_von bleibt leer")
    void konsole() {
        long nr = streit();
        String gut = text(befehle.alsTeam(AuftragBefehle.RECHT::equals, null,
                wer -> befehle.entscheide(wer, nr, 100, "")));
        assertTrue(gut.contains("Auftrag " + nr + " entschieden"), gut);
        assertEquals(java.util.Optional.empty(), ablage.entschiedenVon(nr));
    }

    @Test
    @DisplayName("31kc-16 - ablehnen setzt die Nehmer-Marke im Zug (Pruefer 13): der Nehmer"
            + " erfaehrt vom Streit beim Beitritt")
    void nehmerMarkeBeimStreit() {
        long nr = streit();
        assertTrue(ablage.nehmerUngelesen().contains(nr));
    }

    @Test
    @DisplayName("31kc-17 - Verdrahtung /auftrag: registriert, jeder Zweig ueber die EINE"
            + " Rechtefrage, jedes Literal mit eigenem executes; Streit-Ansage ueber"
            + " MeldeBefehle.sageAn")
    void befehlVerdrahtet() throws Exception {
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(1, zaehle(plugin, "new AuftragBefehle(() -> auftragsbuch,"));
        assertEquals(1, zaehle(plugin, "sprache.wort(BundSatz.BEFEHL_AUFTRAG,"));
        int melde = plugin.indexOf("private void meldeStreit(");
        String methode = plugin.substring(melde, plugin.indexOf("\n    }\n", melde));
        assertEquals(2, zaehle(methode, "sageStreitAn(ablage.lege("), methode);
        int an = plugin.indexOf("private void sageStreitAn(");
        String ansage = plugin.substring(an, plugin.indexOf("\n    }\n", an));
        assertEquals(1, zaehle(ansage, "meldeBefehle().sageAn(neue);"), ansage);

        String befehl = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/AuftragBefehle.java"));
        long executes = befehl.lines().filter(z -> z.contains(".executes(")).count();
        long durch = befehl.lines().filter(z -> z.contains(".executes(z -> antworte(")
                || z.contains(".executes(z -> entscheide(")).count();
        assertEquals(executes, durch, "jeder Zweig ueber antworte/entscheide");
        assertEquals(1, zaehle(befehl, "alsTeam(sender::hasPermission"));
        // Literal neben Argument: streitfaelle, entscheiden, nehmer, geber, teilen und das
        // Wurzel-Literal - jedes mit eigenem executes (literal-verdeckt-sein-argument).
        for (String wort : List.of("\"auftrag\")", "\"streitfaelle\")", "\"entscheiden\")",
                "\"nehmer\")", "\"geber\")", "\"teilen\")", "\"entfernen\")")) {
            int i = befehl.indexOf("Commands.literal(" + wort);
            assertTrue(i > 0, wort);
            String danach = befehl.substring(i, befehl.indexOf(".executes(", i));
            assertTrue(!danach.contains(".then("), wort + " ohne eigenes executes");
        }
    }

    /** Die Rollen der AUSGELIEFERTEN config.yml, ueber denselben Leser wie beim Start. */
    private static Teamwerte ausgelieferteRollen() throws Exception {
        try (var strom = AuftragStreitBahnATest.class.getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            var ergebnis = Teamliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));
            assertEquals(List.of(), ergebnis.klagen());
            return ergebnis.werte();
        }
    }

    /** Was eine Rolle darf: ihre Rechte mit der Vorsilbe, wie das Attachment sie setzt. */
    private static Predicate<String> darf(Teamwerte werte, String rolle) {
        Set<String> knoten = werte.rollen().stream()
                .filter(r -> r.schluessel().equals(rolle))
                .flatMap(r -> r.rechte().stream()).map(r -> Teamwerte.VORSILBE + r)
                .collect(java.util.stream.Collectors.toSet());
        assertTrue(!knoten.isEmpty(), "Rolle " + rolle + " fehlt");
        return knoten::contains;
    }

    @Test
    @DisplayName("31kc-28 - Schlichtrecht an der ROLLE (ausgelieferte config.yml): Moderator"
            + " entscheidet fremden Streit; Helfer ohne Recht; Moderator als Geber SELBST,"
            + " nichts gebucht")
    void schlichtenAnDerRolle() throws Exception {
        assertEquals(AuftragBefehle.RECHT, Teamwerte.VORSILBE + "auftrag.schlichten");
        Teamwerte werte = ausgelieferteRollen();
        Predicate<String> moderator = darf(werte, "moderator");
        Predicate<String> helfer = darf(werte, "helfer");
        // Der Helfer sieht /auftrag nicht: requires fragt dasselbe RECHT (Tafel 31kc-17).
        assertTrue(!helfer.test(AuftragBefehle.RECHT));

        long nr = streit();
        long nehmerVorher = kasse.guthaben(NEHMER);
        long geberVorher = kasse.guthaben(GEBER);
        assertTrue(text(befehle.alsTeam(helfer, TEAM, wer -> befehle.entscheide(wer, nr,
                100, ""))).contains("dir fehlt das Recht"));
        String selbst = text(befehle.alsTeam(moderator, GEBER, wer -> befehle.entscheide(wer,
                nr, 0, "")));
        assertTrue(selbst.contains("betrifft dich selbst") && selbst.contains("Nichts gebucht"),
                selbst);
        assertEquals(Auftrag.Zustand.STREIT, ablage.hole(nr).orElseThrow().zustand());
        assertEquals(nehmerVorher, kasse.guthaben(NEHMER));
        assertEquals(geberVorher, kasse.guthaben(GEBER));
        assertEquals(1_000L, treuhand.stand());

        String gut = text(befehle.alsTeam(moderator, TEAM, wer -> befehle.entscheide(wer, nr,
                100, "")));
        assertTrue(gut.contains("Auftrag " + nr + " entschieden"), gut);
        assertEquals(Auftrag.Zustand.ENTSCHIEDEN, ablage.hole(nr).orElseThrow().zustand());
        assertEquals(nehmerVorher + 1_000L, kasse.guthaben(NEHMER));
        assertEquals(geberVorher, kasse.guthaben(GEBER));
    }

    @Test
    @DisplayName("31kc-29 - Schlichtrecht in BEIDEN Quellen: genau moderator und verwalter"
            + " (Teamwerte-Vorgabe und ausgelieferte config.yml)")
    void schlichtenBeideQuellen() throws Exception {
        for (Teamwerte werte : List.of(Teamwerte.VORGABE, ausgelieferteRollen())) {
            List<String> mit = werte.rollen().stream()
                    .filter(r -> r.rechte().contains("auftrag.schlichten"))
                    .map(Teamwerte.Rolle::schluessel).sorted().toList();
            assertEquals(List.of("moderator", "verwalter"), mit);
        }
    }

    private static int zaehle(String text, String muster) {
        int n = 0;
        for (int i = text.indexOf(muster); i >= 0; i = text.indexOf(muster, i + 1)) {
            n++;
        }
        return n;
    }
}
