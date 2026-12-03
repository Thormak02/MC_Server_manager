package de.freimarken.daten;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;

/**
 * Die Verbindung, wie eine Ablage sie innerhalb eines {@link Datenbankzug} sieht.
 *
 * <p>Jede Ablage fuehrt ihre eigene Transaktion: {@code setAutoCommit(false)}, schreiben,
 * {@code commit} oder {@code rollback}, {@code setAutoCommit(true)}. Auf der echten
 * Verbindung schriebe das erste {@code commit} den halben Zug fest. Hier wird aus jedem
 * dieser Aufrufe ein Sicherungspunkt - an EINER Stelle statt in jeder Ablage, also auch fuer
 * die naechste.
 */
final class Zugsicht implements InvocationHandler {

    private final Connection echt;

    /** Der Sicherungspunkt der laufenden inneren Transaktion; {@code null} ohne eine. */
    private Savepoint innen;

    private Zugsicht(Connection echt) {
        this.echt = echt;
    }

    static Connection auf(Connection echt) {
        return (Connection) Proxy.newProxyInstance(Zugsicht.class.getClassLoader(),
                new Class<?>[] {Connection.class}, new Zugsicht(echt));
    }

    @Override
    public Object invoke(Object sicht, Method methode, Object[] werte) throws Throwable {
        switch (methode.getName()) {
            case "getAutoCommit":
                return innen == null;
            case "setAutoCommit":
                stelleUm((Boolean) werte[0]);
                return null;
            case "commit":
                stelleUm(true);
                stelleUm(false);
                return null;
            case "rollback":
                echt.rollback(innen);
                return null;
            case "close", "abort":
                throw new SQLException("Die Verbindung eines Zuges schliesst nur der Zug");
            default:
                try {
                    return methode.invoke(echt, werte);
                } catch (InvocationTargetException fehler) {
                    throw fehler.getCause();
                }
        }
    }

    private void stelleUm(boolean automatisch) throws SQLException {
        if (automatisch && innen != null) {
            Savepoint fertig = innen;
            innen = null;
            echt.releaseSavepoint(fertig);
        } else if (!automatisch && innen == null) {
            innen = echt.setSavepoint();
        }
    }
}
