package de.freimarken.kern;

/**
 * Was ein Text sein darf, der in ein Protokoll geht und einem anderen gezeigt wird
 * (Schritt 16a).
 *
 * <p><b>EINE Stelle und nicht zwei.</b> Ein Meldegrund (Teil C), ein Strafgrund und ein
 * Aufhebungsgrund (Teil B) sind dieselbe Sache: Text, den ein Mensch tippt und ein
 * anderer Mensch in einer Chatzeile liest. Als die Pruefung zum zweiten Mal gebraucht
 * wurde, war die Versuchung, sie abzuschreiben - und zwei Kopien weichen voneinander ab.
 * Die, die dann das Abschnittszeichen vergisst, ist die, mit der ein Spieler in der
 * oeffentlichen Bannliste Farben faelscht.
 *
 * <p><b>Steuerzeichen werden ABGEWIESEN und nicht entfernt.</b> Ein Grund, der heimlich
 * anders aussieht als getippt, ist in einem Protokoll das Letzte, was man will: Der
 * Moderator schreibt etwas, liest es als etwas anderes, und niemand kann sagen, wo es
 * sich geaendert hat. Dazu gehoert das Abschnittszeichen, mit dem sich in einer Chatzeile
 * Farben und ganze Zeilen nachbauen liessen.
 *
 * <p>Die Grenzen kommen von aussen: Jede Spalte hat ihre eigene Laenge, und die Grenze
 * muss die der SPALTE sein - sonst bricht der strict mode von MariaDB mitten in einer
 * Buchung ab, und der Absender glaubt, es sei nichts passiert.
 */
public final class Klartext {

    /**
     * Die Fueller [10.12.2026, Pruefer 28]: als Buchstabe oder Symbol gefuehrt (Hangul-Fueller
     * Lo, leeres Braillemuster So), nicht als Leerraum und nicht als Formatzeichen - und doch
     * leer gezeichnet. Frueher zwei Mengen (Auftragsbuch A28, Hausbuch B28), jetzt diese eine.
     */
    private static final java.util.Set<Integer> FUELLER = java.util.Set.of(0x115F, 0x1160,
            0x3164, 0xFFA0, 0x2800);

    private Klartext() {
    }

    /**
     * Der Text ohne Rand - oder eine Klage.
     *
     * @param text      was getippt wurde
     * @param hoechstens die Laenge der Spalte, in die er geht
     * @param was       wie er in der Klage heissen soll ("Grund", "Vermerk")
     * @return der Text ohne Rand
     * @throws IllegalArgumentException wenn er fehlt, zu lang ist oder ein Steuerzeichen
     *         enthaelt
     */
    static String geprueft(String text, int hoechstens, String was) {
        if (text == null) {
            throw new IllegalArgumentException("Ein Eintrag ohne " + was);
        }
        String rein = ohneRand(text);
        if (rein.length() > hoechstens) {
            throw new IllegalArgumentException("Der " + was + " ist laenger als "
                    + hoechstens + " Zeichen (" + rein.length() + ")");
        }
        int stelle = ersteStoerung(rein);
        if (stelle >= 0) {
            throw new IllegalArgumentException("Der " + was + " enthaelt ein"
                    + " Steuerzeichen an Stelle " + stelle + ". Erlaubt ist, was man"
                    + " tippen kann - ein Abschnittszeichen faelschte Farben in der"
                    + " Zeile, die ein anderer liest");
        }
        return rein;
    }

    /**
     * Ob aus diesem Text ein Eintrag werden kann - dieselben Grenzen, ohne Wurf.
     *
     * <p>Fuer die Stelle VOR dem Anlegen: Ein Spieler, der zu kurz getippt hat, soll eine
     * Absage auf Deutsch lesen und keinen Wurf. Geprueft wird mit denselben Grenzen wie
     * in {@link #geprueft}, also gibt es nur eine Wahrheit darueber, was brauchbar ist.
     */
    static boolean brauchbar(String text, int kuerzestens, int hoechstens) {
        if (text == null) {
            return false;
        }
        String rein = ohneRand(text);
        return rein.length() >= kuerzestens && rein.length() <= hoechstens
                && ersteStoerung(rein) < 0;
    }

    /**
     * Ob jedes Zeichen zu sehen ist. Ein unsichtbares Umkehrzeichen dreht sonst die Zeile, in
     * der der Text steht.
     *
     * <p>Nur beim EINTIPPEN zu fragen und darum nicht in {@link #geprueft}: Das laeuft auch
     * beim Lesen gespeicherter Eintraege, und ein alter mit so einem Zeichen waere unlesbar.
     * Alte Stadtregeln bereinigt seit L44 {@link Freistadtbuch#bereinigeAlteRegeln} beim
     * Start mit {@link #ohneUnsichtbare} - nach derselben Zeichenregel.
     */
    public static boolean nurSichtbares(String text) {
        return text.codePoints().noneMatch(Klartext::stoerzeichen);
    }

    /**
     * Ob dieses Zeichen ein unsichtbares Steuer-, Format- oder Trennzeichen ist - DIE
     * Zeichenregel hinter {@link #nurSichtbares} und {@link #ohneUnsichtbare} [L44].
     */
    private static boolean stoerzeichen(int zeichen) {
        int art = Character.getType(zeichen);
        return art == Character.CONTROL || art == Character.FORMAT
                || art == Character.LINE_SEPARATOR || art == Character.PARAGRAPH_SEPARATOR;
    }

    /**
     * Der Text ohne die Zeichen, die {@link #nurSichtbares} abweist [L44] - fuer alte,
     * gespeicherte Eintraege aus der Zeit vor der Regel. {@code null} bleibt {@code null}.
     */
    public static String ohneUnsichtbare(String text) {
        if (text == null) {
            return null;
        }
        StringBuilder rein = new StringBuilder(text.length());
        text.codePoints().filter(zeichen -> !stoerzeichen(zeichen))
                .forEach(rein::appendCodePoint);
        return rein.toString();
    }

    /**
     * Ob dieses Zeichen etwas zeigt [10.12.2026, Pruefer 28] - DIE Zaehlregel hinter
     * {@link #sichtbarBrauchbar}. Nicht sichtbar ist: Leerraum ({@code isWhitespace},
     * {@code isSpaceChar}, alles bis zum Leerzeichen), Steuer- und Formatzeichen, Zeilen- und
     * Absatztrenner, ein Fueller ({@link #FUELLER}), ein kombinierendes Zeichen (Kategorie Mn,
     * Me - es setzt nur etwas auf ein anderes) und ein Variantenwaehler (FE00-FE0F,
     * E0100-E01EF). Ein solches Zeichen bleibt NEBEN echtem Text erlaubt (Akzente, Thai,
     * Emoji mit Variantenwaehler) - es zaehlt nur nicht als das eine sichtbare.
     */
    public static boolean sichtbaresZeichen(int zeichen) {
        if (zeichen <= ' ' || Character.isWhitespace(zeichen)
                || Character.isSpaceChar(zeichen) || FUELLER.contains(zeichen)
                || (zeichen >= 0xFE00 && zeichen <= 0xFE0F)
                || (zeichen >= 0xE0100 && zeichen <= 0xE01EF)) {
            return false;
        }
        int art = Character.getType(zeichen);
        return art != Character.CONTROL && art != Character.FORMAT
                && art != Character.LINE_SEPARATOR && art != Character.PARAGRAPH_SEPARATOR
                && art != Character.NON_SPACING_MARK && art != Character.ENCLOSING_MARK;
    }

    /** Ob der Text mindestens ein {@link #sichtbaresZeichen} hat - mehr fragt das nicht. */
    public static boolean hatSichtbares(String text) {
        return text != null && text.codePoints().anyMatch(Klartext::sichtbaresZeichen);
    }

    /**
     * Text ist sichtbar brauchbar [10.12.2026, Pruefer 28] - DIE Regel fuer jede Eingabe, die
     * ein anderer liest: kein unsichtbares Steuer-, Format- oder Umkehrzeichen
     * ({@link #nurSichtbares}) und mindestens ein Zeichen, das etwas zeigt
     * ({@link #hatSichtbares}). Ein Text nur aus geschuetzten Leerzeichen, Fuellern,
     * kombinierenden Zeichen oder Variantenwaehlern sagt so wenig wie ein leerer.
     */
    public static boolean sichtbarBrauchbar(String text) {
        return text != null && nurSichtbares(text) && hatSichtbares(text);
    }

    /**
     * Eine Eingabe vor dem Anlegen [10.12.2026, Pruefer 28]: {@link #brauchbar} (Laenge, kein
     * Abschnittszeichen) und {@link #sichtbarBrauchbar}. Bei {@code kuerzestens} 0 bleibt der
     * leere Text erlaubt (ein freiwilliger Vermerk; nur Leerraum gilt als leer); ein nicht
     * leerer muss etwas zeigen - nur Fueller etwa wird abgewiesen.
     */
    public static boolean eingabeBrauchbar(String text, int kuerzestens, int hoechstens) {
        return brauchbar(text, kuerzestens, hoechstens)
                && (ohneRand(text).isEmpty() || sichtbarBrauchbar(text));
    }

    /**
     * Der Text ohne Rand [10.12.2026, F28] - die EINE Regel fuer {@link #geprueft} und
     * {@link #brauchbar}. Rand ist, was {@code trim} nimmt (bis zum Leerzeichen), und dazu
     * jeder Leerraum: {@code Character.isWhitespace} oder {@code isSpaceChar}. Sonst war ein
     * Text aus geschuetzten Leerzeichen (0x00A0, 0x2007, 0x202F) brauchbar und stand als
     * leere Zeile im Protokoll.
     */
    private static String ohneRand(String text) {
        int anfang = 0;
        int ende = text.length();
        while (anfang < ende && leerraum(text.charAt(anfang))) {
            anfang++;
        }
        while (ende > anfang && leerraum(text.charAt(ende - 1))) {
            ende--;
        }
        return text.substring(anfang, ende);
    }

    private static boolean leerraum(char zeichen) {
        return zeichen <= ' ' || Character.isWhitespace(zeichen)
                || Character.isSpaceChar(zeichen);
    }

    /**
     * Die Stelle des ersten Zeichens, das nicht hineingehoert - oder -1.
     *
     * <p>Die Stelle und nicht ein {@code boolean}: Die Klage soll sie nennen. Ein
     * unsichtbares Zeichen in einem 200 Zeichen langen Grund findet sonst niemand.
     */
    private static int ersteStoerung(String rein) {
        for (int stelle = 0; stelle < rein.length(); stelle++) {
            char zeichen = rein.charAt(stelle);
            if (zeichen < ' ' || zeichen == '§' || zeichen == '\u007f') {
                return stelle;
            }
        }
        return -1;
    }
}
