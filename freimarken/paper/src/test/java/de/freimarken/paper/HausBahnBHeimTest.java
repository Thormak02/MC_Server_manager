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
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Heimweg [09.12.2026, B7 Block 2]: /haus heim und der Knopf [Heim], EINE Methode. */
class HausBahnBHeimTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final LocalDate TAG = LocalDate.of(2026, 12, 14);

    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            haus("anker", 0, new Haus.Punkt(2, 1, 2)), haus("kate", 100, null)),
            List.of("patrizier"), List.of()).verzeichnis();

    private static Haus haus(String schluessel, int x, Haus.Punkt heim) {
        return new Haus(schluessel, "patrizier", schluessel, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), null, heim, 90);
    }

    private static Hausvertrag vertrag(String haus, int ausfaelle) {
        return new Hausvertrag(haus, ANNA, 100L, 100L, TAG, ausfaelle, false, "",
                Instant.EPOCH, 0L);
    }

    private Satz absage(List<Hausvertrag> eigene, String haus) {
        return HausBefehle.waehleHeim(eigene, haus, verzeichnis::mitSchluessel).absage();
    }

    @Test
    @DisplayName("31nk - Heimwahl: ohne Haus, mehrere ohne Angabe (mit Liste), fremdes Haus, gesperrt, ohne heim - Absage; sonst das Haus")
    void wahl() {
        assertEquals(HausSatz.HEIM_KEIN_HAUS, absage(List.of(), null));
        assertEquals(HausSatz.HEIM_KEIN_HAUS, absage(List.of(), "anker"), "Gast: kein Vertrag");
        assertEquals("anker", HausBefehle.waehleHeim(List.of(vertrag("anker", 0)), null,
                verzeichnis::mitSchluessel).haus().schluessel());
        assertEquals(HausSatz.HEIM_KEIN_PUNKT, absage(List.of(vertrag("kate", 0)), null));
        assertEquals(HausSatz.HEIM_GESPERRT, absage(List.of(vertrag("anker", 1)), null));
        List<Hausvertrag> zwei = List.of(vertrag("anker", 0), vertrag("kate", 0));
        HausBefehle.Heimwahl mehrere = HausBefehle.waehleHeim(zwei, null,
                verzeichnis::mitSchluessel);
        assertEquals(HausSatz.HEIM_MEHRERE, mehrere.absage());
        assertTrue(Sprachprobe.bild(SPRACHE.bau(mehrere.absage(), 1L, mehrere.werte()).get(0))
                .contains("anker, kate"));
        assertEquals("anker", HausBefehle.waehleHeim(zwei, "ANKER",
                verzeichnis::mitSchluessel).haus().schluessel());
        assertEquals(HausSatz.KEIN_VERTRAG, absage(List.of(vertrag("kate", 0)), "anker"),
                "fremdes Haus");
    }

    @Test
    @DisplayName("31nl - Knopf [Heim] nur am eigenen Haus; Gast liest eine Absage; ohne Reise eine Stoerung, keine Reise")
    void knopf() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        Hauswerte werte = new Hauswerte(true, 3, 1, 2, 8, stufen);
        SpeicherHausmiete ablage = new SpeicherHausmiete();
        ablage.lege(vertrag("anker", 0));
        Hausbuch buch = new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(),
                () -> werte, () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE)
                .toInstant(), () -> ZONE);
        List<String> gesendet = new ArrayList<>();
        HausBefehle befehle = new HausBefehle(buch, SPRACHE, Logger.getAnonymousLogger(),
                name -> null, id -> ANNA.equals(id) ? "Anna" : "Bert", id -> null);
        Hausseiten seiten = new Hausseiten(befehle, SPRACHE, name -> null);
        Figurenliste.Figur figur = new Figurenliste.Figur("hausverwalter", "altfurt", 0, 0, 0,
                0F, "librarian", "plains", "Hausverwalter Meinhard", "haus", List.of());
        Player anna = spieler(ANNA, gesendet);
        Player bert = spieler(BERT, gesendet);
        Haus h = verzeichnis.mitSchluessel("anker");
        String knopf = Hausseiten.HEIM + "anker";
        assertTrue(ziele(seiten.haus(anna, figur, h)).contains(knopf));
        assertTrue(!ziele(seiten.haus(bert, figur, h)).contains(knopf));
        assertNull(seiten.seite(bert, figur, knopf));
        assertEquals(1, gesendet.size());
        assertTrue(gesendet.get(0).contains("kein Haus"), gesendet.get(0));
        gesendet.clear();
        // Ohne gibHeimreise gibt es keine Reise: Stoerung statt eines stummen Nichts.
        assertNull(seiten.seite(anna, figur, knopf));
        assertEquals(Sprachprobe.bild(SPRACHE.bau(HausSatz.STOERUNG, 1L, Einsatz.keine())
                .get(0)), gesendet.get(0));
    }

    @Test
    @DisplayName("31nm - Quelltext: Knopf und Befehl rufen dieselbe Methode; Zahler HEIM; keine Steuersperre; verdrahtet")
    void quelltext() {
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten,
                "befehle.heimTat(wer, h.schluessel(), nachHeim(wer))"));
        String befehle = quelle("HausBefehle.java");
        assertEquals(2, Quellen.zaehle(befehle, "-> heim("), "/haus heim und /haus heim <haus>");
        assertEquals(1, Quellen.zaehle(befehle, "r.fuehre("));
        assertEquals(1, Quellen.zaehle(befehle,
                "List.of(new Reise.Zahler(spieler, Reisekostenwerte.Weg.HEIM))"));
        int a = befehle.indexOf("List<Component> heim(Entity wer, String haus)");
        String rumpf = befehle.substring(a, befehle.indexOf("static Heimwahl waehleHeim(", a));
        assertTrue(!rumpf.toLowerCase(java.util.Locale.ROOT).contains("steuer"), rumpf);
        String plugin = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(plugin, "hausBefehle.gibHeimreise(() -> reise,"));
    }

    private static List<String> ziele(Menuetafel t) {
        List<String> l = new ArrayList<>();
        for (Menuetafel.Eintrag e : t.eintraege()) {
            if (e.ziel() instanceof Menuetafel.Ziel.Seite s) {
                l.add(s.name());
            }
        }
        return l;
    }

    private Player spieler(UUID kennung, List<String> gesendet) {
        return (Player) Proxy.newProxyInstance(HausBahnBHeimTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> kennung;
                    case "getLocation" -> new Location(null, 0, 0, 0);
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

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new IllegalStateException(name);
    }
}
