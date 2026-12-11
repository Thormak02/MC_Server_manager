package de.freimarken.daten;

import de.freimarken.kern.Kosmetikablage;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikstueck;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * Die Kosmetik in MariaDB - die zweite Umsetzung desselben Vertrags (Plan 15 Zeile 18a,
 * Tabellen {@code kosmetik_besitz} und {@code kosmetik_auswahl}, Schritte 48 und 49).
 *
 * <p>Was sie halten muss, steht in {@link Kosmetikablage} und wird von
 * {@code KosmetikVertrag} geprueft, denselben Proben wie {@code SpeicherKosmetik}.
 *
 * <p><b>Die Regeln stehen in der Datenbank, nicht hier.</b> Den Doppelkauf haelt der
 * Primaerschluessel von {@code kosmetik_besitz}: {@link #erwirb} ist ein schlichtes
 * {@code INSERT}, und nur dessen Zusammenstoss heisst "schon im Besitz". Dass nur
 * angelegt wird, was besessen wird, haelt der Fremdschluessel von
 * {@code kosmetik_auswahl}: {@link #waehle} versucht es und prallt ab. Dass eine
 * Ruecknahme die Auswahl mitnimmt, haelt sein {@code ON DELETE CASCADE}. Ein Lesen davor
 * und ein Schreiben danach liessen zwei gleichzeitige Kaeufe beide durch.
 *
 * <p><b>Jede Loeschung nennt den Traeger in der Bedingung.</b> {@code MariaKosmetikTest}
 * haelt das am Wortlaut der Saetze.
 *
 * <p><b>Eine Zeile mit einer Art, die dieses Jar nicht kennt, wird beim Lesen
 * uebergangen</b> - geschrieben hat sie ein neueres Jar auf derselben Datenbank. Sie ist
 * nicht zu sehen, bleibt aber stehen und ist wieder da, sobald das neuere Jar laeuft. Ein
 * Wurf an ihrer Stelle naehme dem Spieler auch alles andere, was er traegt. Dasselbe gilt
 * fuer eine Besitzzeile, deren Posten oder Werte die Regeln DIESES Jars nicht erfuellen -
 * etwa ein Name nach einer gelockerten Schluesselregel: Sie wird uebergangen, nicht
 * geworfen.
 *
 * <p>Zeiten ueber {@link Datenbank#utcKalender()}.
 */
public final class MariaKosmetik implements Kosmetikablage {

    /**
     * Die Arten, die mit der Stadt enden - aus {@link Kosmetikart#traeger()} gerechnet
     * und nicht aufgezaehlt. Aus DERSELBEN Liste kommen die Platzhalter von
     * {@link #STADT_BEENDEN} und die Werte, die an sie gebunden werden.
     */
    private static final List<Kosmetikart> STADTARTEN = stadtarten();

    /** Die Spalten namentlich und nie {@code SELECT *}. */
    private static final String BESITZ_LESEN = "SELECT traeger, art, posten,"
            + " bezahlt_von, preis, am FROM kosmetik_besitz WHERE traeger = ?";

    /** Dieselben Spalten wie {@link #BESITZ_LESEN}, nach dem ZAHLER [37d]. */
    private static final String BEZAHLT_LESEN = "SELECT traeger, art, posten,"
            + " bezahlt_von, preis, am FROM kosmetik_besitz WHERE bezahlt_von = ?";

    private static final String AUSWAHL_LESEN = "SELECT art, posten FROM"
            + " kosmetik_auswahl WHERE traeger = ?";

    /** Die Platzhalter der Arten haengt {@link #auswahlAller} an. */
    private static final String AUSWAHL_ALLER = "SELECT traeger, art, posten FROM"
            + " kosmetik_auswahl WHERE art IN ";

    private static final String ERWERBEN = "INSERT INTO kosmetik_besitz (traeger, art,"
            + " posten, bezahlt_von, preis, am) VALUES (?, ?, ?, ?, ?, ?)";

    /** Die Auswahl geht ueber das {@code ON DELETE CASCADE} mit. */
    private static final String ZURUECKNEHMEN = "DELETE FROM kosmetik_besitz WHERE"
            + " traeger = ? AND art = ? AND posten = ?";

    /**
     * Anlegen oder ersetzen - der Posten zweimal gebunden statt mit {@code VALUES(posten)}
     * gelesen, dialektfrei wie in {@code MariaRaenge}.
     */
    private static final String WAEHLEN = "INSERT INTO kosmetik_auswahl (traeger, art,"
            + " posten) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE posten = ?";

    /** Mit dem Posten in der Bedingung: abgelegt wird nur, was GENAU so angelegt ist. */
    private static final String ABLEGEN = "DELETE FROM kosmetik_auswahl WHERE"
            + " traeger = ? AND art = ? AND posten = ?";

    private static final String STADT_BEENDEN = "DELETE FROM kosmetik_besitz WHERE"
            + " traeger = ? AND art IN " + platzhalter(STADTARTEN.size());

    /** Nach Art UND Posten gruppiert - derselbe Name unter zwei Arten sind zwei Zeilen. */
    private static final String ANGELEGT_ZAEHLEN = "SELECT art, posten, COUNT(*) AS anzahl"
            + " FROM kosmetik_auswahl GROUP BY art, posten";

    private final Datenbank datenbank;

    public MariaKosmetik(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public List<Kosmetikstueck> besitz(UUID traeger) {
        Kosmetikablage.pruefePflichten(traeger);
        return stuecke(BESITZ_LESEN, traeger);
    }

    @Override
    public List<Kosmetikstueck> bezahltVon(UUID zahler) {
        Kosmetikablage.pruefePflichten(zahler);
        return stuecke(BEZAHLT_LESEN, zahler);
    }

    /**
     * Die Stuecke einer Abfrage mit EINER gebundenen Kennung - fuer {@link #besitz} und
     * {@link #bezahltVon}, eine Stelle fuer das Bauen der Zeilen.
     */
    private List<Kosmetikstueck> stuecke(String abfrage, UUID kennung) {
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(abfrage)) {
            anfrage.setString(1, kennung.toString());
            List<Kosmetikstueck> seine = new ArrayList<>();
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                while (ergebnis.next()) {
                    Optional<Kosmetikart> art =
                            Kosmetikart.ausSchluessel(ergebnis.getString("art"));
                    if (art.isEmpty()) {
                        continue;
                    }
                    try {
                        seine.add(new Kosmetikstueck(
                                UUID.fromString(ergebnis.getString("traeger")),
                                art.get(),
                                ergebnis.getString("posten"),
                                UUID.fromString(ergebnis.getString("bezahlt_von")),
                                ergebnis.getLong("preis"),
                                ergebnis.getTimestamp("am", Datenbank.utcKalender())
                                        .toInstant()));
                    } catch (IllegalArgumentException unbrauchbar) {
                        // Eine Zeile, die dieses Jar nicht bauen kann - uebergangen wie eine
                        // unbekannte Art, siehe den Klassenkopf. Sie bleibt stehen.
                    }
                }
            }
            return Kosmetikablage.geordnet(seine);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Lesen der Kosmetik von "
                    + kennung, fehler);
        }
    }

    @Override
    public Map<Kosmetikart, String> auswahl(UUID traeger) {
        Kosmetikablage.pruefePflichten(traeger);
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(AUSWAHL_LESEN)) {
            anfrage.setString(1, traeger.toString());
            Map<Kosmetikart, String> seine = new EnumMap<>(Kosmetikart.class);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                while (ergebnis.next()) {
                    Optional<Kosmetikart> art =
                            Kosmetikart.ausSchluessel(ergebnis.getString("art"));
                    if (art.isPresent()) {
                        seine.put(art.get(), ergebnis.getString("posten"));
                    }
                }
            }
            return Collections.unmodifiableMap(seine);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Lesen der angelegten"
                    + " Kosmetik von " + traeger, fehler);
        }
    }

    @Override
    public Map<UUID, Map<Kosmetikart, String>> auswahlAller(Set<Kosmetikart> arten) {
        Kosmetikablage.pruefePflichten(arten);
        if (arten.isEmpty()) {
            // Ohne Arten gibt es nichts zu fragen - und "IN ()" ist kein SQL.
            return Map.of();
        }
        List<Kosmetikart> gefragt = new ArrayList<>(arten);
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(AUSWAHL_ALLER + platzhalter(gefragt.size()))) {
            for (int i = 0; i < gefragt.size(); i++) {
                anfrage.setString(i + 1, gefragt.get(i).schluessel());
            }
            Map<UUID, Map<Kosmetikart, String>> alle = new HashMap<>();
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                while (ergebnis.next()) {
                    Optional<Kosmetikart> art =
                            Kosmetikart.ausSchluessel(ergebnis.getString("art"));
                    if (art.isEmpty()) {
                        continue;
                    }
                    alle.computeIfAbsent(UUID.fromString(ergebnis.getString("traeger")),
                            t -> new EnumMap<>(Kosmetikart.class))
                            .put(art.get(), ergebnis.getString("posten"));
                }
            }
            Map<UUID, Map<Kosmetikart, String>> fertig = new HashMap<>();
            alle.forEach((traeger, seine) ->
                    fertig.put(traeger, Collections.unmodifiableMap(seine)));
            return Collections.unmodifiableMap(fertig);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Lesen der angelegten"
                    + " Kosmetik aller Traeger", fehler);
        }
    }

    @Override
    public boolean erwirb(Kosmetikstueck stueck) {
        Kosmetikablage.pruefePflichten(stueck);
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(ERWERBEN)) {
            anfrage.setString(1, stueck.traeger().toString());
            anfrage.setString(2, stueck.art().schluessel());
            anfrage.setString(3, stueck.posten());
            anfrage.setString(4, stueck.bezahltVon().toString());
            anfrage.setLong(5, stueck.preis());
            anfrage.setTimestamp(6, Timestamp.from(stueck.am()), Datenbank.utcKalender());
            anfrage.executeUpdate();
            return true;
        } catch (SQLIntegrityConstraintViolationException schonDa) {
            // Der Primaerschluessel - der Traeger besitzt den Posten schon. Nichts ist
            // geschrieben, und der Kauf bucht nicht ab.
            return false;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Erwerb von "
                    + stueck.posten() + " fuer " + stueck.traeger(), fehler);
        }
    }

    @Override
    public boolean nimmZurueck(UUID traeger, Kosmetikart art, String posten) {
        Kosmetikablage.pruefePflichten(traeger, art, posten);
        return loesche(ZURUECKNEHMEN, traeger, art, posten, "der Ruecknahme");
    }

    @Override
    public boolean waehle(UUID traeger, Kosmetikart art, String posten) {
        Kosmetikablage.pruefePflichten(traeger, art, posten);
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(WAEHLEN)) {
            anfrage.setString(1, traeger.toString());
            anfrage.setString(2, art.schluessel());
            anfrage.setString(3, posten);
            anfrage.setString(4, posten);
            anfrage.executeUpdate();
            return true;
        } catch (SQLIntegrityConstraintViolationException ohneBesitz) {
            // Der Fremdschluessel - der Traeger besitzt den Posten unter dieser Art
            // nicht. Die vorhandene Auswahl steht unveraendert.
            return false;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Anlegen von " + posten
                    + " fuer " + traeger, fehler);
        }
    }

    @Override
    public boolean legeAb(UUID traeger, Kosmetikart art, String posten) {
        Kosmetikablage.pruefePflichten(traeger, art, posten);
        return loesche(ABLEGEN, traeger, art, posten, "dem Ablegen");
    }

    @Override
    public int beendeStadt(UUID kasse) {
        Kosmetikablage.pruefePflichten(kasse);
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(STADT_BEENDEN)) {
            anfrage.setString(1, kasse.toString());
            for (int i = 0; i < STADTARTEN.size(); i++) {
                anfrage.setString(i + 2, STADTARTEN.get(i).schluessel());
            }
            return anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Raeumen der"
                    + " Stadtkosmetik der Kasse " + kasse, fehler);
        }
    }

    @Override
    public Map<Kosmetikart, Map<String, Integer>> angelegtJePosten() {
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(ANGELEGT_ZAEHLEN);
             ResultSet ergebnis = anfrage.executeQuery()) {
            // Geordnet nicht hier und nicht mit ORDER BY, sondern in
            // Kosmetikablage.geordnetGezaehlt - fuer beide Fassungen an einer Stelle.
            Map<Kosmetikart, Map<String, Integer>> zaehlung = new HashMap<>();
            while (ergebnis.next()) {
                Optional<Kosmetikart> art =
                        Kosmetikart.ausSchluessel(ergebnis.getString("art"));
                if (art.isEmpty()) {
                    // Ein neueres Jar - siehe den Klassenkopf.
                    continue;
                }
                zaehlung.computeIfAbsent(art.get(), neu -> new HashMap<>())
                        .put(ergebnis.getString("posten"), ergebnis.getInt("anzahl"));
            }
            return Kosmetikablage.geordnetGezaehlt(zaehlung);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Zaehlen der angelegten"
                    + " Kosmetik", fehler);
        }
    }

    /** Eine Loeschung mit Traeger, Art und Posten in der Bedingung - genau eine Zeile. */
    private boolean loesche(String satz, UUID traeger, Kosmetikart art, String posten,
                            String wobei) {
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(satz)) {
            anfrage.setString(1, traeger.toString());
            anfrage.setString(2, art.schluessel());
            anfrage.setString(3, posten);
            return anfrage.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler bei " + wobei + " von "
                    + posten + " fuer " + traeger, fehler);
        }
    }

    /** Die Arten, die mit der Stadt enden, in der Reihenfolge der Aufzaehlung. */
    private static List<Kosmetikart> stadtarten() {
        List<Kosmetikart> arten = new ArrayList<>();
        for (Kosmetikart art : Kosmetikart.values()) {
            if (art.traeger() == Kosmetikart.Traeger.STADT) {
                arten.add(art);
            }
        }
        return List.copyOf(arten);
    }

    /** {@code (?, ?, ...)} mit so vielen Platzhaltern, wie verlangt. */
    private static String platzhalter(int anzahl) {
        StringJoiner liste = new StringJoiner(", ", "(", ")");
        for (int i = 0; i < anzahl; i++) {
            liste.add("?");
        }
        return liste.toString();
    }
}
