package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.lang.reflect.InvocationHandler;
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
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@code /haus} [08.12.2026, B2]: Bestaetigen, Gaeste, Kuendigen, Meldungen, Verdrahtung. */
class HausBahnBTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID CARL = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private Hauswerte werte = werte(1_000L, 8);
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            haus("anker", "patrizier", 0), haus("kate", "patrizier", 100)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant(), () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private final Player anna = spieler(UUID.fromString("00000000-0000-0000-0000-00000000000a"));
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE, Logger.getAnonymousLogger(),
            name -> switch (name) {
                case "Bert" -> BERT;
                case "Carl" -> CARL;
                default -> null;
            }, id -> BERT.equals(id) ? "Bert" : null, id -> anna);

    private static Hauswerte werte(long miete, int gaeste) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", miete);
        return new Hauswerte(true, 3, 1, 1, gaeste, stufen);
    }

    private static Haus haus(String schluessel, String stufe, int x) {
        return new Haus(schluessel, stufe, schluessel, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), null, null, 0);
    }

    private Player spieler(UUID kennung) {
        return attrappe(Player.class, (selbst, m, a) -> switch (m.getName()) {
            case "hasPermission", "isOnline" -> true;
            case "getUniqueId" -> kennung;
            case "getName" -> "Anna";
            case "sendMessage" -> {
                if (a != null && a.length == 1 && a[0] instanceof Component c) {
                    gesendet.add(Sprachprobe.bild(c));
                }
                yield null;
            }
            default -> standard(selbst, m, a);
        });
    }

    private static <T> T attrappe(Class<T> art, InvocationHandler wer) {
        return art.cast(Proxy.newProxyInstance(HausBahnBTest.class.getClassLoader(),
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

    private static String bild(List<Component> zeilen) {
        return Sprachprobe.bild(zeilen);
    }

    private void geld(long betrag) {
        kasse.gutschreiben(anna.getUniqueId(), betrag, Buchungsgrund.TAGESBONUS);
    }

    @Test
    @DisplayName("31lg - Bestaetigen bucht nur den GENANNTEN Preis; geaendert = neues Angebot, nichts gebucht")
    void bestaetigenMitGemerktemPreis() {
        geld(10_000L);
        // Ohne Frage: nur ein Angebot, nichts gebucht.
        assertTrue(bild(befehle.mieten(anna, "anker", true)).contains("Bestaetigen:"));
        assertNull(buch.vertrag("anker"));
        assertTrue(bild(befehle.mieten(anna, "anker", false)).contains("2.000 Mark"));
        werte = werte(1_500L, 8);
        String neu = bild(befehle.mieten(anna, "anker", true));
        assertTrue(neu.contains("3.000 Mark") && neu.contains("Nichts gebucht"), neu);
        assertNull(buch.vertrag("anker"), "geaenderter Preis bucht nie");
        assertEquals(10_000L, kasse.guthaben(anna.getUniqueId()));
        // Das neue Angebot ist gemerkt: das naechste Bestaetigen bucht es - genau einmal.
        assertTrue(bild(befehle.mieten(anna, "anker", true)).contains("gemietet"));
        assertEquals(7_000L, kasse.guthaben(anna.getUniqueId()));
        assertTrue(bild(befehle.mieten(anna, "anker", true)).contains("schon vermietet"));
        assertEquals(7_000L, kasse.guthaben(anna.getUniqueId()));
    }

    @Test
    @DisplayName("31ll - Eine Absage verbraucht das Angebot nicht; Erfolg verbraucht es genau einmal")
    void absageLaesstAngebotStehen() {
        geld(1_000L);
        befehle.mieten(anna, "anker", false);
        assertTrue(bild(befehle.mieten(anna, "anker", true)).contains("reicht nicht"));
        assertNull(buch.vertrag("anker"));
        assertEquals(1_000L, kasse.guthaben(anna.getUniqueId()));
        geld(1_000L);
        // Ohne neue Frage: das gemerkte Angebot gilt noch.
        assertTrue(bild(befehle.mieten(anna, "anker", true)).contains("gemietet"));
        assertEquals(0L, kasse.guthaben(anna.getUniqueId()));
        assertTrue(bild(befehle.mieten(anna, "anker", true)).contains("schon vermietet"));
        assertEquals(0L, kasse.guthaben(anna.getUniqueId()));
    }

    @Test
    @DisplayName("31lh - /haus gast: unbekannt, dazu, doppelt, Deckel, entfernen, kein Haus")
    void gaeste() {
        assertTrue(bild(befehle.gast(anna, "Bert", true)).contains("nur ein, wer ein Haus"));
        geld(10_000L);
        befehle.mieten(anna, "anker", false);
        befehle.mieten(anna, "anker", true);
        assertTrue(bild(befehle.gast(anna, "Niemand", true)).contains("kennt der Server nicht"));
        assertTrue(bild(befehle.gast(anna, "Bert", true)).contains("Bert ist jetzt Gast"));
        assertTrue(bild(befehle.gast(anna, "Bert", true)).contains("schon dein Gast"));
        werte = werte(1_000L, 1);
        assertTrue(bild(befehle.gast(anna, "Carl", true)).contains("hoechstens 1 je Haus"));
        assertTrue(bild(befehle.liste(anna)).contains("Gaeste: Bert"));
        assertTrue(bild(befehle.gast(anna, "Carl", false)).contains("nicht dein Gast"));
        assertTrue(bild(befehle.gast(anna, "Bert", false)).contains("kein Gast mehr"));
        assertEquals(List.of(), buch.gaeste("anker"));
    }

    @Test
    @DisplayName("31li - /haus kuendigen: Frage, Bestaetigen, zweites Bestaetigen fragt nur neu")
    void kuendigen() {
        geld(10_000L);
        befehle.mieten(anna, "anker", false);
        befehle.mieten(anna, "anker", true);
        assertTrue(bild(befehle.kuendigen(anna, "anker", true)).contains("kuendigen?"),
                "ohne Frage kuendigt kein Bestaetigen");
        assertFalse(buch.vertrag("anker").gekuendigt());
        befehle.kuendigen(anna, "anker", false);
        assertTrue(bild(befehle.kuendigen(anna, "anker", true)).contains("gekuendigt - dein"));
        assertTrue(buch.vertrag("anker").gekuendigt());
        assertTrue(bild(befehle.kuendigen(anna, "anker", true)).contains("schon gekuendigt"));
        assertTrue(bild(befehle.kuendigen(anna, "kate", false)).contains("kein Haus kate"));
    }

    @Test
    @DisplayName("31lj - Wochenlauf und Team-Raeumung melden sich beim Anwesenden")
    void meldungen() {
        geld(2_000L);
        befehle.mieten(anna, "anker", false);
        befehle.mieten(anna, "anker", true);
        for (Hausbuch.Posten p : buch.laufe(LocalDate.of(2026, 12, 14))) {
            befehle.melde(p);
        }
        assertEquals(1, gesendet.size(), String.valueOf(gesendet));
        assertTrue(gesendet.get(0).contains("Miete fuer Haus anker fehlt"), gesendet.get(0));
        gesendet.clear();
        assertTrue(bild(befehle.raeumen("anker", "Probe")).contains("Haus anker geraeumt"));
        assertTrue(gesendet.get(0).contains("Das Team hat Haus anker geraeumt: Probe"),
                String.valueOf(gesendet));
        assertTrue(bild(befehle.raeumen("anker", "Probe")).contains("nicht vermietet"));
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    @Test
    @DisplayName("31lk - /haus ist verdrahtet: gebaut, angemeldet, der Takt meldet die Posten")
    void verdrahtung() {
        String plugin = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(plugin, "hausBefehle = new HausBefehle(hausbuch,"),
                "einmal gebaut");
        assertEquals(1, Quellen.zaehle(plugin, "verzeichnis.register(hausBefehle.haus(),"),
                "angemeldet - sonst gibt es /haus nicht");
        int takt = plugin.indexOf("private void hausTakt(");
        int ende = plugin.indexOf("private void richteBahnCEin(", takt);
        assertTrue(takt > 0 && ende > takt);
        assertTrue(plugin.substring(takt, ende).contains("befehle.melde(p);"),
                "ohne diese Zeile erfaehrt kein Mieter Sperre, Raeumung oder Vertragsende");
    }

    @Test
    @DisplayName("31lm - Sperre wegen Steuerschuld: der Mieter liest dazu den Steuersatz, bei fehlendem Geld nicht [Merge 3]")
    void steuerschuldMeldung() {
        de.freimarken.kern.Hausvertrag v = new de.freimarken.kern.Hausvertrag("anker", BERT,
                1_000L, 1_000L, LocalDate.of(2026, 12, 13), 1, false, null,
                LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE).toInstant(), 0L);
        List<String> geld = bilder(HausBefehle.meldung(SPRACHE, new Hausbuch.Posten(
                Hausbuch.Ausgang.GESPERRT, v, 1_000L, ""), "anker"));
        List<String> steuer = bilder(HausBefehle.meldung(SPRACHE, new Hausbuch.Posten(
                Hausbuch.Ausgang.GESPERRT, v, 1_000L, Hausbuch.GRUND_STEUERSCHULD), "anker"));
        List<String> satz = bilder(Steuerwache.mieteZeilen(SPRACHE));
        assertFalse(satz.isEmpty());
        List<String> erwartet = new ArrayList<>(geld);
        erwartet.addAll(satz);
        assertEquals(erwartet, steuer);
        assertTrue(geld.stream().noneMatch(satz::contains), geld.toString());
    }

    private static List<String> bilder(List<Component> zeilen) {
        List<String> b = new ArrayList<>();
        zeilen.forEach(z -> b.add(Sprachprobe.bild(z)));
        return b;
    }
}
