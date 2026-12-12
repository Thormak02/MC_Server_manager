package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Reisekostenwerte;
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
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Heim-Klang erst nach dem Sprung [10.12.2026, B24]: Der Knopf [Heim] klingt erfolg
 * GENAU dann, wenn die Reise den Sprung geschafft hat. Scheitert er, sagt die Reise ab und
 * erstattet - ohne Erfolgsklang; endet die Reise vorher, klingt nichts.
 */
class HausBahnBHeimKlangTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final LocalDate TAG = LocalDate.of(2026, 12, 14);
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBHeimKlangTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Zum Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), null, new Haus.Punkt(2, 1, 2), 90)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> klaenge = new ArrayList<>();
    private final Player anna = spieler();
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());

    private Player spieler() {
        return (Player) Proxy.newProxyInstance(HausBahnBHeimKlangTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "getLocation" -> new Location(altfurt, 1, 0, 1);
                    case "playSound" -> {
                        // Vor allem anderen mitschreiben - auch ein werfender Aufruf zaehlt.
                        klaenge.add(a != null && a.length == 1 && a[0] instanceof Sound s
                                ? s.name().asString() : "andere Form");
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

    private HausBefehle befehle() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        Hauswerte werte = new Hauswerte(true, 3, 1, 2, 8, stufen);
        SpeicherHausmiete ablage = new SpeicherHausmiete();
        ablage.lege(new Hausvertrag("anker", ANNA, 100L, 100L, TAG, 0, false, "",
                Instant.EPOCH, 0L));
        Hausbuch buch = new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(),
                () -> werte, () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE)
                .toInstant(), () -> ZONE);
        return new HausBefehle(buch, SPRACHE, Logger.getAnonymousLogger(), name -> null,
                id -> "Anna", id -> null);
    }

    private Hausseiten seiten(HausBefehle befehle) {
        Hausseiten s = new Hausseiten(befehle, SPRACHE, name -> null);
        s.gibKlaenge(() -> KLAENGE);
        return s;
    }

    /** Eine Reise ohne Kasse; der Zutritt sagt ab oder laesst durch. */
    private static Reise reise(boolean absage) {
        Reise r = new Reise(Logger.getLogger("HausBahnBHeimKlangTest"), new Rueckweg(),
                new Aufwaermzeit(null, SPRACHE), SPRACHE, (wer, welt) -> absage
                ? Optional.of(new Zutrittsregel.Absage(Zutrittsregel.Grund.NUR_FUER_MITGLIEDER,
                        "")) : Optional.empty(), null, () -> Reisekostenwerte.FREI, "altfurt");
        r.mitFaden(new Reise.Faden() {
            @Override
            public boolean imHauptfaden() {
                return true;
            }

            @Override
            public void reiheEin(Runnable auftrag) {
                throw new AssertionError("im Hauptfaden wird nichts eingereiht");
            }
        });
        return r;
    }

    @Test
    @DisplayName("31tj - Reise: nachDemSprung und werteAus rufen den Rueckruf GENAU einmal -"
            + " gelungen true, abgelehnt/Wurf false; die alte Fassung sagt dasselbe wie heute")
    void reiseRuftEinmal() {
        Reise r = reise(false);
        List<Boolean> ausgang = new ArrayList<>();
        r.nachDemSprung(true, anna, "Zum Anker", "minecraft:altfurt", List.of(), ausgang::add);
        assertEquals(List.of(true), ausgang);
        assertEquals(List.of(), gesendet, "ohne Zahler keine Quittung");
        ausgang.clear();
        r.nachDemSprung(false, anna, "Zum Anker", "minecraft:altfurt", List.of(), ausgang::add);
        assertEquals(List.of(false), ausgang);
        assertEquals(1, gesendet.size(), String.valueOf(gesendet));
        assertTrue(gesendet.get(0).contains("nicht geklappt"), gesendet.get(0));
        // Die alte Fassung: dieselbe Absage, kein Rueckruf.
        gesendet.clear();
        r.nachDemSprung(false, anna, "Zum Anker", "minecraft:altfurt", List.of());
        assertEquals(1, gesendet.size(), String.valueOf(gesendet));
        assertTrue(gesendet.get(0).contains("nicht geklappt"), gesendet.get(0));
        // werteAus: gelungen, abgelehnt, Wurf - je ein Aufruf mit dem Ausgang.
        ausgang.clear();
        r.werteAus(CompletableFuture.completedFuture(Boolean.TRUE), anna, "Zum Anker",
                "minecraft:altfurt", List.of(), ausgang::add);
        r.werteAus(CompletableFuture.completedFuture(Boolean.FALSE), anna, "Zum Anker",
                "minecraft:altfurt", List.of(), ausgang::add);
        r.werteAus(CompletableFuture.failedFuture(new IllegalStateException("Chunk")), anna,
                "Zum Anker", "minecraft:altfurt", List.of(), ausgang::add);
        assertEquals(List.of(true, false, false), ausgang);
        assertEquals(List.of(), klaenge, "die Reise selbst klingt nie");
    }

    @Test
    @DisplayName("31tk - Knopf [Heim]: angestossen still; nach dem Sprung GENAU ein erfolg;"
            + " Sprung abgelehnt: kein Klang, die Absage der Reise; frueher Abbruch: kein Klang")
    void heimKlang() {
        HausBefehle befehle = befehle();
        Hausseiten s = seiten(befehle);
        // Der Sprung gelingt: die Reise ruft den Rueckruf der Hausseiten - EIN erfolg.
        Reise r = reise(false);
        r.nachDemSprung(true, anna, "Zum Anker", "minecraft:altfurt", List.of(),
                s.nachHeim(anna));
        assertEquals(List.of("probe:erfolg"), klaenge, String.valueOf(gesendet));
        klaenge.clear();
        // Abgelehnt: die Reise sagt ab, kein Erfolgsklang (und keine zweite Absage).
        r.nachDemSprung(false, anna, "Zum Anker", "minecraft:altfurt", List.of(),
                s.nachHeim(anna));
        assertEquals(List.of(), klaenge);
        assertEquals(1, gesendet.size(), String.valueOf(gesendet));
        assertTrue(gesendet.get(0).contains("nicht geklappt"), gesendet.get(0));
        gesendet.clear();
        // Frueher Abbruch in fuehre (Zutritt): Knopf gedrueckt, die Reise sagt ab - kein
        // Klang, weder jetzt (unterwegs) noch spaeter (kein Rueckruf).
        befehle.gibHeimreise(() -> reise(true), name -> "altfurt".equals(name) ? altfurt
                : null);
        assertNull(s.seite(anna, meinhard, Hausseiten.HEIM + "anker"));
        assertEquals(List.of(), klaenge, String.valueOf(gesendet));
        assertEquals(1, gesendet.size(), String.valueOf(gesendet));
        assertEquals(Sprachprobe.bild(Reise.zutrittZeilen(SPRACHE, new Zutrittsregel.Absage(
                Zutrittsregel.Grund.NUR_FUER_MITGLIEDER, ""), "Zum Anker").get(0)),
                gesendet.get(0));
        // Der Bescheid selbst: unterwegs, nicht gelungen, keine Zeile.
        HausBefehle.Antwort a = befehle.heimTat(anna, "anker", gelungen -> { });
        assertTrue(a.unterwegs() && !a.gelungen() && a.zeilen().isEmpty(), String.valueOf(a));
        // Absage VOR der Reise (Konsole/kein Haus) bleibt eine Absage mit Klang wie heute.
        klaenge.clear();
        gesendet.clear();
        befehle.gibHeimreise(() -> null, name -> null);
        assertNull(s.seite(anna, meinhard, Hausseiten.HEIM + "anker"));
        assertEquals(List.of("probe:absage"), klaenge, String.valueOf(gesendet));
    }

    @Test
    @DisplayName("31tl - Quelltext: die Kette Knopf -> heimTat -> fuehre -> springe -> werteAus"
            + " -> nachDemSprung ist verdrahtet; der Rueckruf steht in Reise GENAU einmal")
    void tafel() {
        String reise = quelle("Reise.java");
        assertEquals(1, Quellen.zaehle(reise, "nachher.accept("));
        assertEquals(1, Quellen.zaehle(reise, "nachher.accept(Boolean.TRUE.equals(geklappt));"));
        // Seit E40 (Drachenflug) reicht die Reise ihren Sprung mit durch [Merge 40].
        assertEquals(1, Quellen.zaehle(reise, "() -> springe(spieler, ziel, name, anteile,"
                + " sprung, nachher));"));
        assertEquals(1, Quellen.zaehle(reise, "spieler, name, weltschluessel, anteile,"
                + " nachher);"), "springe -> werteAus");
        assertEquals(1, Quellen.zaehle(reise, "weltschluessel, anteile, nachher);"
                + "\n            if (faden.imHauptfaden())"), "werteAus -> nachDemSprung");
        // Die alten Fassungen geben NACHHER_NICHTS weiter, sonst nichts.
        assertEquals(1, Quellen.zaehle(reise, "fuehre(spieler, ziel, name, bleibeIn, zahler,"
                + " NACHHER_NICHTS);"));
        assertEquals(1, Quellen.zaehle(reise, "werteAus(sprung, spieler, name, weltschluessel,"
                + " anteile, NACHHER_NICHTS);"));
        // Der Rueckruf kommt NACH der alten Auswertung (Quittung, Absage, Erstattung).
        int alt = reise.indexOf("        nachDemSprung(geklappt, spieler, name, weltschluessel,"
                + " anteile);\n        nachher.accept(");
        assertTrue(alt > 0, "Rueckruf vor der Auswertung");
        String haus = quelle("HausBefehle.java");
        assertEquals(0, Quellen.zaehle(haus, "return new Antwort(List.of(), true);"),
                "kein sofortiges gelungen mehr");
        assertEquals(1, Quellen.zaehle(haus, "Reisekostenwerte.Weg.HEIM)), nachher);"));
        assertEquals(1, Quellen.zaehle(haus, "return UNTERWEGS;"));
        assertEquals(1, Quellen.zaehle(haus, "return heimTat(wer, haus, Reise.NACHHER_NICHTS);"),
                "der Befehlsweg klingt nie");
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten, "befehle.heimTat(wer, h.schluessel(),"
                + " nachHeim(wer))"));
        assertEquals(1, Quellen.zaehle(seiten, "if (satz != null && !antwort.unterwegs()) {"));
        // fertig reicht die Antwort GANZ weiter - ein Umpacken verloere unterwegs.
        assertEquals(0, Quellen.zaehle(seiten, "fertig(wer, antwort.zeilen(),"));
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
