"""Aus einem Mailtext zwei Fassungen: schlichter Text und gestaltetes HTML.

EINE QUELLE: Jede Mail steht einmal in ``app/assets/*_mails.yml``. Wenige Zeichen am Zeilenanfang
sagen, was eine Stelle ist; der schlichte Text behaelt sie als lesbaren Text, das HTML macht
daraus Tabelle, Kasten oder Knopf:

    ## Zwischenueberschrift
      Bezeichnung: Wert           (zwei Leerzeichen davor) eine Zeile der Tabelle
      ABCD-1234                   (zwei Leerzeichen davor, allein) der Code im Kasten
      /befehl ...                 (zwei Leerzeichen davor) zum Eintippen
      [Beschriftung] https://...  (zwei Leerzeichen davor) ein Knopf
    - Punkt einer Liste
    ~ Kleingedrucktes
    --                            danach der Fuss (Anschrift), Zeile fuer Zeile

FREMDER TEXT (Gruss, Namen) steht immer HINTER einer Bezeichnung, also nie am Zeilenanfang, und
wird maskiert: Er kann weder HTML noch einen Knopf erzeugen.

OHNE BILDER UND OHNE NACHGELADENES: Mailprogramme sperren fremde Bilder, Spamfilter werten sie, und
ein nachgeladenes Bild verriete, wann jemand liest. Tabellen und Stile am Element, weil viele
Mailprogramme nichts anderes koennen; der ``style``-Block im Kopf bringt nur den dunklen Modus und
schmale Geraete dazu.
"""
from __future__ import annotations

import re
from html import escape
from typing import NamedTuple

_ZEILE = re.compile(r"^  ([A-ZÄÖÜ§][^:\n]{1,28}):(?: +(.*))?$")
_KNOPF = re.compile(r"^  \[([^\]]{1,60})\] (https://[^\s\"<>]{4,300})$")
_KNOPF_OHNE_ZIEL = re.compile(r"^  \[[^\]]{1,60}\]\s*$")
_CODE = re.compile(r"^  ([A-Z0-9]{4,8}(?:-[A-Z0-9]{4}){0,5})$")
_BEFEHL = re.compile(r"^  (/[a-z][^\n]{1,80})$")


class Marke(NamedTuple):
    name: str
    kopf: str           # Grund des Kopfbands
    kopf_text: str
    oben: str           # schmaler Strich ueber dem Band
    unten: str          # und darunter
    grund: str
    flaeche: str
    text: str
    leise: str
    rand: str
    knopf: str
    knopf_text: str
    titelschrift: str
    # dunkel: Grund, Flaeche, Text, leise, Rand
    dunkel: tuple[str, str, str, str, str]


_SCHRIFT = "'Segoe UI', -apple-system, 'Helvetica Neue', Arial, sans-serif"
_FEST = "Consolas, 'SFMono-Regular', Menlo, 'Courier New', monospace"

# Farben aus spielerseite/statisch/css/seite.css.
FREIMARKEN = Marke(
    name="Die Freimarken", kopf="#333B40", kopf_text="#F4EFE4", oben="#8C3431", unten="#C6A15B",
    grund="#ECEEEC", flaeche="#FBFBF9", text="#252B2F", leise="#535D63", rand="#CDD3D1",
    knopf="#8C3431", knopf_text="#FFFCF6",
    titelschrift="'Palatino Linotype', Palatino, 'Book Antiqua', Georgia, serif",
    dunkel=("#1B2023", "#242B2F", "#ECE6DA", "#A7AFB3", "#3A4449"))
# Farben aus app/web/static/css/app.css.
MANAGER = Marke(
    name="MC Server Manager", kopf="#ffffff", kopf_text="#11263f", oben="#0f7f70",
    unten="#d6e1ec", grund="#f3f6fb", flaeche="#ffffff", text="#11263f", leise="#52667d",
    rand="#d6e1ec", knopf="#0b5f54", knopf_text="#ffffff", titelschrift=_SCHRIFT,
    dunkel=("#0c1420", "#172435", "#e6f0ff", "#9bb0c7", "#2c3d52"))


def _bloecke(quelle: str) -> list[tuple[str, object]]:
    """Die Quelle in Stuecke zerlegt: (Art, Inhalt)."""
    stuecke: list[tuple[str, object]] = []
    text, _, fuss = ("\n" + str(quelle or "").replace("\r", "") + "\n").partition("\n--\n")
    for gruppe in re.split(r"\n[ \t]*\n", text.strip("\n")):
        absatz: list[str] = []

        def schliesse() -> None:
            if absatz:
                art = "gruss" if absatz[0].startswith("Viele Grüße") else "absatz"
                stuecke.append((art, list(absatz)))
                absatz.clear()

        for zeile in gruppe.split("\n"):
            if not zeile.strip() or _KNOPF_OHNE_ZIEL.match(zeile):
                continue
            for muster, art in ((_KNOPF, "knopf"), (_CODE, "code"), (_BEFEHL, "befehl")):
                treffer = muster.match(zeile)
                if treffer:
                    schliesse()
                    stuecke.append((art, treffer.groups()))
                    break
            else:
                treffer = _ZEILE.match(zeile)
                if treffer:
                    schliesse()
                    if not stuecke or stuecke[-1][0] != "tabelle":
                        stuecke.append(("tabelle", []))
                    stuecke[-1][1].append((treffer.group(1), treffer.group(2) or ""))
                elif zeile.startswith("## "):
                    schliesse()
                    stuecke.append(("titel", zeile[3:].strip()))
                elif zeile.startswith("- "):
                    schliesse()
                    if not stuecke or stuecke[-1][0] != "liste":
                        stuecke.append(("liste", []))
                    stuecke[-1][1].append(zeile[2:].strip())
                elif zeile.startswith("~ "):
                    schliesse()
                    stuecke.append(("klein", zeile[2:].strip()))
                elif (not absatz and stuecke and stuecke[-1][0] in ("liste", "klein")
                      and zeile.startswith("  ")):
                    # Fortsetzung des letzten Punkts bzw. des Kleingedruckten.
                    art, bisher = stuecke[-1]
                    if art == "liste":
                        bisher[-1] += " " + zeile.strip()
                    else:
                        stuecke[-1] = (art, str(bisher) + " " + zeile.strip())
                else:
                    absatz.append(zeile.strip())
        schliesse()
        # Eine Leerzeile trennt auch Tabellen und Listen.
        stuecke.append(("ende", None))
    zeilen = [z.strip() for z in fuss.split("\n") if z.strip()]
    if zeilen:
        stuecke.append(("fuss", zeilen))
    return [s for s in stuecke if s[0] != "ende"]


def klartext(quelle: str) -> str:
    """Die Fassung ohne Gestaltung: die Quelle ohne die Zeichen, die nur das HTML braucht."""
    zeilen = []
    klein = False
    for zeile in str(quelle or "").replace("\r", "").split("\n"):
        if _KNOPF_OHNE_ZIEL.match(zeile):
            continue
        if zeile.startswith("## "):
            zeile = zeile[3:]
        elif zeile.startswith("~ "):
            zeile = zeile[2:]
            klein = True
        elif klein and zeile.startswith("  ") and not _ZEILE.match(zeile):
            zeile = zeile[2:]
        else:
            klein = False
            zeile = _KNOPF.sub(r"  \1:\n  \2", zeile)
        zeilen.append(zeile)
    # Eine entfallene Zeile (leerer Platzhalter) laesst sonst zwei Leerzeilen zurueck.
    return re.sub(r"\n{3,}", "\n\n", "\n".join(zeilen)).strip("\n") + "\n"


def _woertlich(text: str) -> list[tuple[str, object]]:
    """Absaetze mit ihren Zeilenenden, ohne ein Zeichen zu deuten."""
    gruppen = re.split(r"\n[ \t]*\n", str(text or "").replace("\r", "").strip())
    return [("zeilen", g.split("\n")) for g in gruppen if g.strip()]


def html(quelle: str, titel: str, marke: Marke = FREIMARKEN, *, woertlich: bool = False) -> str:
    """Die gestaltete Fassung. ``titel`` ist die Ueberschrift, meist kuerzer als der Betreff.
    ``woertlich``: Der Text stammt nicht aus einer Mailtafel, seine Zeichen bedeuten nichts."""
    m = marke
    teile: list[str] = []
    vorschau = ""
    for art, inhalt in (_woertlich(quelle) if woertlich else _bloecke(quelle)):
        if art == "absatz":
            text = " ".join(inhalt)
            if not vorschau and not re.fullmatch(r"Hallo[^.!?]{0,60},", text):
                vorschau = text
            teile.append(_p(m, escape(text)))
        elif art == "zeilen":
            vorschau = vorschau or " ".join(inhalt)
            teile.append(_p(m, "<br>".join(escape(z) for z in inhalt)))
        elif art == "gruss":
            teile.append(_p(m, "<br>".join(escape(z) for z in inhalt), oben=8))
        elif art == "titel":
            teile.append(f'<h2 class="t" style="margin:28px 0 8px;font-family:{m.titelschrift};'
                         f'font-size:19px;line-height:1.3;font-weight:bold;color:{m.text}">'
                         f'{escape(inhalt)}</h2>')
        elif art == "klein":
            teile.append(f'<p class="l" style="margin:0 0 16px;font-size:14px;line-height:1.5;'
                         f'color:{m.leise}">{escape(inhalt)}</p>')
        elif art == "liste":
            punkte = "".join(f'<li style="margin:0 0 8px">{escape(p)}</li>' for p in inhalt)
            teile.append(f'<ul class="t" style="margin:0 0 16px;padding:0 0 0 20px;font-size:15px;'
                         f'line-height:1.5;color:{m.text}">{punkte}</ul>')
        elif art == "tabelle":
            teile.append(_tabelle(m, inhalt))
        elif art == "code":
            code = str(inhalt[0])
            kurz = len(code) <= 8
            groesse, sperrung = (32, 6) if kurz else (22, 1)
            teile.append(
                f'<table role="presentation" width="100%" cellpadding="0" cellspacing="0" '
                f'border="0" style="margin:8px 0 24px"><tr>'
                f'<td class="k t{"" if kurz else " z"}" align="center" style="padding:20px 8px;border:2px solid {m.kopf if m is FREIMARKEN else m.oben};'
                f'background:{m.flaeche};font-family:{_FEST};font-size:{groesse}px;'
                f'line-height:1.3;font-weight:bold;letter-spacing:{sperrung}px;color:{m.text}">'
                f'{escape(code)}</td></tr></table>')
        elif art == "befehl":
            teile.append(f'<p class="b t" style="margin:0 0 16px;padding:10px 12px;'
                         f'background:{m.grund};font-family:{_FEST};font-size:15px;line-height:1.5;'
                         f'word-break:break-word;color:{m.text}">{escape(str(inhalt[0]))}</p>')
        elif art == "knopf":
            wort, ziel = inhalt
            teile.append(
                f'<table role="presentation" cellpadding="0" cellspacing="0" border="0" '
                f'style="margin:8px 0 24px"><tr><td style="background:{m.knopf};'
                f'border-radius:6px"><a href="{escape(ziel, quote=True)}" '
                f'style="display:inline-block;padding:13px 22px;font-size:16px;font-weight:bold;'
                f'color:{m.knopf_text};text-decoration:none">{escape(wort)}</a></td></tr></table>')
        elif art == "fuss":
            teile.append(
                f'<p class="l r" style="margin:28px 0 0;padding:16px 0 0;'
                f'border-top:1px solid {m.rand};font-size:13px;line-height:1.6;color:{m.leise}">'
                + "<br>".join(escape(z) for z in inhalt) + "</p>")
    d = m.dunkel
    return (
        f'<!DOCTYPE html>\n<html lang="de"><head><meta charset="utf-8">'
        f'<meta name="viewport" content="width=device-width, initial-scale=1">'
        f'<meta name="color-scheme" content="light dark">'
        f'<meta name="supported-color-schemes" content="light dark">'
        f'<title>{escape(titel)}</title><style>'
        f':root{{color-scheme:light dark}}'
        f'@media (max-width:480px){{.i{{padding:24px 20px 28px!important}}'
        f'.kopf{{padding:16px 20px!important}}}}'
        f'@media (max-width:350px){{.z{{font-size:17px!important}}}}'
        f'@media (prefers-color-scheme:dark){{.g{{background:{d[0]}!important}}'
        f'.f,.k{{background:{d[1]}!important}}.b{{background:{d[0]}!important}}'
        f'.t{{color:{d[2]}!important}}.l{{color:{d[3]}!important}}'
        f'.r{{border-color:{d[4]}!important}}.o{{border-bottom-color:{d[4]}!important}}'
        f'.k{{border-color:{m.unten if m is FREIMARKEN else m.oben}!important}}}}'
        f'</style></head>\n'
        f'<body class="g" style="margin:0;padding:0;background:{m.grund};font-family:{_SCHRIFT}">'
        f'<div style="display:none;max-height:0;overflow:hidden">{escape(vorschau[:140])}</div>\n'
        f'<table class="g" role="presentation" width="100%" cellpadding="0" cellspacing="0" '
        f'border="0" style="background:{m.grund}"><tr><td align="center" '
        f'style="padding:24px 8px">\n'
        # Outlook am PC kennt max-width nicht und zoege die Mail auf Fensterbreite.
        f'<!--[if mso]><table role="presentation" width="580" cellpadding="0" cellspacing="0" '
        f'border="0"><tr><td><![endif]-->\n'
        f'<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" '
        f'style="max-width:580px;text-align:left">'
        f'<tr><td class="kopf{"" if m is FREIMARKEN else " f t o"}" style="padding:16px 32px;background:{m.kopf};'
        f'border-top:4px solid {m.oben};border-bottom:2px solid {m.unten};'
        f'font-family:{m.titelschrift};font-size:20px;line-height:1.3;'
        f'color:{m.kopf_text}">{escape(m.name)}</td></tr>\n'
        f'<tr><td class="f i" style="padding:28px 32px 32px;background:{m.flaeche};'
        f'word-break:break-word">'
        f'<h1 class="t" style="margin:0 0 16px;font-family:{m.titelschrift};font-size:26px;'
        f'line-height:1.25;font-weight:bold;color:{m.text}">{escape(titel)}</h1>\n'
        + "\n".join(teile) + "\n</td></tr></table>\n<!--[if mso]></td></tr></table><![endif]-->\n"
        "</td></tr></table></body></html>\n")


def _p(m: Marke, inhalt: str, *, oben: int = 0) -> str:
    return (f'<p class="t" style="margin:{oben}px 0 16px;font-size:16px;line-height:1.55;'
            f'color:{m.text}">{inhalt}</p>')


def _tabelle(m: Marke, zeilen: list[tuple[str, str]]) -> str:
    """Bezeichnung und Wert - eine echte Tabelle, die ein Vorleseprogramm als solche liest."""
    raus = []
    for name, wert in zeilen:
        raus.append(
            f'<tr><th class="l r" scope="row" align="left" valign="top" width="34%" '
            f'style="padding:10px 12px 10px 0;border-bottom:1px solid {m.rand};font-size:14px;'
            f'line-height:1.5;font-weight:normal;word-break:normal;color:{m.leise}">'
            f'{escape(name)}</th>'
            f'<td class="t r" valign="top" style="padding:10px 0;border-bottom:1px solid {m.rand};'
            f'font-size:15px;line-height:1.5;word-break:break-word;color:{m.text}">'
            f'{escape(wert) or "–"}</td></tr>')
    return (f'<table width="100%" cellpadding="0" cellspacing="0" border="0" '
            f'style="margin:0 0 24px;border-top:1px solid {m.rand}" class="r">'
            + "".join(raus) + "</table>")
