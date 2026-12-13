package de.freimarken.paper;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Die Bukkit-Haelfte der {@link Texteingabe} [07.12.2026, O1b]: ein Dialogfenster mit
 * Textfeld, [Weiter] und [Abbrechen]. Der Citybuild laeuft immer auf der neuesten Fassung -
 * das Fenster braucht keinen Rueckfall.
 *
 * <p><b>Die Antwort kommt als Rueckruf</b>, und auf welchem Faden, sagt die API nicht zu.
 * Darum legt jeder Rueckruf seine Arbeit ueber {@link Spaeter} auf den Hauptfaden - das ist
 * auf jedem Faden richtig. Der erste Rueckruf nennt im Protokoll, auf welchem er kam.
 *
 * <p>Jeder Knopf gilt EINMAL ({@code uses(1)}) und nur fuer den Spieler, dem das Fenster
 * gezeigt wurde. Schliessen mit Esc: Einen Rueckruf dafuer hat die API nicht (javap
 * 26.3: {@code exitAction} nur bei multiAction/dialogList/serverLinks, {@code afterAction}
 * nur nach einem Knopf), und ob der Client dann [Abbrechen] ausloest, ist nicht gemessen.
 * Wer einen Rueckweg braucht, sperrt Esc ({@code escErlaubt = false}) - dann fuehrt nur
 * [Abbrechen] hinaus [B24, Gast-Dialog]. Sonst ist Esc Abbrechen ohne Rueckweg.
 */
final class Dialogeingabe {

    /** Der Schluessel des Textfelds in der Antwort. */
    private static final String FELD = "text";
    private static final int KNOPFBREITE = 150;
    private static final int FELDBREITE = 300;
    /** So lange gilt ein Knopf - danach ist das Fenster eine Erinnerung. */
    private static final Duration GILT = Duration.ofMinutes(5);

    private final Sprache sprache;
    private final Spaeter spaeter;
    private final Logger protokoll;
    private volatile boolean fadenGenannt;
    /**
     * Die Werbebremse fuer JEDES Textfenster [D40]: Zeilen an den Spieler, wenn sein Text
     * nicht durch darf, sonst leer. Ohne {@link #mitSperre} laesst sie alles durch.
     */
    private volatile BiFunction<Player, String, List<Component>> sperre = (wer, text) -> List.of();
    /**
     * Wen der Server zu einer Kennung gerade fuehrt [W45] - vorgegeben der Server selbst,
     * eine Naht nur fuer die Proben ({@link #gibAnwesend}).
     */
    private volatile Function<UUID, Player> anwesend = Bukkit::getPlayer;

    Dialogeingabe(Sprache sprache, Spaeter spaeter, Logger protokoll) {
        if (sprache == null || spaeter == null || protokoll == null) {
            throw new IllegalArgumentException("Ohne Sprache, Spaeter und Protokoll keine"
                    + " Texteingabe");
        }
        this.sprache = sprache;
        this.spaeter = spaeter;
        this.protokoll = protokoll;
    }

    /** Haengt die Werbebremse an - das Plugin ruft es an JEDER Stelle, die ein Fenster baut. */
    Dialogeingabe mitSperre(BiFunction<Player, String, List<Component>> neu) {
        if (neu == null) {
            throw new IllegalArgumentException("Eine Sperre, die nichts ist, gibt es nicht");
        }
        this.sperre = neu;
        return this;
    }

    /** Nur fuer die Proben [W45]: wer zu einer Kennung angemeldet ist. */
    Dialogeingabe gibAnwesend(Function<UUID, Player> neu) {
        if (neu == null) {
            throw new IllegalArgumentException("Ohne Antwort auf \"wer ist da\" kein Fenster");
        }
        this.anwesend = neu;
        return this;
    }

    /**
     * Zeigt das Fenster.
     *
     * @param hinweis Zeilen ueber dem Feld (eine Absage nach dem ersten Versuch)
     * @param weiter  bekommt den gepruefen Text, auf dem Hauptfaden
     * @param zurueck [Abbrechen] oder ein leerer Text, auf dem Hauptfaden
     */
    void frage(Player wer, Texteingabe eingabe, List<Component> hinweis,
               Consumer<String> weiter, Consumer<Player> zurueck) {
        frage(wer, eingabe, hinweis, weiter, zurueck, true);
    }

    /**
     * Wie {@link #frage(Player, Texteingabe, List, Consumer, Consumer)} [B24]: ohne
     * {@code escErlaubt} schliesst Esc das Fenster nicht - der Spieler waehlt [Abbrechen],
     * und {@code zurueck} fuehrt ihn zurueck. Gilt auch fuer das Nachfragen (zu lang,
     * falsche Zeichen).
     */
    void frage(Player wer, Texteingabe eingabe, List<Component> hinweis,
               Consumer<String> weiter, Consumer<Player> zurueck, boolean escErlaubt) {
        ClickCallback.Options einmal = ClickCallback.Options.builder().uses(1)
                .lifetime(GILT).build();
        ActionButton ja = ActionButton.create(
                sprache.eineZeile(MenueSatz.EINGABE_WEITER, Einsatz.keine()), null,
                KNOPFBREITE, DialogAction.customClick((antwort, klicker) ->
                        aufHauptfaden(klicker, wer, p -> beantworte(p, eingabe,
                                antwort.getText(FELD), weiter, zurueck, escErlaubt)), einmal));
        ActionButton nein = ActionButton.create(
                sprache.eineZeile(MenueSatz.EINGABE_ABBRECHEN, Einsatz.keine()), null,
                KNOPFBREITE, DialogAction.customClick((antwort, klicker) ->
                        aufHauptfaden(klicker, wer, zurueck), einmal));
        List<DialogBody> koerper = new ArrayList<>();
        for (Component zeile : hinweis) {
            koerper.add(DialogBody.plainMessage(zeile));
        }
        DialogInput feld = DialogInput.text(FELD,
                        sprache.eineZeile(eingabe.beschriftung(), eingabe.werte()))
                .maxLength(eingabe.hoechstlaenge()).initial(eingabe.vorbelegung())
                .width(FELDBREITE).build();
        Component titel = sprache.eineZeile(eingabe.titel(), eingabe.werte());
        wer.showDialog(Dialog.create(bauer -> bauer.empty()
                .base(DialogBase.builder(titel).body(koerper).inputs(List.of(feld))
                        .canCloseWithEscape(escErlaubt).build())
                .type(DialogType.confirmation(ja, nein))));
    }

    /** Die Antwort aus dem Feld - schon auf dem Hauptfaden. */
    private void beantworte(Player wer, Texteingabe eingabe, String roh,
                            Consumer<String> weiter, Consumer<Player> zurueck,
                            boolean escErlaubt) {
        Texteingabe.Antwort antwort = eingabe.pruefe(roh);
        switch (antwort.bescheid()) {
            case GUT -> {
                List<Component> gesperrt = sperre.apply(wer, antwort.text());
                if (gesperrt == null || gesperrt.isEmpty()) {
                    weiter.accept(antwort.text());
                } else {
                    frage(wer, eingabe.mitVorbelegung(antwort.text()), gesperrt, weiter,
                            zurueck, escErlaubt);
                }
            }
            case LEER -> zurueck.accept(wer);
            case ZU_LANG -> frage(wer, eingabe.mitVorbelegung(antwort.text()), List.of(
                    sprache.eineZeile(MenueSatz.EINGABE_ZU_LANG,
                            Einsatz.von("laenge", eingabe.hoechstlaenge()))), weiter, zurueck,
                    escErlaubt);
            case FALSCHE_ZEICHEN -> frage(wer, eingabe.mitVorbelegung(antwort.text()),
                    List.of(sprache.eineZeile(MenueSatz.EINGABE_ZEICHEN, Einsatz.keine())),
                    weiter, zurueck, escErlaubt);
        }
    }

    /** Immer auf dem Hauptfaden; ob die Antwort gilt, entscheidet {@link #nimmAntwort}. */
    private void aufHauptfaden(Audience klicker, Player gefragt, Consumer<Player> tat) {
        if (!fadenGenannt) {
            fadenGenannt = true;
            protokoll.info("Texteingabe: die erste Antwort kam auf dem "
                    + (Bukkit.isPrimaryThread() ? "Hauptfaden" : "Nebenfaden")
                    + " - sie wird in jedem Fall im naechsten Tick bearbeitet.");
        }
        spaeter.in(1L, () -> nimmAntwort(klicker, gefragt, tat));
    }

    /**
     * Die Antwort, im naechsten Tick auf dem Hauptfaden [W45]: Sie gilt nur, wenn GENAU das
     * gefragte Spielerobjekt geklickt hat UND der Server zu dessen Kennung noch genau dieses
     * Objekt fuehrt. Sonst wird sie verworfen, mit einer Zeile im Protokoll.
     *
     * <p>Die Rueckrufe aller Aufrufer halten das Objekt fest, mit dem gefragt wurde. Nach Ab-
     * und Anmelden ist es ein altes; ein veraenderter Client kann den gemerkten Knopf aus der
     * neuen Sitzung schicken. Dann laese der Rueckruf Hand und Inventar des ALTEN Objekts,
     * nahme dort, und der neue Spieler behielte die Ware. Darum reicht die Kennung nicht, und
     * die Online-Frage des Objekts auch nicht - sie geht ueber die Kennung. Abgemeldet heisst:
     * der Server liefert zur Kennung nichts, also ungleich.
     */
    void nimmAntwort(Audience klicker, Player gefragt, Consumer<Player> tat) {
        if (klicker != gefragt) {
            protokoll.warning("Texteingabe verworfen: Die Antwort kam nicht vom gefragten"
                    + " Spielerobjekt (" + gefragt.getName() + ", " + gefragt.getUniqueId()
                    + ", geklickt hat " + (klicker instanceof Player p
                    ? "ein anderes Objekt zu " + p.getUniqueId() : "kein Spieler") + ").");
            return;
        }
        if (anwesend.apply(gefragt.getUniqueId()) != gefragt) {
            protokoll.warning("Texteingabe verworfen: " + gefragt.getName() + " ("
                    + gefragt.getUniqueId() + ") ist nicht mehr dieselbe Sitzung -"
                    + " abgemeldet oder neu angemeldet.");
            return;
        }
        tat.accept(gefragt);
    }
}
