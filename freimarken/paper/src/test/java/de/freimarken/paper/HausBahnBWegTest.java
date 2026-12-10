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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Haus ist weg [10.12.2026, B25]: Faellt ein Haus zwischen Zeichnen und Klick aus dem
 * Verzeichnis, sagt JEDER Zweig der Hausseiten genau EINEN Satz mit genau EINEM absage, und
 * danach kommt die Startseite still (Marke). Der Seitenklang wird wie in Ortsmenues.zeigeOrt
 * ueber {@link Ortsmenues#seitenklang} nachgespielt - eine Probe, die nur die Klaenge von
 * Hausseiten zaehlte, saehe ein blaettern dazu nicht.
 */
class HausBahnBWegTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBWegTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hauswerte werte = werte();
    private final Instant jetzt = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant();
    /** Das Verzeichnis - die Probe tauscht es aus wie ein Neuladen der config.yml. */
    private Hausverzeichnis verzeichnis = verzeichnis(true);
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> jetzt, () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> klaenge = new ArrayList<>();
    private int zugemacht;
    private final Player anna = spieler();
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> switch (name) {
                case "Anna" -> ANNA;
                case "Bert" -> BERT;
                default -> null;
            }, id -> BERT.equals(id) ? "Bert" : ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());
    /** Die geoeffneten Seiten des Oeffners (wie hausmenues::oeffneSeite). */
    private final List<String> geoeffnet = new ArrayList<>();
    private final Spaeter spaeter = (ticks, was) -> () -> { };
    private final Hausseiten s = seiten(true);

    private static Haus haus(String schluessel, String name, int x) {
        return new Haus(schluessel, "patrizier", name, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), new Haus.Punkt(x + 1, 0, 1), null, 0);
    }

    private static Hausverzeichnis verzeichnis(boolean mitAnker) {
        List<Haus> haeuser = new ArrayList<>();
        if (mitAnker) {
            haeuser.add(haus("anker", "Zum Anker", 0));
        }
        haeuser.add(haus("kate", "Die Kate", 100));
        return Hausverzeichnis.pruefe(haeuser, List.of("patrizier"), List.of()).verzeichnis();
    }

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen, 12);
    }

    private Player spieler() {
        return (Player) Proxy.newProxyInstance(HausBahnBWegTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "getLocation" -> new Location(altfurt, 1, 0, 1);
                    case "closeInventory" -> {
                        zugemacht++;
                        yield null;
                    }
                    case "playSound" -> {
                        // Vor allem anderen mitschreiben - auch ein werfender Aufruf zaehlt.
                        if (a != null && a.length == 1 && a[0] instanceof Sound s) {
                            klaenge.add(s.name().asString());
                        } else {
                            klaenge.add("andere Form");
                        }
                        yield null;
                    }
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

    private Hausseiten seiten(boolean mitOeffner) {
        Hausseiten h = new Hausseiten(befehle, SPRACHE,
                name -> "altfurt".equals(name) ? altfurt : null);
        h.gibKlaenge(() -> KLAENGE);
        if (mitOeffner) {
            h.gibEingabe(new Dialogeingabe(SPRACHE, spaeter, Logger.getAnonymousLogger()),
                    spaeter, (wer, figur, seite) -> {
                        geoeffnet.add(seite);
                        return zeige(wer, seite) != null;
                    });
        }
        return h;
    }

    /** Wie Ortsmenues.zeigeOrt: Seite holen, nur wenn sie offen ist, ihr Seitenklang. */
    private Menuetafel zeige(Player wer, String seite) {
        Menuetafel t = s.seite(wer, meinhard, seite);
        if (t != null) {
            Ortsmenues.klinge(wer, Ortsmenues.seitenklang(KLAENGE, seite));
        }
        return t;
    }

    /** Annas Haus Zum Anker mit Bert als Gast - ohne Menue, ohne Klang. */
    private Haus annaMitGast() {
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(ANNA, "anker", BERT).bescheid());
        return verzeichnis.mitSchluessel("anker");
    }

    /** Der Satz fuer "anker gibt es nicht mehr" [B27] - woertlich aus der Vorlage. */
    private static String wegSatz() {
        String satz = Sprachprobe.bild(SPRACHE.bau(HausSatz.HAUS_WEG, 1L,
                Einsatz.von("haus", "anker")).get(0));
        assertEquals("&#d9564dDas Haus anker gibt es nicht mehr - nichts geaendert.", satz);
        return satz;
    }

    private void leeren() {
        klaenge.clear();
        gesendet.clear();
        geoeffnet.clear();
        zugemacht = 0;
    }

    /** Nach "weg": EIN Satz, EIN absage, dann die Startseite mit der Marke - still. */
    private void genauEinmalWeg(String was) {
        assertEquals(List.of(wegSatz()), gesendet, was);
        assertEquals(List.of("probe:absage"), klaenge, was);
        assertEquals(List.of(Hausseiten.START_NACH_TAT), geoeffnet, was);
        assertNull(Ortsmenues.seitenklang(KLAENGE, Hausseiten.START_NACH_TAT), was);
    }

    @Test
    @DisplayName("31to - Haus nach dem Zeichnen weg: jeder Zweig (auch Gast-Weg) sagt GENAU"
            + " einen Satz mit GENAU einem absage, danach die Startseite still; keine Tat")
    void jederZweig() {
        annaMitGast();
        String kopf = null;
        Menuetafel gaeste = zeige(anna, Hausseiten.GAESTE + "anker");
        for (Menuetafel.Eintrag e : gaeste.eintraege()) {
            if (e.ziel() instanceof Menuetafel.Ziel.Seite seite
                    && seite.name().startsWith(Hausseiten.GAST_WEG)) {
                kopf = seite.name();
            }
        }
        assertEquals(Hausseiten.GAST_WEG + "anker:Bert", kopf, "der gezeichnete Kopf");
        verzeichnis = verzeichnis(false);
        for (String seite : List.of(kopf, Hausseiten.HAUS + "anker",
                Hausseiten.HEIM + "anker", Hausseiten.SCHILD + "anker",
                Hausseiten.EINLADEN + "anker", Hausseiten.JA_MIETEN + "anker",
                Hausseiten.TU_MIETEN + "anker", Hausseiten.JA_KUENDIGEN + "anker",
                Hausseiten.TU_KUENDIGEN + "anker", Hausseiten.GAESTE + "anker",
                Hausseiten.GAST_WEG + "anker")) {
            leeren();
            assertNull(zeige(anna, seite), seite);
            genauEinmalWeg(seite);
            assertEquals(0, zugemacht, "das Menue bleibt offen (Startseite): " + seite);
        }
        assertEquals(List.of(BERT), buch.gaeste("anker"), "kein Gast ausgeladen");
        assertTrue(buch.vertrag("anker") != null && !buch.vertrag("anker").gekuendigt(),
                "nichts gekuendigt");
    }

    @Test
    @DisplayName("31tp - Gast-Fenster nach dem Wegfall: keine Tat, EIN Satz, EIN absage,"
            + " Startseite still; Gaeste-Seite nach der Tat sagt nur den Satz; ohne Oeffner zu")
    void fensterUndOhneOeffner() {
        Haus anker = annaMitGast();
        Instant beginn = buch.vertrag("anker").gemietetAm();
        assertEquals(Hausbuch.Bescheid.GUT, buch.entferneGast(ANNA, "anker", BERT).bescheid());
        verzeichnis = verzeichnis(false);
        leeren();
        s.nachGastFenster(anna, meinhard, anker, "Bert", beginn);
        genauEinmalWeg("Gast-Fenster");
        assertEquals(List.of(), buch.gaeste("anker"), "nichts eingetragen");
        // Die Gaeste-Seite NACH der Tat: Die Tat hat geklungen - nur der Satz, kein Klang.
        leeren();
        assertNull(zeige(anna, Hausseiten.GAESTE_NACH_TAT + "anker"));
        assertEquals(List.of(wegSatz()), gesendet);
        assertEquals(List.of(), klaenge);
        assertEquals(List.of(Hausseiten.START_NACH_TAT), geoeffnet);
        // Ohne Oeffner (Kaemmerer-Instanz, Proben): EIN Satz, EIN absage, das Menue ist zu.
        Hausseiten ohne = seiten(false);
        leeren();
        assertNull(ohne.seite(anna, meinhard, Hausseiten.HAUS + "anker"));
        assertEquals(List.of(wegSatz()), gesendet);
        assertEquals(List.of("probe:absage"), klaenge);
        assertEquals(1, zugemacht);
        // Die Startseite mit der Marke ist die Startseite.
        verzeichnis = verzeichnis(true);
        Menuetafel start = s.seite(anna, meinhard, Hausseiten.START_NACH_TAT);
        assertNotNull(start);
        assertEquals(s.start(anna, meinhard).eintraege().size(), start.eintraege().size());
    }

    @Test
    @DisplayName("31tq - Quelltext: weg genau einmal gebaut, jeder Zweig mit h == null ruft"
            + " ihn, keiner hat einen eigenen null-Weg zur Startseite")
    void tafel() {
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten, "private Menuetafel weg("));
        assertEquals(0, Quellen.zaehle(seiten, "HausSatz.UNBEKANNT"));
        assertEquals(1, Quellen.zaehle(seiten, "HausBefehle.hausWeg(sprache, "));
        assertEquals(1, Quellen.zaehle(seiten, "oeffner.oeffne(wer, figur, START_NACH_TAT)"));
        int a = seiten.indexOf("public Menuetafel seite(");
        String rumpf = seiten.substring(a, seiten.indexOf("Menuetafel start(Player wer", a));
        assertEquals(8, Quellen.zaehle(rumpf, "Haus h = "), rumpf);
        assertEquals(8, Quellen.zaehle(rumpf, "h == null"), rumpf);
        assertEquals(8, Quellen.zaehle(rumpf, "weg(wer, figur, "), rumpf);
        // Die Startseite nur noch als Rueckfall ohne Schuld und am Ende (kein Hausname).
        assertEquals(2, Quellen.zaehle(rumpf, "start(wer, figur)"), rumpf);
        // Gast-Fenster [B25] und Namensschild-Fenster [B26].
        assertEquals(2, Quellen.zaehle(seiten, "weg(wer, figur, h.schluessel(), false);"));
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
