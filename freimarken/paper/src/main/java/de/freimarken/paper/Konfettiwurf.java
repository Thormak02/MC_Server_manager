package de.freimarken.paper;

import de.freimarken.kern.Vorratsart;
import de.freimarken.kern.Vorratskauf;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.entity.Player;

/**
 * Das Konfetti aus dem Vorrat [10.12.2026, A33] - die EINE Stelle, die das Rennziel
 * ({@code Rennleitung}) und der Abschluss der Schnitzeljagd ({@code Jagdwache}) fragen.
 *
 * <p>Reihenfolge in {@link #wirf}: der Ort (dieselbe Regel wie das Feuerwerk,
 * {@code Effektlage.erlaubtIn}), dann der Schalter des Spielers, dann GENAU EINE Ladung ueber
 * {@code Vorratsbuch.verbrauche} - sein Rueckgabewert ist der einzige Riegel fuer "keine
 * Ladung" -, dann die Partikel. Abgewiesen am Ort oder mit Schalter aus heisst: keine Ladung
 * verbraucht. Der Spieler liest dabei nichts; Konfetti ist ein Bild, keine Zeile.
 *
 * <p>Diese Klasse faengt die Stoerungen des Vorrats selbst; den Fang gegen alles Uebrige
 * haelt jeder Haken an seinem Aufruf, damit Rennen und Jagd immer weiterlaufen.
 */
final class Konfettiwurf {

    private final Supplier<Vorratskauf> kauf;
    private final Supplier<Set<String>> welten;
    private final Logger protokoll;

    /**
     * @param kauf   der Kauf (Buch und Werte) - beim Gebrauch gefragt (null: noch nicht gebaut)
     * @param welten die SCHLUESSEL der Welten, in denen Kosmetik-Feuerwerk zuendet - dieselbe
     *               Liste wie bei der Feuerwerkskiste
     */
    Konfettiwurf(Supplier<Vorratskauf> kauf, Supplier<Set<String>> welten, Logger protokoll) {
        if (kauf == null || welten == null || protokoll == null) {
            throw new IllegalArgumentException("Konfetti braucht Kauf, Welten und Protokoll");
        }
        this.kauf = kauf;
        this.welten = welten;
        this.protokoll = protokoll;
    }

    /**
     * Die Bukkit-Naht: im Ziel und am Ende der Jagd, am Ort des Spielers.
     *
     * @param nurFuerIhn nur der Spieler sieht es (Jagd [A34]); sonst alle in der Naehe
     */
    void amZiel(Player wer, boolean nurFuerIhn) {
        boolean erlaubt = Effekthand.lage(wer).erlaubtIn(welten.get());
        wirf(wer.getUniqueId(), erlaubt, () -> Effekthand.konfetti(wer, nurFuerIhn));
    }

    /**
     * Wirft Konfetti, wenn der Ort es erlaubt, der Schalter an ist und eine Ladung da ist.
     *
     * @param erlaubt ob hier Kosmetik-Feuerwerk zuenden darf
     * @param zeige   die Partikel am Spieler (Bukkit-Naht)
     * @return {@code true} genau dann, wenn eine Ladung verbraucht wurde
     */
    boolean wirf(UUID wer, boolean erlaubt, Runnable zeige) {
        Vorratskauf k = kauf.get();
        if (k == null || !erlaubt) {
            return false;
        }
        boolean genommen;
        try {
            if (!k.buch().schalterAn(wer, Vorratsart.KONFETTI)) {
                return false;
            }
            genommen = k.buch().verbrauche(wer, Vorratsart.KONFETTI);
        } catch (RuntimeException fehler) {
            protokoll.warning("Vorrat: Konfetti von " + wer + " gestoert - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return false;
        }
        if (!genommen) {
            return false;
        }
        try {
            zeige.run();
        } catch (RuntimeException fehler) {
            protokoll.warning("Vorrat: Konfetti von " + wer + " liess sich nicht zeigen - "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ". Die Ladung ist verbraucht.");
        }
        return true;
    }
}
