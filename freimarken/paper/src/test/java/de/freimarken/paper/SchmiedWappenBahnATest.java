package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Buchung;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gravurbuch;
import de.freimarken.kern.Gravurwerte;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Schmiedebuch;
import de.freimarken.kern.Schmiedewerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherVerzierungen;
import de.freimarken.kern.SpeicherWappen;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Verzierungsbuch;
import de.freimarken.kern.Verzierungswerte;
import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenablage;
import de.freimarken.kern.Wappenbuch;
import de.freimarken.kern.Wappenwerte;
import de.freimarken.kern.Zug;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Wartesperre nach einem ungewissen Schildwappen [09.12.2026, A19]: dieselbe Sperre wie
 * bei jeder anderen Schmied-Tat ({@code SchmiedBefehle.ungewiss}/{@code riegel}). Die Proben
 * gehen den Weg des Spiels: {@code Ortsmenues.zeige} fragt die Sperre vor jeder Seite.
 */
@DisplayName("Schmied - Wartesperre nach ungewissem Schildwappen (Bahn A)")
class SchmiedWappenBahnATest {

    private static <T> T attrappe(Class<T> art, java.lang.reflect.InvocationHandler wer) {
        return art.cast(Proxy.newProxyInstance(SchmiedWappenBahnATest.class.getClassLoader(),
                new Class<?>[] {art}, wer));
    }

    private static Object standard(Object selbst, java.lang.reflect.Method m, Object[] a) {
        return switch (m.getName()) {
            case "equals" -> selbst == a[0];
            case "hashCode" -> System.identityHashCode(selbst);
            case "toString" -> m.getDeclaringClass().getSimpleName();
            default -> {
                Class<?> r = m.getReturnType();
                if (r == boolean.class) {
                    yield false;
                }
                if (r == int.class) {
                    yield 0;
                }
                if (r == long.class) {
                    yield 0L;
                }
                yield null;
            }
        };
    }

    private static final World ALTFURT = attrappe(World.class, SchmiedWappenBahnATest::standard);
    private static final Jagdliste.Knopf THEKE = new Jagdliste.Knopf(93, -54, 23);
    private static final Instant JETZT = Instant.parse("2026-12-09T20:00:00Z");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    /** Eigene Zahlen, nicht die Vorgabe - Schildwappen 7 Goldmark. */
    private static final Wappenwerte WERTE =
            new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L, 7L);
    private static final Figurenliste.Figur KONRAD = new Figurenliste.Figur("konrad", "altfurt",
            93, -60, 25, 0F, "armorer", "plains", "Ruestungsschmied Konrad",
            Figurenliste.SCHMIED + Wappenschild.GRUPPE, List.of());
    private static final Wappenschild.Schild SCHILD =
            new Wappenschild.Schild("shield", false, false, false, "0:1:AAA");

    private final Sprache sprache = Sprachprobe.spracheAusDemJar();
    /** Die Uhr der Wartesperre, in Millisekunden. */
    private long jetzt = 5_000_000L;
    /** Ob die Goldmark-Kasse beim Abbuchen ungewiss wirft. */
    private boolean goldWirft;
    /** Je Abbuchungsversuch der Goldmark eine Zeile - geschrieben VOR dem Aufruf. */
    private final List<String> goldVersuche = new ArrayList<>();
    /** Das Stueck in der Haupthand, wie der Schmied es sieht. */
    private Schmiedebuch.Stueck hand = Schmiedebuch.Stueck.leer(0);
    private final List<Wappen> getragen = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private final List<Runnable> geplant = new ArrayList<>();
    private SpeicherWappen ablage;
    private Goldkasse gold;
    private Wappenbuch buch;
    private SchmiedBefehle schmied;
    private Ortsmenues orte;

    /** Eine Kasse, die beim Abbuchen ungewiss wirft, wenn {@code wirft} es sagt. */
    static Kasse kasse(SpeicherKasse innen, java.util.function.BooleanSupplier wirft,
                               List<String> versuche) {
        return new Kasse() {
            @Override
            public long guthaben(UUID s) {
                return innen.guthaben(s);
            }

            @Override
            public boolean eroeffne(UUID s) {
                return innen.eroeffne(s);
            }

            @Override
            public boolean abbuchen(UUID s, long betrag, Buchungsgrund grund) {
                versuche.add(betrag + " " + grund);
                if (wirft.getAsBoolean()) {
                    throw new Zug.Ungewiss(new RuntimeException("Netz"));
                }
                return innen.abbuchen(s, betrag, grund);
            }

            @Override
            public void gutschreiben(UUID s, long betrag, Buchungsgrund grund) {
                innen.gutschreiben(s, betrag, grund);
            }

            @Override
            public List<Buchung> verlauf(UUID s, int hoechstens) {
                return innen.verlauf(s, hoechstens);
            }

            @Override
            public long summeSeit(UUID s, Instant ab, Buchungsgrund grund) {
                return innen.summeSeit(s, ab, grund);
            }
        };
    }

    @BeforeEach
    void frisch() {
        ablage = new SpeicherWappen();
        gold = new Goldkasse(kasse(new SpeicherKasse(0L), () -> goldWirft, goldVersuche));
        buch = new Wappenbuch(ablage, gold, () -> WERTE, () -> JETZT);
        Logger mit = Logger.getAnonymousLogger();
        mit.setUseParentHandlers(false);
        mit.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokoll.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        // Die Mark-Kasse des Schmieds wirft immer ungewiss - nur fuer 31kc-46 gebraucht.
        Kasse mark = kasse(new SpeicherKasse(100_000L), () -> true, new ArrayList<>());
        SchmiedBefehle.Naht naht = attrappe(SchmiedBefehle.Naht.class, (selbst, m, a) ->
                switch (m.getName()) {
                    case "lies" -> hand;
                    case "ort" -> new SchmiedBefehle.Ort(ALTFURT, 93.5, -53.0, 25.5);
                    case "liesZier" -> Verzierungsbuch.Stueck.leer(0);
                    case "liesGravur" -> Gravurbuch.Stueck.leer(0);
                    default -> standard(selbst, m, a);
                });
        schmied = new SchmiedBefehle(new Schmiedebuch(mark, () -> Schmiedewerte.VORGABE),
                new Verzierungsbuch(new SpeicherVerzierungen(), mark, new Goldkasse(new SpeicherKasse(0L)),
                        new Speicherzug(), () -> Verzierungswerte.VORGABE, () -> JETZT),
                new Gravurbuch(mark, () -> Gravurwerte.VORGABE), ALTFURT, THEKE, naht,
                sprache, mit, () -> jetzt);
        Wappenmenue menue = new Wappenmenue(buch, () -> WERTE, b -> b + " GM", sprache::wort,
                new Wappenbanner<>(k -> k), protokoll::add,
                new Wappensperre(() -> jetzt, protokoll::add));
        schmied.gibWappenschild(new Wappenschild(buch, () -> WERTE, b -> b + " GM", menue,
                protokoll::add), new Wappenschild.Naht() {
                    @Override
                    public Wappenschild.Schild lies(Player wer) {
                        return SCHILD;
                    }

                    @Override
                    public void trage(Player wer, Wappen wappen) {
                        getragen.add(wappen);
                    }
                });
        orte = new Ortsmenues(null, schmied, id -> KONRAD, Figurenliste.Klaenge::vorgabe,
                sprache, (ticks, was) -> {
                    geplant.add(was);
                    return () -> { };
                }, null);
    }

    private static Player spieler(UUID kennung, String name, List<Component> post) {
        return attrappe(Player.class, (selbst, m, a) -> switch (m.getName()) {
            case "hasPermission", "isOnline" -> true;
            case "getUniqueId" -> kennung;
            case "getName" -> name;
            case "sendMessage" -> {
                if (a != null && a.length == 1 && a[0] instanceof Component c) {
                    post.add(c);
                }
                yield null;
            }
            default -> standard(selbst, m, a);
        });
    }

    private static String text(List<Component> zeilen) {
        return Sprachprobe.nurText(Component.join(JoinConfiguration.newlines(), zeilen));
    }

    private void traegt(UUID wer) {
        ablage.lege(wer, Wappenablage.ART_SPIELER,
                Wappen.nurGrund("red").mitZeichen(Bannerform.KREUZ, "yellow"),
                ablage.lies(wer), JETZT);
        gold.gutschreiben(wer, 20L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
    }

    private long gebucht(UUID wer) {
        return gold.verlauf(wer, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count();
    }

    /** Ein Klick im Menue: die Seite, wie die Wache sie plant, im naechsten Tick. */
    private void klick(Player wer, String seite) {
        orte.zeige(wer, new Menuehalter(new Menuetafel(SchmiedSatz.MENUE_TITEL, 3, List.of(),
                Einsatz.keine()), wer.getUniqueId(), KONRAD.menue(), KONRAD.id()), seite);
        List<Runnable> jetztGeplant = new ArrayList<>(geplant);
        geplant.clear();
        jetztGeplant.forEach(Runnable::run);
    }

    /** Die Ja-Seite des Schildwappens - wie Ortsmenues.tafel sie nach der Sperre holt. */
    private Menuetafel jaSeite(Player wer) {
        return schmied.wappenSeite(wer, KONRAD, schmied.lage(wer, KONRAD, false),
                Wappenschild.JA);
    }

    private static String jaKnopf(Menuetafel t) {
        for (Menuetafel.Eintrag e : t.eintraege()) {
            if (e.fach() == Schmiedmenue.FACH_JA
                    && e.ziel() instanceof Menuetafel.Ziel.Seite s) {
                return s.name();
            }
        }
        throw new AssertionError("kein Ja-Knopf");
    }

    @Test
    @DisplayName("31kc-45 - ungewisses Schildwappen: 'vielleicht gebucht', Schild bleibt; danach"
            + " Knopf, Ja-Seite und Ja-Klick -> WARTE mit Sekunden, keine zweite Abbuchung;"
            + " Protokoll nennt Schildwappen und Preis; Bert frei; nach Ablauf wieder kaufbar")
    void ungewissSperrt() {
        List<Component> post = new ArrayList<>();
        Player anna = spieler(ANNA, "Anna", post);
        traegt(ANNA);
        traegt(BERT);
        goldWirft = true;
        assertNull(schmied.sperre(anna));
        Menuetafel ja = jaSeite(anna);
        assertNotNull(ja, "erst die Ja-Seite");
        String kauf = jaKnopf(ja);
        assertEquals(Wappenschild.AUFTRAGEN + "7", kauf);
        klick(anna, kauf);
        assertEquals(List.of("7 WAPPEN"), goldVersuche);
        assertTrue(text(post).contains("vielleicht gebucht"), text(post));
        assertEquals(List.of(), getragen, "der Schild bleibt unveraendert");
        assertEquals(1, protokoll.size(), protokoll.toString());
        assertTrue(protokoll.get(0).contains("Schildwappen zu 7 Goldmark fuer Anna"),
                protokoll.get(0));
        assertTrue(protokoll.get(0).contains("Ungewiss"), "Fehlertyp in der Zeile");
        goldWirft = false;

        // Sofort danach: der Knopf (Klick auf die Figur fragt die Sperre), die Ja-Seite und
        // der Ja-Klick - WARTE mit Sekunden, keine Abbuchung, kein neues Angebot.
        jetzt += SchmiedBefehle.UNGEWISS_SPERRE_MS - 1L;
        String knopf = text(schmied.sperre(anna));
        assertTrue(knopf.contains("in 1 Sek."), knopf);
        post.clear();
        klick(anna, Wappenschild.JA);
        assertTrue(text(post).contains("prueft noch") && text(post).contains("in 1 Sek."),
                text(post));
        post.clear();
        klick(anna, kauf);
        assertTrue(text(post).contains("prueft noch"), text(post));
        assertEquals(1, goldVersuche.size(), "die Kasse wird nicht gefragt");
        assertTrue(buch.schildAngebot(ANNA).isEmpty(), "kein neues Angebot");
        assertEquals(List.of(), getragen);

        // Bert ist unberuehrt.
        Player bert = spieler(BERT, "Bert", new ArrayList<>());
        assertNull(schmied.sperre(bert));
        assertNotNull(jaSeite(bert), "Bert bekommt seine Ja-Seite");

        // Nach Ablauf wieder kaufbar - EINMAL gebucht.
        jetzt += 1L;
        assertNull(schmied.sperre(anna));
        Menuetafel wieder = jaSeite(anna);
        assertNotNull(wieder, "nach Ablauf wieder kaufbar");
        klick(anna, jaKnopf(wieder));
        assertEquals(1L, gebucht(ANNA));
        assertEquals(1, getragen.size());
    }

    @Test
    @DisplayName("31kc-46 - der Ja-Klick des Schildwappens laeuft durch die Sperre: offenes"
            + " Angebot, dann ungewisse Reparatur -> WARTE, nichts gebucht; nach Ablauf bucht"
            + " derselbe Klick einmal")
    void klickWartet() {
        List<Component> post = new ArrayList<>();
        Player anna = spieler(ANNA, "Anna", post);
        traegt(ANNA);
        Menuetafel ja = jaSeite(anna);
        assertNotNull(ja);
        String kauf = jaKnopf(ja);
        // Eine ANDERE Schmied-Tat wird ungewiss, waehrend die Ja-Seite offen ist.
        hand = new Schmiedebuch.Stueck("diamond_pickaxe", 1_561, 1_561, false, false, false,
                0, 0);
        schmied.biete(anna, Schmiedebuch.Tat.REPARATUR);
        schmied.bezahle(anna, Schmiedebuch.Tat.REPARATUR);
        hand = Schmiedebuch.Stueck.leer(0);
        assertTrue(text(schmied.sperre(anna)).contains("Sek."), "die Sperre steht");
        post.clear();
        klick(anna, kauf);
        assertTrue(text(post).contains("prueft noch"), text(post));
        assertEquals(List.of(), goldVersuche, "die Goldmark-Kasse wird nicht gefragt");
        assertEquals(0L, gebucht(ANNA));
        assertEquals(List.of(), getragen);
        // Gegenrichtung: das Angebot war gueltig - nach Ablauf bucht derselbe Klick.
        jetzt += SchmiedBefehle.UNGEWISS_SPERRE_MS;
        klick(anna, kauf);
        assertEquals(1L, gebucht(ANNA));
        assertEquals(1, getragen.size());
    }
}
