package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Hausschuld beim Kaemmerer [09.12.2026, B6 Block 2]: dieselbe Naht wie das Tuerschild. */
class HausBahnBKaemmererTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBKaemmererTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private Hauswerte werte = werte(1_000L);
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            haus("anker", 0, new Haus.Punkt(200, 0, 0)), haus("kate", 100, null)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant(), () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private Location wo = new Location(altfurt, 1, 0, 1);
    private final Player anna = spieler(ANNA, "Anna");
    private final Player bert = spieler(BERT, "Bert");
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> "Bert".equals(name) ? BERT : null,
            id -> BERT.equals(id) ? "Bert" : ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Hausseiten seiten = new Hausseiten(befehle, SPRACHE,
            name -> "altfurt".equals(name) ? altfurt : null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());

    private static Hauswerte werte(long miete) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", miete);
        return new Hauswerte(true, 3, 1, 2, 8, stufen);
    }

    private static Haus haus(String schluessel, int x, Haus.Punkt schild) {
        return new Haus(schluessel, "patrizier", schluessel, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), schild, null, 0);
    }

    private Player spieler(UUID kennung, String name) {
        return (Player) Proxy.newProxyInstance(HausBahnBKaemmererTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> kennung;
                    case "getName" -> name;
                    case "getLocation" -> wo.clone();
                    case "sendMessage" -> {
                        if (a != null && a.length == 1 && a[0] instanceof Component c) {
                            gesendet.add(Sprachprobe.bild(c));
                        }
                        yield null;
                    }
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    default -> m.getReturnType() == boolean.class ? false : null;
                });
    }

    private void geld(UUID wer, long betrag) {
        kasse.gutschreiben(wer, betrag, Buchungsgrund.TAGESBONUS);
    }

    /** Die Seitenziele der Tafel, je Fach "satzname->ziel". */
    private static List<String> knoepfe(Menuetafel t) {
        assertNotNull(t, "eine Tafel erwartet");
        List<String> l = new ArrayList<>();
        for (Menuetafel.Eintrag e : t.eintraege()) {
            String ziel = e.ziel() instanceof Menuetafel.Ziel.Seite s ? s.name()
                    : e.ziel().getClass().getSimpleName();
            l.add(e.erklaerung() + "->" + ziel);
        }
        return l;
    }

    private final Figurenliste.Figur kaemmerer = new Figurenliste.Figur("kaemmerer",
            "altfurt", 50, 0, 50, 0F, "cartographer", "plains", "Kaemmerer Ulrich", "bankfach",
            List.of());
    /** Was der Aufrufer ohne Schuld zeigt - hier eine erkennbare leere Tafel. */
    private final Menuetafel ohne = new Menuetafel(MenueSatz.FG_TITEL, 1, List.of(),
            Einsatz.von("name", "ohne"));

    @Test
    @DisplayName("31nb - Kaemmerer: Zeile nur mit Schuld, Ja mit Preis im Namen, Steuerschuld laesst Tilgen zu, zweites Ja tut nichts")
    void zeileUndZahlen() {
        wo = new Location(altfurt, 51, 0, 51);
        assertNull(seiten.kaemmererKnopf(anna, Figurmenue.KF_HAUSSCHULD), "ohne Schuld keine Zeile");
        Figurmenue.Kammerlage lage = new Figurmenue.Kammerlage("Kaemmerer Ulrich", List.of(),
                List.of(), null, 1);
        assertTrue(knoepfe(Figurmenue.kaemmerer(lage, null)).stream()
                .noneMatch(k -> k.contains("MENUE_ZAHLEN")));
        ablage.mehreHausschuld(ANNA, 500L, java.time.Instant.EPOCH);
        Menuetafel.Eintrag knopf = seiten.kaemmererKnopf(anna, Figurmenue.KF_HAUSSCHULD);
        assertNotNull(knopf);
        assertEquals(20, knopf.fach());
        assertTrue(knoepfe(Figurmenue.kaemmerer(lage, knopf))
                .contains("MENUE_ZAHLEN_ERKLAERUNG->" + Hausseiten.KF_JA_ZAHLEN));
        List<String> ja = knoepfe(seiten.kaemmererSeite(anna, kaemmerer, Hausseiten.KF_JA_ZAHLEN,
                () -> ohne));
        assertTrue(ja.contains("MENUE_JA_ZAHLEN->kf-tu-hausschuld:500"), ja.toString());
        // Steuerschuld sperrt das Tilgen NICHT.
        buch.gibSteuersperre(new de.freimarken.kern.Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return true;
            }

            @Override
            public boolean stadtGesperrt(de.freimarken.kern.Parzelle stadt) {
                return true;
            }
        });
        geld(ANNA, 800L);
        assertNull(seiten.kaemmererSeite(anna, kaemmerer, "kf-tu-hausschuld:500", () -> ohne));
        assertEquals(0L, buch.schuld(ANNA));
        assertEquals(300L, kasse.guthaben(ANNA));
        // Zweites Ja: nichts offen - die Kaemmerer-Seite, nichts gebucht.
        assertEquals(ohne, seiten.kaemmererSeite(anna, kaemmerer, "kf-tu-hausschuld:500",
                () -> ohne));
        assertEquals(300L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31nc - Kaemmerer: Ja ausser Reichweite = Absage, nichts gebucht; anderer Preis im Namen = neue Ja-Seite")
    void fernUndPreis() {
        ablage.mehreHausschuld(ANNA, 500L, java.time.Instant.EPOCH);
        geld(ANNA, 1_000L);
        wo = new Location(altfurt, 100, 0, 100);
        assertNull(seiten.kaemmererSeite(anna, kaemmerer, "kf-tu-hausschuld:500", () -> ohne));
        assertEquals(500L, buch.schuld(ANNA), "fern zahlt nie");
        assertEquals(1_000L, kasse.guthaben(ANNA));
        assertTrue(gesendet.get(gesendet.size() - 1).contains("Kaemmerer"), gesendet.toString());
        wo = new Location(altfurt, 50, 0, 50);
        List<String> neu = knoepfe(seiten.kaemmererSeite(anna, kaemmerer,
                "kf-tu-hausschuld:300", () -> ohne));
        assertTrue(neu.contains("MENUE_JA_ZAHLEN->kf-tu-hausschuld:500"), neu.toString());
        assertEquals(500L, buch.schuld(ANNA), "anderer Preis bucht nie");
        List<String> kaputt = knoepfe(seiten.kaemmererSeite(anna, kaemmerer,
                "kf-tu-hausschuld:-500", () -> ohne));
        assertTrue(kaputt.contains("MENUE_JA_ZAHLEN->kf-tu-hausschuld:500"), kaputt.toString());
        assertEquals(1_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31nd - Quelltext: Kaemmerer und Tuerschild zahlen ueber zahleSchuld; Ortsmenues bekommt die Hausschuld beim Start")
    void verdrahtung() {
        // Ortsmenues ist CRLF - die Zeilenenden gleichziehen, dann suchen.
        String orts = quelle("Ortsmenues.java").replace("\r", "");
        int a = orts.indexOf("private Menuetafel bankfachseite(");
        String rumpf = orts.substring(a, orts.indexOf("\n    }\n", a));
        assertTrue(rumpf.contains("hs.kaemmererSeite(wer, figur, seite,")
                && rumpf.contains("hs.kaemmererKnopf(wer, Figurmenue.KF_HAUSSCHULD)"), rumpf);
        assertEquals(0, Quellen.zaehle(rumpf, "Figurmenue.kaemmerer(lage);"),
                "jede Uebersicht traegt die Hausschuld");
        String seitenText = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seitenText, "befehle.zahlenTat(wer)"), "EINE Zahlstelle");
        String plugin = quelle("FreimarkenPlugin.java");
        int b = plugin.indexOf("private void richteHausmenueEin(");
        assertTrue(plugin.substring(b, plugin.indexOf("\n    }\n", b))
                .contains("Hausseiten kaemmererseiten = new Hausseiten(befehle,"));
        assertEquals(1, Quellen.zaehle(plugin, "ortsmenues.gibHausschuld(kaemmererseiten);"));
        assertEquals(1, Quellen.zaehle(plugin, "gibHausschuld("));
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new IllegalStateException(name);
    }
}
