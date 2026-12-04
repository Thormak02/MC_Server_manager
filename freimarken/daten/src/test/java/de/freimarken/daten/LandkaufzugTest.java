package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Art;
import de.freimarken.kern.BesitzLager;
import de.freimarken.kern.Besitzbuch;
import de.freimarken.kern.Biombuch;
import de.freimarken.kern.Inselbuch;
import de.freimarken.kern.Inselgrenze;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Rasterplan;
import de.freimarken.kern.Richtung;
import de.freimarken.kern.Stadtgrenze;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Wolkenablage;
import de.freimarken.kern.Wolkenbuch;
import de.freimarken.kern.Wolkengrenze;
import de.freimarken.kern.Wolkenplan;
import de.freimarken.kern.Wolkenwerte;
import de.freimarken.kern.Zugattrappe;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Parzelle, Zusammenlegung, Inseln und Biom: bezahlt und eingetragen, oder keins von beiden. */
@DisplayName("Landkauf im Zug gegen MariaDB")
class LandkaufzugTest {

    private static final String STADT = "marktstadt";
    private static final String MEER = "hafenwerder";
    private static final String WOLKEN = "wolkenwerder";

    private final UUID bert = UUID.randomUUID();

    /** @param tat nennt den Bescheid; ein Wurf heisst GESTOERT */
    private record Fall(String name, Runnable vorher, Supplier<Enum<?>> tat) {
    }

    private static List<String> bestand(Datenbank datenbank) throws SQLException {
        List<String> zeilen = new ArrayList<>();
        for (String tabelle : List.of("parzellen", "kassen", "buchungen", "wolkeninsel")) {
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

    private List<Fall> faelle(Zugattrappe zug, Datenbank datenbank, BesitzLager echt,
                              Kasse echteKasse) {
        BesitzLager lager = zug.um(BesitzLager.class, "lager", echt);
        Kasse kasse = zug.um(Kasse.class, "kasse", echteKasse);
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitWolken(
                Wolkenwerte.VORGABE.mitPreis(5_000L).mitBiompreis(700L)));
        Besitzbuch besitz = new Besitzbuch(Stadtgrenze.marktstadt(), lager, kasse, stand, zug);
        Inselbuch meer = new Inselbuch(Inselgrenze.hafenwerder(), lager, kasse, stand, zug);
        Wolkenbuch wolken = new Wolkenbuch(Wolkengrenze.wolkenwerder(), lager, kasse, stand, zug);
        Biombuch biome = new Biombuch(wolken, zug.um(Wolkenablage.class, "wolken",
                new MariaWolken(datenbank)), kasse, stand, zug);
        Rasterplan raster = besitz.plan();
        Wolkenplan himmel = wolken.plan();
        Runnable erste = () -> besitz.nehmen(STADT, bert, raster.mitteX(0), raster.mitteZ(0), 9);
        return List.of(
                new Fall("Parzelle", erste, () -> besitz.nehmen(STADT, bert, raster.mitteX(1),
                        raster.mitteZ(0), 9).bescheid()),
                new Fall("Zusammenlegen", () -> {
                    erste.run();
                    besitz.nehmen(STADT, bert, raster.mitteX(1), raster.mitteZ(0), 9);
                }, () -> besitz.zusammenlegen(STADT, bert, raster.mitteX(0), raster.mitteZ(0),
                        Richtung.OST, 9).bescheid()),
                new Fall("Werder-Insel", () -> { }, () -> meer.nehmen(MEER, bert,
                        meer.plan().feldMitte(1), meer.plan().feldMitte(1), 9).bescheid()),
                new Fall("Wolkeninsel", () -> { },
                        () -> wolken.nehmen(WOLKEN, bert, 9).bescheid()),
                new Fall("Biom", () -> wolken.nehmen(WOLKEN, bert, 9), () -> {
                    var insel = echt.besitzIn(WOLKEN, Art.WOLKE)
                            .getFirst();
                    return biome.setze(WOLKEN, bert, himmel.feldMitte(insel.x()),
                            himmel.feldMitte(insel.z()), "swamp").bescheid();
                }));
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
            for (int nummer = 0; nummer < 5; nummer++) {
                for (int schritt = 1; schritt <= 2; schritt++) {
                    datenbank.leereAlles();
                    var lager = new ZwischenspeicherLager(new MariaLager(datenbank));
                    Kasse kasse = new MariaKasse(datenbank, 1_000_000L);
                    Zugattrappe zug = new Zugattrappe(new Datenbankzug(datenbank, lager,
                            new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank))));
                    Fall fall = faelle(zug, datenbank, lager, kasse).get(nummer);
                    kasse.eroeffne(bert);
                    fall.vorher().run();
                    String wo = fall.name() + ", Schritt " + schritt;
                    List<String> vorher = bestand(datenbank);
                    long geld = kasse.guthaben(bert);
                    zug.neu();
                    zug.wirftNach(schritt, new IllegalStateException("Probe"));

                    String bescheid;
                    try {
                        bescheid = fall.tat().get().name();
                    } catch (IllegalStateException geworfen) {
                        bescheid = "GESTOERT";
                    }

                    assertEquals("GESTOERT", bescheid, wo);
                    assertEquals(vorher, bestand(datenbank), wo);
                    zug.neu();
                    assertEquals("ERTEILT", fall.tat().get().name(), wo);
                    assertEquals(4, zug.mitschrift().size(),
                            "Beginn, zwei Schritte, Ende: " + zug.mitschrift());
                    assertEquals(true, kasse.guthaben(bert) < geld, wo + " kostet etwas");
                }
            }
        }
    }
}
