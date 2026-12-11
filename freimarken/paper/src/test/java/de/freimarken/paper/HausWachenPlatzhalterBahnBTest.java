package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bankfach;
import de.freimarken.kern.Bankfachablage;
import de.freimarken.kern.Bankfachbuch;
import de.freimarken.kern.Bankfachwerte;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rueckbaujournal;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherBankfaecher;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherRueckbau;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Tat;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Platzhalter-Tafel, Teil 2 [10.12.2026, B32]: die Ereignis-Wachen des Hauses und das
 * Bankfachfenster. Getrieben werden die Zweige, die ein Satz senden: der Hausschutz ueber
 * {@code grund}, die Ausbauwache ueber Ereignis-Attrappen, das Fenster ueber seinen Zustand
 * (Fach gesperrt, unlesbar, belegt, Ablage stumm). Zwei Faenger wie in
 * {@link HausPlatzhalterBahnBTest}: ein Handler am Protokoll der Sprache (SEVERE) und die
 * Frage "keine offene geschweifte Klammer im Text".
 */
class HausWachenPlatzhalterBahnBTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 10);
    private static final Instant AM = Instant.parse("2026-12-10T10:00:00Z");
    private static final UUID MIETER = Spielerprobe.kennungAus(61);
    private static final UUID FREMD = Spielerprobe.kennungAus(62);
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final SpeicherHausmiete echt = new SpeicherHausmiete();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Zum Anker", "altfurt",
                    List.of(new Haus.Punkt(2, 60, -1)),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private Hausbuch buch;
    private Hausschutz schutz;
    private Rueckbaujournal journal;

    private final List<LogRecord> schwer = new ArrayList<>();
    private final Handler faenger = new Handler() {
        @Override
        public void publish(LogRecord r) {
            if (r.getLevel().intValue() >= Level.SEVERE.intValue()) {
                schwer.add(r);
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private int gesehen;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
        Serverprobe.nenne(FREMD, "Fritz");
    }

    @BeforeEach
    void vorher() {
        Logger.getLogger(Sprache.class.getName()).addHandler(faenger);
        Serverprobe.keineWeltenMehr();
        buch = hausbuch(echt);
        schutz = new Hausschutz(buch, ALTFURT, SPRACHE, Logger.getAnonymousLogger());
        journal = new Rueckbaujournal();
        schutz.gibAusbau(journal, ort -> false, l -> false);
    }

    @AfterEach
    void nachher() {
        Logger.getLogger(Sprache.class.getName()).removeHandler(faenger);
    }

    private Hausbuch hausbuch(de.freimarken.kern.Hausablage ablage) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 1, 8, stufen, 15, true), () -> verzeichnis,
                () -> TAG.atTime(12, 0).atZone(ZONE).toInstant(), () -> ZONE);
    }

    private void vermiete(int ausfaelle) {
        assertTrue(echt.lege(new Hausvertrag("anker", MIETER, 1_000L, 1_000L, TAG.plusDays(6),
                ausfaelle, false, "", AM.minusSeconds(3600), 0L)));
        buch.frischeAuf("anker");
    }

    private static Location ort(int x, int y, int z) {
        return new Location(Serverprobe.welt(ALTFURT), x, y, z);
    }

    private static Player spieler(String name, UUID wer) {
        return new Spielerprobe(name, wer).spieler();
    }

    /** Beide Faenger ueber EINE gebaute Zeile oder Liste; gibt den Text zurueck. */
    private String pruefe(String fall, Component zeile) {
        assertTrue(zeile != null, fall + ": kein Satz");
        return pruefe(fall, List.of(zeile));
    }

    private String pruefe(String fall, List<Component> zeilen) {
        assertTrue(zeilen != null && !zeilen.isEmpty(), fall + ": keine Zeile - dann prueft"
                + " hier nichts");
        StringBuilder alles = new StringBuilder();
        for (Component z : zeilen) {
            String text = Sprachprobe.nurText(z);
            assertFalse(text.contains("{"), fall + ": offener Platzhalter in '" + text + "'");
            alles.append(text).append('\n');
            gesehen++;
        }
        return alles.toString();
    }

    private void keinSevere() {
        assertEquals(List.of(), schwer.stream().map(LogRecord::getMessage).toList(),
                "die Sprache meldete fehlende Werte");
    }

    // --- Hausschutz.grund ------------------------------------------------------------

    @Test
    @DisplayName("31ug-6 - Hausschutz.grund in jedem Zweig: frei, fremd, gesperrt, fest und"
            + " beide Stoerungen - kein offener Platzhalter, keine SEVERE-Zeile")
    void hausschutzGrund() {
        Player fritz = spieler("Fritz", FREMD);
        Player mira = spieler("Mira", MIETER);
        Location innen = ort(2, 61, 2);
        String frei = pruefe("frei", schutz.grund(fritz, Tat.BAUEN, innen));
        assertTrue(frei.contains("Zum Anker") && frei.contains("zu vermieten"), frei);
        vermiete(0);
        String fremd = pruefe("fremd", schutz.grund(fritz, Tat.BENUTZEN, innen));
        assertTrue(fremd.contains("Zum Anker") && fremd.contains("Mira"), fremd);
        // Fest: der Mieter darf bauen, ein fester Block hielt ihn auf.
        String fest = pruefe("fest", schutz.grund(mira, Tat.BAUEN, innen));
        assertTrue(fest.contains("Zum Anker"), fest);
        // Gesperrt: der Mieter liest die Schuld.
        assertTrue(echt.setzeMiete(echt.vonHaus("anker").orElseThrow(), TAG.plusDays(6), 2));
        buch.frischeAuf("anker");
        String gesperrt = pruefe("gesperrt", schutz.grund(mira, Tat.BENUTZEN, innen));
        assertTrue(gesperrt.contains("Zum Anker") && gesperrt.contains("Miete offen"),
                gesperrt);
        // Stoerung 1: kein Haus am Ort.
        pruefe("stoerung ohne haus", schutz.grund(fritz, Tat.BENUTZEN, ort(50, 61, 50)));
        // Stoerung 2: die Ablage schweigt.
        Hausbuch stumm = hausbuch((de.freimarken.kern.Hausablage) Proxy.newProxyInstance(
                HausWachenPlatzhalterBahnBTest.class.getClassLoader(),
                new Class<?>[] {de.freimarken.kern.Hausablage.class}, (s, m, a) -> {
                    if (m.getName().equals("vonHaus")) {
                        throw new IllegalStateException("Ablage stumm");
                    }
                    return switch (m.getName()) {
                        case "hashCode" -> 1;
                        case "equals" -> s == a[0];
                        default -> null;
                    };
                }));
        Hausschutz tauber = new Hausschutz(stumm, ALTFURT, SPRACHE,
                Logger.getAnonymousLogger());
        pruefe("stoerung ablage", tauber.grund(mira, Tat.BENUTZEN, innen));
        assertEquals(6, gesehen, "sechs Zweige, sechs Zeilen");
        keinSevere();
    }

    // --- Ausbauwache -----------------------------------------------------------------

    private Ausbauwache wache() {
        return new Ausbauwache(buch, ALTFURT, journal, new SpeicherRueckbau(), Runnable::run,
                () -> AM, SPRACHE, Logger.getAnonymousLogger(), schutz);
    }

    private static <T> T attrappe(Class<T> art, java.util.function.BiFunction<String,
            Object[], Object> antwort) {
        return art.cast(Proxy.newProxyInstance(HausWachenPlatzhalterBahnBTest.class
                .getClassLoader(), new Class<?>[] {art}, (s, m, a) -> switch (m.getName()) {
                    case "hashCode" -> System.identityHashCode(s);
                    case "equals" -> s == a[0];
                    case "toString" -> art.getSimpleName();
                    default -> {
                        Object r = antwort.apply(m.getName(), a);
                        if (r == null && m.getReturnType() == boolean.class) {
                            yield false;
                        }
                        yield r;
                    }
                }));
    }

    private static Block block(Material art, Location wo, String daten) {
        return attrappe(Block.class, (n, a) -> switch (n) {
            case "getLocation" -> wo;
            case "getType" -> art;
            case "getWorld" -> wo.getWorld();
            case "getX" -> wo.getBlockX();
            case "getY" -> wo.getBlockY();
            case "getZ" -> wo.getBlockZ();
            case "getBlockData" -> attrappe(org.bukkit.block.data.BlockData.class,
                    (n2, a2) -> n2.equals("getAsString") ? daten : n2.equals("getMaterial")
                            ? art : null);
            default -> null;
        });
    }

    @Test
    @DisplayName("31ug-7 - Ausbauwache: jede Stelle, die einen Handbalken sendet, mit der"
            + " Ereignis-Attrappe getrieben; der Satz kommt an und ohne offenen Platzhalter")
    void ausbauwacheHandbalken() {
        vermiete(0);
        Spielerprobe sp = new Spielerprobe("Mira", MIETER);
        Player mira = sp.spieler();
        Location innen = ort(2, 61, 2);
        Ausbauwache w = wache();
        // 1) wegLeinen -> weise: ein Tier an der Leine im eigenen Bauraum.
        Entity tier = attrappe(Entity.class, (n, a) -> n.equals("getLocation") ? innen : null);
        Entity halter = attrappe(Entity.class, (n, a) -> n.equals("getLocation") ? innen : null);
        PlayerLeashEntityEvent leine = new PlayerLeashEntityEvent(tier, halter, mira,
                org.bukkit.inventory.EquipmentSlot.HAND);
        w.wegLeinen(leine);
        assertTrue(leine.isCancelled(), "Leinen im Ausbau ist nein");
        // 2) vorDemSetzen: Shulkerkiste.
        Block kiste = block(Material.RED_SHULKER_BOX, innen, "minecraft:red_shulker_box");
        BlockPlaceEvent setzen = new BlockPlaceEvent(kiste,
                attrappe(org.bukkit.block.BlockState.class, (n, a) -> null),
                block(Material.STONE, ort(2, 60, 2), "minecraft:stone"), null, mira, true,
                org.bukkit.inventory.EquipmentSlot.HAND);
        w.vorDemSetzen(setzen);
        assertTrue(setzen.isCancelled(), "Shulker im Haus ist nein");
        // 3) vorDemAbbau: Teilabbau eines Schildkroeteneis.
        Block ei = block(Material.TURTLE_EGG, innen, "minecraft:turtle_egg[eggs=2]");
        BlockBreakEvent abbau = new BlockBreakEvent(ei, mira);
        w.vorDemAbbau(abbau);
        assertTrue(abbau.isCancelled(), "Teilabbau eines Ursprungs ist nein");
        // 4) wegKlicken: Linksklick auf das Drachenei.
        Block drachenei = block(Material.DRAGON_EGG, innen, "minecraft:dragon_egg");
        PlayerInteractEvent klick = new PlayerInteractEvent(mira, Action.LEFT_CLICK_BLOCK,
                null, drachenei, org.bukkit.block.BlockFace.UP);
        w.wegKlicken(klick);
        assertEquals(org.bukkit.event.Event.Result.DENY, klick.useInteractedBlock(),
                "Drachenei springt nicht");
        List<String> balken = sp.handbalkenBild();
        assertEquals(4, balken.size(), balken.toString());
        assertTrue(balken.get(0).contains("Im Haus nur") && balken.get(1).contains("Shulker")
                && balken.get(2).contains("Im Haus nur")
                && balken.get(3).contains("Im Haus nur"), balken.toString());
        for (int i = 0; i < balken.size(); i++) {
            gesehen++;
            assertFalse(balken.get(i).contains("{"), "Balken " + i + ": " + balken.get(i));
        }
        keinSevere();
    }

    // --- Bankfachfenster -------------------------------------------------------------

    private static Bankfach fach(long id, int nr, int ausfaelle, String inhalt) {
        return new Bankfach(id, MIETER, nr, "klein", 27, 1_500L, TAG.minusDays(2), ausfaelle,
                inhalt, 1L, AM, null);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Map<Object, Object> feld(Bankfachfenster f, String name) throws Exception {
        Field feld = Bankfachfenster.class.getDeclaredField(name);
        feld.setAccessible(true);
        return (Map) feld.get(f);
    }

    @Test
    @DisplayName("31ug-8 - Bankfachfenster.oeffne in jedem Zweig: gesperrt, unlesbar,"
            + " belegt (zwei Wege), Stoerung - kein offener Platzhalter, keine"
            + " SEVERE-Zeile der Sprache; Nummer und Schuld kommen an")
    void bankfachfenster() throws Exception {
        Bankfachwerte bw = new Bankfachwerte(true, Map.of("klein",
                new Bankfachwerte.Groesse(3, 1_500L)), 2, 3, 7);
        SpeicherBankfaecher ablage = new SpeicherBankfaecher();
        Bankfachbuch bb = new Bankfachbuch(ablage, new SpeicherAbholfach(),
                new SpeicherKasse(0L), new Speicherzug(), () -> bw, () -> AM, () -> ZONE);
        Location hier = ort(1, 0, 1);
        Spielerprobe sp = new Spielerprobe("Mira", MIETER).anOrt(hier);
        Player mira = sp.spieler();
        Logger still = Logger.getLogger("bankfach-b32");
        still.setUseParentHandlers(false);
        Bankfachfenster fenster = new Bankfachfenster(bb, SPRACHE, (ticks, was) -> () -> { },
                still);
        // Gesperrt (Fach 1): zwei Ausfaelle.
        assertTrue(ablage.lege(fach(1L, 1, 3, "")).isPresent());
        // Unlesbar (Fach 2): Zeile ohne Doppelpunkte. Der zweite Weg (lesbare Zeile, Stapel nicht
        // lesbar) braucht den Server: ItemStack.deserializeBytes wirft ohne ihn einen Error.
        assertTrue(ablage.lege(fach(2L, 2, 0, "kaputt")).isPresent());
        // Belegt, Weg 2 (Fach 4): das Fach ist schon offen - Sitzung null reicht der Frage.
        // Weg 1 folgt unten ueber den Betrachter.
        assertTrue(ablage.lege(fach(4L, 4, 0, "")).isPresent());
        List<Bankfach> alle = bb.faecher(MIETER);
        assertEquals(3, alle.size(), "drei Faecher, " + alle);
        String gesperrt = pruefe("gesperrt", fenster.oeffne(mira, 1, hier));
        assertTrue(gesperrt.contains("1") && gesperrt.contains(SPRACHE.betrag(
                alle.get(0).schuld())), gesperrt);
        String unlesbar1 = pruefe("unlesbar zeile", fenster.oeffne(mira, 2, hier));
        assertTrue(unlesbar1.contains("2"), unlesbar1);
        feld(fenster, "offen").put(alle.get(2).id(), null);
        String belegt2 = pruefe("belegt fach", fenster.oeffne(mira, 4, hier));
        assertTrue(belegt2.contains("4"), belegt2);
        feld(fenster, "betrachter").put(MIETER, 1L);
        String belegt1 = pruefe("belegt spieler", fenster.oeffne(mira, 1, hier));
        assertTrue(belegt1.contains("1"), belegt1);
        // Stoerung: die Ablage schweigt.
        Bankfachablage taub = (Bankfachablage) Proxy.newProxyInstance(
                HausWachenPlatzhalterBahnBTest.class.getClassLoader(),
                new Class<?>[] {Bankfachablage.class}, (s, m, a) -> {
                    if (m.getName().equals("vonSpieler")) {
                        throw new IllegalStateException("Ablage stumm");
                    }
                    return switch (m.getName()) {
                        case "hashCode" -> 1;
                        case "equals" -> s == a[0];
                        default -> null;
                    };
                });
        Bankfachbuch bt = new Bankfachbuch(taub, new SpeicherAbholfach(),
                new SpeicherKasse(0L), new Speicherzug(), () -> bw, () -> AM, () -> ZONE);
        Bankfachfenster taubes = new Bankfachfenster(bt, SPRACHE, (ticks, was) -> () -> { },
                still);
        pruefe("stoerung", taubes.oeffne(mira, 1, hier));
        assertEquals(5, gesehen, "fuenf Zweige, fuenf Antworten");
        keinSevere();
    }

    @Test
    @DisplayName("31ug-9 - Bankfach-Wochenlauf und Beitritt: die Raeumung und die offene Miete"
            + " erreichen den Spieler ohne offenen Platzhalter; Fachnummer und Schuld kommen an")
    void bankfachWochenlauf() {
        Bankfachwerte bw = new Bankfachwerte(true, Map.of("klein",
                new Bankfachwerte.Groesse(3, 1_500L)), 3, 3, 7);
        SpeicherBankfaecher ablage = new SpeicherBankfaecher();
        Bankfachbuch bb = new Bankfachbuch(ablage, new SpeicherAbholfach(),
                new SpeicherKasse(0L), new Speicherzug(), () -> bw, () -> AM, () -> ZONE);
        Logger still = Logger.getLogger("bankfach-b32-takt");
        still.setUseParentHandlers(false);
        BankfachBefehle befehle = new BankfachBefehle(bb, SPRACHE, still);
        // Fach 5: seit drei Wochen im Rueckstand - der Lauf raeumt es. Fach 6: unbezahlt.
        assertTrue(ablage.lege(new Bankfach(1L, MIETER, 5, "klein", 27, 1_500L,
                TAG.minusDays(30), 3, "", 1L, AM, null)).isPresent());
        assertTrue(ablage.lege(new Bankfach(2L, MIETER, 6, "klein", 27, 1_500L,
                TAG.minusDays(2), 0, "", 1L, AM, null)).isPresent());
        Spielerprobe sp = new Spielerprobe("Mira", MIETER);
        Player mira = sp.spieler();
        befehle.takt(wer -> MIETER.equals(wer) ? mira : null);
        assertFalse(sp.chatBild().isEmpty(), "der Lauf meldete die Raeumung dem Spieler");
        assertTrue(String.join("|", sp.chatBild()).contains("Bankfach 5"),
                "Fach 5 steht in der Raeumung: " + sp.chatBild());
        // Der Beitritt sagt die offene Miete des gesperrten Fachs 6.
        befehle.meldeAn(mira);
        List<String> chat = sp.chatBild();
        assertFalse(chat.isEmpty(), "dem Spieler kam nichts an");
        for (String zeile : chat) {
            gesehen++;
            assertFalse(zeile.contains("{"), "gesendet: " + zeile);
        }
        String alles = String.join("\n", chat);
        assertTrue(alles.contains("Bankfach 5") && alles.contains("nach 3 Wochen"), alles);
        assertTrue(alles.contains(SPRACHE.betrag(6_000L)), alles);
        // Die Steuerzeile des Laufs und des Beitritts.
        pruefe("steuer miete", Steuerwache.mieteZeilen(SPRACHE));
        pruefe("steuer beitritt", Steuerwache.beitrittZeilen(SPRACHE, 777L));
        assertTrue(gesehen >= chat.size() + 2, "gesehen: " + gesehen);
        keinSevere();
    }
}
