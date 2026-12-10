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

/** Das Hausmenue [09.12.2026, B5 Block 1/2]: Knoepfe je Lage, Naehe, Verdrahtung. */
class HausseitenBahnBTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausseitenBahnBTest.class.getClassLoader(), new Class<?>[] {World.class},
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
        return (Player) Proxy.newProxyInstance(HausseitenBahnBTest.class.getClassLoader(),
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

    @Test
    @DisplayName("31ls - Hausmenue: Knoepfe je Lage (frei, fremd, eigen, Schuld); hs:<unbekannt> -> Satz, Start mit Marke")
    void knoepfeJeLage() {
        // Frei: Info und [Mieten] - nichts zum Zahlen, Kuendigen, keine Gaeste.
        List<String> frei = knoepfe(seiten.seite(anna, meinhard, "hs:kate"));
        assertTrue(frei.contains("MENUE_MIETEN_ERKLAERUNG->ja-hs-mieten:kate"), frei.toString());
        assertTrue(frei.stream().noneMatch(k -> k.contains("KUENDIGEN") || k.contains("GAESTE")),
                frei.toString());
        // Bert mietet kate (Rueckfall /haus).
        geld(BERT, 10_000L);
        befehle.mieten(bert, "kate", false);
        befehle.mieten(bert, "kate", true);
        assertNotNull(buch.vertrag("kate"));
        // Fremd: "bewohnt von Bert", kein Knopf zum Mieten, Kuendigen oder fuer Gaeste.
        List<String> fremd = knoepfe(seiten.seite(anna, meinhard, "hs:kate"));
        assertTrue(fremd.contains("MENUE_BEWOHNT->Nichts"), fremd.toString());
        assertTrue(fremd.stream().noneMatch(k -> k.contains("MIETEN") || k.contains("KUENDIGEN")
                || k.contains("GAESTE")), fremd.toString());
        // Eigen: Gaeste und Kuendigen, kein Mieten, ohne Schuld kein Zahlen.
        List<String> eigen = knoepfe(seiten.seite(bert, meinhard, "hs:kate"));
        assertTrue(eigen.contains("MENUE_GAESTE_ERKLAERUNG->hs-gaeste:kate"), eigen.toString());
        assertTrue(eigen.contains("MENUE_KUENDIGEN_ERKLAERUNG->ja-hs-kuendigen:kate"),
                eigen.toString());
        assertTrue(eigen.stream().noneMatch(k -> k.contains("MIETEN") || k.contains("ZAHLEN")),
                eigen.toString());
        // Start: Bert sieht sein Haus oben (Fach 9), ohne Schuld kein Zahlknopf.
        Menuetafel start = seiten.seite(bert, meinhard, Figurmenue.START);
        assertTrue(start.eintraege().stream().anyMatch(e -> e.fach() == 9
                && e.erklaerung() == HausSatz.MENUE_EIGEN), knoepfe(start).toString());
        assertTrue(knoepfe(start).stream().noneMatch(k -> k.contains("ZAHLEN")));
        // Unbekanntes Haus [B25]: EIN Satz; ohne Oeffner ist das Menue danach zu, mit
        // Oeffner kommt die Startseite mit der Marke (HausBahnBWegTest) - und die ist der Start.
        gesendet.clear();
        assertNull(seiten.seite(anna, meinhard, "hs:gibtsnicht"));
        assertEquals(1, gesendet.size(), gesendet.toString());
        assertTrue(gesendet.get(0).contains("gibtsnicht"), gesendet.toString());
        List<String> unbekannt = knoepfe(seiten.seite(anna, meinhard,
                Hausseiten.START_NACH_TAT));
        assertTrue(unbekannt.contains("MENUE_INFO_ERKLAERUNG->Nichts"), unbekannt.toString());
        // Gesperrt mit Schuld: Start und Haus zeigen [Zahlen].
        ablage.mehreHausschuld(BERT, 700L, java.time.Instant.EPOCH);
        assertTrue(knoepfe(seiten.seite(bert, meinhard, Figurmenue.START))
                .contains("MENUE_ZAHLEN_ERKLAERUNG->ja-hs-zahlen"));
        assertTrue(knoepfe(seiten.seite(bert, meinhard, "hs:kate"))
                .contains("MENUE_ZAHLEN_ERKLAERUNG->ja-hs-zahlen"));
    }

    @Test
    @DisplayName("31lt - Hausmenue: Ja nur in der Naehe (Hausverwalter oder Tuerschild); fern = Absage, nichts gebucht; neuer Preis = neues Angebot")
    void naehe() {
        geld(ANNA, 10_000L);
        // Beim Hausverwalter: die Bestaetigung merkt das Angebot.
        Menuetafel ja = seiten.seite(anna, meinhard, "ja-hs-mieten:anker");
        assertTrue(knoepfe(ja).contains("MENUE_JA_MIETEN->hs-tu-mieten:anker"),
                knoepfe(ja).toString());
        // Weggegangen: Absage, nichts gebucht.
        wo = new Location(altfurt, 100, 0, 100);
        assertNull(seiten.seite(anna, meinhard, "hs-tu-mieten:anker"));
        assertNull(buch.vertrag("anker"), "fern bucht nie");
        assertEquals(10_000L, kasse.guthaben(ANNA));
        assertTrue(gesendet.get(gesendet.size() - 1).contains("Hausverwalter"),
                gesendet.toString());
        // Am Tuerschild von anker (200, 0, 0) gilt es auch - aber der Preis ist neu.
        wo = new Location(altfurt, 201, 0, 1);
        werte = werte(1_500L);
        assertNull(seiten.seite(anna, meinhard, "hs-tu-mieten:anker"));
        assertNull(buch.vertrag("anker"), "neuer Preis bucht nie");
        assertEquals(10_000L, kasse.guthaben(ANNA));
        // Das neue Angebot steht: das naechste Ja bucht genau einmal.
        assertNull(seiten.seite(anna, meinhard, "hs-tu-mieten:anker"));
        assertNotNull(buch.vertrag("anker"), gesendet.toString());
        assertEquals(7_000L, kasse.guthaben(ANNA));
        // Am Schild eines ANDEREN Hauses (kate hat keins) oder weit weg: kein Zahlen.
        ablage.mehreHausschuld(ANNA, 500L, java.time.Instant.EPOCH);
        wo = new Location(altfurt, 100, 0, 100);
        assertNull(seiten.seite(anna, meinhard, "hs-tu-zahlen"));
        assertEquals(500L, buch.schuld(ANNA), "fern zahlt nie");
        // Am eigenen Schild: gezahlt.
        wo = new Location(altfurt, 200, 0, 0);
        assertNull(seiten.seite(anna, meinhard, "hs-tu-zahlen"));
        assertEquals(0L, buch.schuld(ANNA));
    }

    @Test
    @DisplayName("31lu - Tuerschild findet sein Haus; melde(\"haus\") nur beim Start; Schildwache und oeffneSeite verdrahtet")
    void verdrahtung() {
        assertEquals("anker", Hausschildwache.hausAm(verzeichnis, 200, 0, 0).schluessel());
        assertNull(Hausschildwache.hausAm(verzeichnis, 200, 1, 0));
        assertNull(Hausschildwache.hausAm(null, 200, 0, 0));
        String plugin = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(plugin, "ortsmenues.melde(\"haus\", "),
                "genau ein melde - ein zweites wirft");
        int a = plugin.indexOf("private void richteHausmenueEin(");
        int b = plugin.indexOf("\n    }\n", a);
        assertTrue(a > 0 && b > a);
        String rumpf = plugin.substring(a, b);
        assertTrue(rumpf.contains("ortsmenues.melde(\"haus\"")
                && rumpf.contains("new Hausschildwache(")
                && rumpf.contains("ortsmenues.oeffneSeite(wer, figur,"), rumpf);
        int c = plugin.indexOf("private void richteBahnBEin(");
        assertTrue(plugin.substring(c, plugin.indexOf("\n    }\n", c))
                .contains("richteHausmenueEin();"), "nur beim Start");
        int d = plugin.indexOf("private List<String> uebernimmBahnB(");
        assertTrue(!plugin.substring(d, plugin.indexOf("\n    }\n", d))
                .contains("richteHausmenueEin"), "Neuladen meldet nicht erneut");
        assertEquals(1, Quellen.zaehle(plugin, "richteHausmenueEin();"));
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
