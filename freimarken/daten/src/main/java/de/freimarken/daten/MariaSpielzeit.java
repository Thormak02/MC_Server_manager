package de.freimarken.daten;

import de.freimarken.kern.Spielzeitablage;
import de.freimarken.kern.Spielzeitstand;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Die gemessene Spielzeit in MariaDB - eine Zeile je Spieler und Tag.
 *
 * <p>Haelt denselben {@code SpielzeitVertrag} wie die Fassung im Arbeitsspeicher. Das ist
 * hier wichtiger als bei Besitz und Geld, denn Spielzeit hat keinen Zeugen: Anders als beim
 * Geld, wo die Summe aller Buchungen den Stand ergeben muss, widerspricht einer verlorenen
 * oder doppelten Minute nichts. Was sich nicht nachrechnen laesst, muss an einer festen
 * Zusage haengen - und die ist aufschlagen, nie setzen.
 *
 * <p><b>Zwei Zahlen in einer Zeile</b> [Teil G]: die gemessenen Sekunden und die davon
 * taetigen. Beide werden im selben Satz aufgeschlagen und in derselben Abfrage gelesen -
 * die Zusage {@code taetig <= gemessen} aus {@link Spielzeitstand} haelt nur so. Eine
 * zweite Tabelle oder eine zweite Abfrage waere ein zweiter Augenblick, und zwischen zwei
 * Augenblicken laeuft ein Takt durch.
 *
 * <p><b>Geschrieben wird ADDITIV</b>, mit {@code ON DUPLICATE KEY UPDATE sekunden =
 * sekunden + ?}, nie gesetzt und nie lesen-rechnen-schreiben. Zwei Gruende: Nur so fuellen
 * zwei Backend-Server dieselbe Zeile widerspruchsfrei - ein Lesen in Java und
 * Zurueckschreiben verschluckt den Zuwachs des anderen -, und nur so steht in der Zeile
 * immer schon verstrichene Zeit und nie ein laufender Zeitpunkt.
 *
 * <p><b>Die Kehrseite: Ein Aufruf darf nicht wiederholt werden.</b> Additiv heisst, dass
 * eine Wiederholung doppelt zaehlt. Nach einem unklaren Fehler wird deshalb nicht erneut
 * geschrieben, sondern der Verlust protokolliert - zu viel Spielzeit gibt einen Rang zu
 * frueh, zu wenig nur zu spaet. Dieses Verhalten ist in
 * {@code MariaSpielzeitTest.derselbeTaktZweimalZaehltZweimal} festgehalten, damit niemand
 * es fuer einen Fehler haelt und eine Wiederholung einbaut.
 *
 * <p><b>Die ganze Liste in EINER Transaktion</b>, nach dem Muster von
 * {@code MariaKasse.inTransaktion}: Ein Takt, der die Haelfte seiner Spieler geschrieben
 * hat und dann abbricht, waere nicht nachvollziehbar.
 *
 * <p><b>Der Tag kommt aus Java und niemals aus der Datenbank</b> - kein {@code CURDATE()},
 * kein {@code UTC_DATE()}, kein {@code NOW()}. Die Begruendung steht am Schemaschritt 9 in
 * {@link Datenbank}: Die Sitzung steht fest auf UTC, also nennte die Datenbank zwischen
 * 00:00 und 01:00 Ortszeit noch den Vortag, und die eingestellte Tagesgrenze waere stumm
 * wirkungslos.
 *
 * <p>Zurueckgelesen wird kein Datum, sondern nur zwei Zahlen. Damit entsteht hier auch
 * keine dritte Leseweise fuer Zeiten neben {@code getObject(LocalDateTime.class)} in
 * {@code MariaLager} und {@code getTimestamp(utcKalender())} in {@code MariaKasse}.
 */
public final class MariaSpielzeit implements Spielzeitablage {

    /**
     * Der additive Schreibsatz.
     *
     * <p>Die Sekunden werden ZWEIMAL gebunden - Platzhalter 3 fuer die neue Zeile,
     * Platzhalter 4 fuer den Aufschlag auf eine vorhandene - statt {@code VALUES(sekunden)}
     * zu benutzen. Das ist dialektfrei: MySQL 8 hat die Funktion {@code VALUES()} fuer
     * genau diesen Zweck abgekuendigt und durch eine Zeilen-Benennung ersetzt, MariaDB
     * kennt die Benennung nicht. Ein zweites Mal denselben Wert zu binden kostet nichts
     * und laeuft auf beiden.
     */
    private static final String FORTSCHREIBEN =
            "INSERT INTO spielzeit (spieler, tag, sekunden, taetig_sekunden)"
                    + " VALUES (?, ?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE sekunden = sekunden + ?,"
                    + " taetig_sekunden = taetig_sekunden + ?";

    /**
     * Gesamtzeit und Tageszeit in EINER Abfrage.
     *
     * <p>Nicht zwei Abfragen, und zwar nicht aus Sparsamkeit: Beide Zahlen muessen aus
     * DEMSELBEN Augenblick kommen. Liefe zwischen zwei Abfragen ein Takt durch, kaeme
     * {@code heute} aus der neueren und {@code gesamt} aus der aelteren Lesung - dann waere
     * heute groesser als insgesamt, und der Konstruktor von {@link Spielzeitstand}
     * verweigert genau das. Eine Anzeige, die manchmal mit einer Ausnahme abbricht, waere
     * der Preis fuer zwei Netzrunden statt einer, und das alles im Hauptfaden.
     *
     * <p>Beide Aufsummierungen laufen ueber {@code WHERE spieler = ?}, also ueber das linke
     * Glied des Primaerschluessels - die Tabelle braucht dafuer keinen zweiten Index.
     *
     * <p>{@code CASE WHEN} ohne {@code ELSE} liefert fuer die anderen Tage NULL, und NULL
     * uebergeht SUM; das aeussere COALESCE faengt den Spieler ohne jede Zeile.
     */
    private static final String LESEN =
            "SELECT COALESCE(SUM(CASE WHEN tag = ? THEN sekunden END), 0) AS heute,"
                    + " COALESCE(SUM(sekunden), 0) AS gesamt,"
                    + " COALESCE(SUM(CASE WHEN tag = ? THEN taetig_sekunden END), 0)"
                    + " AS taetig_heute,"
                    + " COALESCE(SUM(taetig_sekunden), 0) AS taetig_gesamt"
                    + " FROM spielzeit WHERE spieler = ?";

    /**
     * Dieselben vier Summen fuer JEDEN Spieler - in EINER Abfrage [Schritt 12 Teil D].
     *
     * <p>Buchstaeblich derselbe Satz wie {@link #LESEN}, nur mit {@code spieler} in der
     * Auswahl, ohne {@code WHERE} und mit {@code GROUP BY}. Dass die beiden sich
     * aehnlich sehen, ist Absicht und keine Nachlaessigkeit: Wer eine der Summen aendert,
     * muss die andere mitnehmen, sonst sieht der Nachstufungslauf eine andere Zeit als
     * {@code /spielzeit} - und niemand findet den Unterschied, weil beide Zahlen fuer
     * sich stimmig sind.
     *
     * <p><b>{@code ORDER BY spieler} ist keine Schoenheit, sondern die ZUSAGE der
     * Schnittstelle.</b> Eine Gruppierung ohne Ordnung sagt keine Reihenfolge zu; der
     * Startbericht stuende dann je Lauf anders da, und jede Probe darauf waere mal gruen
     * und mal rot.
     *
     * <p><b>UND DIESE ZEILE KANN KEINE PROBE VERTEIDIGEN</b> [gemessen 19.11.2026]: Eine
     * Einspritzung, die {@code ORDER BY spieler} entfernt, liess jede Probe gruen -
     * {@code MariaSpielzeit} eingeschlossen. MariaDB sortiert fuer die Gruppierung
     * ohnehin und liefert damit zufaellig dieselbe Reihenfolge. Die Zusage haengt
     * deshalb allein an {@code SpeicherSpielzeit}, wo sie in Java sortiert und von
     * {@code SpielzeitVertrag.alleStaendeIstSortiert} gehalten wird (dieselbe
     * Einspritzung dort wird rot). Wer hier etwas aendert, bekommt also KEINE Warnung -
     * und ein anderer Datenbankhersteller oder eine andere Fassung von MariaDB darf
     * jederzeit eine andere Reihenfolge liefern. Diese Zeile bleibt stehen, weil sie das
     * Richtige tut, nicht weil sie geprueft waere.
     *
     * <p><b>Das ist ein vollstaendiger Durchgang durch die Tabelle</b>, und das ist hier
     * richtig: Die Gruppierung braucht jede Zeile jedes Spielers. Der Primaerschluessel
     * ist {@code (spieler, tag)}, die Gruppierung laeuft also auf seinem linken Glied
     * und braucht keinen zweiten Index. Gerufen wird genau EINMAL je Serverstart.
     */
    private static final String ALLE_LESEN =
            "SELECT spieler,"
                    + " COALESCE(SUM(CASE WHEN tag = ? THEN sekunden END), 0) AS heute,"
                    + " COALESCE(SUM(sekunden), 0) AS gesamt,"
                    + " COALESCE(SUM(CASE WHEN tag = ? THEN taetig_sekunden END), 0)"
                    + " AS taetig_heute,"
                    + " COALESCE(SUM(taetig_sekunden), 0) AS taetig_gesamt"
                    + " FROM spielzeit GROUP BY spieler ORDER BY spieler";

    /**
     * Woher der Schreibzug seine Verbindung nimmt - und wie er eine verstellte loswird
     * [13.12.2026, H49].
     *
     * <p>Zwei Wege, und sie duerfen sich nicht kreuzen. Der Hauptfaden schreibt ueber die
     * gemeinsame Verbindung und verwirft sie mit {@link Datenbank#verwerfen()}. Der
     * Zwischenstand-Faden schreibt ueber {@link Datenbank#spielzeitverbindung()} - auf ihm
     * gaebe {@link Datenbank#verbindung()} die LESENDE Verbindung der Strafwache, und
     * {@link Datenbank#verwerfen()} schloesse genau die.
     */
    interface Leitung {

        Connection hole() throws SQLException;

        /** Nach einem gescheiterten Zuruecksetzen von autoCommit: weg damit. */
        void verwirf();
    }

    /**
     * Die Reihenfolge der Zeilen im Stapel: nach Spieler, dann Tag [H49]. Seit es zwei
     * Schreibwege gibt, koennen sich zwei Zuege derselben Zeilen annehmen; in derselben
     * Reihenfolge gesperrt, warten sie aufeinander statt sich zu verklemmen. Am Ergebnis
     * aendert die Reihenfolge nichts - Fortschreiben ist additiv.
     */
    private static final Comparator<Zuschlag> ZEILENFOLGE = Comparator
            .comparing((Zuschlag zuschlag) -> zuschlag.spieler().toString())
            .thenComparing(Zuschlag::tag);

    private final Datenbank datenbank;
    private final Leitung leitung;

    /** Der Hauptfaden: geschrieben und gelesen wird ueber {@link Datenbank#verbindung()}. */
    public MariaSpielzeit(Datenbank datenbank) {
        this(datenbank, new Leitung() {
            @Override
            public Connection hole() throws SQLException {
                return datenbank.verbindung();
            }

            @Override
            public void verwirf() {
                datenbank.verwerfen();
            }
        });
    }

    private MariaSpielzeit(Datenbank datenbank, Leitung leitung) {
        this.datenbank = datenbank;
        this.leitung = leitung;
    }

    /**
     * Die Fassung fuer den Zwischenstand-Faden [13.12.2026, H49]: Sie SCHREIBT ueber die
     * eigene {@link Datenbank#spielzeitverbindung() Spielzeitverbindung} und verwirft nur
     * diese. Gelesen wird wie in der Hauptfassung (der Faden liest nicht).
     */
    public static MariaSpielzeit nebenfaden(Datenbank datenbank) {
        return new MariaSpielzeit(datenbank, new Leitung() {
            @Override
            public Connection hole() throws SQLException {
                return datenbank.spielzeitverbindung();
            }

            @Override
            public void verwirf() {
                datenbank.schliesseSpielzeitverbindung();
            }
        });
    }

    @Override
    public void schreibeFort(List<Zuschlag> zuschlaege) {
        if (zuschlaege == null) {
            throw new IllegalArgumentException("Nichts zu schreiben heisst eine leere Liste,"
                    + " nicht null");
        }
        // Erst die ganze Liste pruefen, dann die Verbindung anfassen: "alles oder nichts"
        // soll nicht am Zuruecknehmen haengen, sondern daran, dass ein fehlerhafter Aufruf
        // die Datenbank gar nicht erreicht. Dieselbe Reihenfolge wie in SpeicherSpielzeit,
        // damit beide Fassungen an derselben Stelle abbrechen.
        for (Zuschlag zuschlag : zuschlaege) {
            if (zuschlag == null) {
                throw new IllegalArgumentException("Ein Zuschlag in der Liste ist null");
            }
        }
        if (zuschlaege.isEmpty()) {
            // Ein Takt, in dem niemand anwesend oder jeder untaetig war. Keine Netzrunde
            // und keine leere Transaktion - das laeuft im Hauptfaden des Spielservers.
            return;
        }
        Connection c;
        try {
            c = leitung.hole();
        } catch (SQLException | RuntimeException keine) {
            // [H49-Behebung] Keine Verbindung, also auch keine Anweisung: BEWEISBAR nichts
            // geschrieben. Nur dieser eine Aufruf - ab getAutoCommit ist die Verbindung da,
            // und was danach scheitert, bleibt unklar (ein Commit kann angekommen sein).
            throw new Spielzeitablage.OhneVerbindung("Spielzeit nicht fortschreibbar ("
                    + zuschlaege.size() + " Zuschlaege, keine Verbindung - nichts"
                    + " geschrieben)", keine);
        }
        try {
            boolean vorherAutomatisch = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                try (PreparedStatement anfrage = c.prepareStatement(FORTSCHREIBEN)) {
                    List<Zuschlag> geordnet = new ArrayList<>(zuschlaege);
                    geordnet.sort(ZEILENFOLGE);
                    for (Zuschlag zuschlag : geordnet) {
                        anfrage.setString(1, zuschlag.spieler().toString());
                        // setObject mit LocalDate und nicht java.sql.Date.valueOf: Ein
                        // java.sql.Date ist ein Millisekundenwert um Mitternacht ORTSZEIT,
                        // den der Treiber danach in die Sitzungszone UTC umrechnet. Auf
                        // einem Rechner in Berlin waere das 23:00 des Vortags - und in der
                        // Spalte stuende der falsche Tag. Ein LocalDate reist als Jahr,
                        // Monat, Tag und ohne jede Zone. Dieselbe Begruendung wie fuer
                        // LocalDateTime statt Timestamp in MariaLager.
                        anfrage.setObject(2, zuschlag.tag());
                        anfrage.setLong(3, zuschlag.sekunden());
                        anfrage.setLong(4, zuschlag.taetigSekunden());
                        // Beide Zahlen ein zweites Mal - Platzhalter 3 und 4 fuer eine neue
                        // Zeile, 5 und 6 fuer den Aufschlag auf eine vorhandene. Die
                        // Begruendung steht am Satz: VALUES() ist in MySQL 8 abgekuendigt
                        // und die ersetzende Zeilen-Benennung kennt MariaDB nicht.
                        anfrage.setLong(5, zuschlag.sekunden());
                        anfrage.setLong(6, zuschlag.taetigSekunden());
                        // Ein Stapel und eine Anweisung: Kommt derselbe Spieler und Tag
                        // zweimal in der Liste vor - ein Takt ueber Mitternacht mit dem
                        // Nachtrag eines abgemeldeten Spielers -, addiert das zweite
                        // ON DUPLICATE KEY auf das erste. Genau so ist es gewollt.
                        anfrage.addBatch();
                    }
                    anfrage.executeBatch();
                }
                c.commit();
            } catch (SQLException | RuntimeException fehler) {
                try {
                    c.rollback();
                } catch (SQLException beimZuruecknehmen) {
                    // Darf die eigentliche Ausnahme nicht ersetzen - sonst steht im
                    // Protokoll nur noch, dass das Zuruecknehmen nicht ging, nicht warum.
                    fehler.addSuppressed(beimZuruecknehmen);
                }
                throw fehler;
            } finally {
                try {
                    c.setAutoCommit(vorherAutomatisch);
                } catch (SQLException beimZuruecksetzen) {
                    // Bliebe autoCommit auf false stehen, landete jeder weitere
                    // Schreibvorgang in einer Transaktion, die niemand mehr committet -
                    // also lieber weg damit, der naechste Zugriff baut eine frische auf.
                    leitung.verwirf();
                }
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spielzeit nicht fortschreibbar ("
                    + zuschlaege.size() + " Zuschlaege, nicht geschrieben)", fehler);
        }
    }

    @Override
    public Spielzeitstand lies(UUID spieler, LocalDate heute) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        if (heute == null) {
            throw new IllegalArgumentException("Ohne Tag ist 'heute' nicht zu beantworten");
        }
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(LESEN)) {
            anfrage.setObject(1, heute);
            // Der Tag ZWEIMAL, fuer die zwei CASE-Zweige. Nicht ein Platzhalter fuer beide:
            // JDBC bindet je Vorkommen einmal, und ein benannter Parameter waere eine
            // Treibereigenheit in einer Klasse, die ohne sie auskommt.
            anfrage.setObject(2, heute);
            anfrage.setString(3, spieler.toString());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                // Eine Aufsummierung ohne GROUP BY liefert immer genau eine Zeile, auch
                // ohne einen einzigen Treffer. Der unbekannte Spieler braucht deshalb
                // keinen Sonderweg: COALESCE macht aus seinem NULL eine 0, und daraus wird
                // derselbe Wert, den Spielzeitstand.leer liefert. Jeder faengt bei 0 an.
                ergebnis.next();
                return new Spielzeitstand(spieler, heute,
                        ergebnis.getLong("gesamt"), ergebnis.getLong("heute"),
                        ergebnis.getLong("taetig_gesamt"),
                        ergebnis.getLong("taetig_heute"));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spielzeit nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public List<Spielzeitstand> alleStaende(LocalDate heute) {
        if (heute == null) {
            throw new IllegalArgumentException("Ohne Tag ist 'heute' nicht zu"
                    + " beantworten");
        }
        List<Spielzeitstand> staende = new ArrayList<>();
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(ALLE_LESEN)) {
            anfrage.setObject(1, heute);
            // Der Tag zweimal, wie bei LESEN und aus demselben Grund.
            anfrage.setObject(2, heute);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                while (ergebnis.next()) {
                    staende.add(new Spielzeitstand(
                            UUID.fromString(ergebnis.getString("spieler")), heute,
                            ergebnis.getLong("gesamt"), ergebnis.getLong("heute"),
                            ergebnis.getLong("taetig_gesamt"),
                            ergebnis.getLong("taetig_heute")));
                }
            }
        } catch (SQLException fehler) {
            // DIESELBE Hausform wie bei lies, und das ist eine Zusage der Schnittstelle:
            // EIN Verhalten fuer beide Lesewege. Faenge der Aufrufer hier eine andere
            // Ausnahme, muesste er wissen, welchen der beiden Wege er gerade geht.
            throw new IllegalStateException("Spielzeit nicht lesbar: alle Staende",
                    fehler);
        }
        return List.copyOf(staende);
    }
}
