package de.freimarken.daten;

import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Wappenablage in MariaDB [08.12.2026, E6] - Tabelle {@code wappen}, der Riegel "dasselbe
 * Bild nur einmal" ist der UNIQUE-Schluessel {@code uq_wappen_bild} auf dem Fingerabdruck.
 *
 * <p>Ersetzt wird nur mit der gelesenen Version in der Bedingung; eine Verletzung des
 * Schluessels ist kein Wurf, sondern {@link Wappenablage.Lage#BELEGT}. Das Bild (PNG) legt
 * die Ablage selbst dazu - die Spielerseite liest es nur.
 */
public final class MariaWappen implements Wappenablage {

    private static final String SPALTEN = "traeger, art, grund, zeichen, eingetragen,"
            + " geaendert, version";
    private static final String LIES = "SELECT " + SPALTEN + " FROM wappen WHERE traeger = ?";
    private static final String TRAEGER = "SELECT traeger FROM wappen WHERE fingerabdruck = ?";
    private static final String NEU = "INSERT INTO wappen (traeger, art, grund, zeichen,"
            + " fingerabdruck, bild, eingetragen, geaendert, version)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)";
    private static final String ERSETZE = "UPDATE wappen SET art = ?, grund = ?, zeichen = ?,"
            + " fingerabdruck = ?, bild = ?, geaendert = ?, version = version + 1"
            + " WHERE traeger = ? AND version = ?";
    private static final String LOESCHE = "DELETE FROM wappen WHERE traeger = ?";
    private static final String ZURUECK = "UPDATE wappen SET art = ?, grund = ?, zeichen = ?,"
            + " fingerabdruck = ?, bild = ?, eingetragen = ?, geaendert = ?,"
            + " version = version + 1 WHERE traeger = ?";

    private final Datenbank datenbank;

    public MariaWappen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Optional<Eintrag> lies(UUID traeger) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LIES)) {
            a.setString(1, traeger.toString());
            try (ResultSet e = a.executeQuery()) {
                if (!e.next()) {
                    return Optional.empty();
                }
                Optional<Wappen> wappen = Wappen.aus(e.getString(3), e.getString(4));
                if (wappen.isEmpty()) {
                    throw new IllegalStateException("Das Wappen von " + traeger
                            + " ist nicht mehr lesbar (Form oder Farbe unbekannt)");
                }
                return Optional.of(new Eintrag(traeger, e.getString(2), wappen.get(),
                        e.getObject(5, LocalDateTime.class).toInstant(ZoneOffset.UTC),
                        e.getObject(6, LocalDateTime.class).toInstant(ZoneOffset.UTC),
                        e.getLong(7)));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wappen nicht lesbar: " + traeger, fehler);
        }
    }

    @Override
    public Optional<UUID> traegerVon(String fingerabdruck) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(TRAEGER)) {
            a.setString(1, fingerabdruck);
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? Optional.of(UUID.fromString(e.getString(1)))
                        : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wappenrolle nicht lesbar", fehler);
        }
    }

    @Override
    public Lage lege(UUID traeger, String art, Wappen wappen, Optional<Eintrag> vorher,
                     Instant jetzt) {
        byte[] bild = wappen.png(BILDGROESSE);
        try {
            if (vorher.isEmpty()) {
                try (PreparedStatement a = datenbank.verbindung().prepareStatement(NEU)) {
                    a.setString(1, traeger.toString());
                    a.setString(2, art);
                    a.setString(3, wappen.grund());
                    a.setString(4, wappen.zeichentext());
                    a.setString(5, wappen.fingerabdruck());
                    a.setBytes(6, bild);
                    a.setObject(7, utc(jetzt));
                    a.setObject(8, utc(jetzt));
                    a.executeUpdate();
                    return Lage.GELEGT;
                }
            }
            try (PreparedStatement a = datenbank.verbindung().prepareStatement(ERSETZE)) {
                a.setString(1, art);
                a.setString(2, wappen.grund());
                a.setString(3, wappen.zeichentext());
                a.setString(4, wappen.fingerabdruck());
                a.setBytes(5, bild);
                a.setObject(6, utc(jetzt));
                a.setString(7, traeger.toString());
                a.setLong(8, vorher.get().version());
                return a.executeUpdate() == 1 ? Lage.GELEGT : Lage.VERALTET;
            }
        } catch (SQLIntegrityConstraintViolationException verletzt) {
            // Zwei Schluessel koennen anschlagen: der Traeger (beim Einfuegen schon da) oder
            // das Bild (ein anderer traegt es). Wer das Bild hat, entscheidet.
            Optional<UUID> hat = traegerVon(wappen.fingerabdruck());
            return hat.isPresent() && !hat.get().equals(traeger) ? Lage.BELEGT
                    : Lage.VERALTET;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wappen nicht schreibbar: " + traeger, fehler);
        }
    }

    @Override
    public boolean nimmZurueck(UUID traeger, Optional<Eintrag> vorher) {
        try {
            if (vorher.isEmpty()) {
                try (PreparedStatement a = datenbank.verbindung().prepareStatement(LOESCHE)) {
                    a.setString(1, traeger.toString());
                    return a.executeUpdate() == 1;
                }
            }
            Eintrag alt = vorher.get();
            try (PreparedStatement a = datenbank.verbindung().prepareStatement(ZURUECK)) {
                a.setString(1, alt.art());
                a.setString(2, alt.wappen().grund());
                a.setString(3, alt.wappen().zeichentext());
                a.setString(4, alt.wappen().fingerabdruck());
                a.setBytes(5, alt.wappen().png(BILDGROESSE));
                a.setObject(6, utc(alt.eingetragen()));
                a.setObject(7, utc(alt.geaendert()));
                a.setString(8, traeger.toString());
                return a.executeUpdate() == 1;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wappen nicht zuruecknehmbar: " + traeger, fehler);
        }
    }

    private static LocalDateTime utc(Instant t) {
        return LocalDateTime.ofInstant(t, ZoneOffset.UTC);
    }
}
