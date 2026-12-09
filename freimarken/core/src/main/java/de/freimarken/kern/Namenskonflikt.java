package de.freimarken.kern;

/**
 * Der Name ist in dieser Welt schon vergeben [J7] - ein Riegel der Ablage.
 *
 * <p>Eine eigene Art und kein blosses {@link IllegalStateException}: Ein Datenbankfehler
 * kommt in den Ablagen ebenfalls als {@code IllegalStateException}, und ein Aufrufer, der
 * beides gleich faengt, saegte "Name vergeben", wo die Datenbank stumm war.
 */
public final class Namenskonflikt extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public Namenskonflikt(String name, Throwable ursache) {
        super("Der Name ist bereits vergeben: " + name, ursache);
    }
}
