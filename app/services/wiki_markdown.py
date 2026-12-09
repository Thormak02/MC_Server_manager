"""Ein kleiner, SICHERER Markdown-Darsteller fuer das Team-Wiki.

ZUSAGE: Aus Wiki-Text wird nie rohes HTML. Jeder Text geht durch html.escape, BEVOR
eine Auszeichnung entsteht; die einzigen Tags im Ergebnis setzt dieser Darsteller selbst.
Ein Link-Ziel kommt nur durch, wenn es auf der Weissliste steht (http, https, ein Pfad
auf diesem Manager, ein Anker oder ein Wiki-Verweis [[slug]]) - so faellt
"javascript:", "data:", "//fremd" und jeder Ausbruch aus dem Attribut weg.

Zweite Zusage: Er friert nicht ein. Jedes Muster laeuft vom Startzeichen nur bis zum
naechsten Trenner (Backtick, Stern, Klammer) oder bis zu einer festen Laenge; eine lange
Zeile kostet linear und nicht quadratisch.

Was er kann (bewusst wenig): Ueberschriften # bis ####, Absaetze, Listen (- * 1.),
Zitate (>), Trennlinie (---), Codebloecke (```), Tabellen (| a | b |), **fett**,
*kursiv*, `code`, [Text](ziel) und [[slug]] bzw. [[slug|Text]].
"""
from __future__ import annotations

import html
import re

# Text und Ziel enthalten keine oeffnende Klammer: so endet der Lauf ab einem "[" am
# naechsten "[" bzw. "(" - "[[[[..." oder "[a]([a](..." kosten je Zeichen fast nichts.
_INLINE = re.compile(
    r"(`[^`\n]{1,2000}`)"                                     # 1 Code
    r"|(\[\[([a-z0-9-]{1,80})(?:\|([^\[\]\n]{1,160}))?\]\])"  # 2 Wiki-Verweis (3 slug, 4 Text)
    r"|(\[([^\[\]\n]{1,200})\]\(([^()\[\]\s]{1,500})\))"     # 5 Link (6 Text, 7 Ziel)
)
_FETT = re.compile(r"\*\*([^*\n]{1,2000})\*\*")
_KURSIV = re.compile(r"\*([^*\n]{1,2000})\*")

# Zeilenmuster: KEIN Muster hat zwei Leerraum-Quantoren, zwischen denen nur Optionales
# steht - das liefe bei langem Leerraum quadratisch bis kubisch (ReDoS, friert mit dem
# GIL den ganzen Manager ein). Was hinten abzuschneiden ist (schliessende #, Leerraum),
# erledigt Python mit strip(); die Trennzeile prueft _ist_trennzeile je Zelle.
_UEBERSCHRIFT = re.compile(r"^(#{1,4})[ \t]+(.*)$")
_UL = re.compile(r"^\s{0,3}[-*+]\s+(.*)$")
_OL = re.compile(r"^\s{0,3}\d{1,4}[.)]\s+(.*)$")
_ZITAT = re.compile(r"^\s{0,3}>\s?(.*)$")
_LINIE = re.compile(r"^\s{0,3}(-{3,}|\*{3,})$")
_ZAUN = re.compile(r"^\s{0,3}```")
_TABELLE = re.compile(r"^\s{0,3}\|")
_TRENNZELLE = re.compile(r":?-+:?")


def sicheres_ziel(ziel: str) -> str | None:
    """Das Link-Ziel, wenn es auf der Weissliste steht - sonst None."""
    ziel = (ziel or "").strip()
    if not ziel or any(ord(z) < 32 for z in ziel) or "\\" in ziel:
        return None
    klein = ziel.lower()
    if klein.startswith(("http://", "https://")):
        return ziel
    if ziel.startswith("/") and not ziel.startswith("//"):
        return ziel
    if ziel.startswith("#"):
        return ziel
    return None


def _betonung(text: str) -> str:
    """Fett und kursiv auf BEREITS ESCAPTEM Text (escape laesst * stehen)."""
    text = _FETT.sub(r"<strong>\1</strong>", text)
    return _KURSIV.sub(r"<em>\1</em>", text)


def inline(roh: str) -> str:
    teile: list[str] = []
    pos = 0
    for treffer in _INLINE.finditer(roh):
        teile.append(_betonung(html.escape(roh[pos:treffer.start()])))
        pos = treffer.end()
        if treffer.group(1):
            teile.append("<code>" + html.escape(treffer.group(1)[1:-1]) + "</code>")
        elif treffer.group(2):
            slug = treffer.group(3)
            text = treffer.group(4) or slug
            teile.append('<a href="/wiki/seite/' + slug + '">' + html.escape(text) + "</a>")
        else:
            text, ziel = treffer.group(6), sicheres_ziel(treffer.group(7))
            if ziel is None:
                # Unsicheres Ziel: nur der Text bleibt stehen, als Text.
                teile.append(html.escape(text))
                continue
            extern = ziel.lower().startswith(("http://", "https://"))
            zusatz = ' rel="noopener noreferrer" target="_blank"' if extern else ""
            teile.append('<a href="' + html.escape(ziel, quote=True) + '"' + zusatz + ">"
                         + _betonung(html.escape(text)) + "</a>")
    teile.append(_betonung(html.escape(roh[pos:])))
    return "".join(teile)


def _ueberschrift_text(roh: str) -> str:
    """Der Text einer Ueberschrift ohne schliessende # (nur nach Leerraum, wie
    CommonMark: "C#" bleibt "C#") und ohne Leerraum an den Enden."""
    text = roh.strip()
    ohne = text.rstrip("#")
    if ohne != text and (not ohne or ohne[-1] in " \t"):
        text = ohne.rstrip()
    return text


def _ist_trennzeile(zeile: str) -> bool:
    """| --- | :-: | - jede Zelle nur Striche mit optionalem Doppelpunkt an den Enden."""
    zellen = _zellen(zeile)
    return bool(zellen) and all(_TRENNZELLE.fullmatch(z) for z in zellen)


def _zellen(zeile: str) -> list[str]:
    zeile = zeile.strip()
    if zeile.startswith("|"):
        zeile = zeile[1:]
    if zeile.endswith("|"):
        zeile = zeile[:-1]
    return [z.strip() for z in zeile.split("|")]


def rendern(text: str) -> str:
    """Markdown -> HTML-Schnipsel. Sicher fuer |safe im Template."""
    zeilen = (text or "").replace("\r\n", "\n").replace("\r", "\n").split("\n")
    aus: list[str] = []
    absatz: list[str] = []
    i = 0
    n = len(zeilen)

    def absatz_schliessen() -> None:
        if absatz:
            aus.append("<p>" + "<br>".join(inline(z) for z in absatz) + "</p>")
            absatz.clear()

    while i < n:
        zeile = zeilen[i]
        if not zeile.strip():
            absatz_schliessen()
            i += 1
            continue
        if _ZAUN.match(zeile):
            absatz_schliessen()
            i += 1
            code: list[str] = []
            while i < n and not _ZAUN.match(zeilen[i]):
                code.append(zeilen[i])
                i += 1
            i += 1  # schliessender Zaun (oder Ende)
            aus.append("<pre><code>" + html.escape("\n".join(code)) + "</code></pre>")
            continue
        m = _UEBERSCHRIFT.match(zeile)
        kopftext = _ueberschrift_text(m.group(2)) if m else ""
        if kopftext:
            absatz_schliessen()
            stufe = len(m.group(1)) + 1  # h1 ist der Seitentitel
            aus.append(f"<h{stufe}>" + inline(kopftext) + f"</h{stufe}>")
            i += 1
            continue
        if _LINIE.match(zeile.rstrip()):
            absatz_schliessen()
            aus.append("<hr>")
            i += 1
            continue
        if _UL.match(zeile) or _OL.match(zeile):
            absatz_schliessen()
            geordnet = bool(_OL.match(zeile)) and not _UL.match(zeile)
            muster = _OL if geordnet else _UL
            punkte: list[str] = []
            while i < n and muster.match(zeilen[i]):
                punkte.append("<li>" + inline(muster.match(zeilen[i]).group(1)) + "</li>")
                i += 1
            tag = "ol" if geordnet else "ul"
            aus.append(f"<{tag}>" + "".join(punkte) + f"</{tag}>")
            continue
        if _ZITAT.match(zeile):
            absatz_schliessen()
            stuecke: list[str] = []
            while i < n and _ZITAT.match(zeilen[i]):
                stuecke.append(inline(_ZITAT.match(zeilen[i]).group(1)))
                i += 1
            aus.append("<blockquote>" + "<br>".join(stuecke) + "</blockquote>")
            continue
        if _TABELLE.match(zeile):
            absatz_schliessen()
            reihen: list[str] = []
            while i < n and _TABELLE.match(zeilen[i]):
                reihen.append(zeilen[i])
                i += 1
            kopf: list[str] | None = None
            if len(reihen) >= 2 and _ist_trennzeile(reihen[1]):
                kopf = _zellen(reihen[0])
                reihen = reihen[2:]
            teile = ["<table>"]
            if kopf is not None:
                teile.append("<thead><tr>" + "".join(
                    "<th>" + inline(z) + "</th>" for z in kopf) + "</tr></thead>")
            teile.append("<tbody>")
            for reihe in reihen:
                teile.append("<tr>" + "".join(
                    "<td>" + inline(z) + "</td>" for z in _zellen(reihe)) + "</tr>")
            teile.append("</tbody></table>")
            aus.append("".join(teile))
            continue
        absatz.append(zeile)
        i += 1
    absatz_schliessen()
    return "\n".join(aus)


def klartext(text: str) -> str:
    """Der Text ohne die gaengigsten Markdown-Zeichen - fuer Suchausschnitte."""
    return re.sub(r"[`*#>|\[\]]", "", text or "")
