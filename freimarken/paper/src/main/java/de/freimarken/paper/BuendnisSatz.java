package de.freimarken.paper;

import java.util.Set;

/** Die Saetze der Buendnisse [11.12.2026, A39] - Abschnitt {@code buendnis:}. */
enum BuendnisSatz implements Satz {

    GEGRUENDET("buendnis.gegruendet", Art.SATZ, "buendnis", "kosten"),
    UMBENANNT("buendnis.umbenannt", Art.SATZ, "buendnis", "kosten"),
    EINGELADEN("buendnis.eingeladen", Art.SATZ, "stadt", "buendnis", "minuten"),
    EINLADUNG("buendnis.einladung", Art.SATZ, "stadt", "buendnis"),
    BEIGETRETEN("buendnis.beigetreten", Art.SATZ, "buendnis"),
    ABGELEHNT("buendnis.abgelehnt", Art.SATZ, "buendnis"),
    AUSGETRETEN("buendnis.ausgetreten", Art.SATZ, "buendnis"),
    AUFGELOEST("buendnis.aufgeloest", Art.SATZ, "buendnis"),
    FUEHRUNG("buendnis.fuehrung", Art.SATZ, "stadt", "buendnis"),
    AUS("buendnis.aus", Art.SATZ),
    KEINE_STADT("buendnis.keine-stadt", Art.SATZ),
    NICHT_BESITZER("buendnis.nicht-besitzer", Art.SATZ),
    SCHON_IM_BUENDNIS("buendnis.schon-im-buendnis", Art.SATZ),
    KEIN_BUENDNIS("buendnis.kein-buendnis", Art.SATZ),
    NICHT_FUEHRUNG("buendnis.nicht-fuehrung", Art.SATZ),
    NAME_UNGUELTIG("buendnis.name-ungueltig", Art.SATZ, "min", "max"),
    NAME_VERGEBEN("buendnis.name-vergeben", Art.SATZ),
    ZU_WENIG_GELD("buendnis.zu-wenig-geld", Art.SATZ, "kosten"),
    STEUERSPERRE("buendnis.steuersperre", Art.SATZ),
    VOLL("buendnis.voll", Art.SATZ, "hoechstens"),
    KEINE_EINLADUNG("buendnis.keine-einladung", Art.SATZ),
    NICHT_MITGLIED("buendnis.nicht-mitglied", Art.SATZ),
    SELBST("buendnis.selbst", Art.SATZ),
    GESTOERT("buendnis.gestoert", Art.SATZ),
    UNGEWISS("buendnis.ungewiss", Art.SATZ),
    FRAGE_GRUENDEN("buendnis.frage.gruenden", Art.SATZ, "buendnis", "kosten"),
    FRAGE_UMBENENNEN("buendnis.frage.umbenennen", Art.SATZ, "buendnis", "kosten"),
    FRAGE_AUFLOESEN("buendnis.frage.aufloesen", Art.SATZ),
    FRAGE_AUSTRETEN("buendnis.frage.austreten", Art.SATZ),
    KNOPF_NAME("buendnis.knopf.name", Art.SATZ),
    KNOPF_ERKLAERUNG("buendnis.knopf.erklaerung", Art.SATZ),
    INFO_KOPF("buendnis.info.kopf", Art.SATZ, "buendnis", "anzahl", "hoechstens"),
    INFO_STADT("buendnis.info.stadt", Art.SATZ, "stadt"),
    INFO_FUEHRT("buendnis.info.fuehrt", Art.SATZ, "stadt"),
    INFO_KEINS("buendnis.info.keins", Art.SATZ, "kosten"),
    INFO_OFFEN("buendnis.info.offen", Art.SATZ, "buendnis"),
    LISTE_LEER("buendnis.liste.leer", Art.SATZ),
    LISTE_ZEILE("buendnis.liste.zeile", Art.SATZ, "buendnis", "anzahl"),
    CHAT_ZEILE("buendnis.chat.zeile", Art.SATZ, "buendnis", "name", "nachricht"),
    CHAT_AN("buendnis.chat.an", Art.SATZ, "buendnis"),
    CHAT_AUS("buendnis.chat.aus", Art.SATZ),
    CHAT_KEIN_BUENDNIS("buendnis.chat.kein-buendnis", Art.SATZ),
    // [11.12.2026, C40] Buendniskasse, Teleporter, Einladung beim Beitritt, Ratsherr-Eingabe.
    KASSE_STAND("buendnis.kasse.stand", Art.SATZ, "stand"),
    EINGEZAHLT("buendnis.kasse.eingezahlt", Art.SATZ, "buendnis", "betrag"),
    AUSGEZAHLT("buendnis.kasse.ausgezahlt", Art.SATZ, "buendnis", "betrag", "stadt"),
    KASSE_REICHT_NICHT("buendnis.kasse.reicht-nicht", Art.SATZ, "betrag"),
    BETRAG_UNGUELTIG("buendnis.kasse.betrag-ungueltig", Art.SATZ),
    REISE_FREMD("buendnis.reise.fremd", Art.SATZ, "stadt", "buendnis"),
    EINLADUNG_WARTET("buendnis.einladung-wartet", Art.SATZ, "buendnis"),
    SEITE_AUSKUNFT_NAME("buendnis.seite.auskunft-name", Art.SATZ),
    SEITE_AUSKUNFT_ERKLAERUNG("buendnis.seite.auskunft-erklaerung", Art.SATZ),
    SEITE_GRUENDEN_NAME("buendnis.seite.gruenden-name", Art.SATZ),
    SEITE_GRUENDEN_ERKLAERUNG("buendnis.seite.gruenden-erklaerung", Art.SATZ, "kosten"),
    SEITE_UMBENENNEN_NAME("buendnis.seite.umbenennen-name", Art.SATZ),
    SEITE_UMBENENNEN_ERKLAERUNG("buendnis.seite.umbenennen-erklaerung", Art.SATZ, "kosten"),
    EINGABE_TITEL("buendnis.seite.eingabe-titel", Art.SATZ),
    EINGABE_FELD("buendnis.seite.eingabe-feld", Art.SATZ, "min", "max");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    BuendnisSatz(String pfad, Art art, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = Set.of(platzhalter);
    }

    @Override
    public String pfad() {
        return pfad;
    }

    @Override
    public Art art() {
        return art;
    }

    @Override
    public Set<String> platzhalter() {
        return platzhalter;
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }
}
