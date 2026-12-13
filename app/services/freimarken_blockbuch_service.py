"""Das Blockbuch des Plugins sichtbar machen: wer wann welchen Block angefasst hat.

NUR LESEN, und zwar ausschliesslich ueber ``freimarken_db_service.frage`` - derselbe Weg
wie bei ``freimarken_spieldaten_service`` und ``freimarken_moderation_service``. Die drei
Zusagen, die daran haengen, stehen ausfuehrlich im Kopf des Moderationsdienstes; in
Kuerze: kein ORM-Modell fuer ``blockbuch`` (sonst legt ``init_db`` in der FREMDEN
Datenbank Tabellen an), kein zweites ``create_engine`` (sonst fallen SELECT-Riegel,
Zeitgrenzen, ``pool_pre_ping`` und die Maskierung des Kennworts weg), und jede Abfrage,
die nicht mit ``SELECT`` beginnt, wird abgewiesen, bevor sie die Verbindung erreicht.

WARUM DIESE SEITE NICHTS AENDERT
Das Blockbuch hat einen Rueckweg - ``/freimarken blockbuch zurueck <radius> <minuten>``
setzt Bloecke auf einen frueheren Stand. Der bleibt im SPIEL. Ein Knopf hier waere ein
zweiter Weg zur selben Tat, und der eine, der an der Rueckfrage, am Recht und am
Protokoll des Plugins vorbeigeht; dieselbe Begruendung wie bei den Strafen (Plan 12a.2
Regel 2). Diese Seite ANTWORTET auf drei Fragen und stellt keine vierte.

DIESELBEN FRAGEN WIE IM SPIEL
Der Befehl kennt zwei: das Buch AM ORT, an dem man steht, und das Buch EINES SPIELERS.
Die Ablage kennt eine dritte, die der Rueckweg braucht: einen BEREICH samt Zeitfenster.
Die Seite stellt genau diese drei und erfindet keine vierte Sprache - wer im Spiel nach
einem Ort fragt und im Manager nach einer "Position", sucht beim naechsten Mal an der
falschen Stelle. Dazu kommt EINE, die es im Spiel nicht geben kann: die NEUESTEN Zeilen
ueberhaupt. Im Spiel braucht jede Frage einen Ort oder einen Namen; ein Moderator, der
wissen will, was gerade geschieht, hat beides nicht.

DIE UUID IST DER SCHLUESSEL, DER NAME NUR DIE BESCHRIFTUNG
Die Spalte ``spieler`` ist ein ``CHAR(36)``. Aufgeloest wird ueber
``freimarken_spieldaten_service.namen`` - die EINE Stelle, die Namen holt, samt ihrem
Rueckfall auf die ersten acht Zeichen der Kennung. Eine zweite Auflesung hier haette
einen zweiten Rueckfall, und derselbe Spieler stuende auf zwei Seiten verschieden da.

EIN UNBEKANNTER NAME IST EINE AUSKUNFT, KEIN LEERES ERGEBNIS
Wer nach einem Namen fragt, den dieser Server nicht kennt, bekommt KEINE leere Liste.
Eine leere Liste hiesse "dieser Spieler hat nichts angefasst", und das ist die eine
Auskunft, die ein Blockbuch nie falsch geben darf - sie entlastet jemanden, den niemand
geprueft hat. Stattdessen sagt das Ergebnis, dass der Name nicht aufzuloesen war.

DIE ZEIT KOMMT VON HIER UND NICHT VON DER DATENBANK
``:seit`` wird als naiver UTC-Zeitpunkt uebergeben und nicht als ``NOW()`` gerechnet:
Jenes waere die Zeit des Datenbankservers in SEINER Zone, und ``blockbuch.zeitpunkt``
steht in UTC (``Datenbank.utcKalender()``). Genauso liegen die Spalten da.

DIE GRENZE WIRD GENANNT
Jede Antwort traegt ``abgeschnitten``. Eine Liste, die bei 200 Zeilen endet, ohne es zu
sagen, liest sich wie das vollstaendige Buch - und wer danach entscheidet, entscheidet
auf einem Ausschnitt. Gefragt wird darum eine Zeile MEHR als angezeigt wird; so ist die
Antwort nicht geraten.
"""
from __future__ import annotations

from datetime import datetime, timedelta, timezone
from typing import Any

from app.models.server import Server
from app.services import freimarken_db_service as fdb
from app.services import freimarken_spieldaten_service as spieldaten

# So viele Zeilen zeigt die Seite. 200 ist die Zahl, die auch der Befehl im Spiel als
# Obergrenze fuehrt - zwei verschiedene Grenzen fuer dasselbe Buch waeren zwei
# verschiedene Vorstellungen davon, was "alles" ist.
GRENZE = 200

# Die Spalten in der Reihenfolge, in der die Seite sie zeigt.
SPALTEN = ("id, zeitpunkt, spieler, welt, x, y, z, tat, gelungen, block,"
           " zurueckgenommen")

# Hoechster Umkreis einer Ortsfrage - dieselbe Zahl, die das Plugin fuer den
# Rueckweg hoechstens ZULAESST (rueckweg.hoechster-radius steht auf 50, erlaubt
# sind 1 bis 250). Jene Grenze ist dort begruendet: "ein Kasten mit Radius 500
# hat ueber eine Milliarde Bloecke, und die Abfrage dahinter liefe ueber die
# ganze Tabelle". Zwei verschiedene Obergrenzen fuer dasselbe Buch waeren zwei
# Vorstellungen davon, was eine Ortsfrage ist.
#
# DER INDEX TRAEGT NUR MIT EINER WELT: ix_blockbuch_ort beginnt mit
# (welt, x, y, z). Ohne gewaehlte Welt fehlt die fuehrende Spalte, und die
# Spannen ueber x und z sind reiner Nachfilter - der erste Entwurf dieses
# Kommentars sagte eine Indexnutzung zu, die es ohne Welt nicht gibt.
HOECHSTER_UMKREIS = 250

# Das Fenster, das die Seite von sich aus setzt, wenn sonst NICHTS den Index
# traegt: ein Tag. Gebraucht fuer genau eine Lage - jemand hakt "nur
# abgewiesene" an oder waehlt eine Tat, ohne Welt, ohne Spieler, ohne Zeit.
# Beide Spalten (tat, gelungen) stehen in keinem Index; die Abfrage liefe dann
# bis zum Tabellenende, und auf der groessten Tabelle dieses Projekts
# ("Zehntausende Zeilen am Tag") bekommt der Moderator nach fuenf Sekunden
# einen Datenbankfehler statt einer Antwort. Dieselbe Zahl wie
# rueckweg.hoechste-minuten ab Werk.
VORGABE_FENSTER = 60 * 24

# Wie viele Minuten ein Zeitfenster hoechstens umfasst: 30 Tage. Darueber ist es kein
# Fenster mehr, sondern "alles", und dafuer gibt es die Frage ohne Zeitangabe.
HOECHSTE_MINUTEN = 60 * 24 * 30


def _zahl(roh: Any) -> int | None:
    """Eine ganze Zahl aus einem Formularfeld, oder ``None`` bei leer und Unsinn.

    Leer und Unsinn fallen zusammen auf ``None``, und das ist hier richtig: Ein Feld,
    in dem ``abc`` steht, soll nicht als ``0`` gelesen werden - ``0`` ist eine gueltige
    Koordinate, und die Seite wuerde am Nullpunkt suchen, obwohl niemand das wollte.
    """
    text = str(roh if roh is not None else "").strip()
    if not text:
        return None
    try:
        return int(text)
    except ValueError:
        return None


def kennung_zu(spieler: str, bekannt: dict[str, str]) -> tuple[str, str]:
    """Aus der Eingabe eine Kennung machen: ``(kennung, klage)``.

    Eine Eingabe mit Bindestrichen und 36 Zeichen ist schon eine Kennung und wird
    durchgelassen - ein Moderator, der eine aus dem Protokoll kopiert, soll sie
    einsetzen koennen. Alles andere ist ein Name und wird ueber die umgekehrte
    Namenstafel aufgeloest.

    Die Umkehrung geschieht HIER und nicht in ``namen()``: Jene Tafel ist
    Kennung -> Name und wird von drei Seiten so benutzt. Zwei Namen koennen auf
    dieselbe Kennung zeigen (Umbenennung), darum gewinnt der zuletzt gesehene nicht -
    es wird der ERSTE Treffer genommen und bei Mehrdeutigkeit geklagt.
    """
    eingabe = str(spieler or "").strip()
    if not eingabe:
        return "", ""
    if len(eingabe) == 36 and eingabe.count("-") == 4:
        return eingabe.lower(), ""
    treffer = [kennung for kennung, name in bekannt.items()
               if name.lower() == eingabe.lower()]
    if not treffer:
        return "", ("Den Namen " + eingabe + " kennt dieser Server nicht - weder im"
                    " Zwischenspeicher noch in der Weiss-, Betreiber- oder Bannliste."
                    " Das heisst NICHT, dass er nichts angefasst hat: Das Blockbuch"
                    " fuehrt Kennungen, und eine Kennung ohne Namen findet diese"
                    " Suche nicht. Gib die Kennung ein, wenn du sie hast.")
    if len(treffer) > 1:
        return treffer[0], ("Zu " + eingabe + " kennt dieser Server "
                            + str(len(treffer)) + " Kennungen - gesucht wird nach der"
                            " ersten. Das passiert nach einer Umbenennung; wenn es die"
                            " falsche ist, gib die Kennung ein.")
    return treffer[0], ""


def _wort(roh: Any) -> str:
    return str(roh if roh is not None else "").strip()


def haken_an(roh: Any) -> bool:
    """Ob ein Kaestchen angehakt war.

    NICHT ``bool(roh)``: Jenes ist fuer jeden nichtleeren Text wahr, also auch
    fuer ``"0"`` und ``"nein"`` - eine URL, die den Haken abschalten SOLL,
    schaltete ihn ein. Ein Kaestchen schickt seinen ``value`` oder gar nichts;
    die vier anerkannten Worte sind die, die ein Mensch von Hand tippt.

    Die Regel steht HIER und nicht im Router: Dort erreicht sie keine Probe,
    ohne die halbe Anwendung aufzubauen.
    """
    return _wort(roh).lower() in {"1", "true", "on", "ja"}


def welten(server: Server) -> list[str]:
    """Die Welten, die im Blockbuch ueberhaupt vorkommen.

    Aus dem BUCH und nicht aus der ``config.yml``: Eine Welt, die seit einer Woche
    nicht mehr in der Datei steht, hat ihre Zeilen noch - und eine Auswahlliste, die
    sie weglaesst, macht die Zeilen unerreichbar.
    """
    zeilen = fdb.frage(server, "SELECT DISTINCT welt FROM blockbuch ORDER BY welt",
                       None)
    return [_wort(zeile.get("welt")) for zeile in zeilen if _wort(zeile.get("welt"))]


# Die Taten, die das Plugin kennt - die GESCHLOSSENE Liste aus ``Blocktat``,
# in der Reihenfolge jener Aufzaehlung. ACHT, und BENUTZEN gehoert dazu:
# Der erste Entwurf dieser Datei schrieb "bis zu sieben" und vergass es.
#
# NICHT GEFRAGT, anders als bei den Welten, und der Unterschied ist der INDEX:
# ``welt`` ist die fuehrende Spalte von ix_blockbuch_ort, ein DISTINCT darueber
# laeuft den Index ab. ``tat`` steht in KEINEM - ein SELECT DISTINCT tat liest
# die groesste Tabelle dieses Projekts ganz, und zwar bei JEDEM Aufruf der
# Seite, auch bei einem ohne Suche. Eine feste Liste kostet nichts und wird
# nur falsch, wenn das Plugin eine Tat dazubekommt - dann sagt es Tafel 31eh.
TATEN = ("setzen", "abbauen", "benutzen", "sprengen", "feuer", "wesen",
         "kolben", "fluessigkeit")


def taten() -> list[str]:
    """Die Taten zur Auswahl. Siehe die Begruendung an {@code TATEN}."""
    return list(TATEN)


def stand(server: Server, *, welt: str = "", x: Any = None, y: Any = None,
          z: Any = None, umkreis: Any = None, spieler: str = "", tat: str = "",
          minuten: Any = None, nur_abgewiesen: bool = False,
          jetzt: datetime | None = None, grenze: int = GRENZE) -> dict[str, Any]:
    """Alles, was die Seite braucht - in EINEM Aufruf und mit EINER Namensauflesung.

    Dieselbe Bauart wie ``freimarken_moderation_service.stand``: Die Namen werden
    einmal geholt und weitergegeben, denn ``namen()`` liest vier Dateien des Servers.

    Ein Lesefehler wird NICHT gefangen - er gehoert dem Router, der daraus eine
    Meldung auf der Seite macht. Eine halbe Antwort mit leeren Listen saehe aus wie
    "hier ist nichts passiert", und das ist die eine Auskunft, die diese Seite nie
    geben darf.

    Die Bedingungen werden mit UND verbunden und je Feld einzeln angehaengt. Keine
    davon ist Pflicht: Ohne jede Angabe kommen die neuesten Zeilen, und das ist die
    Frage, die es im Spiel nicht gibt.
    """
    bekannt = spieldaten.namen(server)
    klagen: list[str] = []

    bedingungen: list[str] = []
    werte: dict[str, Any] = {}

    gewelt = _wort(welt)
    if gewelt:
        bedingungen.append("welt = :welt")
        werte["welt"] = gewelt

    gex, gey, gez = _zahl(x), _zahl(y), _zahl(z)
    geumkreis = _zahl(umkreis) or 0
    if geumkreis < 0:
        geumkreis = 0
    if geumkreis > HOECHSTER_UMKREIS:
        klagen.append("Ein Umkreis von " + str(geumkreis) + " ist mehr als "
                      + str(HOECHSTER_UMKREIS) + " - gesucht wird mit "
                      + str(HOECHSTER_UMKREIS) + ".")
        geumkreis = HOECHSTER_UMKREIS
    # DER UMKREIS BRAUCHT EINEN ORT. Ohne x und z ist er keine Angabe, sondern ein
    # Missverstaendnis - und ein stilles Ignorieren liesse den Moderator glauben, er
    # habe eine Ortsfrage gestellt.
    if geumkreis and gex is None and gez is None:
        klagen.append("Ein Umkreis ohne X und Z sucht nirgends - gib eine Stelle dazu"
                      " an, oder lass den Umkreis weg.")
        geumkreis = 0
    for name, wert in (("x", gex), ("y", gey), ("z", gez)):
        if wert is None:
            continue
        # y bekommt NIE einen Umkreis: Eine Spanne ueber die Hoehe ist eine Saeule und
        # keine Flaeche, und der Rueckweg im Spiel rechnet genauso (Radius waagrecht,
        # Hoehe ganz).
        spanne = geumkreis if name in ("x", "z") else 0
        if spanne:
            bedingungen.append(name + " BETWEEN :" + name + "_von AND :" + name + "_bis")
            werte[name + "_von"] = wert - spanne
            werte[name + "_bis"] = wert + spanne
        else:
            bedingungen.append(name + " = :" + name)
            werte[name] = wert

    kennung, klage = kennung_zu(spieler, bekannt)
    if klage:
        klagen.append(klage)
    if kennung:
        bedingungen.append("spieler = :spieler")
        werte["spieler"] = kennung
    gefragter_name = _wort(spieler)
    # EIN NAME OHNE KENNUNG SUCHT NICHT. Ohne diesen Zweig faellt die Bedingung weg,
    # und die Seite zeigte die neuesten Zeilen ALLER Spieler unter der Ueberschrift
    # "Blockbuch von <name>" - die schlimmste Form einer falschen Auskunft.
    unaufloesbar = bool(gefragter_name) and not kennung

    getat = _wort(tat)
    if getat:
        bedingungen.append("tat = :tat")
        werte["tat"] = getat

    if nur_abgewiesen:
        bedingungen.append("gelungen = 0")

    geminuten = _zahl(minuten) or 0
    if geminuten < 0:
        geminuten = 0
    if geminuten > HOECHSTE_MINUTEN:
        klagen.append("Ein Fenster von " + str(geminuten) + " Minuten ist mehr als 30"
                      " Tage - gesucht wird ohne Zeitgrenze.")
        geminuten = 0
    # EIN FENSTER, WENN SONST NICHTS DEN INDEX TRAEGT. Die Begruendung steht an
    # VORGABE_FENSTER. Gesagt wird es auch - ein stilles Fenster waere ein
    # Ausschnitt, den niemand bestellt hat.
    traegt_index = bool(gewelt) or bool(kennung) or bool(geminuten)
    ohne_index = bool(getat) or bool(nur_abgewiesen)
    if ohne_index and not traegt_index:
        geminuten = VORGABE_FENSTER
        klagen.append("Diese Suche hat weder Welt noch Spieler noch Zeitfenster -"
                      " und Tat und Ausgang stehen in keinem Index. Gesucht wird"
                      " darum in den letzten " + str(VORGABE_FENSTER)
                      + " Minuten; gib eine Welt, einen Spieler oder ein eigenes"
                      " Fenster an, um weiter zurueckzugehen.")
    if geminuten:
        uhr = jetzt or datetime.now(timezone.utc)
        seit = (uhr - timedelta(minutes=geminuten)).replace(tzinfo=None)
        bedingungen.append("zeitpunkt >= :seit")
        werte["seit"] = seit

    zeilen: list[dict[str, Any]] = []
    abgeschnitten = False
    if not unaufloesbar:
        sql = "SELECT " + SPALTEN + " FROM blockbuch"
        if bedingungen:
            sql += " WHERE " + " AND ".join(bedingungen)
        # NACH id UND NICHT NUR NACH ZEIT: DATETIME(3) hat Millisekunden, und zwei
        # Zeilen desselben Augenblicks (eine Sprengung setzt Dutzende) haetten sonst
        # keine feste Reihenfolge - dieselbe Frage gaebe zweimal eine andere Liste.
        sql += " ORDER BY zeitpunkt DESC, id DESC LIMIT :grenze"
        # EINE ZEILE MEHR FRAGEN, als gezeigt wird: So steht fest, ob abgeschnitten
        # wurde, statt es an der Zahl zu raten. Genau bei 200 Treffern waere eine
        # Vermutung falsch.
        #
        # DIE ZAHL GEHT AN BEIDE STELLEN, und das ist keine Doppelung: ``frage``
        # holt mit ``fetchmany`` und hat ein EIGENES Vorgabemass (500). Ohne die
        # Weitergabe sind es zwei Zahlen, die auseinanderlaufen - bei einer Grenze
        # ueber 500 fragte das SQL mehr, als der Leser holt, und
        # ``abgeschnitten`` waere FALSCH: eine Liste, der Zeilen fehlen und die
        # sich fuer vollstaendig ausgibt. Genau der stille Deckel, gegen den diese
        # Mechanik gebaut ist.
        hoechstens = max(1, grenze) + 1
        werte["grenze"] = hoechstens
        roh = fdb.frage(server, sql, werte, grenze=hoechstens)
        abgeschnitten = len(roh) > grenze
        for zeile in roh[:grenze]:
            zeilen.append({
                "id": zeile.get("id"),
                "zeitpunkt": zeile.get("zeitpunkt"),
                "spieler": _wort(zeile.get("spieler")),
                "name": spieldaten.beschriftung(zeile.get("spieler"), bekannt),
                "welt": _wort(zeile.get("welt")),
                "x": zeile.get("x"),
                "y": zeile.get("y"),
                "z": zeile.get("z"),
                "tat": _wort(zeile.get("tat")),
                "gelungen": bool(zeile.get("gelungen")),
                "block": _wort(zeile.get("block")),
                # ZURUECKGENOMMEN GEHOERT IN DIE ZEILE, und das war die Luecke
                # des ersten Entwurfs: Diese Seite schickt den Moderator
                # ausdruecklich zum Rueckweg im Spiel - und konnte eine schon
                # zurueckgerollte Zeile nicht von einer stehenden
                # unterscheiden. Fuer das Plugin ist die Spalte tragend: der
                # Rueckweg fuehrt "AND zurueckgenommen = 0" als Riegel gegen
                # den zweiten Lauf.
                "zurueckgenommen": bool(zeile.get("zurueckgenommen")),
            })

    # WAR GAR KEINE SUCHE, dann auch keine Klage DARUEBER. Die Kappungen und das
    # Vorgabefenster beschreiben eine Abfrage, die bei einem unaufloesbaren Namen
    # nie lief; nebeneinander stuenden auf der Seite "gesucht wird in den letzten
    # 1440 Minuten" und "es wurde nicht gesucht".
    if unaufloesbar:
        klagen = [klage for klage in klagen if "kennt dieser Server nicht" in klage
                  or "Kennungen" in klage]

    return {
        "zeilen": zeilen,
        "grenze": grenze,
        "abgeschnitten": abgeschnitten,
        "klagen": klagen,
        "unaufloesbar": unaufloesbar,
        "welten": welten(server),
        "taten": taten(),
        # Die Frage kommt MIT zurueck, damit die Seite sie in ihren Feldern stehen
        # lassen kann: Ein Formular, das sich nach dem Suchen leert, zwingt zum
        # Neutippen und laedt zum Vertippen ein.
        "gefragt": {
            "welt": gewelt,
            "x": "" if gex is None else gex,
            "y": "" if gey is None else gey,
            "z": "" if gez is None else gez,
            # DER EINGEGEBENE WERT und nicht der gesuchte: Ein beklagter Umkreis
            # wurde im ersten Entwurf auf 0 gesetzt und verschwand damit aus dem
            # Feld - der Mensch sah seine Eingabe weg, ohne zu wissen, womit
            # gesucht wurde.
            "umkreis": _zahl(umkreis) or "",
            "spieler": gefragter_name,
            "tat": getat,
            "minuten": geminuten or "",
            "nur_abgewiesen": bool(nur_abgewiesen),
        },
        "gefiltert": bool(bedingungen),
    }


# ------------------------------------------------------------------ Rueckweg
# [12.12.2026, Entscheidung des Betreibers] Moderator sucht, nur ein Admin rollt zurueck.
# Der Manager rollt NICHT selbst zurueck, sondern sendet den Befehl des Plugins
# (RueckrollBefehle, Zweig "bei <welt> <x> <y> <z>") an die Konsole - durch
# process_service.send_console_command, wo ADMIN_UNTERZWEIGE die Stufe traegt. Rueckfrage
# (erst Vorschau, dann bestaetigen), Grenzen und Protokollzeile bleiben damit im Plugin.
AKTION_ZURUECK = "freimarken.blockbuch_zurueck"

# Ein Brigadier-Wort (StringArgumentType.word): nur diese Zeichen, kein Doppelpunkt.
_BRIGADIER_WORT = frozenset("0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ_.+-")


class RueckwegFehler(ValueError):
    """Eine Eingabe, die das Plugin nicht annaehme - der Text ist fuer den Betreiber."""


def _ganz(roh: Any, name: str) -> int:
    try:
        return int(_wort(roh))
    except ValueError:
        raise RueckwegFehler(name + " muss eine ganze Zahl sein.") from None


def rueckroll_befehl(*, welt: Any, x: Any, y: Any, z: Any, radius: Any, minuten: Any,
                     bestaetigen: bool = False, spieler: Any = "") -> str:
    """Die Konsolenzeile fuer ``/freimarken blockbuch zurueck`` - Vorschau oder Ausfuehrung.

    Die Welt kommt als KURZER Name: Die Seite fuehrt sie lang (``freimarken:altfurt``), der
    Befehl nimmt nur ein Brigadier-Wort, und ein Doppelpunkt braeche es ab. Die Grenzen
    von Radius und Minuten prueft das PLUGIN gegen seine Einstellungen - hier nur, was es
    gar nicht erst lesen koennte.
    """
    name = _wort(welt).split(":")[-1]
    if not name or any(zeichen not in _BRIGADIER_WORT for zeichen in name):
        raise RueckwegFehler("Bitte eine Welt aus der Liste waehlen.")
    zahlen = [str(_ganz(roh, feld)) for roh, feld in
              ((radius, "Der Radius"), (minuten, "Die Minutenzahl"),
               (x, "x"), (y, "y"), (z, "z"))]
    if int(zahlen[0]) <= 0 or int(zahlen[1]) <= 0:
        raise RueckwegFehler("Radius und Minuten muessen groesser als null sein.")
    befehl = ("freimarken blockbuch zurueck " + zahlen[0] + " " + zahlen[1] + " bei "
              + name + " " + " ".join(zahlen[2:]))
    if not bestaetigen:
        return befehl
    befehl += " bestaetigen"
    wer = _wort(spieler)
    if wer:
        if len(wer) > 36 or any(zeichen not in _BRIGADIER_WORT for zeichen in wer):
            raise RueckwegFehler("Ein Spielername oder eine Kennung hat keine Leerzeichen "
                                 "und hoechstens 36 Zeichen.")
        befehl += " " + wer
    return befehl
