package de.freimarken.kern;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Der Inhalt eines Bankfachs als Text [07.12.2026, C3] - Spalte {@code bankfaecher.inhalt}.
 *
 * <p>Je belegter Platz eine Zeile {@code platz:beschriftung:stapel}. Die Beschriftung steht
 * Base64-verpackt darin (sie darf jedes Zeichen tragen, auch den Doppelpunkt), der Stapel
 * so, wie die Schicht darueber ihn geschrieben hat - er darf keinen Zeilenumbruch tragen.
 * Die Beschriftung reist mit, weil das Abholfach sie verlangt und der Kern sie nicht
 * erzeugen kann ({@link Abholgut}).
 *
 * <p>Eine Zeile, die sich nicht lesen laesst, macht den GANZEN Inhalt unlesbar - nie wird
 * still ein Platz verworfen. Die Raeumung bleibt dann stehen und klagt.
 */
public final class Bankfachinhalt {

    private Bankfachinhalt() {
    }

    /** Der Text zu den Plaetzen - leer bei leerem Fach. */
    public static String text(Map<Integer, Abholgut> plaetze) {
        StringBuilder t = new StringBuilder();
        for (Map.Entry<Integer, Abholgut> e : new TreeMap<>(plaetze).entrySet()) {
            String stapel = e.getValue().inhalt();
            if (e.getKey() < 0 || stapel.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("Platz " + e.getKey() + ": negativ oder"
                        + " Zeilenumbruch im Stapel");
            }
            if (t.length() > 0) {
                t.append('\n');
            }
            t.append(e.getKey()).append(':').append(Base64.getEncoder().encodeToString(
                    e.getValue().beschriftung().getBytes(StandardCharsets.UTF_8)))
                    .append(':').append(stapel);
        }
        return t.toString();
    }

    /**
     * Die Plaetze zum Text, nach Platz geordnet.
     *
     * @throws IllegalArgumentException wenn eine Zeile nicht lesbar ist
     */
    public static SortedMap<Integer, Abholgut> lies(String text) {
        SortedMap<Integer, Abholgut> plaetze = new TreeMap<>();
        if (text == null || text.isEmpty()) {
            return Collections.unmodifiableSortedMap(plaetze);
        }
        int nummer = 0;
        for (String zeile : text.split("\n", -1)) {
            nummer++;
            String[] t = zeile.split(":", 3);
            if (t.length != 3) {
                throw new IllegalArgumentException("Bankfachinhalt Zeile " + nummer
                        + ": nicht platz:beschriftung:stapel");
            }
            try {
                int platz = Integer.parseInt(t[0]);
                if (platz < 0 || !t[0].equals(Integer.toString(platz))) {
                    throw new IllegalArgumentException("Platz " + t[0]);
                }
                String beschriftung = new String(Base64.getDecoder().decode(t[1]),
                        StandardCharsets.UTF_8);
                if (plaetze.put(platz, new Abholgut(beschriftung, t[2])) != null) {
                    throw new IllegalArgumentException("Platz " + platz + " doppelt");
                }
            } catch (IllegalArgumentException fehler) {
                throw new IllegalArgumentException("Bankfachinhalt Zeile " + nummer
                        + " nicht lesbar: " + fehler.getMessage(), fehler);
            }
        }
        return Collections.unmodifiableSortedMap(plaetze);
    }
}
