package de.freimarken.kern;

import java.util.Map;

/**
 * Der Ort des Ratsherrn je Freistadt [09.12.2026, E15, Gutachten 6 Befund 0] - in der
 * Tabelle {@code freistadt_ausbau}; keine Zeile heisst Vorgabeort und sichtbar.
 */
public interface Ratsherrablage {

    /**
     * Wo der Ratsherr einer Stadt steht. {@code eigenerOrt} falsch heisst Vorgabeort
     * (Feldmitte plus {@code ratsherr.versatz}); die Koordinaten zaehlen dann nicht - ein
     * Merker statt eines Sonderwerts, denn jede Zahl ist ein gueltiger Ort.
     *
     * @param aus ob der Besitzer den Ratsherrn fuer seine Stadt abgeschaltet hat
     */
    record Ratsherrort(boolean eigenerOrt, int x, int y, int z, boolean aus) {

        /** Keine Zeile: Vorgabeort, sichtbar. */
        public static final Ratsherrort VORGABE = new Ratsherrort(false, 0, 0, 0, false);

        /** Derselbe Schalter, eigener Ort hier. */
        public Ratsherrort hier(int neuX, int neuY, int neuZ) {
            return new Ratsherrort(true, neuX, neuY, neuZ, aus);
        }

        /** Derselbe Ort, Schalter neu. */
        public Ratsherrort mitAus(boolean neuAus) {
            return new Ratsherrort(eigenerOrt, x, y, z, neuAus);
        }
    }

    /** Alle Staedte mit eigenem Ort oder abgeschaltetem Ratsherrn - nur beim Start. */
    Map<Long, Ratsherrort> alle();

    /** Setzt den eigenen Ort; ohne Zeile entsteht eine auf Stufe 1. */
    void setzeOrt(long stadtId, int x, int y, int z);

    /** Schaltet den Ratsherrn ab oder wieder an; ohne Zeile entsteht eine auf Stufe 1. */
    void setzeAus(long stadtId, boolean aus);
}
