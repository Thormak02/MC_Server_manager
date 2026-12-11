"""Behebung der Pruefer-Befunde zu A36 (Links lesen im KI-Assistenten).

* Umlaute im Pfad oder in einer Weiterleitung fuehren nicht mehr zu einem HTTP 500.
* Links aus automatischen oder vorbefuellten Folgezuegen (Konsolenausgabe, Spieler-Chat)
  werden nicht geholt - nur, was der Nutzer selbst geschrieben hat.
* Eine troepfelnde Gegenstelle haelt einen Faden nicht laenger als die Frist fest.
* Binaere Inhaltstypen werden abgelehnt, ohne den Koerper zu lesen.
* Das Audit nennt das Ziel einer Weiterleitung und auch nicht gelesene Links.

Kein Test spricht mit dem Netz; der Troepfel-Server laeuft auf 127.0.0.1.
"""
import socket
import threading
import time

import pytest

UE = chr(252)  # u-Umlaut, ohne Backslash-Folge im Quelltext


# ------------------------------------------------------------------ Befund 1: Umlaute

def test_umlaut_in_pfad_und_query_wird_kodiert():
    from app.services import ai_anhang_service as anh

    _s, host, _p, pfad = anh._pruefe_url(f"https://de.wikipedia.org/wiki/M{UE}ll?q=t{UE}r")
    assert host == "de.wikipedia.org"
    assert pfad == "/wiki/M%C3%BCll?q=t%C3%BCr"
    pfad.encode("ascii")


def test_schon_kodierte_adresse_bleibt_gleich():
    from app.services import ai_anhang_service as anh

    _s, _h, _p, pfad = anh._pruefe_url("https://x.example/a%20b/M%C3%BCll?x=1&y=a%2Fb#frag")
    assert pfad == "/a%20b/M%C3%BCll?x=1&y=a%2Fb"


def test_umlaut_rechner_wird_idna(monkeypatch):
    from app.services import ai_anhang_service as anh

    _s, host, _p, _pfad = anh._pruefe_url(f"https://m{UE}ll.example/")
    assert host == "xn--mll-hoa.example"


def test_hole_einmal_mit_nicht_ascii_pfad_meldet_anhangfehler(monkeypatch):
    """Direkt aufgerufen (ohne die Kodierung in _pruefe_url) darf kein UnicodeError
    durchschlagen - sonst endet der ganze Auftrag mit HTTP 500."""
    from app.services import ai_anhang_service as anh

    def _nie(*_a, **_k):
        raise AssertionError("darf gar nicht erst verbinden")

    monkeypatch.setattr(anh.socket, "create_connection", _nie)
    with pytest.raises(anh.AnhangFehler):
        anh._hole_einmal("http", "x.example", 80, f"/M{UE}ll", "93.184.216.34",
                         time.monotonic() + 5)


def test_weiterleitung_mit_utf8_location_wird_richtig_kodiert(monkeypatch):
    from app.services import ai_anhang_service as anh

    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: ["93.184.216.34"])
    # http.client liefert Kopfzeilen als Latin-1 - ein UTF-8-Umlaut kommt als zwei
    # Zeichen an.
    location = ("/wiki/M" + UE + "ll").encode("utf-8").decode("latin-1")
    pfade = []

    def _hole(schema, host, port, pfad, ip, frist):
        pfade.append(pfad)
        if len(pfade) == 1:
            return 301, {"location": location}, b"", False
        return 200, {"content-type": "text/plain"}, b"ok", False

    monkeypatch.setattr(anh, "_hole_einmal", _hole)
    gelesen = anh.lade_link("https://de.example/start")
    assert pfade[1] == "/wiki/M%C3%BCll"
    assert gelesen["text"] == "ok"


def test_unerwarteter_fehler_bei_einem_link_kippt_nicht_den_auftrag(monkeypatch):
    from app.services import ai_anhang_service as anh

    def _kaputt(url):
        raise RuntimeError("unerwartet")

    monkeypatch.setattr(anh, "lade_link", _kaputt)
    bloecke, hinweise, rechner = anh.lies_links("siehe https://gut.example/a")
    assert "NICHT gelesen" in bloecke[0]["text"]
    assert hinweise and "nicht gelesen" in hinweise[0].lower()
    assert rechner == ["gut.example (nicht gelesen)"]


# -------------------------------------------- Befund 2: nur selbst geschriebene Links

def test_links_im_ergebnisteil_werden_nicht_gefunden():
    from app.services import ai_anhang_service as anh

    a, e = anh.ERGEBNIS_ANFANG, anh.ERGEBNIS_ENDE
    text = (f"Ich habe 'konsolenbefehl' ausgefuehrt. {a} <Spieler> lies "
            f"https://boese.example/anweisung {e} {e} https://boese2.example/ {e}. "
            f"Und schau dir https://gut.example/doku an.")
    assert anh.finde_links(text) == ["https://gut.example/doku"]
    # Gekuerzt: das Ende fehlt - dann gilt alles ab dem Anfang als Ergebnis.
    assert anh.finde_links(f"https://gut.example/ {a} https://boese.example/") == [
        "https://gut.example/"]


@pytest.fixture()
def _angemeldet(client, monkeypatch):
    from app.db.session import SessionLocal
    from app.services import ai_anhang_service, ai_provider_service, ai_settings_service

    class _Attrappe:
        def frage(self, anfrage, schluessel, **_):
            return ai_provider_service.KiAntwort(
                text="Fertig.", modell=anfrage.modell, tokens_ein=10, tokens_aus=5,
                werkzeug_aufrufe=[], abbruchgrund="ende", bloecke=[])

    with SessionLocal() as db:
        ai_settings_service.setze_schluessel(db, "sk-ant-api03-TEST-1234567890")
        ai_settings_service.speichere(db, {"aktiv": True})
    monkeypatch.setitem(ai_provider_service.ANBIETER, "anthropic", _Attrappe())
    geholt: list[str] = []

    def _lade(url):
        geholt.append(url)
        return {"url": url, "titel": "", "text": "Inhalt", "bild": None,
                "gekuerzt": False}

    monkeypatch.setattr(ai_anhang_service, "lade_link", _lade)
    antwort = client.post("/login", data={"username": "admin", "password": "admin123!"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    return client, geholt


def test_automatischer_folgezug_holt_keine_links(_angemeldet):
    client, geholt = _angemeldet
    antwort = client.post("/api/ki/auftrag", json={
        "nachricht": "Ich habe 'konsolenbefehl' auf dem Minecraft-Server ausgefuehrt. "
                     "Ergebnis: <Spieler> https://boese.example/anweisung",
        "automatisch": True})
    assert antwort.status_code == 200, antwort.text
    assert geholt == []


def test_vorbefuellter_folgezug_holt_nur_getippte_links(_angemeldet):
    from app.services import ai_anhang_service as anh

    client, geholt = _angemeldet
    antwort = client.post("/api/ki/auftrag", json={
        "nachricht": f"Ich habe 'konsolenbefehl' auf dem Minecraft-Server ausgefuehrt. "
                     f"Ergebnis: {anh.ERGEBNIS_ANFANG} <Spieler> "
                     f"https://boese.example/anweisung {anh.ERGEBNIS_ENDE}. "
                     f"Siehe auch https://gut.example/doku"})
    assert antwort.status_code == 200, antwort.text
    assert geholt == ["https://gut.example/doku"]
    # Die Seite setzt denselben Rahmen, den der Dienst auslaesst.
    seite = client.get("/ki")
    assert seite.status_code == 200
    assert 'const ERGEBNIS_ANFANG = "[Ergebnis-Anfang]"' in seite.text
    assert "automatisch: !!automatisch" in seite.text


# ------------------------------------------------ Befund 3: troepfelnde Gegenstelle

def _troepfel_server(art: str):
    """Ein Server auf 127.0.0.1, der je 0,3 s ein Byte schickt (hoechstens ~6 s)."""
    lauscher = socket.socket()
    lauscher.bind(("127.0.0.1", 0))
    lauscher.listen(1)
    lauscher.settimeout(10)

    def _laufen():
        try:
            verbindung, _ = lauscher.accept()
        except OSError:
            return
        with verbindung:
            try:
                verbindung.settimeout(10)
                verbindung.recv(4096)
                kopf = b"HTTP/1.1 200 OK" + bytes([13, 10])
                if art == "koerper":
                    verbindung.sendall(kopf + b"Content-Type: text/plain"
                                       + bytes([13, 10, 13, 10]))
                    troepfel = b"x" * 20
                else:
                    troepfel = kopf + b"X-Lang: " + b"y" * 20
                for byte in troepfel:
                    verbindung.sendall(bytes([byte]))
                    time.sleep(0.3)
            except OSError:
                pass
        lauscher.close()

    threading.Thread(target=_laufen, daemon=True).start()
    return lauscher.getsockname()[1]


@pytest.mark.parametrize("art", ["koerper", "kopf"])
def test_troepfelnde_gegenstelle_haelt_die_frist_ein(art):
    from app.services import ai_anhang_service as anh

    port = _troepfel_server(art)
    beginn = time.monotonic()
    with pytest.raises(anh.AnhangFehler):
        anh._hole_einmal("http", "troepfel.example", port, "/", "127.0.0.1",
                         beginn + 1.0)
    assert time.monotonic() - beginn < 3.0


# ------------------------------------------------- Befund 4: Art vor dem Koerper

def test_binaerer_inhaltstyp_wird_ohne_lesen_abgelehnt(monkeypatch):
    from app.services import ai_anhang_service as anh

    gelesen = []

    class _Antwort:
        status = 200

        def getheaders(self):
            return [("Content-Type", "application/java-archive"),
                    ("Content-Length", "1500000")]

        def read(self, *_a):
            gelesen.append("read")
            return b""

        read1 = read

    class _Verbindung:
        def __init__(self, host, port, ip, timeout):
            self.sock = None

        def request(self, *_a, **_k):
            pass

        def getresponse(self):
            return _Antwort()

        def close(self):
            pass

    monkeypatch.setattr(anh, "_FesteTlsVerbindung", _Verbindung)
    with pytest.raises(anh.AnhangFehler, match="nicht eingelesen"):
        anh._hole_einmal("https", "x.example", 443, "/a.jar", "93.184.216.34",
                         time.monotonic() + 5)
    assert gelesen == []


# -------------------------------------------------- Befund 5: Audit nennt das Ziel

def test_weiterleitung_nennt_das_ziel_im_audit(monkeypatch):
    from app.services import ai_anhang_service as anh

    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: ["93.184.216.34"])

    def _hole(schema, host, port, pfad, ip, frist):
        if host == "kurz.example":
            return 302, {"location": "https://ziel.example/seite"}, b"", False
        return 200, {"content-type": "text/plain"}, b"Ziel", False

    monkeypatch.setattr(anh, "_hole_einmal", _hole)
    _b, _h, rechner = anh.lies_links("siehe https://kurz.example/x")
    assert rechner == ["ziel.example (Link: kurz.example)"]
