package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausablage;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * UNGEWISS im Gast-Fenster ehrlich [10.12.2026, B25, Pruefer 23]: Wirft die Gaeste-Ablage
 * beim Schreiben, sagt das Hausbuch UNGEWISS (statt den Wurf durchzureichen, den HausBefehle
 * als Stoerung "nichts geschehen" las). Das Fenster sagt dann seinen Ungewiss-Satz woertlich
 * mit EINEM absage, die Klage nennt den Fehlertyp genau einmal, und die Gaeste-Seite danach
 * liest frisch - steht der Gast doch, zeigt sie ihn.
 */
class HausBahnBGastUngewissTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBGastUngewissTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete echt = new SpeicherHausmiete();
    /** Was die Ablage beim Schreiben eines Gastes wirft - null: nichts. */
    private RuntimeException wurf;
    /** Ob sie VOR dem Wurf noch schreibt (die verlorene Antwort). */
    private boolean schreibtVorher;
    private final Hausablage ablage = (Hausablage) Proxy.newProxyInstance(
            HausBahnBGastUngewissTest.class.getClassLoader(), new Class<?>[] {Hausablage.class},
            (selbst, m, a) -> {
                boolean schreibt = m.getName().equals("fuegeGastHinzu")
                        || m.getName().equals("entferneGast");
                if (schreibt && wurf != null) {
                    if (schreibtVorher) {
                        m.invoke(echt, a);
                    }
                    throw wurf;
                }
                try {
                    return m.invoke(echt, a);
                } catch (InvocationTargetException fehler) {
                    throw fehler.getCause();
                }
            });
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hauswerte werte = werte();
    private final Instant jetzt = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Zum Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), new Haus.Punkt(1, 0, 1), null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> jetzt, () -> ZONE);
    /** Die Klagen des Hausbuchs (gibWarnung) und die des Befehls-Loggers. */
    private final List<String> klagen = new ArrayList<>();
    private final List<String> befehlsklagen = new ArrayList<>();
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> klaenge = new ArrayList<>();
    private final List<String> geoeffnet = new ArrayList<>();
    private final Player anna = spieler();
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE, logger(),
            name -> "Bert".equals(name) ? BERT : null,
            id -> BERT.equals(id) ? "Bert" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());
    private final Spaeter spaeter = (ticks, was) -> () -> { };
    private final Hausseiten s = seiten();

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen, 12);
    }

    private Logger logger() {
        Logger l = Logger.getAnonymousLogger();
        l.setUseParentHandlers(false);
        l.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                befehlsklagen.add(r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return l;
    }

    private Player spieler() {
        return (Player) Proxy.newProxyInstance(HausBahnBGastUngewissTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "getLocation" -> new Location(altfurt, 1, 0, 1);
                    case "playSound" -> {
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

    private Hausseiten seiten() {
        buch.gibWarnung(klagen::add);
        Hausseiten h = new Hausseiten(befehle, SPRACHE,
                name -> "altfurt".equals(name) ? altfurt : null);
        h.gibKlaenge(() -> KLAENGE);
        h.gibEingabe(new Dialogeingabe(SPRACHE, spaeter, Logger.getAnonymousLogger()),
                spaeter, (wer, figur, seite) -> {
                    geoeffnet.add(seite);
                    return zeige(wer, seite) != null;
                });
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

    /** Annas Haus Zum Anker, noch ohne Gast; der Mietbeginn fuer das Fenster. */
    private Instant annaMietet() {
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
        return buch.vertrag("anker").gemietetAm();
    }

    /** Ob die (frisch gezeichnete) Seite Berts Kopf traegt. */
    private static boolean mitBert(Menuetafel t) {
        assertNotNull(t, "eine Tafel erwartet");
        return t.eintraege().stream().anyMatch(e -> e.ziel() instanceof Menuetafel.Ziel.Seite z
                && z.name().equals(Hausseiten.GAST_WEG + "anker:Bert"));
    }

    private static String bild(Satz satz) {
        return Sprachprobe.bild(SPRACHE.bau(satz, 1L, Einsatz.keine()).get(0));
    }

    private void leeren() {
        klaenge.clear();
        gesendet.clear();
        geoeffnet.clear();
        klagen.clear();
        befehlsklagen.clear();
    }

    @Test
    @DisplayName("31tr - Gast-Fenster, Ablage wirft beim Eintragen: UNGEWISS, der Fenstersatz"
            + " woertlich, EIN absage, EINE Klage mit Fehlertyp; Gaeste-Seite liest frisch")
    void fensterUngewiss() {
        Instant beginn = annaMietet();
        Haus anker = verzeichnis.mitSchluessel("anker");
        String satz = bild(HausSatz.GAST_UNGEWISS);
        assertTrue(satz.contains("vielleicht") && !satz.contains("/haus"), satz);
        // a) geschrieben, dann geworfen: der Gast steht - die Seite danach zeigt ihn.
        wurf = new IllegalStateException("Netz ist weg");
        schreibtVorher = true;
        leeren();
        s.nachGastFenster(anna, meinhard, anker, "Bert", beginn);
        assertEquals(List.of(satz), gesendet);
        assertEquals(List.of("probe:absage"), klaenge, "EIN Klang, kein blaettern danach");
        assertEquals(1, klagen.size(), String.valueOf(klagen));
        assertTrue(klagen.get(0).contains("IllegalStateException: Netz ist weg")
                && klagen.get(0).contains("anker"), klagen.get(0));
        assertEquals(List.of(), befehlsklagen, "keine zweite Klage (Stoerung)");
        assertEquals(List.of(Hausseiten.GAESTE_NACH_TAT + "anker"), geoeffnet);
        wurf = null;
        assertTrue(mitBert(s.gaeste(anna, meinhard, anker)), "Bert steht - frisch gelesen");
        // b) geworfen, ohne zu schreiben: dieselbe ehrliche Antwort, die Seite ohne Bert.
        assertEquals(Hausbuch.Bescheid.GUT, buch.entferneGast(ANNA, "anker", BERT).bescheid());
        wurf = new IllegalStateException("Netz ist weg");
        schreibtVorher = false;
        leeren();
        s.nachGastFenster(anna, meinhard, anker, "Bert", beginn);
        assertEquals(List.of(satz), gesendet);
        assertEquals(List.of("probe:absage"), klaenge);
        assertEquals(1, klagen.size(), String.valueOf(klagen));
        wurf = null;
        assertTrue(!mitBert(s.gaeste(anna, meinhard, anker)), "Bert fehlt - frisch gelesen");
        // c) ein Programmfehler: Die Klage nennt seinen Typ, nicht nur die Meldung.
        wurf = new NoSuchElementException("No value present");
        leeren();
        assertEquals(Hausbuch.Bescheid.UNGEWISS, buch.ladeEin(ANNA, "anker", BERT).bescheid());
        assertEquals(1, klagen.size(), String.valueOf(klagen));
        assertTrue(klagen.get(0).contains("NoSuchElementException"), klagen.get(0));
    }

    @Test
    @DisplayName("31ts - Ausladen am Kopf, Ablage wirft: UNGEWISS mit dem /haus-Ungewiss-Satz"
            + " woertlich, EIN absage, Seite bleibt still und liest frisch")
    void kopfUngewiss() {
        annaMietet();
        wurf = null;
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(ANNA, "anker", BERT).bescheid());
        String kopf = Hausseiten.GAST_WEG + "anker:Bert";
        assertTrue(mitBert(zeige(anna, Hausseiten.GAESTE + "anker")));
        wurf = new IllegalStateException("Antwort verloren");
        schreibtVorher = true;
        leeren();
        Menuetafel danach = zeige(anna, kopf);
        assertEquals(List.of(bild(HausSatz.UNGEWISS)), gesendet);
        assertEquals(List.of("probe:absage"), klaenge, "EIN Klang, die Seite still");
        assertEquals(1, klagen.size(), String.valueOf(klagen));
        assertTrue(klagen.get(0).contains("ausgetragen")
                && klagen.get(0).contains("IllegalStateException"), klagen.get(0));
        assertEquals(List.of(), befehlsklagen);
        assertTrue(!mitBert(danach), "Bert ist heraus - die Seite liest frisch");
        // Der Befehlsweg sagt fuer UNGEWISS den Ungewiss-Satz, nicht mehr VERALTET.
        Hausbuch.Ergebnis ungewiss = new Hausbuch.Ergebnis(Hausbuch.Bescheid.UNGEWISS, 0L, 0L,
                0L, null);
        assertEquals(List.of(bild(HausSatz.UNGEWISS)), HausBefehle.gastZeilen(SPRACHE,
                ungewiss, "Zum Anker", "Bert", false).stream().map(Sprachprobe::bild).toList());
    }

    @Test
    @DisplayName("31tt - Quelltext: Hausbuch faengt NUR das Schreiben der Gaeste und klagt an"
            + " einer Stelle mit dem Fehlertyp")
    void tafel() {
        String b = quelle("Hausbuch.java");
        assertEquals(1, Quellen.zaehle(b, "private Ergebnis gastUngewiss("));
        assertEquals(1, Quellen.zaehle(b, "return gastUngewiss(\"eingetragen\", haus, gast, v,"
                + " fehler);"));
        assertEquals(1, Quellen.zaehle(b, "return gastUngewiss(\"ausgetragen\", haus, gast, v,"
                + " fehler);"));
        int a = b.indexOf("private Ergebnis gastUngewiss(");
        String rumpf = b.substring(a, b.indexOf("return new Ergebnis(Bescheid.UNGEWISS", a));
        assertTrue(rumpf.contains("fehler.getClass().getSimpleName()"), rumpf);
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
