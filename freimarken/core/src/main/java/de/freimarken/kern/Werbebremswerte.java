package de.freimarken.kern;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Die Werbebremse [D40, Teil C "Chat- bzw. Werbebremse"]: keine fremde Serveradresse
 * im Chat, in Befehlen, auf Schildern, in Buechern, am Amboss und in Textfenstern.
 *
 * <p><b>Die Regel steht HIER und nur hier</b> ({@link #treffer}). Jeder Weg im Plugin
 * fragt dieselbe Methode - die Adresswache fuer Chat, Befehle, Schilder, Buecher und
 * Amboss, die Dialogeingabe fuer alle Textfenster.
 *
 * <p><b>Erkannt wird:</b>
 * <ul>
 *   <li>ein Name mit Punkt und einer ENDUNG aus der Liste {@code endungen}
 *       ({@code play.beispiel.de}). Nur eine Endung aus der Liste zaehlt - sonst traefen
 *       "z.B." und "Abs.3". Endungen, die im Deutschen ein Wort sind ("es", "so", "in"),
 *       stehen ab Werk darum NICHT darin.</li>
 *   <li>eine IPv4-Adresse mit vier Zahlen bis 255 ({@code 1.5} und {@code 1.21.4} nicht).</li>
 *   <li>verschleiert: "punkt"/"dot" zwischen Leerzeichen, ein Punkt in Klammern
 *       ({@code (.)}, {@code [punkt]}) und Leerzeichen VOR einem Punkt
 *       ({@code beispiel .de}). Leerzeichen NACH einem Punkt bleiben stehen - sonst wuerde
 *       aus "Komm mit. Es geht" die Adresse "mit.es".</li>
 * </ul>
 *
 * <p><b>Ausnahmen</b> gelten mit allen Unternamen: {@code beispiel.de} laesst auch
 * {@code karte.beispiel.de} durch.
 *
 * @param an          ob die Bremse greift
 * @param endungen    die Endungen, die eine Adresse ausmachen, klein und ohne Punkt
 * @param ausnahmen   Namen, die immer erlaubt sind (der eigene Server), klein
 * @param freieBefehle Befehle, deren Text NICHT geprueft wird - /melden muss eine
 *                    Adresse nennen koennen, sonst ist Werbung nicht meldbar
 * @param ambossRuheSekunden so oft hoechstens ein Satz am Amboss (0 bis
 *                    {@link #LAENGSTE_AMBOSS_RUHE}) - das Ereignis kommt bei jedem Tastendruck
 * @param wortfilter  der Wortfilter: laeuft auf denselben Wegen und mit denselben freien
 *                    Befehlen (eine Beleidigung muss man melden koennen), auch wenn {@code an}
 *                    false ist
 */
public record Werbebremswerte(boolean an, List<String> endungen, List<String> ausnahmen,
                              List<String> freieBefehle, int ambossRuheSekunden,
                              Wortfilterwerte wortfilter) {

    public static final String PFAD_AN = "moderation.werbebremse.an";
    public static final String PFAD_ENDUNGEN = "moderation.werbebremse.endungen";
    public static final String PFAD_AUSNAHMEN = "moderation.werbebremse.ausnahmen";
    public static final String PFAD_FREIE_BEFEHLE = "moderation.werbebremse.freie-befehle";
    public static final String PFAD_AMBOSS_RUHE = "moderation.werbebremse.amboss-ruhe-sekunden";

    /** Die laengste Ruhe am Amboss in Sekunden. */
    public static final int LAENGSTE_AMBOSS_RUHE = 300;

    /** Ab Werk hoechstens ein Satz je 5 Sekunden am Amboss. */
    public static final int VORGABE_AMBOSS_RUHE = 5;

    public static final List<String> VORGABE_ENDUNGEN = List.of("de", "com", "net", "org",
            "eu", "at", "ch", "io", "gg", "me", "tv", "cc", "xyz", "info", "online", "fun",
            "club", "pro", "nl", "uk", "co", "ru", "pl", "fr", "us", "biz", "host", "games",
            "network");

    /** Ab Werk leer - die eigene Adresse traegt der Betreiber ein. */
    public static final List<String> VORGABE_AUSNAHMEN = List.of();

    /**
     * Melden, Strafen und Meldungen bearbeiten: dort MUSS eine Adresse stehen koennen. Dazu
     * die Adress-Banne von Vanilla und die Rechteverwaltung (Rechteknoten wie
     * {@code plugin.info} saehen sonst wie Adressen aus).
     */
    public static final List<String> VORGABE_FREIE_BEFEHLE = List.of("melden", "meldung",
            "strafe", "freimarken", "ban-ip", "pardon-ip", "lp", "luckperms");

    /**
     * Auch ohne Eintrag in der Datei frei [27.12.2026]: Ein Fehlerbericht muss ein gesperrtes
     * Wort oder eine Adresse nennen koennen, und lesen kann ihn nur das Team.
     */
    private static final java.util.Set<String> IMMER_FREI = java.util.Set.of("bugreport", "bug");

    public static final Werbebremswerte VORGABE = new Werbebremswerte(true,
            VORGABE_ENDUNGEN, VORGABE_AUSNAHMEN, VORGABE_FREIE_BEFEHLE, VORGABE_AMBOSS_RUHE,
            Wortfilterwerte.VORGABE);

    private static final Pattern IN_KLAMMERN = Pattern.compile(
            "\\s*[(\\[{<]\\s*(?:\\.|punkt|dot)\\s*[)\\]}>]\\s*");
    private static final Pattern ALS_WORT = Pattern.compile("\\s+(?:punkt|dot)\\s+");
    /** Leerzeichen auf BEIDEN Seiten: "beispiel . de" - "Komm mit. Es" hat davor keins. */
    private static final Pattern UM_PUNKT = Pattern.compile("\\s+\\.\\s+");
    private static final Pattern VOR_PUNKT = Pattern.compile("\\s+\\.");
    /** Unsichtbare Formatzeichen (Nullbreite-Leerzeichen, weiches Trennzeichen ...). */
    private static final Pattern UNSICHTBAR = Pattern.compile("\\p{Cf}+");
    /** Fremde Punkte, die NFKC nicht zum Punkt macht: ideographisch und halbbreit. */
    private static final Pattern FREMDER_PUNKT = Pattern.compile("[\\u3002\\uFF0E\\uFF61]");
    /** Eine Zeile, die NUR eine Endung traegt (mit Port oder Pfad): "de", "de:25565". */
    private static final Pattern NUR_ENDUNG = Pattern.compile("([a-z]{2,24})(?:[:/]\\S*)?");
    private static final Pattern NAME = Pattern.compile(
            "(?<![a-z0-9-])((?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+([a-z]{2,24}))"
                    + "(?![a-z0-9-])");
    private static final Pattern IPV4 = Pattern.compile(
            "(?<![0-9.])(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})(?![0-9])");

    /** Ohne Wortfilter. */
    public Werbebremswerte(boolean an, List<String> endungen, List<String> ausnahmen,
                           List<String> freieBefehle, int ambossRuheSekunden) {
        this(an, endungen, ausnahmen, freieBefehle, ambossRuheSekunden, Wortfilterwerte.AUS);
    }

    public Werbebremswerte {
        if (wortfilter == null) {
            throw new IllegalArgumentException("Der Wortfilter fehlt - aus heisst "
                    + Wortfilterwerte.PFAD_AN + ": false");
        }
        endungen = rein(endungen, PFAD_ENDUNGEN, true);
        ausnahmen = rein(ausnahmen, PFAD_AUSNAHMEN, true);
        freieBefehle = freieBefehle == null ? List.of() : freieBefehle.stream()
                .map(Befehlsname::ausEintrag).filter(s -> !s.isEmpty()).distinct().toList();
        if (ambossRuheSekunden < 0 || ambossRuheSekunden > LAENGSTE_AMBOSS_RUHE) {
            throw new IllegalArgumentException(PFAD_AMBOSS_RUHE + " ist 0 bis "
                    + LAENGSTE_AMBOSS_RUHE + ", nicht " + ambossRuheSekunden);
        }
    }

    private static List<String> rein(List<String> roh, String pfad, boolean ohnePunkt) {
        if (roh == null) {
            throw new IllegalArgumentException(pfad + " darf leer sein, aber nicht fehlen");
        }
        List<String> namen = new ArrayList<>();
        for (String eintrag : roh) {
            String s = eintrag == null ? "" : eintrag.trim().toLowerCase(Locale.ROOT);
            while (ohnePunkt && s.startsWith(".")) {
                s = s.substring(1);
            }
            if (s.isEmpty() || s.contains(" ")) {
                throw new IllegalArgumentException("Der Eintrag \"" + eintrag + "\" in "
                        + pfad + " ist leer oder hat ein Leerzeichen");
            }
            if (!namen.contains(s)) {
                namen.add(s);
            }
        }
        return List.copyOf(namen);
    }

    /**
     * Die erste Adresse in diesem Text, wie sie nach dem Entschleiern dasteht - oder leer.
     * Bei {@code an: false} immer leer.
     */
    public Optional<String> treffer(String text) {
        if (!an || text == null || text.isBlank()) {
            return Optional.empty();
        }
        String klar = entschleiert(text);
        Matcher ip = IPV4.matcher(klar);
        while (ip.find()) {
            if (alleBis255(ip)) {
                return Optional.of(ip.group());
            }
        }
        Matcher name = NAME.matcher(klar);
        while (name.find()) {
            String adresse = name.group(1);
            if (endungen.contains(name.group(2)) && !ausgenommen(adresse)) {
                return Optional.of(adresse);
            }
        }
        return Optional.empty();
    }

    /** Ob der Text dieses getippten Befehls geprueft wird. */
    public boolean prueftBefehl(String getippt) {
        String name = Befehlsname.ausGetippt(getippt);
        return !name.isEmpty() && !freieBefehle.contains(name) && !IMMER_FREI.contains(name);
    }

    /**
     * Die erste Adresse in mehrzeiligem Text (Schildzeilen, Buchseiten) - oder leer.
     *
     * <p>Mit Leerzeichen verbunden, und dazu EINE Naht ohne Trenner: Endet eine Zeile mit
     * einem Punkt und beginnt die naechste mit einer Ziffer oder traegt sie NUR eine Endung
     * aus der Liste, gehoeren beide zusammen ("play.beispiel." / "de"). Nicht jede Zeile
     * ohne Trenner: "Geschlossen." / "Online bestellen" waere sonst eine Adresse.
     */
    public Optional<String> trefferInZeilen(List<String> zeilen) {
        if (!an || zeilen == null || zeilen.isEmpty()) {
            return Optional.empty();
        }
        List<String> klar = new ArrayList<>();
        for (String zeile : zeilen) {
            klar.add(zeile == null ? "" : entschleiert(zeile).strip());
        }
        Optional<String> verbunden = treffer(String.join(" ", klar));
        if (verbunden.isPresent()) {
            return verbunden;
        }
        for (int i = 0; i + 1 < klar.size(); i++) {
            String naechste = klar.get(i + 1);
            if (klar.get(i).endsWith(".") && !naechste.isEmpty()
                    && (Character.isDigit(naechste.charAt(0)) || nurEndung(naechste))) {
                Optional<String> genaeht = treffer(klar.get(i) + naechste);
                if (genaeht.isPresent()) {
                    return genaeht;
                }
            }
        }
        return Optional.empty();
    }

    private boolean nurEndung(String zeile) {
        Matcher m = NUR_ENDUNG.matcher(zeile);
        return m.matches() && endungen.contains(m.group(1));
    }

    /**
     * Klein, und jede Verschleierung des Punkts als Punkt.
     *
     * <p>Zuerst NFKC (Vollbreite-Buchstaben, geschuetzte Leerzeichen und der Punkt
     * U+FF0E werden zu ihrer schlichten Form), dann fallen unsichtbare Formatzeichen weg,
     * und die fremden Punkte, die NFKC stehen laesst, werden zum Punkt.
     */
    static String entschleiert(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFKC);
        s = UNSICHTBAR.matcher(s).replaceAll("");
        s = FREMDER_PUNKT.matcher(s).replaceAll(".");
        s = s.toLowerCase(Locale.ROOT);
        s = IN_KLAMMERN.matcher(s).replaceAll(".");
        s = ALS_WORT.matcher(s).replaceAll(".");
        s = UM_PUNKT.matcher(s).replaceAll(".");
        return VOR_PUNKT.matcher(s).replaceAll(".");
    }

    private static boolean alleBis255(Matcher ip) {
        for (int i = 1; i <= 4; i++) {
            if (Integer.parseInt(ip.group(i)) > 255) {
                return false;
            }
        }
        return true;
    }

    private boolean ausgenommen(String adresse) {
        for (String frei : ausnahmen) {
            if (adresse.equals(frei) || adresse.endsWith("." + frei)) {
                return true;
            }
        }
        return false;
    }

    /** Was auffaellt, ohne ein Fehler zu sein - fuer den Startbericht. */
    public List<String> ungereimtheiten() {
        List<String> saetze = new ArrayList<>();
        if (!an) {
            saetze.add(PFAD_AN + " ist false - Serveradressen gehen ungebremst durch Chat,"
                    + " Schilder und Buecher.");
        } else if (endungen.isEmpty()) {
            saetze.add(PFAD_ENDUNGEN + " ist leer - erkannt werden nur IP-Adressen.");
        }
        return List.copyOf(saetze);
    }

    /** Die Rechenprobe fuer den Bericht. */
    public String rechenprobe() {
        if (!an) {
            return "Werbebremse: aus.";
        }
        return "Werbebremse: an, " + endungen.size() + " Endung(en), " + ausnahmen.size()
                + " Ausnahme(n)" + (ausnahmen.isEmpty() ? "" : " (" + String.join(", ",
                ausnahmen) + ")") + ", frei: " + String.join(", ", freieBefehle)
                + ", Amboss-Ruhe " + ambossRuheSekunden + " s.";
    }
}
