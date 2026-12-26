package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Adressablage;
import de.freimarken.kern.Adresshash;
import de.freimarken.kern.SpeicherAdressen;
import de.freimarken.kern.Werbebremswerte;
import de.freimarken.kern.Zweitkontenwerte;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Schutz im Spiel [D40]: Werbebremse und Zweitkonten - Nahten und Verdrahtung. */
class SchutzBahnD40Test {

    private static Sprache sprache;
    private static final UUID ANNA = Spielerprobe.kennungAus(4001);
    private static final UUID BERT = Spielerprobe.kennungAus(4002);
    private static final byte[] SALZ = new byte[32];
    private static final Instant JETZT = Instant.parse("2026-12-11T10:00:00Z");

    @BeforeAll
    static void laden() {
        sprache = Sprachprobe.spracheAusDemJar();
    }

    private static Adresswache wache(Werbebremswerte werte, List<Runnable> spaeter,
                                     List<Player> online) {
        return new Adresswache(() -> werte, sprache, Logger.getAnonymousLogger(),
                spaeter::add, () -> online, () -> 0L);
    }

    @Test
    @DisplayName("40d-10 Adresswache: Chatzeile mit Adresse wird abgesagt, Sprecher liest"
            + " den Satz, das Team den Hinweis - im Hauptfaden")
    void chat() {
        List<Component> annaSieht = new ArrayList<>();
        List<Component> teamSieht = new ArrayList<>();
        Spielerprobe anna = new Spielerprobe("Anna", ANNA).schreibtNach(annaSieht);
        Spielerprobe mod = new Spielerprobe("Mod", BERT, MeldungBefehle.RECHT)
                .schreibtNach(teamSieht);
        List<Runnable> spaeter = new ArrayList<>();
        Adresswache w = wache(Werbebremswerte.VORGABE, spaeter, List.of(mod.spieler()));
        AsyncChatEvent e = chat(anna, "kommt alle auf example punkt de");
        w.beimSprechen(e);
        assertTrue(e.isCancelled());
        assertEquals(1, annaSieht.size());
        assertTrue(Sprachprobe.bild(annaSieht).contains("example.de"));
        assertEquals(0, teamSieht.size(), "erst im Hauptfaden");
        spaeter.forEach(Runnable::run);
        assertEquals(1, teamSieht.size());
        String bild = Sprachprobe.bild(teamSieht);
        assertTrue(bild.contains("Anna") && bild.contains("example.de")
                && bild.contains("Chat"), bild);
    }

    @Test
    @DisplayName("40d-11 Adresswache: harmloser Chat und schon abgesagter Chat bleiben"
            + " unberuehrt; ohne Recht kein Hinweis")
    void chatFrei() {
        List<Component> gesehen = new ArrayList<>();
        Spielerprobe anna = new Spielerprobe("Anna", ANNA).schreibtNach(gesehen);
        Spielerprobe gast = new Spielerprobe("Gast", BERT).schreibtNach(gesehen);
        List<Runnable> spaeter = new ArrayList<>();
        Adresswache w = wache(Werbebremswerte.VORGABE, spaeter, List.of(gast.spieler()));
        AsyncChatEvent harmlos = chat(anna, "z.B. Punkt 3");
        w.beimSprechen(harmlos);
        assertFalse(harmlos.isCancelled());
        AsyncChatEvent stumm = chat(anna, "example.de");
        stumm.setCancelled(true);
        w.beimSprechen(stumm);
        assertEquals(0, gesehen.size());
        w.beimSprechen(chat(anna, "example.de"));
        spaeter.forEach(Runnable::run);
        assertEquals(1, gesehen.size(), "nur Annas eigener Satz, der Gast liest nichts");
    }

    @Test
    @DisplayName("40d-12 Adresswache: jeder Befehl ausser den freien - /msg, /buendnis chat;"
            + " /melden bleibt frei, der Befehlsname selbst zaehlt nicht")
    void befehle() {
        Adresswache w = wache(Werbebremswerte.VORGABE, new ArrayList<>(), List.of());
        assertEquals(Optional.of("example.net"), w.imBefehl("/msg Hans example.net"));
        assertEquals(Optional.of("example.de"),
                w.imBefehl("/buendnis chat kommt auf example .de"));
        assertEquals(Optional.empty(), w.imBefehl("/melden Hans wirbt fuer example.de"));
        assertEquals(Optional.empty(), w.imBefehl("/example.de"));
        List<Component> gesehen = new ArrayList<>();
        Spielerprobe anna = new Spielerprobe("Anna", ANNA).schreibtNach(gesehen);
        PlayerCommandPreprocessEvent e = new PlayerCommandPreprocessEvent(anna.spieler(),
                "/tell Bert 192.0.2.5", new HashSet<>());
        w.beimBefehl(e);
        assertTrue(e.isCancelled());
        assertEquals(1, gesehen.size());
    }

    @SuppressWarnings("removal")
    @Test
    @DisplayName("Wortfilter: Chat, /msg, Schild und Textfenster - der Sprecher liest das Wort,"
            + " das Team den Hinweis; /melden und harmloser Chat bleiben frei")
    void wortfilter() {
        List<Component> annaSieht = new ArrayList<>();
        List<Component> teamSieht = new ArrayList<>();
        Spielerprobe anna = new Spielerprobe("Anna", ANNA).schreibtNach(annaSieht);
        Spielerprobe mod = new Spielerprobe("Mod", BERT, MeldungBefehle.RECHT)
                .schreibtNach(teamSieht);
        List<Runnable> spaeter = new ArrayList<>();
        Adresswache w = wache(Werbebremswerte.VORGABE, spaeter, List.of(mod.spieler()));
        AsyncChatEvent grob = chat(anna, "du 4rschloch");
        w.beimSprechen(grob);
        assertTrue(grob.isCancelled());
        assertTrue(Sprachprobe.bild(annaSieht).contains("arschloch"),
                Sprachprobe.bild(annaSieht));
        spaeter.forEach(Runnable::run);
        String bild = Sprachprobe.bild(teamSieht);
        assertTrue(bild.contains("Wortfilter") && bild.contains("Anna")
                && bild.contains("Chat"), bild);
        AsyncChatEvent nett = chat(anna, "Klasse Marsch, viel Spass!");
        w.beimSprechen(nett);
        assertFalse(nett.isCancelled());
        assertEquals(Optional.of("arsch"), w.imBefehl("/msg Bert a r s c h"));
        assertEquals(Optional.empty(), w.imBefehl("/melden Bert nennt mich Arschloch"));
        SignChangeEvent schild = new SignChangeEvent(null, anna.spieler(), new ArrayList<>(
                List.of(Component.text("Sieg"), Component.text("Heil"), Component.empty(),
                        Component.empty())));
        w.beimSchild(schild);
        assertTrue(schild.isCancelled());
        assertEquals(1, w.sperrt(anna.spieler(), "Hurensohn").size());
        // Der Filter haengt nicht am Schalter der Werbebremse.
        Adresswache ohneBremse = wache(new Werbebremswerte(false, List.of(), List.of(),
                List.of(), 0, de.freimarken.kern.Wortfilterwerte.VORGABE), spaeter, List.of());
        AsyncChatEvent noch = chat(anna, "Arsch");
        ohneBremse.beimSprechen(noch);
        assertTrue(noch.isCancelled());
        AsyncChatEvent werbung = chat(anna, "example.de");
        ohneBremse.beimSprechen(werbung);
        assertFalse(werbung.isCancelled());
    }

    @Test
    @DisplayName("Wortfilter: config.yml traegt dieselbe Liste wie das Programm; ein kaputter"
            + " Eintrag faellt einzeln, aus heisst aus")
    void wortfilterKonfiguration() {
        org.bukkit.configuration.file.YamlConfiguration werk =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(SchutzBahnD40Test.class
                                .getResourceAsStream("/config.yml"),
                                java.nio.charset.StandardCharsets.UTF_8));
        Werbebremsliste.Ergebnis e = Werbebremsliste.ausKonfiguration(werk);
        assertEquals(de.freimarken.kern.Wortfilterwerte.VORGABE, e.werte().wortfilter());
        assertEquals(List.of(), e.klagen());
        werk.set("moderation.wortfilter.woerter", List.of("doof", "ab", "ganz doof"));
        e = Werbebremsliste.ausKonfiguration(werk);
        assertEquals(List.of("doof", "ganz doof"), e.werte().wortfilter().woerter());
        assertEquals(1, e.klagen().size());
        werk.set("moderation.wortfilter.an", false);
        assertEquals(Optional.empty(), Werbebremsliste.ausKonfiguration(werk).werte()
                .wortfilter().treffer("doof"));
    }

    @Test
    @DisplayName("40d-13 Adresswache: Textfenster - sperrt gibt den Satz, leer wenn frei;"
            + " Amboss sagt hoechstens alle amboss-ruhe-sekunden etwas (hier 7 s)")
    void fensterUndAmboss() {
        List<Runnable> spaeter = new ArrayList<>();
        long[] uhr = {0L};
        Werbebremswerte sieben = new Werbebremswerte(true, Werbebremswerte.VORGABE_ENDUNGEN,
                List.of(), List.of(), 7);
        Adresswache w = new Adresswache(() -> sieben, sprache,
                Logger.getAnonymousLogger(), spaeter::add, List::of, () -> uhr[0]);
        Player anna = new Spielerprobe("Anna", ANNA).spieler();
        assertEquals(List.of(), w.sperrt(anna, "Haus am Markt"));
        assertEquals(1, w.sperrt(anna, "example.com").size());
        assertTrue(w.ambossDarfSagen(ANNA));
        uhr[0] = 6_999L;
        assertFalse(w.ambossDarfSagen(ANNA));
        uhr[0] = 7_000L;
        assertTrue(w.ambossDarfSagen(ANNA));
    }

    // [43f] Die Ereignis-Konstruktoren sind in Paper als Entfernung markiert; die Probe
    // braucht genau sie, weil es ohne Server keinen anderen Weg zu einem Ereignis gibt.
    @SuppressWarnings("removal")
    @Test
    @DisplayName("40d-15 Adresswache: Schild mit Adresse ueber den Zeilenumbruch nach dem"
            + " Punkt wird abgewiesen, ein harmloses Schild nicht")
    void schildUmbruch() {
        List<Component> gesehen = new ArrayList<>();
        Spielerprobe anna = new Spielerprobe("Anna", ANNA).schreibtNach(gesehen);
        Adresswache w = wache(Werbebremswerte.VORGABE, new ArrayList<>(), List.of());
        SignChangeEvent werbung = new SignChangeEvent(null, anna.spieler(), new ArrayList<>(
                List.of(Component.text("play.example."), Component.text("de"),
                        Component.empty(), Component.empty())));
        w.beimSchild(werbung);
        assertTrue(werbung.isCancelled());
        assertTrue(Sprachprobe.bild(gesehen).contains("play.example.de"),
                Sprachprobe.bild(gesehen));
        SignChangeEvent harmlos = new SignChangeEvent(null, anna.spieler(), new ArrayList<>(
                List.of(Component.text("Geschlossen."), Component.text("Online bestellen"),
                        Component.empty(), Component.empty())));
        w.beimSchild(harmlos);
        assertFalse(harmlos.isCancelled());
    }

    @SuppressWarnings("removal")
    @Test
    @DisplayName("40d-16 Adresswache: wer geht, verliert seinen Amboss-Zeitstempel")
    void ambossVergessen() {
        Adresswache w = wache(Werbebremswerte.VORGABE, new ArrayList<>(), List.of());
        assertTrue(w.ambossDarfSagen(ANNA));
        assertEquals(1, w.ambossGemerkt());
        w.beimVerlassen(new PlayerQuitEvent(new Spielerprobe("Anna", ANNA).spieler(),
                Component.empty()));
        assertEquals(0, w.ambossGemerkt());
        assertTrue(quelleEnthaelt("Adresswache.java",
                "public void beimVerlassen(PlayerQuitEvent ereignis) {"));
    }

    @Test
    @DisplayName("40d-17 Zweitkonten: config.yml nennt die Loeschfrist stuendlich - wie der"
            + " Zeitgeber im Plugin (72_000 Ticks)")
    void loeschfristText() throws Exception {
        String config = Files.readString(Path.of(
                SchutzBahnD40Test.class.getResource("/config.yml").toURI()));
        int ab = config.indexOf("  zweitkonten:");
        String block = config.substring(ab, config.indexOf("hinweis-beim-beitritt", ab));
        assertTrue(block.contains("(stuendlich, in Happen)"), block);
        assertFalse(block.contains("taeglich"), block);
        assertTrue(quelleEnthaelt("FreimarkenPlugin.java", "1_200L, 72_000L"));
    }

    @Test
    @DisplayName("40d-14 Verdrahtung: Adresswache und Zweitkontenwache angemeldet, JEDE"
            + " Dialogeingabe des Plugins traegt die Sperre, /zweitkonten angemeldet")
    void verdrahtet() throws Exception {
        String plugin = Files.readString(quelle("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("registerEvents(adresswache, this)"));
        assertTrue(plugin.contains("registerEvents(zweitkontenwache, this)"));
        assertTrue(plugin.contains("() -> wirtschaft.werte().werbebremse()"));
        int fenster = plugin.split("new Dialogeingabe\\(", -1).length - 1;
        int gesperrt = plugin.split("getLogger\\(\\)\\)\\.mitSperre\\(this::adresssperre\\)",
                -1).length - 1;
        // 8 -> 9: der Stadtname im Ankunftshaus der Freistaedte [R61b].
        assertEquals(9, fenster);
        assertEquals(fenster, gesperrt);
        assertTrue(plugin.contains(".zweitkonten(),"));
        // Nach der Strafwache angemeldet: eine stumme Zeile ist dann schon abgesagt.
        assertTrue(plugin.indexOf("registerEvents(strafwache, this)")
                < plugin.indexOf("registerEvents(adresswache, this)"));
        String dialog = Files.readString(quelle("Dialogeingabe.java"));
        assertTrue(dialog.contains("List<Component> gesperrt = sperre.apply(wer, antwort.text());"));
    }

    @Test
    @DisplayName("40d-20 Zweitkonten: lokale Adressen nie, IPv6 nur die ersten 64 Bit,"
            + " Salz aendert den Hash")
    void hash() throws Exception {
        assertTrue(Adresshash.lokal(InetAddress.getByName("127.0.0.1")));
        assertTrue(Adresshash.lokal(InetAddress.getByName("192.168.1.2")));
        assertTrue(Adresshash.lokal(InetAddress.getByName("10.0.0.1")));
        assertTrue(Adresshash.lokal(InetAddress.getByName("fd00::1")));
        assertFalse(Adresshash.lokal(InetAddress.getByName("192.0.2.1")));
        String a = Adresshash.von(SALZ, InetAddress.getByName("2001:db8:1:2:aaaa::1"));
        String b = Adresshash.von(SALZ, InetAddress.getByName("2001:db8:1:2:bbbb::9"));
        assertEquals(a, b);
        assertEquals(64, a.length());
        byte[] anders = SALZ.clone();
        anders[0] = 1;
        assertFalse(Adresshash.von(anders, InetAddress.getByName("192.0.2.1"))
                .equals(Adresshash.von(SALZ, InetAddress.getByName("192.0.2.1"))));
    }

    @Test
    @DisplayName("40d-21 Zweitkonten: zweites Konto derselben Adresse -> Hinweis ans Team im"
            + " Hauptfaden, kein Hinweis fuer das erste; lokal und aus: nichts gemerkt")
    void zweitkonto() throws Exception {
        SpeicherAdressen ablage = new SpeicherAdressen();
        List<Component> team = new ArrayList<>();
        Spielerprobe mod = new Spielerprobe("Mod", Spielerprobe.kennungAus(4009),
                Zweitkontenwache.RECHT).schreibtNach(team);
        List<Runnable> spaeter = new ArrayList<>();
        Zweitkontenwerte[] werte = {Zweitkontenwerte.VORGABE};
        Zweitkontenwache w = new Zweitkontenwache(() -> ablage, () -> werte[0], () -> SALZ,
                sprache, Logger.getAnonymousLogger(), spaeter::add,
                () -> List.of(mod.spieler()), u -> u.equals(ANNA) ? "Anna" : "Bert",
                () -> JETZT);
        InetAddress gleich = InetAddress.getByName("198.51.100.7");
        w.angemeldet(ANNA, "Anna", gleich);
        assertEquals(1, spaeter.size());
        spaeter.forEach(Runnable::run);
        spaeter.clear();
        assertEquals(0, team.size());
        w.angemeldet(BERT, "Bert", gleich);
        spaeter.forEach(Runnable::run);
        spaeter.clear();
        assertEquals(1, team.size());
        String bild = Sprachprobe.bild(team);
        assertTrue(bild.contains("Bert") && bild.contains("Anna"), bild);
        w.angemeldet(BERT, "Bert", InetAddress.getByName("127.0.0.1"));
        werte[0] = new Zweitkontenwerte(false, 30, true);
        w.angemeldet(BERT, "Bert", InetAddress.getByName("203.0.113.1"));
        assertEquals(0, spaeter.size());
        assertEquals(List.of(new Adressablage.Eintrag(ANNA, JETZT)), ablage.teilen(BERT));
    }

    @Test
    @DisplayName("40d-22 Zweitkonten: Loeschfrist nimmt nur Aeltere als aufbewahrung-tage")
    void frist() {
        SpeicherAdressen ablage = new SpeicherAdressen();
        ablage.merke("a".repeat(64), ANNA, JETZT.minusSeconds(31L * 86_400));
        ablage.merke("a".repeat(64), BERT, JETZT.minusSeconds(29L * 86_400));
        Zweitkontenwache w = new Zweitkontenwache(() -> ablage,
                () -> Zweitkontenwerte.VORGABE, () -> SALZ, sprache,
                Logger.getAnonymousLogger(), Runnable::run, List::of, u -> "x", () -> JETZT);
        assertEquals(1, w.raeumeAuf());
        assertEquals(List.of(), ablage.teilen(BERT));
    }

    @Test
    @DisplayName("40d-23 /zweitkonten: aus, unbekannt, keine, Liste mit Datum in der Zone")
    void befehl() {
        SpeicherAdressen ablage = new SpeicherAdressen();
        Zweitkontenwerte[] werte = {Zweitkontenwerte.VORGABE};
        ZweitkontenBefehle b = new ZweitkontenBefehle(() -> ablage, () -> werte[0], sprache,
                n -> n.equals("Anna") ? ANNA : n.equals("Bert") ? BERT : null,
                u -> u.equals(ANNA) ? "Anna" : "Bert", () -> ZoneId.of("Europe/Berlin"),
                Logger.getAnonymousLogger());
        assertTrue(Sprachprobe.bild(b.zeilen("Niemand")).contains("Niemand"));
        assertTrue(Sprachprobe.bild(b.zeilen("Anna")).contains("mit niemandem"));
        ablage.merke("a".repeat(64), ANNA, JETZT);
        ablage.merke("a".repeat(64), BERT, JETZT);
        List<Component> liste = b.zeilen("Anna");
        assertEquals(2, liste.size());
        assertTrue(Sprachprobe.bild(liste).contains("Bert, zuletzt 11.12.2026 11:00"),
                Sprachprobe.bild(liste));
        werte[0] = new Zweitkontenwerte(false, 30, true);
        assertTrue(Sprachprobe.bild(b.zeilen("Anna")).contains("aus"));
    }

    @Test
    @DisplayName("40d-30 Wesenbuch: fremdes zahmes Tier und Rahmen werden protokolliert, das"
            + " eigene Tier nicht")
    void wesenbuch() {
        Wesenbuch w = new Wesenbuch(Logger.getAnonymousLogger(),
                u -> u.equals(ANNA) ? "Anna" : "?");
        assertEquals(Optional.of("Wesenbuch: Bert (" + BERT + ") - wolf (zahm, Besitzer Anna)"
                + " bei welt 1 2 3."), w.zeile("Bert", BERT, "wolf", ANNA, "welt 1 2 3"));
        assertEquals(Optional.empty(), w.zeile("Anna", ANNA, "wolf", ANNA, "welt 1 2 3"));
        assertEquals(Optional.of("Wesenbuch: Bert (" + BERT + ") - item_frame bei w 0 0 0."),
                w.zeile("Bert", BERT, "item_frame", null, "w 0 0 0"));
        assertTrue(quelleEnthaelt("FreimarkenPlugin.java", "registerEvents(new Wesenbuch("));
    }

    @Test
    @DisplayName("40d-31 Blockbuch: ein ausgegossener Eimer ist eine Setzung mit dem Namen"
            + " der Fluessigkeit - angeschlossen an PlayerBucketEmptyEvent")
    void eimer() {
        assertEquals("lava", Blockwache.fluessigkeitAus(org.bukkit.Material.LAVA_BUCKET));
        assertEquals("water", Blockwache.fluessigkeitAus(org.bukkit.Material.WATER_BUCKET));
        assertEquals("water", Blockwache.fluessigkeitAus(org.bukkit.Material.COD_BUCKET));
        assertEquals("powder_snow",
                Blockwache.fluessigkeitAus(org.bukkit.Material.POWDER_SNOW_BUCKET));
    }

    @Test
    @DisplayName("40d-32 Wesenbuch: zerschlagener Ruestungsstaender (getKiller leer, Taeter aus"
            + " der Schadensursache), fremdes zahmes Tier; eigenes und wildes Tier nicht")
    void wesenbuchEreignis() {
        List<String> zeilen = new ArrayList<>();
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.addHandler(new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord satz) {
                zeilen.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Wesenbuch w = new Wesenbuch(log, u -> u.equals(ANNA) ? "Anna" : "?");
        Player bert = new Spielerprobe("Bert", BERT).spieler();
        Player anna = new Spielerprobe("Anna", ANNA).spieler();
        w.beimTod(tod(wesen(org.bukkit.entity.ArmorStand.class,
                org.bukkit.entity.EntityType.ARMOR_STAND, null, null), bert));
        assertEquals(List.of("Wesenbuch: Bert (" + BERT + ") - armor_stand bei ? 1 2 3."),
                zeilen);
        zeilen.clear();
        w.beimTod(tod(wesen(org.bukkit.entity.Wolf.class, org.bukkit.entity.EntityType.WOLF,
                bert, ANNA), null));
        assertEquals(List.of("Wesenbuch: Bert (" + BERT + ") - wolf (zahm, Besitzer Anna)"
                + " bei ? 1 2 3."), zeilen);
        zeilen.clear();
        w.beimTod(tod(wesen(org.bukkit.entity.Wolf.class, org.bukkit.entity.EntityType.WOLF,
                anna, ANNA), anna));
        w.beimTod(tod(wesen(org.bukkit.entity.Cow.class, org.bukkit.entity.EntityType.COW,
                bert, null), bert));
        assertEquals(List.of(), zeilen);
    }

    /** Ein Wesen als Stellvertreter - zahm genau dann, wenn ein Besitzer gegeben ist. */
    private static org.bukkit.entity.LivingEntity wesen(Class<?> art,
            org.bukkit.entity.EntityType typ, Player killer, UUID besitzer) {
        return (org.bukkit.entity.LivingEntity) java.lang.reflect.Proxy.newProxyInstance(
                SchutzBahnD40Test.class.getClassLoader(), new Class<?>[] {art},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getKiller" -> killer;
                    case "getType" -> typ;
                    case "isTamed" -> besitzer != null;
                    case "getOwnerUniqueId" -> besitzer;
                    case "getLocation" -> new org.bukkit.Location(null, 1, 2, 3);
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == werte[0];
                    case "toString" -> "Wesenprobe " + typ;
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    /** Ein Todesereignis mit einer Schadensursache als Stellvertreter. */
    private static org.bukkit.event.entity.EntityDeathEvent tod(
            org.bukkit.entity.LivingEntity wesen, Player ursache) {
        org.bukkit.damage.DamageSource quelle = (org.bukkit.damage.DamageSource)
                java.lang.reflect.Proxy.newProxyInstance(
                        SchutzBahnD40Test.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.damage.DamageSource.class},
                        (eigen, methode, werte) -> switch (methode.getName()) {
                            case "getCausingEntity" -> ursache;
                            case "hashCode" -> System.identityHashCode(eigen);
                            case "equals" -> eigen == werte[0];
                            case "toString" -> "Schadensprobe";
                            default -> throw new UnsupportedOperationException(
                                    methode.getName());
                        });
        return new org.bukkit.event.entity.EntityDeathEvent(wesen, quelle,
                new ArrayList<>());
    }

    private static boolean quelleEnthaelt(String datei, String text) {
        try {
            return Files.readString(quelle(datei)).contains(text);
        } catch (java.io.IOException fehler) {
            throw new AssertionError(fehler);
        }
    }

    private static AsyncChatEvent chat(Spielerprobe wer, String text) {
        return new AsyncChatEvent(true, wer.spieler(), new HashSet<>(),
                ChatRenderer.defaultRenderer(), Component.text(text), Component.text(text),
                null);
    }

    private static Path quelle(String datei) {
        Path hier = Path.of("").toAbsolutePath();
        for (Path p = hier; p != null; p = p.getParent()) {
            Path v = p.resolve("src/main/java/de/freimarken/paper").resolve(datei);
            if (Files.isRegularFile(v)) {
                return v;
            }
            Path w = p.resolve("paper/src/main/java/de/freimarken/paper").resolve(datei);
            if (Files.isRegularFile(w)) {
                return w;
            }
        }
        throw new AssertionError(datei + " nicht gefunden ab " + hier);
    }
}
