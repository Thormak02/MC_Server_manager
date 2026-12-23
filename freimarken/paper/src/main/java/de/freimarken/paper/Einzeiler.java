package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze, die das Programm als GENAU EINE Chatzeile holt - die eine Liste davon.
 *
 * <p><b>Warum es diese Liste gibt:</b> {@link Sprache#eineZeile} wirft, wenn ein Satz
 * mehr als eine Zeile ergibt. Die Bedingung ist richtig - der Zweig hat Platz fuer eine
 * Zeile und nicht fuer zwei -, aber der Augenblick ist der schlechteste denkbare: Sie
 * trifft, wenn der Zweig schon laeuft. Der Spieler liest dann GAR NICHTS statt eines zu
 * langen Satzes, und steht der Satz in einem Fangzweig, verlaesst der Wurf sogar den
 * Fang: Aus einer Stoerungsmeldung wird eine rote englische Serverzeile.
 *
 * <p>Ausloesen kann das jeder Betreiber, denn die Sprachdatei gehoert ihm. Fuer die
 * AUSGELIEFERTE Vorlage haelt {@code VorlageTest} 10h dieselbe Zusage; die
 * {@code sprache.yml} des Betreibers sieht keine Probe und kann keine sehen. Der Riegel
 * gehoert also dorthin, wo seine Datei GELESEN wird ({@link Sprachliste}) - und dafuer
 * muss der Satz von sich wissen, dass er eine Zeile ist.
 *
 * <p><b>Warum EINE Liste und nicht ein Merkmal je Konstante:</b> Die Zusage lebt an der
 * HOLSTELLE und nicht am Satz - es gibt keinen Unterschied im Satz selbst, der ihn
 * einzeilig machte. Ein zweiter Wahrheitswert in neunundachtzig Konstruktoraufrufen waere
 * neunundachtzig Gelegenheiten, ihn zu vergessen, und keine davon fiele auf. So steht sie
 * an einer Stelle, die sich in einem Blick lesen laesst, und {@code VorlageTest} haelt
 * sie in BEIDE Richtungen gegen die Holstellen des Quelltextes: kein geholter Satz ohne
 * Eintrag, kein Eintrag ohne geholten Satz.
 *
 * <p><b>Der Handbalken steht NICHT hier</b>, obwohl er genauso einzeilig ist: Fuer ihn
 * klagt {@link Sprachliste} seit Schritt 7 schon, und zwar mit einem anderen Grund
 * (sendActionBar nimmt ein Component und keine Liste). Zwei Pruefungen fuer denselben
 * Fall machen einander unpruefbar - die eine kann entfallen, ohne dass etwas rot wird.
 *
 * <p><b>Was diese Liste NICHT ist:</b> ein Verbot mehrzeiliger Saetze. Ein Satz darf
 * mehrzeilig sein, solange ihn niemand als eine Zeile holt; der Aufbau gehoert dem
 * Betreiber. Holt ein neuer Zweig einen Satz von hier ueber {@code bau} und will ihn
 * mehrzeilig, dann gehoert er aus dieser Liste heraus - und die Tafel sagt es.
 */
final class Einzeiler {

    /**
     * Gerechnet und nicht gesammelt: Jeder Eintrag steht an einer {@code eineZeile(}
     * -Stelle des Spielmoduls, und keiner steht hier ohne eine.
     */
    private static final Set<Satz> CHATZEILEN = Set.of(
            // Das Anmeldeformular [21.11.2026]: KOPF ist der Fenstertitel, ANNEHMEN und
            // SPAETER sind die zwei Knoepfe, und alle drei nehmen EIN Component. Die
            // FRAGE steht ausdruecklich nicht hier - sie darf mehrzeilig sein, wie der
            // Regeltext, den sie begleitet.
            AnmeldeSatz.ANNEHMEN, AnmeldeSatz.KOPF, AnmeldeSatz.SPAETER,
            // [R61b] Der Schwebetext an "[Ja, nehmen]".
            AnkunftsSatz.FRAGE_HOVER,
            BlockSatz.KOPF_ORT, BlockSatz.KOPF_SPIELER, BlockSatz.LEER_ORT,
            BlockSatz.LEER_SPIELER, BlockSatz.ZEILE, BlockSatz.ZEILE_ABGEWIESEN,
            BlockSatz.ZEILE_MIT_ORT, BlockSatz.ZEILE_MIT_ORT_ABGEWIESEN,
            BlockSatz.TRUHE_ZEILE, BlockSatz.TRUHE_ZEILE_UNSICHER,
            BonusSatz.GEZAHLT_ERSTER, BonusSatz.STAND_OFFEN, BonusSatz.STAND_SERIE,
            BonusSatz.STAND_WARTET,
            BundSatz.PREIS_AUSGEGEBEN, BundSatz.PREIS_GRATIS, BundSatz.PREIS_KOSTET,
            BundSatz.STAND_ABLAGE_FLUECHTIG, BundSatz.STAND_ABLAGE_MARIADB,
            BundSatz.STAND_BEFEHLE, BundSatz.STAND_BEFEHLE_VERWALTUNG, BundSatz.STAND_KOPF,
            BundSatz.STAND_VERSION,
            FreistadtSatz.KOPF, FreistadtSatz.LEER, FreistadtSatz.ZEILE,
            // Der Verteiler [E43n]: Tafel und Chatliste holen jede Zeile einzeln.
            FreistadtSatz.VERTEILER_HINWEIS, FreistadtSatz.VERTEILER_KOPF,
            FreistadtSatz.VERTEILER_LEER, FreistadtSatz.VERTEILER_ZEILE,
            HandelSatz.TITEL,
            // Der Aushang der Schnitzeljagd [06.12.2026]: jede Zeile der Tafel ist EIN
            // Component, und die Tafel holt sie einzeln.
            JagdSatz.TAFEL_AUS, JagdSatz.TAFEL_BELOHNUNG, JagdSatz.TAFEL_BESTER,
            JagdSatz.TAFEL_FERTIGE, JagdSatz.TAFEL_KEIN_BESTER, JagdSatz.TAFEL_KOPF,
            JagdSatz.TAFEL_TEXT,
            SpendenSatz.TAFEL_BALKEN, SpendenSatz.TAFEL_ERREICHT, SpendenSatz.TAFEL_FUSS,
            MarkSatz.WERBUNG_TAFEL_KOPF, MarkSatz.WERBUNG_TAFEL_LEER, MarkSatz.WERBUNG_TAFEL_ZEILE,
            MarkSatz.WERBUNG_TAFEL_FUSS,
            SpendenSatz.TAFEL_KOPF, SpendenSatz.TAFEL_LEER, SpendenSatz.TAFEL_PROJEKT,
            SpendenSatz.TAFEL_SPENDER, SpendenSatz.KNOPF, SpendenSatz.BOSSBAR,
            // Der Schmied [07.12.2026, C2]: Preistafel und Knoepfe der Chatkarte.
            SchmiedSatz.TAFEL_KOPF, SchmiedSatz.TAFEL_JE_PUNKT, SchmiedSatz.TAFEL_AUFSCHLAG,
            SchmiedSatz.TAFEL_ZAEHLER, SchmiedSatz.TAFEL_FUSS, SchmiedSatz.KNOPF_REPARIEREN,
            // Die Tafel der Berufsstufen im Zunfthaus [08.12.2026, J1-Rest].
            BerufSatz.STUFE_TAFEL_KOPF, BerufSatz.STUFE_TAFEL_ZEILE, BerufSatz.STUFE_TAFEL_FUSS,
            SchmiedSatz.KNOPF_ZAEHLER, SchmiedSatz.KNOPF_VERZIEREN, SchmiedSatz.KNOPF_ENTFERNEN,
            // Die Gravur [07.12.2026, E5]: zwei Knoepfe und die Zeile der Beschreibung.
            SchmiedSatz.KNOPF_GRAVIEREN, SchmiedSatz.KNOPF_GRAVUR_ENTFERNEN,
            SchmiedSatz.GRAVUR_ZEILE,
            // Die Anzeige am Namen [Plan 15 Zeile 18a]: Chatzeile, Tablistenname und das
            // Stueck ueber dem Kopf nehmen je EIN Component, der Titel wird als ein Stueck
            // in sie eingesetzt. Eine Umbruchmarke darin ist beim LADEN eine Klage - sonst
            // bekaeme ein geschmueckter Spieler seine Chatzeile nur als Vanillabild.
            // [C12] Das Abzeichen geht als ein Stueck vor den Titel.
            KosmetikSatz.ANZEIGE_ABZEICHEN,
            KosmetikSatz.ANZEIGE_CHAT, KosmetikSatz.ANZEIGE_KOPF,
            KosmetikSatz.ANZEIGE_TABLISTE, KosmetikSatz.ANZEIGE_TITEL,
            LadenSatz.KOPF, LadenSatz.LEER, LadenSatz.ZEILE, LadenSatz.ZEILE_ECK,
            MarkSatz.VERLAUF_ZEILE,
            // Schritt 16a Teil C: die sieben Zeilen, die Meldetext einzeln holt - eine
            // fuer die Liste, sechs fuer die Einzelansicht. Eine Umbruchmarke in einer
            // davon ist damit schon beim LADEN eine Klage mit Zeilennummer; ohne diesen
            // Eintrag verschwaende die zweite Zeile stumm, und zwar in der Liste des
            // Moderators - also dort, wo niemand nachsieht.
            MeldeSatz.LISTE_ZEILE, MeldeSatz.ZEIGEN_BEARBEITER, MeldeSatz.ZEIGEN_GRUND,
            MeldeSatz.ZEIGEN_KOPF, MeldeSatz.ZEIGEN_ORT, MeldeSatz.ZEIGEN_VERMERK,
            MeldeSatz.ZEIGEN_WER,
            // Schritt 16a Teil B: die fuenf Zeilen, die Straftext und StrafBefehle
            // einzeln holen - zwei Listenzeilen, zwei Ansagen und die Absage an den
            // Stummgeschalteten, der einen gesperrten Befehl tippt.
            //
            // Die Saetze an der TUER stehen NICHT darin: strafe.getroffen.rauswurf,
            // .bann und .bann-dauerhaft haben eine Umbruchmarke, denn Grund, Frist
            // und Ausweg sind dort drei Zeilen. Sie gehen ueber sprache.bau, und wo
            // ein einzelnes Component gebraucht wird - Kick und Abweisung -, fuegt
            // Straftext.alsEine sie mit echten Umbruechen zusammen.
            StrafSatz.ANSAGE, StrafSatz.ANSAGE_AUFHEBUNG,
            StrafSatz.ANSAGE_OHNE_DAUER, StrafSatz.GETROFFEN_BEFEHL,
            StrafSatz.VERLAUF_ZEILE, StrafSatz.BANNLISTE_ZEILE,
            MarktSatz.DECKEL_UNLESBAR, MarktSatz.FREI, MarktSatz.GESTOERT,
            MarktSatz.KEINE_SEITE, MarktSatz.KOPF, MarktSatz.LEER, MarktSatz.OHNE_DECKEL,
            MarktSatz.WEITER, MarktSatz.ZEILE, MarktSatz.TIPPS_KOPF,
            MarktSatz.SUCHE_KOPF, MarktSatz.SUCHE_ZEILE, MarktSatz.SUCHE_LEER,
            MarktSatz.SUCHE_MEHR,
            MarktSatz.SUCHE_HINWEIS,
            MenueSatz.GESTOERT, MenueSatz.KEINE_KONSOLE, MenueSatz.KLICK,
            MenueSatz.ORT_VORSCHLAG, MenueSatz.EINGABE_WEITER, MenueSatz.EINGABE_ABBRECHEN,
            MenueSatz.EINGABE_ZU_LANG, MenueSatz.EINGABE_ZEICHEN,
            // Der Titel des Bankfach-Fensters [J5] - createInventory nimmt EIN Component.
            MenueSatz.KF_FACH_NAME,
            MietSatz.ABHOLFACH_BLEIBT, MietSatz.ABHOLFACH_GEHOLT,
            MietSatz.ABHOLFACH_KEIN_PLATZ, MietSatz.ABHOLFACH_LEER, MietSatz.ABHOLFACH_STAND,
            MietSatz.ABHOLFACH_UNLESBAR, MietSatz.GEKUENDIGT, MietSatz.GEKUENDIGT_KAUTION,
            MietSatz.GEMIETET_ERSTMALS, MietSatz.GEMIETET_KOPF, MietSatz.GEMIETET_KOSTEN,
            MietSatz.GEMIETET_TAEGLICH, MietSatz.MIETE_ABGELAUFEN, MietSatz.MIETE_GERAEUMT,
            MietSatz.MIETE_GEWARNT, MietSatz.MIETE_INS_FACH, MietSatz.MIETE_VERZUG,
            MietSatz.STAND, MietSatz.STAND_BENANNT, MietSatz.STAND_KEINER,
            MietSatz.VERLAENGERT,
            RangSatz.AUFGESTIEGEN, RangSatz.AUS, RangSatz.GESTOERT, RangSatz.HOECHSTE,
            RangSatz.KEINE_KONSOLE, RangSatz.LEITER_ERREICHT, RangSatz.LEITER_JETZT,
            RangSatz.LEITER_KOPF, RangSatz.LEITER_OFFEN, RangSatz.NAECHSTER,
            RangSatz.SCHAU_FUSS, RangSatz.SCHAU_JETZT, RangSatz.SCHAU_KOPF,
            RangSatz.SCHAU_NAECHSTE, RangSatz.SCHAU_STAND_ERFUELLT, RangSatz.SCHAU_STAND_OFFEN,
            RangSatz.SCHAU_UNBEKANNT,
            // Die Regeln [21.11.2026]: Kopf und Knopf gehen in den Titel und auf den
            // Knopf des Fensters, und beides nimmt EIN Component. Der TEXT steht
            // ausdruecklich nicht hier - er darf und soll mehrzeilig sein.
            RegelnSatz.KNOPF, RegelnSatz.KOPF,
            // Die Bestenlisten-Tafeln [06.12.2026]: jede Zeile der Tafel ist EIN Component.
            RennSatz.RUECKWEG_NOCHMAL, RennSatz.RUECKWEG_NOCHMAL_WERTUNG,
            RennSatz.RUECKWEG_ZURUECK,
            RennSatz.WAHL_TRAINING, RennSatz.WAHL_WERTUNG,
            RennSatz.TAFEL_KEIN_REKORD, RennSatz.TAFEL_KOPF, RennSatz.TAFEL_LEER,
            RennSatz.TAFEL_REKORD, RennSatz.TAFEL_WOCHE, RennSatz.TAFEL_ZEILE,
            ShopSatz.SHOP_ABGEBAUT, ShopSatz.SHOP_ANGELEGT, ShopSatz.SHOP_ANGELEGT_BUND,
            ShopSatz.SHOP_FREIGABEN_KOPF, ShopSatz.SHOP_FREIGABEN_LEER,
            ShopSatz.SHOP_FREIGABEN_ZEILE, ShopSatz.SHOP_LISTE_KOPF,
            ShopSatz.SHOP_LISTE_WEITER, ShopSatz.SHOP_LISTE_ZEILE,
            ShopSatz.SHOP_MELDUNG_SAMMEL_ANGEKAUFT, ShopSatz.SHOP_MELDUNG_SAMMEL_VERKAUFT,
            ShopSatz.SHOP_PREIS_KAUF,
            ShopSatz.SHOP_PREIS_VERKAUF,
            SpielzeitSatz.GESAMT, SpielzeitSatz.HEUTE, SpielzeitSatz.HINWEIS,
            SpielzeitSatz.KOPF_FREMD, SpielzeitSatz.KOPF_SELBST, SpielzeitSatz.TAETIG,
            SpielzeitSatz.ZUSTAND_GEZAEHLT, SpielzeitSatz.ZUSTAND_UNTAETIG,
            TruheSatz.BEHALTEN, TruheSatz.BESETZT, TruheSatz.DECKEL, TruheSatz.GESTOERT,
            TruheSatz.OFFEN, TruheSatz.OFFEN_FREI, TruheSatz.VERBOTEN, TruheSatz.ZURUECK,
            SchmiedSatz.WZ_STUMPF,
            // Die Stiftertafel [A23, A8] - Zeilen einer schwebenden Tafel.
            StiftertafelSatz.KOPF, StiftertafelSatz.LEER, StiftertafelSatz.NAME,
            // Die Auftragstafel [A27] - Zeilen einer schwebenden Tafel.
            AuftragSatz.TAFEL_KOPF, AuftragSatz.TAFEL_LEER, AuftragSatz.TAFEL_WARE,
            AuftragSatz.TAFEL_DIENST,
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // Hausschutz-Handbalken [B3].
            HausSatz.SCHUTZ_FREI, HausSatz.SCHUTZ_FREMD, HausSatz.SCHUTZ_GESPERRT,
            HausSatz.STOERUNG,
            HausSatz.SCHUTZ_FEST, HausSatz.SCHUTZ_SHULKER,
            HausSatz.SCHUTZ_WEG,
            // Die Kaemmerer-Zeile beim Beitritt [B14].
            MarkSatz.BANKFACH_KAEMMERER_BEITRITT,
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // Die Gedenktafel am Ort [D12]: je Satz genau eine Zeile.
            GedenkSatz.TAFEL_ZEILE, GedenkSatz.TAFEL_STIFTER,
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // Der Klicktext hinter der Festansage [E18].
            StadtmenueSatz.FEST_HINREISEN,
            // Die Festleiste oben [E21] - eine Zeile als Name der Leiste.
            StadtmenueSatz.FEST_LEISTE,
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            WerderSatz.LEER, WerderSatz.ZEILE, WerderSatz.ZEILE_BENANNT);


    /**
     * Die Saetze, die das Programm nur ueber eine VARIABLE holt - und auch sie muessen
     * genau eine Zeile sein.
     *
     * <p><b>Warum sie nicht in {@link #CHATZEILEN} stehen koennen:</b> Jene Liste wird
     * gegen die Holstellen des Quelltextes gehalten ({@code VorlageTest} 10j), und eine
     * Holstelle wie {@code sprache.eineZeile(eintrag.name(), ...)} nennt keinen Satz -
     * sie nennt ein Feld. Ein Eintrag dort waere fuer jene Tafel ein Eintrag ohne
     * Holstelle.
     *
     * <p><b>Warum die Menge trotzdem genau bekannt ist:</b> Durch jene Variablen laufen
     * ausschliesslich die Saetze einer {@link Menuetafel}, und eine Tafel traegt nur
     * {@link MenueSatz}-Konstanten. Was hier stehen MUSS, ist damit abzaehlbar: Titel,
     * Name und Erklaerung jedes Eintrags. Tafel 10j prueft beide Richtungen - kein
     * MenueSatz dieser Art ohne Eintrag, kein Eintrag, der kein MenueSatz ist.
     *
     * <p>Der Riegel selbst ist derselbe: Eine Umbruchmarke in einem dieser Saetze ist
     * beim LADEN eine Klage. Im Menue waere sie besonders teuer - ein Wurf beim Bauen des
     * Gegenstands liesse das Fenster zu, und der Spieler las nur eine rote Zeile.
     */
    private static final Set<Satz> UEBER_VARIABLE = Set.of(
            HandelSatz.TRENNER, HandelSatz.ANBIETEN, HandelSatz.ZURUECKNEHMEN,
            HandelSatz.SUMME, HandelSatz.TASTE, HandelSatz.TASTE_HINWEIS,
            HandelSatz.TASTE_GESTOERT, HandelSatz.MEIN_GELD, HandelSatz.SEIN_GELD,
            HandelSatz.LEER, HandelSatz.WARTEN, HandelSatz.BESTAETIGEN,
            HandelSatz.BESTAETIGEN_NICHTS, HandelSatz.BESTAETIGT, HandelSatz.ER_WARTET,
            HandelSatz.ER_BESTAETIGT, HandelSatz.ABBRECHEN,
            MenueSatz.TITEL,
            MenueSatz.PARZELLE_NAME, MenueSatz.PARZELLE_ERKLAERUNG,
            MenueSatz.MARK_NAME, MenueSatz.MARK_ERKLAERUNG,
            MenueSatz.RANG_NAME, MenueSatz.RANG_ERKLAERUNG,
            MenueSatz.BERUF_NAME, MenueSatz.BERUF_ERKLAERUNG,
            MenueSatz.MARKT_NAME, MenueSatz.MARKT_ERKLAERUNG,
            MenueSatz.LADEN_NAME, MenueSatz.LADEN_ERKLAERUNG,
            MenueSatz.FREISTADT_NAME, MenueSatz.FREISTADT_ERKLAERUNG,
            MenueSatz.WERDER_NAME, MenueSatz.WERDER_ERKLAERUNG,
            MenueSatz.WOLKE_NAME, MenueSatz.WOLKE_ERKLAERUNG,
            MenueSatz.HILFE_NAME, MenueSatz.HILFE_ERKLAERUNG,
            MenueSatz.REGELN_NAME, MenueSatz.REGELN_ERKLAERUNG,
            MenueSatz.WIKI_NAME, MenueSatz.WIKI_ERKLAERUNG,
            MenueSatz.TERMINE_NAME, MenueSatz.TERMINE_ERKLAERUNG,
            // Die Ortsmenues [07.12.2026, O1]: Knoepfe der Bestaetigungsseite und die Seiten
            // des Schmiedmenues - VorlageTest 10j rechnet sie aus allen Lagen.
            MenueSatz.ORT_SCHLIESSEN_NAME, MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG,
            MenueSatz.ORT_JA_NAME, MenueSatz.ORT_JA_ERKLAERUNG,
            MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
            SchmiedSatz.MENUE_TITEL, SchmiedSatz.MENUE_STUECK_NAME,
            SchmiedSatz.MENUE_STUECK_ERKLAERUNG, SchmiedSatz.MENUE_LEER_NAME,
            SchmiedSatz.MENUE_LEER_ERKLAERUNG, SchmiedSatz.MENUE_REPARIEREN_NAME,
            SchmiedSatz.MENUE_REPARIEREN_ERKLAERUNG, SchmiedSatz.MENUE_REPARIEREN_NICHT,
            SchmiedSatz.MENUE_ZAEHLER_NAME, SchmiedSatz.MENUE_ZAEHLER_ERKLAERUNG,
            SchmiedSatz.MENUE_ZAEHLER_NICHT, SchmiedSatz.MENUE_NICHT_ERKLAERUNG,
            SchmiedSatz.MENUE_VERWEIS_NAME, SchmiedSatz.MENUE_NIEMAND_NAME,
            SchmiedSatz.MENUE_VERWEIS_ERKLAERUNG, SchmiedSatz.MENUE_GRAVIEREN_NAME,
            SchmiedSatz.MENUE_GRAVIEREN_ERKLAERUNG, SchmiedSatz.MENUE_GRAVUR_WEG_NAME,
            SchmiedSatz.MENUE_GRAVUR_WEG_ERKLAERUNG, SchmiedSatz.MENUE_MUSTER_NAME,
            SchmiedSatz.MENUE_MUSTER_ERKLAERUNG, SchmiedSatz.MENUE_ZIER_WEG_NAME,
            SchmiedSatz.MENUE_ZIER_WEG_ERKLAERUNG,
            // Gravur und Verzierungen [07.12.2026, O1b]: Seiten, Vorschau und die
            // Texteingabe (Titel und Feld laufen ueber die Variable der Dialogeingabe).
            SchmiedSatz.MENUE_ZURUECK_NAME, SchmiedSatz.MENUE_ZURUECK_ERKLAERUNG,
            SchmiedSatz.MENUE_FARBE_NAME, SchmiedSatz.MENUE_FARBE_ERKLAERUNG,
            SchmiedSatz.MENUE_GRAVUR_TITEL, SchmiedSatz.MENUE_GRAVUR_FELD,
            SchmiedSatz.MENUE_GRAVUR_VORSCHAU, SchmiedSatz.GRAVUR_ZEILE,
            SchmiedSatz.MENUE_MUSTER_FREI_NAME, SchmiedSatz.MENUE_MUSTER_FREI_ERKLAERUNG,
            SchmiedSatz.MENUE_MUSTER_MITGLIED_ERKLAERUNG, SchmiedSatz.MENUE_MUSTER_KAUF_NAME,
            SchmiedSatz.MENUE_MUSTER_KAUF_ERKLAERUNG, SchmiedSatz.MENUE_MUSTER_GESPERRT_NAME,
            SchmiedSatz.MENUE_MUSTER_GESPERRT_ERKLAERUNG, SchmiedSatz.MENUE_BLAETTERN_ZURUECK,
            SchmiedSatz.MENUE_BLAETTERN_VOR, SchmiedSatz.MENUE_BLAETTERN_ERKLAERUNG,
            SchmiedSatz.MENUE_MATERIAL_NAME, SchmiedSatz.MENUE_MATERIAL_ERKLAERUNG,
            SchmiedSatz.MENUE_KEIN_MATERIAL_NAME, SchmiedSatz.MENUE_KEIN_MATERIAL_ERKLAERUNG,
            SchmiedSatz.MENUE_ZU_DEN_MUSTERN, SchmiedSatz.MENUE_ZU_DEN_MUSTERN_ERKLAERUNG,
            SchmiedSatz.MENUE_ZIER_VORSCHAU_NAME, SchmiedSatz.MENUE_ZIER_VORSCHAU_ERKLAERUNG,
            SchmiedSatz.MENUE_FREI_VORSCHAU_NAME, SchmiedSatz.MENUE_FREI_VORSCHAU_ERKLAERUNG,
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            // Spezialwerkzeuge [J5a].
            SchmiedSatz.MENUE_WERKZEUGE_NAME, SchmiedSatz.MENUE_WERKZEUGE_ERKLAERUNG,
            SchmiedSatz.MENUE_WZ_NEU_NAME, SchmiedSatz.MENUE_WZ_TEXT,
            SchmiedSatz.MENUE_WZ_HAT_NAME, SchmiedSatz.MENUE_WZ_ERSATZ_NAME,
            SchmiedSatz.MENUE_WZ_ERSATZ_ERKLAERUNG, SchmiedSatz.MENUE_WZ_REPARATUR_NAME,
            SchmiedSatz.MENUE_WZ_REPARATUR_ERKLAERUNG);

    private Einzeiler() {
    }

    /**
     * Holt das Programm diesen Satz als genau eine Chatzeile?
     *
     * <p>Gefragt wird beim LESEN der Sprachdatei: Eine Umbruchmarke in so einem Satz ist
     * eine Klage und damit ein Grund, die ganze Datei abzuweisen - alles oder nichts, wie
     * bei jedem anderen Mangel. Besser eine Datei, die nicht geladen wird, als ein
     * Befehl, der in der Hand des Spielers verschwindet.
     */
    static boolean nurEineZeile(Satz schluessel) {
        return CHATZEILEN.contains(schluessel) || UEBER_VARIABLE.contains(schluessel);
    }

    /** Die Liste selbst - fuer die Tafel, die sie gegen den Quelltext haelt. */
    static Set<Satz> chatzeilen() {
        return CHATZEILEN;
    }

    /** Die Saetze, die nur ueber eine Variable geholt werden - fuer dieselbe Tafel. */
    static Set<Satz> ueberVariable() {
        return UEBER_VARIABLE;
    }
}
