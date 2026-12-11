package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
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
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /rennen} durch den echten Befehlsbaum, und ein ganzer Lauf durch die Rennleitung -
 * vom Start ueber die Kontrollpunkte ins Ziel.
 *
 * <p>Die teuerste Zusage: <b>Das erste Ziel zahlt einmal</b>, und das Zuruecksetzen gehoert
 * nur dem, der {@code freimarken.rennen.verwalten} hat.
 */
@DisplayName("/rennen")
class RennBefehlTest {

    /** Samstag, 17:40 UTC - die Anmeldung zum Bootsrennen um 18:00 ist offen. */
    private static final Instant JETZT = Instant.parse("2026-12-05T17:40:00Z");

    private static final UUID BERT = Spielerprobe.kennungAus(2);

    private static final Rennwerte WERTE = new Rennwerte(Map.of(
            Rennstrecke.Art.BOOT, new Rennwerte.Paar(new Rennwerte.Belohnung(11L),
                    new Rennwerte.Belohnung(0L)),
            Rennstrecke.Art.LAUF, new Rennwerte.Paar(new Rennwerte.Belohnung(22L),
                    new Rennwerte.Belohnung(0L)),
            Rennstrecke.Art.PFERD, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.PFERD),
            Rennstrecke.Art.FLUG, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.FLUG),
            Rennstrecke.Art.SCHIESSEN, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.SCHIESSEN)), Map.of(), Rennwerte.VORGABE_LIMIT);

    private static final Rennplan PLAN = new Rennplan(true, "regatta",
            Set.of(DayOfWeek.SATURDAY), LocalTime.of(18, 0), 30, 100L, 0L, List.of(100), 1,
            5, 10, 0);

    static Rennstrecke turm() {
        return new Rennstrecke("turm", Rennstrecke.Art.LAUF, "Gauklerturm",
                new Quader(150, -60, 20, 154, -58, 24), List.of(),
                List.of(Rennstrecke.Tor.lauf(new Quader(160, -55, 20, 162, -52, 22),
                                new Rennstrecke.Punkt(161, -55, 21, 90f), 1),
                        Rennstrecke.Tor.lauf(new Quader(170, -50, 20, 172, -47, 22),
                                new Rennstrecke.Punkt(171, -50, 21, 90f), 2)),
                new Quader(180, -40, 40, 182, -37, 42), OptionalInt.of(-61));
    }

    static Rennstrecke regatta() {
        return new Rennstrecke("regatta", Rennstrecke.Art.BOOT, "Regatta im Hafen",
                new Quader(10, -58, 158, 32, -55, 163),
                List.of(new Rennstrecke.Punkt(12, -58, 162, 90f)),
                List.of(Rennstrecke.Tor.boot(new Quader(40, -59, 150, 40, -55, 156))),
                new Quader(33, -59, 165, 35, -54, 179), OptionalInt.empty());
    }

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private final AtomicLong millis = new AtomicLong();
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<Component> annaLas = new ArrayList<>();
    private final List<Component> teamlerLas = new ArrayList<>();
    private World welt;
    private SpeicherRennen ablage;
    private SpeicherKasse kasse;
    private Rennbuch buch;
    private Rennleitung leitung;
    private Spielerprobe anna;
    private Spielerprobe teamler;
    private Befehlsprobe probe;

    @BeforeEach
    void aufbauen() {
        baue(WERTE);
    }

    /** Baut Buch, Leitung und Befehl mit diesen Werten - auch mit Startgeld [07.12.2026]. */
    private void baue(Rennwerte rennwerte) {
        welt = Serverprobe.welt("freimarken:altfurt");
        ablage = new SpeicherRennen();
        kasse = new SpeicherKasse(0L);
        Rennverzeichnis verzeichnis = Rennverzeichnis.ausStrecken(List.of(regatta(), turm()));
        Clock uhr = Clock.fixed(JETZT, ZoneOffset.UTC);
        buch = new Rennbuch(ablage, verzeichnis, rennwerte, kasse, new SpeicherKosmetik(),
                () -> Kosmetikwerte.VORGABE, new Speicherzug(), () -> ZoneOffset.UTC, uhr);
        Regattabuch regatten = new Regattabuch(ablage, verzeichnis, PLAN, kasse,
                new Speicherzug(), () -> ZoneOffset.UTC, uhr);
        annaLas.clear();
        teamlerLas.clear();
        Map<String, Function<Object[], Object>> amBoden = Map.of(
                "isFlying", werte -> false, "isGliding", werte -> false,
                "isInsideVehicle", werte -> false);
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1), RennBefehle.RECHT)
                .schreibtNach(annaLas).inWelt(welt).mitAntworten(amBoden)
                .anOrt(new Location(welt, 152.5, -60, 22.5));
        teamler = new Spielerprobe("Tea", Spielerprobe.kennungAus(3), RennBefehle.RECHT,
                RennBefehle.RECHT_VERWALTEN).schreibtNach(teamlerLas);
        da.clear();
        da.put(anna.kennung(), anna.spieler());
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Blocktext.Namensgeber namen = wer -> wer.equals(BERT) ? "Bert"
                : wer.equals(anna.kennung()) ? "Anna" : "Tea";
        leitung = new Rennleitung(buch, regatten, welt, sprache, new Rennleitung.Werft() {
            @Override
            public org.bukkit.entity.Boat setze(World wo, Rennstrecke.Punkt platz,
                                                Player fahrer) {
                return null;
            }

            @Override
            public boolean belegt(World wo, Rennstrecke.Punkt platz) {
                return false;
            }

            @Override
            public void anLand(Player fahrer, World wo, Rennstrecke strecke,
                               java.util.function.BooleanSupplier nochFrei) {
                throw new AssertionError("ein Lauf kommt nie aus dem Boot an Land");
            }
        }, (schlag, abstand) -> () -> { }, millis::get, uhr, (wer, klang) -> { },
                block -> false, da::get, da::values, namen, new java.util.Random(1L),
                Logger.getLogger("RennBefehlTest"));
        probe = new Befehlsprobe(List.of(new RennBefehle(buch, regatten, leitung, sprache, uhr,
                namen, name -> name.equalsIgnoreCase("Bert") ? BERT : null,
                Logger.getLogger("RennBefehlTest")).rennen()));
    }

    private static List<String> text(List<Component> zeilen) {
        return zeilen.stream().map(Sprachprobe::nurText).toList();
    }

    private Location bei(double x, double y, double z) {
        return new Location(welt, x, y, z);
    }

    /** Ein ganzer Lauf: raus aus dem Start, zwei Kontrollpunkte, ins Ziel. */
    private void laufe(long startMs, long zielMs) {
        millis.set(startMs);
        leitung.schritt(anna.kennung(), bei(152.5, -60, 22.5), bei(155.5, -60, 22.5));
        millis.set(startMs + 2_000L);
        leitung.schritt(anna.kennung(), bei(159.5, -54, 21.5), bei(160.5, -54, 21.5));
        leitung.schritt(anna.kennung(), bei(169.5, -49, 21.5), bei(170.5, -49, 21.5));
        millis.set(zielMs);
        leitung.schritt(anna.kennung(), bei(179.5, -39, 41.5), bei(180.5, -39, 41.5));
    }

    @Test
    @DisplayName("W1 - mit Startgeld fragt der Start; Training ist gratis und wird nicht eingetragen")
    void trainingGratisUndUngewertet() throws CommandSyntaxException {
        baue(WERTE.mitStartgeld(100L, Map.of()));
        kasse.gutschreiben(anna.kennung(), 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);

        probe.tippe("rennen start turm", anna);

        assertFalse(leitung.faehrt(anna.kennung()), "erst die Wahl, dann der Start");
        assertTrue(text(annaLas).getFirst().startsWith("Gauklerturm: Training (gratis"),
                text(annaLas).toString());
        assertTrue(text(annaLas).get(1).contains("[Training]")
                && text(annaLas).get(1).contains("[Wertungslauf - "), text(annaLas).toString());
        annaLas.clear();

        probe.tippe("rennen training turm", anna);

        assertTrue(leitung.faehrt(anna.kennung()));
        assertEquals("Trainingslauf - zaehlt nicht fuer Bestenliste und Wochenbesten.",
                text(annaLas).getFirst());
        laufe(1_000L, 61_000L);
        assertFalse(leitung.faehrt(anna.kennung()));
        assertTrue(buch.bestzeit(anna.kennung(), turm()).isEmpty(), "nicht eingetragen");
        assertTrue(text(annaLas).contains("  Trainingslauf - nicht gewertet."),
                text(annaLas).toString());
        assertEquals(500L, kasse.guthaben(anna.kennung()), "Training kostet nichts");

        annaLas.clear();
        probe.tippe("rennen nochmal", anna);

        assertTrue(leitung.faehrt(anna.kennung()));
        assertEquals("Trainingslauf - zaehlt nicht fuer Bestenliste und Wochenbesten.",
                text(annaLas).getFirst(), "nochmal wiederholt die Art");
        assertEquals(500L, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("W2 - ein Wertungslauf zahlt beim Start genau einmal, zaehlt, und stop erstattet nichts")
    void wertungZahltUndZaehlt() throws CommandSyntaxException {
        baue(WERTE.mitStartgeld(100L, Map.of()));
        kasse.gutschreiben(anna.kennung(), 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);

        probe.tippe("rennen wertung turm", anna);

        assertTrue(leitung.faehrt(anna.kennung()));
        assertEquals(400L, kasse.guthaben(anna.kennung()));
        assertEquals(-100L, kasse.summeSeit(anna.kennung(), Instant.EPOCH,
                Buchungsgrund.RENNEN_WERTUNG));
        laufe(1_000L, 61_000L);
        assertTrue(buch.bestzeit(anna.kennung(), turm()).isPresent(), "eingetragen");
        assertEquals(422L, kasse.guthaben(anna.kennung()),
                "das Ziel bucht kein Startgeld - nur die 22 des ersten Ziels kommen dazu");

        probe.tippe("rennen nochmal", anna);
        assertTrue(leitung.faehrt(anna.kennung()));
        assertEquals(322L, kasse.guthaben(anna.kennung()), "nochmal zahlt bei Wertung erneut");

        probe.tippe("rennen stop", anna);
        assertFalse(leitung.faehrt(anna.kennung()));
        assertEquals(322L, kasse.guthaben(anna.kennung()), "keine Erstattung beim Abbruch");
        assertEquals(0L, kasse.summeSeit(anna.kennung(), Instant.EPOCH,
                Buchungsgrund.RENNEN_WERTUNG_ERSTATTET));
    }

    @Test
    @DisplayName("W2b - beendet der SERVER einen Wertungslauf, geht das Startgeld genau einmal zurueck")
    void serverEndeErstattetEinmal() throws CommandSyntaxException {
        baue(WERTE.mitStartgeld(100L, Map.of()));
        kasse.gutschreiben(anna.kennung(), 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        probe.tippe("rennen wertung turm", anna);
        assertEquals(400L, kasse.guthaben(anna.kennung()));
        annaLas.clear();

        leitung.beende();

        assertFalse(leitung.faehrt(anna.kennung()));
        assertEquals(500L, kasse.guthaben(anna.kennung()), "Abschalten erstattet");
        assertEquals(100L, kasse.summeSeit(anna.kennung(), Instant.EPOCH,
                Buchungsgrund.RENNEN_WERTUNG_ERSTATTET));
        assertEquals(List.of("Dein Wertungslauf wurde vom Server beendet - das Startgeld von"
                + " 100 Mark ist zurueck."), text(annaLas));

        leitung.beende();
        assertEquals(500L, kasse.guthaben(anna.kennung()), "nie zweimal");

        // Training: nichts bezahlt, nichts erstattet, keine Zeile vom Geld.
        probe.tippe("rennen training turm", anna);
        annaLas.clear();
        leitung.beende();
        assertEquals(500L, kasse.guthaben(anna.kennung()));
        assertEquals(List.of(), text(annaLas));
    }

    @Test
    @DisplayName("W2c - [Nochmal] nennt nach einem Wertungslauf den Betrag, nach Training nicht")
    void nochmalNenntDenBetrag() throws CommandSyntaxException {
        baue(WERTE.mitStartgeld(100L, Map.of()));
        kasse.gutschreiben(anna.kennung(), 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        probe.tippe("rennen wertung turm", anna);
        annaLas.clear();
        laufe(1_000L, 61_000L);
        assertTrue(text(annaLas).contains("  [Nochmal - 100 Mark] [Zurueck zum Start]"),
                text(annaLas).toString());

        anna.anOrt(new Location(welt, 152.5, -60, 22.5));
        probe.tippe("rennen training turm", anna);
        annaLas.clear();
        laufe(70_000L, 130_000L);
        assertTrue(text(annaLas).contains("  [Nochmal] [Zurueck zum Start]"),
                text(annaLas).toString());
    }

    @Test
    @DisplayName("W3 - zu wenig Mark: klare Absage mit Betrag, keine Buchung, kein Lauf")
    void wertungZuWenig() throws CommandSyntaxException {
        baue(WERTE.mitStartgeld(100L, Map.of()));
        kasse.gutschreiben(anna.kennung(), 99L, Buchungsgrund.BETREIBER_GUTSCHRIFT);

        probe.tippe("rennen wertung turm", anna);

        assertFalse(leitung.faehrt(anna.kennung()));
        assertEquals(99L, kasse.guthaben(anna.kennung()));
        assertEquals(0L, kasse.summeSeit(anna.kennung(), Instant.EPOCH,
                Buchungsgrund.RENNEN_WERTUNG));
        assertTrue(text(annaLas).getFirst().startsWith("Ein Wertungslauf kostet 100"),
                text(annaLas).toString());
    }

    @Test
    @DisplayName("W4 - Startgeld 0: keine Wahl, jeder Lauf zaehlt wie bisher")
    void ohneStartgeldKeineWahl() throws CommandSyntaxException {
        probe.tippe("rennen start turm", anna);

        assertTrue(leitung.faehrt(anna.kennung()));
        laufe(1_000L, 61_000L);
        assertTrue(buch.bestzeit(anna.kennung(), turm()).isPresent());
    }

    @Test
    @DisplayName("1 - ein Lauf: bereit, Zeit ab dem Verlassen, Kontrollpunkte, Ziel und erstes Ziel")
    void ganzerLauf() throws CommandSyntaxException {
        probe.tippe("rennen start turm", anna);

        assertEquals(List.of("Gauklerturm: Bereit! Die Zeit laeuft, sobald du den Start"
                + " verlaesst - 2 Kontrollpunkte, dann ins Ziel. Wer faellt, macht am letzten"
                + " Kontrollpunkt weiter."), text(annaLas));
        assertTrue(leitung.faehrt(anna.kennung()));
        assertEquals("Gauklerturm - die Zeit laeuft ab dem Start",
                Sprachprobe.nurText(leitung.handbalken(anna.kennung(), 0L)));
        annaLas.clear();

        millis.set(1_000L);
        leitung.schritt(anna.kennung(), bei(152.5, -60, 22.5), bei(155.5, -60, 22.5));
        assertEquals("0:04,00 Gauklerturm - Abschnitt 1, Kontrollpunkt 0 von 2",
                Sprachprobe.nurText(leitung.handbalken(anna.kennung(), 5_000L)));
        millis.set(3_000L);
        leitung.schritt(anna.kennung(), bei(159.5, -54, 21.5), bei(160.5, -54, 21.5));
        leitung.schritt(anna.kennung(), bei(169.5, -49, 21.5), bei(170.5, -49, 21.5));
        millis.set(61_230L);
        leitung.schritt(anna.kennung(), bei(179.5, -39, 41.5), bei(180.5, -39, 41.5));

        assertEquals(List.of("Im Ziel! Gauklerturm in 1:00,23",
                "  Platz 1 von 1 auf der Bestenliste",
                "  Erstes Ziel auf dieser Strecke: 22 Mark",
                "  [Nochmal] [Zurueck zum Start]"), text(annaLas));
        assertFalse(leitung.faehrt(anna.kennung()));
        assertEquals(22L, kasse.summeSeit(anna.kennung(), Instant.EPOCH,
                Buchungsgrund.RENNEN_BELOHNUNG));
    }

    @Test
    @DisplayName("2 - der zweite Lauf zahlt nichts und nennt die Bestzeit")
    void zweiterLauf() throws CommandSyntaxException {
        probe.tippe("rennen start turm", anna);
        laufe(1_000L, 61_000L);
        annaLas.clear();
        probe.tippe("rennen start turm", anna);
        annaLas.clear();

        laufe(100_000L, 170_000L);

        assertEquals(List.of("Im Ziel! Gauklerturm in 1:10,00",
                "  Deine Bestzeit bleibt 1:00,00.",
                "  Platz 1 von 1 auf der Bestenliste",
                "  [Nochmal] [Zurueck zum Start]"), text(annaLas));
        assertEquals(22L, kasse.guthaben(anna.kennung()), "das erste Ziel zahlt einmal");
    }

    @Test
    @DisplayName("3 - Absagen: fremde Strecke, ausserhalb des Starts, schon unterwegs, abbrechen,"
            + " stop")
    void absagen() throws CommandSyntaxException {
        probe.tippe("rennen start nirgends", anna);
        probe.tippe("rennen start", anna);
        probe.tippe("rennen abbrechen", anna);
        anna.anOrt(bei(100.5, -60, 100.5));
        probe.tippe("rennen start turm", anna);
        anna.anOrt(bei(152.5, -60, 22.5));
        probe.tippe("rennen start turm", anna);
        annaLas.clear();
        probe.tippe("rennen start turm", anna);
        probe.tippe("rennen abbrechen", anna);

        assertEquals(List.of(
                "Du bist schon auf Gauklerturm unterwegs. Aufhoeren: /rennen stop",
                "Gauklerturm: abgebrochen."), text(annaLas));
        assertFalse(leitung.faehrt(anna.kennung()));

        // 06.12.2026: /rennen stop ist derselbe Abbruch unter dem kurzen Namen.
        anna.anOrt(bei(152.5, -60, 22.5));
        probe.tippe("rennen start turm", anna);
        assertTrue(leitung.faehrt(anna.kennung()));
        annaLas.clear();
        probe.tippe("rennen stop", anna);
        assertEquals(List.of("Gauklerturm: abgebrochen."), text(annaLas));
        assertFalse(leitung.faehrt(anna.kennung()));
    }

    @Test
    @DisplayName("4 - die ersten Absagen im Wortlaut")
    void absagenWortlaut() throws CommandSyntaxException {
        probe.tippe("rennen start nirgends", anna);
        probe.tippe("rennen start", anna);
        probe.tippe("rennen abbrechen", anna);
        anna.anOrt(bei(100.5, -60, 100.5));
        probe.tippe("rennen start turm", anna);

        assertEquals(List.of(
                "Eine Strecke nirgends gibt es nicht. Alle Strecken zeigt /rennen.",
                "Welche Strecke? Hinter /rennen start gehoert ihr Name - alle zeigt /rennen.",
                "Du bist gerade auf keiner Strecke unterwegs.",
                "Gestartet wird am Start von Gauklerturm - geh dorthin und versuch es dort."),
                text(annaLas));
    }

    @Test
    @DisplayName("5 - das Zeitlimit bricht ab, der Zeitgeber meldet es")
    void zeitlimit() throws CommandSyntaxException {
        probe.tippe("rennen start turm", anna);
        annaLas.clear();
        millis.set(Rennwerte.VORGABE_LIMIT.toMillis() + 1L);

        leitung.schlag();

        assertEquals(List.of("Gauklerturm: Nach 20 Minuten ist Schluss - der Lauf ist vorbei."),
                text(annaLas));
        assertFalse(leitung.faehrt(anna.kennung()));
    }

    @Test
    @DisplayName("6 - die Uebersicht: jede Strecke, die eigene Bestzeit, das naechste Bootsrennen")
    void uebersicht() throws CommandSyntaxException {
        probe.tippe("rennen start turm", anna);
        laufe(0L, 75_500L);
        annaLas.clear();

        probe.tippe("rennen", anna);

        assertEquals(List.of("Die Rennen von Altfurt",
                "  Regatta im Hafen (Bootsrennen, /rennen start regatta) - noch keine Zeit",
                "  Gauklerturm (Jump and Run, /rennen start turm) - deine Bestzeit: 1:15,50",
                "Naechstes Bootsrennen auf Regatta im Hafen: 05.12. 18:00 - Anmeldung ab"
                        + " 05.12. 17:30 mit /rennen anmelden, Startgeld 100 Mark",
                "Bestzeiten: /rennen bestzeiten und der Name der Strecke. Abbrechen:"
                        + " /rennen stop. Nach dem Ziel: /rennen nochmal oder /rennen"
                        + " zurueck"), text(annaLas));
    }

    @Test
    @DisplayName("7 - die Bestenliste: die Besten, der Wochenbeste, der eigene Platz")
    void bestzeiten() throws CommandSyntaxException {
        buch.ziel(BERT, turm(), 50_000L);
        probe.tippe("rennen start turm", anna);
        laufe(0L, 60_000L);
        annaLas.clear();

        probe.tippe("rennen bestzeiten turm", anna);

        assertEquals(List.of("Bestzeiten: Gauklerturm",
                "  1. Bert - 0:50,00",
                "  2. Anna - 1:00,00",
                "Diese Woche vorn: Bert mit 0:50,00 - der Wochenbeste bekommt am Montag einen"
                        + " Preis.",
                "Du: Platz 2 von 2 mit 1:00,00"), text(annaLas));
    }

    @Test
    @DisplayName("8 - anmelden zum Bootsrennen: einmal, mit Startgeld")
    void anmelden() throws CommandSyntaxException {
        kasse.gutschreiben(anna.kennung(), 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);

        probe.tippe("rennen anmelden", anna);
        probe.tippe("rennen anmelden", anna);

        assertEquals(List.of("Du bist dabei - 100 Mark gezahlt. Start 05.12. 18:00, im Topf:"
                        + " 100 Mark. Die Liegeplaetze werden ausgelost. Sei dann online - wer fehlt, dessen Startgeld bleibt im"
                        + " Topf.",
                "Du bist schon angemeldet - Start 05.12. 18:00."), text(annaLas));
        assertEquals(400L, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("9 - zuruecksetzen: nur mit eigenem Recht, und danach zahlt das erste Ziel erneut")
    void zuruecksetzen() throws CommandSyntaxException {
        buch.ziel(BERT, turm(), 50_000L);

        assertThrows(CommandSyntaxException.class,
                () -> probe.tippe("rennen zuruecksetzen Bert", anna),
                "ohne freimarken.rennen.verwalten gibt es den Zweig nicht");
        probe.tippe("rennen zuruecksetzen", teamler);
        probe.tippe("rennen zuruecksetzen Niemand", teamler);
        probe.tippe("rennen zuruecksetzen Bert nirgends", teamler);
        probe.tippe("rennen zuruecksetzen Bert regatta", teamler);
        probe.tippe("rennen zuruecksetzen Bert", teamler);

        assertEquals(List.of("Wessen Zeiten? Hinter /rennen zuruecksetzen gehoert der Name des"
                        + " Spielers, auf Wunsch dahinter die Strecke.",
                "Einen Spieler Niemand kennt dieser Server nicht.",
                "Eine Strecke nirgends gibt es nicht. Alle Strecken zeigt /rennen.",
                "Bert hat hier keine Zeit - es gibt nichts zurueckzusetzen.",
                "Die Rennzeiten von Bert sind zurueckgesetzt (alle Strecken, 3 Eintraege).",
                "Kommt er wieder ins Ziel, gibt es die Belohnung fuer das erste Ziel erneut -"
                        + " Kosmetik und Wochenpreise bleiben."), text(teamlerLas));
        assertEquals(22L, buch.ziel(BERT, turm(), 50_000L).mark(), "zahlt erneut");
    }

    @Test
    @DisplayName("31kd-28 [A33] der Haken im Ziel: genau einmal je Zieleinlauf mit dem Fahrer;"
            + " wirft er, laeuft das Ziel normal weiter")
    void zielhakenWirft() throws CommandSyntaxException {
        List<Player> gerufen = new ArrayList<>();
        leitung.gibZielhaken(wer -> {
            gerufen.add(wer);
            throw new IllegalStateException("Konfetti kaputt");
        });
        probe.tippe("rennen start turm", anna);
        laufe(1_000L, 61_230L);

        assertEquals(List.of(anna.spieler()), gerufen);
        assertFalse(leitung.faehrt(anna.kennung()));
        assertTrue(buch.bestzeit(anna.kennung(), turm()).isPresent(), "eingetragen");
        assertTrue(text(annaLas).contains("Im Ziel! Gauklerturm in 1:00,23"),
                text(annaLas).toString());
        assertEquals(22L, kasse.summeSeit(anna.kennung(), Instant.EPOCH,
                Buchungsgrund.RENNEN_BELOHNUNG));
    }

    /**
     * /rennen bestzeiten, training, wertung, zurueck
     *
     * <p>Echter Dispatch (39f): jeder Zweig, den bisher keine Probe durch den Baum
     * getippt hatte, wird getippt - und es wird der Pfad geprueft, den Brigadier
     * gewaehlt hat. Zugesichert ist nur: Zweig erreichbar und wirft nicht.
     */
    @Test
    @DisplayName("39f-renn - /rennen bestzeiten, training, wertung, zurueck")
    void zweige39frenn() throws Exception {
        Befehlsdeckung.jederZweig(b -> probe.tippe(b, anna),
                "rennen bestzeiten", "rennen bestzeiten",
                "rennen training", "rennen training",
                "rennen wertung", "rennen wertung",
                "rennen zurueck", "rennen zurueck");
    }
}
