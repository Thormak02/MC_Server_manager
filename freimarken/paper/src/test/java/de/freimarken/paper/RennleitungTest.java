package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Regattabuch;
import de.freimarken.kern.Rennbuch;
import de.freimarken.kern.Rennplan;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Rennverzeichnis;
import de.freimarken.kern.Rennwerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherRennen;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Rennleitung beim Startsignal des geplanten Bootsrennens und die Abkuerzungen beim Lauf
 * - mit einer Werft, die Boote nur vorgibt, und einer Uhr, die die Probe stellt.
 */
@DisplayName("Die Rennleitung")
class RennleitungTest {

    /** Samstag 18:00 UTC - das Startsignal. */
    private static final Instant START = Instant.parse("2026-12-05T18:00:00Z");

    private static final Instant ANMELDUNG = Instant.parse("2026-12-05T17:45:00Z");

    private static final Rennwerte WERTE = new Rennwerte(Map.of(
            Rennstrecke.Art.BOOT, new Rennwerte.Paar(new Rennwerte.Belohnung(0L),
                    new Rennwerte.Belohnung(0L)),
            Rennstrecke.Art.LAUF, new Rennwerte.Paar(new Rennwerte.Belohnung(0L),
                    new Rennwerte.Belohnung(0L)),
            Rennstrecke.Art.PFERD, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.PFERD),
            Rennstrecke.Art.FLUG, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.FLUG),
            Rennstrecke.Art.SCHIESSEN, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.SCHIESSEN)), Map.of(), Rennwerte.VORGABE_LIMIT);

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    /** Eine Uhr, die die Probe stellt. */
    private static final class Stelluhr extends Clock {
        Instant jetzt = ANMELDUNG;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }

    /** Ein Rennen mit allem, was die Probe beobachtet. */
    private final class Aufbau {
        final Stelluhr uhr = new Stelluhr();
        final AtomicLong millis = new AtomicLong();
        final Map<UUID, Player> da = new HashMap<>();
        final SpeicherKasse kasse = new SpeicherKasse(0L);
        final World welt = Serverprobe.welt("freimarken:altfurt");
        final Set<UUID> ohneBoot = new HashSet<>();
        final List<BooleanSupplier> anLand = new ArrayList<>();
        final Regattabuch regatten;
        final Rennleitung leitung;

        Aufbau(int mindestens) {
            SpeicherRennen ablage = new SpeicherRennen();
            Rennverzeichnis verzeichnis = Rennverzeichnis.ausStrecken(List.of(regatta(),
                    RennBefehlTest.turm()));
            Rennbuch buch = new Rennbuch(ablage, verzeichnis, WERTE, kasse,
                    new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE, new Speicherzug(),
                    () -> ZoneOffset.UTC, uhr);
            regatten = new Regattabuch(ablage, verzeichnis, new Rennplan(true, "regatta",
                    Set.of(DayOfWeek.SATURDAY), LocalTime.of(18, 0), 30, 100L, 0L,
                    List.of(100), mindestens, 5, 10, 0), kasse, new Speicherzug(),
                    () -> ZoneOffset.UTC, uhr);
            leitung = new Rennleitung(buch, regatten, welt, Sprachprobe.spracheAusDemJar(),
                    new Rennleitung.Werft() {
                        @Override
                        public Boat setze(World wo, Rennstrecke.Punkt platz, Player fahrer) {
                            return ohneBoot.contains(fahrer.getUniqueId()) ? null : boot();
                        }

                        @Override
                        public boolean belegt(World wo, Rennstrecke.Punkt platz) {
                            return false;
                        }

                        @Override
                        public void anLand(Player fahrer, World wo, Rennstrecke strecke,
                                           BooleanSupplier nochFrei) {
                            anLand.add(nochFrei);
                        }
                    }, (schlag, abstand) -> () -> { }, millis::get, uhr, (wer, klang) -> { },
                    block -> false, da::get, da::values, wer -> "Name",
                    new java.util.Random(1L), Logger.getLogger("RennleitungTest"));
        }

        Spielerprobe spieler(String name, int nummer, List<Component> las,
                             Map<String, Function<Object[], Object>> anders) {
            Map<String, Function<Object[], Object>> antworten = new HashMap<>(Map.of(
                    "isFlying", w -> false, "isGliding", w -> false,
                    "isInsideVehicle", w -> false, "isRiptiding", w -> false,
                    "isInWater", w -> false, "isDead", w -> false));
            antworten.putAll(anders);
            Spielerprobe probe = new Spielerprobe(name, Spielerprobe.kennungAus(nummer),
                    RennBefehle.RECHT).schreibtNach(las).inWelt(welt)
                    .mitAntworten(antworten).anOrt(new Location(welt, 20.5, -57, 160.5));
            da.put(probe.kennung(), probe.spieler());
            kasse.gutschreiben(probe.kennung(), 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
            return probe;
        }

        /** Meldet an, stellt die Uhr auf das Startsignal und laesst die Leitung schlagen. */
        void startsignal(Spielerprobe... angemeldet) {
            for (Spielerprobe probe : angemeldet) {
                assertEquals(Regattabuch.Bescheid.ANGEMELDET,
                        regatten.meldeAn(probe.kennung()).bescheid());
            }
            leitung.bereite(regatten.aktuell(uhr.instant()).orElseThrow());
            uhr.jetzt = START;
            leitung.schlag();
        }
    }

    static Rennstrecke regatta() {
        return new Rennstrecke("regatta", Rennstrecke.Art.BOOT, "Regatta im Hafen",
                new Quader(10, -59, 158, 32, -54, 180),
                List.of(new Rennstrecke.Punkt(31, -57, 162, 0f),
                        new Rennstrecke.Punkt(27, -57, 162, 0f)),
                List.of(Rennstrecke.Tor.boot(new Quader(91, -59, 200, 93, -54, 212))),
                new Quader(33, -59, 166, 35, -54, 178), OptionalInt.empty());
    }

    private static Boat boot() {
        UUID kennung = UUID.randomUUID();
        return (Boat) Proxy.newProxyInstance(Boat.class.getClassLoader(),
                new Class<?>[] {Boat.class}, (eigen, methode, werte) -> switch (
                        methode.getName()) {
                    case "getUniqueId" -> kennung;
                    case "remove" -> null;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == werte[0];
                    case "toString" -> "Bootprobe";
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    private static List<String> text(List<Component> zeilen) {
        return zeilen.stream().map(Sprachprobe::nurText).toList();
    }

    @Test
    @DisplayName("1 - wer im Zeitfahren war und ins Regattaboot kommt, wird NICHT an Land geholt")
    void anLandNurOhneNeueFahrt() {
        Aufbau a = new Aufbau(1);
        List<Component> las = new ArrayList<>();
        Spielerprobe anna = a.spieler("Anna", 1, las, Map.of());
        a.leitung.starte(anna.spieler(), "regatta");
        assertTrue(a.leitung.faehrt(anna.kennung()));

        a.startsignal(anna);

        assertTrue(a.leitung.faehrt(anna.kennung()), "sie sitzt im Regattaboot");
        assertEquals(1, a.anLand.size(), "das Zeitfahren endete und wollte sie an Land holen");
        assertFalse(a.anLand.getFirst().getAsBoolean(),
                "der verzoegerte Teleport risse sie aus dem Rennen - er muss ausbleiben");
        assertEquals(400L, a.kasse.guthaben(anna.kennung()), "ihr Startgeld liegt im Topf");
    }

    @Test
    @DisplayName("2 - wer kein Boot bekommt, bekommt sein Geld; zu wenige im Boot sagen ab")
    void keinBootUndZuWenige() {
        Aufbau a = new Aufbau(2);
        List<Component> annaLas = new ArrayList<>();
        List<Component> bertLas = new ArrayList<>();
        Spielerprobe anna = a.spieler("Anna", 1, annaLas, Map.of());
        Spielerprobe bert = a.spieler("Bert", 2, bertLas, Map.of());
        a.ohneBoot.add(bert.kennung());

        a.startsignal(anna, bert);

        assertTrue(text(bertLas).contains("Fuer dich war beim Start kein Boot frei - du faehrst"
                + " nicht mit. Dein Startgeld ist zurueck: 100 Mark"), text(bertLas).toString());
        assertEquals(500L, a.kasse.guthaben(bert.kennung()));
        assertEquals(500L, a.kasse.guthaben(anna.kennung()),
                "nur einer sass im Boot - das Rennen faellt aus, Anna bekommt ihr Geld zurueck");
        assertFalse(a.leitung.faehrt(anna.kennung()));
        assertEquals(1, a.anLand.size(), "Anna kommt aus dem Boot an Land");
        assertTrue(text(annaLas).contains("Das Bootsrennen auf Regatta im Hafen faellt aus - es"
                + " braucht mindestens 2 Starter. Jedes Startgeld ist zurueck."),
                text(annaLas).toString());
    }

    @Test
    @DisplayName("3 - faellt das Rennen aus, faehrt der Zeitfahrer auf der Strecke weiter")
    void zeitfahrerBleibtBeiAusfall() {
        Aufbau a = new Aufbau(2);
        Spielerprobe anna = a.spieler("Anna", 1, new ArrayList<>(), Map.of());
        Spielerprobe bert = a.spieler("Bert", 2, new ArrayList<>(), Map.of());
        a.leitung.starte(bert.spieler(), "regatta");

        a.startsignal(anna);

        assertTrue(a.leitung.faehrt(bert.kennung()), "das Rennen fiel aus - Bert faehrt weiter");
        assertEquals(500L, a.kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("4 - Dreizack-Sog und Gleiten beim Lauf brechen ab, bevor ein Tor zaehlt")
    void abkuerzungen() {
        Aufbau a = new Aufbau(1);
        List<Component> las = new ArrayList<>();
        boolean[] sog = {false};
        Spielerprobe anna = a.spieler("Anna", 1, las, Map.of("isRiptiding", w -> sog[0]));
        anna.anOrt(new Location(a.welt, 152.5, -60, 22.5));
        a.leitung.starte(anna.spieler(), "turm");
        las.clear();
        sog[0] = true;

        a.leitung.beimSchritt(new PlayerMoveEvent(anna.spieler(),
                new Location(a.welt, 159.5, -54, 21.5), new Location(a.welt, 160.5, -54, 21.5)));

        assertFalse(a.leitung.faehrt(anna.kennung()));
        assertEquals(List.of("Gauklerturm: Dreizack-Sog und Windladungen gelten nicht - der Lauf"
                + " ist vorbei."), text(las));

        las.clear();
        Spielerprobe bert = a.spieler("Bert", 2, las, Map.of("isGliding", w -> true));
        bert.anOrt(new Location(a.welt, 152.5, -60, 22.5));
        // Gleitend startet niemand - darum erst nach dem Start gleiten lassen.
        Spielerprobe carl = a.spieler("Carl", 3, las, Map.of());
        carl.anOrt(new Location(a.welt, 152.5, -60, 22.5));
        a.leitung.starte(carl.spieler(), "turm");
        las.clear();
        a.leitung.brecheLaufAb(carl.spieler(), Rennleitung.Abbruch.SCHWUNG);

        assertFalse(a.leitung.faehrt(carl.kennung()), "eine Windladung bricht ab");
        assertEquals(List.of("Gauklerturm: Dreizack-Sog und Windladungen gelten nicht - der Lauf"
                + " ist vorbei."), text(las));
        assertTrue(text(new ArrayList<>(a.leitung.starte(bert.spieler(), "turm")))
                .getFirst().startsWith("Zum Start stehst du auf eigenen Fuessen"));
    }
}
