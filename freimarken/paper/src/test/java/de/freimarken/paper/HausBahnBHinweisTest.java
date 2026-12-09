package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHaushinweise;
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
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Beitrittshinweis der Hausmiete [09.12.2026, B8 Block 2]: lesen, senden, DANN vermerken
 * (Lehre antwort-als-zustand); der Anwesende liest nichts doppelt.
 */
class HausBahnBHinweisTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final LocalDate TAG0 = LocalDate.of(2026, 12, 7);
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final SpeicherHaushinweise hinweise = new SpeicherHaushinweise();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "hof", "Am Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), null, null, 0)),
            List.of("hof"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), this::werte,
            () -> verzeichnis, () -> TAG0.atTime(12, 0).atZone(ZONE).toInstant(), () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private boolean sendenScheitert;
    private Player anwesend;
    private final Player anna = spieler();
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> null, id -> null, id -> anwesend);

    private Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("hof", 1_000L);
        return new Hauswerte(true, 1, 1, 1, 8, stufen, 15);
    }

    private Player spieler() {
        return (Player) Proxy.newProxyInstance(HausBahnBHinweisTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "isOnline" -> true;
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "sendMessage" -> {
                        if (sendenScheitert) {
                            throw new IllegalStateException("Verbindung weg");
                        }
                        if (a != null && a.length == 1 && a[0] instanceof Component c) {
                            gesendet.add(Sprachprobe.bild(c));
                        }
                        yield null;
                    }
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "toString" -> "Anna";
                    default -> m.getReturnType() == boolean.class ? Boolean.FALSE : null;
                });
    }

    private void mieten() {
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
    }

    private void lauf(int tage) {
        for (Hausbuch.Posten p : buch.laufe(TAG0.plusDays(tage))) {
            befehle.melde(p);
        }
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
    @DisplayName("31nz - Beitritt: Abwesender liest je Ereignis EINEN Hinweis (Anzeigename), zweiter Beitritt nichts; Senden scheitert -> bleibt ungelesen; Anwesender liest nichts doppelt; verdrahtet")
    void beitrittshinweis() {
        buch.gibHinweise(hinweise);
        // 1. Abwesend: Sperre und Raeumung entstehen, live geht nichts hinaus.
        mieten();
        lauf(7);
        lauf(14);
        assertEquals(List.of(), gesendet, "abwesend - live nichts");
        // 2. Senden scheitert: nichts vermerkt, beide kommen beim naechsten Beitritt wieder.
        sendenScheitert = true;
        befehle.liefereHinweise(anna);
        assertEquals(2, hinweise.ungelesen(ANNA).size(), "gelesen erst NACH dem Senden");
        sendenScheitert = false;
        // 3. Beitritt: je Ereignis eine Zeile mit dem Anzeigenamen, in der Reihenfolge.
        befehle.liefereHinweise(anna);
        assertEquals(2, gesendet.size(), String.valueOf(gesendet));
        assertTrue(gesendet.get(0).contains("Haus Am Anker gesperrt"), gesendet.get(0));
        assertTrue(gesendet.get(1).contains("Haus Am Anker geraeumt"), gesendet.get(1));
        assertEquals(0, hinweise.ungelesen(ANNA).size());
        // 4. Zweiter Beitritt: nichts.
        gesendet.clear();
        befehle.liefereHinweise(anna);
        assertEquals(List.of(), gesendet);
        // 5. Anwesend: die Meldung kommt live, der Beitritt danach sagt nichts doppelt.
        anwesend = anna;
        mieten();
        lauf(21);
        assertEquals(1, gesendet.size(), String.valueOf(gesendet));
        assertTrue(gesendet.get(0).contains("Miete fuer Haus Am Anker fehlt"), "Anzeigename: "
                + gesendet.get(0));
        assertTrue(bildVon(befehle.raeumen("anker", "Probe")).contains("geraeumt"));
        assertEquals(2, gesendet.size(), String.valueOf(gesendet));
        assertTrue(gesendet.get(1).contains("Das Team hat Haus Am Anker geraeumt"), gesendet.get(1));
        befehle.liefereHinweise(anna);
        assertEquals(2, gesendet.size(), "kein Doppel: " + gesendet);
        assertEquals(0, hinweise.ungelesen(ANNA).size());
        // 6. Verdrahtet: Ablage ins Hausbuch, Wache angemeldet, Wache ruft die Lieferung.
        String plugin = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(plugin, "richteHaushinweiseEin();"));
        assertEquals(1, Quellen.zaehle(plugin, "hausbuch.gibHinweise("));
        assertEquals(1, Quellen.zaehle(plugin, "registerEvents(new Haushinweiswache(befehle), this);"));
        assertEquals(1, Quellen.zaehle(quelle("Haushinweiswache.java"),
                "befehle.liefereHinweise(ereignis.getPlayer());"));
    }

    private static String bildVon(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(Sprachprobe.bild(z)).append('\n'));
        return s.toString();
    }
}
