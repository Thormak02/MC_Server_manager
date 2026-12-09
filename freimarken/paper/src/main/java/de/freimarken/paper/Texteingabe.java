package de.freimarken.paper;

import java.util.function.Predicate;

/**
 * Der Baustein Texteingabe [07.12.2026, O1b] - WAS gefragt wird und WIE die Antwort
 * geprueft wird, rein und ohne Server. Gezeigt wird er als Dialogfenster mit Textfeld
 * ({@link Dialogeingabe}); die Dialog-API ist in Proben unerreichbar, darum steht die
 * Pruefung hier und laeuft so durch eine Probe.
 *
 * <p><b>Die Eingabe ist nur Eingabe.</b> Was der Text am Ort bewirkt, prueft der Ort danach
 * noch einmal mit seiner eigenen Regel (die Gravur mit dem Gravurbuch) - die Pruefung hier
 * erspart dem Spieler nur den Umweg ueber eine Absage im Chat.
 *
 * @param titel        der Titel des Fensters
 * @param beschriftung die Zeile ueber dem Feld
 * @param werte        die Werte fuer Titel und Beschriftung
 * @param hoechstlaenge so viele Zeichen nimmt das Feld hoechstens (1 bis {@link #GROESSTE})
 * @param erlaubt      die Zeichenregel des Ortes - nimmt den genormten, nicht leeren Text
 * @param vorbelegung  der Text, der schon im Feld steht (leer = nichts)
 */
record Texteingabe(Satz titel, Satz beschriftung, Einsatz werte, int hoechstlaenge,
                   Predicate<String> erlaubt, String vorbelegung) {

    /** Laenger nimmt kein Ort einen Text; das Feld des Fensters kaeme mit mehr zurecht. */
    static final int GROESSTE = 256;

    /** Was aus einer Antwort wird. */
    enum Bescheid {
        GUT,
        /** Leer oder nur Leerzeichen - wie Abbrechen. */
        LEER,
        ZU_LANG,
        FALSCHE_ZEICHEN
    }

    /** Die gepruefte Antwort - {@code text} ist immer genormt (auch bei einer Absage). */
    record Antwort(Bescheid bescheid, String text) {
    }

    Texteingabe {
        if (titel == null || beschriftung == null) {
            throw new IllegalArgumentException("Eine Texteingabe braucht Titel und"
                    + " Beschriftung - der Spieler muss lesen, was er eintippt");
        }
        if (hoechstlaenge < 1 || hoechstlaenge > GROESSTE) {
            throw new IllegalArgumentException("Hoechstlaenge 1 bis " + GROESSTE + ", nicht "
                    + hoechstlaenge);
        }
        if (erlaubt == null) {
            throw new IllegalArgumentException("Ohne Zeichenregel keine Texteingabe - sie"
                    + " naehme jedes Zeichen");
        }
        werte = werte == null ? Einsatz.keine() : werte;
        String v = genormt(vorbelegung);
        vorbelegung = v.length() > hoechstlaenge ? v.substring(0, hoechstlaenge) : v;
    }

    /** Aussen ohne Leerzeichen, innen je eines - dieselbe Form wie die Gravur. */
    static String genormt(String roh) {
        return roh == null ? "" : roh.trim().replaceAll(" +", " ");
    }

    /** Prueft eine Antwort aus dem Fenster. */
    Antwort pruefe(String roh) {
        String text = genormt(roh);
        if (text.isEmpty()) {
            return new Antwort(Bescheid.LEER, text);
        }
        if (text.length() > hoechstlaenge) {
            return new Antwort(Bescheid.ZU_LANG, text);
        }
        return new Antwort(erlaubt.test(text) ? Bescheid.GUT : Bescheid.FALSCHE_ZEICHEN, text);
    }

    /** Dieselbe Eingabe mit diesem Text im Feld - nach einer Absage zum Verbessern. */
    Texteingabe mitVorbelegung(String text) {
        return new Texteingabe(titel, beschriftung, werte, hoechstlaenge, erlaubt, text);
    }
}
