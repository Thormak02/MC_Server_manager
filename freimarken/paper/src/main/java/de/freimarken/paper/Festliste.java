package de.freimarken.paper;

import de.freimarken.kern.Festwerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code stadtfest:} [09.12.2026, E17, J3] - das Stadtfest aus der Stadtkasse. Beim
 * Start und bei jedem Neuladen; ein falscher Wert klagt, und es gilt die Vorgabe. Die Preise
 * der Pakete haben den Sprungschluessel {@code stadtfest-<paket>}. Ein Paket ohne Vorgabe
 * mit falschem Preis faellt weg - nie gratis. Ein Mindestvorlauf ueber dem Vorlauf laesst das
 * Paket wegfallen [E23] - es waere nie buchbar.
 */
final class Festliste {

    static final String PFAD = "stadtfest";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_ABSTAND = PFAD + ".abstand-minuten";
    static final String PFAD_ERSTATTUNG = PFAD + ".absage-erstattung-prozent";
    static final String PFAD_ABSAGE_BIS = PFAD + ".absage-bis-minuten";
    static final String PFAD_PAKETE = PFAD + ".pakete";
    /** [E18, Pruefer 17] Hoechstens so viele Stunden voraus; 0 = keine Grenze. */
    static final String PFAD_VORLAUF = PFAD + ".vorlauf-stunden";
    /** [E25, Pruefer 23] Je Stadt hoechstens eine Fest-Ansage in so vielen Stunden. */
    static final String PFAD_ANSAGE_ABSTAND = PFAD + ".ansage-abstand-stunden";
    /** [E32] So oft holt der Takt eine Ansage nach, deren Senden warf; 0 = kein Deckel. */
    static final String PFAD_NACHHOL_VERSUCHE = PFAD + ".nachhol-versuche";
    /**
     * [Abschluss 34] Ob der Stadtbesitzer einen Hinweis bekommt, wenn die Drossel die Erinnerung
     * an sein Fest anhielt (sofort oder beim naechsten Beitritt, je Fest einmal).
     */
    static final String PFAD_BESITZER_HINWEIS = PFAD + ".besitzer-hinweis";
    /** Der hoechste Deckel der Nachholversuche (bei 5 s Takt eine Stunde). */
    static final int HOECHSTE_NACHHOLVERSUCHE = 720;
    /** [E27] Die Beginn-Knoepfe im Stadtmenue, in Stunden ab jetzt (0 = sofort). */
    static final String PFAD_BEGINN = PFAD + ".beginn-stunden";
    /** [E23] Je Paket: so viele Stunden muss der Beginn mindestens voraus liegen. */
    static final String BLATT_MINDEST = "mindest-vorlauf-stunden";
    /** [E25] Je Paket: so viele Stunden vor Beginn hoeren alle eine Erinnerung; 0 = keine. */
    static final String BLATT_ERINNERUNG = "erinnerung-stunden";
    /** [E28] Der Name unter {@code wirtschaft.sprung-bestaetigt} fuer den Preis eines Pakets. */
    static final String SPRUNG = "stadtfest-";

    /** Der hoechste Vorlauf in Stunden (eine Woche). */
    static final int HOECHSTER_VORLAUF = 168;

    /** Der hoechste Preis eines Pakets in Mark. */
    static final long HOECHSTER_PREIS = 100_000_000L;

    /** So lang darf ein Fest hoechstens dauern, in Minuten. */
    static final int HOECHSTE_DAUER = 240;

    /** Die Form eines Paketnamens (Spalte paket VARCHAR 16). */
    static final String PAKETWORT = "[a-z0-9_-]{1,16}";

    record Ergebnis(Festwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Festliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Festwerte v = Festwerte.VORGABE;
        Festwerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int abstand = Jagdliste.ganz(wurzel, PFAD_ABSTAND, v.abstandMinuten(), 0, 1440,
                    klagen, bericht);
            int erstattung = Jagdliste.ganz(wurzel, PFAD_ERSTATTUNG, v.erstattungProzent(), 0,
                    100, klagen, bericht);
            int absageBis = Jagdliste.ganz(wurzel, PFAD_ABSAGE_BIS, v.absageBisMinuten(), 0,
                    10_080, klagen, bericht);
            int vorlauf = Jagdliste.ganz(wurzel, PFAD_VORLAUF, v.vorlaufStunden(), 0,
                    HOECHSTER_VORLAUF, klagen, bericht);
            int ansageAbstand = Jagdliste.ganz(wurzel, PFAD_ANSAGE_ABSTAND,
                    v.ansageAbstandStunden(), 0, HOECHSTER_VORLAUF, klagen, bericht);
            int nachholVersuche = Jagdliste.ganz(wurzel, PFAD_NACHHOL_VERSUCHE,
                    v.nachholVersuche(), 0, HOECHSTE_NACHHOLVERSUCHE, klagen, bericht);
            boolean besitzerHinweis = Jagdliste.janein(wurzel, PFAD_BESITZER_HINWEIS,
                    v.besitzerHinweis(), klagen, bericht);
            Map<String, Festwerte.Paket> pakete = pakete(wurzel, v, vorlauf, klagen, bericht);
            werte = new Festwerte(an, abstand, erstattung, absageBis, pakete, vorlauf,
                    ansageAbstand, beginnStunden(wurzel, v.beginnStunden(), vorlauf, pakete,
                            klagen, bericht), nachholVersuche, besitzerHinweis);
        }
        StringBuilder pakete = new StringBuilder();
        for (Map.Entry<String, Festwerte.Paket> p : werte.pakete().entrySet()) {
            pakete.append(pakete.length() == 0 ? "" : ", ").append(p.getKey()).append(' ')
                    .append(p.getValue().preis()).append(" Mark/")
                    .append(p.getValue().minuten()).append(" Min");
            if (p.getValue().mindestVorlaufStunden() > 0) {
                pakete.append(" (ab ").append(p.getValue().mindestVorlaufStunden())
                        .append(" Std. voraus, Ansage an alle)");
            }
            if (p.getValue().erinnerungStunden() > 0) {
                pakete.append(" (Erinnerung ").append(p.getValue().erinnerungStunden())
                        .append(" Std. vorher)");
            }
        }
        bericht.add("Stadtfest: " + (werte.an() ? "an" : "AUS (" + PFAD_AN + ")")
                + ", Abstand " + werte.abstandMinuten() + " Min, Absage bis "
                + werte.absageBisMinuten() + " Min vorher mit " + werte.erstattungProzent()
                + " %, Vorlauf " + (werte.vorlaufStunden() == 0 ? "ohne Grenze"
                : "bis " + werte.vorlaufStunden() + " Std.") + ", Ansagen je Stadt "
                + (werte.ansageAbstandStunden() == 0 ? "ohne Drossel"
                : "hoechstens alle " + werte.ansageAbstandStunden() + " Std.")
                + ", Nachholen " + (werte.nachholVersuche() == 0 ? "ohne Deckel"
                : "hoechstens " + werte.nachholVersuche() + " Versuche")
                + ", Hinweis an den Besitzer " + (werte.besitzerHinweis() ? "an" : "aus")
                + ", Pakete: "
                + (pakete.length() == 0 ? "keine" : pakete) + ", Beginn-Knoepfe "
                + beginnText(werte.beginnStunden()) + " Std.");
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** Die Beginn-Knoepfe als Text: "0, 1, 2" [E27]. */
    private static String beginnText(List<Integer> stunden) {
        return String.join(", ", stunden.stream().map(String::valueOf).toList());
    }

    /**
     * {@code beginn-stunden} [E27]: ganze Zahlen 0 bis {@link #HOECHSTER_VORLAUF}, ohne
     * doppelte, hoechstens {@link Stadtmenue#BEGINN_HOECHSTENS}; aufsteigend geordnet. Ein
     * falscher Eintrag, eine leere oder zu lange Liste klagt - dann gilt die ganze Vorgabe.
     * [E28] Ebenso eine Liste ohne Eintrag bis zum Vorlauf: ein Paket ohne Mindestvorlauf
     * haette sonst keinen Knopf (wie der Mindestvorlauf ueber dem Vorlauf [E23]).
     */
    private static List<Integer> beginnStunden(ConfigurationSection wurzel,
                                               List<Integer> vorgabe, int vorlauf,
                                               Map<String, Festwerte.Paket> pakete,
                                               List<String> klagen, List<String> bericht) {
        String es = " - es gilt " + beginnText(vorgabe) + ".";
        if (!wurzel.contains(PFAD_BEGINN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_BEGINN, beginnText(vorgabe)));
            return vorgabe;
        }
        List<?> roh = wurzel.getList(PFAD_BEGINN);
        if (roh == null) {
            klagen.add(PFAD_BEGINN + " ist " + Wirtschaftsliste.wieGetippt(
                    wurzel.get(PFAD_BEGINN)) + ", keine Liste" + es);
            return vorgabe;
        }
        if (roh.isEmpty()) {
            klagen.add(PFAD_BEGINN + " ist leer - ohne Knopf liesse sich kein Fest buchen" + es);
            return vorgabe;
        }
        if (roh.size() > Stadtmenue.BEGINN_HOECHSTENS) {
            klagen.add(PFAD_BEGINN + " hat " + roh.size() + " Eintraege - das Stadtmenue zeigt"
                    + " hoechstens " + Stadtmenue.BEGINN_HOECHSTENS + " Knoepfe" + es);
            return vorgabe;
        }
        java.util.TreeSet<Integer> gelesen = new java.util.TreeSet<>();
        for (Object eintrag : roh) {
            if (!(eintrag instanceof Integer h) || h < 0 || h > HOECHSTER_VORLAUF) {
                klagen.add(PFAD_BEGINN + " enthaelt " + Wirtschaftsliste.wieGetippt(eintrag)
                        + " - erlaubt sind ganze Stunden von 0 bis " + HOECHSTER_VORLAUF + es);
                return vorgabe;
            }
            if (!gelesen.add(h)) {
                klagen.add(PFAD_BEGINN + " enthaelt " + h + " doppelt" + es);
                return vorgabe;
            }
        }
        if (vorlauf > 0 && gelesen.first() > vorlauf) {
            // [E28] Die Knoepfe ueber dem Vorlauf fallen im Stadtmenue weg; ohne Mindestvorlauf
            // gibt es auch keinen Einschub - lieber hier klagen als ein Paket ohne Knopf.
            String ohne = String.join(", ", pakete.entrySet().stream()
                    .filter(p -> p.getValue().mindestVorlaufStunden() == 0)
                    .map(Map.Entry::getKey).toList());
            klagen.add(PFAD_BEGINN + ": kein Eintrag bis " + PFAD_VORLAUF + " (" + vorlauf
                    + ") - " + (ohne.isEmpty() ? "es bliebe nur der Mindestvorlauf als Knopf"
                    : "ohne Knopf liesse sich " + ohne + " nicht buchen") + es);
            return vorgabe;
        }
        return List.copyOf(gelesen);
    }

    /** [E31] Der Text, wenn kein Paket gilt - hinter "es gilt". */
    static final String KEIN_PAKET = "kein Paket - so ist kein Stadtfest buchbar";

    private static Map<String, Festwerte.Paket> pakete(ConfigurationSection wurzel,
                                                       Festwerte v, int vorlauf,
                                                       List<String> klagen,
                                                       List<String> bericht) {
        if (!wurzel.contains(PFAD_PAKETE, true)) {
            // [E29] Auch die Vorgabe geht durch die Vorlauf-Pruefung; der Text nennt, was gilt.
            Map<String, Festwerte.Paket> vorgabe = vorgabePakete(v, vorlauf, klagen);
            bericht.add(Wirtschaftsliste.fehltText(PFAD_PAKETE, namen(vorgabe)));
            return vorgabe;
        }
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(PFAD_PAKETE);
        if (abschnitt == null) {
            List<String> weg = new ArrayList<>();
            Map<String, Festwerte.Paket> vorgabe = vorgabePakete(v, vorlauf, weg);
            klagen.add(PFAD_PAKETE + " ist " + Wirtschaftsliste.wieGetippt(
                    wurzel.get(PFAD_PAKETE)) + " - erwartet werden Pakete (name: {preis,"
                    + " minuten}). Es " + (vorgabe.size() > 1 ? "gelten " : "gilt ")
                    + namen(vorgabe) + ".");
            klagen.addAll(weg);
            return vorgabe;
        }
        Map<String, Festwerte.Paket> pakete = new LinkedHashMap<>();
        for (String name : abschnitt.getKeys(false)) {
            String pfad = PFAD_PAKETE + "." + name;
            if (!name.toLowerCase(Locale.ROOT).equals(name) || !name.matches(PAKETWORT)) {
                klagen.add(pfad + ": kein Paketname (a-z, 0-9, _ und -, hoechstens 16"
                        + " Zeichen) - das Paket faellt weg.");
                continue;
            }
            Festwerte.Paket vorgabe = v.pakete().get(name);
            Festwerte.Paket grund = vorgabe != null ? vorgabe
                    : v.pakete().values().iterator().next();
            int vorher = klagen.size();
            long preis = Wirtschaftsliste.betrag(wurzel, pfad + ".preis", SPRUNG + name,
                    grund.preis(), HOECHSTER_PREIS, "Mark", klagen, bericht);
            int minuten = Jagdliste.ganz(wurzel, pfad + ".minuten", grund.minuten(), 1,
                    HOECHSTE_DAUER, klagen, bericht);
            // [E23] Ein neues Paket ohne Vorgabe erbt den Mindestvorlauf des ersten Pakets.
            int mindest = Jagdliste.ganz(wurzel, pfad + "." + BLATT_MINDEST,
                    grund.mindestVorlaufStunden(), 0, HOECHSTER_VORLAUF, klagen, bericht);
            // [E25] Ein neues Paket ohne Vorgabe erbt auch die Erinnerung des ersten Pakets.
            int erinnerung = Jagdliste.ganz(wurzel, pfad + "." + BLATT_ERINNERUNG,
                    grund.erinnerungStunden(), 0, HOECHSTER_VORLAUF, klagen, bericht);
            if (vorgabe == null && klagen.size() > vorher) {
                klagen.add(pfad + ": ohne Vorgabe und mit falschem Wert - das Paket faellt"
                        + " weg (nie gratis).");
                continue;
            }
            if (pakete.size() >= Stadtmenue.PAKETE_HOECHSTENS) {
                // [E19, Pruefer 18] Mehr Knoepfe hat die Seite nicht - lieber hier klagen als
                // ein Paket, das niemand waehlen kann.
                klagen.add(pfad + ": das Stadtmenue zeigt hoechstens "
                        + Stadtmenue.PAKETE_HOECHSTENS + " Pakete - das Paket faellt weg.");
                continue;
            }
            if (nieBuchbar(pfad, "", mindest, vorlauf, klagen)) {
                continue;
            }
            pakete.put(name, new Festwerte.Paket(preis, minuten, mindest, erinnerung));
        }
        return pakete;
    }

    /**
     * Die Vorgabe-Pakete, durch DIESELBE Vorlauf-Pruefung wie die eingetragenen [E29] - fehlt
     * {@code stadtfest.pakete} oder ist es kein Abschnitt, haette ein Vorgabe-Paket mit einem
     * Mindestvorlauf ueber dem Vorlauf sonst weder Knopf noch Klage.
     */
    private static Map<String, Festwerte.Paket> vorgabePakete(Festwerte v, int vorlauf,
                                                              List<String> klagen) {
        Map<String, Festwerte.Paket> pakete = new LinkedHashMap<>();
        for (Map.Entry<String, Festwerte.Paket> p : v.pakete().entrySet()) {
            if (!nieBuchbar(PFAD_PAKETE + "." + p.getKey(), " (Vorgabe)",
                    p.getValue().mindestVorlaufStunden(), vorlauf, klagen)) {
                pakete.put(p.getKey(), p.getValue());
            }
        }
        return pakete;
    }

    /**
     * DIE EINE Vorlauf-Pruefung je Paket [E23; E29 fuer alle drei Wege]: ein Mindestvorlauf
     * ueber dem Vorlauf waere nie buchbar - wie ein falscher Preis lieber hier klagen als ein
     * Paket ohne Knopf. {@code true}: das Paket faellt weg, die Klage steht in {@code klagen}.
     *
     * @param herkunft leer fuer ein eingetragenes Paket, sonst der Zusatz der Vorgabe
     */
    private static boolean nieBuchbar(String pfad, String herkunft, int mindest, int vorlauf,
                                      List<String> klagen) {
        if (vorlauf > 0 && mindest > vorlauf) {
            klagen.add(pfad + "." + BLATT_MINDEST + herkunft + " ist " + mindest
                    + " - mehr als " + PFAD_VORLAUF + " (" + vorlauf + "), so waere es nie"
                    + " buchbar. Das Paket faellt weg.");
            return true;
        }
        return false;
    }

    /**
     * Die Namen der geltenden Pakete fuer einen Text, gerechnet [E29]: "a", "a und b"; [E31]
     * ohne Paket ein Satzrest, der nach "es gilt" passt und die Folge nennt.
     */
    static String namen(Map<String, Festwerte.Paket> pakete) {
        List<String> n = new ArrayList<>(pakete.keySet());
        if (n.isEmpty()) {
            return KEIN_PAKET;
        }
        return n.size() == 1 ? n.get(0) : String.join(", ", n.subList(0, n.size() - 1))
                + " und " + n.get(n.size() - 1);
    }

    /** Je geaendertem Wert eine Zeile fuer die Neulade-Antwort. */
    static List<String> neuladezeilen(Festwerte alt, Festwerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_ABSTAND, alt.abstandMinuten(), neu.abstandMinuten());
        nenne(zeilen, PFAD_ERSTATTUNG, alt.erstattungProzent(), neu.erstattungProzent());
        nenne(zeilen, PFAD_ABSAGE_BIS, alt.absageBisMinuten(), neu.absageBisMinuten());
        nenne(zeilen, PFAD_VORLAUF, alt.vorlaufStunden(), neu.vorlaufStunden());
        nenne(zeilen, PFAD_ANSAGE_ABSTAND, alt.ansageAbstandStunden(),
                neu.ansageAbstandStunden());
        nenne(zeilen, PFAD_NACHHOL_VERSUCHE, alt.nachholVersuche(), neu.nachholVersuche());
        nenne(zeilen, PFAD_BESITZER_HINWEIS, alt.besitzerHinweis(), neu.besitzerHinweis());
        nenne(zeilen, PFAD_BEGINN, beginnText(alt.beginnStunden()),
                beginnText(neu.beginnStunden()));
        if (!alt.pakete().equals(neu.pakete())) {
            zeilen.add(PFAD_PAKETE + ": " + alt.pakete().size() + " -> "
                    + neu.pakete().size() + " Pakete (geaendert)");
        }
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }
}
