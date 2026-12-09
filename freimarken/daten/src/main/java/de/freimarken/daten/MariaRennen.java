package de.freimarken.daten;

import de.freimarken.kern.Rennablage;
import de.freimarken.kern.Rennstrecke;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Rennen in MariaDB - die zweite Umsetzung desselben Vertrags (sechs Tabellen
 * {@code rennen_*}).
 *
 * <p>Was sie halten muss, steht in {@link Rennablage} und wird von {@code RennVertrag}
 * geprueft, denselben Proben wie {@code SpeicherRennen}. Die Bauart ist die von
 * {@link MariaFunde} und {@link MariaWettbewerb}:
 *
 * <ul>
 *   <li><b>Die Riegel sind {@code INSERT IGNORE} ohne Abfrage davor</b> - erstes Ziel,
 *       Wochenpreis, Anmeldung und Abrechnung. Null geschriebene Zeilen werden
 *       nachgeprueft: {@code IGNORE} verschluckt auch andere Fehler.</li>
 *   <li><b>Die Bestzeit wird gelesen und dann geschrieben</b> - ohne Riegel, denn an ihr
 *       haengt kein Geld; gerufen wird sie im Zug des Rennbuchs, im Hauptfaden.</li>
 *   <li><b>Jede Zeit in UTC</b>, der Zeitpunkt kommt aus Java.</li>
 * </ul>
 */
public final class MariaRennen implements Rennablage {

    private static final String ORDNUNG = " ORDER BY zeit_ms, gefahren_am, spieler";

    private final Datenbank datenbank;

    public MariaRennen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Optional<Zeitzeile> bestzeit(UUID spieler, String strecke) {
        Rennablage.pruefePflicht(spieler);
        String name = name(strecke);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT spieler, strecke, zeit_ms, gefahren_am, pferd_stufe FROM rennen_bestzeit"
                        + " WHERE strecke = ? AND spieler = ?")) {
            anfrage.setString(1, name);
            anfrage.setString(2, spieler.toString());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                return ergebnis.next() ? Optional.of(zeile(ergebnis)) : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bestzeit nicht lesbar: " + spieler + "/" + name,
                    fehler);
        }
    }

    @Override
    public Optional<Long> merkeZeit(UUID spieler, String strecke, LocalDate woche,
                                    long zeitMs, Instant jetzt, Integer pferdStufe) {
        Rennablage.pruefePflicht(spieler, woche, jetzt);
        if (zeitMs < 0L) {
            throw new IllegalArgumentException("Eine Zeit unter null: " + zeitMs);
        }
        String name = name(strecke);
        Optional<Long> vorher = bestzeit(spieler, name).map(Zeitzeile::zeitMs);
        try {
            if (vorher.isEmpty()) {
                schreibe("INSERT INTO rennen_bestzeit (strecke, spieler, zeit_ms, gefahren_am,"
                        + " pferd_stufe) VALUES (?, ?, ?, ?, ?)", name, spieler, zeitMs, jetzt,
                        pferdStufe);
            } else if (zeitMs < vorher.get()) {
                try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                        "UPDATE rennen_bestzeit SET zeit_ms = ?, gefahren_am = ?,"
                                + " pferd_stufe = ? WHERE strecke = ? AND spieler = ?")) {
                    anfrage.setLong(1, zeitMs);
                    anfrage.setObject(2, utc(jetzt));
                    stufe(anfrage, 3, pferdStufe);
                    anfrage.setString(4, name);
                    anfrage.setString(5, spieler.toString());
                    anfrage.executeUpdate();
                }
            }
            // Die Wochenzeit in EINER Anweisung: neu, oder besser als die der Woche. Die
            // Reihenfolge der Zuweisungen traegt: erst gefahren_am mit der ALTEN Zeit
            // vergleichen, dann die Zeit setzen. Die Pferdestufe [C10] wie gefahren_am.
            try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                    "INSERT INTO rennen_wochenzeit (woche, strecke, spieler, zeit_ms,"
                            + " gefahren_am, pferd_stufe) VALUES (?, ?, ?, ?, ?, ?)"
                            + " ON DUPLICATE KEY UPDATE"
                            + " gefahren_am = IF(VALUES(zeit_ms) < zeit_ms,"
                            + " VALUES(gefahren_am), gefahren_am),"
                            + " pferd_stufe = IF(VALUES(zeit_ms) < zeit_ms,"
                            + " VALUES(pferd_stufe), pferd_stufe),"
                            + " zeit_ms = LEAST(zeit_ms, VALUES(zeit_ms))")) {
                anfrage.setObject(1, woche);
                anfrage.setString(2, name);
                anfrage.setString(3, spieler.toString());
                anfrage.setLong(4, zeitMs);
                anfrage.setObject(5, utc(jetzt));
                stufe(anfrage, 6, pferdStufe);
                anfrage.executeUpdate();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Zeit nicht schreibbar: " + spieler + "/" + name,
                    fehler);
        }
        return vorher;
    }

    @Override
    public List<Zeitzeile> bestzeiten(String strecke, int hoechstens) {
        String name = name(strecke);
        if (hoechstens <= 0) {
            return List.of();
        }
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT spieler, strecke, zeit_ms, gefahren_am, pferd_stufe FROM rennen_bestzeit"
                        + " WHERE strecke = ?" + ORDNUNG + " LIMIT ?")) {
            anfrage.setString(1, name);
            anfrage.setInt(2, hoechstens);
            return liste(anfrage);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bestzeiten nicht lesbar: " + name, fehler);
        }
    }

    @Override
    public int platz(UUID spieler, String strecke) {
        Optional<Zeitzeile> eigene = bestzeit(spieler, strecke);
        if (eigene.isEmpty()) {
            return 0;
        }
        Zeitzeile zeile = eigene.get();
        // Dieselbe Ordnung wie die Liste: besser, oder gleich schnell und frueher, oder
        // gleich schnell, gleich frueh und die kleinere Kennung.
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT COUNT(*) FROM rennen_bestzeit WHERE strecke = ? AND (zeit_ms < ?"
                        + " OR (zeit_ms = ? AND gefahren_am < ?)"
                        + " OR (zeit_ms = ? AND gefahren_am = ? AND spieler < ?))")) {
            anfrage.setString(1, zeile.strecke());
            anfrage.setLong(2, zeile.zeitMs());
            anfrage.setLong(3, zeile.zeitMs());
            anfrage.setObject(4, utc(zeile.am()));
            anfrage.setLong(5, zeile.zeitMs());
            anfrage.setObject(6, utc(zeile.am()));
            anfrage.setString(7, spieler.toString());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1) + 1;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Platz nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public int fahrer(String strecke) {
        String name = name(strecke);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT COUNT(*) FROM rennen_bestzeit WHERE strecke = ?")) {
            anfrage.setString(1, name);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fahrer nicht zaehlbar: " + name, fehler);
        }
    }

    @Override
    public Optional<Zeitzeile> wochenbester(String strecke, LocalDate woche) {
        Rennablage.pruefePflicht(woche);
        String name = name(strecke);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT spieler, strecke, zeit_ms, gefahren_am, pferd_stufe FROM rennen_wochenzeit"
                        + " WHERE woche = ? AND strecke = ?" + ORDNUNG + " LIMIT 1")) {
            anfrage.setObject(1, woche);
            anfrage.setString(2, name);
            List<Zeitzeile> eine = liste(anfrage);
            return eine.isEmpty() ? Optional.empty() : Optional.of(eine.get(0));
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wochenzeit nicht lesbar: " + name, fehler);
        }
    }

    @Override
    public List<Zeitzeile> wochenbeste(String strecke, LocalDate woche, int hoechstens) {
        Rennablage.pruefePflicht(woche);
        String name = name(strecke);
        if (hoechstens <= 0) {
            return List.of();
        }
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT spieler, strecke, zeit_ms, gefahren_am, pferd_stufe FROM rennen_wochenzeit"
                        + " WHERE woche = ? AND strecke = ?" + ORDNUNG + " LIMIT ?")) {
            anfrage.setObject(1, woche);
            anfrage.setString(2, name);
            anfrage.setInt(3, hoechstens);
            return liste(anfrage);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wochenzeiten nicht lesbar: " + name, fehler);
        }
    }

    @Override
    public boolean merkeErstesZiel(UUID spieler, String strecke, Instant jetzt) {
        Rennablage.pruefePflicht(spieler, jetzt);
        String name = name(strecke);
        return riegel("INSERT IGNORE INTO rennen_erstes_ziel (spieler, strecke, erreicht_am)"
                        + " VALUES (?, ?, ?)",
                "SELECT 1 FROM rennen_erstes_ziel WHERE spieler = ? AND strecke = ?",
                anfrage -> {
                    anfrage.setString(1, spieler.toString());
                    anfrage.setString(2, name);
                    anfrage.setObject(3, utc(jetzt));
                },
                anfrage -> {
                    anfrage.setString(1, spieler.toString());
                    anfrage.setString(2, name);
                }, "Erstes Ziel " + spieler + "/" + name);
    }

    @Override
    public boolean merkeWochenpreis(LocalDate woche, String strecke, UUID spieler,
                                    long zeitMs, Instant jetzt) {
        Rennablage.pruefePflicht(woche, spieler, jetzt);
        String name = name(strecke);
        return riegel("INSERT IGNORE INTO rennen_wochenpreis (woche, strecke, spieler, zeit_ms,"
                        + " vergeben_am) VALUES (?, ?, ?, ?, ?)",
                "SELECT 1 FROM rennen_wochenpreis WHERE woche = ? AND strecke = ?",
                anfrage -> {
                    anfrage.setObject(1, woche);
                    anfrage.setString(2, name);
                    anfrage.setString(3, spieler.toString());
                    anfrage.setLong(4, zeitMs);
                    anfrage.setObject(5, utc(jetzt));
                },
                anfrage -> {
                    anfrage.setObject(1, woche);
                    anfrage.setString(2, name);
                }, "Wochenpreis " + woche + "/" + name);
    }

    @Override
    public boolean wochenpreisVergeben(LocalDate woche, String strecke) {
        Rennablage.pruefePflicht(woche);
        String name = name(strecke);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT 1 FROM rennen_wochenpreis WHERE woche = ? AND strecke = ?")) {
            anfrage.setObject(1, woche);
            anfrage.setString(2, name);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                return ergebnis.next();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wochenpreis nicht lesbar: " + woche + "/" + name,
                    fehler);
        }
    }

    @Override
    public int raeumeWochen(LocalDate vor) {
        Rennablage.pruefePflicht(vor);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "DELETE FROM rennen_wochenzeit WHERE woche < ?")) {
            anfrage.setObject(1, vor);
            return anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wochenzeiten nicht loeschbar vor " + vor, fehler);
        }
    }

    @Override
    public int vergiss(UUID spieler, String strecke) {
        Rennablage.pruefePflicht(spieler);
        String nur = strecke == null ? null : name(strecke);
        int weg = 0;
        try {
            for (String tabelle : List.of("rennen_bestzeit", "rennen_wochenzeit",
                    "rennen_erstes_ziel")) {
                try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                        "DELETE FROM " + tabelle + " WHERE spieler = ?"
                                + (nur == null ? "" : " AND strecke = ?"))) {
                    anfrage.setString(1, spieler.toString());
                    if (nur != null) {
                        anfrage.setString(2, nur);
                    }
                    weg += anfrage.executeUpdate();
                }
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Zeiten nicht loeschbar: " + spieler, fehler);
        }
        return weg;
    }

    @Override
    public boolean meldeAn(String lauf, Instant beginn, UUID spieler, long eingezahlt,
                           Instant jetzt) {
        Rennablage.pruefePflicht(beginn, spieler, jetzt);
        String schluessel = Rennablage.pruefeLauf(lauf);
        if (eingezahlt < 0L) {
            throw new IllegalArgumentException("Ein Startgeld unter null: " + eingezahlt);
        }
        return riegel("INSERT IGNORE INTO rennen_anmeldung (lauf, spieler, beginn, eingezahlt,"
                        + " angemeldet_am) VALUES (?, ?, ?, ?, ?)",
                "SELECT 1 FROM rennen_anmeldung WHERE lauf = ? AND spieler = ?",
                anfrage -> {
                    anfrage.setString(1, schluessel);
                    anfrage.setString(2, spieler.toString());
                    anfrage.setObject(3, utc(beginn));
                    anfrage.setLong(4, eingezahlt);
                    anfrage.setObject(5, utc(jetzt));
                },
                anfrage -> {
                    anfrage.setString(1, schluessel);
                    anfrage.setString(2, spieler.toString());
                }, "Anmeldung " + schluessel + "/" + spieler);
    }

    @Override
    public List<Anmeldung> anmeldungen(String lauf) {
        String schluessel = Rennablage.pruefeLauf(lauf);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT spieler, eingezahlt, angemeldet_am FROM rennen_anmeldung"
                        + " WHERE lauf = ? ORDER BY angemeldet_am, spieler")) {
            anfrage.setString(1, schluessel);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                List<Anmeldung> alle = new ArrayList<>();
                while (ergebnis.next()) {
                    alle.add(new Anmeldung(UUID.fromString(ergebnis.getString("spieler")),
                            ergebnis.getLong("eingezahlt"),
                            zeitpunkt(ergebnis.getObject("angemeldet_am",
                                    LocalDateTime.class))));
                }
                return List.copyOf(alle);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Anmeldungen nicht lesbar: " + schluessel,
                    fehler);
        }
    }

    @Override
    public Optional<Long> streiche(String lauf, UUID spieler) {
        Rennablage.pruefePflicht(spieler);
        String schluessel = Rennablage.pruefeLauf(lauf);
        try {
            Long eingezahlt = null;
            try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                    "SELECT eingezahlt FROM rennen_anmeldung WHERE lauf = ? AND spieler = ?")) {
                anfrage.setString(1, schluessel);
                anfrage.setString(2, spieler.toString());
                try (ResultSet ergebnis = anfrage.executeQuery()) {
                    if (ergebnis.next()) {
                        eingezahlt = ergebnis.getLong(1);
                    }
                }
            }
            if (eingezahlt == null) {
                return Optional.empty();
            }
            // Das DELETE ist der Riegel: Nur wer die Zeile wirklich loescht, erstattet.
            try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                    "DELETE FROM rennen_anmeldung WHERE lauf = ? AND spieler = ?")) {
                anfrage.setString(1, schluessel);
                anfrage.setString(2, spieler.toString());
                return anfrage.executeUpdate() == 1 ? Optional.of(eingezahlt)
                        : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Anmeldung nicht streichbar: " + schluessel + "/"
                    + spieler, fehler);
        }
    }

    @Override
    public boolean merkeAbgerechnet(String lauf, Instant jetzt) {
        Rennablage.pruefePflicht(jetzt);
        String schluessel = Rennablage.pruefeLauf(lauf);
        return riegel("INSERT IGNORE INTO rennen_lauf (lauf, abgerechnet_am) VALUES (?, ?)",
                "SELECT 1 FROM rennen_lauf WHERE lauf = ?",
                anfrage -> {
                    anfrage.setString(1, schluessel);
                    anfrage.setObject(2, utc(jetzt));
                },
                anfrage -> anfrage.setString(1, schluessel), "Abrechnung " + schluessel);
    }

    @Override
    public boolean istAbgerechnet(String lauf) {
        String schluessel = Rennablage.pruefeLauf(lauf);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT 1 FROM rennen_lauf WHERE lauf = ?")) {
            anfrage.setString(1, schluessel);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                return ergebnis.next();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Abrechnung nicht lesbar: " + schluessel, fehler);
        }
    }

    @Override
    public List<String> offeneLaeufe(Instant beginnVor) {
        Rennablage.pruefePflicht(beginnVor);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT DISTINCT a.lauf FROM rennen_anmeldung a LEFT JOIN rennen_lauf l"
                        + " ON l.lauf = a.lauf WHERE l.lauf IS NULL AND a.beginn < ?"
                        + " ORDER BY a.lauf")) {
            anfrage.setObject(1, utc(beginnVor));
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                List<String> offen = new ArrayList<>();
                while (ergebnis.next()) {
                    offen.add(ergebnis.getString(1));
                }
                return List.copyOf(offen);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Offene Rennen nicht lesbar", fehler);
        }
    }

    /** Eine Anweisung, die ihre Werte selbst setzt. */
    private interface Setzer {
        void setze(PreparedStatement anfrage) throws SQLException;
    }

    /**
     * Ein Riegel: {@code INSERT IGNORE}, und bei null geschriebenen Zeilen die Nachpruefung,
     * ob die Zeile wirklich schon da ist - sonst hat {@code IGNORE} einen anderen Fehler
     * verschluckt.
     */
    private boolean riegel(String schreiben, String nachsehen, Setzer werte,
                           Setzer schluessel, String was) {
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(schreiben)) {
            werte.setze(anfrage);
            if (anfrage.executeUpdate() == 1) {
                return true;
            }
            try (PreparedStatement pruefung =
                    datenbank.verbindung().prepareStatement(nachsehen)) {
                schluessel.setze(pruefung);
                try (ResultSet ergebnis = pruefung.executeQuery()) {
                    if (!ergebnis.next()) {
                        throw new IllegalStateException(was + " nicht schreibbar - null Zeilen"
                                + " geschrieben, und die Zeile steht trotzdem nicht da.");
                    }
                }
            }
            return false;
        } catch (SQLException fehler) {
            throw new IllegalStateException(was + " nicht schreibbar", fehler);
        }
    }

    private void schreibe(String sql, String strecke, UUID spieler, long zeitMs, Instant am,
                          Integer pferdStufe) throws SQLException {
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(sql)) {
            anfrage.setString(1, strecke);
            anfrage.setString(2, spieler.toString());
            anfrage.setLong(3, zeitMs);
            anfrage.setObject(4, utc(am));
            stufe(anfrage, 5, pferdStufe);
            anfrage.executeUpdate();
        }
    }

    /** Die Pferdestufe [C10] - NULL ausser beim Pferderennen. */
    private static void stufe(PreparedStatement anfrage, int stelle, Integer pferdStufe)
            throws SQLException {
        if (pferdStufe == null) {
            anfrage.setNull(stelle, java.sql.Types.TINYINT);
        } else {
            anfrage.setInt(stelle, pferdStufe);
        }
    }

    private static List<Zeitzeile> liste(PreparedStatement anfrage) throws SQLException {
        try (ResultSet ergebnis = anfrage.executeQuery()) {
            List<Zeitzeile> zeilen = new ArrayList<>();
            while (ergebnis.next()) {
                zeilen.add(zeile(ergebnis));
            }
            return List.copyOf(zeilen);
        }
    }

    private static Zeitzeile zeile(ResultSet ergebnis) throws SQLException {
        int stufe = ergebnis.getInt("pferd_stufe");
        Integer pferdStufe = ergebnis.wasNull() ? null : stufe;
        return new Zeitzeile(UUID.fromString(ergebnis.getString("spieler")),
                ergebnis.getString("strecke"), ergebnis.getLong("zeit_ms"),
                zeitpunkt(ergebnis.getObject("gefahren_am", LocalDateTime.class)), pferdStufe);
    }

    private static LocalDateTime utc(Instant zeitpunkt) {
        return LocalDateTime.ofInstant(zeitpunkt, ZoneOffset.UTC);
    }

    private static Instant zeitpunkt(LocalDateTime utc) {
        return utc.toInstant(ZoneOffset.UTC);
    }

    private static String name(String strecke) {
        return Rennablage.pruefeName(strecke, Rennstrecke.HOECHSTE_SCHLUESSELLAENGE);
    }
}
