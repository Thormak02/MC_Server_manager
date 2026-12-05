package de.freimarken.kern;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Ein {@link Zug}, der mitschreibt - zusammen mit den Ablagen, die {@link #um} an ihn haengt.
 *
 * <p>Alles steht in EINER Liste: Nur so ist zu sehen, ob ein Schreibschritt zwischen Beginn
 * und Ende des Zuges lag. Mitgeschrieben wird VOR dem Aufruf - auch einer, der wirft, ist
 * einer.
 */
public final class Zugattrappe implements Zug {

    public static final String BEGINN = "Zug beginnt";
    public static final String ENDE = "Zug endet";

    /** Alles andere schreibt: Eine neue Methode im Vertrag faellt so auf und nicht durch. */
    private static final Set<String> LESEND = Set.of("finde", "vonSpieler", "anzahlVon",
            "besitzIn", "kinderVon", "guthaben", "verlauf", "summeSeit", "anZelle", "inStadt",
            "alle", "besitztIn", "angebote", "besitz", "auswahl", "auswahlAller",
            "angelegtJePosten", "lies", "fuerMieter", "fuerEinheit", "gutschein", "beleg",
            "zeile", "zeilen", "istAbgeschlossen", "stand", "gefunden",
            // Die Rennen [05.12.2026]: was Bestenliste, Woche und Anmeldungen nur LIEST.
            "bestzeit", "bestzeiten", "platz", "fahrer", "wochenbester",
            "wochenpreisVergeben", "anmeldungen", "istAbgerechnet", "offeneLaeufe",
            "toString", "hashCode", "equals");

    private final Zug echter;
    private final List<String> mitschrift = new ArrayList<>();

    private int schritte;
    private int wurfNach;
    private Throwable wurf;
    private boolean ungewiss;

    public Zugattrappe(Zug echter) {
        this.echter = echter;
    }

    /** Stellt sich vor diese Ablage. Lesen geht still durch, jedes Schreiben steht da. */
    public <T> T um(Class<T> vertrag, String name, T echte) {
        return vertrag.cast(Proxy.newProxyInstance(vertrag.getClassLoader(),
                new Class<?>[] {vertrag}, (sicht, methode, werte) -> {
                    boolean schreibt = !LESEND.contains(methode.getName());
                    if (schreibt) {
                        mitschrift.add(name + "." + methode.getName());
                    }
                    Object antwort;
                    try {
                        antwort = methode.invoke(echte, werte);
                    } catch (InvocationTargetException fehler) {
                        throw fehler.getCause();
                    }
                    if (schreibt && ++schritte == wurfNach) {
                        throw wurf;
                    }
                    return antwort;
                }));
    }

    /** Beginnt eine neue Mitschrift - nach dem Aufbau einer Probe. */
    public void neu() {
        mitschrift.clear();
        schritte = 0;
        wurfNach = 0;
    }

    /**
     * Wirft einmal NACH dem so vielten Schreibschritt der neuen Mitschrift: Der Schritt ist
     * dann geschehen, und der Zug muss ihn zuruecknehmen.
     */
    public void wirftNach(int schritt, Throwable fehler) {
        wurfNach = schritt;
        wurf = fehler;
    }

    /** Ab jetzt ist nach jeder Tat ungewiss, ob sie festgeschrieben ist - sie ist es. */
    public void wirdUngewiss() {
        ungewiss = true;
    }

    public List<String> mitschrift() {
        return List.copyOf(mitschrift);
    }

    @Override
    public <T> T fuehreAus(Supplier<T> tat) {
        mitschrift.add(BEGINN);
        T ergebnis = echter.fuehreAus(tat);
        mitschrift.add(ENDE);
        if (ungewiss) {
            throw new Ungewiss(new IllegalStateException("Probe"));
        }
        return ergebnis;
    }
}
