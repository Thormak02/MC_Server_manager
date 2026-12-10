package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Haustier fragt die Effektlage [09.12.2026, C17, Gutachten 8]: dieselbe Frage wie
 * Spur, Feuerwerk und Pfeil, mit den Rufwelten des Pferdes. Wer zusieht, unsichtbar oder
 * versteckt ist oder in keiner Rufwelt steht, wird von seinem Tier nicht verraten - und
 * bekommt es genau einmal zurueck, sobald die Lage es wieder erlaubt.
 */
@DisplayName("C17: das Haustier fragt die Effektlage")
class HaustierLageBahnCTest {

    private static final UUID ANNA = Spielerprobe.kennungAus(1701);
    private static final World ALTFURT = Serverprobe.welt("freimarken:altfurt");

    private final Begleiterwache wache = new Begleiterwache(
            () -> Instant.parse("2026-12-09T12:00:00Z"), () -> 120, Logger.getLogger("probe"));

    /**
     * Ein Tier, das zaehlt und steht beim Besitzer; die Marke [C20] traegt es im eigenen
     * Datenfach, damit die Ereignisse (Entladen, Entfernen) es als aktiv erkennen.
     */
    private static final class Tier {
        int entfernt;
        /** Ungueltig [C18]: jede Frage an die Welt wirft - der Takt darf sie nicht stellen. */
        boolean gueltig = true;
        final Map<Object, Object> daten = new HashMap<>();
        final Entity wesen;

        Tier(Location wo) {
            UUID kennung = UUID.randomUUID();
            org.bukkit.persistence.PersistentDataContainer pdc =
                    (org.bukkit.persistence.PersistentDataContainer) Proxy.newProxyInstance(
                    HaustierLageBahnCTest.class.getClassLoader(),
                    new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "has" -> daten.containsKey(a[0]);
                        case "get" -> daten.get(a[0]);
                        case "set" -> {
                            daten.put(a[0], a[2]);
                            yield null;
                        }
                        case "hashCode" -> 7;
                        case "equals" -> eigen == a[0];
                        default -> throw new UnsupportedOperationException("PDC." + m.getName());
                    });
            wesen = (Entity) Proxy.newProxyInstance(HaustierLageBahnCTest.class.getClassLoader(),
                    new Class<?>[] {org.bukkit.entity.Pig.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "getUniqueId" -> kennung;
                        case "getType" -> EntityType.PIG;
                        case "getPersistentDataContainer" -> pdc;
                        case "setPersistent", "setInvulnerable", "setAgeLock", "setBreed",
                             "setCanPickupItems", "setBaby" -> null;
                        case "isValid" -> gueltig && entfernt == 0;
                        case "getLocation" -> {
                            if (!gueltig) {
                                throw new IllegalStateException("Welt gefragt: getLocation");
                            }
                            yield wo.clone();
                        }
                        case "remove" -> {
                            entfernt++;
                            yield null;
                        }
                        case "hashCode" -> kennung.hashCode();
                        case "equals" -> eigen == a[0];
                        case "toString" -> "Tier";
                        default -> throw new UnsupportedOperationException("Pig." + m.getName());
                    });
        }
    }

    private final Map<UUID, String> angelegt = new HashMap<>();
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<Tier> erschienen = new ArrayList<>();
    private final List<Runnable> spaeter = new ArrayList<>();
    private final Location ort = new Location(ALTFURT, 10.5, -60.0, 10.5);
    /** Sichtbarkeit zum Umschalten - Spielerprobe.unsichtbar() geht nur in eine Richtung. */
    private final boolean[] unsichtbar = {false};

    private Spielerprobe probe(World welt) {
        Map<String, Function<Object[], Object>> eigene = new HashMap<>();
        eigene.put("isInvisible", w -> unsichtbar[0]);
        return new Spielerprobe("Anna", ANNA).inWelt(welt).anOrt(ort)
                .imModus(GameMode.SURVIVAL).mitAntworten(eigene);
    }

    private Spielerprobe schliesseAn(Spielerprobe anna) {
        wache.gibHaustier(new Begleiterwache.Tieranschluss(
                wer -> Optional.ofNullable(angelegt.get(wer)), da::get,
                (wer, tier, ausstattung) -> {
                    Tier neu = new Tier(ort);
                    ausstattung.accept(neu.wesen);
                    erschienen.add(neu);
                    return neu.wesen;
                }, spaeter::add, () -> 16));
        HaustierBahnCTest.rufeAn(wache);
        da.put(ANNA, anna.spieler());
        angelegt.put(ANNA, "pig");
        return anna;
    }

    private void zu(org.bukkit.event.Event e) {
        LeihrennenTest.zustellen(e, wache);
    }

    @Test
    @DisplayName("31qu-35 Beitritt/Anlegen als Zuschauer, unsichtbar, versteckt oder in"
            + " fremder Welt -> kein Tier, nur die Merke 'wartet'")
    void keinTierBeiVerborgenem() {
        List<Spielerprobe> lagen = new ArrayList<>();
        lagen.add(probe(ALTFURT).imModus(GameMode.SPECTATOR));
        lagen.add(probe(ALTFURT).unsichtbar().mitAntworten(Map.of()));
        lagen.add(probe(ALTFURT).mitMetadatum("vanished", true));
        lagen.add(probe(Serverprobe.welt("freimarken:hafen")));
        for (Spielerprobe lage : lagen) {
            Begleiterwache frisch = new Begleiterwache(
                    () -> Instant.parse("2026-12-09T12:00:00Z"), () -> 120,
                    Logger.getLogger("probe"));
            List<String> gerufen = new ArrayList<>();
            frisch.gibHaustier(new Begleiterwache.Tieranschluss(wer -> Optional.of("pig"),
                    wer -> lage.spieler(), (wer, tier, ausstattung) -> {
                        gerufen.add(tier);
                        return new Tier(ort).wesen;
                    }, spaeter::add, () -> 16));
            HaustierBahnCTest.rufeAn(frisch);
            frisch.zeichneTier(ANNA);
            assertEquals(List.of(), gerufen, lage.toString());
            assertTrue(frisch.tierVon(ANNA).isEmpty());
            assertEquals(1, frisch.wartendeTiere(), "wartet auf eine bessere Lage");
        }
        // Gegenstueck: sichtbar in Altfurt erscheint es sofort.
        schliesseAn(probe(ALTFURT));
        wache.zeichneTier(ANNA);
        assertEquals(1, erschienen.size());
        assertEquals(0, wache.wartendeTiere());
    }

    @Test
    @DisplayName("31qu-47 [C20 umgedreht] Ungueltiges Haustier im Takt, Besitzer da: altes"
            + " heim ohne Frage an die Welt, ueber die Merke 'wartet' genau ein neues"
            + " Erscheinen; Folgetakt still. Besitzer fort -> nichts wartet")
    void ungueltig() {
        schliesseAn(probe(ALTFURT));
        wache.zeichneTier(ANNA);
        Tier tier = erschienen.get(0);
        wache.tierTakt();
        assertEquals(0, tier.entfernt, "gueltig: es bleibt");
        tier.gueltig = false;
        wache.tierTakt();
        assertEquals(1, tier.entfernt, "das alte geht heim");
        assertEquals(2, erschienen.size(), "genau ein neues Erscheinen im selben Takt");
        assertEquals(Optional.of(erschienen.get(1).wesen), wache.tierVon(ANNA));
        assertEquals(0, wache.wartendeTiere(), "die Merke faellt mit dem Erscheinen");
        wache.tierTakt();
        wache.tierTakt();
        assertEquals(1, tier.entfernt, "kein zweites heim");
        assertEquals(2, erschienen.size(), "Folgetakt still");
        assertEquals(0, erschienen.get(1).entfernt);

        // Verborgen: Karte leer, die Merke 'wartet' steht - sichtbar genau ein Erscheinen.
        Tier zwei = erschienen.get(1);
        zwei.gueltig = false;
        unsichtbar[0] = true;
        wache.tierTakt();
        assertTrue(wache.tierVon(ANNA).isEmpty(), "Karte leer");
        assertEquals(1, zwei.entfernt);
        assertEquals(1, wache.wartendeTiere(), "wartet");
        assertEquals(2, erschienen.size());
        unsichtbar[0] = false;
        wache.tierTakt();
        wache.tierTakt();
        assertEquals(3, erschienen.size(), "genau ein Erscheinen");
        assertEquals(0, wache.wartendeTiere());

        // Besitzer fort: heim wie bisher, nichts wartet, nichts erscheint.
        Tier drei = erschienen.get(2);
        drei.gueltig = false;
        Player anna = da.remove(ANNA);
        wache.tierTakt();
        assertTrue(wache.tierVon(ANNA).isEmpty());
        assertEquals(1, drei.entfernt);
        assertEquals(0, wache.wartendeTiere(), "Besitzer fort: keine Merke");
        da.put(ANNA, anna);
        wache.tierTakt();
        assertEquals(3, erschienen.size(), "ohne Merke kein Erscheinen im Takt");
    }

    @Test
    @DisplayName("31qu-36 Tier da, Besitzer wird unsichtbar -> heim im naechsten Takt ohne"
            + " Satz; wieder sichtbar -> GENAU ein Erscheinen, im Folgetakt kein zweites")
    void heimUndZurueck() {
        Spielerprobe anna = schliesseAn(probe(ALTFURT));
        wache.zeichneTier(ANNA);
        Tier erstes = erschienen.get(0);
        wache.tierTakt();
        assertEquals(1, erschienen.size(), "sichtbar: der Takt laesst es stehen");
        assertEquals(0, erstes.entfernt);

        unsichtbar[0] = true;
        wache.tierTakt();
        assertEquals(1, erstes.entfernt, "heim im naechsten Takt");
        assertTrue(wache.tierVon(ANNA).isEmpty());
        assertEquals(1, wache.wartendeTiere());
        wache.tierTakt();
        assertEquals(1, erschienen.size(), "solange unsichtbar kein neues");
        assertEquals(List.of(), anna.chatBild(), "kein Satz an den Unsichtbaren");
        assertEquals(List.of(), anna.handbalkenBild());

        unsichtbar[0] = false;
        wache.tierTakt();
        assertEquals(2, erschienen.size(), "wieder sichtbar: zurueck");
        assertEquals(Optional.of(erschienen.get(1).wesen), wache.tierVon(ANNA));
        assertEquals(0, wache.wartendeTiere());
        wache.tierTakt();
        wache.tierTakt();
        assertEquals(2, erschienen.size(), "kein zweites Erscheinen");
        assertEquals(0, erschienen.get(1).entfernt);
    }

    @Test
    @DisplayName("31qu-37 Beitritt unsichtbar -> kein Tier; sichtbar geworden -> im Takt"
            + " genau ein Erscheinen")
    void beitrittVerborgenDannSichtbar() {
        unsichtbar[0] = true;
        schliesseAn(probe(ALTFURT));
        wache.zeichneTier(ANNA);
        assertEquals(0, erschienen.size(), "beim Beitritt verborgen: kein Tier");
        wache.tierTakt();
        assertEquals(0, erschienen.size());
        unsichtbar[0] = false;
        wache.tierTakt();
        wache.tierTakt();
        assertEquals(1, erschienen.size(), "genau ein Erscheinen");
    }

    @Test
    @DisplayName("31qu-38 Selbst abgelegt -> keine Rueckkehr; die Merke faellt bei Ablegen,"
            + " Gehen, Weltwechsel und Tod")
    @SuppressWarnings({"deprecation", "removal"})
    void abgelegtUndGeraeumt() {
        Spielerprobe anna = schliesseAn(probe(ALTFURT));
        // Ablegen, waehrend es wartet: die Merke faellt, sichtbar kommt nichts zurueck.
        unsichtbar[0] = true;
        wache.zeichneTier(ANNA);
        assertEquals(1, wache.wartendeTiere());
        angelegt.remove(ANNA);
        wache.zeichneTier(ANNA);
        assertEquals(0, wache.wartendeTiere(), "Ablegen loescht die Merke");
        unsichtbar[0] = false;
        wache.tierTakt();
        assertEquals(0, erschienen.size(), "abgelegt: keine Rueckkehr");

        angelegt.put(ANNA, "pig");
        unsichtbar[0] = true;
        wache.zeichneTier(ANNA);
        assertEquals(1, wache.wartendeTiere());
        zu(new org.bukkit.event.player.PlayerQuitEvent(anna.spieler(), Component.empty(),
                org.bukkit.event.player.PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertEquals(0, wache.wartendeTiere(), "Gehen");

        wache.zeichneTier(ANNA);
        assertEquals(1, wache.wartendeTiere());
        zu(new org.bukkit.event.player.PlayerChangedWorldEvent(anna.spieler(), ALTFURT));
        assertEquals(0, wache.wartendeTiere(), "Weltwechsel - die neue Welt fragt spaeter");

        wache.zeichneTier(ANNA);
        assertEquals(1, wache.wartendeTiere());
        zu(new org.bukkit.event.entity.PlayerDeathEvent(anna.spieler(), null,
                new ArrayList<>(), 0, Component.empty(), false));
        assertEquals(0, wache.wartendeTiere(), "Tod");

        wache.zeichneTier(ANNA);
        da.remove(ANNA);
        wache.tierTakt();
        assertEquals(0, wache.wartendeTiere(), "abwesend: die Merke faellt im Takt");
        assertEquals(0, erschienen.size());
    }

    @Test
    @DisplayName("31qu-39 Welt per Schluessel: Rufwelt 'altfurt' in der Datei trifft"
            + " freimarken:altfurt, nicht minecraft:altfurt und keine andere Welt")
    void weltPerSchluessel() {
        HaustierBahnCTest.rufeAn(wache);
        assertTrue(wache.tierDarf(probe(ALTFURT).spieler()));
        assertFalse(wache.tierDarf(probe(Serverprobe.welt("minecraft:altfurt")).spieler()));
        assertFalse(wache.tierDarf(probe(Serverprobe.welt("freimarken:kornmark")).spieler()));
        assertFalse(new Begleiterwache(() -> Instant.EPOCH, () -> 0, Logger.getLogger("probe"))
                .tierDarf(probe(ALTFURT).spieler()), "ohne Rufanschluss in keiner Welt");
    }

    /**
     * Eine eigene Wache fuer C19 mit eigenem Protokoll: die Attrappe liefert {@code eng[0]}
     * mal null (kein freier Stand), danach ein Wesen; {@code versuche} schreibt VOR der
     * Antwort mit. Das Protokoll laeuft auf ALL in eine Liste - keine andere Probe schreibt.
     */
    private Begleiterwache engeWache(Logger log, List<LogRecord> zeilen, int[] eng,
                                     int[] versuche) {
        log.setUseParentHandlers(false);
        log.setLevel(Level.ALL);
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord zeile) {
                zeilen.add(zeile);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Begleiterwache w = new Begleiterwache(
                () -> Instant.parse("2026-12-09T12:00:00Z"), () -> 120, log);
        w.gibHaustier(new Begleiterwache.Tieranschluss(
                wer -> Optional.ofNullable(angelegt.get(wer)), da::get,
                (wer, tier, ausstattung) -> {
                    versuche[0]++;
                    if (eng[0] > 0) {
                        eng[0]--;
                        return null;
                    }
                    Tier neu = new Tier(ort);
                    erschienen.add(neu);
                    return neu.wesen;
                }, spaeter::add, () -> 16));
        HaustierBahnCTest.rufeAn(w);
        da.put(ANNA, probe(ALTFURT).spieler());
        return w;
    }

    @Test
    @DisplayName("31qu-48 Kein freier Stand (enger Gang, Wasser): kein Tier, Merke 'wartet';"
            + " [C21] der Takt sucht je 2 Takte einmal; sobald Platz ist genau ein Erscheinen,"
            + " Folgetakt still; eine Zeile beim Eintritt, keine je Fehlversuch")
    void engerGangDannPlatz() {
        Logger log = Logger.getLogger("probe-c19-eng");
        List<LogRecord> zeilen = new ArrayList<>();
        int[] eng = {2};
        int[] versuche = {0};
        Begleiterwache w = engeWache(log, zeilen, eng, versuche);
        angelegt.put(ANNA, "pig");
        w.zeichneTier(ANNA);
        assertEquals(1, versuche[0], "beim Beitritt versucht");
        assertTrue(w.tierVon(ANNA).isEmpty(), "kein freier Stand: kein Tier");
        assertEquals(1, w.wartendeTiere(), "Merke 'wartet' bleibt");
        w.tierTakt();
        assertEquals(1, versuche[0], "Takt 1 ruht [C21]");
        w.tierTakt();
        assertEquals(2, versuche[0], "Takt 2 versucht es wieder");
        assertTrue(w.tierVon(ANNA).isEmpty());
        assertEquals(1, w.wartendeTiere());
        w.tierTakt();
        assertEquals(2, versuche[0], "Takt 3 ruht");
        w.tierTakt();
        assertEquals(3, versuche[0], "Takt 4: Platz");
        assertEquals(1, erschienen.size(), "genau ein Erscheinen");
        assertEquals(Optional.of(erschienen.get(0).wesen), w.tierVon(ANNA));
        assertEquals(0, w.wartendeTiere(), "die Merke faellt erst jetzt");
        w.tierTakt();
        w.tierTakt();
        assertEquals(3, versuche[0], "Takt 3 still");
        assertEquals(1, erschienen.size());
        assertEquals(0, erschienen.get(0).entfernt);
        assertEquals(1, zeilen.size(), "eine Zeile beim Eintritt, keine je Fehlversuch");
        assertTrue(zeilen.get(0).getMessage().contains("keinen freien Stand"),
                zeilen.get(0).getMessage());
    }

    @Test
    @DisplayName("31qu-49 Unbekanntes Tier, das wartet: die Merke faellt beim ersten Versuch,"
            + " kein Erscheinen, kein Dauerversuch je Sekunde")
    void unbekanntWartetNicht() {
        Logger log = Logger.getLogger("probe-c19-unbekannt");
        List<LogRecord> zeilen = new ArrayList<>();
        int[] versuche = {0};
        Begleiterwache w = engeWache(log, zeilen, new int[] {0}, versuche);
        angelegt.put(ANNA, "cat");
        unsichtbar[0] = true;
        w.zeichneTier(ANNA);
        assertEquals(1, w.wartendeTiere(), "verborgen: wartet");
        assertEquals(List.of(), zeilen);
        unsichtbar[0] = false;
        w.tierTakt();
        assertEquals(0, w.wartendeTiere(), "unbekannt: die Merke faellt sofort");
        assertEquals(1, zeilen.size(), "eine Klage");
        w.tierTakt();
        w.tierTakt();
        assertEquals(1, zeilen.size(), "kein zweiter Versuch, keine zweite Klage");
        assertEquals(0, w.wartendeTiere());
        assertEquals(0, versuche[0], "nie an der Welt versucht");
        assertEquals(0, erschienen.size());
    }

    @Test
    @DisplayName("31qu-50 Tafel: in rufeTier faellt 'wartet' nur im Typ-leer-Zweig, im Fang"
            + " eines werfenden Erscheinens [C20] und nach einem gelungenen Erscheinen; der"
            + " Fehlschlag merkt, einmal")
    void tafelRueckkehr() throws Exception {
        String wache = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Begleiterwache.java"));
        int anfang = wache.indexOf("private void rufeTier(");
        String rumpf = wache.substring(anfang, wache.indexOf("boolean tierDarf(", anfang));
        int typLeer = rumpf.indexOf("if (Haustier.typ(tier).isEmpty()) {");
        int erscheine = rumpf.indexOf("a.erscheinen().erscheine(spieler, tier,");
        int fang = rumpf.indexOf("} catch (RuntimeException | LinkageError fehler) {");
        int erfolg = rumpf.indexOf("if (wesen != null) {");
        int erstes = rumpf.indexOf("wartend.remove(wer);");
        int zweites = rumpf.indexOf("wartend.remove(wer);", erstes + 1);
        int drittes = rumpf.indexOf("wartend.remove(wer);", zweites + 1);
        assertTrue(typLeer > 0 && erstes > typLeer && erstes < rumpf.indexOf("return;", typLeer),
                "Typ-leer raeumt sofort");
        assertTrue(erscheine > 0 && fang > erscheine && zweites > fang && zweites < erfolg
                && rumpf.indexOf("return;", fang) < erfolg, "der Fang raeumt und kehrt um");
        assertTrue(erfolg > erscheine && drittes > erfolg,
                "sonst erst nach dem Erscheinen, im Erfolgszweig");
        assertEquals(-1, rumpf.indexOf("wartend.remove(wer);", drittes + 1), "kein viertes");
        int merkt = rumpf.indexOf("} else if (wartend.putIfAbsent(wer, Boolean.FALSE) == null) {");
        assertTrue(merkt > drittes, "Fehlschlag merkt 'wartet'");
        assertEquals(1, rumpf.split(java.util.regex.Pattern.quote("protokoll."), -1).length - 3,
                "ausser den zwei Klagen genau eine Zeile - beim Eintritt");
    }

    @Test
    @DisplayName("31qu-52 Besitzer stirbt, waehrend sein Tier wartet: die Merke faellt, kein"
            + " Erscheinen im Takt; nach dem Wiederbeleben genau eines - verborgen erst,"
            + " wenn die Lage es erlaubt")
    @SuppressWarnings({"deprecation", "removal"})
    void todWaehrendWartet() {
        Spielerprobe anna = schliesseAn(probe(ALTFURT));
        for (boolean verborgenBeimWiederbeleben : new boolean[] {false, true}) {
            erschienen.clear();
            spaeter.clear();
            unsichtbar[0] = true;
            wache.zeichneTier(ANNA);
            assertEquals(1, wache.wartendeTiere(), "wartet");
            zu(new org.bukkit.event.entity.PlayerDeathEvent(anna.spieler(), null,
                    new ArrayList<>(), 0, Component.empty(), false));
            assertEquals(0, wache.wartendeTiere(), "Tod: die Merke faellt");
            unsichtbar[0] = false;
            wache.tierTakt();
            assertEquals(0, erschienen.size(), "tot: der Takt ruft nichts");
            unsichtbar[0] = verborgenBeimWiederbeleben;
            zu(new org.bukkit.event.player.PlayerRespawnEvent(anna.spieler(), null, false));
            assertEquals(1, spaeter.size(), "Wiederbeleben: einen Takt spaeter");
            spaeter.get(0).run();
            wache.tierTakt();
            unsichtbar[0] = false;
            wache.tierTakt();
            wache.tierTakt();
            assertEquals(1, erschienen.size(), "genau ein Erscheinen ("
                    + (verborgenBeimWiederbeleben ? "verborgen" : "sichtbar") + ")");
            assertEquals(Optional.of(erschienen.get(0).wesen), wache.tierVon(ANNA));
            assertEquals(0, wache.wartendeTiere());
            wache.heimTier(ANNA, Begleiterwache.Grund.ABGELEGT);
        }
    }

    // --- C20: das entladene Tier kommt ueber 'wartet' zurueck ------------------------------

    private static final org.bukkit.Chunk CHUNK = (org.bukkit.Chunk) Proxy.newProxyInstance(
            HaustierLageBahnCTest.class.getClassLoader(), new Class<?>[] {org.bukkit.Chunk.class},
            (eigen, m, a) -> switch (m.getName()) {
                case "getWorld" -> null;
                case "hashCode" -> 19;
                case "equals" -> eigen == a[0];
                default -> throw new UnsupportedOperationException("Chunk." + m.getName());
            });

    private static World weltMit(Entity... wesen) {
        return (World) Proxy.newProxyInstance(HaustierLageBahnCTest.class.getClassLoader(),
                new Class<?>[] {World.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getEntities" -> List.of(wesen);
                    case "hashCode" -> 23;
                    case "equals" -> eigen == a[0];
                    default -> throw new UnsupportedOperationException("World." + m.getName());
                });
    }

    private void entfernt(Tier tier) {
        zu(new com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent(tier.wesen,
                ALTFURT));
    }

    private void entladen(Tier tier) {
        zu(new org.bukkit.event.world.EntitiesUnloadEvent(CHUNK, List.of(tier.wesen)));
    }

    @Test
    @DisplayName("31qu-53 [C20] Chunk entladen, dann Welt entladen, mit aktivem Tier: heim,"
            + " Merke 'wartet', im Takt genau ein Erscheinen; ein Entfernen danach aendert"
            + " nichts. Besitzer fort -> heim, nichts wartet")
    void entladenKommtZurueck() {
        schliesseAn(probe(ALTFURT));
        wache.zeichneTier(ANNA);
        Tier alt = erschienen.get(0);
        entladen(alt);
        assertEquals(1, alt.entfernt, "heim");
        assertTrue(wache.tierVon(ANNA).isEmpty(), "Karte leer");
        assertEquals(1, wache.wartendeTiere(), "wartet");
        entfernt(alt);
        assertEquals(1, wache.wartendeTiere(), "Entladen -> Entfernen: dieselbe Merke");
        assertEquals(1, alt.entfernt);
        wache.tierTakt();
        assertEquals(2, erschienen.size(), "genau ein Erscheinen");
        assertEquals(Optional.of(erschienen.get(1).wesen), wache.tierVon(ANNA));
        assertEquals(0, wache.wartendeTiere());
        wache.tierTakt();
        assertEquals(2, erschienen.size(), "Folgetakt still");

        Tier zwei = erschienen.get(1);
        zu(new org.bukkit.event.world.WorldUnloadEvent(weltMit(zwei.wesen)));
        assertEquals(1, zwei.entfernt, "Welt entladen: heim");
        assertEquals(1, wache.wartendeTiere(), "wartet");
        wache.tierTakt();
        wache.tierTakt();
        assertEquals(3, erschienen.size(), "genau ein Erscheinen");
        assertEquals(0, wache.wartendeTiere());

        Tier drei = erschienen.get(2);
        da.remove(ANNA);
        entladen(drei);
        assertEquals(1, drei.entfernt);
        assertTrue(wache.tierVon(ANNA).isEmpty());
        assertEquals(0, wache.wartendeTiere(), "Besitzer fort: keine Merke");
    }

    @Test
    @DisplayName("31qu-54 [C20] Aktives Tier auf anderem Weg entfernt: ausgetragen, kein"
            + " zweites remove, Merke 'wartet'; Entladen danach haelt sie; im Takt genau ein"
            + " Erscheinen. Besitzer fort -> nur ausgetragen")
    void entferntKommtZurueck() {
        schliesseAn(probe(ALTFURT));
        wache.zeichneTier(ANNA);
        Tier alt = erschienen.get(0);
        entfernt(alt);
        assertTrue(wache.tierVon(ANNA).isEmpty(), "ausgetragen");
        assertEquals(0, alt.entfernt, "kein zweites remove mitten im Entfernen");
        assertEquals(1, wache.wartendeTiere(), "wartet");
        entladen(alt);
        assertEquals(1, wache.wartendeTiere(), "Entfernen -> Entladen: dieselbe Merke");
        wache.tierTakt();
        assertEquals(2, erschienen.size(), "genau ein Erscheinen");
        assertEquals(Optional.of(erschienen.get(1).wesen), wache.tierVon(ANNA));
        assertEquals(0, wache.wartendeTiere());
        wache.tierTakt();
        assertEquals(2, erschienen.size(), "Folgetakt still");

        Tier zwei = erschienen.get(1);
        da.remove(ANNA);
        entfernt(zwei);
        assertTrue(wache.tierVon(ANNA).isEmpty());
        assertEquals(0, wache.wartendeTiere(), "Besitzer fort: keine Merke");
    }

    @Test
    @DisplayName("31qu-67 [C22] Besitzer stirbt, waehrend sein entladenes oder entferntes Tier"
            + " wartet: die Merke faellt, tot kein Erscheinen; nach dem Wiederbeleben genau eines")
    @SuppressWarnings({"deprecation", "removal"})
    void todWaehrendEntladenWartet() {
        Spielerprobe anna = schliesseAn(probe(ALTFURT));
        for (boolean perEntfernen : new boolean[] {false, true}) {
            String weg = perEntfernen ? "entfernt" : "entladen";
            erschienen.clear();
            spaeter.clear();
            wache.zeichneTier(ANNA);
            assertEquals(1, erschienen.size(), weg + ": da");
            Tier alt = erschienen.get(0);
            if (perEntfernen) {
                entfernt(alt);
            } else {
                entladen(alt);
            }
            assertTrue(wache.tierVon(ANNA).isEmpty(), weg + ": ausgetragen");
            assertEquals(1, wache.wartendeTiere(), weg + ": wartet");
            zu(new org.bukkit.event.entity.PlayerDeathEvent(anna.spieler(), null,
                    new ArrayList<>(), 0, Component.empty(), false));
            assertEquals(0, wache.wartendeTiere(), weg + ": Tod, die Merke faellt");
            wache.tierTakt();
            wache.tierTakt();
            assertEquals(1, erschienen.size(), weg + ": tot kein Erscheinen");
            assertTrue(wache.tierVon(ANNA).isEmpty(), weg + ": tot kein Tier");
            zu(new org.bukkit.event.player.PlayerRespawnEvent(anna.spieler(), null, false));
            assertEquals(1, spaeter.size(), weg + ": Wiederbeleben einen Takt spaeter");
            spaeter.get(0).run();
            wache.tierTakt();
            wache.tierTakt();
            assertEquals(2, erschienen.size(), weg + ": genau ein Erscheinen");
            assertEquals(Optional.of(erschienen.get(1).wesen), wache.tierVon(ANNA));
            assertEquals(0, wache.wartendeTiere());
            wache.heimTier(ANNA, Begleiterwache.Grund.ABGELEGT);
        }
    }

    @Test
    @DisplayName("31qu-55 [C20] Gewolltes heim (ERSETZT, Weltwechsel, Abmelden), danach das"
            + " Entfernen-Ereignis des alten Tiers: keine Merke 'wartet', das neue bleibt,"
            + " kein Erscheinen im Takt")
    void gewolltesHeimWartetNicht() {
        Spielerprobe anna = schliesseAn(probe(ALTFURT));
        wache.zeichneTier(ANNA);
        Tier alt = erschienen.get(0);
        angelegt.put(ANNA, "chicken");
        wache.zeichneTier(ANNA);
        angelegt.put(ANNA, "pig");
        Tier neu = erschienen.get(1);
        assertEquals(1, alt.entfernt, "ERSETZT");
        entfernt(alt);
        assertEquals(0, wache.wartendeTiere(), "ERSETZT: keine Merke");
        assertEquals(Optional.of(neu.wesen), wache.tierVon(ANNA), "das neue bleibt");
        assertEquals(0, neu.entfernt);
        wache.tierTakt();
        assertEquals(2, erschienen.size(), "kein Erscheinen");

        zu(new org.bukkit.event.player.PlayerChangedWorldEvent(anna.spieler(), null));
        spaeter.remove(0).run();
        Tier drei = erschienen.get(2);
        assertEquals(1, neu.entfernt, "Weltwechsel");
        entfernt(neu);
        assertEquals(0, wache.wartendeTiere(), "Weltwechsel: keine Merke");
        assertEquals(Optional.of(drei.wesen), wache.tierVon(ANNA));
        assertEquals(0, drei.entfernt);
        wache.tierTakt();
        assertEquals(3, erschienen.size(), "kein Erscheinen");

        zu(new org.bukkit.event.player.PlayerQuitEvent(anna.spieler(), Component.empty(),
                org.bukkit.event.player.PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertEquals(1, drei.entfernt, "Abmelden");
        entfernt(drei);
        assertEquals(0, wache.wartendeTiere(), "Abmelden: keine Merke");
        wache.tierTakt();
        assertEquals(3, erschienen.size(), "kein Erscheinen");
    }

    @Test
    @DisplayName("31qu-56 [C20] Pferd ungueltig im Takt oder mit dem Chunk entladen: heim wie"
            + " bisher, nie die Merke 'wartet'")
    void pferdWartetNie() {
        schliesseAn(probe(ALTFURT));
        for (boolean imTakt : new boolean[] {true, false}) {
            Tier pferd = new Tier(ort);
            String marke = Begleiterwache.marke(ANNA, "probe-1");
            pferd.daten.put(Begleiterwache.MARKE, marke);
            wache.trageEin(ANNA, pferd.wesen, marke);
            if (imTakt) {
                pferd.gueltig = false;
                wache.tierTakt();
            } else {
                entladen(pferd);
            }
            assertEquals(1, pferd.entfernt, "heim");
            assertEquals(0, wache.anzahlAktiv());
            assertEquals(0, wache.wartendeTiere(), "ein Pferd wartet nie");
            wache.tierTakt();
            assertEquals(0, erschienen.size(), "kein Haustier dafuer");
        }
    }

    @Test
    @DisplayName("31qu-57 [C20, Pruefer 19] Werfendes Erscheinen eines wartenden Tiers: kein"
            + " Wurf heraus, die Merke faellt, eine Klage mit Fehlertyp, kein Versuch je Takt")
    void werfendesErscheinen() {
        Logger log = Logger.getLogger("probe-c20-wurf");
        List<LogRecord> zeilen = new ArrayList<>();
        int[] versuche = {0};
        Begleiterwache w = engeWache(log, zeilen, new int[] {0}, versuche);
        w.gibHaustier(new Begleiterwache.Tieranschluss(
                wer -> Optional.ofNullable(angelegt.get(wer)), da::get,
                (wer, tier, ausstattung) -> {
                    versuche[0]++;
                    throw new IllegalStateException("Spawn verweigert");
                }, spaeter::add, () -> 16));
        angelegt.put(ANNA, "pig");
        unsichtbar[0] = true;
        w.zeichneTier(ANNA);
        assertEquals(1, w.wartendeTiere(), "verborgen: wartet");
        unsichtbar[0] = false;
        // Direkt (wie nach Wiederbeleben/Weltwechsel) - der Fang in rufeTier traegt allein.
        w.zeichneTier(ANNA);
        assertEquals(1, versuche[0], "versucht");
        assertEquals(0, w.wartendeTiere(), "die Merke faellt");
        assertEquals(1, zeilen.size(), "eine Klage");
        assertTrue(zeilen.get(0).getMessage().contains("IllegalStateException"),
                zeilen.get(0).getMessage());
        w.tierTakt();
        w.tierTakt();
        assertEquals(1, versuche[0], "kein Versuch je Takt");
        assertEquals(1, zeilen.size(), "keine Klage je Takt");
        assertTrue(w.tierVon(ANNA).isEmpty());
    }

    @Test
    @DisplayName("31qu-58 [C20, Pruefer 19] Rueckkehrschleife: wirft die Lage eines Wartenden,"
            + " kommt das Tier des anderen trotzdem; seine Merke faellt, eine Klage")
    void schleifeFaengtJeSpieler() {
        Logger log = Logger.getLogger("probe-c20-schleife");
        List<LogRecord> zeilen = new ArrayList<>();
        Begleiterwache w = engeWache(log, zeilen, new int[] {0}, new int[] {0});
        UUID bert = Spielerprobe.kennungAus(1702);
        boolean[] kaputt = {false};
        Map<String, Function<Object[], Object>> eigene = new HashMap<>();
        eigene.put("isInvisible", x -> {
            if (kaputt[0]) {
                throw new IllegalStateException("Lage kaputt");
            }
            return unsichtbar[0];
        });
        da.put(bert, new Spielerprobe("Bert", bert).inWelt(ALTFURT).anOrt(ort)
                .imModus(GameMode.SURVIVAL).mitAntworten(eigene).spieler());
        angelegt.put(ANNA, "pig");
        angelegt.put(bert, "pig");
        unsichtbar[0] = true;
        w.zeichneTier(ANNA);
        w.zeichneTier(bert);
        assertEquals(2, w.wartendeTiere(), "beide warten");
        unsichtbar[0] = false;
        kaputt[0] = true;
        w.tierTakt();
        assertEquals(1, erschienen.size(), "Annas Tier kommt");
        assertEquals(Optional.of(erschienen.get(0).wesen), w.tierVon(ANNA));
        assertTrue(w.tierVon(bert).isEmpty());
        assertEquals(0, w.wartendeTiere(), "Berts Merke faellt");
        assertEquals(1, zeilen.size(), "eine Klage");
        assertTrue(zeilen.get(0).getMessage().contains("IllegalStateException"),
                zeilen.get(0).getMessage());
        w.tierTakt();
        assertEquals(1, zeilen.size(), "keine Klage je Takt");
    }

    @Test
    @DisplayName("31qu-59 [C20] Tod waehrend der Enge, nach dem Wiederbeleben wieder eng, dann"
            + " Platz: genau ein Erscheinen, tot kein Versuch")
    @SuppressWarnings({"deprecation", "removal"})
    void todEngeWiederbelebenEng() {
        Logger log = Logger.getLogger("probe-c20-tod-eng");
        List<LogRecord> zeilen = new ArrayList<>();
        int[] eng = {1};
        int[] versuche = {0};
        Begleiterwache w = engeWache(log, zeilen, eng, versuche);
        angelegt.put(ANNA, "pig");
        Player anna = da.get(ANNA);
        w.zeichneTier(ANNA);
        assertEquals(1, versuche[0], "eng");
        assertEquals(1, w.wartendeTiere(), "wartet");
        LeihrennenTest.zustellen(new org.bukkit.event.entity.PlayerDeathEvent(anna, null,
                new ArrayList<>(), 0, Component.empty(), false), w);
        assertEquals(0, w.wartendeTiere(), "Tod: die Merke faellt");
        w.tierTakt();
        assertEquals(1, versuche[0], "tot: kein Versuch");
        eng[0] = 1;
        LeihrennenTest.zustellen(new org.bukkit.event.player.PlayerRespawnEvent(anna, null,
                false), w);
        assertEquals(1, spaeter.size(), "Wiederbeleben: einen Takt spaeter");
        spaeter.get(0).run();
        assertEquals(2, versuche[0], "wieder eng");
        assertEquals(1, w.wartendeTiere(), "wartet wieder");
        assertEquals(0, erschienen.size());
        w.tierTakt();
        assertEquals(2, versuche[0], "ruht einen Takt [C21]");
        w.tierTakt();
        assertEquals(3, versuche[0], "Platz");
        assertEquals(1, erschienen.size(), "genau ein Erscheinen");
        assertEquals(Optional.of(erschienen.get(0).wesen), w.tierVon(ANNA));
        assertEquals(0, w.wartendeTiere());
        w.tierTakt();
        w.tierTakt();
        assertEquals(3, versuche[0], "Folgetakt still");
        assertEquals(1, erschienen.size());
    }

    @Test
    @DisplayName("31qu-60 [C20] Wirft die Auswahl-Lesung, waehrend das Tier wartet: eine"
            + " Warnung je Wartezeit, nicht je Takt; eine neue Wartezeit warnt wieder")
    void eineWarnungJeWartezeit() {
        Logger log = Logger.getLogger("probe-c20-lesung");
        List<LogRecord> zeilen = new ArrayList<>();
        Begleiterwache w = engeWache(log, zeilen, new int[] {0}, new int[] {0});
        boolean[] kaputt = {false};
        w.gibHaustier(new Begleiterwache.Tieranschluss(wer -> {
            if (kaputt[0]) {
                throw new IllegalStateException("Ablage stumm");
            }
            return Optional.of("pig");
        }, da::get, (wer, tier, ausstattung) -> {
            Tier neu = new Tier(ort);
            erschienen.add(neu);
            return neu.wesen;
        }, spaeter::add, () -> 16));
        for (int wartezeit = 1; wartezeit <= 2; wartezeit++) {
            unsichtbar[0] = true;
            if (wartezeit == 1) {
                w.zeichneTier(ANNA);
            } else {
                w.tierTakt();
            }
            assertEquals(1, w.wartendeTiere(), "wartet");
            kaputt[0] = true;
            unsichtbar[0] = false;
            w.tierTakt();
            w.tierTakt();
            w.tierTakt();
            List<LogRecord> warnungen = zeilen.stream()
                    .filter(z -> z.getLevel() == Level.WARNING).toList();
            assertEquals(wartezeit, warnungen.size(), "eine Warnung je Wartezeit");
            assertTrue(warnungen.get(wartezeit - 1).getMessage().contains("nicht lesbar"),
                    warnungen.get(wartezeit - 1).getMessage());
            assertEquals(1, w.wartendeTiere(), "wartet weiter");
            kaputt[0] = false;
            w.tierTakt();
            assertEquals(wartezeit, erschienen.size(), "lesbar: genau ein Erscheinen");
            assertEquals(0, w.wartendeTiere());
        }
    }

    // --- C21: Drossel nach fremdem Entfernen, Spawn-Wurf raeumt auf -------------------------

    /**
     * Eine Wache fuer C21 mit eigener Uhr und eigenem Protokoll (ALL in eine Liste); das
     * Erscheinen stattet aus (die Marke steht im Tier) und reicht das Wesen durch
     * {@code nachSpawn} - wie Haustier.erscheineNeben.
     */
    private Begleiterwache uhrWache(Logger log, List<LogRecord> zeilen,
                                    java.util.function.Supplier<Instant> uhr, int[] versuche,
                                    java.util.function.UnaryOperator<Entity> nachSpawn) {
        log.setUseParentHandlers(false);
        log.setLevel(Level.ALL);
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord zeile) {
                zeilen.add(zeile);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Begleiterwache w = new Begleiterwache(uhr, () -> 120, log);
        w.gibHaustier(new Begleiterwache.Tieranschluss(
                wer -> Optional.ofNullable(angelegt.get(wer)), da::get,
                (wer, tier, ausstattung) -> {
                    versuche[0]++;
                    Tier neu = new Tier(ort);
                    ausstattung.accept(neu.wesen);
                    erschienen.add(neu);
                    return nachSpawn.apply(neu.wesen);
                }, spaeter::add, () -> 16));
        HaustierBahnCTest.rufeAn(w);
        da.put(ANNA, probe(ALTFURT).spieler());
        angelegt.put(ANNA, "pig");
        return w;
    }

    private static List<LogRecord> warnungen(List<LogRecord> zeilen) {
        return zeilen.stream().filter(z -> z.getLevel() == Level.WARNING).toList();
    }

    @Test
    @DisplayName("31qu-61 [C21] Fremdes Entfernen: 3 Rueckkehren in 60 s, die 4. setzt keine"
            + " Merke und warnt genau einmal, kein Kreislauf; Ruf danach genau ein Tier; nach"
            + " 60 s zaehlt neu; gewolltes heim zaehlt nicht")
    void drosselNachFremdemEntfernen() {
        Logger log = Logger.getLogger("probe-c21-drossel");
        List<LogRecord> zeilen = new ArrayList<>();
        Instant[] jetzt = {Instant.parse("2026-12-09T12:00:00Z")};
        int[] versuche = {0};
        Begleiterwache w = uhrWache(log, zeilen, () -> jetzt[0], versuche, e -> e);
        java.util.function.Consumer<Tier> fremd = t -> LeihrennenTest.zustellen(
                new com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent(t.wesen,
                        ALTFURT), w);
        w.zeichneTier(ANNA);
        // Gewolltes heim (ERSETZT) viermal, je mit dem Entfernen-Ereignis: zaehlt nicht.
        for (int i = 0; i < 4; i++) {
            Tier alt = erschienen.get(erschienen.size() - 1);
            angelegt.put(ANNA, "chicken");
            w.zeichneTier(ANNA);
            assertEquals(1, alt.entfernt, "ERSETZT");
            fremd.accept(alt);
            assertEquals(0, w.wartendeTiere(), "gewolltes heim: keine Merke");
        }
        assertEquals(5, erschienen.size());
        angelegt.put(ANNA, "pig");
        for (int rueckkehr = 1; rueckkehr <= 3; rueckkehr++) {
            jetzt[0] = jetzt[0].plusSeconds(10);
            fremd.accept(erschienen.get(erschienen.size() - 1));
            assertEquals(1, w.wartendeTiere(), "Rueckkehr " + rueckkehr + ": wartet");
            w.tierTakt();
            assertEquals(5 + rueckkehr, erschienen.size(), "Rueckkehr " + rueckkehr);
            assertEquals(0, w.wartendeTiere());
        }
        assertEquals(0, warnungen(zeilen).size(), "drei Rueckkehren: keine Warnung");
        jetzt[0] = jetzt[0].plusSeconds(10);
        fremd.accept(erschienen.get(erschienen.size() - 1));
        assertEquals(0, w.wartendeTiere(), "die 4.: keine Merke");
        assertTrue(w.tierVon(ANNA).isEmpty(), "ausgetragen");
        w.tierTakt();
        w.tierTakt();
        assertEquals(8, erschienen.size(), "kein Kreislauf: der Takt ruft nicht");
        assertEquals(1, warnungen(zeilen).size(), "genau eine Warnzeile");
        String warnung = warnungen(zeilen).get(0).getMessage();
        assertTrue(warnung.contains(ANNA.toString()) && warnung.contains("4. Mal")
                && warnung.contains("entfernt von aussen?"), warnung);
        w.zeichneTier(ANNA);
        assertEquals(9, erschienen.size(), "Ruf danach: genau ein Tier");
        assertEquals(Optional.of(erschienen.get(8).wesen), w.tierVon(ANNA));
        w.tierTakt();
        assertEquals(9, erschienen.size(), "Folgetakt still");
        jetzt[0] = jetzt[0].plusSeconds(61);
        fremd.accept(erschienen.get(8));
        assertEquals(1, w.wartendeTiere(), "nach 60 s zaehlt neu");
        w.tierTakt();
        assertEquals(10, erschienen.size(), "genau eine Rueckkehr");
        assertEquals(1, warnungen(zeilen).size(), "keine weitere Warnung");
    }

    @Test
    @DisplayName("31qu-62 [C21] Werfendes Zielleeren nach dem Spawn: das frische, markierte"
            + " Wesen ist entfernt, kein Karteneintrag, die Merke faellt, eine Klage, kein"
            + " Wurf und kein Versuch aus dem Takt")
    void spawnWurfRaeumtAuf() {
        Logger log = Logger.getLogger("probe-c21-spawnwurf");
        List<LogRecord> zeilen = new ArrayList<>();
        int[] versuche = {0};
        Begleiterwache w = uhrWache(log, zeilen, () -> Instant.parse("2026-12-09T12:00:00Z"),
                versuche, e -> Haustier.beruhigt(e, mob -> {
                    throw new IllegalStateException("Ziele kaputt");
                }));
        unsichtbar[0] = true;
        w.zeichneTier(ANNA);
        assertEquals(1, w.wartendeTiere(), "verborgen: wartet");
        unsichtbar[0] = false;
        w.tierTakt();
        assertEquals(1, versuche[0], "versucht");
        Tier frisch = erschienen.get(0);
        assertTrue(frisch.daten.containsKey(Begleiterwache.MARKE), "es war markiert");
        assertEquals(1, frisch.entfernt, "das frische Wesen ist entfernt");
        assertTrue(w.tierVon(ANNA).isEmpty(), "kein Karteneintrag");
        assertEquals(0, w.wartendeTiere(), "die Merke faellt");
        assertEquals(1, warnungen(zeilen).size(), "eine Klage");
        assertTrue(warnungen(zeilen).get(0).getMessage().contains("IllegalStateException"),
                warnungen(zeilen).get(0).getMessage());
        w.tierTakt();
        w.tierTakt();
        assertEquals(1, versuche[0], "kein Versuch je Takt");
        assertEquals(1, frisch.entfernt);

        Tier ruhig = new Tier(ort);
        assertEquals(ruhig.wesen, Haustier.beruhigt(ruhig.wesen, mob -> { }), "ohne Wurf durch");
        assertEquals(0, ruhig.entfernt, "ohne Wurf bleibt es");
    }

    @Test
    @DisplayName("31qu-63 [C21] Tafel: Haustier.erscheineNeben leert die Ziele nur durch"
            + " beruhigt - kein zweites removeAllGoals an ihm vorbei")
    void tafelBeruhigt() throws Exception {
        String haustier = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Haustier.java"));
        int anfang = haustier.indexOf("static Entity erscheineNeben(");
        String rumpf = haustier.substring(anfang, haustier.indexOf("static Entity beruhigt(",
                anfang));
        assertTrue(rumpf.contains("return beruhigt(spawne("), rumpf);
        assertEquals(2, haustier.split("removeAllGoals", -1).length,
                "genau ein removeAllGoals");
        assertTrue(rumpf.contains("Bukkit.getMobGoals().removeAllGoals(mob)"), rumpf);
    }

    @Test
    @DisplayName("31qu-64 [C21] Enger Gang: freierStand je 2 Takte einmal; Platz direkt nach"
            + " einem Versuch -> genau ein Erscheinen 2 Takte spaeter, nicht frueher")
    void engerGangKostet() {
        Logger log = Logger.getLogger("probe-c21-kosten");
        List<LogRecord> zeilen = new ArrayList<>();
        int[] eng = {1000};
        int[] versuche = {0};
        Begleiterwache w = engeWache(log, zeilen, eng, versuche);
        angelegt.put(ANNA, "pig");
        w.zeichneTier(ANNA);
        for (int takt = 1; takt <= 6; takt++) {
            w.tierTakt();
            assertEquals(1 + takt / 2, versuche[0], "Takt " + takt + ": je 2 Takte ein Versuch");
        }
        eng[0] = 0;
        w.tierTakt();
        assertEquals(0, erschienen.size(), "Takt 7 ruht noch");
        w.tierTakt();
        assertEquals(1, erschienen.size(), "Takt 8: genau ein Erscheinen");
        assertEquals(Optional.of(erschienen.get(0).wesen), w.tierVon(ANNA));
        assertEquals(0, w.wartendeTiere());
        w.tierTakt();
        w.tierTakt();
        assertEquals(5, versuche[0], "danach still");
        assertEquals(1, erschienen.size());
    }

    @Test
    @DisplayName("31qu-65 [C21] Entfernen -> Entladen: kein zweites remove auf dem schon"
            + " entfernten Wesen; ein fremdes, noch gueltiges markiertes Wesen geht beim"
            + " Entladen weiter heim")
    void entferntDannEntladen() {
        schliesseAn(probe(ALTFURT));
        wache.zeichneTier(ANNA);
        Tier alt = erschienen.get(0);
        entfernt(alt);
        alt.gueltig = false;
        entladen(alt);
        assertEquals(0, alt.entfernt, "kein zweites remove auf ungueltigem Wesen");
        assertEquals(1, wache.wartendeTiere(), "dieselbe Merke");

        Tier fremd = new Tier(ort);
        fremd.daten.put(Begleiterwache.MARKE,
                Begleiterwache.marke(ANNA, Begleiterwache.TIERKENNUNG + "alt"));
        entladen(fremd);
        assertEquals(1, fremd.entfernt, "fremd und gueltig: heim");
    }

    // --- C23: Entfernen wegen Entladen zaehlt nicht in die Drossel --------------------------

    /**
     * Viermal in 40 s je ein Entfernen mit {@code ursache} (EntityRemoveEvent) und das
     * Austragen aus der Welt (EntityRemoveFromWorldEvent), {@code danach} kehrt die Reihenfolge
     * um; nach jedem Paar ein Takt. Gibt {Rueckkehren, Warnzeilen, Tier da (1/0)} und die
     * Warnzeilen zurueck.
     */
    private int[] viermalEntfernt(org.bukkit.event.entity.EntityRemoveEvent.Cause ursache,
                                  boolean danach, String logname, List<LogRecord> zeilen) {
        Instant[] jetzt = {Instant.parse("2026-12-10T12:00:00Z")};
        Begleiterwache w = uhrWache(Logger.getLogger(logname), zeilen, () -> jetzt[0],
                new int[] {0}, e -> e);
        w.zeichneTier(ANNA);
        int kamen = 0;
        for (int i = 1; i <= 4; i++) {
            jetzt[0] = jetzt[0].plusSeconds(10);
            Entity wesen = erschienen.get(erschienen.size() - 1).wesen;
            org.bukkit.event.Event grund =
                    new org.bukkit.event.entity.EntityRemoveEvent(wesen, ursache);
            org.bukkit.event.Event austrag =
                    new com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent(wesen,
                            ALTFURT);
            LeihrennenTest.zustellen(danach ? austrag : grund, w);
            LeihrennenTest.zustellen(danach ? grund : austrag, w);
            int vorher = erschienen.size();
            w.tierTakt();
            if (erschienen.size() == vorher + 1) {
                kamen++;
            }
        }
        return new int[] {kamen, warnungen(zeilen).size(), w.tierVon(ANNA).isPresent() ? 1 : 0};
    }

    @Test
    @DisplayName("31qu-68 [C23] Viermal in 60 s entfernt mit Ursache UNLOAD (vor dem Austragen):"
            + " keine Warnzeile, das Tier kommt jedes Mal")
    void entladenZaehltNichtInDieDrossel() {
        List<LogRecord> zeilen = new ArrayList<>();
        int[] ergebnis = viermalEntfernt(org.bukkit.event.entity.EntityRemoveEvent.Cause.UNLOAD,
                false, "probe-c23-entladen", zeilen);
        assertEquals(4, ergebnis[0], "viermal zurueck");
        assertEquals(0, ergebnis[1], "keine Warnzeile");
        assertEquals(1, ergebnis[2], "das Tier ist da");
    }

    @Test
    @DisplayName("31qu-69 [C23] Gegenstueck: dieselbe Folge mit Ursache PLUGIN - die Drossel"
            + " greift wie C21 (3 Rueckkehren, die 4. warnt genau einmal)")
    void fremdeUrsacheZaehltWeiter() {
        List<LogRecord> zeilen = new ArrayList<>();
        int[] ergebnis = viermalEntfernt(org.bukkit.event.entity.EntityRemoveEvent.Cause.PLUGIN,
                false, "probe-c23-fremd", zeilen);
        assertEquals(3, ergebnis[0], "drei Rueckkehren");
        assertEquals(1, ergebnis[1], "genau eine Warnzeile");
        assertEquals(0, ergebnis[2], "ausgetragen");
        String warnung = warnungen(zeilen).get(0).getMessage();
        assertTrue(warnung.contains("4. Mal") && warnung.contains("entfernt von aussen?"),
                warnung);
    }

    @Test
    @DisplayName("31qu-70 [C23] UNLOAD erst NACH dem Austragen: der Eintrag ist schon fort, es"
            + " bleibt beim Verhalten von C21 (Drossel greift) - Reihenfolge ist Probeserver-Punkt")
    void entladenDanachBleibtWieVorher() {
        List<LogRecord> zeilen = new ArrayList<>();
        int[] ergebnis = viermalEntfernt(org.bukkit.event.entity.EntityRemoveEvent.Cause.UNLOAD,
                true, "probe-c23-danach", zeilen);
        assertEquals(3, ergebnis[0], "drei Rueckkehren");
        assertEquals(1, ergebnis[1], "genau eine Warnzeile");
        assertEquals(0, ergebnis[2], "ausgetragen");
    }
}
