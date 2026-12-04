package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.BesitzLager;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Freistadtwerte;
import de.freimarken.kern.Grundstuecksablage;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.Stadtfeldplan;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Tat;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zellquader;
import de.freimarken.kern.Zugattrappe;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das echte Freistadtbuch im echten Zug gegen die echte Datenbank: Stadt und Geld gehen
 * zusammen, an welcher Stelle auch immer etwas wirft.
 *
 * <p>Eigene Preise (300.000 Mark, 40 Prozent Erstattung), damit die Betraege hier Literale
 * sind und an keiner Vorgabe haengen.
 */
@DisplayName("Freistadtbuch im Zug gegen MariaDB")
class FreistadtzugTest {

    private static final String WELT = "freistaedte";

    private static Datenbank datenbank;

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();

    @BeforeAll
    static void verbinden() throws SQLException {
        Assumptions.assumeFalse(System.getProperty("freimarken.db.url", "").isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = oeffne();
        datenbank.migriere();
    }

    private static Datenbank oeffne() {
        return new Datenbank(System.getProperty("freimarken.db.url"),
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
    }

    @AfterAll
    static void trennen() {
        if (datenbank != null) {
            datenbank.close();
        }
    }

    /** Buch, Ablagen und Zug, wie das Plugin sie verdrahtet - mit der Attrappe dazwischen. */
    private final class Aufbau {

        final ZwischenspeicherLager lager =
                new ZwischenspeicherLager(new MariaLager(datenbank));
        final ZwischenspeicherGrundstuecke grund =
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank));
        final Kasse kasse = new MariaKasse(datenbank, 1_000_000L);
        final Kasse staedte = new MariaKasse(datenbank, 0L);
        final Zugattrappe zug;
        final Freistadtbuch buch;
        final Grundstuecksbuch grundstuecksbuch;
        final Parzelle stadt;

        /** Annas Stadt mit einem eigenen Grundstueck und 7.000 Mark in der Kasse. */
        Aufbau(UnaryOperator<Connection> huelle) throws SQLException {
            datenbank.leereAlles();
            grund.fuellen(WELT);
            zug = new Zugattrappe(new Datenbankzug(datenbank, lager, grund, huelle));
            BesitzLager lagerImZug = zug.um(BesitzLager.class, "lager", lager);
            Kasse kasseImZug = zug.um(Kasse.class, "kasse", kasse);
            Stadtkasse stadtkasse = new Stadtkasse(zug.um(Kasse.class, "stadtkasse", staedte));
            Grundstuecksablage grundImZug =
                    zug.um(Grundstuecksablage.class, "grundstuecke", grund);
            Wirtschaftsstand wirtschaft = new Wirtschaftsstand(Wirtschaftswerte.VORGABE
                    .mitFreistaedten(Freistadtwerte.VORGABE.mitGruendungspreis(300_000L)
                            .mitErstattung(40).mitVerkaufsgebuehr(5)
                            .mitBuergerrechten(Set.of(Tat.BENUTZEN))));
            buch = new Freistadtbuch(Feldgrenze.freistaedte(), lagerImZug, kasseImZug, stadtkasse,
                    Warpverzeichnis.ausWelten(List.of(WELT)), wirtschaft, new SpeicherKosmetik(),
                    zug);
            buch.gibGrundstuecke(grundImZug);
            grundstuecksbuch = new Grundstuecksbuch(Feldgrenze.freistaedte(), lagerImZug,
                    grundImZug, kasseImZug, stadtkasse, wirtschaft, zug);
            stadt = buch.gruende(WELT, anna, "annastadt", 9).stadt().orElseThrow();
            Stadtfeldplan plan = buch.plan();
            grund.anbieten(grund.anlegen(WELT, stadt.id(), Zellquader.eineZelle(
                    plan.ersteZelle(stadt.x()), plan.ersteZelle(stadt.z())), anna, 0L).id(),
                    10_000L);
            staedte.gutschreiben(stadt.kasse(), 7_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
            zug.neu();
        }

        String gibAuf() {
            return buch.gibAuf(WELT, anna, mitteX(), mitteZ()).bescheid().name();
        }

        int mitteX() {
            return buch.plan().feldMitte(stadt.x());
        }

        int mitteZ() {
            return buch.plan().feldMitte(stadt.z());
        }

        /** Was Anna, Bert und die Stadt haben. */
        List<Long> geld() {
            return List.of(kasse.guthaben(anna), kasse.guthaben(bert),
                    staedte.guthaben(stadt.kasse()));
        }
    }

    /** Jede Zeile der Tabellen, die eine der drei Taten anfasst. */
    private static List<String> bestand() throws SQLException {
        List<String> zeilen = new ArrayList<>();
        for (String tabelle : List.of("parzellen", "freistadt_rechte", "grundstuecke", "kassen",
                "buchungen")) {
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

    private interface Versuch {
        String auf(Aufbau aufbau);
    }

    /** Eine Tat: wie viele Schreibschritte sie hat und was danach gilt. */
    private record Fall(String name, int schritte, Versuch tat, String gelungen,
                        List<Long> geldDanach, int staedteDanach) {
    }

    @Test
    @DisplayName("An JEDEM Schreibschritt einmal geworfen: Danach ist alles wie vorher, und der zweite Versuch zahlt genau einmal")
    void wurfAnJedemSchritt() throws SQLException {
        List<Fall> faelle = List.of(
                new Fall("gruenden", 3, a -> a.buch.gruende(WELT, bert, "bertstadt", 9)
                        .bescheid().name(), "GEGRUENDET",
                        List.of(700_000L, 700_000L, 7_000L), 2),
                new Fall("beenden", 5, Aufbau::gibAuf, "BEENDET",
                        List.of(827_000L, 1_000_000L, 0L), 0),
                new Fall("abheben", 2, a -> a.buch.hebeAb(WELT, anna, a.mitteX(), a.mitteZ(),
                        7_000L).bescheid().name(), "ABGEHOBEN",
                        List.of(707_000L, 1_000_000L, 0L), 1),
                new Fall("Grundstueck kaufen", 6, a -> a.grundstuecksbuch.kaufe(WELT, bert,
                        a.buch.plan().zellenAnfang(a.buch.plan().ersteZelle(a.stadt.x())),
                        a.buch.plan().zellenAnfang(a.buch.plan().ersteZelle(a.stadt.z())))
                        .bescheid().name(), "GEKAUFT",
                        List.of(709_500L, 990_000L, 7_500L), 1),
                new Fall("Ladengebuehr", 2, a -> {
                    try {
                        return String.valueOf(a.buch.erhebeLadengebuehr(a.stadt, bert, 250L));
                    } catch (IllegalStateException fehler) {
                        return "GESTOERT";
                    }
                }, "true", List.of(700_000L, 999_750L, 7_250L), 1));
        for (Fall fall : faelle) {
            for (int schritt = 1; schritt <= fall.schritte(); schritt++) {
                String wo = fall.name() + ", Schritt " + schritt;
                Aufbau aufbau = new Aufbau(UnaryOperator.identity());
                List<String> vorher = bestand();
                aufbau.zug.wirftNach(schritt, new IllegalStateException("Probe"));

                assertEquals("GESTOERT", fall.tat().auf(aufbau), wo);

                assertEquals(vorher, bestand(), wo);
                assertEquals(List.of(700_000L, 1_000_000L, 7_000L), aufbau.geld(), wo);
                // Auch die zwei Zwischenspeicher: Sie haben die Schritte schon mitgemacht.
                Stadtfeldplan plan = aufbau.buch.plan();
                assertEquals(aufbau.stadt.id(), aufbau.lager.finde(WELT, aufbau.stadt.x(),
                        aufbau.stadt.z()).orElseThrow().id(), wo);
                assertTrue(aufbau.grund.anZelle(WELT, plan.ersteZelle(aufbau.stadt.x()),
                        plan.ersteZelle(aufbau.stadt.z())).isPresent(), wo);

                aufbau.zug.neu();
                assertEquals(fall.gelungen(), fall.tat().auf(aufbau), wo);
                assertEquals(fall.schritte() + 2, aufbau.zug.mitschrift().size(),
                        "Beginn, Ende und JEDER Schritt - " + aufbau.zug.mitschrift());
                assertEquals(fall.geldDanach(), aufbau.geld(), wo);
                assertEquals(fall.staedteDanach(), aufbau.buch.staedte(WELT).size(), wo);
            }
        }
    }

    @Test
    @DisplayName("Festgeschrieben, aber UNGEWISS: Ein sofortiger zweiter Versuch findet keine Stadt und zahlt nicht noch einmal")
    void ungewissUndDochBeendet() throws SQLException {
        boolean[] scharf = {false};
        Aufbau aufbau = new Aufbau(echte ->
                scharf[0] ? DatenbankzugTest.wirftNachDemCommit(echte) : echte);
        assertTrue(aufbau.lager.finde(WELT, aufbau.stadt.x(), aufbau.stadt.z()).isPresent(),
                "sie liegt im Zwischenspeicher");
        scharf[0] = true;

        assertEquals("UNGEWISS", aufbau.gibAuf());
        scharf[0] = false;
        assertEquals("KEINE_STADT", aufbau.gibAuf());

        assertEquals(List.of(827_000L, 1_000_000L, 0L), aufbau.geld(), "genau einmal");
    }

    @Test
    @DisplayName("Schreibt der Server den ungewissen Versuch erst spaeter fest, zahlt der zweite trotzdem nicht noch einmal")
    void ungewissUndNochUnterwegs() throws Exception {
        // Der zweite Versuch hat die Stadt noch im Zwischenspeicher. Entweder wartet sein
        // Loeschen auf die gesperrte Zeile, oder sie ist da schon weg.
        for (int verzug : List.of(700, 0)) {
            Aufbau aufbau = new Aufbau(UnaryOperator.identity());
            // Ohne Grundstueck und Kassengeld: Beide hielten den zweiten Versuch selbst auf.
            for (var eines : aufbau.grund.inStadt(aufbau.stadt.id())) {
                aufbau.grund.entfernen(eines.id());
            }
            assertEquals("ABGEHOBEN", aufbau.buch.hebeAb(WELT, anna, aufbau.mitteX(),
                    aufbau.mitteZ(), 7_000L).bescheid().name());
            List<Long> vorher = aufbau.geld();
            assertTrue(aufbau.lager.finde(WELT, aufbau.stadt.x(), aufbau.stadt.z()).isPresent());
            try (Datenbank andere = oeffne()) {
                Connection unterwegs = andere.verbindung();
                unterwegs.setAutoCommit(false);
                try (Statement satz = unterwegs.createStatement()) {
                    assertEquals(1, satz.executeUpdate(
                            "DELETE FROM parzellen WHERE id = " + aufbau.stadt.id()));
                }
                Thread server = new Thread(() -> {
                    try {
                        Thread.sleep(verzug);
                        unterwegs.commit();
                    } catch (InterruptedException | SQLException fehler) {
                        throw new IllegalStateException(fehler);
                    }
                });
                server.start();
                if (verzug == 0) {
                    server.join();
                }

                // Wartet das Loeschen, lehnt MariaDB es ab: Die Zeile ist neuer als der
                // Lesestand des Zuges.
                assertEquals(verzug == 0 ? "KEINE_STADT" : "GESTOERT", aufbau.gibAuf(),
                        verzug + " ms");
                server.join();
            }

            assertEquals("KEINE_STADT", aufbau.gibAuf(), verzug + " ms");
            assertEquals(vorher, aufbau.geld(), "bezahlt hat der erste Versuch");
        }
    }
}
