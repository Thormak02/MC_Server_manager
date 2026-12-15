package de.freimarken.kern;

import de.freimarken.kern.Gegnerwerte.Art;
import de.freimarken.kern.Gegnerwerte.Auftritt;
import de.freimarken.kern.Gegnerwerte.Beutetabelle;
import de.freimarken.kern.Gegnerwerte.Beutezeile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * BEUTE IM BUNDESMARKT-ANKAUF [Y47, Entwurf Minibosse 3 "Verstecktes Geld"]: Steht ein
 * Gegenstand aus einer Beutetabelle der gegner.yml auf einem Ankaufschild des Bundes, wird
 * Bossbeute zu neuem Geld. Nur Warnung und Bericht - keine Sperre.
 *
 * <p>Verglichen wird nach MATERIAL, auch bei Beute mit Namen oder Verzauberung: Den Namen
 * nimmt der Amboss, die Verzauberung der Schleifstein wieder ab.
 *
 * <p>Die hoechstmoegliche Tagesbeute gilt nur fuer wilde Bosse und Truhenwachen (Abklingzeit
 * je Art und Welt) und [R49 A] fuer Vanilla-Bosse (Toepfe je Tag nach ihrem Takt, wie die
 * Obergrenze): je Runde hoechstens {@code 100 / anteil.mindest-prozent} Empfaenger (beim
 * eigenen Mindestanteil der Art dieser), je Empfaenger {@code wuerfe} Wuerfe, je Wurf die
 * teuerste Zeile mit ihrer Hoechstmenge. Persoenliche Beute gibt es nur mit Platz.
 * Lockmittel-Kaempfe, besondere Mobs und Glueckstiere haben KEINE Tagesgrenze.
 */
public final class Gegnerankauf {

    private Gegnerankauf() {
    }

    /** Ein Ankaufschild des Bundes: {@code mark} je {@code menge} Stueck. */
    public record Preis(long mark, int menge) {
        public Preis {
            if (mark < 0L || menge < 1) {
                throw new IllegalArgumentException("Ein Ankauf braucht Mark >= 0 und Menge >= 1");
            }
        }

        /** Der hoehere Preis je Stueck von beiden (Bruch ohne Rundung verglichen). */
        public static Preis hoeher(Preis a, Preis b) {
            return Math.multiplyExact(a.mark, (long) b.menge)
                    >= Math.multiplyExact(b.mark, (long) a.menge) ? a : b;
        }

        /** Was der Bund fuer so viele Stueck hoechstens zahlt - aufgerundet. */
        long fuer(long stueck) {
            long zaehler = Math.multiplyExact(stueck, mark);
            return (zaehler + menge - 1L) / menge;
        }
    }

    /** Das Ergebnis: Tagesbeute in Mark (wild und Truhenwache) und die Berichtzeilen. */
    public record Pruefung(long tagesbeuteMark, List<String> zeilen) {
        public Pruefung {
            zeilen = List.copyOf(zeilen);
        }
    }

    /**
     * Prueft die Beute gegen den Ankauf des Bundes.
     *
     * @param ankauf Material (klein, ohne Namensraum) -> bester Preis eines stehenden
     *               Ankaufschildes des Bundes
     */
    public static Pruefung pruefe(Gegnerwerte w, Map<String, Preis> ankauf) {
        if (ankauf.isEmpty()) {
            return new Pruefung(0L, List.of());
        }
        // Material -> Tabellen, in denen es steht.
        Map<String, Set<String>> treffer = new TreeMap<>();
        for (Beutetabelle t : w.beute().values()) {
            for (Beutezeile z : t.zeilen()) {
                String m = material(z.gegenstand());
                if (m != null && ankauf.containsKey(m)) {
                    treffer.computeIfAbsent(m, k -> new TreeSet<>()).add(t.name());
                }
            }
        }
        if (treffer.isEmpty()) {
            return new Pruefung(0L, List.of());
        }
        int mindest = w.anteil().mindestProzent();
        long empfaenger = mindest > 0 ? 100L / mindest : 1L;
        List<String> zeilen = new ArrayList<>();
        treffer.forEach((m, tabellen) -> {
            Preis p = ankauf.get(m);
            zeilen.add("Gegner: WARNUNG - der Bundesmarkt kauft " + m + " an (" + p.mark()
                    + " Mark je " + p.menge() + " Stueck), und es ist Beute (Tabellen: "
                    + String.join(", ", tabellen) + ").");
        });
        long tagesbeute = 0L;
        Set<String> ohneGrenze = new TreeSet<>();
        long jeLockmittel = 0L;
        for (Art art : w.arten().values()) {
            long jeEmpfaenger = jeEmpfaenger(w.beute().get(art.beute()), ankauf);
            if (jeEmpfaenger <= 0L) {
                continue;
            }
            if (!art.stufe().hatKampf()) {
                ohneGrenze.add(art.name());
                continue;
            }
            int artMindest = art.mindestProzent(mindest);
            long artEmpfaenger = artMindest > 0 ? 100L / artMindest : 1L;
            long jeSieg = Math.multiplyExact(jeEmpfaenger, artEmpfaenger);
            for (Map<String, Auftritt> liste : w.welten().values()) {
                Auftritt a = liste.get(art.name());
                if (a == null) {
                    continue;
                }
                long runden = Gegnerleser.toepfeJeTag(art, a);
                if (runden > 0L) {
                    tagesbeute = Math.addExact(tagesbeute, Math.multiplyExact(jeSieg, runden));
                }
                if (a.lockmittel() && art.hatLockmittel()) {
                    jeLockmittel = Math.max(jeLockmittel, jeSieg);
                }
            }
        }
        long topf = Gegnerleser.obergrenzeJeTag(w);
        StringBuilder satz = new StringBuilder("Gegner: mit Beute im Bundesmarkt-Ankauf"
                + " hoechstens " + Math.addExact(topf, tagesbeute) + " Mark neues Geld je Tag"
                + " (Topf " + topf + ", Beute " + tagesbeute + "; wild, Truhenwache und"
                + " Vanilla-Bosse, bis "
                + empfaenger + " Empfaenger je Sieg");
        if (mindest <= 0) {
            satz.append(" - anteil.mindest-prozent 0: Empfaenger UNBEGRENZT, gerechnet mit 1");
        }
        satz.append("). OHNE Tagesgrenze dazu:");
        if (jeLockmittel > 0L) {
            satz.append(" jeder Lockmittel-Kampf bis ").append(jeLockmittel).append(" Mark;");
        }
        if (!ohneGrenze.isEmpty()) {
            satz.append(" besondere Mobs und Glueckstiere (").append(String.join(", ",
                    ohneGrenze)).append(");");
        }
        if (jeLockmittel <= 0L && ohneGrenze.isEmpty()) {
            satz.append(" nichts;");
        }
        satz.setLength(satz.length() - 1);
        satz.append('.');
        zeilen.add(satz.toString());
        zeilen.add("Gegner: Empfehlung - das Ankaufschild des Bundes fuer "
                + String.join(", ", treffer.keySet()) + " abbauen oder diese Beute in"
                + " gegner.yml ersetzen: Bossbeute soll beim Bund nicht zu Geld werden.");
        return new Pruefung(tagesbeute, zeilen);
    }

    /** Je Empfaenger hoechstens: Wuerfe mal die teuerste Zeile (Hoechstmenge). */
    static long jeEmpfaenger(Beutetabelle t, Map<String, Preis> ankauf) {
        if (t == null) {
            return 0L;
        }
        long teuerste = 0L;
        for (Beutezeile z : t.zeilen()) {
            String m = material(z.gegenstand());
            Preis p = m == null ? null : ankauf.get(m);
            if (p != null) {
                teuerste = Math.max(teuerste, p.fuer(Math.max(0, z.bis())));
            }
        }
        return Math.multiplyExact(teuerste, (long) Math.max(0, t.wuerfe()));
    }

    /** Klein und ohne Namensraum: {@code minecraft:Iron_Ingot} wird {@code iron_ingot}. */
    public static String material(String gegenstand) {
        if (gegenstand == null || gegenstand.isBlank()) {
            return null;
        }
        String s = gegenstand.trim().toLowerCase(Locale.ROOT);
        int i = s.indexOf(':');
        return i < 0 ? s : s.substring(i + 1);
    }
}
