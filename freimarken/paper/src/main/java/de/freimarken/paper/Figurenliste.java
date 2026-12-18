package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code figuren:} aus der {@code config.yml} [07.12.2026, O1] - die benannten
 * Dorfbewohner an den Orten (Schmied, Spendenstock, Gestuet ...). Rein, ohne Server.
 *
 * <p><b>Datenvertrag mit der Bauseite</b> (Installer aus {@code config-altfurt.yml}):
 * je Figur eine stabile Kennung {@code [a-z0-9-]} mit {@code welt}, {@code ort: [x, y, z,
 * blick]}, {@code beruf}, {@code typ}, {@code name}, {@code menue} und optional
 * {@code plausch: "Zeile1|Zeile2"}. Die Orte liefert die Welt; die Vorgabe ist leer.
 *
 * <p>Beruf und Typ prueft der Leser nur in der FORM (die Liste des Vertrags): Ob es sie im
 * Spiel gibt, fragt erst die Naht (Registry) und klagt im Startlauf.
 */
final class Figurenliste {

    static final String PFAD = "figuren";
    static final String PFAD_KLANG = "ortsmenue.klang";

    /** Die Menues des Vertrags; {@code rennen-<strecke>} kommt dazu. */
    static final Set<String> MENUES = Set.of(
            "schmied-werkzeug",
            "schmied-waffen",
            "schmied-ruestung",
            "spenden",
            "gestuet",
            "jagd",
            "meisterbuch",
            "bankfach",
            "wappenrolle",
            "auftragsbrett",
            "rundgang",
            "werbung",
            "ratsherr",
            "haus",
            "vorrat",
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            "trauung",
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            "drachenflug",
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            "lockmittel",
            // BAHN-Q45: neue Eintraege direkt UEBER dieser Zeile
            "auktion",
            // BAHN-W45: neue Eintraege direkt UEBER dieser Zeile
            // [R50 F50] Orts-Menues fuer die Spiele: Lotterie und Angelwettbewerb.
            "lotterie",
            "wettbewerb",
            "keins");
    /**
     * Die Menues, die schon gebaut sind - die anderen sagen "kommt bald". Seit R0 [08.12.2026]
     * nur noch die ALTEN Orte: Ortsmenues meldet sie beim Bau in sein Register; jeder neue
     * Ort meldet sich dort selbst ({@code Ortsmenues.melde}) und steht NICHT hier.
     */
    static final Set<String> GEBAUT = Set.of("schmied-werkzeug", "schmied-waffen",
            "schmied-ruestung", "spenden", "jagd", "rundgang", "bankfach", "werbung",
            "meisterbuch");
    /** Die Vorsilbe der Rennleiter - je Strecke ein Menue [07.12.2026, O2]. */
    static final String RENNEN = "rennen-";
    static final String KEINS = "keins";
    static final String SCHMIED = "schmied-";

    static final Set<String> BERUFE = Set.of("toolsmith", "weaponsmith", "armorer", "cleric",
            "farmer", "librarian", "cartographer", "shepherd", "leatherworker", "butcher",
            "fisherman", "fletcher", "mason", "nitwit", "none");
    static final Set<String> TYPEN = Set.of("plains", "taiga", "snow", "desert", "jungle",
            "savanna", "swamp");
    /** Diese Vornamen tragen die Statuen - nie eine Figur. */
    static final Set<String> VERBOTENE_NAMEN = Set.of("friedrich", "wilhelm", "johann");

    private static final Pattern KENNUNG = Pattern.compile("[a-z0-9-]+");
    private static final Pattern KLANG = Pattern.compile("([a-z0-9_.-]+:)?[a-z0-9_./-]+");

    /** Eine Figur. {@code x/y/z} sind der Block; die Mitte setzt das Plugin. */
    record Figur(String id, String welt, int x, int y, int z, float blick, String beruf,
                 String typ, String name, String menue, List<String> plausch) {

        Figur {
            plausch = List.copyOf(plausch);
        }

        /** Die Gruppe eines Schmieds ({@code werkzeug}) - sonst {@code null}. */
        String schmiedgruppe() {
            return menue.startsWith(SCHMIED) ? menue.substring(SCHMIED.length()) : null;
        }
    }

    /** Was ein Rechtsklick auf die Figur tut. */
    enum Antwort {
        MENUE, PLAUSCH, BALD, NICHTS
    }

    /** Die Klaenge der Ortsmenues - Schluessel als Text ({@code ui.button.click}). */
    record Klaenge(String oeffnen, String blaettern, String bestaetigen, String absage,
                   String erfolg) {
        static Klaenge vorgabe() {
            return new Klaenge("block.note_block.hat", "ui.button.click",
                    "block.note_block.bell", "entity.villager.no", "block.anvil.use");
        }
    }

    record Ergebnis(List<Figur> figuren, Klaenge klaenge, List<String> klagen,
                    List<String> bericht) {
    }

    private Figurenliste() {
    }

    /** Was ein Klick auf diese Figur tut - die eine Entscheidung, ohne Server. */
    static Antwort antwort(Figur figur) {
        if (gebaut(figur.menue())) {
            return Antwort.MENUE;
        }
        if (!figur.plausch().isEmpty()) {
            return Antwort.PLAUSCH;
        }
        return KEINS.equals(figur.menue()) ? Antwort.NICHTS : Antwort.BALD;
    }

    /**
     * Dieselbe Entscheidung MIT dem Recht des Ortes [07.12.2026, O2, Gutachten O1]: Ein
     * Ortsmenue erbt das Recht des Ortes - wer {@code /schmied} nicht darf, dem oeffnet auch
     * die Figur nichts, genau wie die Theke. Die EINE Stelle fuer Klick und Seitenwechsel.
     */
    static Antwort antwort(Figur figur, Rechtefrage darf) {
        Antwort a = antwort(figur);
        String r = recht(figur.menue());
        if (a == Antwort.MENUE && (r == null || darf == null || !darf.hat(r))) {
            return Antwort.NICHTS;
        }
        return a;
    }

    /** Ob das Menue gebaut ist - die feste Liste und jeder Rennleiter. */
    static boolean gebaut(String menue) {
        return GEBAUT.contains(menue) || menue.startsWith(RENNEN);
    }

    /**
     * Das Recht eines Ortsmenues - das Recht des Befehls, den der Ort sonst bedient. Ein
     * gebautes Menue ohne Recht hier waere fuer jeden offen; OrtsmenueTest 12 haelt jedes.
     */
    static String recht(String menue) {
        if (menue.startsWith(SCHMIED)) {
            return SchmiedBefehle.RECHT;
        }
        if (menue.startsWith(RENNEN)) {
            return RennBefehle.RECHT;
        }
        return switch (menue) {
            case "spenden" -> SpendenBefehle.RECHT;
            case "jagd" -> JagdBefehle.RECHT;
            case "rundgang" -> RundgangBefehle.RECHT;
            case "bankfach" -> BankfachBefehle.RECHT;
            case "werbung" -> WerbungBefehle.RECHT;
            case "meisterbuch" -> BerufeBefehle.RECHT_STUFE;
            default -> null;
        };
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<Figur> figuren = new ArrayList<>();
        List<String> klagen = new ArrayList<>();
        Klaenge klaenge = klaenge(wurzel, klagen);
        ConfigurationSection abschnitt = wurzel == null ? null
                : wurzel.getConfigurationSection(PFAD);
        if (abschnitt != null) {
            for (String id : abschnitt.getKeys(false)) {
                ConfigurationSection f = abschnitt.getConfigurationSection(id);
                Figur figur = f == null ? null : lies(id, f, klagen);
                if (f == null) {
                    klagen.add(PFAD + "." + id + ": kein Abschnitt - Figur fehlt.");
                }
                if (figur != null) {
                    figuren.add(figur);
                }
            }
        }
        List<String> bericht = List.of("Figuren: " + figuren.size() + " gelesen, "
                + klagen.size() + " Klagen.");
        return new Ergebnis(List.copyOf(figuren), klaenge, List.copyOf(klagen), bericht);
    }

    private static Figur lies(String id, ConfigurationSection f, List<String> klagen) {
        String wo = PFAD + "." + id;
        if (!KENNUNG.matcher(id).matches()) {
            klagen.add(wo + ": Kennung nur aus a-z, 0-9 und Bindestrich - Figur fehlt.");
            return null;
        }
        String welt = f.getString("welt", "").trim();
        List<?> ort = f.getList("ort");
        if (welt.isEmpty() || ort == null || ort.size() != 4
                || !ort.stream().allMatch(w -> w instanceof Number)) {
            klagen.add(wo + ": welt und ort [x, y, z, blick] noetig - Figur fehlt.");
            return null;
        }
        String beruf = klein(f.getString("beruf", "none"));
        if (!BERUFE.contains(beruf)) {
            klagen.add(wo + ".beruf: " + beruf + " kennt der Vertrag nicht - none.");
            beruf = "none";
        }
        String typ = klein(f.getString("typ", "plains"));
        if (!TYPEN.contains(typ)) {
            klagen.add(wo + ".typ: " + typ + " kennt der Vertrag nicht - plains.");
            typ = "plains";
        }
        String name = f.getString("name", "").trim();
        if (name.isEmpty()) {
            klagen.add(wo + ".name fehlt - Figur fehlt.");
            return null;
        }
        for (String teil : name.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (VERBOTENE_NAMEN.contains(teil)) {
                klagen.add(wo + ".name: " + teil + " tragen die Statuen - Figur fehlt.");
                return null;
            }
        }
        String menue = klein(f.getString("menue", KEINS));
        if (!MENUES.contains(menue) && !menue.matches("rennen-[a-z0-9-]+")) {
            klagen.add(wo + ".menue: " + menue + " gibt es nicht - die Figur sagt"
                    + " \"kommt bald\".");
        }
        List<String> plausch = new ArrayList<>();
        for (String zeile : f.getString("plausch", "").split("\\|")) {
            if (!zeile.isBlank()) {
                plausch.add(zeile.trim());
            }
        }
        return new Figur(id, welt, ((Number) ort.get(0)).intValue(),
                ((Number) ort.get(1)).intValue(), ((Number) ort.get(2)).intValue(),
                ((Number) ort.get(3)).floatValue(), beruf, typ, name, menue, plausch);
    }

    private static Klaenge klaenge(ConfigurationSection wurzel, List<String> klagen) {
        Klaenge v = Klaenge.vorgabe();
        ConfigurationSection k = wurzel == null ? null
                : wurzel.getConfigurationSection(PFAD_KLANG);
        if (k == null) {
            return v;
        }
        return new Klaenge(klang(k, "oeffnen", v.oeffnen(), klagen),
                klang(k, "blaettern", v.blaettern(), klagen),
                klang(k, "bestaetigen", v.bestaetigen(), klagen),
                klang(k, "absage", v.absage(), klagen),
                klang(k, "erfolg", v.erfolg(), klagen));
    }

    private static String klang(ConfigurationSection k, String feld, String vorgabe,
                                List<String> klagen) {
        String wert = klein(k.getString(feld, vorgabe));
        if (wert.isEmpty()) {
            return "";
        }
        if (!KLANG.matcher(wert).matches()) {
            klagen.add(PFAD_KLANG + "." + feld + ": " + wert + " ist kein Klangschluessel - "
                    + vorgabe + ".");
            return vorgabe;
        }
        return wert;
    }

    private static String klein(String wert) {
        return wert == null ? "" : wert.trim().toLowerCase(Locale.ROOT);
    }
}
