package de.freimarken.kern;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Die Nutzlast von {@code freimarken ki-antwort <nummer> <nutzlast>} [19.12.2026, R56,
 * Entwurf 10.3] - Base64URL ohne Auffuellung (RFC 4648 Abschnitt 5) der UTF-8-Zeichenkette
 * {@code <zustand>\n<seite>\n<antwort>}.
 *
 * <p><b>Warum Base64URL:</b> Der Manager schreibt den Befehl als EINE Zeile auf die Konsole
 * des Servers, und ein Antworttext mit Umbruch waere dort ein zweiter Befehl. Die Nutzlast
 * enthaelt darum nur {@code [A-Za-z0-9_-]}.
 *
 * <p><b>Die Pruefung ist streng, und ihre Klagen nennen nie den Inhalt</b>: Eine kaputte
 * Nutzlast wird im Protokoll gemeldet, und dort hat der Antworttext eines Spielers nichts zu
 * suchen (30 Tage Aufbewahrung gelten fuer die Tabelle, nicht fuer das Serverprotokoll).
 * <ul>
 *   <li>Zeichen werden VOR dem Dekodieren geprueft: Javas Dekoder naehme auch {@code =}
 *       an, und eine Nutzlast mit Auffuellung ist nach 10.3 keine.</li>
 *   <li>UTF-8 wird streng gelesen - ein kaputtes Byte ist eine Klage und kein Fragezeichen
 *       im Chat.</li>
 *   <li>Getrennt wird mit Grenze 3: Leere Felder am Ende gehoeren dazu, und die Antwort
 *       darf selbst keinen Umbruch tragen - tut sie es doch, ist er Teil der Antwort und
 *       wird bei der Anzeige zu Leerraum ({@link #saeubere}).</li>
 *   <li>Die 350 Zeichen sind CODEPUNKTE: Der Manager zaehlt in Python, und dort ist ein
 *       Zeichen ein Codepunkt, kein UTF-16-Stueck.</li>
 * </ul>
 *
 * @param zustand einer der neun Zustaende des Managers ({@link KiZustand#vomManager()})
 * @param seite   leer oder ein Wiki-Name {@code [a-z0-9-]{1,64}}
 * @param antwort leer ausser bei {@link KiZustand#BEANTWORTET}, dort 1 bis 350 Zeichen
 */
public record KiNutzlast(KiZustand zustand, String seite, String antwort) {

    /** Die laengste Nutzlast in Zeichen (10.3). */
    public static final int HOECHSTENS_NUTZLAST = 2000;

    /** Die laengste Antwort im Chat in Zeichen (Codepunkten), 2.2 und 10.3. */
    public static final int HOECHSTENS_ANTWORT = 350;

    /** Was eine Nutzlast an Zeichen tragen darf - Base64URL ohne Auffuellung. */
    public static final Pattern ZEICHEN = Pattern.compile("[A-Za-z0-9_-]{1,"
            + HOECHSTENS_NUTZLAST + "}");

    /** Die Form eines Wiki-Namens in der Nutzlast (10.3). */
    public static final Pattern SEITE = Pattern.compile("[a-z0-9-]{1,64}");

    public KiNutzlast {
        if (zustand == null || !zustand.vomManager()) {
            throw new IllegalArgumentException("Der Zustand ist keiner, den der Manager meldet");
        }
        seite = seite == null ? "" : seite;
        antwort = antwort == null ? "" : antwort;
        if (!seite.isEmpty() && !SEITE.matcher(seite).matches()) {
            throw new IllegalArgumentException("Die Seite hat nicht die Form [a-z0-9-]{1,64}");
        }
        if (zustand == KiZustand.BEANTWORTET) {
            if (antwort.isBlank()) {
                throw new IllegalArgumentException("Eine beantwortete Frage braucht eine"
                        + " Antwort");
            }
            if (antwort.codePointCount(0, antwort.length()) > HOECHSTENS_ANTWORT) {
                throw new IllegalArgumentException("Die Antwort hat mehr als "
                        + HOECHSTENS_ANTWORT + " Zeichen");
            }
        } else if (!antwort.isEmpty()) {
            throw new IllegalArgumentException("Eine Antwort gibt es nur bei beantwortet");
        }
    }

    /**
     * Liest eine Nutzlast. Wirft {@link IllegalArgumentException} mit einem Grund, der den
     * Inhalt NICHT nennt - der Aufrufer schreibt ihn ins Protokoll.
     */
    public static KiNutzlast lies(String nutzlast) {
        String[] teile = klartext(nutzlast).split("\n", 3);
        if (teile.length != 3) {
            throw new IllegalArgumentException("Die Nutzlast hat nicht drei Felder"
                    + " (zustand, seite, antwort)");
        }
        KiZustand zustand = KiZustand.ausWort(teile[0]);
        if (zustand == null || !zustand.vomManager()) {
            throw new IllegalArgumentException("Der Zustand ist unbekannt oder keiner, den"
                    + " der Manager meldet");
        }
        return new KiNutzlast(zustand, teile[1], teile[2]);
    }

    /**
     * Der Klartext einer Nutzlast: Zeichen und Laenge geprueft, Base64URL ohne Auffuellung,
     * strenges UTF-8. Auch {@link GeschenkNutzlast} liest hier. Die Klagen nennen den Inhalt
     * nicht.
     */
    static String klartext(String nutzlast) {
        if (nutzlast == null || !ZEICHEN.matcher(nutzlast).matches()) {
            throw new IllegalArgumentException("Die Nutzlast ist leer, laenger als "
                    + HOECHSTENS_NUTZLAST + " Zeichen oder traegt Zeichen ausserhalb von"
                    + " Base64URL ohne Auffuellung");
        }
        byte[] roh;
        try {
            roh = Base64.getUrlDecoder().decode(nutzlast);
        } catch (IllegalArgumentException kaputt) {
            // Die Meldung des Dekoders nennt ein Zeichen der Eingabe - sie bleibt draussen.
            throw new IllegalArgumentException("Die Nutzlast ist kein gueltiges Base64URL");
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(roh)).toString();
        } catch (CharacterCodingException kaputt) {
            throw new IllegalArgumentException("Die Nutzlast ist kein gueltiges UTF-8");
        }
    }

    /** Die Gegenrichtung zu {@link #lies} - fuer Proben und als Beispiel fuer den Manager. */
    public String schreibe() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (zustand.wort() + "\n" + seite + "\n" + antwort)
                        .getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Ein Text fuer den Chat als REINER Text [6.1]: ohne Paragrafenzeichen (der Client liest
     * es in jedem Text als Farbcode), ohne Steuer- und Formatzeichen (Umbrueche, Tabulatoren,
     * Richtungswechsel), Leerraum zusammengezogen. Spitze Klammern bleiben - der Text geht
     * als Blatt in die Zeile und wird nie als Satz gelesen, ein Tag steht also woertlich da.
     */
    public static String saeubere(String text) {
        if (text == null) {
            return "";
        }
        // Erst der Farbcode als Paar (Paragrafenzeichen und sein Codezeichen), dann ein
        // einzelnes Paragrafenzeichen - sonst stuende vom Code ein loser Buchstabe da.
        String ohneCodes = PARAGRAF_MIT_CODE.matcher(text).replaceAll("")
                .replace(PARAGRAF, "");
        StringBuilder rein = new StringBuilder(ohneCodes.length());
        ohneCodes.codePoints().forEach(zeichen -> {
            int art = Character.getType(zeichen);
            if (Character.isISOControl(zeichen) || art == Character.FORMAT
                    || art == Character.LINE_SEPARATOR
                    || art == Character.PARAGRAPH_SEPARATOR) {
                rein.append(' ');
                return;
            }
            rein.appendCodePoint(zeichen);
        });
        return rein.toString().replaceAll("\\s+", " ").strip();
    }

    /** Das Paragrafenzeichen, als Escape geschrieben (die Quellen bleiben ASCII). */
    private static final String PARAGRAF = "\u00a7";

    /** Ein Farb- oder Formatcode des alten Chats: Paragrafenzeichen und ein Codezeichen. */
    private static final Pattern PARAGRAF_MIT_CODE = Pattern.compile(
            PARAGRAF + "[0-9A-Fa-fK-Ok-oRrXx]");
}
