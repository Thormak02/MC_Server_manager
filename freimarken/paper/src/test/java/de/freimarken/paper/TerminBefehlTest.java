package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.SpeicherChronik;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherTermine;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Terminbuch;
import de.freimarken.kern.Terminwerte;
import de.freimarken.kern.Zugattrappe;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@code /termine} getippt, als Spieler, als Eventleiter und auf der Konsole. */
@DisplayName("/termine getippt")
class TerminBefehlTest {

    /** In Berlin 19:00 Uhr am 3.12. */
    private static final Instant JETZT = Instant.parse("2026-12-03T18:00:00Z");

    private static final String LEITEN = "freimarken.termine.leiten";
    private static final String PREIS = "freimarken.termine.preis";

    private final Spielerprobe anna = spieler("Anna", 901);
    private final Spielerprobe leiter = spieler("Leo", 902, LEITEN, PREIS);

    private final SpeicherTermine termine = new SpeicherTermine();
    private final Kasse kasse = new SpeicherKasse(0L);
    private final Zugattrappe zug = new Zugattrappe(new Speicherzug());
    private final List<String> protokoll = new ArrayList<>();
    private final List<Component> stumm = new ArrayList<>();
    private Terminwerte werte = new Terminwerte(List.of(), 60, 3, 10, 5_000L);
    private Instant jetzt = JETZT;

    private final Befehlsprobe befehl = new Befehlsprobe(List.of(new TerminBefehle(
            new Terminbuch(zug.um(Terminablage.class, "termine", termine),
                    new SpeicherChronik(), kasse, zug,
                    () -> werte, () -> ZoneId.of("Europe/Berlin")),
            Sprachprobe.spracheAusDemJar(), () -> jetzt,
            wer -> wer.equals(anna.kennung()) ? "Anna" : "Leo",
            Map.of("Anna", anna.kennung(), "Leo", leiter.kennung())::get,
            (wer, name) -> wer.equals(leiter.kennung()) ? stumm : List.of(),
            () -> List.of(anna.spieler(), leiter.spieler()), protokoll()).termine()));

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    private static Spielerprobe spieler(String name, int zahl, String... dazu) {
        List<String> rechte = new ArrayList<>(List.of(dazu));
        rechte.add("freimarken.termine");
        return new Spielerprobe(name, Spielerprobe.kennungAus(zahl),
                rechte.toArray(String[]::new));
    }

    private Logger protokoll() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokoll.add(satz.getLevel() + " " + satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }

    /** Was dieser Spieler daraufhin liest, ohne Farben. */
    private List<String> tippe(String text, Spielerprobe wer) throws CommandSyntaxException {
        wer.vergessen();
        befehl.tippe(text, wer);
        return ohneFarben(wer.chatBild());
    }

    private static List<String> ohneFarben(List<String> zeilen) {
        return zeilen.stream().map(zeile -> zeile.replaceAll("&#[0-9a-f]{6}", "")).toList();
    }

    private static Instant in(long minuten) {
        return JETZT.plusSeconds(minuten * 60L);
    }

    private long lege(String titel, long beginn, long ende) {
        return termine.lege(titel, "", in(beginn), in(ende), null, JETZT).nummer();
    }

    @Test
    @DisplayName("Jeder Zweig mit Argument antwortet auch ohne - auf deutsch")
    void unvollstaendig() throws CommandSyntaxException {
        Spielerprobe alles = spieler("Vera", 903, LEITEN, PREIS, "freimarken.verwalten");
        String leiten = "So legst du einen Termin an und aenderst ihn:";
        String preis = "/termine preis 12 Steve 2000 zahlt 2.000 Mark an Steve.";
        for (var fall : Map.ofEntries(
                Map.entry("termine", "Die naechsten Termine"),
                Map.entry("termine zeigen", "Die naechsten Termine"),
                Map.entry("termine dabei", "Die naechsten Termine"),
                Map.entry("termine doch-nicht", "Die naechsten Termine"),
                Map.entry("termine neu", leiten),
                Map.entry("termine beschreiben", leiten),
                Map.entry("termine beschreiben 1", leiten),
                Map.entry("termine verschieben", leiten),
                Map.entry("termine verschieben 1", leiten),
                Map.entry("termine dauer", leiten),
                Map.entry("termine dauer 1", leiten),
                Map.entry("termine absagen", leiten),
                Map.entry("termine preis", preis),
                Map.entry("termine preis 1", preis),
                Map.entry("termine preis 1 Anna", preis),
                Map.entry("termine entfernen", "/termine entfernen 12 nimmt einen Termin samt"
                        + " Text und Gewinnern ganz weg.")).entrySet()) {
            assertEquals(fall.getValue(), tippe(fall.getKey(), alles).getFirst(), fall.getKey());
        }
    }

    @Test
    @DisplayName("Wer ein Recht nicht hat, kommt an seinen Zweig nicht heran")
    void rechte() {
        long nummer = lege("Fest", 5, 60);
        lege("laeuft", -5, 60);
        Spielerprobe ohneGeld = spieler("Vera", 903, LEITEN, "freimarken.verwalten");
        for (String zweig : List.of("neu morgen 19:00 Titel", "beschreiben 1 Text",
                "verschieben 1 morgen 19:00", "dauer 1 2h", "absagen 1", "preis 2 Anna 5",
                "entfernen 1")) {
            assertThrows(CommandSyntaxException.class, () -> tippe("termine " + zweig, anna),
                    zweig);
        }
        assertThrows(CommandSyntaxException.class, () -> tippe("termine preis 2 Anna 5",
                ohneGeld));
        assertThrows(CommandSyntaxException.class, () -> tippe("termine entfernen 1", leiter));
        // Kein Recht, sondern ein Betrag: Unter 1 Mark gibt es keinen Preis.
        assertThrows(CommandSyntaxException.class, () -> tippe("termine preis 2 Anna 0", leiter));
        assertThrows(CommandSyntaxException.class, () -> tippe("termine",
                new Spielerprobe("Nina", Spielerprobe.kennungAus(904))));

        assertEquals(2, termine.kommende(JETZT).size());
        assertEquals(new Termin(nummer, null, "Fest", "", in(5), in(60), null, null, JETZT),
                termine.hole(nummer).orElseThrow());
        assertEquals(0L, termine.preisSumme(Instant.EPOCH));
    }

    @Test
    @DisplayName("Ein Eventleiter legt an, beschreibt, verschiebt und sagt ab - jede Antwort nennt den Termin")
    void leiten() throws CommandSyntaxException {
        assertEquals(List.of("Angelegt: Adventsbauen, 24.12. 19:00 bis 24.12. 20:00  (Nr. 1)"),
                tippe("termine neu 24.12. 19:00 Adventsbauen", leiter));
        assertEquals(List.of("Geaendert: Adventsbauen, 24.12. 19:00 bis 24.12. 20:00  (Nr. 1)"),
                tippe("termine beschreiben 1 Thema Lebkuchenhaus", leiter));
        assertEquals(List.of("Geaendert: Adventsbauen, 24.12. 19:00 bis 24.12. 21:00  (Nr. 1)"),
                tippe("termine dauer 1 2h", leiter));
        assertEquals(List.of("Geaendert: Adventsbauen, 25.12. 20:00 bis 25.12. 22:00  (Nr. 1)"),
                tippe("termine verschieben 1 25.12. 20:00", leiter));

        assertEquals(List.of("Die naechsten Termine",
                        "  25.12. 20:00  Adventsbauen  (Nr. 1)",
                        "Mehr mit /termine zeigen 1 - anmelden mit /termine dabei 1"),
                tippe("termine", anna));
        assertEquals(List.of("Du bist dabei: Adventsbauen, 25.12. 20:00"),
                tippe("termine dabei 1", anna));
        assertEquals(List.of("Du bist schon angemeldet: Adventsbauen, 25.12. 20:00"),
                tippe("termine dabei 1", anna));
        assertEquals(List.of("Adventsbauen 25.12. 20:00 bis 25.12. 22:00  (Nr. 1)",
                "Thema Lebkuchenhaus", "1 Spieler ist dabei."), tippe("termine zeigen 1", anna));
        assertEquals(List.of("Du bist nicht mehr angemeldet: Adventsbauen"),
                tippe("termine doch-nicht 1", anna));

        assertEquals(List.of("Abgesagt ist: Adventsbauen, 25.12. 20:00  (Nr. 1)"),
                tippe("termine absagen 1", leiter));
        assertEquals("  25.12. 20:00  Adventsbauen - abgesagt  (Nr. 1)",
                tippe("termine", anna).get(1));
        assertEquals(leiter.kennung(), termine.hole(1L).orElseThrow().angelegtVon());
    }

    @Test
    @DisplayName("Was nicht geht, steht in einem Satz, der den Grund nennt")
    void absagen() throws CommandSyntaxException {
        long offen = lege("offen", 5, 60);
        long laeuft = lege("laeuft", -5, 60);
        long vorbei = lege("vorbei", -3_000, -2_000);
        termine.setzeFest("angelwettbewerb", "Angeln", "Text", in(5), in(60), JETZT);
        long fest = vorbei + 1L;
        for (var fall : List.of(
                List.of("neu bald 19:00 x", "Welcher Tag?"),
                List.of("neu morgen abends x", "Nach dem Tag kommt die Uhrzeit"),
                List.of("neu heute 18:59 x", "Dieser Zeitpunkt ist schon vorbei"),
                List.of("neu 1.1.2030 19:00 x", "So weit voraus"),
                List.of("neu morgen 19:00", "fehlt noch der Titel"),
                List.of("neu morgen 19:00 " + "x".repeat(49), "hoechstens 48 Zeichen"),
                List.of("dauer " + offen + " dauerhaft", "hoechstens 14 Tage"),
                List.of("absagen 99", "Einen Termin Nr. 99 gibt es nicht"),
                List.of("zeigen 99", "Einen Termin Nr. 99 gibt es nicht"),
                // Die Zeilen, die das Plugin fuehrt (Angelwettbewerb, Bootsrennen): wie man
                // mitmacht, steht in ihrer Beschreibung [05.12.2026].
                List.of("absagen " + fest, "steht in seiner Beschreibung"),
                List.of("dabei " + fest, "steht in seiner Beschreibung"),
                List.of("absagen " + laeuft, "hat schon begonnen"),
                List.of("dabei " + vorbei, "ist schon vorbei"),
                List.of("preis " + offen + " Anna 5", "Preise gibt es vom Beginn"),
                List.of("preis " + laeuft + " Leo 5", "Dir selbst"),
                List.of("preis " + laeuft + " Anna 5001", "es bleiben 5.000 Mark"))) {
            List<String> gelesen = tippe("termine " + fall.getFirst(), leiter);
            assertTrue(gelesen.getFirst().contains(fall.getLast()), fall + ": " + gelesen);
        }
        tippe("termine neu morgen 19:00 dritter", leiter);
        assertTrue(tippe("termine neu morgen 19:00 vierter", leiter).getFirst()
                .contains("nur Platz fuer 3 Termine"));
        werte = new Terminwerte(List.of(), 60, 3, 10, 0L);
        assertTrue(tippe("termine preis " + laeuft + " Anna 5", leiter).getFirst()
                .contains("kalender.preisgeld-je-tag"));
        // Ohne Anmeldezahl: Anmelden geht dort nur ueber den Wettbewerb.
        assertEquals(List.of("Angeln 03.12. 19:05 bis 03.12. 20:00  (Nr. " + fest + ")", "Text"),
                tippe("termine zeigen " + fest, anna));
    }

    @Test
    @DisplayName("Unter der Liste steht eine Nummer, zu der man sich anmelden kann")
    void fuss() throws CommandSyntaxException {
        assertEquals("Gerade steht nichts im Kalender.", tippe("termine", anna).getLast());
        termine.setzeFest("angelwettbewerb", "Angeln", "Text", in(5), in(60), JETZT);
        assertEquals("  03.12. 19:05  Angeln  (Nr. 1)", tippe("termine", anna).getLast());
        long nummer = lege("Fest", 6, 60);
        assertEquals("Mehr mit /termine zeigen " + nummer + " - anmelden mit /termine dabei "
                + nummer, tippe("termine", anna).getLast());
    }

    @Test
    @DisplayName("Ein Stummgeschalteter bringt keinen Text in den Kalender, darf aber absagen")
    void stummgeschaltet() throws CommandSyntaxException {
        long nummer = lege("offen", 5, 60);
        stumm.add(Component.text("Du bist stumm"));
        for (String zweig : List.of("neu morgen 19:00 Beleidigung",
                "beschreiben " + nummer + " Beleidigung",
                "verschieben " + nummer + " morgen 19:00")) {
            assertEquals(List.of("Du bist stumm"), tippe("termine " + zweig, leiter), zweig);
        }
        assertEquals(List.of(new Termin(nummer, null, "offen", "", in(5), in(60), null, null,
                JETZT)), termine.kommende(JETZT));

        tippe("termine absagen " + nummer, leiter);
        assertTrue(termine.hole(nummer).orElseThrow().abgesagt());
    }

    @Test
    @DisplayName("Ein Preis kommt an, alle lesen es, und im Protokoll steht, wer ihn gab")
    void preis() throws CommandSyntaxException {
        long nummer = lege("Fest", -5, 60);
        anna.vergessen();

        assertEquals(List.of("Fest: Anna gewinnt 2.000 Mark"),
                tippe("termine preis " + nummer + " Anna 2000", leiter));

        assertEquals(List.of("Fest: Anna gewinnt 2.000 Mark"), ohneFarben(anna.chatBild()));
        assertEquals(2_000L, kasse.guthaben(anna.kennung()));
        assertEquals(List.of("INFO Termin " + nummer + ": Leo gibt Anna (" + anna.kennung()
                + ") 2.000 Mark."), protokoll);
        assertEquals("  Anna gewann 2.000 Mark", tippe("termine zeigen " + nummer, anna).getLast());

        // Die Konsole steht nicht unter den Anwesenden und liest es trotzdem.
        befehl.tippeAufDerKonsole("termine preis " + nummer + " Leo 5");
        assertEquals(List.of("Fest: Leo gewinnt 5 Mark"), ohneFarben(befehl.konsoleBild()));
    }

    @Test
    @DisplayName("An einen Namen, den hier niemand traegt, geht kein Geld")
    void preisAnNiemanden() throws CommandSyntaxException {
        long nummer = lege("Fest", -5, 60);

        assertEquals(List.of("Ana hat hier noch nie gespielt."),
                tippe("termine preis " + nummer + " Ana 2000", leiter));

        assertEquals(0L, termine.preisSumme(Instant.EPOCH));
    }

    @Test
    @DisplayName("Ist ungewiss, ob der Preis gebucht ist, schickt der Satz nachsehen")
    void preisUngewiss() throws CommandSyntaxException {
        long nummer = lege("Fest", -5, 60);
        zug.wirdUngewiss();

        List<String> gelesen = tippe("termine preis " + nummer + " Anna 2000", leiter);

        assertTrue(gelesen.getFirst().contains("Sieh in einer Minute mit /termine zeigen "
                + nummer), gelesen.toString());
        assertEquals("WARNING Termin " + nummer + ": Leo gibt Anna (" + anna.kennung()
                + ") 2.000 Mark - UNGEWISS, ob es gebucht ist.", protokoll.getFirst());
    }

    @Test
    @DisplayName("Entfernen nimmt den Termin weg und steht im Protokoll")
    void entfernen() throws CommandSyntaxException {
        long nummer = lege("Beleidigung", -50, -5);
        Spielerprobe verwalter = spieler("Vera", 903, "freimarken.verwalten");

        assertEquals(List.of("Termin Nr. " + nummer + " ist entfernt."),
                tippe("termine entfernen " + nummer, verwalter));

        assertTrue(termine.hole(nummer).isEmpty());
        assertEquals(List.of("INFO Vera hat Termin " + nummer + " entfernt."), protokoll);
    }

    @Test
    @DisplayName("Auf der Konsole geht alles ausser dem Anmelden")
    void konsole() throws CommandSyntaxException {
        befehl.tippeAufDerKonsole("termine neu morgen 19:00 Von der Konsole");
        befehl.tippeAufDerKonsole("termine dabei 1");

        assertEquals(List.of("Angelegt: Von der Konsole, 04.12. 19:00 bis 04.12. 20:00  (Nr. 1)",
                "Anmelden kann sich nur ein Spieler."), ohneFarben(befehl.konsoleBild()));
        assertEquals(null, termine.hole(1L).orElseThrow().angelegtVon());
    }

    @Test
    @DisplayName("Antwortet die Datenbank nicht, steht ein Satz im Chat und der Grund im Protokoll")
    void gestoert() throws CommandSyntaxException {
        for (String zweig : List.of("", " zeigen 1", " dabei 1")) {
            protokoll.clear();
            zug.neu();
            zug.wirftNach(1, new IllegalStateException("keine Verbindung"));

            assertEquals(List.of("Der Kalender antwortet gerade nicht - versuch es gleich noch"
                    + " einmal."), tippe("termine" + zweig, anna), zweig);
            assertEquals(List.of("WARNING Der Kalender antwortet nicht: IllegalStateException"),
                    protokoll, zweig);
        }
    }
}
