package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kasse;
import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Logger;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.projectiles.ProjectileSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Kampfmerker und Pferd-Takt [09.12.2026, C17, teil78 2.1]: Wer kaempft, ruft sein Pferd
 * erst nach {@code stall.kampf-sekunden}, die Absage bucht nichts; ein gerufenes Pferd geht
 * selbst heim - ohne Reiter nach {@code stall.leerlauf-minuten}, bei fernem Besitzer sofort.
 */
@DisplayName("C17: Kampfmerker und Pferd-Takt")
class KampfPferdBahnCTest {

    private static final UUID ANNA = Spielerprobe.kennungAus(1702);
    private static final World ALTFURT = Serverprobe.welt("freimarken:altfurt");
    private static final Instant START = Instant.parse("2026-12-09T12:00:00Z");

    private Instant jetzt = START;
    private final Begleiterwache wache = new Begleiterwache(() -> jetzt, () -> 120,
            Logger.getLogger("probe"));
    private final Kampfmerker merker = new Kampfmerker(() -> jetzt,
            () -> this.rufwerte.kampfSekunden());
    private final List<String> mitschrift = new ArrayList<>();
    private Begleiterwache.Rufwerte rufwerte = new Begleiterwache.Rufwerte(50L, 120L,
            List.of("altfurt"), 16, 5, 64, 15);
    private final SpeicherKasse speicher = new SpeicherKasse(1000L);
    private final Kasse kasse = (Kasse) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {Kasse.class}, (eigen, m, a) -> {
                if (m.getName().equals("abbuchen")) {
                    mitschrift.add("abbuchen");
                }
                try {
                    return m.invoke(speicher, a);
                } catch (java.lang.reflect.InvocationTargetException w) {
                    throw w.getCause();
                }
            });

    /** Ein Wesen aus Schnittstellen - nur, was der Merker fragt. */
    @SuppressWarnings("unchecked")
    private static <T extends Entity> T wesen(Class<T> art, UUID kennung, Object schuetze) {
        return (T) Proxy.newProxyInstance(KampfPferdBahnCTest.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> kennung;
                    case "getShooter" -> schuetze;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == a[0];
                    case "toString" -> art.getSimpleName();
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    @Test
    @DisplayName("31qu-40 Beteiligt: Spieler gegen Spieler oder Monster in beide Richtungen,"
            + " ein Pfeil fuer seinen Schuetzen; Tier, Selbsttreffer und Monster unter sich nicht")
    void beteiligte() {
        UUID bert = UUID.randomUUID();
        Player anna = wesen(Player.class, ANNA, null);
        Player b = wesen(Player.class, bert, null);
        Entity zombie = wesen(org.bukkit.entity.Zombie.class, UUID.randomUUID(), null);
        Entity skelett = wesen(org.bukkit.entity.Skeleton.class, UUID.randomUUID(), null);
        Entity schwein = wesen(org.bukkit.entity.Pig.class, UUID.randomUUID(), null);
        Entity pfeilVonAnna = wesen(org.bukkit.entity.Arrow.class, UUID.randomUUID(),
                (ProjectileSource) anna);
        Entity pfeilVomSkelett = wesen(org.bukkit.entity.Arrow.class, UUID.randomUUID(),
                (ProjectileSource) skelett);
        assertEquals(List.of(ANNA, bert), Kampfmerker.beteiligte(anna, b));
        assertEquals(List.of(ANNA), Kampfmerker.beteiligte(anna, zombie));
        assertEquals(List.of(ANNA), Kampfmerker.beteiligte(zombie, anna));
        assertEquals(List.of(ANNA), Kampfmerker.beteiligte(pfeilVonAnna, zombie));
        assertEquals(List.of(ANNA), Kampfmerker.beteiligte(pfeilVomSkelett, anna));
        assertEquals(List.of(), Kampfmerker.beteiligte(anna, schwein), "ein Tier ist kein Kampf");
        assertEquals(List.of(), Kampfmerker.beteiligte(pfeilVonAnna, anna), "Selbsttreffer");
        assertEquals(List.of(), Kampfmerker.beteiligte(skelett, zombie), "ohne Spieler");
    }

    @Test
    @DisplayName("31qu-51 Grenzen [C19]: Geschoss ohne Spieler-Schuetzen, Selbsttreffer und"
            + " Wolf/Eisengolem am Spieler zaehlen nicht; ein Spielerpfeil am Monster schon")
    void grenzen() {
        Player anna = wesen(Player.class, ANNA, null);
        Entity zombie = wesen(org.bukkit.entity.Zombie.class, UUID.randomUUID(), null);
        Entity skelett = wesen(org.bukkit.entity.Skeleton.class, UUID.randomUUID(), null);
        Entity wolf = wesen(org.bukkit.entity.Wolf.class, UUID.randomUUID(), null);
        Entity golem = wesen(org.bukkit.entity.IronGolem.class, UUID.randomUUID(), null);
        ProjectileSource werfer = (ProjectileSource) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {org.bukkit.projectiles.BlockProjectileSource.class},
                (eigen, m, a) -> {
                    throw new UnsupportedOperationException("Werfer." + m.getName());
                });
        Entity pfeilVomWerfer = wesen(org.bukkit.entity.Arrow.class, UUID.randomUUID(), werfer);
        Entity pfeilOhneSchuetzen = wesen(org.bukkit.entity.Arrow.class, UUID.randomUUID(), null);
        Entity pfeilVomSkelett = wesen(org.bukkit.entity.Arrow.class, UUID.randomUUID(),
                (ProjectileSource) skelett);
        Entity pfeilVonAnna = wesen(org.bukkit.entity.Arrow.class, UUID.randomUUID(),
                (ProjectileSource) anna);
        assertEquals(List.of(), Kampfmerker.beteiligte(pfeilVomWerfer, anna), "Werfer");
        assertEquals(List.of(), Kampfmerker.beteiligte(pfeilOhneSchuetzen, anna), "ohne Schuetzen");
        assertEquals(List.of(), Kampfmerker.beteiligte(pfeilVomSkelett, zombie),
                "Monster-Schuetze am Monster");
        assertEquals(List.of(), Kampfmerker.beteiligte(anna, anna), "Selbsttreffer direkt");
        assertEquals(List.of(), Kampfmerker.beteiligte(pfeilVonAnna, anna), "Selbsttreffer Pfeil");
        // Grenze [C19, festgelegt]: Wolf und Eisengolem sind keine Gegner - in beide Richtungen.
        assertEquals(List.of(), Kampfmerker.beteiligte(wolf, anna), "Wolf am Spieler");
        assertEquals(List.of(), Kampfmerker.beteiligte(golem, anna), "Eisengolem am Spieler");
        assertEquals(List.of(), Kampfmerker.beteiligte(anna, wolf), "Spieler am Wolf");
        assertEquals(List.of(), Kampfmerker.beteiligte(anna, golem), "Spieler am Eisengolem");
        // Gegenrichtung: derselbe Pfeil mit Spieler-Schuetzen am Monster zaehlt.
        assertEquals(List.of(ANNA), Kampfmerker.beteiligte(pfeilVonAnna, zombie));
    }

    @Test
    @DisplayName("31qu-66 [C22] Spieler-Wolf und Eisengolem: Annas zahmer Wolf am Monster, das"
            + " Monster am Wolf, der Wolf an Bert, Golem am Monster - niemand kaempft; Annas"
            + " eigener Treffer am Monster schon")
    void spielerWolfZaehltNicht() {
        UUID bert = UUID.randomUUID();
        Player anna = wesen(Player.class, ANNA, null);
        Player b = wesen(Player.class, bert, null);
        Entity zombie = wesen(org.bukkit.entity.Zombie.class, UUID.randomUUID(), null);
        Entity golem = wesen(org.bukkit.entity.IronGolem.class, UUID.randomUUID(), null);
        UUID wolfKennung = UUID.randomUUID();
        // Der Wolf gehoert Anna und sagt es auch - zaehlte der Merker den Besitzer mit, kaeme
        // Anna in die Liste.
        Entity wolf = (Entity) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {org.bukkit.entity.Wolf.class},
                (eigen, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> wolfKennung;
                    case "isTamed" -> true;
                    case "getOwner" -> anna;
                    case "getOwnerUniqueId" -> ANNA;
                    case "hashCode" -> wolfKennung.hashCode();
                    case "equals" -> eigen == a[0];
                    case "toString" -> "Wolf";
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        assertEquals(List.of(), Kampfmerker.beteiligte(wolf, zombie), "Annas Wolf am Monster");
        assertEquals(List.of(), Kampfmerker.beteiligte(zombie, wolf), "Monster an Annas Wolf");
        assertEquals(List.of(), Kampfmerker.beteiligte(wolf, b), "Annas Wolf an Bert");
        assertEquals(List.of(), Kampfmerker.beteiligte(b, wolf), "Bert an Annas Wolf");
        assertEquals(List.of(), Kampfmerker.beteiligte(golem, zombie), "Golem am Monster");
        assertEquals(List.of(), Kampfmerker.beteiligte(golem, b), "Golem an Bert");
        // Gegenrichtung: Annas eigener Hieb am Monster zaehlt nur fuer sie.
        assertEquals(List.of(ANNA), Kampfmerker.beteiligte(anna, zombie));
    }

    private Spielerprobe anna() {
        Map<String, Function<Object[], Object>> eigene = new HashMap<>();
        eigene.put("isInWater", w -> false);
        return new Spielerprobe("Anna", ANNA).inWelt(ALTFURT)
                .anOrt(new Location(ALTFURT, 0.5, -60.0, 0.5)).imModus(GameMode.SURVIVAL)
                .mitAntworten(eigene);
    }

    private void rufAn() {
        wache.gibRuf(new Begleiterwache.Rufanschluss(
                wer -> Optional.of(Pferdestand.neu(ANNA, "white", "none", START)),
                () -> Pferdewerte.VORGABE, () -> rufwerte, n -> "freimarken:" + n,
                wer -> false, kasse, new Speicherzug(), (spieler, ausstattung) -> {
                    mitschrift.add("erscheine");
                    return null;
                }));
        wache.gibKampf(merker);
    }

    @Test
    @DisplayName("31qu-41 Im Kampf: Rufen abgewiesen VOR Abklingzeit und Kasse, nichts gebucht,"
            + " Abklingzeit unberuehrt; nach der Frist frei; kampf-sekunden 0 sperrt nie;"
            + " Gehen und Wiederkommen in der Frist bleibt KAMPF [C18]")
    void kampfSperrtRufen() {
        rufAn();
        Player spieler = anna().spieler();
        merker.merke(ANNA, START);
        jetzt = START.plusSeconds(5);
        Begleiterwache.Rufantwort a = wache.rufe(spieler);
        assertEquals(Begleiterwache.Rufbescheid.KAMPF, a.bescheid());
        assertEquals(Duration.ofSeconds(10), a.warten());
        assertEquals(List.of(), mitschrift, "nichts erschienen, nichts gebucht");
        assertEquals(1000L, speicher.guthaben(ANNA));
        assertTrue(wache.wartezeit(ANNA).isEmpty(), "die Abklingzeit bleibt unberuehrt");
        assertTrue(merker.imKampf(ANNA, jetzt, 15));

        jetzt = START.plusSeconds(15);
        assertEquals(Begleiterwache.Rufbescheid.KEIN_PLATZ, wache.rufe(spieler).bescheid(),
                "nach der Frist geht der Ruf bis zum Erscheinen");
        assertEquals(List.of("erscheine"), mitschrift);

        merker.merke(ANNA, jetzt);
        rufwerte = new Begleiterwache.Rufwerte(50L, 120L, List.of("altfurt"), 16, 5, 64, 0);
        assertEquals(Begleiterwache.Rufbescheid.KEIN_PLATZ, wache.rufe(spieler).bescheid(),
                "kampf-sekunden 0: nie gesperrt");
        assertFalse(merker.imKampf(ANNA, jetzt, 0));

        // [C18, Pruefer 17] Gehen und Wiederkommen in der Frist: weiter KAMPF.
        rufwerte = new Begleiterwache.Rufwerte(50L, 120L, List.of("altfurt"), 16, 5, 64, 15);
        Instant treffer = jetzt;
        merker.merke(ANNA, treffer);
        jetzt = treffer.plusSeconds(5);
        geht(spieler);
        assertEquals(1, merker.anzahl(), "der laufende Kampf bleibt beim Gehen stehen");
        Begleiterwache.Rufantwort wieder = wache.rufe(anna().spieler());
        assertEquals(Begleiterwache.Rufbescheid.KAMPF, wieder.bescheid(),
                "Neuanmelden hebt die Kampfsperre nicht auf");
        assertEquals(Duration.ofSeconds(10), wieder.warten());
        // Abgelaufen: das Gehen raeumt; Frist 0 sperrt nie, dann faellt alles.
        jetzt = treffer.plusSeconds(15);
        geht(spieler);
        assertEquals(0, merker.anzahl(), "abgelaufen: beim Gehen geraeumt");
        merker.merke(ANNA, jetzt);
        rufwerte = new Begleiterwache.Rufwerte(50L, 120L, List.of("altfurt"), 16, 5, 64, 0);
        geht(spieler);
        assertEquals(0, merker.anzahl(), "kampf-sekunden 0: beim Gehen geraeumt");
    }

    /**
     * Ein gerufenes Pferd: Ort und Reiter zum Umstellen, zaehlt remove. Ungueltig [C18]
     * wirft jede Frage an die Welt - der Takt darf sie dann nicht mehr stellen.
     */
    private static final class Pferd {
        Location ort;
        final List<Entity> reiter = new ArrayList<>();
        int entfernt;
        boolean gueltig = true;
        final Entity wesen;

        Pferd(Location wo) {
            ort = wo;
            UUID kennung = UUID.randomUUID();
            wesen = (Entity) Proxy.newProxyInstance(KampfPferdBahnCTest.class.getClassLoader(),
                    new Class<?>[] {org.bukkit.entity.Horse.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "getUniqueId" -> kennung;
                        case "getLocation", "getPassengers", "getWorld", "teleport" -> {
                            if (!gueltig) {
                                throw new IllegalStateException("Welt gefragt: " + m.getName());
                            }
                            yield switch (m.getName()) {
                                case "getLocation" -> ort.clone();
                                case "getPassengers" -> List.copyOf(reiter);
                                case "getWorld" -> ort.getWorld();
                                default -> true;
                            };
                        }
                        case "isValid" -> gueltig && entfernt == 0;
                        case "remove" -> {
                            entfernt++;
                            yield null;
                        }
                        case "hashCode" -> kennung.hashCode();
                        case "equals" -> eigen == a[0];
                        case "toString" -> "Pferd";
                        default -> throw new UnsupportedOperationException("Horse." + m.getName());
                    });
        }
    }

    private final Map<UUID, Player> da = new HashMap<>();

    private Pferd gerufen() {
        wache.gibHaustier(new Begleiterwache.Tieranschluss(wer -> Optional.empty(), da::get,
                (wer, tier, ausstattung) -> null, was -> { }, () -> 16));
        rufAn();
        da.put(ANNA, anna().spieler());
        Pferd p = new Pferd(new Location(ALTFURT, 3.5, -60.0, 0.5));
        wache.trageEin(ANNA, p.wesen, Begleiterwache.marke(ANNA, wache.neueGeneration()));
        return p;
    }

    @Test
    @DisplayName("31qu-42 Pferd ohne Reiter nach leerlauf-minuten heim, mit Reiter nicht;"
            + " 0 = nie")
    void leerlauf() {
        Pferd p = gerufen();
        wache.tierTakt();
        jetzt = START.plus(Duration.ofMinutes(5)).minusSeconds(1);
        wache.tierTakt();
        assertEquals(0, p.entfernt, "noch nicht");
        jetzt = START.plus(Duration.ofMinutes(5));
        wache.tierTakt();
        assertEquals(1, p.entfernt, "nach der Frist heim");
        assertEquals(0, wache.anzahlAktiv());

        jetzt = START;
        Pferd q = gerufen();
        q.reiter.add(da.get(ANNA));
        wache.tierTakt();
        jetzt = START.plus(Duration.ofMinutes(30));
        wache.tierTakt();
        assertEquals(0, q.entfernt, "mit Reiter bleibt es");
        q.reiter.clear();
        wache.tierTakt();
        jetzt = jetzt.plus(Duration.ofMinutes(4));
        wache.tierTakt();
        assertEquals(0, q.entfernt, "die Frist beginnt erst ohne Reiter");
        jetzt = jetzt.plus(Duration.ofMinutes(1));
        wache.tierTakt();
        assertEquals(1, q.entfernt);

        jetzt = START;
        rufwerte = new Begleiterwache.Rufwerte(50L, 120L, List.of("altfurt"), 16, 0, 64, 15);
        Pferd r = gerufen();
        wache.tierTakt();
        jetzt = START.plus(Duration.ofHours(5));
        wache.tierTakt();
        assertEquals(0, r.entfernt, "leerlauf-minuten 0: nie");
    }

    @Test
    @DisplayName("31qu-43 Besitzer weiter als abstand-bloecke, in fremder Welt oder fort ->"
            + " Pferd heim")
    void fern() {
        Pferd p = gerufen();
        p.ort = new Location(ALTFURT, 64.5, -60.0, 0.5);
        wache.tierTakt();
        assertEquals(0, p.entfernt, "genau 64 Bloecke: bleibt");
        p.ort = new Location(ALTFURT, 65.0, -60.0, 0.5);
        wache.tierTakt();
        assertEquals(1, p.entfernt, "weiter: heim");

        Pferd q = gerufen();
        q.ort = new Location(Serverprobe.welt("freimarken:kornmark"), 0.5, -60.0, 0.5);
        wache.tierTakt();
        assertEquals(1, q.entfernt, "fremde Welt");

        Pferd r = gerufen();
        da.remove(ANNA);
        wache.tierTakt();
        assertEquals(1, r.entfernt, "Besitzer fort");
    }

    @Test
    @DisplayName("31qu-46 Ungueltiges Pferd im Takt: Karte und Leerlauf-Merke geraeumt, kein"
            + " Wurf, keine Frage an die Welt, Folgetakt still; FERN raeumt die Merke ebenso")
    void ungueltig() {
        Pferd p = gerufen();
        wache.tierTakt();
        assertEquals(1, wache.leerlaufMerken(), "ohne Reiter: die Merke steht");
        p.gueltig = false;
        wache.tierTakt();
        assertEquals(0, wache.anzahlAktiv(), "Karte leer");
        assertEquals(0, wache.leerlaufMerken(), "Merke faellt mit");
        assertEquals(1, p.entfernt, "heim ueber heim");
        jetzt = START.plus(Duration.ofHours(1));
        wache.tierTakt();
        assertEquals(1, p.entfernt, "Folgetakt: kein zweites heim");
        assertTrue(wache.wartezeit(ANNA).isEmpty(), "keine Abklingzeit wie nach dem Tod");

        jetzt = START;
        Pferd q = gerufen();
        wache.tierTakt();
        assertEquals(1, wache.leerlaufMerken());
        q.ort = new Location(ALTFURT, 80.5, -60.0, 0.5);
        wache.tierTakt();
        assertEquals(1, q.entfernt, "fern: heim");
        assertEquals(0, wache.leerlaufMerken(), "FERN: die Merke faellt mit");
    }

    @Test
    @DisplayName("31qu-44 Datei: drei stall-Werte mit Bereich, Klage und Vorgabe, je eine"
            + " Neuladezeile; die ausgelieferte config traegt die Vorgabe")
    void datei() throws Exception {
        var gut = new org.bukkit.configuration.file.YamlConfiguration();
        gut.loadFromString("""
                stall:
                  leerlauf-minuten: 0
                  abstand-bloecke: 256
                  kampf-sekunden: 120
                """);
        Stallliste.Ergebnis e = Stallliste.ausKonfiguration(gut);
        assertEquals(List.of(0, 256, 120), List.of(e.ruf().leerlaufMinuten(),
                e.ruf().abstandBloecke(), e.ruf().kampfSekunden()));
        for (String falsch : List.of("61", "-1", "x")) {
            var schlecht = new org.bukkit.configuration.file.YamlConfiguration();
            schlecht.loadFromString("""
                    stall:
                      leerlauf-minuten: %s
                      abstand-bloecke: %s
                      kampf-sekunden: %s
                    """.formatted(falsch, falsch.equals("61") ? "15" : falsch,
                    falsch.equals("61") ? "121" : falsch));
            Stallliste.Ergebnis k = Stallliste.ausKonfiguration(schlecht);
            assertEquals(List.of(5, 64, 15), List.of(k.ruf().leerlaufMinuten(),
                    k.ruf().abstandBloecke(), k.ruf().kampfSekunden()), falsch);
            String alle = String.join("\n", k.klagen());
            assertTrue(alle.contains("stall.leerlauf-minuten")
                    && alle.contains("stall.abstand-bloecke")
                    && alle.contains("stall.kampf-sekunden"), alle);
        }
        Begleiterwache.Rufwerte v = Begleiterwache.Rufwerte.VORGABE;
        assertEquals(List.of(5, 64, 15), List.of(v.leerlaufMinuten(), v.abstandBloecke(),
                v.kampfSekunden()));
        assertEquals(List.of("Neu geladen: stall.leerlauf-minuten 5 -> 0.",
                "Neu geladen: stall.abstand-bloecke 64 -> 256.",
                "Neu geladen: stall.kampf-sekunden 15 -> 120."),
                Stallliste.aenderungen(v, new Begleiterwache.Rufwerte(v.preis(),
                        v.abklingzeitSekunden(), v.welten(), v.haustierAbstand(), 0, 256, 120)));
    }

    @Test
    @DisplayName("31qu-45 Tafel: Kampfmerker gebaut, gemeldet, angeschlossen; rufe fragt ihn"
            + " vor Abklingzeit und Kasse; der Pferd-Takt laeuft im tierTakt, heim nur ueber heim;"
            + " die Gueltigkeitsfrage zuerst; Gehen raeumt nur Abgelaufenes")
    void tafel() throws Exception {
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        String wache = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Begleiterwache.java"));
        int bau = plugin.indexOf("new Kampfmerker(uhr::instant,");
        assertEquals(1, zaehle(plugin, "new Kampfmerker("));
        assertTrue(bau > 0 && plugin.indexOf("() -> rufwerte.kampfSekunden());", bau)
                == plugin.indexOf(";", bau) - "() -> rufwerte.kampfSekunden())".length(),
                "die Frist kommt live aus den Rufwerten");
        assertEquals(1, zaehle(plugin, "registerEvents(kampfmerker, this)"));
        assertEquals(1, zaehle(plugin, "begleiterwache.gibKampf(kampfmerker)"));
        int rufe = wache.indexOf("Rufantwort rufe(Player spieler) {");
        int frage = wache.indexOf("merker.rest(wer, uhr.get(), w.kampfSekunden())", rufe);
        int abkling = wache.indexOf("wartezeit(wer);", rufe);
        int kasse = wache.indexOf("a.kasse()", rufe);
        assertTrue(rufe > 0 && frage > rufe && frage < abkling && frage < kasse,
                "die Kampffrage steht vor Abklingzeit und Kasse");
        int takt = wache.indexOf("void tierTakt() {");
        String taktRumpf = wache.substring(takt, wache.indexOf("private void pferdTakt(", takt));
        assertEquals(1, zaehle(taktRumpf, "pferdTakt(a);"), "ein Takt, kein zweiter Timer");
        int pferd = wache.indexOf("private void pferdTakt(");
        String pferdRumpf = wache.substring(pferd, wache.indexOf("static String marke(", pferd));
        assertEquals(0, zaehle(pferdRumpf, ".remove()"), "heim nur ueber heim");
        assertEquals(4, zaehle(pferdRumpf, "heim(wer, Grund."));
        // [C18] Die Gueltigkeitsfrage EINMAL, zuerst in der Schleife - vor jeder Weltfrage.
        assertEquals(1, zaehle(pferdRumpf, ".isValid()"));
        int gueltig = pferdRumpf.indexOf("if (!pferd.isValid()) {");
        assertTrue(gueltig > 0 && gueltig < pferdRumpf.indexOf("a.spielerVon()")
                && gueltig < pferdRumpf.indexOf("pferd.getLocation()"), "zuerst gefragt");
        assertEquals(1, zaehle(plugin, "tierwache::tierTakt"));
        // Der Zuhoerer verbindet Ereignis und Merke - beteiligte(Taeter, Opfer), dann merke.
        String merkerText = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Kampfmerker.java"));
        int schaden = merkerText.indexOf("public void beimSchaden(");
        String schadenRumpf = merkerText.substring(schaden,
                merkerText.indexOf("@EventHandler", schaden));
        assertTrue(schadenRumpf.contains(
                "beteiligte(ereignis.getDamager(), ereignis.getEntity())")
                && schadenRumpf.contains("merke(wer, jetzt);"), schadenRumpf);
        // [C18] Gehen vergisst den laufenden Kampf NICHT - ueber das Ereignis zugestellt.
        merker.merke(ANNA, jetzt);
        geht(anna().spieler());
        assertTrue(merker.imKampf(ANNA, jetzt, 15), "Gehen in der Frist: weiter im Kampf");
        int gehen = merkerText.indexOf("public void beimGehen(");
        assertTrue(gehen > 0 && merkerText.indexOf("raeume(uhr.get());", gehen) > gehen,
                "Gehen raeumt nur Abgelaufenes");
    }

    /** Er geht - ueber das Ereignis zugestellt, wie der Server es tut. */
    private void geht(Player spieler) {
        LeihrennenTest.zustellen(new org.bukkit.event.player.PlayerQuitEvent(spieler,
                net.kyori.adventure.text.Component.empty(),
                org.bukkit.event.player.PlayerQuitEvent.QuitReason.DISCONNECTED), merker);
    }

    private static int zaehle(String text, String muster) {
        int n = 0;
        for (int i = text.indexOf(muster); i >= 0; i = text.indexOf(muster, i + 1)) {
            n++;
        }
        return n;
    }
}
