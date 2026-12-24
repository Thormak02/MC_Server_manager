"""Befehle, die Rechte vergeben oder Zugangssperren aufheben, duerfen nur Admins senden.

`op`, `deop`, `pardon` und `whitelist off` sind keine Steuerung eines Servers, sondern
eine Entscheidung darueber, WER auf ihm etwas darf. Ein Moderator darf den Server starten
und stoppen, aber nicht bestimmen, wer Operator wird oder wer nach einem Bann wieder
hereinkommt.

Geprueft wird in ``process_service.send_console_command``, also an der Stelle, durch die
JEDER Weg laeuft: die Konsolenseite, der Zeitplan und der KI-Agent. Haette ich die Regel
nur im Agenten eingebaut, waere die Konsolenseite der Weg daran vorbei gewesen.
"""
import re
from datetime import datetime, timezone
from pathlib import Path

import pytest


@pytest.mark.parametrize("befehl", [
    "op Thormak02",
    "/op Thormak02",
    "minecraft:op Thormak02",          # Namensraum-Praefix wirkt auf Paper
    "OP Thormak02",                    # Gross-/Kleinschreibung
    "deop Thormak02",
    "pardon Thormak02",
    "pardon-ip 203.0.113.7",           # dieselbe Tat fuer IP-Sperren
    "whitelist off",
    "/whitelist off",
    "execute as @a at @s run op Thormak02",   # ueber execute versteckt
])
def test_rechtevergebende_befehle_brauchen_admin(befehl):
    from app.services.process_service import braucht_admin

    assert braucht_admin(befehl), f"{befehl!r} muesste Admin verlangen"


@pytest.mark.parametrize("befehl", [
    "save-all",
    "stop",
    "whitelist add Thormak02",
    "whitelist on",
    "whitelist list",
    "whitelist reload",
    "kick Thormak02 Pause",
    "ban Thormak02 Grund",
    "time set day",
    "say hallo op leute",              # das Wort in einer Nachricht ist kein Befehl
    "tell Thormak02 pardon mir",
    "",
])
def test_normale_befehle_bleiben_moderatorenarbeit(befehl):
    """Ueberzusperren waere auch ein Fehler: ein Moderator muss arbeiten koennen."""
    from app.services.process_service import braucht_admin

    assert not braucht_admin(befehl), f"{befehl!r} wurde faelschlich gesperrt"


def _nutzer(db, rolle, name):
    from app.core.security import hash_password
    from app.models.user import User

    person = User(username=name, password_hash=hash_password("Egal12345!"),
                  role=rolle, is_active=True)
    db.add(person)
    db.commit()
    db.refresh(person)
    return person


def _server(db, tmp_path, *, slug, port):
    from app.models.server import Server

    basis = tmp_path / slug
    basis.mkdir(parents=True, exist_ok=True)
    (basis / "server.properties").write_text(
        f"level-name=world\nserver-port={port}\n", encoding="utf-8")
    server = Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                    base_path=str(basis), port=port, status="running",
                    start_mode="command", start_command="java -jar server.jar")
    db.add(server)
    db.commit()
    db.refresh(server)
    return server


def test_moderator_wird_abgewiesen_bevor_etwas_gesendet_wird(client, tmp_path):
    """Der Befehl darf den Serverprozess nicht erreichen. Der Test laeuft ohne laufenden
    Prozess: kaeme die Absage ERST danach, waere die Meldung "Server ist nicht aktiv" -
    die Pruefung muss also vorher greifen."""
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-konsole")
        server = _server(db, tmp_path, slug="konsole-mod", port=25801)

        ok, meldung = send_console_command(db, server, "op Thormak02", person.id)

    assert ok is False
    assert "Admin-Rechte" in meldung
    assert "nicht aktiv" not in meldung, "Die Absage kam erst beim Senden"


def test_abweisung_wird_protokolliert(client, tmp_path):
    """Ein Versuch, Rechte zu vergeben, gehoert ins Protokoll - auch der gescheiterte."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-protokoll")
        server = _server(db, tmp_path, slug="konsole-prot", port=25802)
        send_console_command(db, server, "whitelist off", person.id)

        eintraege = list(db.scalars(select(AuditLog).where(
            AuditLog.action == "server.console_command_denied")))

    assert len(eintraege) == 1
    assert "whitelist off" in (eintraege[0].details or "")


def test_admin_darf_und_scheitert_erst_am_prozess(client, tmp_path):
    """Fuer einen Admin greift die Sperre nicht - er landet an der normalen Pruefung,
    ob der Server ueberhaupt laeuft."""
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        for rolle, name, port in (("admin", "admin-konsole", 25803),
                                  ("super_admin", "super-konsole", 25804)):
            person = _nutzer(db, rolle, name)
            server = _server(db, tmp_path, slug=f"konsole-{rolle}", port=port)

            ok, meldung = send_console_command(db, server, "op Thormak02", person.id)

            assert ok is False
            assert "Admin-Rechte" not in meldung, f"{rolle} wurde gesperrt"
            assert "nicht aktiv" in meldung


def test_manager_selbst_wird_nicht_gesperrt(client, tmp_path):
    """Zeitplan und Automatik senden ohne Nutzer (user_id None) - die duerfen."""
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="konsole-system", port=25805)

        ok, meldung = send_console_command(db, server, "whitelist off", None)

    assert ok is False
    assert "Admin-Rechte" not in meldung
    assert "nicht aktiv" in meldung


# ------------------------------------------------- Der Agent sagt es vorher

def test_agent_legt_moderator_den_befehl_nicht_zur_bestaetigung_vor(client, tmp_path):
    """Ein Vorschlag, der bei der Bestaetigung scheitert, ist eine Zumutung - der
    Assistent soll gleich sagen, dass es nicht geht, und warum."""
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-agent")
        server = _server(db, tmp_path, slug="agent-mod", port=25806)
        db.add(ServerPermission(user_id=person.id, server_id=server.id,
                                can_view=True, can_manage=True))
        db.commit()

        vorschlag = aas._baue_vorschlag(db, person, {
            "name": "konsolenbefehl", "id": "tu_1",
            "eingabe": {"server_id": server.id, "befehl": "op Thormak02"}})

    assert vorschlag["moeglich"] is False
    assert "Admin-Rechte" in vorschlag["hindernis"]


def test_agent_legt_admin_den_befehl_vor(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, "super_admin", "super-agent")
        server = _server(db, tmp_path, slug="agent-super", port=25807)

        vorschlag = aas._baue_vorschlag(db, person, {
            "name": "konsolenbefehl", "id": "tu_1",
            "eingabe": {"server_id": server.id, "befehl": "op Thormak02"}})

    assert vorschlag["moeglich"] is True
    assert "op Thormak02" in vorschlag["beschreibung"]


def test_agent_fuehrt_fuer_moderator_nicht_aus(client, tmp_path):
    """Auch wenn der Vorschlag im Browser manipuliert wird."""
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-agent-exec")
        server = _server(db, tmp_path, slug="agent-mod-exec", port=25808)
        db.add(ServerPermission(user_id=person.id, server_id=server.id,
                                can_view=True, can_manage=True))
        db.commit()

        with pytest.raises(aas.AgentFehler, match="Admin-Rechte"):
            aas.fuehre_aus(db, user=person, werkzeug_name="konsolenbefehl",
                           parameter={"server_id": server.id, "befehl": "deop X"})


def test_agent_erlaubt_moderatoren_normale_befehle(client, tmp_path):
    """Die Sperre darf die uebrige Arbeit nicht behindern."""
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-normal")
        server = _server(db, tmp_path, slug="agent-normal", port=25809)
        db.add(ServerPermission(user_id=person.id, server_id=server.id,
                                can_view=True, can_manage=True))
        db.commit()

        vorschlag = aas._baue_vorschlag(db, person, {
            "name": "konsolenbefehl", "id": "tu_1",
            "eingabe": {"server_id": server.id, "befehl": "save-all"}})

    assert vorschlag["moeglich"] is True


# ------------------------------------------ Geld und Besitz: auch kein Admin

@pytest.mark.parametrize("befehl", [
    "freimarken geld Thormak02 50000",
    "/freimarken geld Thormak02 -50000",
    "FREIMARKEN GELD Thormak02 1",              # Gross-/Kleinschreibung
    "minecraft:freimarken geld Thormak02 1",    # Namensraum-Praefix
    "fm geld Thormak02 1",                      # DAS KUERZEL - sonst ist die Regel offen
    "/fm geld Thormak02 1",
    # GOLDGELD [23.11.2026]: derselbe Zweig in der groben Waehrung. Eine Goldmark ist
    # achthundert Mark - ein Loch hier ist kein kleineres als bei "geld", sondern ein
    # achthundertmal groesseres. Darum alle drei Wege: Befehl, Kuerzel, execute.
    "freimarken goldgeld Thormak02 1",
    "fm goldgeld Thormak02 1",
    "execute as @a run freimarken goldgeld Thormak02 1",
    "freimarken besitz uebertragen 3 4 Thormak02",
    "freimarken besitz freigeben 3 4 bestaetigen",
    "fm besitz uebertragen 3 4 Thormak02",
    "execute as @a run freimarken geld Thormak02 1",   # ueber execute versteckt
    # TEAM [26.11.2026]: "team gib <sich> verwalter" gibt einem Admin ohne
    # Super-Admin-Rolle die Rechte der Verwalterrolle - darunter freimarken.besitz,
    # also genau die Vollmacht, die der Zweig "besitz" hier schuetzt. IM SPIEL
    # traegt derselbe Weg zwei Riegel; an der Konsole traegt er keinen.
    # /team ist eine EIGENE Wurzel (TeamBefehle.ARGUMENT). Bis zum 29.11.2026 stand
    # hier "freimarken team gib ..." - eine Zeile, auf die Paper "Unknown command"
    # antwortet; die echten Formen unten gingen frei an die Konsole.
    "team gib X verwalter",
    "/team nimm X verwalter",
    "freimarken:team gib X verwalter",            # Namensraum des Plugins
    "return run team gib X verwalter",
    "execute as @a run team gib X verwalter",
    # FREISCHALTUNG [29.11.2026]: der Weg des Shops bucht Goldmark oder legt einen
    # einloesbaren Gutschein an. Befehl, Kuerzel und execute - wie bei goldgeld.
    "freimarken freischaltung gold FM-ABCDEFGH aaaaaaaa-1111-4111-8111-111111111111 10",
    "fm freischaltung gutschein FM-ABCDEFGH " + "ab" * 32 + " 25",
    "execute as @a run freimarken freischaltung gold FM-ABCDEFGH X 1",
    "freimarken freischaltung",
    # GESCHENK [24.12.2026]: die Nachricht zum Shop-Kauf nennt einen Absender.
    "freimarken geschenk FM-ABCDEFGH aaaaaaaa-1111-4111-8111-111111111111 MQ",
    "fm geschenk FM-ABCDEFGH X MQ",
    "execute as @a run freimarken geschenk FM-ABCDEFGH X MQ",
    # RETURN RUN [29.11.2026]: der zweite Weiterleiter neben execute. "return run"
    # (Vanilla seit 1.20.3) fuehrt den Befehl dahinter mit derselben Quelle aus - an
    # der Konsole also als Konsole. Bis dahin kam jede dieser Zeilen frei durch.
    "return run freimarken freischaltung gold FM-ABCDEFGH X 1",
    "return run freimarken goldgeld X 1",
    "return run fm goldgeld X 1",                        # mit dem Kuerzel
    "minecraft:return run freimarken geld X 1",          # mit Namensraum
    "/return run team nimm X verwalter",
    "return run execute as @a run freimarken besitz uebertragen 3 4 X",   # verschachtelt
    "execute as @a run return run fm freischaltung gutschein FM-ABCDEFGH x 1",
])
def test_geld_und_besitz_brauchen_super_admin(befehl):
    """Plan 12a.4 stellt Geld- und Besitzkorrekturen auf Super-Admin.

    Gefragt wird nach der STUFE und nicht nur danach, ob eine Sperre greift: Stuende hier
    nur ``braucht_admin(befehl)``, waere die Probe auch gruen, wenn der Befehl in
    RECHTE_BEFEHLE gelandet waere - und dann duerfte ein Admin ihn senden.
    """
    from app.services.process_service import STUFE_SUPER_ADMIN, stufe_fuer_befehl

    stufe, grund = stufe_fuer_befehl(befehl)
    assert stufe == STUFE_SUPER_ADMIN, f"{befehl!r} muesste Super-Admin verlangen"
    assert "Super-Admin" in grund, "der Grund muss die Stufe nennen"


@pytest.mark.parametrize("befehl", [
    "freimarken welt",
    "freimarken neuladen",
    "freimarken preis 3",
    "freimarken parzelle 3 4",
    "freimarken spielzeit Thormak02",
    "fm welt",
    "geld Thormak02 1",            # ohne den Befehlsbaum davor ist es kein Zweig
    "goldgeld Thormak02 1",        # dasselbe fuer die Goldmark
    "freimarken goldpreis 3",      # faengt ein "sperre alles mit gold darin"
    "freimarken teamliste",        # faengt ein "sperre alles mit team darin"
    "say freimarken team gib mir alles",   # und in einer Chatnachricht
    "besitz uebertragen 3 4 Anna",
    "say freimarken geld ist toll",
    "freischaltung gold FM-ABCDEFGH X 1",   # ohne den Befehlsbaum kein Zweig
    "say freimarken freischaltung gold",     # in einer Chatnachricht
    "freimarken freischaltungen",            # faengt ein "alles, was so anfaengt"
    # /team ZEIGT ohne gib und nimm nur - und das Vanilla-/team kennt beide Woerter
    # nicht. Ohne diese Richtung waere ein "sperre die ganze Wurzel team" gruen, und
    # kein Moderator koennte mehr ein Scoreboard-Team anlegen.
    "team",
    "team zeigen X",
    "team rollen",
    "minecraft:team add rot",
    "team join rot Anna",
])
def test_die_anderen_freimarken_zweige_bleiben_frei(befehl):
    """Ueberzusperren waere auch ein Fehler.

    ``/freimarken welt`` und ``neuladen`` sind Verwaltung und gehen jeden an, der den
    Server steuern darf. Ohne diese Richtung waere ein "sperre alles, was mit freimarken
    anfaengt" ebenfalls gruen.
    """
    from app.services.process_service import stufe_fuer_befehl

    stufe, _ = stufe_fuer_befehl(befehl)
    assert stufe == "", f"{befehl!r} wurde faelschlich gesperrt"


def test_jeder_super_admin_zweig_nennt_seinen_eigenen_grund():
    """Die Absage muss die RICHTIGE Sache nennen.

    Der Grund stand bis zum 26.11.2026 fest formuliert als "aendert Geld oder
    Besitz eines Spielers" - fuer jeden Zweig derselbe. Mit "team" wurde er
    falsch: Eine Absage, die den falschen Grund nennt, schickt den Betreiber an
    die falsche Stelle, und das ist schlimmer als eine knappe Absage.

    Gefragt wird ueber die LISTE und nicht mit vier abgeschriebenen Saetzen:
    Ein fuenfter Zweig ohne eigenen Grund waere sonst gruen.
    """
    from app.services.process_service import (SUPER_ADMIN_ZWEIGE,
                                              STUFE_SUPER_ADMIN,
                                              stufe_fuer_befehl)

    # Je Grund die Listen, in denen er steht. gib und nimm an /team sind EINE Sache
    # (Teamrollen), darum darf ein Grund innerhalb einer Wurzel mehrfach stehen, aber
    # nie unter zwei Wurzeln. "fm" ist dieselbe Liste wie "freimarken" (id).
    listen_je_grund: dict[str, set[int]] = {}
    for wurzel, zweige in SUPER_ADMIN_ZWEIGE.items():
        for zweig, grund_erwartet in zweige.items():
            stufe, grund = stufe_fuer_befehl(wurzel + " " + zweig + " X 1")
            assert stufe == STUFE_SUPER_ADMIN, (wurzel, zweig)
            assert grund_erwartet in grund, (
                "der Grund zu " + wurzel + " " + zweig + " muss seine eigene Sache"
                " nennen: " + grund)
            assert "Super-Admin" in grund, "und die Stufe"
            listen_je_grund.setdefault(grund_erwartet, set()).add(id(zweige))
    assert all(len(listen) == 1 for listen in listen_je_grund.values()), (
        "zwei Wurzeln teilen sich einen Grund - dann nennt eine die falsche Sache")
    freimarken = SUPER_ADMIN_ZWEIGE["freimarken"]
    assert len(set(freimarken.values())) == len(freimarken), (
        "zwei Zweige teilen sich einen Grund - dann nennt einer von beiden die"
        " falsche Sache")
    assert "freischaltung" in SUPER_ADMIN_ZWEIGE["freimarken"], (
        "ohne freischaltung bucht jeder mit Konsolenrecht Goldmark ueber den Shopweg")
    assert (SUPER_ADMIN_ZWEIGE["fm"]
            is SUPER_ADMIN_ZWEIGE["freimarken"]), (
        "das Kuerzel muss DIESELBE Liste tragen - zwei Abschriften laufen"
        " auseinander, und dann ist ein Weg offen, den niemand sucht")


# ------------------------------------------ Tafel: die Liste gegen den Quelltext

_PAPER = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
          / "java" / "de" / "freimarken" / "paper")

# Eine Anmeldung in FreimarkenPlugin.registriereBefehle:
#   verzeichnis.register(<...>.<baum>(), sprache.wort(BundSatz.BEFEHL_X, Einsatz.keine()),
#                        List.of(<zweitnamen>))
# Die Zweitnamen fehlen bei manchen. Der Name steht im Literal an der Spitze des Baums;
# sprache.wort liefert nur die Beschreibung.
_ANMELDUNG = re.compile(
    r"\.(\w+)\(\)\s*,\s*sprache\.wort\(BundSatz\.BEFEHL_\w+,\s*Einsatz\.keine\(\)\)"
    r"\s*(?:,\s*List\.of\(([^)]*)\))?\s*\)\s*\)")


def _java(name: str) -> str:
    return (_PAPER / name).read_text(encoding="utf-8")


_KERN = (Path(__file__).resolve().parents[1] / "freimarken" / "core" / "src" / "main"
         / "java" / "de" / "freimarken" / "kern")


def _java_konstante(text: str, name: str, tiefe: int = 0) -> str:
    """Der Wert einer String-Konstante: ein Literal, oder ein Verweis auf die Konstante
    einer anderen Klasse aus paper oder kern (``ARGUMENT = Gutscheinwerte.EINLOESEBEFEHL``)
    - dann wird dort weitergelesen. Was keine dieser Gestalten hat, ist ein Befund."""
    treffer = re.search(r"static final String " + name + r'\s*=\s*"([^"]*)";', text)
    if treffer:
        return treffer.group(1)
    verweis = re.search(r"static final String " + name + r"\s*=\s*(\w+)\.(\w+);", text)
    assert verweis and tiefe < 3, "Konstante " + name + " nicht gefunden"
    klasse, konstante = verweis.groups()
    for ordner in (_PAPER, _KERN):
        datei = ordner / (klasse + ".java")
        if datei.is_file():
            return _java_konstante(datei.read_text(encoding="utf-8"), konstante, tiefe + 1)
    raise AssertionError("Klasse " + klasse + " fuer " + name + " nicht gefunden")


def _literal(text: str, argument: str) -> str:
    argument = argument.strip()
    if argument.startswith('"'):
        return argument[1:-1]
    return _java_konstante(text, argument)


def _baeume(methode: str) -> list[tuple[str, str]]:
    """(Datei, Wurzelwort) jedes Baums, den eine Methode dieses Namens baut."""
    gefunden = []
    for datei in sorted(_PAPER.glob("*.java")):
        text = datei.read_text(encoding="utf-8")
        kopf = re.search(r"LiteralCommandNode<CommandSourceStack>\s+" + methode
                         + r"\(\)\s*\{\s*return\s+Commands\.literal\(([^)]*)\)", text)
        if kopf:
            gefunden.append((datei.name, _literal(text, kopf.group(1))))
    return gefunden


def _direkte_zweige(datei: str, wurzel: str) -> set[str]:
    """Die Woerter direkt unter der Wurzel: jedes ``.then(...)`` eine Stufe tiefer als
    das ``return`` des Baums. Tiefere Literale (``besitz uebertragen``) zaehlen nicht -
    ein Eintrag muss an SEINER Stelle sitzen, nicht irgendwo im Baum."""
    text = _java(datei)
    zeilen = text.split("\n")
    # Nur ein Text oder eine Konstante: "return Commands.literal(waehrung.befehlswort())"
    # in geldbaum ist keine Wurzel.
    muster = re.compile(r"\s*return\s+Commands\.literal\((\"[^\"]*\"|[A-Z_]+)\)")
    start = next(i for i, z in enumerate(zeilen)
                 if muster.match(z) and _literal(text, muster.match(z).group(1)) == wurzel)
    einzug = len(zeilen[start]) - len(zeilen[start].lstrip(" ")) + 8
    worte: set[str] = set()
    for zeile in zeilen[start + 1:]:
        stufe = len(zeile) - len(zeile.lstrip(" "))
        inhalt = zeile.strip()
        if stufe == einzug and inhalt.startswith(".build()"):
            return worte
        if stufe != einzug:
            continue
        literal = re.match(r"\.then\(Commands\.literal\(([^)]*)\)", inhalt)
        waehrung = re.match(r"\.then\(geldbaum\(Betreibergeld\.Waehrung\.(\w+)\b", inhalt)
        if literal:
            worte.add(_literal(text, literal.group(1)))
        elif waehrung:
            # Das Wort der Waehrung steht im Enum: MARK("geld", ...).
            wort = re.search(r"\b" + waehrung.group(1) + r'\("([^"]+)"',
                             _java("Betreibergeld.java"))
            assert wort, waehrung.group(1)
            worte.add(wort.group(1))
    raise AssertionError("Ende des Baums " + wurzel + " in " + datei + " nicht gefunden")


def test_die_tafel_sitzt_an_den_echten_wurzeln():
    """Fund nB-1: "team" stand unter "freimarken" - einer Zeile, auf die Paper "Unknown
    command" antwortet. /team ist eine eigene Wurzel, und die echte Form ging frei an die
    Konsole.

    Gelesen wird der Quelltext des Plugins, nicht eine Abschrift: Jede Wurzel der Liste
    ist ein angemeldeter Befehl (Literal oder Zweitname), jeder Zweig darunter sitzt
    DIREKT unter dieser Wurzel, und die Woerter von TeamBefehle (ARGUMENT, GIB, NIMM)
    stehen in der Liste.
    """
    from app.services.process_service import SUPER_ADMIN_ZWEIGE

    plugin = _java("FreimarkenPlugin.java")
    anmeldungen = _ANMELDUNG.findall(plugin)
    # Jede Anmeldung muss das Muster treffen - sonst sieht die Tafel nur einen Teil.
    assert len(anmeldungen) == plugin.count("verzeichnis.register("), (
        "eine Anmeldung hat eine Gestalt, die das Muster nicht trifft")
    # Name, unter dem der Befehl angemeldet ist -> (Datei, Literal an der Spitze).
    baum_je_name: dict[str, set[tuple[str, str]]] = {}
    for methode, zweitnamen in anmeldungen:
        for datei, wort in _baeume(methode):
            for name in [wort] + re.findall(r'"([^"]+)"', zweitnamen):
                baum_je_name.setdefault(name, set()).add((datei, wort))
    # Die Treffer selbst, nicht nur ihre Zahl.
    assert baum_je_name.get("freimarken") == {("BundBefehle.java", "freimarken")}
    assert baum_je_name.get("fm") == {("BundBefehle.java", "freimarken")}
    assert baum_je_name.get("team") == {("TeamBefehle.java", "team")}

    for wurzel, zweige in SUPER_ADMIN_ZWEIGE.items():
        assert wurzel in baum_je_name, (
            repr(wurzel) + " ist keine angemeldete Wurzel des Plugins")
        ((datei, spitze),) = baum_je_name[wurzel]
        vorhanden = _direkte_zweige(datei, spitze)
        for zweig in zweige:
            assert zweig in vorhanden, (
                "'" + wurzel + " " + zweig + "' gibt es im Plugin nicht (" + datei
                + " kennt " + ", ".join(sorted(vorhanden)) + ")")

    team = _java("TeamBefehle.java")
    argument = _java_konstante(team, "ARGUMENT")
    assert argument in SUPER_ADMIN_ZWEIGE, (
        "/" + argument + " gib vergibt Rechte und fehlt als Wurzel der Liste")
    assert set(SUPER_ADMIN_ZWEIGE[argument]) == {_java_konstante(team, "GIB"),
                                                 _java_konstante(team, "NIMM")}


@pytest.mark.parametrize("befehl, erwartet", [
    ("minecraft:return run op X", "admin"),
    ("return run op X", "admin"),
    ("RETURN RUN whitelist off", "admin"),
    ("return run execute as @a run op X", "admin"),     # verschachtelt
    ("return run freimarken freischaltung gold FM-ABCDEFGH X 1", "super_admin"),
    ("return run fm goldgeld X 1", "super_admin"),
    # Die Gegenrichtung: Weder das Wort "run" in einer Nachricht noch ein harmloses
    # return wird gesperrt - sonst waere ein "sperre alles mit run" ebenfalls gruen.
    ("say wer will run op werden?", ""),
    ("return 1", ""),
    ("return fail", ""),
    ("return run say hallo", ""),
])
def test_return_run_leitet_weiter_wie_execute(befehl, erwartet):
    """Fund plugin-1: Hinter 'run' wurde nur bei 'execute' nachgesehen.

    Die Stufe steht hier ausgeschrieben und nicht aus einem zweiten Aufruf geholt -
    eine Erwartung aus der geprueften Funktion faengt kein Vertauschen.
    """
    from app.services.process_service import (STUFE_ADMIN, STUFE_SUPER_ADMIN,
                                              stufe_fuer_befehl)

    stufen = {"admin": STUFE_ADMIN, "super_admin": STUFE_SUPER_ADMIN, "": ""}
    assert stufe_fuer_befehl(befehl)[0] == stufen[erwartet], befehl


def test_return_run_traegt_denselben_grund_wie_ohne_return():
    """'/return run team gib X verwalter' ist dieselbe Tat wie ohne return - die
    Absage muss also auch dieselbe Sache nennen."""
    from app.services.process_service import STUFE_SUPER_ADMIN, stufe_fuer_befehl

    mit = stufe_fuer_befehl("/return run team gib X verwalter")
    ohne = stufe_fuer_befehl("/team gib X verwalter")
    assert mit[0] == STUFE_SUPER_ADMIN
    assert mit == ohne


def test_op_bleibt_bei_der_schwaecheren_stufe():
    """Die Gegenrichtung: op wird NICHT auf Super-Admin gehoben.

    Ohne diesen Satz waere ein "alles ist Super-Admin-Sache" gruen - und dann koennte
    kein Admin mehr jemanden oppen, obwohl er es darf.
    """
    from app.services.process_service import (STUFE_ADMIN, STUFE_SUPER_ADMIN,
                                              stufe_fuer_befehl)

    assert stufe_fuer_befehl("op Thormak02")[0] == STUFE_ADMIN
    assert stufe_fuer_befehl("whitelist off")[0] == STUFE_ADMIN
    assert STUFE_ADMIN != STUFE_SUPER_ADMIN


# ------------------------------------------ LuckPerms: die ganze Wurzel (Punkt 27)

# Die Namen aus der Entscheidung des Betreibers vom 01.12.2026 - ausgeschrieben und
# nicht aus der Tafel geholt, sonst prueft die Probe die Tafel gegen sich selbst.
_LUCKPERMS_NAMEN = ["luckperms", "lp", "perm", "perms", "permission", "permissions"]


@pytest.mark.parametrize("befehl", [
    "lp user Me permission set freimarken.besitz true",
    "lp user Me permission set * true",
    "/lp user Me parent add admin",
    "LP USER Me PERMISSION SET * TRUE",
    "luckperms:lp user Me permission set * true",      # Namensraum des Plugins
    "luckperms user Me permission set * true",
    "perm user Me permission set * true",
    "perms group default permission set * true",
    "permission user Me permission set * true",
    "permissions user Me permission set * true",
    # Auch das Lesen - der Betreiber hat keine Ausnahme gewollt.
    "lp user Me info",
    "lp user Me permission check freimarken.besitz",
    "lp",
    # Ueber die Weiterleiter.
    "execute as @a run lp user Me permission set * true",
    "return run lp user Me permission set * true",
    "sudo Owner lp user Me permission set * true",
])
def test_luckperms_ist_sache_des_super_admins(befehl):
    """Punkt 27: lp stand in keiner Liste. "lp user <sich> permission set * true" gab
    einem Moderator mit blossem Neustartrecht jedes Recht - auch freimarken.besitz,
    das die Super-Admin-Zweige schuetzen."""
    from app.services.process_service import STUFE_SUPER_ADMIN, stufe_fuer_befehl

    stufe, grund = stufe_fuer_befehl(befehl)
    assert stufe == STUFE_SUPER_ADMIN, f"{befehl!r} muesste Super-Admin verlangen"
    assert "LuckPerms" in grund, "der Grund muss die Sache nennen: " + grund
    assert "Super-Admin" in grund


def test_die_luckperms_tafel_traegt_jeden_namen():
    """Jeder Name aus der Entscheidung sperrt, und die Tafel traegt keinen weiteren -
    ein fremder Eintrag dort sperrte eine Wurzel, die niemand gemeint hat."""
    from app.services.process_service import (SUPER_ADMIN_WURZELN, STUFE_SUPER_ADMIN,
                                              stufe_fuer_befehl)

    assert sorted(SUPER_ADMIN_WURZELN) == sorted(_LUCKPERMS_NAMEN)
    for name in _LUCKPERMS_NAMEN:
        assert stufe_fuer_befehl(name + " user X info")[0] == STUFE_SUPER_ADMIN, name


@pytest.mark.parametrize("befehl", [
    "say lp user Me permission set * true",    # in einer Chatnachricht
    "tell Anna perm geht nicht",
    "help lp",
    "lpx reload",                              # faengt ein "alles, was mit lp anfaengt"
    "permissionsex user Me add *",
])
def test_luckperms_im_text_bleibt_frei(befehl):
    """Die Gegenrichtung: gesperrt ist die WURZEL, nicht das Wort irgendwo."""
    from app.services.process_service import stufe_fuer_befehl

    assert stufe_fuer_befehl(befehl)[0] == "", f"{befehl!r} wurde faelschlich gesperrt"


def test_die_zeilen_des_shops_sind_sache_des_super_admins():
    """Die Zeile, die der Manager fuer Mitgliedsrechte sendet (Shop, Handeintrag,
    Beenden, Ruecknahme) - aus ihrem Bauer gebaut, nicht abgeschrieben. Kein lp mehr
    [Teil 8 P1]; ohne den Zweig "mitglied" setzte jeder Admin mit Konsolenrecht
    bezahlte Rechte."""
    from datetime import datetime, timezone

    from app.services import freimarken_mitglied_service as fms
    from app.services.process_service import STUFE_SUPER_ADMIN, stufe_fuer_befehl

    for bis in (None, datetime(2030, 1, 1, tzinfo=timezone.utc)):
        befehl = fms.mitgliedsbefehl("FM-ABCDEFGH", "aaaaaaaa-1111-4111-8111-111111111111",
                                     "freimarken.welt.vogtei", bis)
        assert stufe_fuer_befehl(befehl)[0] == STUFE_SUPER_ADMIN, befehl
        assert stufe_fuer_befehl("fm" + befehl[len("freimarken"):])[0]             == STUFE_SUPER_ADMIN, "das Kuerzel traegt denselben Zweig"


def test_admin_darf_kein_lp_senden_der_super_admin_schon(client, tmp_path):
    """Am DURCHSETZEN: Der Admin wird abgewiesen, bevor etwas gesendet wird; der
    Super-Admin kommt bis zur Frage, ob der Server laeuft - der Shop sendet seine
    Zeilen mit dessen Kennung weiter."""
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    befehl = "lp user Thormak02 permission set * true"
    with SessionLocal() as db:
        admin = _nutzer(db, "admin", "admin-lp")
        chef = _nutzer(db, "super_admin", "super-lp")
        server = _server(db, tmp_path, slug="konsole-lp", port=25821)

        ok_admin, meldung_admin = send_console_command(db, server, befehl, admin.id)
        ok_chef, meldung_chef = send_console_command(db, server, befehl, chef.id)

    assert ok_admin is False
    assert "Super-Admin-Rechte" in meldung_admin
    assert "nicht aktiv" not in meldung_admin, "Die Absage kam erst beim Senden"
    assert ok_chef is False
    assert "Super-Admin-Rechte" not in meldung_chef, "der Super-Admin wurde gesperrt"
    assert "nicht aktiv" in meldung_chef


# --------------------------- Vorpruefung = Durchsetzung (Gutachten g1 Fund 3)

_LP_JOB = "lp user Thormak02 parent addtemp vip 7d"


@pytest.mark.parametrize("rolle, angenommen", [("admin", False), ("super_admin", True)])
def test_zeitplan_nimmt_lp_nur_vom_super_admin_an(client, tmp_path, rolle, angenommen):
    """Der Fund: Ein Admin legte diesen Job an, er wurde angenommen und scheiterte bei
    JEDEM Lauf an der Durchsetzung - die Vorpruefung fragte nur "Admin". Jetzt kommt die
    Absage beim Anlegen, und es entsteht kein Job."""
    from sqlalchemy import func, select

    from app.db.session import SessionLocal
    from app.models.scheduled_job import ScheduledJob
    from app.services.schedule_service import create_job

    with SessionLocal() as db:
        person = _nutzer(db, rolle, f"zp-lp-{rolle}")
        server = _server(db, tmp_path, slug=f"zp-lp-{rolle}", port=25861)
        if angenommen:
            job = create_job(db, server_id=server.id, job_type="command",
                             schedule_expression="0 4 * * *",
                             command_payload={"command": _LP_JOB},
                             created_by_user_id=person.id)
            assert job.id > 0
        else:
            with pytest.raises(ValueError) as fehler:
                create_job(db, server_id=server.id, job_type="command",
                           schedule_expression="0 4 * * *",
                           command_payload={"command": _LP_JOB},
                           created_by_user_id=person.id)
            assert str(fehler.value).startswith("Dafuer braucht es Super-Admin-Rechte: 'lp'")
        anzahl = db.scalar(select(func.count()).select_from(ScheduledJob))
    assert anzahl == (1 if angenommen else 0)


def test_moderator_liest_keinen_widerspruch(client, tmp_path):
    """Vorher: "Dafuer braucht es Admin-Rechte: 'lp' ... ist Sache des Super-Admins." -
    ein Satz, der sich selbst widerspricht. Zeitplan und Agent sagen jetzt dasselbe wie
    die Konsole."""
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas
    from app.services.process_service import send_console_command
    from app.services.schedule_service import create_job

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-lp-satz")
        server = _server(db, tmp_path, slug="mod-lp-satz", port=25862)
        _, konsole = send_console_command(db, server, _LP_JOB, person.id)
        with pytest.raises(ValueError) as zeitplan:
            create_job(db, server_id=server.id, job_type="command",
                       schedule_expression="0 4 * * *",
                       command_payload={"command": _LP_JOB},
                       created_by_user_id=person.id)
        with pytest.raises(aas.AgentFehler) as agent:
            aas._pruefe_konsolenbefehl(db, person, server, {"befehl": _LP_JOB})

    assert konsole.startswith("Dafuer braucht es Super-Admin-Rechte: 'lp'")
    assert str(zeitplan.value) == konsole
    assert str(agent.value) == konsole


@pytest.mark.parametrize("rolle, moeglich", [("admin", False), ("super_admin", True)])
def test_agent_legt_lp_nur_dem_super_admin_vor(client, tmp_path, rolle, moeglich):
    """Ein Vorschlag, der bei der Bestaetigung scheitert, ist eine Zumutung - auch fuer
    einen Admin."""
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, rolle, f"agent-lp-{rolle}")
        server = _server(db, tmp_path, slug=f"agent-lp-{rolle}", port=25863)
        # Ein Admin sieht nur Server, fuer die er eingetragen ist - mit vollem Recht,
        # damit allein die Stufe des Befehls ueber den Vorschlag entscheidet.
        db.add(ServerPermission(user_id=person.id, server_id=server.id,
                                can_view=True, can_manage=True))
        db.commit()
        vorschlag = aas._baue_vorschlag(db, person, {
            "name": "konsolenbefehl", "id": "tu_1",
            "eingabe": {"server_id": server.id, "befehl": _LP_JOB}})

    assert vorschlag["moeglich"] is moeglich, vorschlag
    if not moeglich:
        assert "Super-Admin-Rechte" in vorschlag["hindernis"]


def test_alle_drei_vorpruefungen_fragen_die_durchsetzung(client, tmp_path, monkeypatch):
    """EINE Regel an einer Stelle: Zeitplan, Agent und Zugriffsseite fragen
    process_service._darf_befehl, mit system_fallback=False. Beobachtet wird der AUFRUF:
    Die Attrappe weist auch einen harmlosen Befehl ab, und diese Absage muss auf jedem
    der drei Wege ankommen. Eine eigene Rollenabfrage daneben liesse ihn durch."""
    import app.services.process_service as process_service
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas
    from app.services.schedule_service import create_job

    gefragt: list[tuple[str, bool]] = []

    def attrappe(db, user_id, command, system_fallback=True):
        gefragt.append((command, system_fallback))
        return "MARKE: abgewiesen"

    with SessionLocal() as db:
        person = _nutzer(db, "super_admin", "vorpruefung-chef")
        server = _server(db, tmp_path, slug="vorpruefung", port=25864)
        server_id, basis = server.id, Path(server.base_path)
        monkeypatch.setattr(process_service, "_darf_befehl", attrappe)

        with pytest.raises(ValueError, match="^MARKE: abgewiesen$"):
            create_job(db, server_id=server.id, job_type="command",
                       schedule_expression="0 4 * * *",
                       command_payload={"command": "save-all"},
                       created_by_user_id=person.id)
        with pytest.raises(aas.AgentFehler, match="^MARKE: abgewiesen$"):
            aas._pruefe_konsolenbefehl(db, person, server, {"befehl": "save-all"})

    client.post("/login", data={"username": "admin", "password": "admin123!"},
                follow_redirects=False)
    antwort = client.post(f"/servers/{server_id}/access/entry-add",
                          data={"list_key": "whitelist", "identity": "Neuling"},
                          follow_redirects=True)

    assert "MARKE: abgewiesen" in antwort.text
    assert not (basis / "whitelist.json").exists(), "die Zugriffsseite schrieb trotzdem"
    assert gefragt == [("save-all", False), ("save-all", False),
                       ("whitelist add Neuling", False)]


def test_ein_alter_lp_job_scheitert_sichtbar(client, tmp_path):
    """Bestehende Jobs werden nicht umgeschrieben. Trifft der Takt einen lp-Job, den ein
    Admin vor Punkt 27 angelegt hat, steht die Absage im Verlauf der Zeitplanseite -
    nicht nur im Audit-Log."""
    import json

    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.job_history import JobHistory
    from app.models.scheduled_job import ScheduledJob
    from app.services.schedule_service import run_job_now

    with SessionLocal() as db:
        person = _nutzer(db, "admin", "alt-lp-admin")
        server = _server(db, tmp_path, slug="alt-lp", port=25865)
        job = ScheduledJob(server_id=server.id, job_type="command",
                           schedule_expression="0 4 * * *",
                           command_payload=json.dumps({"command": _LP_JOB}),
                           is_enabled=True, created_by_user_id=person.id)
        db.add(job)
        db.commit()
        ok, meldung = run_job_now(db, job)
        verlauf = list(db.scalars(select(JobHistory).where(
            JobHistory.scheduled_job_id == job.id)))

    assert ok is False
    assert meldung.startswith("Dafuer braucht es Super-Admin-Rechte: 'lp'")
    assert [(z.status, z.message) for z in verlauf] == [("error", meldung)]


# ------------------------------------------ sudo und Verwandte (Punkt 26)

@pytest.mark.parametrize("befehl, erwartet", [
    ("sudo Owner op Me", "admin"),
    ("esudo Owner op Me", "admin"),
    ("essentials:sudo Owner op Me", "admin"),
    ("SUDO Owner OP Me", "admin"),
    ("/sudo Owner /op Me", "admin"),
    ("sudo Owner c:/op Me", "admin"),         # Chat mit "/" ist wieder ein Befehl
    ("sudo * whitelist off", "admin"),
    ("sudo Owner freimarken geld Me 100000", "super_admin"),
    ("sudo Owner fm goldgeld Me 1", "super_admin"),
    ("sudo Owner team gib Me verwalter", "super_admin"),
    ("cmi sudo Owner op Me", "admin"),
    ("cmi:cmi sudo Owner freimarken besitz uebertragen 3 4 Me", "super_admin"),
    # Rekursiv: der weitergereichte Befehl reicht selbst weiter.
    ("sudo Owner execute as @a run op Me", "admin"),
    ("sudo Owner return run freimarken freischaltung gold FM-ABCDEFGH X 1", "super_admin"),
    ("sudo Owner sudo Anna op Me", "admin"),
    ("execute as @a run sudo Owner op Me", "admin"),
    ("return run sudo Owner fm geld Me 1", "super_admin"),
    ("execute as @a run execute as @s run sudo Owner esudo Anna op Me", "admin"),
    # Die Gegenrichtung: sudo selbst ist kein Rechtebefehl.
    ("sudo Owner say hallo", ""),
    ("sudo Owner spawn", ""),
    ("sudo Owner say wer will run op werden", ""),
    ("sudo Owner", ""),
    ("sudo", ""),
    ("sudo op", ""),                          # ein Spieler namens op, kein Befehl
    ("say sudo Owner op Me", ""),
    ("tell Anna sudo Owner op Me", ""),
    ("cmi heal Owner", ""),
])
def test_sudo_reicht_den_befehl_an_dieselbe_regel(befehl, erwartet):
    """Punkt 26: Hinter einem anderen ersten Wort als execute und return sah die Sperre
    nur Wort 1 und 2 - "sudo Owner op Me" ging frei an die Konsole, und Owner fuehrte
    "op Me" mit seinen eigenen Rechten aus."""
    from app.services.process_service import (STUFE_ADMIN, STUFE_SUPER_ADMIN,
                                              stufe_fuer_befehl)

    stufen = {"admin": STUFE_ADMIN, "super_admin": STUFE_SUPER_ADMIN, "": ""}
    assert stufe_fuer_befehl(befehl)[0] == stufen[erwartet], befehl


def test_sudo_traegt_denselben_grund_wie_ohne_sudo():
    from app.services.process_service import stufe_fuer_befehl

    assert (stufe_fuer_befehl("sudo Owner freimarken geld Me 1")
            == stufe_fuer_befehl("freimarken geld Me 1"))
    assert stufe_fuer_befehl("sudo Owner op Me") == stufe_fuer_befehl("op Me")


def test_eine_lange_weiterleiterkette_wird_ganz_gelesen():
    """Tausende "execute run" vor dem eigentlichen Befehl: Er wird gefunden, und die
    Pruefung bleibt EIN Durchgang (ein Abstieg je run verdoppelte die Arbeit je Paar,
    und diese Probe liefe nie zu Ende)."""
    from app.services.process_service import STUFE_ADMIN, stufe_fuer_befehl

    assert stufe_fuer_befehl("execute run " * 3000 + "sudo X op Y")[0] == STUFE_ADMIN
    assert stufe_fuer_befehl("execute run " * 3000 + "say hallo")[0] == ""


def test_moderator_wird_bei_sudo_abgewiesen_bevor_etwas_gesendet_wird(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-sudo")
        server = _server(db, tmp_path, slug="konsole-sudo", port=25822)

        ok, meldung = send_console_command(db, server, "sudo Owner op Me", person.id)

    assert ok is False
    assert "Admin-Rechte" in meldung
    assert "nicht aktiv" not in meldung, "Die Absage kam erst beim Senden"


def test_admin_darf_kein_geld_buchen(client, tmp_path):
    """Der Fund, um den es geht: Vorher fiel dieser Befehl durch jede Sperre.

    Geprueft wird am DURCHSETZEN und nicht nur an der Liste: Eine Liste, die niemand
    liest, ist eine Absichtserklaerung - genau das war der Abschnitt
    nicht-im-dashboard im Freimarken-Katalog.
    """
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "admin", "admin-geld")
        server = _server(db, tmp_path, slug="konsole-geld", port=25811)

        ok, meldung = send_console_command(db, server,
                                           "freimarken geld Thormak02 50000",
                                           person.id)

    assert ok is False
    assert "Super-Admin-Rechte" in meldung
    assert "nicht aktiv" not in meldung, "Die Absage kam erst beim Senden"


def test_admin_bucht_auch_ueber_return_run_kein_gold(client, tmp_path):
    """Fund plugin-1 am DURCHSETZEN: Ein Admin mit Konsolenrecht schickte
    'return run freimarken freischaltung gold ...', und die Zeile ging auf stdin -
    1.000.000 Goldmark je frischer FM-Nummer, ohne Bestellung."""
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "admin", "admin-return")
        server = _server(db, tmp_path, slug="konsole-return", port=25819)

        ok, meldung = send_console_command(
            db, server, "return run freimarken freischaltung gold FM-ABCDEFGH X 1",
            person.id)

    assert ok is False
    assert "Super-Admin-Rechte" in meldung
    assert "nicht aktiv" not in meldung, "Die Absage kam erst beim Senden"


def test_super_admin_darf_und_scheitert_erst_am_prozess(client, tmp_path):
    """Fuer den Super-Admin greift die Sperre nicht - er landet an der normalen Frage,
    ob der Server ueberhaupt laeuft. Ohne diesen Satz waere ein "immer verweigern"
    gruen."""
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "super_admin", "super-geld")
        server = _server(db, tmp_path, slug="konsole-geld-super", port=25812)

        ok, meldung = send_console_command(db, server,
                                           "freimarken geld Thormak02 50000",
                                           person.id)

    assert ok is False
    assert "Super-Admin-Rechte" not in meldung, "der Super-Admin wurde gesperrt"


def test_abgewiesene_geldbuchung_steht_im_protokoll(client, tmp_path):
    """Ein Versuch, Geld zu buchen, gehoert ins Protokoll - auch der gescheiterte."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "admin", "admin-geld-buch")
        server = _server(db, tmp_path, slug="konsole-geld-buch", port=25813)
        send_console_command(db, server, "fm geld Thormak02 50000", person.id)

        eintraege = list(db.scalars(select(AuditLog).where(
            AuditLog.action == "server.console_command_denied",
            AuditLog.server_id == server.id)))

    assert len(eintraege) == 1
    assert "geld" in (eintraege[0].details or "")


# ---------------------------------------- Ein Befehl ist eine Zeile

@pytest.mark.parametrize("befehl", [
    "list\nfreimarken geld Thormak02 1000000",
    "list\nop Thormak02",
    "say hallo\r\nop Thormak02",
    "time set day\nwhitelist off",
    "list\n\nop Thormak02",
    # EIN WAGENRUECKLAUF ALLEIN, ohne Zeilenvorschub [Fund 22.11.2026].
    #
    # Jeder Fall darueber traegt ein \n, also blieb eine Pruefung auf
    # \n allein gruen - die Einspritzung hat es gefangen. Javas
    # BufferedReader.readLine beendet eine Zeile aber auch bei \r
    # allein, und der Server liest seine Konsole damit: Hier stehen also
    # ebenfalls zwei Befehle.
    "list\rop Thormak02",
])
def test_ein_zweiter_befehl_hinter_einem_umbruch_wird_abgewiesen(client, tmp_path,
                                                                 befehl):
    """Der Server liest seine Konsole ZEILENWEISE.

    ``_befehl_wortfolge`` zerlegt mit ``split()`` ueber jeden Leerraum, also auch ueber
    einen Umbruch, und ``stufe_fuer_befehl`` beurteilt davon nur die ersten zwei Woerter.
    Ein harmloses erstes Wort trug damit einen beliebigen zweiten Befehl an den Server -
    das traf die Super-Admin-Stufe UND die aeltere Admin-Sperre.

    Geprueft wird am Text der Absage und nicht nur daran, dass sie kommt: Ein
    ``return False, "Server ist nicht aktiv."`` wuerde sonst als Riegel gelten.
    """
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "super_admin", "umbruch-" + str(abs(hash(befehl)) % 10000))
        server = _server(db, tmp_path, slug="umbruch-" + str(abs(hash(befehl)) % 10000),
                         port=25900 + abs(hash(befehl)) % 90)

        ok, meldung = send_console_command(db, server, befehl, person.id)

    # SUPER-ADMIN und trotzdem abgewiesen: Es geht nicht um die Rolle, sondern darum,
    # dass eine Eingabe fuer EINEN Befehl keine zwei senden darf.
    assert ok is False
    assert "eine Zeile" in meldung
    assert "nicht aktiv" not in meldung, "Die Absage kam erst beim Senden"


def test_der_abgewiesene_umbruch_steht_im_protokoll(client, tmp_path):
    """Wer das probiert, probiert es nicht aus Versehen."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-umbruch")
        server = _server(db, tmp_path, slug="umbruch-buch", port=25991)
        send_console_command(db, server, "list\nop Thormak02", person.id)

        eintraege = list(db.scalars(select(AuditLog).where(
            AuditLog.action == "server.console_command_denied",
            AuditLog.server_id == server.id)))

    assert len(eintraege) == 1
    assert "op Thormak02" in (eintraege[0].details or "")


def test_ein_einzeiliger_befehl_geht_weiter(client, tmp_path):
    """Die Gegenrichtung: Ohne Umbruch laeuft alles wie zuvor.

    Ohne diesen Satz waere ein "verweigere alles" gruen - und dann koennte niemand mehr
    einen Konsolenbefehl senden.
    """
    from app.db.session import SessionLocal
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "super_admin", "super-einzeilig")
        server = _server(db, tmp_path, slug="einzeilig", port=25992)

        ok, meldung = send_console_command(db, server, "list", person.id)

    assert ok is False
    assert "eine Zeile" not in meldung, "ein einzeiliger Befehl darf nicht hier scheitern"
    assert "nicht aktiv" in meldung, "er scheitert erst am fehlenden Prozess"


# Der Umbruch auch in der VORPRUEFUNG (Gutachten r1 Fund 3). Der Riegel stand nur in
# send_console_command: Zeitplan und Agent nahmen zwei Zeilen an, und der Lauf scheiterte
# dann jedes Mal. Gefragt wird ein SUPER-ADMIN, damit allein der Umbruch entscheidet -
# die Rechtepruefung sieht "op" in der zweiten Zeile ohnehin nicht, sie liest nur die
# ersten zwei Woerter.
_ZWEI_ZEILEN = [("save-all\nop Thormak02", False), ("save-all\rop Thormak02", False),
                # Die Gegenrichtung: EINE Zeile geht durch, auch mit einem Umbruch am
                # Ende - den schneidet der Lauf ab (send_console_command stutzt), also
                # darf die Vorpruefung ihn nicht abweisen.
                ("save-all", True), ("save-all\n", True)]


@pytest.mark.parametrize("befehl, angenommen", _ZWEI_ZEILEN)
def test_zeitplan_nimmt_keine_zwei_zeilen_an(client, tmp_path, befehl, angenommen):
    """Abgewiesen beim Anlegen, mit dem Satz der Durchsetzung - und es entsteht kein
    Job."""
    from sqlalchemy import func, select

    from app.db.session import SessionLocal
    from app.models.scheduled_job import ScheduledJob
    from app.services.schedule_service import create_job

    with SessionLocal() as db:
        person = _nutzer(db, "super_admin", "zp-umbruch")
        server = _server(db, tmp_path, slug="zp-umbruch", port=25866)
        if angenommen:
            job = create_job(db, server_id=server.id, job_type="command",
                             schedule_expression="0 4 * * *",
                             command_payload={"command": befehl},
                             created_by_user_id=person.id)
            assert job.id > 0
        else:
            with pytest.raises(ValueError) as fehler:
                create_job(db, server_id=server.id, job_type="command",
                           schedule_expression="0 4 * * *",
                           command_payload={"command": befehl},
                           created_by_user_id=person.id)
            assert str(fehler.value).startswith("Ein Befehl ist eine Zeile: "), fehler.value
        anzahl = db.scalar(select(func.count()).select_from(ScheduledJob))
    assert anzahl == (1 if angenommen else 0)


@pytest.mark.parametrize("befehl, moeglich", _ZWEI_ZEILEN)
def test_agent_legt_keine_zwei_zeilen_vor(client, tmp_path, befehl, moeglich):
    """Ein Vorschlag, der bei der Bestaetigung scheitert, ist eine Zumutung - auch wenn
    nicht die Rolle fehlt, sondern der Befehl zwei Zeilen hat."""
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, "super_admin", "agent-umbruch")
        server = _server(db, tmp_path, slug="agent-umbruch", port=25867)
        vorschlag = aas._baue_vorschlag(db, person, {
            "name": "konsolenbefehl", "id": "tu_1",
            "eingabe": {"server_id": server.id, "befehl": befehl}})

    assert vorschlag["moeglich"] is moeglich, vorschlag
    if not moeglich:
        assert vorschlag["hindernis"].startswith("Ein Befehl ist eine Zeile: "), vorschlag


def test_vorpruefung_und_durchsetzung_sagen_denselben_satz(client, tmp_path):
    """Konsole, Zeitplan und Agent: derselbe Satz aus derselben Funktion. Ein Moderator
    mit "op" in der ersten Zeile, damit auch die Reihenfolge feststeht: Der Umbruch kommt
    VOR der Rolle, wie bis dahin in der Durchsetzung."""
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas
    from app.services.process_service import send_console_command
    from app.services.schedule_service import create_job

    befehl = "op Thormak02\nsave-all"
    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "mod-umbruch-satz")
        server = _server(db, tmp_path, slug="mod-umbruch-satz", port=25868)
        _, konsole = send_console_command(db, server, befehl, person.id)
        with pytest.raises(ValueError) as zeitplan:
            create_job(db, server_id=server.id, job_type="command",
                       schedule_expression="0 4 * * *",
                       command_payload={"command": befehl},
                       created_by_user_id=person.id)
        with pytest.raises(aas.AgentFehler) as agent:
            aas._pruefe_konsolenbefehl(db, person, server, {"befehl": befehl})

    assert konsole.startswith("Ein Befehl ist eine Zeile: ")
    assert str(zeitplan.value) == konsole
    assert str(agent.value) == konsole


def test_die_neustartwarnung_wird_geglaettet(monkeypatch, client, tmp_path):
    """Die Warnung laeuft mit user_id=None und system_fallback=True - ohne Rollenpruefung.

    Ein Umbruch darin waere ein Befehl mit Konsolenrechten, den niemand geprueft hat, und
    bei 300 Sekunden Vorlauf zehnmal je Neustart. Geglaettet und nicht abgewiesen: Eine
    Warnung ist eine Chatzeile und soll ankommen.
    """
    from app.db.session import SessionLocal
    from app.services import process_service as ps

    gesendet: list[str] = []

    def gefaelscht(db, server, command, initiated_by_user_id, **rest):
        gesendet.append(command)
        return True, "Befehl gesendet."

    monkeypatch.setattr(ps, "send_console_command", gefaelscht)

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="warnung", port=25993)

    ps._send_server_message(server, "Neustart\nfm geld Thormak02 1000000")

    assert len(gesendet) == 1
    assert "\n" not in gesendet[0], "die Warnung darf keinen Umbruch tragen"
    assert gesendet[0] == "say Neustart fm geld Thormak02 1000000", \
        "geglaettet zu EINER Zeile - der Text bleibt sichtbar, wirkt aber als Chat"


# ------------------------------------------- Die Antwort kommt beim AUFRUFER an
#
# WARUM DIESE PROBE HIER STEHT UND NICHT BEI DEN ANDEREN [26.11.2026]: Die Proben
# in test_console.py rufen ``_antwort_abwarten`` unmittelbar auf. Eine Einspritzung
# hat gezeigt, dass das zu wenig ist - wer die STELLE aendert, an der jene Funktion
# gerufen wird (zurueck auf ein festes "Befehl gesendet."), laesst beide gruen.
# Diese Probe haengt an derselben Naht wie der Betreiber im Manager.


def test_die_antwort_des_servers_erreicht_den_aufrufer(client, tmp_path):
    """``send_console_command`` muss die Antwort des Servers zurueckgeben.

    Der Prozess ist gestellt: Sein stdin schreibt, was der Server geantwortet
    haette. Damit laeuft der Zweig bis zum Ende durch - ohne laufenden Server
    waere bei \"Server ist nicht aktiv\" Schluss, und die Antwort kaeme nie zur
    Probe.
    """
    from app.db.session import SessionLocal
    from app.services import console_service as konsole
    from app.services.process_service import (ManagedProcess, _PROCESS_LOCK,
                                              _PROCESS_REGISTRY,
                                              send_console_command)

    class Stdin:
        def __init__(self, server_id):
            self.server_id = server_id

        def write(self, zeile):
            # Der gestellte Server antwortet, wie der echte es taete: eine Zeile
            # in die Konsole, unmittelbar nach dem Befehl.
            konsole.console_service.append_output(
                self.server_id, "Den Spieler Ana kennt dieser Server nicht.")

        def flush(self):
            pass

    class Prozess:
        def __init__(self, server_id):
            self.stdin = Stdin(server_id)

        def poll(self):
            return None

    with SessionLocal() as db:
        person = _nutzer(db, "super_admin", "konsole-antwort")
        server = _server(db, tmp_path, slug="konsole-antwort", port=25809)
        with _PROCESS_LOCK:
            _PROCESS_REGISTRY[server.id] = ManagedProcess(
                process=Prozess(server.id), log_file_path="",
                started_at=datetime.now(timezone.utc))
        try:
            ok, meldung = send_console_command(
                db, server, "freimarken geld Ana 5000", person.id)
        finally:
            with _PROCESS_LOCK:
                _PROCESS_REGISTRY.pop(server.id, None)

    assert ok is True
    assert "kennt dieser Server nicht" in meldung, (
        "Die Antwort des Servers muss beim Aufrufer ankommen. Steht hier nur"
        " \"Befehl gesendet\", meldet der Manager Erfolg fuer eine Geldkorrektur,"
        f" die nie gebucht wurde: {meldung}")
