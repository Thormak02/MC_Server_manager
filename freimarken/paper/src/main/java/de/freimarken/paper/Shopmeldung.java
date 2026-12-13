package de.freimarken.paper;

import de.freimarken.kern.Handelsart;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Shopmeldeart;
import de.freimarken.kern.Shopmeldesammler;
import de.freimarken.kern.Shopregel;
import de.freimarken.kern.Shopumsatz;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Die Shopbesitzer-Meldung im Spiel [13.12.2026, K44 Nacharbeit; Entscheidung des Nutzers
 * 12.12.: je Spieler Sammelmeldung (Standard) oder sofort je Kauf; dazu AUS].
 *
 * <p><b>Am Handel</b> ({@link #gehandelt}, Hauptfaden, gerufen von {@link Shophandel} an der
 * EINEN Stelle eines vollzogenen Spielershop-Handels) nur Speicher: SOFORT und online heisst
 * eine Zeile jetzt, sonst sammelt der {@link Shopmeldesammler}.
 *
 * <p><b>Beim Beitritt und im Takt</b> ({@code shopmeldung.takt-minuten}, bei jedem Takt neu
 * gelesen) geht die Arbeit an der Datenbank in den Hintergrund; gesendet wird im Hauptfaden.
 * Ist der Spieler dann schon weg, liegt der Umsatz wieder im Sammelstand.
 */
final class Shopmeldung implements Shophandel.Handelsmelder, Listener {

    /** Wer gerade da ist - die Naht zu Bukkit. */
    interface Anwesende {
        /** Der Spieler, wenn er online ist - sonst {@code null}. */
        Audience da(UUID wer);

        /** Alle, die gerade online sind (Hauptfaden). */
        Collection<UUID> alle();
    }

    /** Die zwei Faeden - im Plugin der Bukkit-Planer, in der Probe sofort. */
    interface Faeden {
        void hintergrund(Runnable arbeit);

        void haupt(Runnable arbeit);
    }

    private final Shopmeldesammler sammler;
    private final Sprache sprache;
    private final Anwesende anwesende;
    private final Faeden faeden;
    private final Function<UUID, String> namen;
    private final IntSupplier taktMinuten;
    private final Logger protokoll;
    private int minutenSeitMeldung;

    Shopmeldung(Shopmeldesammler sammler, Sprache sprache, Anwesende anwesende, Faeden faeden,
            Function<UUID, String> namen, IntSupplier taktMinuten, Logger protokoll) {
        if (sammler == null || sprache == null || anwesende == null || faeden == null
                || namen == null || taktMinuten == null || protokoll == null) {
            throw new IllegalArgumentException("Die Shopmeldung braucht alle sieben Teile");
        }
        this.sammler = sammler;
        this.sprache = sprache;
        this.anwesende = anwesende;
        this.faeden = faeden;
        this.namen = namen;
        this.taktMinuten = taktMinuten;
        this.protokoll = protokoll;
    }

    /** Die gewaehlte Art (aus dem Merker) - fuer den Befehl. */
    Shopmeldeart art(UUID wer) {
        return sammler.art(wer);
    }

    /** Der Spieler waehlt - wirft, wenn die Ablage nicht schreibt (der Befehl sagt es). */
    void setze(UUID wer, Shopmeldeart art) {
        sammler.setze(wer, art);
    }

    @Override
    public void gehandelt(Kistenshop shop, UUID kunde, Handelsart art, Shopregel.Handel handel) {
        UUID besitzer = shop.besitzer();
        if (besitzer == null) {
            return;
        }
        boolean kauft = art == Handelsart.KUNDE_KAUFT;
        // Beim Besitzer: kauft ein Kunde, bleibt ihm der Erloes (Preis ohne Gebuehr); kauft
        // sein Shop an, zahlt er den Preis.
        long mark = kauft ? handel.erloes() : handel.preis();
        Shopumsatz umsatz = kauft ? Shopumsatz.verkauft(handel.stueck(), mark)
                : Shopumsatz.angekauft(handel.stueck(), mark);
        Audience an = anwesende.da(besitzer);
        if (sammler.vermerke(besitzer, an != null, umsatz) == Shopmeldesammler.Weg.SOFORT) {
            sprache.sende(an, kauft ? ShopSatz.SHOP_MELDUNG_SOFORT_VERKAUFT
                            : ShopSatz.SHOP_MELDUNG_SOFORT_ANGEKAUFT,
                    Einsatz.von("kunde", namen.apply(kunde))
                            .mit("stueck", handel.stueck())
                            .mit("ware", shop.ware().name())
                            .mit("betrag", sprache.betrag(mark)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        faeden.hintergrund(() -> liefere(wer, true));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        sammler.vergiss(ereignis.getPlayer().getUniqueId());
    }

    /**
     * Jede Minute im Hauptfaden: die Anwesenden festhalten, dann im Hintergrund schreiben und
     * - alle {@code takt-minuten} - ihnen die Sammelmeldung liefern. 0 = nur beim Beitritt.
     */
    void takt() {
        int takt = taktMinuten.getAsInt();
        minutenSeitMeldung++;
        boolean melden = takt > 0 && minutenSeitMeldung >= takt;
        if (melden) {
            minutenSeitMeldung = 0;
        }
        List<UUID> da = melden ? new ArrayList<>(anwesende.alle()) : List.of();
        faeden.hintergrund(() -> {
            try {
                sammler.schreibe();
            } catch (RuntimeException fehler) {
                protokoll.warning("Shopmeldung: Sammelstand nicht geschrieben ("
                        + fehler.getClass().getSimpleName() + ") - er bleibt im Speicher"
                        + " und geht im naechsten Takt mit.");
                return;
            }
            for (UUID wer : da) {
                liefere(wer, false);
            }
        });
    }

    /** Beim Herunterfahren (Hauptfaden): was noch im Speicher liegt, in die Ablage. */
    void beimHerunterfahren() {
        try {
            sammler.schreibe();
        } catch (RuntimeException fehler) {
            protokoll.severe("Shopmeldung: Sammelstand beim Herunterfahren nicht geschrieben ("
                    + fehler.getClass().getSimpleName() + ") - diese Meldungen entfallen.");
        }
    }

    /** Hintergrund: beim Beitritt die Art laden, dann nehmen und im Hauptfaden senden. */
    void liefere(UUID wer, boolean beitritt) {
        try {
            if (beitritt) {
                sammler.lade(wer);
            }
            Shopumsatz umsatz = sammler.nimmFuerMeldung(wer);
            if (!umsatz.istLeer()) {
                faeden.haupt(() -> sende(wer, umsatz));
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Shopmeldung fuer " + wer + " nicht geliefert ("
                    + fehler.getClass().getSimpleName() + ") - sie kommt beim naechsten Mal.");
        }
    }

    private void sende(UUID wer, Shopumsatz umsatz) {
        Audience an = anwesende.da(wer);
        if (an == null) {
            sammler.zurueck(wer, umsatz);
            return;
        }
        for (Component zeile : zeilen(sprache, umsatz)) {
            an.sendMessage(zeile);
        }
    }

    /** Die Sammelmeldung: je Richtung EINE Zeile, nur wenn dort etwas umgesetzt wurde. */
    static List<Component> zeilen(Sprache sprache, Shopumsatz umsatz) {
        List<Component> zeilen = new ArrayList<>();
        if (umsatz.stueckRaus() > 0 || umsatz.einnahmen() > 0) {
            zeilen.add(sprache.eineZeile(ShopSatz.SHOP_MELDUNG_SAMMEL_VERKAUFT,
                    Einsatz.von("stueck", umsatz.stueckRaus())
                            .mit("betrag", sprache.betrag(umsatz.einnahmen()))));
        }
        if (umsatz.stueckRein() > 0 || umsatz.ausgaben() > 0) {
            zeilen.add(sprache.eineZeile(ShopSatz.SHOP_MELDUNG_SAMMEL_ANGEKAUFT,
                    Einsatz.von("stueck", umsatz.stueckRein())
                            .mit("betrag", sprache.betrag(umsatz.ausgaben()))));
        }
        return zeilen;
    }

    /** Das Menue von {@code /shop meldung}: drei Knoepfe, jeder tippt seinen Befehl. */
    static Menuetafel tafel() {
        return new Menuetafel(ShopSatz.SHOP_MELDUNG_MENUE_TITEL, 1, List.of(
                new Menuetafel.Eintrag(2, ShopSatz.SHOP_MELDUNG_MENUE_SAMMEL,
                        ShopSatz.SHOP_MELDUNG_MENUE_SAMMEL_ERKLAERUNG, "writable_book",
                        "shop meldung " + Shopmeldeart.SAMMEL.wort()),
                new Menuetafel.Eintrag(4, ShopSatz.SHOP_MELDUNG_MENUE_SOFORT,
                        ShopSatz.SHOP_MELDUNG_MENUE_SOFORT_ERKLAERUNG, "bell",
                        "shop meldung " + Shopmeldeart.SOFORT.wort()),
                new Menuetafel.Eintrag(6, ShopSatz.SHOP_MELDUNG_MENUE_AUS,
                        ShopSatz.SHOP_MELDUNG_MENUE_AUS_ERKLAERUNG, "barrier",
                        "shop meldung " + Shopmeldeart.AUS.wort())));
    }
}
