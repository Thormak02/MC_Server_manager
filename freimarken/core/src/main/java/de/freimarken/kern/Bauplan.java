package de.freimarken.kern;

/**
 * Was die Bauhand fuer ein Haus aus einer DATEI braucht - Drehung, Setzstelle und die
 * Masspruefung - und die Stuecke, nach denen die Baustoffe ihre Bloecke ordnen.
 *
 * <p><b>Die gerechneten Haeuser sind gestrichen</b> [Nutzerentscheid 12.12.2026]: Altfurt
 * ist gebaut und kommt als Welt. Ein Bau aus {@code bauten.haeuser} wird nur noch aus
 * seiner gesicherten Struktur gesetzt; fehlt sie, setzt die Bauhand nichts und klagt.
 * Geblieben ist, was die Bauhand und die Naht fuer Tuer und Schild noch lesen.
 */
public final class Bauplan {

    /** Was an einer Stelle des Baus steht. */
    public enum Stueck {
        /** Die unterste Ebene - der Fussboden, er liegt auf dem Boden der Ebene. */
        BODEN,
        /** Der Sockel: die erste Ebene ueber dem Boden, rundum. */
        SOCKEL,
        /** Ein stehender oder liegender Balken des Fachwerks. */
        BALKEN,
        /** Das Gefach zwischen den Balken - die Flaeche der Wand. */
        GEFACH,
        /** Eine Fensteroeffnung. */
        FENSTER,
        /** Die Oeffnung in der Wand, auf der Seite, die der Bau nennt. */
        TUER,
        /** Die Laterne neben der Tuer. */
        LATERNE,
        /** Eine Stufe des Treppengiebels - die zwei schmalen Seiten ueber dem Dachansatz. */
        GIEBELSTUFE,
        /** Die Dachflaeche - die zwei langen Seiten ueber dem Dachansatz. Eine TREPPE. */
        DACH,
        /** Der First ganz oben. */
        FIRST,
        /**
         * Eine GESCHOSSDECKE - der Fussboden des Geschosses darueber.
         *
         * <p><b>Warum es sie gibt</b> [24.11.2026]: Die 265 Zeilenhaeuser Altfurts waren
         * innen ein leerer Schacht von zwoelf bis zwanzig Ebenen. Von aussen unsichtbar;
         * wer eine Tuer aufmachte, stand in einem Turm.
         *
         * <p>Sie liegt GENAU dort, wo auf der Fassade das liegende Band sitzt - siehe
         * {@code istLiegenderBalken} (gestrichen). Das Band war von Anfang an der Rahm ueber einem
         * Geschoss; es war nur nie etwas dahinter. Eine zweite Hoehenrechnung gibt es
         * darum nicht.
         */
        DECKE,
        /**
         * Eine Sprosse der Leiter im Treppenschacht.
         *
         * <p>Eine Leiter und keine Treppe: Eine Treppe braucht zwei Bloecke Grundflaeche
         * je Ebene und eine Wendung, und bei einem Haus von fuenf Bloecken Breite bliebe
         * daneben kein Zimmer. Die Leiter steht in einer Spalte, und die Decken lassen
         * genau diese Spalte offen.
         */
        LEITER,
        /**
         * Ein Block des Schornsteins - gemauert, auch bei einem Fachwerkhaus.
         *
         * <p>Er gehoert zur SCHALE und nicht zu einem Nachtrag: Nur so wird jede Stelle
         * des Quaders genau einmal beschrieben, und nur so ist das Setzen vollstaendig
         * umkehrbar. Der erste Entwurf setzte ihn hinterher obendrauf - das rief drei
         * Stellen zweimal und ragte aus dem Quader heraus.
         */
        SCHORNSTEIN,
        /** Luft. Sie wird MITGESETZT, damit Bauen und Zuruecksetzen dasselbe sind. */
        LUFT
    }

    private Bauplan() {
    }

    /**
     * Die Himmelsrichtung, in die eine GESPEICHERTE Struktur gebaut wurde.
     *
     * <p>Eine Festlegung und keine Messung: Wer ein Haus von Hand baut und sichert, baut
     * es mit der Tuer nach NORDEN. Daraus rechnet {@link #drehungsgrade} fuer jeden Bau
     * seine Drehung. Ohne eine solche Festlegung braeuchte jedes Haus vier Dateien.
     */
    public static final Richtung STRUKTUR_BLICKT = Richtung.NORD;

    /**
     * Um wie viel Grad eine Struktur der NORMLAGE gedreht werden muss, damit ihre Tuer in
     * diese Richtung zeigt - 0, 90, 180 oder 270.
     *
     * <p>NUR die Zuordnung Richtung zu Grad. Ob ein Bau sich ueberhaupt dreht,
     * entscheidet {@link #dateilage} - eine eigene Datei tut es nicht.
     *
     * <p>Im Kern und als ZAHL: {@code StructureRotation} ist eine Bukkit-Sache, die
     * Rechnung ist keine. Gezaehlt wird im Uhrzeigersinn, denn so zaehlt auch Minecraft.
     */
    public static int drehungsgrade(Richtung tuer) {
        if (tuer == null) {
            throw new IllegalArgumentException("Ohne Tuerseite gibt es keine Drehung");
        }
        return switch (tuer) {
            case NORD -> 0;
            case OST -> 90;
            case SUED -> 180;
            case WEST -> 270;
        };
    }

    /**
     * Welche Datei ein Bau setzt und um wie viel sie sich dreht.
     *
     * @param datei der Name OHNE Endung - die Naht haengt sie an
     * @param grad  0, 90, 180 oder 270, im Uhrzeigersinn
     */
    public record Dateilage(String datei, int grad) {
    }

    /**
     * BEIDE Fragen an einer Stelle: welche Datei, und wie gedreht.
     *
     * <p><b>Sie haengen zusammen, darum eine Methode</b> [23.11.2026]: Eine EIGENE Datei
     * ({@code vorlage} fehlt) entstand aus genau diesem Quader - sie steht schon richtig
     * in der Welt und darf sich NICHT drehen. Eine VORLAGE ist in der Normlage gebaut
     * (Tuer nach {@link #STRUKTUR_BLICKT}) und muss sich drehen. Wer den Namen aus der
     * einen Regel und den Grad aus der anderen nimmt, baut ein verdrehtes Haus - und
     * genau das ist am laufenden Server passiert, als beides noch getrennt war: Vier von
     * neun Haeusern passten nach der Drehung nicht mehr in ihren eigenen Quader und
     * wurden gerechnet.
     */
    public static Dateilage dateilage(Platzhalterbau bau) {
        if (bau == null) {
            throw new IllegalArgumentException("Ohne Bau gibt es keine Datei");
        }
        if (bau.vorlage() == null) {
            return new Dateilage(bau.schluessel(), 0);
        }
        return new Dateilage(bau.vorlage(), drehungsgrade(bau.tuer()));
    }

    /**
     * Ob eine Struktur dieser Groesse in den Quader passt - oder was daran fehlt.
     *
     * <p>Gibt {@code null}, wenn sie passt, und sonst den Satz fuer den Betreiber. Die
     * Groesse kommt UNGEDREHT herein, so wie sie in der Datei steht; bei 90 und 270 Grad
     * tauschen Breite und Tiefe, und genau dieser Tausch ist der Fehler, den man sonst
     * erst im Spiel sieht.
     */
    public static String passtNicht(Platzhalterbau bau, int breite, int hoehe,
            int tiefe) {
        if (bau == null) {
            throw new IllegalArgumentException("Ohne Bau passt nichts");
        }
        int grad = dateilage(bau).grad();
        int nachX = (grad == 90 || grad == 270) ? tiefe : breite;
        int nachZ = (grad == 90 || grad == 270) ? breite : tiefe;
        Quader b = bau.bereich();
        int hatX = b.bisX() - b.vonX() + 1;
        int hatY = b.bisY() - b.vonY() + 1;
        int hatZ = b.bisZ() - b.vonZ() + 1;
        if (nachX <= hatX && hoehe <= hatY && nachZ <= hatZ) {
            return null;
        }
        return "Die Struktur ist " + breite + "x" + hoehe + "x" + tiefe
                + " und liegt nach " + grad + " Grad Drehung als " + nachX + "x" + hoehe
                + "x" + nachZ + " - der Quader von \"" + bau.schluessel() + "\" ist aber"
                + " nur " + hatX + "x" + hatY + "x" + hatZ + ".";
    }

    /**
     * Die Stelle, an der eine gedrehte Struktur GESETZT werden muss - ihr X-Wert.
     *
     * <p><b>Warum es diese Rechnung gibt</b>: Minecraft dreht eine Struktur um die Stelle,
     * an der sie gesetzt wird, und sie waechst danach in eine andere Richtung. Setzt man
     * sie stur auf die genannte Ecke des Quaders, steht ein gedrehtes Haus NEBEN seinem
     * Quader.
     *
     * <p><b>Die vier Faelle sind am laufenden Server GEMESSEN</b> [23.11.2026], mit einer
     * absichtlich unsymmetrischen Probestruktur - 3 breit, 5 tief, drei verschiedene
     * Markenbloecke an drei Ecken -, denn ein quadratisches Haus verbirgt jeden Versatz.
     * Gemessen wurde: lokal {@code +X} zeigt nach 90 Grad nach {@code +Z}, nach 180 Grad
     * nach {@code -X}, nach 270 Grad nach {@code -Z}; lokal {@code +Z} entsprechend eine
     * Vierteldrehung weiter. Daraus folgt, welche Ecke des Quaders die Setzstelle ist: bei
     * 0 Grad die genannte, sonst die gegenueberliegende in einer oder in beiden Achsen.
     *
     * <p>Im Kern und mit ZAHLEN, nicht hinter der Bukkit-Naht: Eine Rechnung, die nur ein
     * laufender Server ausfuehren kann, ist eine ungepruefte Rechnung. Die vier gemessenen
     * Zahlenpaare stehen darum in {@code BauplanTest} und halten diese Methode fest.
     *
     * <p>Breite und Tiefe kommen UNGEDREHT herein, so wie sie in der Datei stehen.
     */
    public static int setzstelleX(Quader bereich, int grad, int breite, int tiefe) {
        pruefeSetzstelle(bereich, grad, breite, tiefe);
        return switch (grad) {
            case 90 -> bereich.vonX() + tiefe - 1;
            case 180 -> bereich.vonX() + breite - 1;
            default -> bereich.vonX();
        };
    }

    /**
     * Die Stelle, an der eine gedrehte Struktur GESETZT werden muss - ihr Z-Wert.
     *
     * <p>Dieselbe Messung wie bei {@link #setzstelleX}; nur die betroffenen Grade sind
     * andere, weil die beiden Achsen bei einer Vierteldrehung nicht gleichzeitig kippen.
     */
    public static int setzstelleZ(Quader bereich, int grad, int breite, int tiefe) {
        pruefeSetzstelle(bereich, grad, breite, tiefe);
        return switch (grad) {
            case 180 -> bereich.vonZ() + tiefe - 1;
            case 270 -> bereich.vonZ() + breite - 1;
            default -> bereich.vonZ();
        };
    }

    /**
     * Die gemeinsame Eingangspruefung beider Setzstellen.
     *
     * <p>Ein Grad, der keine Vierteldrehung ist, fiele durch das {@code default} sonst
     * stumm auf die ungedrehte Ecke - und ein Haus stuende schief, ohne dass es jemand
     * meldet.
     */
    private static void pruefeSetzstelle(Quader bereich, int grad, int breite, int tiefe) {
        if (bereich == null) {
            throw new IllegalArgumentException("Ohne Quader gibt es keine Setzstelle");
        }
        if (grad != 0 && grad != 90 && grad != 180 && grad != 270) {
            throw new IllegalArgumentException(
                    "Nur 0, 90, 180 und 270 Grad sind Drehungen, nicht " + grad);
        }
        if (breite < 1 || tiefe < 1) {
            throw new IllegalArgumentException("Eine Struktur ist mindestens 1x1 gross,"
                    + " nicht " + breite + "x" + tiefe);
        }
    }

    /**
     * Die Gegenrichtung - im Kern und nicht im Plugin.
     *
     * <p>Sie steht hier und nicht in {@link Richtung}, weil sie als Rechnung ueber die
     * FORM eines Baus entstanden ist: Das Schild zeigt in die Gegenrichtung der Tuer.
     *
     * <p><b>Seit dem 23.11.2026 oeffentlich</b>, denn sie hat einen zweiten Leser: Eine
     * Glasscheibe verbindet sich nach BEIDEN Seiten ihrer Wandachse, und die zweite Seite
     * ist die Gegenrichtung der ersten. Zwei eigene Zuordnungen waeren zwei Stellen, die
     * auseinanderlaufen.
     */
    public static Richtung gegenrichtung(Richtung richtung) {
        if (richtung == null) {
            throw new IllegalArgumentException("Nichts hat keine Gegenrichtung");
        }
        return switch (richtung) {
            case NORD -> Richtung.SUED;
            case SUED -> Richtung.NORD;
            case WEST -> Richtung.OST;
            case OST -> Richtung.WEST;
        };
    }
}
