package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import de.freimarken.kern.Zug;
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
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * EIN Klang je Tat [10.12.2026, B23, Pruefer 21]: Folgt einer Tat eine Seite (Gast ausladen,
 * Antwort des Gast-Fensters), hoert der Spieler ueber Hausseiten UND Ortsmenues zusammen
 * genau den Klang der Tat - kein blaettern dazu. Normales Blaettern und Abbrechen klingen
 * weiter genau einmal. Ortsmenues.zeigeOrt braucht einen Server (Menuehand); die Probe spielt
 * seinen Klang ueber dieselbe Methode {@link Ortsmenues#seitenklang} nach, die Tafel 31tg
 * haelt, dass zeigeOrt genau sie fragt.
 */
class HausBahnBEinKlangTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBEinKlangTest.class.getClassLoader(), new Class<?>[] {World.class},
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
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            haus("anker", "Zum Anker", 0), haus("kate", "Die Kate", 100)),
            List.of("patrizier"), List.of()).verzeichnis();
    /** Ungewiss: die Tat laeuft, das Festschreiben meldet sich nicht zurueck. */
    private boolean ungewiss;
    private final Speicherzug speicherzug = new Speicherzug();
    private final Zug zug = new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            T t = speicherzug.fuehreAus(tat);
            if (ungewiss) {
                throw new Zug.Ungewiss(new IllegalStateException("Probe"));
            }
            return t;
        }
    };
    private final Hausbuch buch = new Hausbuch(ablage, kasse, zug, () -> werte,
            () -> verzeichnis, () -> jetzt, () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> klaenge = new ArrayList<>();
    private final Player anna = spieler(ANNA, "Anna", 1);
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> switch (name) {
                case "Anna" -> ANNA;
                case "Bert" -> BERT;
                default -> null;
            }, id -> BERT.equals(id) ? "Bert" : ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());

    private static Haus haus(String schluessel, String name, int x) {
        return new Haus(schluessel, "patrizier", name, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), new Haus.Punkt(x + 1, 0, 1), null, 0);
    }

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen, 12);
    }

    private Player spieler(UUID kennung, String name, int x) {
        return (Player) Proxy.newProxyInstance(HausBahnBEinKlangTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> kennung;
                    case "getName" -> name;
                    case "getLocation" -> new Location(altfurt, x, 0, x);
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

    /** Die geoeffneten Seiten des Oeffners (wie hausmenues::oeffneSeite). */
    private final List<String> geoeffnet = new ArrayList<>();
    private final Spaeter spaeter = (ticks, was) -> () -> { };
    private final Hausseiten s = seiten();

    private Hausseiten seiten() {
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

    /**
     * Wie Ortsmenues.zeigeOrt: die Seite holen, und nur wenn sie offen ist, ihr Seitenklang
     * aus derselben Methode.
     */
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

    /** Der Seitenname des Kopfes, den die Gaeste-Seite WIRKLICH zeichnet. */
    private static String kopfVon(Menuetafel t, String name) {
        assertNotNull(t, "eine Tafel erwartet");
        List<String> treffer = new ArrayList<>();
        for (Menuetafel.Eintrag e : t.eintraege()) {
            if (e.ziel() instanceof Menuetafel.Ziel.Seite seite
                    && seite.name().endsWith(":" + name)) {
                treffer.add(seite.name());
            }
        }
        assertEquals(1, treffer.size(), String.valueOf(treffer));
        return treffer.get(0);
    }

    @Test
    @DisplayName("31td - Gast ausladen ueber den Kopf: gelungen GENAU ein erfolg, schon"
            + " entfernt GENAU ein absage - kein blaettern, die Seite bleibt")
    void gastWeg() {
        annaMitGast();
        String kopf = kopfVon(zeige(anna, Hausseiten.GAESTE + "anker"), "Bert");
        assertEquals(List.of("probe:blaettern"), klaenge, "die Gaeste-Seite selbst");
        klaenge.clear();
        assertNotNull(zeige(anna, kopf), "die Gaeste-Seite bleibt");
        assertEquals(List.of("probe:erfolg"), klaenge, String.valueOf(gesendet));
        assertEquals(List.of(), buch.gaeste("anker"));
        klaenge.clear();
        assertNotNull(zeige(anna, kopf), "derselbe Kopf noch einmal");
        assertEquals(List.of("probe:absage"), klaenge, String.valueOf(gesendet));
        assertEquals(List.of(), geoeffnet, "der Kopf oeffnet nichts nach");
    }

    @Test
    @DisplayName("31te - Fenster-Antworten: Gast gelungen/abgelehnt/veraltet und Namensschild"
            + " gelungen/veraltet - je GENAU der Klang der Tat, kein blaettern")
    void fenster() {
        Haus anker = annaMitGast();
        Instant beginn = buch.vertrag("anker").gemietetAm();
        assertEquals(Hausbuch.Bescheid.GUT, buch.entferneGast(ANNA, "anker", BERT).bescheid());
        s.nachGastFenster(anna, meinhard, anker, "Bert", beginn);
        assertEquals(List.of("probe:erfolg"), klaenge, String.valueOf(gesendet));
        assertEquals(List.of(BERT), buch.gaeste("anker"));
        assertEquals(1, geoeffnet.size(), "danach die Gaeste-Seite");
        assertTrue(geoeffnet.get(0).endsWith(Hausseiten.GAESTE + "anker"), geoeffnet.get(0));
        klaenge.clear();
        s.nachGastFenster(anna, meinhard, anker, "Bert", beginn);
        assertEquals(List.of("probe:absage"), klaenge, "schon Gast");
        klaenge.clear();
        s.nachGastFenster(anna, meinhard, anker, "Anna", Instant.EPOCH);
        assertEquals(List.of("probe:absage"), klaenge, "veraltet");
        assertEquals(3, geoeffnet.size(), "nach jeder Antwort die Gaeste-Seite");
        assertEquals(List.of(BERT), buch.gaeste("anker"));
        klaenge.clear();
        s.nachSchildFenster(anna, meinhard, anker, "Neu", beginn);
        assertEquals(List.of("probe:erfolg"), klaenge, String.valueOf(gesendet));
        assertEquals("Neu", buch.vertrag("anker").schildtext());
        klaenge.clear();
        s.nachSchildFenster(anna, meinhard, anker, "Alt", Instant.EPOCH);
        assertEquals(List.of("probe:absage"), klaenge, String.valueOf(gesendet));
        assertEquals("Neu", buch.vertrag("anker").schildtext());
        assertEquals(3, geoeffnet.size(), "das Namensschild oeffnet keine Seite");
    }

    @Test
    @DisplayName("31tf - Ohne Tat bleibt alles: Blaettern und Abbrechen je GENAU ein blaettern,"
            + " Ja-Seite ein bestaetigen")
    void ohneTat() {
        annaMitGast();
        for (String seite : List.of(Figurmenue.START, Hausseiten.HAUS + "anker",
                Hausseiten.GAESTE + "anker")) {
            klaenge.clear();
            assertNotNull(zeige(anna, seite), seite);
            assertEquals(List.of("probe:blaettern"), klaenge, seite);
        }
        klaenge.clear();
        assertNotNull(zeige(anna, Hausseiten.JA_KUENDIGEN + "anker"));
        assertEquals(List.of("probe:bestaetigen"), klaenge);
        // Abbrechen in den Fenstern: die Seiten ohne Marke (Quelltext, der Rueckruf braucht
        // den Server), und genau diese Seiten blaettern.
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten,
                "p -> oeffner.oeffne(p, figur, GAESTE + h.schluessel()), false);"));
        assertEquals(1, Quellen.zaehle(seiten,
                "p -> oeffner.oeffne(p, figur, HAUS + h.schluessel()));"));
        assertEquals("probe:blaettern", Ortsmenues.seitenklang(KLAENGE, Hausseiten.GAESTE
                + "anker"));
        assertEquals("probe:blaettern", Ortsmenues.seitenklang(KLAENGE, Hausseiten.HAUS
                + "anker"));
    }

    @Test
    @DisplayName("31tg - Quelltext: die Weiche steht EINMAL in Ortsmenues und zeigeOrt fragt"
            + " sie; Hausseiten setzt die Marke an genau zwei Namen, klingt an einer Stelle")
    void tafel() {
        String ort = quelle("Ortsmenues.java");
        assertEquals(1, Quellen.zaehle(ort, "seite.startsWith(NACH_TAT)"));
        assertEquals(1, Quellen.zaehle(ort, "klinge(wer, seitenklang(klaenge.get(), seite));"));
        int a = ort.indexOf("private void zeigeOrt(");
        String zeigeOrt = ort.substring(a, ort.indexOf("static String seitenklang(", a));
        assertTrue(zeigeOrt.contains("seitenklang("), zeigeOrt);
        assertFalse(zeigeOrt.contains("blaettern()"), zeigeOrt);
        String seiten = quelle("Hausseiten.java");
        assertEquals(3, Quellen.zaehle(seiten, "Ortsmenues.NACH_TAT"));
        assertEquals(1, Quellen.zaehle(seiten, "oeffner.oeffne(wer, figur, GAESTE_NACH_TAT"
                + " + h.schluessel());"));
        assertEquals(1, Quellen.zaehle(seiten, "Ortsmenues.klinge("));
        assertEquals(1, Quellen.zaehle(seiten, "name -> nachGastFenster(wer, figur, h, name,"
                + " gefragt),"));
        assertEquals(1, Quellen.zaehle(seiten, "text -> nachSchildFenster(wer, figur, h,"
                + " text, gefragt),"));
    }

    // --- Block 2: das Gast-Fenster sagt nie den /haus-Satz [B23] ---------------------------

    @Test
    @DisplayName("31th - Wettlauf nach der Vorpruefung (fuegeGastHinzu false, ladeEin VERALTET):"
            + " das Fenster sagt GAST_VERALTET ohne /haus, der Befehlsweg weiter mit /haus")
    void wettlaufNachVorpruefung() {
        SpeicherHausmiete echt = new SpeicherHausmiete();
        Hausablage nein = (Hausablage) Proxy.newProxyInstance(
                HausBahnBEinKlangTest.class.getClassLoader(),
                new Class<?>[] {Hausablage.class}, (selbst, m, a) -> {
                    if (m.getName().equals("fuegeGastHinzu")) {
                        return false;
                    }
                    try {
                        return m.invoke(echt, a);
                    } catch (InvocationTargetException fehler) {
                        throw fehler.getCause();
                    }
                });
        SpeicherKasse k = new SpeicherKasse(0L);
        Hausbuch b = new Hausbuch(nein, k, new Speicherzug(), () -> werte, () -> verzeichnis,
                () -> jetzt, () -> ZONE);
        k.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 2_000L).bescheid());
        Instant beginn = echt.vonHaus("anker").orElseThrow().gemietetAm();
        assertEquals(Hausbuch.Bescheid.VERALTET, b.ladeEin(ANNA, "anker", BERT).bescheid(),
                "der Wettlauf selbst");
        HausBefehle bef = new HausBefehle(b, SPRACHE, Logger.getAnonymousLogger(),
                name -> "Bert".equals(name) ? BERT : null, id -> null, id -> null);
        Hausseiten s2 = new Hausseiten(bef, SPRACHE, name -> null);
        HausBefehle.Antwort a = s2.gastAusFenster(anna, verzeichnis.mitSchluessel("anker"),
                "Bert", beginn);
        String fenster = Sprachprobe.bild(SPRACHE.bau(HausSatz.GAST_VERALTET, 1L,
                Einsatz.von("haus", "Zum Anker")).get(0));
        assertEquals(List.of(fenster), a.zeilen().stream().map(Sprachprobe::bild).toList());
        assertFalse(fenster.contains("/haus"), fenster);
        assertFalse(a.gelungen());
        assertEquals(List.of(), echt.gaeste("anker"));
        String befehl = Sprachprobe.bild(bef.gastTat(anna, "anker", "Bert", true).zeilen()
                .get(0));
        assertTrue(befehl.contains("/haus"), befehl);
    }

    @Test
    @DisplayName("31ti - UNGEWISS: das Fenster sagt den eigenen Ungewiss-Satz ohne /haus,"
            + " gastZeilen (Befehlsweg) unveraendert; Quelltext: Weiche genau einmal")
    void ungewissImFenster() {
        Hausbuch.Ergebnis ungewiss = new Hausbuch.Ergebnis(Hausbuch.Bescheid.UNGEWISS, 0L, 0L,
                0L, null);
        String satz = Sprachprobe.bild(SPRACHE.bau(HausSatz.GAST_UNGEWISS, 1L,
                Einsatz.keine()).get(0));
        assertTrue(satz.contains("vielleicht") && !satz.contains("/haus"), satz);
        assertEquals(List.of(satz), HausBefehle.gastFensterZeilen(SPRACHE, ungewiss,
                "Zum Anker", "Bert", true).stream().map(Sprachprobe::bild).toList());
        String befehl = Sprachprobe.bild(HausBefehle.gastZeilen(SPRACHE, ungewiss,
                "Zum Anker", "Bert", true).get(0));
        assertTrue(befehl.contains("/haus"), "Befehlsweg unveraendert: " + befehl);
        Hausbuch.Ergebnis gut = new Hausbuch.Ergebnis(Hausbuch.Bescheid.GUT, 0L, 0L, 0L, null);
        assertEquals(bilder(HausBefehle.gastZeilen(SPRACHE, gut, "Zum Anker", "Bert", true)),
                bilder(HausBefehle.gastFensterZeilen(SPRACHE, gut, "Zum Anker", "Bert", true)));
        String haus = quelle("HausBefehle.java");
        assertEquals(1, Quellen.zaehle(haus, "case UNGEWISS -> sprache.bau(HausSatz.GAST_UNGEWISS,"
                + " 1L, Einsatz.keine());"));
        assertEquals(1, Quellen.zaehle(haus, "HausSatz.GAST_VERALTET"));
        assertEquals(1, Quellen.zaehle(haus, "return gastTat(wer, haus, name, dazu, false);"));
        assertEquals(1, Quellen.zaehle(haus, "? gastFensterZeilen(sprache, e, anzeigename(haus),"
                + " name, dazu)"));
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten, "befehle.gastTat(wer, h.schluessel(), name, true,"
                + " true);"));
        assertEquals(0, Quellen.zaehle(seiten, "GAST_UNGEWISS"));
    }

    private static List<String> bilder(List<Component> zeilen) {
        return zeilen.stream().map(Sprachprobe::bild).toList();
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
