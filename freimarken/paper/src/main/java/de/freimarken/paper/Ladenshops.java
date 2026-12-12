package de.freimarken.paper;

import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Ladeneinheit;
import de.freimarken.kern.Ladenverzeichnis;
import de.freimarken.kern.Shopablage;
import de.freimarken.kern.Shopabbau;
import de.freimarken.kern.Zug;
import java.time.Clock;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Endet eine Ladenmiete, gehen die Kistenshops in der Einheit mit [Nutzerentscheid
 * 12.12.2026] - der Anschluss von {@link Shopabbau} an die Ladenmiete.
 *
 * <p>Gerufen von {@link Mietlauf} (Ablauf und Raeumung) und {@link Mietbuch#kuendigen}
 * (ordentliche Rueckgabe), und zwar VOR dem Loeschen des Vertrags: Scheitert danach der
 * Vertragszug, ist der Shop schon sauber abgebaut, und der naechste Lauf findet keinen
 * mehr. Andersherum stuende nach einem Fehler ein Shop auf einer freien Einheit, und
 * kein Lauf kaeme je wieder vorbei. Darum meldet {@link #raeume}, ob alles ab ist: Bleibt
 * ein Shop stehen (Zug gescheitert, Kiste nicht erreichbar, Shopablage nicht gefuellt,
 * Fehler), bleibt auch der VERTRAG stehen [Prueferbefund I42] - der naechste Lauf
 * versucht es wieder, die Kuendigung lehnt als gestoert ab.
 *
 * <p>Laeuft VOR dem Lesen der Ladentruhe: Ist die Ladentruhe selbst eine Shopkiste,
 * geht ihr Inhalt hier an den Shopbesitzer und die Truhe ist danach leer - der Lauf
 * findet nichts mehr. Ein Inhalt geht so genau einmal ins Fach.
 *
 * <p>Wirft nie: Gerufen wird aus dem Spielzeittakt und aus einem Befehl.
 */
final class Ladenshops {

    private final Ladenverzeichnis verzeichnis;
    private final String weltschluessel;
    private final Supplier<Shopablage> shops;
    private final Abholablage fach;
    private final Zug zug;
    private final Shopabbau.Welt welt;
    private final Clock uhr;
    private final Logger protokoll;

    /**
     * @param shops die Shopablage, oder {@code null}, solange sie nicht gefuellt ist -
     *              dann wird nichts abgebaut, und das Protokoll sagt es
     */
    Ladenshops(Ladenverzeichnis verzeichnis, String weltschluessel,
               Supplier<Shopablage> shops, Abholablage fach, Zug zug, Shopabbau.Welt welt,
               Clock uhr, Logger protokoll) {
        this.verzeichnis = verzeichnis;
        this.weltschluessel = weltschluessel;
        this.shops = shops;
        this.fach = fach;
        this.zug = zug;
        this.welt = welt;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    /**
     * Baut die Shops in dieser Einheit ab.
     *
     * @return ob die Einheit frei von Spielershops ist - nur dann darf der Vertrag enden
     */
    boolean raeume(String einheit) {
        Ladeneinheit eine;
        try {
            eine = verzeichnis.mitNamen(einheit);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Laden \"" + einheit + "\": die Einheit ist nicht"
                    + " lesbar - die Kistenshops bleiben stehen, der Vertrag auch.", fehler);
            return false;
        }
        if (eine == null) {
            // Keine Einheit dieses Namens mehr in der Ladenliste: kein Raum, also
            // nichts abzubauen - aber nur, wenn die Shops gelesen sind (unten).
            return shops.get() != null || meldeUngelesen("Laden " + einheit);
        }
        return raeume((w, x, y, z) -> weltschluessel.equals(w) && eine.enthaelt(x, y, z),
                "Laden " + einheit);
    }

    /**
     * Baut die Shops auf einem weggefallenen Grund ab - der {@link Shopabbau.Anschluss}
     * fuer Freistadt, Grundstueck und Parzelle [I42 Nacharbeit], und der Kern von
     * {@link #raeume(String)}. Der Raum kommt vom Buch, VOR der Tat.
     *
     * @return ob der Raum frei von Spielershops ist - nur dann darf die Tat laufen
     */
    boolean raeume(Shopabbau.Raum raum, String herkunft) {
        try {
            Shopablage ablage = shops.get();
            if (ablage == null) {
                return meldeUngelesen(herkunft);
            }
            Shopabbau.Ergebnis e = Shopabbau.baueAb(ablage, fach, zug, welt, raum,
                    herkunft, uhr.instant());
            if (e.abgebaut() > 0 || e.stehen() > 0) {
                protokoll.info(herkunft + ": " + e.abgebaut()
                        + " Kistenshop(s) abgebaut, " + e.stapel() + " Stapel im"
                        + " Abholfach" + (e.stehen() > 0 ? ", " + e.stehen()
                                + " NICHT abgebaut (Kiste nicht erreichbar oder Zug"
                                + " gescheitert)" : "") + ".");
            }
            return e.stehen() == 0;
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, herkunft + ": der Abbau der Kistenshops ist"
                    + " gescheitert - sie bleiben stehen, der Grund auch.", fehler);
            return false;
        }
    }

    private boolean meldeUngelesen(String herkunft) {
        protokoll.warning(herkunft + ": die Kistenshops sind nicht gelesen - Shops dort"
                + " sind NICHT abgebaut, der Grund bleibt bis zum naechsten Versuch.");
        return false;
    }
}
