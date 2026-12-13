package de.freimarken.paper;

import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Kistenshop;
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
final class Ladenshops implements Shopabbau.Anschluss {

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
        return raeume(raumVon(eine), "Laden " + einheit);
    }

    /** Der Raum einer Einheit - fuer Abbau UND Auskunft derselbe [B43]. */
    private Shopabbau.Raum raumVon(Ladeneinheit eine) {
        return (w, x, y, z) -> weltschluessel.equals(w) && eine.enthaelt(x, y, z);
    }

    /**
     * Die Spielershops, die in dieser Einheit noch stehen [B43] - nach einem
     * {@link #raeume} mit {@code false} fuer die Meldung, WELCHE und WO. Nur lesen; leer,
     * wenn die Einheit oder die Shops nicht lesbar sind (dann bleibt die allgemeine
     * Stoerungsmeldung).
     */
    java.util.List<Kistenshop> stehend(String einheit) {
        try {
            Shopablage ablage = shops.get();
            Ladeneinheit eine = verzeichnis.mitNamen(einheit);
            if (ablage == null || eine == null) {
                return java.util.List.of();
            }
            return Shopabbau.betroffen(ablage, raumVon(eine), java.util.Set.of());
        } catch (RuntimeException fehler) {
            protokoll.warning("Laden \"" + einheit + "\": die stehenden Kistenshops sind"
                    + " nicht lesbar (" + fehler.getClass().getSimpleName() + ").");
            return java.util.List.of();
        }
    }

    /** Die Schildstellen "x/y/z, x/y/z" (Welt der Einheit), fuer Protokoll und Meldung [B43]. */
    static String orte(java.util.List<Kistenshop> shops) {
        java.util.StringJoiner orte = new java.util.StringJoiner(", ");
        for (Kistenshop s : shops) {
            orte.add(s.schildX() + "/" + s.schildY() + "/" + s.schildZ());
        }
        return orte.toString();
    }

    /**
     * Baut die Shops auf einem weggefallenen Grund ab - der {@link Shopabbau.Anschluss}
     * fuer Freistadt, Grundstueck und Parzelle [I42 Nacharbeit], und der Kern von
     * {@link #raeume(String)}. Der Raum kommt vom Buch, VOR der Tat.
     *
     * @return ob der Raum frei von Spielershops ist - nur dann darf die Tat laufen
     */
    @Override
    public boolean raeume(Shopabbau.Raum raum, String herkunft) {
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
                                + " gescheitert): " + orte(Shopabbau.betroffen(ablage, raum,
                                java.util.Set.of())) : "") + ".");
            }
            return e.stehen() == 0;
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, herkunft + ": der Abbau der Kistenshops ist"
                    + " gescheitert - sie bleiben stehen, der Grund auch.", fehler);
            return false;
        }
    }

    /**
     * Die Spielershops, die in diesem Raum noch stehen [B43 Nacharbeit] - die Auskunft
     * fuer Stadt, Grundstueck und Parzelle. Nur lesen; leer bei Stoerung.
     */
    @Override
    public java.util.List<Kistenshop> stehend(Shopabbau.Raum raum) {
        try {
            Shopablage ablage = shops.get();
            return ablage == null ? java.util.List.of()
                    : Shopabbau.betroffen(ablage, raum, java.util.Set.of());
        } catch (RuntimeException fehler) {
            protokoll.warning("Die stehenden Kistenshops sind nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ").");
            return java.util.List.of();
        }
    }

    /**
     * {@code /shop loesen} [B43 Nacharbeit]: der Team-Weg fuer eine unerreichbare
     * Shopkiste ({@link Shopabbau#loese}). Jede Tat steht im Protokoll mit Besitzer,
     * Ware und Preisen - ein Inhalt ist nicht nachweisbar und geht nirgends hin.
     *
     * @return {@code null}, wenn die Shops nicht gelesen sind oder der Weg warf
     */
    Shopabbau.Loesung loese(String weltschluessel, int x, int y, int z, String wer) {
        Shopablage ablage = shops.get();
        if (ablage == null) {
            meldeUngelesen("Shop loesen bei " + x + "/" + y + "/" + z);
            return null;
        }
        try {
            Shopabbau.Loesung l = Shopabbau.loese(ablage, fach, zug, welt, weltschluessel,
                    x, y, z, "Shop geloest", uhr.instant());
            if (!l.shops().isEmpty()) {
                java.util.StringJoiner was = new java.util.StringJoiner("; ");
                for (Kistenshop s : l.shops()) {
                    was.add(s.schildX() + "/" + s.schildY() + "/" + s.schildZ() + " "
                            + s.besitzer() + " " + s.menge() + "x " + s.ware().name()
                            + " K" + s.kaufpreis() + " V" + s.verkaufpreis());
                }
                protokoll.info("Shop loesen bei " + weltschluessel + " " + x + "/" + y
                        + "/" + z + " durch " + wer + ": " + l.abgebaut()
                        + " regulaer abgebaut (Inhalt ins Abholfach), " + l.geloest()
                        + " ohne Kiste geloescht (Inhalt nicht nachweisbar), " + l.stehen()
                        + " stehen - " + was + ".");
            }
            return l;
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Shop loesen bei " + x + "/" + y + "/" + z
                    + " ist gescheitert (" + fehler.getClass().getSimpleName() + ").",
                    fehler);
            return null;
        }
    }

    private boolean meldeUngelesen(String herkunft) {
        protokoll.warning(herkunft + ": die Kistenshops sind nicht gelesen - Shops dort"
                + " sind NICHT abgebaut, der Grund bleibt bis zum naechsten Versuch.");
        return false;
    }
}
