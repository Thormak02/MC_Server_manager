package de.freimarken.paper;

import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Vorratsart;
import de.freimarken.kern.Vorratswerte;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Leser des Abschnitts {@code vorrat:} [10.12.2026, A31, A7 Stufe 2] - beim Start
 * (richteVorratEin) und bei jedem Neuladen (uebernimmBahnA). Je {@link Vorratsart} ein
 * Unterabschnitt mit {@code an}, {@code preis} (Goldmark je Packung), {@code ladungen} (je
 * Packung) und {@code hoechstvorrat} (0 = kein Deckel); die Liste der Arten kommt aus dem
 * Programm, nicht aus einem switch. Dazu Form und Farben der Feuerwerkskiste.
 *
 * <p>Ein Wert ausserhalb seines Bereichs ergibt eine Klage, und es gilt die Vorgabe. Eine
 * Art, deren Wirkung noch nicht gebaut ist ({@link #GEBAUT}), bleibt AUS, auch wenn die
 * Datei sie anschaltet - sonst kaufte ein Spieler Ladungen ohne Wirkung. Die Datei sagt
 * es, der Leser klagt.
 */
final class Vorratsliste {

    static final String PFAD = "vorrat";
    static final String SCHLUESSEL_AN = "an";
    static final String SCHLUESSEL_PREIS = "preis";
    static final String SCHLUESSEL_LADUNGEN = "ladungen";
    static final String SCHLUESSEL_HOECHSTVORRAT = "hoechstvorrat";
    static final String PFAD_FORM = PFAD + ".feuerwerkskiste.form";
    static final String PFAD_FARBEN = PFAD + ".feuerwerkskiste.farben";
    /** Zeichen hoechstens je Ausruf [A32]. */
    static final String PFAD_AUSRUF_LAENGE = PFAD + ".ausruf.laenge";
    /** Sekunden serverweit zwischen zwei Ausrufen [A32]; 0 = kein Abstand. */
    static final String PFAD_AUSRUF_ABSTAND = PFAD + ".ausruf.abstand";

    /**
     * Die Arten, deren Wirkung gebaut ist - nur sie lassen sich anschalten. Der Ausruf seit
     * A32, Konfetti seit A33 (Schalter je Spieler, Wirkung im Rennziel und am Ende der
     * Schnitzeljagd). Damit sind alle Arten gebaut; der Riegel bleibt fuer die naechste Art.
     */
    static final Set<Vorratsart> GEBAUT = EnumSet.of(Vorratsart.FEUERWERKSKISTE,
            Vorratsart.AUSRUF, Vorratsart.KONFETTI);

    record Ergebnis(Vorratswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Vorratsliste() {
    }

    /** Der Pfad eines Schluessels unter einer Art, etwa {@code vorrat.ausruf.preis}. */
    static String pfad(Vorratsart art, String schluessel) {
        return PFAD + "." + art.posten() + "." + schluessel;
    }

    /** Liest {@code vorrat:}; ein fehlender Abschnitt ergibt die Vorgabe und eine Zeile. */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Vorratswerte v = Vorratswerte.VORGABE;
        Vorratswerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            Map<Vorratsart, Vorratswerte.Ware> waren = new EnumMap<>(Vorratsart.class);
            for (Vorratsart art : Vorratsart.values()) {
                Vorratswerte.Ware alt = v.ware(art);
                boolean an = Jagdliste.janein(wurzel, pfad(art, SCHLUESSEL_AN), alt.an(),
                        klagen, bericht);
                int preis = Jagdliste.ganz(wurzel, pfad(art, SCHLUESSEL_PREIS),
                        (int) alt.preis(), 0, (int) Vorratswerte.HOECHSTER_PREIS, klagen,
                        bericht);
                int ladungen = Jagdliste.ganz(wurzel, pfad(art, SCHLUESSEL_LADUNGEN),
                        alt.ladungen(), 1, Vorratswerte.HOECHSTE_LADUNGEN, klagen, bericht);
                int hoechst = Jagdliste.ganz(wurzel, pfad(art, SCHLUESSEL_HOECHSTVORRAT),
                        alt.hoechstvorrat(), 0, Vorratswerte.HOECHSTE_LADUNGEN, klagen,
                        bericht);
                if (an && !GEBAUT.contains(art)) {
                    klagen.add(pfad(art, SCHLUESSEL_AN) + " ist true, aber " + art.posten()
                            + " hat noch keine Wirkung - verkauft wuerden Ladungen, die nichts"
                            + " tun. Es gilt false.");
                    an = false;
                }
                if (hoechst > 0 && ladungen > hoechst) {
                    klagen.add(pfad(art, SCHLUESSEL_HOECHSTVORRAT) + " ist " + hoechst
                            + " und kleiner als eine Packung (" + ladungen + ") - so liesse"
                            + " sich nie etwas kaufen. Es gilt " + ladungen + ".");
                    hoechst = ladungen;
                }
                waren.put(art, new Vorratswerte.Ware(an, preis, ladungen, hoechst));
            }
            werte = new Vorratswerte(waren, kiste(wurzel, v.kiste(), klagen),
                    ausruf(wurzel, v.ausruf(), klagen, bericht));
        }
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** Laenge und Abstand des Ausrufs; ein Wert ausserhalb des Bereichs klagt [A32]. */
    private static Vorratswerte.Ausruf ausruf(ConfigurationSection wurzel,
                                             Vorratswerte.Ausruf vorgabe, List<String> klagen,
                                             List<String> bericht) {
        int laenge = Jagdliste.ganz(wurzel, PFAD_AUSRUF_LAENGE, vorgabe.laenge(), 1,
                Vorratswerte.Ausruf.HOECHSTE_LAENGE, klagen, bericht);
        int abstand = Jagdliste.ganz(wurzel, PFAD_AUSRUF_ABSTAND,
                (int) vorgabe.abstand().toSeconds(), 0,
                (int) Vorratswerte.Ausruf.HOECHSTER_ABSTAND.toSeconds(), klagen, bericht);
        return new Vorratswerte.Ausruf(laenge, Duration.ofSeconds(abstand));
    }

    /** Form und Farben der Kiste; eine falsche Form oder Farbe klagt, es gilt die Vorgabe. */
    private static Kosmetikposten.Feuerwerk kiste(ConfigurationSection wurzel,
                                                  Kosmetikposten.Feuerwerk vorgabe,
                                                  List<String> klagen) {
        String form = vorgabe.form();
        if (wurzel.contains(PFAD_FORM, true)) {
            Object roh = wurzel.get(PFAD_FORM);
            if (roh instanceof String s && Kosmetikliste.FEUERWERKSFORMEN.containsKey(s)) {
                form = s;
            } else {
                klagen.add(PFAD_FORM + " ist " + Wirtschaftsliste.wieGetippt(roh)
                        + " - erlaubt ist " + Kosmetikliste.FEUERWERKSFORMEN.keySet()
                        + ". Es gilt " + form + ".");
            }
        }
        List<String> farben = vorgabe.farben();
        if (wurzel.contains(PFAD_FARBEN, true)) {
            List<String> gelesen = new ArrayList<>();
            List<?> roh = wurzel.getList(PFAD_FARBEN);
            if (roh != null) {
                for (Object f : roh) {
                    if (f instanceof String s) {
                        gelesen.add(s);
                    }
                }
            }
            try {
                return new Kosmetikposten.Feuerwerk(form, gelesen, List.of(), false, false);
            } catch (IllegalArgumentException falsch) {
                klagen.add(PFAD_FARBEN + " ist " + Wirtschaftsliste.wieGetippt(
                        wurzel.get(PFAD_FARBEN)) + " - " + falsch.getMessage() + " Es gelten "
                        + farben + ".");
            }
        }
        return new Kosmetikposten.Feuerwerk(form, farben, List.of(), false, false);
    }

    /**
     * Die Zeilen fuer die Antwort des Neuladens [Lehre pfad-braucht-neuladezeile]: je
     * geaendertem Wert genau eine Zeile "vorrat.art.schluessel: alt -> neu"; leer, wenn
     * alles gleich ist oder {@code alt == null}.
     */
    static List<String> neuladezeilen(Vorratswerte alt, Vorratswerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        for (Vorratsart art : Vorratsart.values()) {
            Vorratswerte.Ware a = alt.ware(art);
            Vorratswerte.Ware n = neu.ware(art);
            nenne(zeilen, pfad(art, SCHLUESSEL_AN), a.an(), n.an());
            nenne(zeilen, pfad(art, SCHLUESSEL_PREIS), a.preis(), n.preis());
            nenne(zeilen, pfad(art, SCHLUESSEL_LADUNGEN), a.ladungen(), n.ladungen());
            nenne(zeilen, pfad(art, SCHLUESSEL_HOECHSTVORRAT), a.hoechstvorrat(),
                    n.hoechstvorrat());
        }
        nenne(zeilen, PFAD_FORM, alt.kiste().form(), neu.kiste().form());
        nenne(zeilen, PFAD_FARBEN, alt.kiste().farben(), neu.kiste().farben());
        nenne(zeilen, PFAD_AUSRUF_LAENGE, alt.ausruf().laenge(), neu.ausruf().laenge());
        nenne(zeilen, PFAD_AUSRUF_ABSTAND, alt.ausruf().abstand().toSeconds(),
                neu.ausruf().abstand().toSeconds());
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }

    /** Die Zeile im Zusammenhang - je Art an/aus, Preis und Deckel. */
    static String rechenprobe(Vorratswerte w) {
        StringBuilder s = new StringBuilder("Vorrat:");
        for (Vorratsart art : Vorratsart.values()) {
            Vorratswerte.Ware ware = w.ware(art);
            s.append(' ').append(art.posten()).append(ware.an() ? " an, " : " AUS, ")
                    .append(ware.ladungen()).append(" Ladungen fuer ").append(ware.preis())
                    .append(" Goldm., ").append(ware.hoechstvorrat() == 0 ? "kein Deckel"
                            : "hoechstens " + ware.hoechstvorrat()).append(';');
        }
        return s.append(" Kiste ").append(w.kiste().form()).append("; Ausruf hoechstens ")
                .append(w.ausruf().laenge()).append(" Zeichen, Abstand ")
                .append(w.ausruf().abstand().toSeconds()).append(" s.").toString();
    }
}
