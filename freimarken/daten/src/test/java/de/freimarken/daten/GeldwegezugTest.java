package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Aufgabenbuch;
import de.freimarken.kern.Aufgabenwerte;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Losablage;
import de.freimarken.kern.Lotteriebuch;
import de.freimarken.kern.Lotteriewerte;
import de.freimarken.kern.Muenzhaus;
import de.freimarken.kern.Muenzwerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Vorrat;
import de.freimarken.kern.Wechselbuch;
import de.freimarken.kern.Wettbewerbsablage;
import de.freimarken.kern.Wettbewerbsbuch;
import de.freimarken.kern.Wettbewerbswerte;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Wolkenablage;
import de.freimarken.kern.Wolkenbuch;
import de.freimarken.kern.Wolkengrenze;
import de.freimarken.kern.Wolkenwerte;
import de.freimarken.kern.Zeitwerte;
import de.freimarken.kern.Zugattrappe;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import de.freimarken.kern.ZwischenspeicherWolken;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Wechselstube, Muenzhaus, Lotterie, Wettbewerb und Wolkenaufgabe: ganz oder gar nicht. */
@DisplayName("Geldwege im Zug gegen MariaDB")
class GeldwegezugTest {

    private static final String WOLKEN = "wolkenwerder";
    private static final Instant IM_FENSTER = Instant.parse("2026-11-22T18:30:00Z");
    private static final Instant DANACH = Instant.parse("2026-11-22T19:30:00Z");

    private static final Vorrat RUCKSACK = new Vorrat() {
        @Override
        public int zaehle(String gegenstand) {
            return 999;
        }

        @Override
        public int nimm(String gegenstand, int stueck) {
            return stueck;
        }

        @Override
        public int lege(String gegenstand, int stueck) {
            return stueck;
        }

        @Override
        public int fehlenderPlatz(Map<String, Integer> gegenstaende) {
            return 0;
        }
    };

    private final UUID bert = UUID.randomUUID();
    private final UUID clara = UUID.randomUUID();

    private record Fall(String name, Runnable vorher, Supplier<Enum<?>> tat, int schritte,
                        String gelungen) {
    }

    private static List<String> bestand(Datenbank datenbank) throws SQLException {
        List<String> zeilen = new ArrayList<>();
        for (String tabelle : List.of("kassen", "buchungen", "goldkassen", "goldbuchungen",
                "lotterie_lose", "wettbewerb_punkte", "wettbewerb_lauf",
                "wolke_herausforderung")) {
            try (Statement frage = datenbank.verbindung().createStatement();
                 var antwort = frage.executeQuery("SELECT * FROM " + tabelle)) {
                while (antwort.next()) {
                    StringBuilder zeile = new StringBuilder(tabelle);
                    for (int i = 1; i <= antwort.getMetaData().getColumnCount(); i++) {
                        zeile.append(' ').append(antwort.getString(i));
                    }
                    zeilen.add(zeile.toString());
                }
            }
        }
        zeilen.sort(null);
        return zeilen;
    }

    private List<Fall> faelle(Datenbank datenbank, Datenbankzug echt, ZwischenspeicherLager lager,
                              Zugattrappe zug) {
        Kasse mark = zug.um(Kasse.class, "mark", new MariaKasse(datenbank, 1_000_000L));
        Goldkasse gold = new Goldkasse(zug.um(Kasse.class, "gold",
                new MariaKasse(datenbank, 0L, Kassentabellen.GOLDMARK)));
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE
                .mitZeit(new Zeitwerte(ZoneOffset.UTC, Zeitwerte.VORGABE.takt(),
                        Zeitwerte.VORGABE.untaetigNach()))
                .mitMuenzhaus(Muenzwerte.VORGABE)
                .mitLotterie(new Lotteriewerte(true, 0, 3, 500L, 200, 250_000L, List.of(
                        new Lotteriewerte.Gewinn("a-mark", Lotteriewerte.Art.MARK, 1, 700L, "",
                                ""))))
                .mitWettbewerb(new Wettbewerbswerte(true, LocalTime.of(18, 0),
                        Duration.ofMinutes(60), EnumSet.allOf(DayOfWeek.class), 200L, 1_000L,
                        List.of(60, 40), 1, Map.of("cod", 5), 0))
                .mitWolken(Wolkenwerte.VORGABE.mitAufgaben(new Aufgabenwerte(true, List.of(
                        new Aufgabenwerte.Aufgabe("erster-stein", Map.of("cobblestone", 64),
                                50L))))));
        Wechselbuch wechsel = new Wechselbuch(mark, gold, stand, Clock.systemUTC(), zug);
        Muenzhaus muenzhaus = new Muenzhaus(gold, stand, (wer, gebraucht) -> Map.of(), zug);
        Lotteriebuch lotterie = new Lotteriebuch(mark, gold,
                zug.um(Losablage.class, "lose", new MariaLose(datenbank)), stand, zug);
        Wettbewerbsbuch angeln = new Wettbewerbsbuch(mark, zug.um(Wettbewerbsablage.class,
                "angeln", new MariaWettbewerb(datenbank)), stand, zug);
        ZwischenspeicherWolken staende = new ZwischenspeicherWolken(new MariaWolken(datenbank));
        echt.leertAuch(staende::leeren);
        Wolkenbuch wolken = new Wolkenbuch(Wolkengrenze.wolkenwerder(), lager, mark, stand, zug);
        Aufgabenbuch aufgaben = new Aufgabenbuch(wolken,
                zug.um(Wolkenablage.class, "wolken", staende), mark, stand, zug);
        Runnable goldDa = () -> gold.gutschreiben(bert, 50L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        return List.of(
                new Fall("Goldmark kaufen", () -> { },
                        () -> wechsel.kaufe(bert, 2L).bescheid(), 2, "GEKAUFT"),
                new Fall("Goldmark verkaufen", goldDa,
                        () -> wechsel.verkaufe(bert, 2L).bescheid(), 2, "VERKAUFT"),
                new Fall("Muenzhaus", goldDa, () -> muenzhaus.kaufe(bert, "kuerbishut", RUCKSACK)
                        .bescheid(), 1, "GEKAUFT"),
                new Fall("Lotterie", () -> { }, () -> lotterie.ziehe(bert, IM_FENSTER, 0L,
                        RUCKSACK).bescheid(), 3, "GEZOGEN"),
                new Fall("Wettbewerb anmelden", () -> { },
                        () -> angeln.meldeAn(bert, IM_FENSTER).bescheid(), 2, "ANGEMELDET"),
                new Fall("Wettbewerb abrechnen", () -> {
                    angeln.meldeAn(bert, IM_FENSTER);
                    angeln.meldeAn(clara, IM_FENSTER);
                    angeln.zaehleFang(bert, IM_FENSTER, "cod");
                    angeln.zaehleFang(clara, IM_FENSTER, "cod");
                }, () -> angeln.rechneAb(angeln.faelligerLauf(DANACH).orElseThrow(), DANACH)
                        .bescheid(), 3, "ABGERECHNET"),
                new Fall("Wolkenaufgabe", () -> wolken.nehmen(WOLKEN, bert, 9), () -> {
                    Parzelle insel = wolken.inselnVon(WOLKEN, bert).getFirst();
                    return aufgaben.abgeben(WOLKEN, bert, wolken.plan().feldMitte(insel.x()),
                            wolken.plan().feldMitte(insel.z()), "erster-stein", RUCKSACK)
                            .bescheid();
                }, 2, "ERTEILT"));
    }

    @Test
    @DisplayName("An jedem Schreibschritt einmal geworfen: Danach ist alles wie vorher, und der zweite Versuch gelingt")
    void wurfAnJedemSchritt() throws SQLException {
        Assumptions.assumeFalse(System.getProperty("freimarken.db.url", "").isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        try (Datenbank datenbank = new Datenbank(System.getProperty("freimarken.db.url"),
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"))) {
            datenbank.migriere();
            int schritte = 1;
            for (int nummer = 0; nummer < 7; nummer++) {
                for (int schritt = 1; schritt <= schritte; schritt++) {
                    datenbank.leereAlles();
                    var lager = new ZwischenspeicherLager(new MariaLager(datenbank));
                    Datenbankzug echt = new Datenbankzug(datenbank, lager,
                            new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank)));
                    Zugattrappe zug = new Zugattrappe(echt);
                    Fall fall = faelle(datenbank, echt, lager, zug).get(nummer);
                    schritte = fall.schritte();
                    new MariaKasse(datenbank, 1_000_000L).eroeffne(bert);
                    fall.vorher().run();
                    String wo = fall.name() + ", Schritt " + schritt;
                    List<String> vorher = bestand(datenbank);
                    zug.neu();
                    zug.wirftNach(schritt, new IllegalStateException("Probe"));

                    String bescheid = fall.tat().get().name();

                    assertEquals(true, List.of("GESTOERT", "ERSTATTET").contains(bescheid),
                            wo + ": " + bescheid);
                    assertEquals(vorher, bestand(datenbank), wo);
                    zug.neu();
                    assertEquals(fall.gelungen(), fall.tat().get().name(), wo);
                    assertEquals(fall.schritte() + 2, zug.mitschrift().size(),
                            "Beginn, JEDER Schritt, Ende: " + zug.mitschrift());
                }
                schritte = 1;
            }
        }
    }
}
