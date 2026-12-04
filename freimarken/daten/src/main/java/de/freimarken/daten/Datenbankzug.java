package de.freimarken.daten;

import de.freimarken.kern.Zug;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Der {@link Zug} in MariaDB: eine Transaktion um alles, was die Tat schreibt.
 *
 * <p>Die Ablagen merken davon nichts. Solange ein Zug laeuft, gibt ihnen
 * {@link Datenbank#verbindung()} die {@link Zugsicht}, und ihre eigenen Transaktionen
 * werden darin zu Sicherungspunkten. Keine von ihnen kann den Zug vorzeitig festschreiben,
 * und keine rollt mehr als sich selbst zurueck.
 *
 * <p><b>Eine eigene Verbindung</b> und nicht die gemeinsame: Chat- und Anmeldefaeden fragen
 * dieselbe Datenbank. Ihre Saetze landeten sonst mitten im Zug und gingen mit ihm zurueck.
 */
public final class Datenbankzug implements Zug {

    /** Woran vor dem Festschreiben zu sehen ist, dass die Transaktion noch dieselbe ist. */
    private static final String MARKE = "freimarken_zug";

    private final Datenbank datenbank;
    private final ZwischenspeicherLager lager;
    private final ZwischenspeicherGrundstuecke grundstuecke;
    private final UnaryOperator<Connection> huelle;
    private final List<Runnable> nachWurf = new ArrayList<>();

    /**
     * @param lager        wird nach jedem Wurf geleert; er hat in dem Zug Zeilen gelesen,
     *                     die es nie gab
     * @param grundstuecke ebenso - er haelt sogar ALLE Zeilen und fuellt sich sonst erst
     *                     beim naechsten Start neu
     */
    public Datenbankzug(Datenbank datenbank, ZwischenspeicherLager lager,
                        ZwischenspeicherGrundstuecke grundstuecke) {
        this(datenbank, lager, grundstuecke, UnaryOperator.identity());
    }

    /** Fuer Proben, deren Verbindung festschreibt und DANN wirft. */
    Datenbankzug(Datenbank datenbank, ZwischenspeicherLager lager,
                 ZwischenspeicherGrundstuecke grundstuecke, UnaryOperator<Connection> huelle) {
        if (datenbank == null || lager == null || grundstuecke == null) {
            throw new IllegalArgumentException("Ein Zug braucht die Datenbank und beide"
                    + " Zwischenspeicher, die er nach einem Wurf leert");
        }
        this.datenbank = datenbank;
        this.lager = lager;
        this.grundstuecke = grundstuecke;
        this.huelle = huelle;
    }

    /** Noch ein Zwischenspeicher, der nach einem Wurf neu zu lesen ist. */
    public void leertAuch(Runnable leeren) {
        nachWurf.add(leeren);
    }

    @Override
    public <T> T fuehreAus(Supplier<T> tat) {
        boolean gelungen = false;
        try {
            T ergebnis = inTransaktion(tat);
            gelungen = true;
            return ergebnis;
        } finally {
            if (!gelungen) {
                lager.leeren();
                grundstuecke.leeren();
                nachWurf.forEach(Runnable::run);
            }
        }
    }

    private <T> T inTransaktion(Supplier<T> tat) {
        try (Datenbank.Zugverbindung zug = datenbank.beginneZug()) {
            return inTransaktion(huelle.apply(zug.echt()), tat);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Der Zug ging nicht durch", fehler);
        }
    }

    private static <T> T inTransaktion(Connection c, Supplier<T> tat) throws SQLException {
        T ergebnis;
        try {
            c.setAutoCommit(false);
            Savepoint marke = c.setSavepoint(MARKE);
            ergebnis = tat.get();
            // Nach einem Deadlock hat MariaDB die GANZE Transaktion schon zurueckgerollt
            // und faengt beim naechsten Satz stumm eine neue an. Fing die Tat den Fehler,
            // schriebe das commit nur ihren Rest fest. Dann gibt es die Marke nicht mehr,
            // und diese Zeile wirft.
            c.releaseSavepoint(marke);
        } catch (SQLException | RuntimeException | Error fehler) {
            nimmZurueck(c, fehler);
            throw fehler;
        }
        try {
            c.commit();
        } catch (SQLException fehler) {
            throw new Ungewiss(fehler);
        }
        return ergebnis;
    }

    private static void nimmZurueck(Connection c, Throwable ursache) {
        try {
            c.rollback();
        } catch (SQLException beimZuruecknehmen) {
            // Reisst die Verbindung, rollt MariaDB selbst zurueck. Die Ursache bleibt die
            // eigentliche Ausnahme.
            ursache.addSuppressed(beimZuruecknehmen);
        }
    }
}
