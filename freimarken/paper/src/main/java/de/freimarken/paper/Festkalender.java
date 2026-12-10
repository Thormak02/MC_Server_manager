package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Das Stadtfest im Kalender [10.12.2026, E24]: je offenes Fest (geplant oder laeuft) EINE
 * feste Zeile {@code stadtfest-<id>} in /termine. EIN Abgleich im Fest-Takt deckt jeden Weg:
 * Buchung, ungewisse Buchung, Absage, Stadtende und Neustart. Offen und anders als zuletzt
 * geschrieben: schreiben. Geschrieben, aber nicht mehr offen: Beginn und Ende auf
 * {@code jetzt} - so verlangt es die Ablage, um eine feste Zeile aus dem Kalender zu nehmen.
 * Der Verzug ist hoechstens ein Takt.
 *
 * <p>Nach einem Neustart ist der Merker leer; der erste Lauf fuellt ihn aus den kommenden
 * Zeilen mit der Vorsilbe. So verschwindet auch eine Zeile, deren Fest abgesagt wurde, ehe
 * der Takt sie nehmen konnte.
 */
final class Festkalender {

    /** Die Vorsilbe des Schluessels, dahinter die Nummer des Fests. */
    static final String VORSILBE = "stadtfest-";

    /** Was in der Ablage steht - Titel und Text kommen aus der Sprachdatei. */
    private record Zeile(String titel, String text, Instant beginn, Instant ende) {
    }

    private final Terminablage termine;
    private final Sprache sprache;
    private final Function<Instant, String> uhrzeit;
    private final Consumer<String> warnung;
    /** Je Fest die zuletzt geschriebene Zeile - {@code null} bis zum ersten Lauf. */
    private Map<Long, Zeile> geschrieben;

    Festkalender(Terminablage termine, Sprache sprache, Function<Instant, String> uhrzeit,
                 Consumer<String> warnung) {
        if (termine == null || sprache == null || uhrzeit == null || warnung == null) {
            throw new IllegalArgumentException("Der Festkalender braucht Ablage, Sprache,"
                    + " Uhrzeit und Protokoll");
        }
        this.termine = termine;
        this.sprache = sprache;
        this.uhrzeit = uhrzeit;
        this.warnung = warnung;
    }

    /**
     * Gleicht den Kalender mit den offenen Festen ab. Ein Wurf der Ablage (ausser einem
     * unbrauchbaren Wert) geht durch und laesst den Merker an dieser Stelle, wie er war - der
     * naechste Takt versucht es erneut.
     */
    void abgleich(List<Festablage.Fest> offene, Instant jetzt) {
        if (geschrieben == null) {
            Map<Long, Zeile> vorhanden = new HashMap<>();
            for (Termin termin : termine.kommende(jetzt)) {
                Long id = festnummer(termin.schluessel());
                if (id != null) {
                    vorhanden.put(id, new Zeile(termin.titel(), termin.beschreibung(),
                            termin.beginn(), termin.ende()));
                }
            }
            geschrieben = vorhanden;
        }
        Set<Long> offen = new HashSet<>();
        for (Festablage.Fest fest : offene) {
            offen.add(fest.id());
            Einsatz werte = Einsatz.von("stadt", fest.stadt()).mit("paket", fest.paket())
                    .mit("beginn", uhrzeit.apply(fest.beginn()));
            Zeile zeile = new Zeile(sprache.wort(StadtmenueSatz.FEST_KALENDER_TITEL, werte),
                    sprache.wort(StadtmenueSatz.FEST_KALENDER_TEXT, werte), fest.beginn(),
                    fest.ende());
            if (!zeile.equals(geschrieben.get(fest.id()))) {
                schreibe(fest.id(), zeile, zeile.beginn(), zeile.ende(), jetzt);
                geschrieben.put(fest.id(), zeile);
            }
        }
        Iterator<Map.Entry<Long, Zeile>> alle = geschrieben.entrySet().iterator();
        while (alle.hasNext()) {
            Map.Entry<Long, Zeile> eintrag = alle.next();
            if (offen.contains(eintrag.getKey())) {
                continue;
            }
            // Schon vorbei: steht ohnehin nicht mehr unter den kommenden.
            if (eintrag.getValue().ende().isAfter(jetzt)) {
                schreibe(eintrag.getKey(), eintrag.getValue(), jetzt, jetzt, jetzt);
            }
            alle.remove();
        }
    }

    private void schreibe(long id, Zeile zeile, Instant beginn, Instant ende, Instant jetzt) {
        try {
            termine.setzeFest(VORSILBE + id, zeile.titel(), zeile.text(), beginn, ende, jetzt);
        } catch (IllegalArgumentException unbrauchbar) {
            warnung.accept("Das Stadtfest " + id + " fehlt im Kalender: "
                    + unbrauchbar.getMessage() + ". Kuerze "
                    + StadtmenueSatz.FEST_KALENDER_TITEL.pfad() + " oder "
                    + StadtmenueSatz.FEST_KALENDER_TEXT.pfad() + " in der sprache.yml.");
        }
    }

    /** Die Nummer hinter der Vorsilbe - {@code null} fuer jede andere Zeile. */
    static Long festnummer(String schluessel) {
        if (schluessel == null || !schluessel.startsWith(VORSILBE)) {
            return null;
        }
        String nummer = schluessel.substring(VORSILBE.length());
        // Nur Ziffern: parseLong naehme ein Vorzeichen, die Wegnahme schriebe dann einen
        // anderen Schluessel.
        if (nummer.isEmpty() || !nummer.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return null;
        }
        try {
            return Long.parseLong(nummer);
        } catch (NumberFormatException fremd) {
            return null;
        }
    }
}
