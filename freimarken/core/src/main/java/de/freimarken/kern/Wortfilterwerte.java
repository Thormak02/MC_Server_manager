package de.freimarken.kern;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Der Wortfilter [25.12.2026]: grobe Beleidigungen, Rassismus und Drohungen gehen nicht hinaus.
 * Er laeuft auf denselben Wegen wie die {@link Werbebremswerte Werbebremse}.
 *
 * <p><b>Dieselbe Liste und dieselbe Regel</b> hat die Spielerseite fuer Gruesse zu Geschenken
 * ({@code spielerseite/wortfilter.py} und {@code .txt}); eine Probe des Managers haelt die
 * Listen gleich.
 *
 * <p><b>Ein Eintrag</b> trifft nur das ganze Wort ({@code arsch}); mit Sternen ueberall im Wort
 * ({@code *fotze*}) - nur fuer Silben, die in keinem harmlosen Wort stecken; mehrere Woerter
 * treffen die Folge. Gross und klein, Akzente, scharfes S, Umlaute, "4rsch", "a.r.s.c.h" und
 * "fiiick" erkennt der Filter selbst. Ein Filter faengt Woerter, keine Absicht: Wer will, umgeht
 * ihn - die Meldung ans Team und /strafe bleiben der Weg.
 */
public final class Wortfilterwerte {

    public static final String PFAD_AN = "moderation.wortfilter.an";
    public static final String PFAD_WOERTER = "moderation.wortfilter.woerter";

    public static final List<String> VORGABE_WOERTER = List.of(
            "*arschloch*", "arsch", "arschgeige", "*hurensohn*", "*hurensoehne*",
            "*hurensohne*", "*hurenkind*", "hure", "huren", "*wichser*", "wichsen", "wixer",
            "*fotze*", "fotzen", "*missgeburt*", "*schlampe*", "nutte", "nutten",
            "*schwuchtel*", "*spasti*", "spast", "spasten", "mongo", "mongos", "bastard",
            "bastarde", "*drecksau*", "*dreckschwein*", "abschaum", "untermensch",
            "untermenschen", "fick", "ficke", "ficken", "fickt", "ficker", "gefickt",
            "*motherfuck*", "*fuck*", "cunt", "cunts", "bitch", "bitches", "whore", "slut",
            "*faggot*", "retard", "retarded", "*nigger*", "nigga", "niggas", "neger", "kanake",
            "kanaken", "*zigeuner*", "*judensau*", "*heilhitler*", "heil hitler", "sieg heil",
            "hitler", "nazi", "nazis", "vergasen", "vergast", "gaskammer", "stirb", "verreck",
            "verrecke", "bring dich um", "bringe dich um", "toete dich", "kys", "kill yourself",
            "haeng dich auf", "vergewaltigen", "vergewaltigt", "vergewaltiger", "*kinderfick*",
            "*paedophil*", "*padophil*", "rape", "rapist");

    /** Ziffern und Zeichen, die fuer einen Buchstaben stehen - nur neben einem Buchstaben. */
    private static final Map<Character, Character> ERSATZ = Map.of('0', 'o', '1', 'i', '3', 'e',
            '4', 'a', '5', 's', '7', 't', '@', 'a', '$', 's', '!', 'i', '|', 'i');
    private static final Pattern ERSATZ_MUSTER = Pattern.compile(
            "(?<=[a-z])[013457@$!|]+(?=[a-z])|(?<![a-z0-9])[013457@$!|](?=[a-z])");
    /** Kyrillische Buchstaben, die wie lateinische aussehen, und ihre Gegenstuecke. */
    private static final String KYRILLISCH =
            "\u0430\u0435\u043e\u0440\u0441\u0443\u0445\u043a\u0456\u0455";
    private static final String LATEINISCH = "aeopcyxkis";
    private static final Pattern AKZENT = Pattern.compile("\\p{M}+");
    private static final Pattern UNSICHTBAR = Pattern.compile("\\p{Cf}+");
    private static final Pattern WORT = Pattern.compile("[a-z]+");
    private static final Pattern GEDEHNT = Pattern.compile("(.)\\1{2,}");

    // Hinter den Mustern: Der Konstruktor braucht sie schon.
    public static final Wortfilterwerte VORGABE = new Wortfilterwerte(true, VORGABE_WOERTER);

    /** Ohne Filter. */
    public static final Wortfilterwerte AUS = new Wortfilterwerte(false, List.of());

    private final boolean an;
    private final List<String> woerter;
    private final Set<String> ganze = new HashSet<>();
    private final List<String> teile = new ArrayList<>();
    private final List<String> folgen = new ArrayList<>();

    public Wortfilterwerte(boolean an, List<String> woerter) {
        if (woerter == null) {
            throw new IllegalArgumentException(PFAD_WOERTER
                    + " darf leer sein, aber nicht fehlen");
        }
        this.an = an;
        Set<String> rein = new LinkedHashSet<>();
        for (String eintrag : woerter) {
            String s = eintrag == null ? "" : eintrag.strip();
            boolean ueberall = s.length() > 2 && s.startsWith("*") && s.endsWith("*");
            String kern = String.join(" ", WORT.matcher(glatt(s)).results()
                    .map(java.util.regex.MatchResult::group).toList());
            // Unter drei Buchstaben traefe er jedes zweite Wort.
            if (kern.replace(" ", "").length() < 3) {
                throw new IllegalArgumentException("Der Eintrag \"" + eintrag + "\" in "
                        + PFAD_WOERTER + " hat weniger als drei Buchstaben");
            }
            rein.add(s);
            if (ueberall) {
                teile.add(kern.replace(" ", ""));
            } else if (kern.contains(" ")) {
                folgen.add(" " + kern + " ");
            } else {
                ganze.add(kern);
            }
        }
        this.woerter = List.copyOf(rein);
    }

    public boolean an() {
        return an;
    }

    public List<String> woerter() {
        return woerter;
    }

    /** Das erste gesperrte Wort in diesem Text, so wie der Filter es liest - oder leer. */
    public Optional<String> treffer(String text) {
        if (!an || text == null || text.isBlank()) {
            return Optional.empty();
        }
        // Umlaute stehen in der Liste als ae, oe, ue - geschrieben werden sie so oder so.
        String offen = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT)
                .replace("\u00e4", "ae").replace("\u00f6", "oe").replace("\u00fc", "ue");
        return trefferIn(text).or(() -> trefferIn(offen));
    }

    private Optional<String> trefferIn(String fassung) {
        List<String> gelesen = woerterAus(fassung);
        for (String wort : gelesen) {
            for (String form : List.of(wort, GEDEHNT.matcher(wort).replaceAll("$1"),
                    GEDEHNT.matcher(wort).replaceAll("$1$1"))) {
                if (ganze.contains(form) || teile.stream().anyMatch(form::contains)) {
                    return Optional.of(form);
                }
            }
        }
        String satz = " " + String.join(" ", gelesen) + " ";
        return folgen.stream().filter(satz::contains).map(String::strip).findFirst();
    }

    /** Klein, ohne Akzente und Unsichtbares, scharfes S als ss, Ersatzzeichen als Buchstaben. */
    private static String glatt(String text) {
        StringBuilder klein = new StringBuilder(text.toLowerCase(Locale.ROOT)
                .replace("\u00df", "ss"));
        for (int i = 0; i < klein.length(); i++) {
            int stelle = KYRILLISCH.indexOf(klein.charAt(i));
            if (stelle >= 0) {
                klein.setCharAt(i, LATEINISCH.charAt(stelle));
            }
        }
        String ohne = UNSICHTBAR.matcher(AKZENT.matcher(Normalizer.normalize(klein,
                Normalizer.Form.NFKD)).replaceAll("")).replaceAll("");
        return ERSATZ_MUSTER.matcher(ohne).replaceAll(t -> {
            StringBuilder buchstaben = new StringBuilder();
            for (char z : t.group().toCharArray()) {
                buchstaben.append(ERSATZ.get(z).charValue());
            }
            return Matcher.quoteReplacement(buchstaben.toString());
        });
    }

    /** Die Woerter der Reihe nach; einzeln gesetzte Buchstaben ("a r s c h") als EIN Wort. */
    private static List<String> woerterAus(String text) {
        List<String> gelesen = new ArrayList<>();
        StringBuilder einzeln = new StringBuilder();
        Matcher m = WORT.matcher(glatt(text));
        while (m.find()) {
            if (m.group().length() == 1) {
                einzeln.append(m.group());
                continue;
            }
            if (!einzeln.isEmpty()) {
                gelesen.add(einzeln.toString());
                einzeln.setLength(0);
            }
            gelesen.add(m.group());
        }
        if (!einzeln.isEmpty()) {
            gelesen.add(einzeln.toString());
        }
        return gelesen;
    }

    @Override
    public boolean equals(Object andere) {
        return andere instanceof Wortfilterwerte w && w.an == an && w.woerter.equals(woerter);
    }

    @Override
    public int hashCode() {
        return 31 * woerter.hashCode() + Boolean.hashCode(an);
    }

    @Override
    public String toString() {
        return "Wortfilterwerte[an=" + an + ", woerter=" + woerter.size() + "]";
    }

    /** Die Rechenprobe fuer den Bericht. */
    public String rechenprobe() {
        return an ? "Wortfilter: an, " + woerter.size() + " Eintraege." : "Wortfilter: aus.";
    }
}
