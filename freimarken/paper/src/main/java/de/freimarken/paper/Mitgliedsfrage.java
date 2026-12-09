package de.freimarken.paper;

import java.util.Optional;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

/**
 * Ist dieser Spieler Mitglied, und welche Stufe hat er [07.12.2026, Vertrag aus Teil 7/8]?
 *
 * <p><b>Gefragt wird NIE ueber {@code hasPermission}</b> und nie ueber das Befehlsrecht von
 * {@code /mitglied}: Ein nicht angemeldetes Recht gilt fuer jeden Operator als gesetzt, und
 * ein Spieltest mit Operatorrechten saehe jeden Riegel offen. Gelesen werden die WIRKSAMEN
 * Rechte - ein Werteknoten mit der Vorsilbe {@link #VORSILBE} und dem Wert true, nach dem
 * Muster von {@code Rangzahl.hoechsteAus}. Der Manager setzt je Stufe genau einen solchen
 * Knoten; die Vorsilbe steht darum NICHT in der {@code plugin.yml}.
 *
 * <p>Bis die Mitgliedschaft gebaut ist, setzt niemand den Knoten - dann ist niemand Mitglied.
 */
final class Mitgliedsfrage {

    /** Die Vorsilbe der Stufenknoten: {@code freimarken.mitgliedsstufe.<stufe>}. */
    static final String VORSILBE = "freimarken.mitgliedsstufe.";

    private Mitgliedsfrage() {
    }

    /** Ob der Spieler einen wirksamen Stufenknoten traegt. */
    static boolean istMitglied(Player spieler) {
        return stufe(spieler).isPresent();
    }

    /**
     * Die Stufe hinter der Vorsilbe - bei mehreren die alphabetisch erste, damit die Antwort
     * nicht von der Reihenfolge der Rechte abhaengt. Leer ohne Knoten.
     */
    static Optional<String> stufe(Player spieler) {
        if (spieler == null) {
            return Optional.empty();
        }
        String erste = null;
        for (PermissionAttachmentInfo eintrag : spieler.getEffectivePermissions()) {
            String knoten = eintrag.getPermission();
            if (!eintrag.getValue() || knoten == null || !knoten.startsWith(VORSILBE)
                    || knoten.length() == VORSILBE.length()) {
                continue;
            }
            String stufe = knoten.substring(VORSILBE.length());
            if (erste == null || stufe.compareTo(erste) < 0) {
                erste = stufe;
            }
        }
        return Optional.ofNullable(erste);
    }

    /**
     * Die HOECHSTE Stufe unter diesen Knoten - nach der Reihenfolge von
     * {@code mitgliedschaft.stufen} (letzte = hoechste) [08.12.2026, Teil 8 M2], NICHT
     * alphabetisch. Eine Stufe, die die Liste nicht kennt, zaehlt nicht. Leer ohne
     * Stufenknoten.
     *
     * @param knoten      die gueltigen Knoten eines Spielers (mit Vorsilbe)
     * @param reihenfolge die Stufennamen, niedrigste zuerst
     */
    static Optional<String> hoechste(java.util.Collection<String> knoten,
                                     java.util.List<String> reihenfolge) {
        if (knoten == null || reihenfolge == null) {
            return Optional.empty();
        }
        for (int stelle = reihenfolge.size() - 1; stelle >= 0; stelle--) {
            String name = reihenfolge.get(stelle);
            if (knoten.contains(VORSILBE + name)) {
                return Optional.of(name);
            }
        }
        return Optional.empty();
    }

    /**
     * Die GELTENDE Stufe mit ihrer Leihe [09.12.2026, C11] - die hoechste unter den
     * gueltigen Knoten ({@link Mitgliederstand#knoten} filtert schon nach dem Ende), nach
     * der Reihenfolge der Werte. Leer ohne Stufe: Dann ruht die Leihe.
     */
    static Optional<de.freimarken.kern.Mitgliedswerte.Stufe> stufeAus(
            java.util.Collection<String> knoten, de.freimarken.kern.Mitgliedswerte werte) {
        if (werte == null) {
            return Optional.empty();
        }
        return hoechste(knoten, werte.namen()).flatMap(werte::stufe);
    }
}
