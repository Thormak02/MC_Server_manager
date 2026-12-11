package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Bankfachbuch;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Haushinweis;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherHaushinweise;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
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
 * Hausname und Hausrat [09.12.2026, B14 Block 1]: Hausmeldungen nennen den Anzeigenamen
 * (wirtschaft.md 9.12.), der Schluessel bleibt nur, wo er als Befehlsargument steht; der
 * Kaemmerer nennt den Hausrat, und beim Beitritt nennt EINE Zeile den Ort.
 */
class HausBahnBNameTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 9);
    private static final UUID MIETER = Spielerprobe.kennungAus(71);
    private static final UUID GAST = Spielerprobe.kennungAus(72);
    private static final UUID FREMD = Spielerprobe.kennungAus(73);
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    /** anker hat einen Namen, kahl keinen (dann ist der Name der Schluessel). */
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Am Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0),
            new Haus("kahl", "patrizier", null, "altfurt", List.of(),
                    List.of(new Quader(20, 60, 20, 25, 65, 25)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private Hausbuch buch;
    private HausBefehle befehle;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
        Serverprobe.nenne(GAST, "Gero");
        Serverprobe.nenne(FREMD, "Fritz");
    }

    @BeforeEach
    void vorher() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        buch = new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 1, 8, stufen, 15, true),
                () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        befehle = new HausBefehle(buch, SPRACHE, Logger.getAnonymousLogger(),
                name -> "Gero".equals(name) ? GAST : null, id -> null, id -> null);
        assertTrue(ablage.lege(new Hausvertrag("anker", MIETER, 1_000L, 1_000L,
                TAG.plusDays(6), 0, false, "", Instant.parse("2026-12-09T09:00:00Z"), 0L)));
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(MIETER, "anker", GAST).bescheid());
    }

    private static String text(List<Component> zeilen) {
        List<String> t = new ArrayList<>();
        zeilen.forEach(z -> t.add(Sprachprobe.nurText(z)));
        return String.join("\n", t);
    }

    // --- Block 1 a: der Anzeigename -----------------------------------------------------

    @Test
    @DisplayName("31rm - Anzeigename-Tafel: jedes {haus} in HausBefehle mit seinem Wert;"
            + " der Schluessel nur im Befehl (Angebot, Kuendigungsfrage, freie Haeuser); die"
            + " Naehte bekommen den Namen; EINE Namensregel")
    void anzeigenameTafel() {
        String quelle = quelle("HausBefehle.java");
        assertEquals(List.of(
                "ANGEBOT=haus",
                "SCHILD_VERALTET=anzeigename(haus)",
                "KEIN_VERTRAG=anzeigename(haeuser, name)",
                "HEIM_GESPERRT=anzeigename(haeuser, v.haus())",
                "HEIM_KEIN_PUNKT=anzeigename(haeuser, v.haus())",
                "MELDUNG_RAEUMUNG_TEAM=anzeigename(name)",
                "HAUS_WEG=haus",
                "HINWEIS_SCHILD=anzeigename(haeuser, v.haus())",
                "HINWEIS_RUECKBAU=haus",
                "RUECKBAU_FERTIG=anzeigename(haus)",
                "EIGEN_GESPERRT=name",
                "EIGEN_GEKUENDIGT=name",
                "EIGEN=name",
                "FREI=h.schluessel()",
                "GEMIETET=haus",
                "UNBEKANNT=haus",
                "BELEGT=haus",
                "MIETEN_GERAEUMT=haus",
                "GEKUENDIGT=name",
                "KUENDIGEN_FRAGE=haus",
                "KEIN_VERTRAG=name",
                "SCHON_GEKUENDIGT=name",
                "KUENDIGEN_GESPERRT=name",
                "GAST_WEG=haus",
                "GAST_VERALTET=haus",
                "SCHILD_GESETZT=haus",
                "KEIN_VERTRAG=haus",
                "GERAEUMT_TEAM=haus",
                "RAEUMEN_FREI=haus",
                "MELDUNG_GESPERRT=haus",
                "MELDUNG_GERAEUMT=haus",
                "MELDUNG_BEENDET=haus"), hausWerte(quelle));
        // In den statischen Naehten ist "haus" der Anzeigename - den reichen die Aufrufer.
        for (String ruf : List.of(
                "return mietZeilen(sprache, e, anzeigename(haus), buch.werte());",
                "return new Antwort(mietZeilen(sprache, e, anzeigename(name), buch.werte()),",
                "return new Antwort(kuendigZeilen(sprache, e, name, anzeigename(name), vollzogen),",
                "? gastFensterZeilen(sprache, e, anzeigename(haus), name, dazu)",
                ": gastZeilen(sprache, e, anzeigename(haus), name, dazu),",
                "return new Antwort(schildZeilen(sprache, e, anzeigename(haus), text,",
                "return raeumZeilen(sprache, e, anzeigename(name));",
                "meldung(sprache, p, anzeigename(p.vertrag().haus()));",
                "hinweisZeilen(sprache, h, anzeigename(h.haus()))")) {
            assertEquals(1, zaehle(quelle, ruf), ruf);
        }
        assertEquals(2, zaehle(quelle, "mietZeilen(sprache, e, "), "kein dritter Aufruf");
        assertEquals(1, zaehle(quelle, "? schluessel : h.anzeigename();"),
                "EINE Namensregel [B17]");
        assertEquals(1, zaehle(quelle, "return anzeigename(buch.verzeichnis()::mitSchluessel,"
                + " schluessel);"), "die Instanzmethode reicht weiter");
    }

    /** Je {@code Einsatz.von("haus", ...)} der Satz davor und der eingesetzte Wert. */
    private static List<String> hausWerte(String quelle) {
        List<String> werte = new ArrayList<>();
        String marke = "Einsatz.von(\"haus\", ";
        for (int i = quelle.indexOf(marke); i >= 0; i = quelle.indexOf(marke, i + 1)) {
            int anfang = i + marke.length();
            int tiefe = 1;
            int k = anfang;
            while (tiefe > 0) {
                char c = quelle.charAt(k++);
                tiefe += c == '(' ? 1 : c == ')' ? -1 : 0;
            }
            int satz = quelle.lastIndexOf("HausSatz.", i) + "HausSatz.".length();
            int ende = satz;
            while (Character.isUpperCase(quelle.charAt(ende)) || quelle.charAt(ende) == '_') {
                ende++;
            }
            werte.add(quelle.substring(satz, ende) + "=" + quelle.substring(anfang, k - 1));
        }
        return werte;
    }

    @Test
    @DisplayName("31rn - Spielersaetze nennen den Anzeigenamen (Kuendigen, Gast, Liste,"
            + " Mieten, Heim, Raeumen), die Rueckfrage und freie Haeuser dazu den Schluessel"
            + " [B16]; Haus ohne Namen und unbekannter Schluessel -> der Schluessel")
    void spielersaetzeMitNamen() {
        Player mira = new Spielerprobe("Mira", MIETER).spieler();
        Player gero = new Spielerprobe("Gero", GAST).spieler();
        String liste = text(befehle.liste(mira));
        assertTrue(liste.contains("Haus Am Anker (patrizier)"), liste);
        assertTrue(liste.contains("  kahl (kahl, patrizier)"), "frei: Name und Schluessel [B16]");
        String weg = text(befehle.gast(mira, "Gero", false));
        assertEquals("Gero ist kein Gast mehr in Haus Am Anker.", weg);
        String frage = text(befehle.kuendigen(mira, "anker", false));
        assertTrue(frage.startsWith("Haus Am Anker kuendigen?"), frage);
        assertTrue(frage.endsWith("Bestaetigen: /haus kuendigen anker bestaetigen"), frage);
        String erledigt = text(befehle.kuendigen(mira, "anker", true));
        assertTrue(erledigt.startsWith("Haus Am Anker gekuendigt - dein bis"), erledigt);
        assertEquals("Haus Am Anker ist schon gekuendigt.",
                text(befehle.kuendigen(mira, "anker", false)));
        assertEquals("Haus Am Anker ist schon vermietet.",
                text(befehle.mieten(gero, "anker", false)));
        assertTrue(text(befehle.mieten(gero, "kahl", false))
                .endsWith("/haus mieten kahl bestaetigen"), "Angebot: der Schluessel");
        assertEquals("Ein Haus zzz gibt es nicht - /haus zeigt die freien.",
                text(befehle.mieten(gero, "zzz", false)));
        assertEquals("Du mietest kein Haus Am Anker.",
                text(befehle.kuendigen(gero, "anker", false)));
        assertEquals("Du mietest kein Haus kahl.", text(befehle.heim(mira, "kahl")));
        assertTrue(text(befehle.raeumen("anker", "Probe"))
                .startsWith("Haus Am Anker geraeumt."), "Team");
        assertEquals("Haus kahl ist nicht vermietet.", text(befehle.raeumen("kahl", "Probe")));
    }

    // --- Block 1 b/c: Hausrat beim Kaemmerer --------------------------------------------

    @Test
    @DisplayName("31ro - Kaemmerer-Knopf nennt den Hausrat; Hausrat liegt im Bereich BANKFACH,"
            + " nicht ALLGEMEIN; die Kaemmerer-Zeile genau bei Ware, ohne Ware nichts")
    void hausratBeimKaemmerer() {
        assertEquals("Was aus gekuendigten oder geraeumten Faechern stammt und Hausrat aus"
                + " Haeusern - nur hier beim Kaemmerer", Sprachprobe.nurText(
                SPRACHE.eineZeile(MenueSatz.KF_ABHOLEN_ERKLAERUNG, Einsatz.keine())));
        SpeicherAbholfach fach = new SpeicherAbholfach();
        Abholbuch abholbuch = new Abholbuch(fach,
                Clock.fixed(Instant.parse("2026-12-09T11:00:00Z"), ZoneOffset.UTC),
                Logger.getAnonymousLogger());
        assertEquals(0, abholbuch.stand(MIETER, Abholbuch.BANKFACH));
        assertEquals(List.of(), Mietwache.kaemmererZeilen(SPRACHE, 0), "ohne Ware nichts");
        fach.lege(MIETER, Bankfachbuch.herkunftHausrat("anker"),
                Instant.parse("2026-12-09T10:00:00Z"),
                List.of(new Abholgut("1x CHEST", "kiste")));
        assertEquals(1, abholbuch.stand(MIETER, Abholbuch.BANKFACH));
        assertEquals(0, abholbuch.stand(MIETER), "ALLGEMEIN zaehlt den Hausrat nicht");
        List<Component> zeile = Mietwache.kaemmererZeilen(SPRACHE,
                abholbuch.stand(MIETER, Abholbuch.BANKFACH));
        assertEquals("Beim Kaemmerer im Muenzhaus liegt Ware fuer dich - abholen kannst du"
                + " sie nur dort.", text(zeile));
        // Die EINE Stelle: im Beitritt der Mietwache, unter der unveraenderten ALLGEMEIN-Zeile.
        String wache = quelle("Mietwache.java");
        int allgemein = wache.indexOf("Miettext.fachstandZeilen(sprache,\n"
                + "                abholbuch.stand(spieler.getUniqueId())));");
        int bankfach = wache.indexOf("sende(spieler, kaemmererZeilen(sprache,\n"
                + "                abholbuch.stand(spieler.getUniqueId(), Abholbuch.BANKFACH)));");
        assertTrue(allgemein > wache.indexOf("public void beimBeitritt(PlayerJoinEvent"),
                "ALLGEMEIN-Zeile unveraendert im Beitritt");
        assertTrue(bankfach > allgemein && bankfach < wache.indexOf("void imTakt()"),
                "BANKFACH-Zeile im Beitritt, nach ALLGEMEIN");
        assertEquals(1, zaehle(wache, "Abholbuch.BANKFACH"), "genau einmal");
        assertEquals(1, zaehle(wache, "@EventHandler"), "kein zweiter Beitrittszuhoerer");
    }

    @Test
    @DisplayName("31rp - Beitritt nach Rueckbau und Bankfach-Raeumung: der Ort (Kaemmerer)"
            + " steht genau einmal - in der Kaemmerer-Zeile, nicht in den Ereignissaetzen")
    void ortGenauEinmal() {
        SpeicherHaushinweise hinweise = new SpeicherHaushinweise();
        buch.gibHinweise(hinweise);
        befehle.rueckbauFertig(MIETER, "anker", null);
        assertEquals(Haushinweis.Art.RUECKBAU, hinweise.ungelesen(MIETER).get(0).art());
        List<String> gesendet = new ArrayList<>();
        Player mira = (Player) Proxy.newProxyInstance(HausBahnBNameTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> MIETER;
                    case "sendMessage" -> {
                        if (a != null && a.length == 1 && a[0] instanceof Component c) {
                            gesendet.add(Sprachprobe.nurText(c));
                        }
                        yield null;
                    }
                    case "hashCode" -> 7;
                    case "equals" -> selbst == a[0];
                    default -> m.getReturnType() == boolean.class ? Boolean.FALSE : null;
                });
        befehle.liefereHinweise(mira);
        Mietwache.kaemmererZeilen(SPRACHE, 1).forEach(z -> gesendet.add(Sprachprobe.nurText(z)));
        gesendet.add(Sprachprobe.nurText(SPRACHE.eineZeile(MarkSatz.BANKFACH_GERAEUMT_BEITRITT,
                Einsatz.von("nr", 3).mit("wochen", 2))));
        assertEquals(3, gesendet.size(), gesendet.toString());
        assertEquals("Waehrend du fort warst, wurde Haus Am Anker zurueckgebaut.",
                gesendet.get(0));
        long ort = gesendet.stream().filter(z -> z.contains("Kaemmerer")).count();
        assertEquals(1, ort, gesendet.toString());
        assertTrue(gesendet.get(1).startsWith("Beim Kaemmerer"), gesendet.toString());
        // Live (Mieter da) nennt die Rueckbau-Zeile den Ort weiter - dort gibt es keine zweite.
        assertTrue(Sprachprobe.nurText(SPRACHE.eineZeile(HausSatz.RUECKBAU_FERTIG,
                Einsatz.von("haus", "Am Anker"))).contains("beim Kaemmerer"));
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
