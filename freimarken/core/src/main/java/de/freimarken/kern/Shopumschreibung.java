package de.freimarken.kern;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Der Shop folgt dem Grund [Nutzerentscheid 12.12.2026, Befund B40 Nr. 2] - die EINE
 * Stelle, an der ein Besitzwechsel die Kistenshops mitnimmt.
 *
 * <p>Vorher hing ein Shop nur an Welt und Schildstelle. Nach einer Uebertragung stand
 * der Shop des Vorbesitzers auf fremdem Grund und war fuer BEIDE verschlossen
 * (Plan, "Kistenshops wechseln nicht mit"): die Schutzwache wies den Alten ab, die
 * Shopwache den Neuen.
 *
 * <p>Die Regel: Ein Shop geht an den neuen Besitzer, wenn er dem ALTEN gehoert und
 * Schild UND Kiste auf dem gewechselten Grund stehen. Nur eines von beiden reicht nicht -
 * ein Schild am Zaun zum Nachbarn bleibt, wem es gehoert. Bundshops und Shops Dritter
 * (Mitbauer, Freigaben) bleiben unberuehrt. Die Freigaben werden geleert: Der Schluessel
 * zur Kiste war die Entscheidung des Alten, nicht die des Neuen.
 *
 * <p>Der Ankauf geht NICHT mit (Verkaufspreis 0, reine Ankaufstaende werden abgebaut):
 * Er zahlte vom Konto des Neuen zu Preisen des Alten. Siehe {@link #uebertrage}.
 *
 * <p>Sonst wird nur der Besitzer umgeschrieben. Ware und Geld bewegt diese Stelle nicht -
 * die Ware liegt in der Kiste und gehoert mit dem Grund dem Neuen; ein Dupe ist so
 * ausgeschlossen. Wer ruft: {@code Betreiberbesitz.uebertrage} (Parzelle von Hand) und
 * {@code FreistadtBefehle} beim Grundstueckskauf; die Tafel {@code ShopfolgeTafelTest}
 * haelt beide Aufrufe.
 */
public final class Shopumschreibung {

    /** Ob diese Stelle (Block) auf dem gewechselten Grund liegt. */
    @FunctionalInterface
    public interface Grund {
        boolean traegt(String welt, int blockX, int blockZ);
    }

    /**
     * Was nach dem Umschreiben im Spiel geschehen muss [I42, Nutzerentscheid 12.12.2026] -
     * die Naht zu Bukkit. Die Regel ruft sie; WAS geschieht, entscheidet die Umsetzung.
     */
    public interface Folge {

        /** Nichts - fuer Proben und Aufrufer ohne Welt. */
        Folge NICHTS = new Folge() {
            @Override
            public void umgeschrieben(Kistenshop neu) {
            }

            @Override
            public void abgebaut(Kistenshop alt) {
            }

            @Override
            public void dritte(Grund grund, UUID alt, UUID neu) {
            }
        };

        /** Der Shop gehoert jetzt dem Neuen: das Schild neu beschriften. */
        void umgeschrieben(Kistenshop neu);

        /** Der reine Ankaufstand ist geloescht: sein Schild entfernen. */
        void abgebaut(Kistenshop alt);

        /**
         * Die Shops DRITTER auf dem Grund (weder des Alten noch des Neuen) abbauen,
         * Inhalt an den Dritten - dieselbe Regel wie beim Mietende ({@link Shopabbau}).
         */
        void dritte(Grund grund, UUID alt, UUID neu);
    }

    private Shopumschreibung() {
    }

    /**
     * Nach einem Grundstueckskauf in einer Freistadt: die Shops des Verkaeufers auf genau
     * diesem Grundstueck gehen an den Kaeufer. Nur bei {@code GEKAUFT}.
     *
     * @return wie viele Shops folgten
     */
    public static int nachGrundstueckskauf(Shopablage ablage, Grundstuecksbuch buch,
                                           Grundstuecksbuch.Entscheid kauf,
                                           UUID verkaeufer, UUID kaeufer) {
        return nachGrundstueckskauf(ablage, buch, kauf, verkaeufer, kaeufer, Folge.NICHTS);
    }

    /** Wie oben, mit der Folge im Spiel (Schilder, Shops Dritter). */
    public static int nachGrundstueckskauf(Shopablage ablage, Grundstuecksbuch buch,
                                           Grundstuecksbuch.Entscheid kauf,
                                           UUID verkaeufer, UUID kaeufer, Folge folge) {
        if (ablage == null || buch == null || kauf == null
                || kauf.bescheid() != Grundstuecksbuch.Bescheid.GEKAUFT
                || kauf.grundstueck().isEmpty()) {
            return 0;
        }
        long id = kauf.grundstueck().get().id();
        String welt = kauf.grundstueck().get().welt();
        // Erst die Welt, dann das Buch: Shops des Verkaeufers in anderen Welten fragen
        // das Grundstuecksbuch gar nicht erst.
        return uebertrage(ablage, (w, x, z) -> welt.equals(w) && buch.anStelle(w, x, z)
                .map(g -> g.id() == id).orElse(false), verkaeufer, kaeufer, folge);
    }

    /**
     * Schreibt die Shops von {@code alt} auf dem Grund auf {@code neu} um.
     *
     * @return wie viele Shops dem Grund folgten (umgeschrieben oder als reiner
     *         Ankaufstand abgebaut)
     */
    public static int uebertrage(Shopablage ablage, Grund grund, UUID alt, UUID neu) {
        return uebertrage(ablage, grund, alt, neu, Folge.NICHTS);
    }

    /**
     * Wie oben, mit der Folge im Spiel: Jedes umgeschriebene Schild wird neu beschriftet,
     * jedes abgebaute entfernt, und danach gehen die Shops Dritter auf dem Grund ab
     * [I42, Nutzerentscheid 12.12.2026].
     */
    public static int uebertrage(Shopablage ablage, Grund grund, UUID alt, UUID neu,
                                 Folge folge) {
        if (ablage == null || grund == null || folge == null) {
            throw new IllegalArgumentException("Ohne Ablage, Grund und Folge gibt es"
                    + " nichts umzuschreiben");
        }
        if (neu == null || alt != null && alt.equals(neu)) {
            return 0;
        }
        if (alt == null) {
            // Grund ohne Vorbesitzer (von der Stadt gekauft) [Prueferbefund I42]: Es gibt
            // nichts umzuschreiben, aber verwaiste Shops auf dem Grund gehoeren weder dem
            // Kaeufer noch einem Alten - sie gehen ab wie die Shops Dritter.
            folge.dritte(grund, null, neu);
            return 0;
        }
        List<Kistenshop> vonAlt = ablage.vonSpieler(alt);
        int umgeschrieben = 0;
        for (Kistenshop s : vonAlt) {
            if (s.demBund() || !alt.equals(s.besitzer())) {
                continue;
            }
            if (!grund.traegt(s.schildWelt(), s.schildX(), s.schildZ())
                    || !grund.traegt(s.schildWelt(), s.kisteX(), s.kisteZ())) {
                continue;
            }
            // DER ANKAUF RUHT [Prueferbefund B41]: Beim Ankauf zahlt der Shop, also das
            // Konto des Besitzers. Ginge der Ankaufpreis des Alten mit, kaufte der Shop
            // auf Kosten des Neuen zu Preisen an, die der nie gesetzt hat - und ein
            // Zweitkonto des Verkaeufers leerte ihm so das Konto. Darum geht nur der
            // Verkauf mit; ankaufen tut der Shop erst wieder, wenn der Neue ihn neu
            // aufstellt. Ein reiner Ankaufstand (Kaufpreis 0) handelte danach nichts
            // mehr und wird abgebaut - Kiste und Ware bleiben, auf seinem Grund.
            if (s.kaufpreis() == 0L) {
                ablage.loesche(s.schildWelt(), s.schildX(), s.schildY(), s.schildZ());
                folge.abgebaut(s);
            } else {
                Kistenshop jetzt = new Kistenshop(s.schildWelt(), s.schildX(), s.schildY(),
                        s.schildZ(), s.kisteX(), s.kisteY(), s.kisteZ(), neu, s.menge(),
                        s.kaufpreis(), 0L, s.ware(), Set.of());
                ablage.schreibe(jetzt);
                folge.umgeschrieben(jetzt);
            }
            umgeschrieben++;
        }
        // Erst die eigenen, dann die Dritten: Deren Abbau fragt die Ablage frisch und
        // sieht so nur noch, was weder dem Alten noch dem Neuen gehoert.
        folge.dritte(grund, alt, neu);
        return umgeschrieben;
    }
}
