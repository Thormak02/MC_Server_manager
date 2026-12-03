package de.freimarken.daten;

import de.freimarken.kern.Chronikablage;
import de.freimarken.kern.Chronikart;
import de.freimarken.kern.Chronikzeile;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Die Chronik in MariaDB. Haelt denselben {@code ChronikVertrag} wie die im Arbeitsspeicher. */
public final class MariaChronik implements Chronikablage {

    private final Abfrage abfrage;

    public MariaChronik(Datenbank datenbank) {
        this.abfrage = new Abfrage(datenbank, "Die Chronik ging nicht");
    }

    /** {@code IGNORE} kuerzt zu lange Werte stumm; die Laengen prueft {@link Chronikzeile}. */
    @Override
    public boolean merke(Chronikzeile neue) {
        return abfrage.schreibe("INSERT IGNORE INTO chronik (art, bezug, am, name, welt, spieler,"
                        + " wert, verborgen) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                neue.art().schluessel(), neue.bezug(), neue.am(), neue.name(), neue.welt(),
                neue.spieler(), neue.wert(), neue.verborgen()) > 0;
    }

    @Override
    public List<Chronikzeile> alle() {
        return abfrage.lies(MariaChronik::zeile, "SELECT nummer, art, bezug, am, name, welt,"
                + " spieler, wert, verborgen FROM chronik ORDER BY nummer").stream()
                .flatMap(Optional::stream).toList();
    }

    @Override
    public boolean verbirg(Chronikart art, String bezug) {
        return abfrage.schreibe("UPDATE chronik SET name = '', spieler = NULL, verborgen = 1"
                + " WHERE art = ? AND bezug = ?", art.schluessel(), bezug) > 0;
    }

    /** Leer bei einer Art, die nur ein neueres Jar kennt. */
    private static Optional<Chronikzeile> zeile(ResultSet zeile) throws SQLException {
        Optional<Chronikart> art = Chronikart.ausSchluessel(zeile.getString("art"));
        if (art.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Chronikzeile(zeile.getLong("nummer"), art.get(),
                zeile.getString("bezug"), Abfrage.zeit(zeile, "am"), zeile.getString("name"),
                zeile.getString("welt"), Abfrage.kennung(zeile, "spieler"),
                zeile.getObject("wert", Long.class), zeile.getBoolean("verborgen")));
    }
}
