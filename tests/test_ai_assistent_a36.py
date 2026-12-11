"""KI-Assistent: Weiterrunden, Bilder und Links, Konsolenausgabe, Grenzen.

Kein Test spricht mit der echten API oder dem Netz: Anbieter, DNS und HTTP werden ersetzt.
Das Gewicht liegt auf den Zusagen, die schiefgehen koennten, ohne dass es jemand merkt:

* Ein Link fuehrt nie ins eigene Netz - auch nicht ueber eine Weiterleitung oder einen
  DNS-Namen, der auf eine interne Adresse zeigt (SSRF).
* Ab der zweiten Runde sieht das Modell die erste Frage samt Lage und Bildern noch.
* Folgerunden eines Auftrags verbrauchen kein Stundenkontingent, wohl aber Geld.
"""
import base64

import pytest

PNG = (b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01\x08\x06"
       b"\x00\x00\x00\x1f\x15\xc4\x89\x00\x00\x00\rIDATx\x9cc\xf8\x0f\x00\x00\x01\x01"
       b"\x00\x05\x18\xd8N\x00\x00\x00\x00IEND\xaeB`\x82")


class _Folge:
    def __init__(self, *antworten):
        self.antworten = list(antworten)
        self.gesehen: list = []

    def frage(self, anfrage, schluessel, **_):
        from app.services.ai_provider_service import KiAntwort

        self.gesehen.append(anfrage)
        if self.antworten:
            text, werkzeuge, bloecke = self.antworten.pop(0)
        else:
            text, werkzeuge, bloecke = "Fertig.", [], []
        return KiAntwort(text=text, modell=anfrage.modell, tokens_ein=300, tokens_aus=120,
                         werkzeug_aufrufe=list(werkzeuge),
                         abbruchgrund="werkzeug" if werkzeuge else "ende",
                         bloecke=list(bloecke))


def _bereite_vor(db, monkeypatch, attrappe, **einstellungen):
    from app.services import ai_provider_service, ai_settings_service as ais

    ais.setze_schluessel(db, "sk-ant-api03-TEST-1234567890")
    ais.speichere(db, {"aktiv": True, **einstellungen})
    monkeypatch.setitem(ai_provider_service.ANBIETER, "anthropic", attrappe)


def _nutzer(db, rolle="super_admin", name="a36"):
    from app.core.security import hash_password
    from app.models.user import User

    person = User(username=name, password_hash=hash_password("Egal12345!"),
                  role=rolle, is_active=True)
    db.add(person)
    db.commit()
    db.refresh(person)
    return person


def _server(db, tmp_path, *, slug: str, port: int):
    from app.models.server import Server

    basis = tmp_path / slug
    basis.mkdir(parents=True, exist_ok=True)
    (basis / "server.properties").write_text("level-name=world\nview-distance=10\n",
                                             encoding="utf-8")
    server = Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                    base_path=str(basis), port=port, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                    memory_min_mb=1024, memory_max_mb=4096)
    db.add(server)
    db.commit()
    db.refresh(server)
    return server


# ------------------------------------------------------------------- SSRF / Links

@pytest.mark.parametrize("url", [
    "file:///etc/passwd", "ftp://example.com/x", "gopher://example.com/",
    "http://nutzer:geheim@example.com/", "http://example.com:8080/",
    "https://example.com:22/", "http:///ohne-rechner",
])
def test_link_url_wird_abgewiesen(url):
    from app.services import ai_anhang_service as anh

    with pytest.raises(anh.AnhangFehler):
        anh._pruefe_url(url)


@pytest.mark.parametrize("adressen", [
    ["127.0.0.1"], ["10.0.0.5"], ["192.168.178.20"], ["172.16.3.4"],
    ["169.254.169.254"], ["100.64.1.1"], ["0.0.0.0"], ["::1"], ["fe80::1"],
    ["fd00::1"], ["::ffff:127.0.0.1"], ["::ffff:192.168.1.1"],
    # Eine oeffentliche und eine interne Antwort: ALLE muessen oeffentlich sein.
    ["93.184.216.34", "192.168.1.10"],
])
def test_interne_adressen_werden_nicht_angefragt(monkeypatch, adressen):
    from app.services import ai_anhang_service as anh

    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: list(adressen))
    geholt = []
    monkeypatch.setattr(anh, "_hole_einmal",
                        lambda *a, **k: geholt.append(a) or (200, {}, b"x", False))
    with pytest.raises(anh.AnhangFehler, match="eigenen Netz"):
        anh.lade_link("https://harmlos.example/seite")
    assert not geholt, "Mit einer internen Adresse darf gar nicht verbunden werden"


def test_weiterleitung_ins_heimnetz_wird_abgewiesen(monkeypatch):
    from app.services import ai_anhang_service as anh

    dns = {"gut.example": ["93.184.216.34"], "boese.example": ["192.168.1.10"]}
    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: dns[host])
    geholt = []

    def _hole(schema, host, port, pfad, ip, frist):
        geholt.append((host, ip))
        return 302, {"location": "http://boese.example/admin"}, b"", False

    monkeypatch.setattr(anh, "_hole_einmal", _hole)
    with pytest.raises(anh.AnhangFehler, match="eigenen Netz"):
        anh.lade_link("https://gut.example/")
    assert geholt == [("gut.example", "93.184.216.34")]


def test_endlose_weiterleitung_endet(monkeypatch):
    from app.services import ai_anhang_service as anh

    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: ["93.184.216.34"])
    monkeypatch.setattr(anh, "_hole_einmal", lambda *a: (301, {"location": "/wieder"},
                                                         b"", False))
    with pytest.raises(anh.AnhangFehler, match="Weiterleitungen"):
        anh.lade_link("https://gut.example/")


def test_verbunden_wird_mit_der_gepruefen_adresse(monkeypatch):
    """Gegen DNS-Rebinding: die Verbindung geht an die IP, die geprueft wurde."""
    from app.services import ai_anhang_service as anh

    aufrufe = iter([["93.184.216.34"], ["127.0.0.1"]])
    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: next(aufrufe))
    gesehen = {}

    def _hole(schema, host, port, pfad, ip, frist):
        gesehen.update(host=host, ip=ip, port=port, pfad=pfad)
        return 200, {"content-type": "text/plain"}, b"Hallo Welt", False

    monkeypatch.setattr(anh, "_hole_einmal", _hole)
    gelesen = anh.lade_link("https://gut.example/a?b=1")
    assert gesehen == {"host": "gut.example", "ip": "93.184.216.34", "port": 443,
                       "pfad": "/a?b=1"}
    assert gelesen["text"] == "Hallo Welt"


def test_html_wird_zu_text_und_gesaeubert(monkeypatch):
    from app.services import ai_anhang_service as anh

    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: ["93.184.216.34"])
    seite = (b"<html><head><title>Paper Lag</title><script>var geheim=1;</script>"
             b"<style>p{}</style></head><body><h1>Lag beheben</h1>"
             b"<p>Setze view-distance auf 8. Server 192.168.1.20 neu starten.</p>"
             b"</body></html>")
    monkeypatch.setattr(anh, "_hole_einmal",
                        lambda *a: (200, {"content-type": "text/html; charset=utf-8"},
                                    seite, False))
    bloecke, hinweise, rechner = anh.lies_links(
        "Lies bitte https://docs.example/lag). Danke")
    assert rechner == ["docs.example"]
    text = bloecke[0]["text"]
    assert "Lag beheben" in text and "view-distance auf 8" in text
    assert "Paper Lag" in text
    assert "geheim" not in text and "p{}" not in text
    assert "192.168.1.20" not in text, "IP-Adressen gehen nie hinaus"
    assert any("gelesen" in h for h in hinweise)


def test_fehlgeschlagener_link_wird_dem_modell_gemeldet(monkeypatch):
    from app.services import ai_anhang_service as anh

    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: ["10.1.1.1"])
    bloecke, hinweise, rechner = anh.lies_links("siehe http://intern.example/")
    assert rechner == ["intern.example (nicht gelesen)"]  # Audit nennt auch Fehlschlaege
    assert "NICHT gelesen" in bloecke[0]["text"]
    assert hinweise and "nicht gelesen" in hinweise[0].lower()


def test_binaerdatei_wird_nicht_eingelesen(monkeypatch):
    from app.services import ai_anhang_service as anh

    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: ["93.184.216.34"])
    monkeypatch.setattr(anh, "_hole_einmal",
                        lambda *a: (200, {"content-type": "application/zip"}, b"PK\x03\x04",
                                    False))
    with pytest.raises(anh.AnhangFehler, match="nicht eingelesen"):
        anh.lade_link("https://gut.example/x.zip")


def test_bild_hinter_link_wird_bildblock(monkeypatch):
    from app.services import ai_anhang_service as anh

    monkeypatch.setattr(anh, "_aufloesen", lambda host, port: ["93.184.216.34"])
    monkeypatch.setattr(anh, "_hole_einmal",
                        lambda *a: (200, {"content-type": "image/png"}, PNG, False))
    bloecke, _h, _r = anh.lies_links("https://bilder.example/fehler.png")
    assert any(b.get("type") == "image" for b in bloecke)


def test_links_werden_begrenzt_und_entdoppelt():
    from app.services import ai_anhang_service as anh

    text = " ".join(f"https://a{i}.example/" for i in range(6)) + " https://a0.example/"
    assert anh.finde_links(text) == [f"https://a{i}.example/"
                                     for i in range(anh.MAX_LINKS)]


# ------------------------------------------------------------------------ Bilder

def test_bild_wird_an_den_ersten_bytes_erkannt():
    from app.services import ai_anhang_service as anh

    roh = "data:image/jpeg;base64," + base64.b64encode(PNG).decode()
    block = anh.pruefe_bilder([{"name": "x.jpg", "daten": roh}])[0]
    assert block["source"]["media_type"] == "image/png", \
        "Der mitgeschickte Typ wird nicht geglaubt"
    assert block["source"]["type"] == "base64"


@pytest.mark.parametrize("daten, meldung", [
    (base64.b64encode(b"<svg onload=alert(1)>").decode(), "kein PNG"),
    ("%%%kein-base64%%%", "nicht lesen"),
])
def test_unbrauchbare_bilder_werden_abgewiesen(daten, meldung):
    from app.services import ai_anhang_service as anh

    with pytest.raises(anh.AnhangFehler, match=meldung):
        anh.pruefe_bilder([{"daten": daten}])


def test_zu_viele_und_zu_grosse_bilder(monkeypatch):
    from app.services import ai_anhang_service as anh

    eins = {"daten": base64.b64encode(PNG).decode()}
    with pytest.raises(anh.AnhangFehler, match="Hoechstens"):
        anh.pruefe_bilder([eins] * (anh.MAX_BILDER + 1))
    monkeypatch.setattr(anh, "MAX_BILD_BYTES", 10)
    with pytest.raises(anh.AnhangFehler, match="zu gross"):
        anh.pruefe_bilder([eins])


def test_bild_zaehlt_pauschal_in_der_vorbuchung():
    from app.services import ai_service

    gross = {"type": "image", "source": {"type": "base64", "media_type": "image/png",
                                         "data": "A" * 4_000_000}}
    assert ai_service._zeichen([gross, {"type": "text", "text": "abc"}]) == \
        ai_service.BILD_ZEICHEN + 3


# ------------------------------------------------------------- Konsolenausgabe

def test_konsolenbefehl_liefert_marke_und_konsole_lesen_die_ausgabe(
        client, monkeypatch, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas
    from app.services import process_service
    from app.services.console_service import console_service

    with SessionLocal() as db:
        person = _nutzer(db, name="a36k1")
        server = _server(db, tmp_path, slug="a36k1", port=25961)
        console_service.append_output(server.id, "[Server] alte Zeile")

        def _senden(db_, srv, befehl, user_id, **_):
            console_service.append_output(srv.id, f"> {befehl}")
            console_service.append_output(srv.id, "There are 2 of a max of 20 players")
            return True, "Gesendet. Der Server antwortet: There are 2"

        monkeypatch.setattr(process_service, "send_console_command", _senden)
        daten = aas._tue_befehl(db, person, server, {"befehl": "list"})
        assert isinstance(daten["konsolen_marke"], int)

        console_service.append_output(server.id, "spaeter: Spieler Anna, Bob")
        gelesen = aas._fuehre_lesend_aus(db, person, "konsole_lesen",
                                         {"server_id": server.id,
                                          "seit_letztem_befehl": True})
        assert gelesen["befehl"] == "list"
        text = " ".join(gelesen["zeilen"])
        assert "alte Zeile" not in text
        assert "> list" in text and "Anna, Bob" in text

        letzte = aas._fuehre_lesend_aus(db, person, "konsole_lesen",
                                        {"server_id": server.id, "zeilen": 2})
        assert letzte["anzahl"] == 2 and "Anna" in letzte["zeilen"][-1]


def test_konsole_lesen_ohne_befehl_sagt_es(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, name="a36k2")
        server = _server(db, tmp_path, slug="a36k2", port=25962)
        # Jeder Test hat eine frische Datenbank, die IDs wiederholen sich - der Speicher
        # der letzten Befehle lebt aber im Prozess.
        aas._LETZTE_BEFEHLE.clear()
        daten = aas._fuehre_lesend_aus(db, person, "konsole_lesen",
                                       {"server_id": server.id,
                                        "seit_letztem_befehl": True})
    assert "noch kein Befehl" in daten["fehler"]


def test_konsole_lesen_braucht_sichtrecht(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        fremder = _nutzer(db, rolle="moderator", name="a36k3")
        server = _server(db, tmp_path, slug="a36k3", port=25963)
        daten = aas._fuehre_lesend_aus(db, fremder, "konsole_lesen",
                                       {"server_id": server.id})
    assert "gibt keinen Server" in daten["fehler"]


# ------------------------------------------------------------- Agenten-Schleife

def test_zweite_runde_kennt_frage_lage_bild_und_denkbloecke(client, monkeypatch, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, name="a36s1")
        server = _server(db, tmp_path, slug="a36s1", port=25964)
        roh = [{"type": "thinking", "thinking": "", "signature": "sig-123"},
               {"type": "text", "text": "Ich sehe nach."},
               {"type": "tool_use", "id": "tu_1", "name": "server_details",
                "input": {"server_id": server.id}}]
        attrappe = _Folge(("Ich sehe nach.",
                           [{"name": "server_details", "eingabe": {"server_id": server.id},
                             "id": "tu_1"}], roh),
                          ("Der Server ist gestoppt.", [], []))
        _bereite_vor(db, monkeypatch, attrappe)
        bild = {"type": "image", "source": {"type": "base64", "media_type": "image/png",
                                            "data": base64.b64encode(PNG).decode()}}
        ergebnis = aas.beauftrage(db, user=person, nachricht="Warum laggt der Server?",
                                  anhaenge=[bild])

    assert len(attrappe.gesehen) == 2
    zweite = attrappe.gesehen[1].nachrichten
    erste_frage = zweite[0]["inhalt"]
    texte = " ".join(b.get("text", "") for b in erste_frage if isinstance(b, dict))
    assert "Warum laggt der Server?" in texte
    assert "a36s1" in texte, "Die Lage der ersten Runde fehlt in Runde zwei"
    assert any(b.get("type") == "image" for b in erste_frage)
    assert zweite[1]["inhalt"] == roh, "Der Assistenten-Zug muss unveraendert zurueck"
    assert zweite[2]["inhalt"][0]["type"] == "tool_result"
    # Und die erste Runde ist bis auf das Werkzeugergebnis dieselbe Folge.
    assert attrappe.gesehen[0].nachrichten[0]["inhalt"] == erste_frage
    assert ergebnis["verbrauch"]["runden"] == 2
    assert ergebnis["verbrauch"]["tokens_ein"] == 600


def test_folgerunden_zaehlen_nicht_gegen_das_stundenkontingent(
        client, monkeypatch, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas
    from app.services import ai_budget_service

    with SessionLocal() as db:
        person = _nutzer(db, name="a36s2")
        server = _server(db, tmp_path, slug="a36s2", port=25965)
        nachsehen = [("Nachsehen.", [{"name": "server_details",
                                      "eingabe": {"server_id": server.id},
                                      "id": f"tu_{i}"}], []) for i in range(3)]
        attrappe = _Folge(*nachsehen, ("Fertig.", [], []))
        _bereite_vor(db, monkeypatch, attrappe, limit_stunde=1, limit_tag=1)

        ergebnis = aas.beauftrage(db, user=person, nachricht="Pruefe den Server.")
        assert len(attrappe.gesehen) == 4
        stand = ai_budget_service.kontingent(
            db, user=person, einstellungen={"limit_stunde": 1, "limit_tag": 1})
        assert stand["stunde"] == 1, "Nur die erste Runde zaehlt als Auftrag"
        # Die Folgerunden kosten trotzdem Geld und stehen im Protokoll.
        assert any(z["funktion"] == ai_budget_service.FOLGERUNDE
                   for z in ai_budget_service.verbrauch_je_funktion(db))
        # Der naechste Auftrag scheitert am Kontingent.
        from app.services import ai_service
        with pytest.raises(ai_service.KiAbgelehnt, match="Stundenkontingent"):
            aas.beauftrage(db, user=person, nachricht="Pruefe den Server noch mal.")
    assert ergebnis["verbrauch"]["runden"] == 4


def test_abbruch_verhindert_weitere_runden(client, monkeypatch, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, name="a36s3")
        server = _server(db, tmp_path, slug="a36s3", port=25966)
        nachsehen = [("Nachsehen.", [{"name": "server_details",
                                      "eingabe": {"server_id": server.id},
                                      "id": f"tu_{i}"}], []) for i in range(5)]
        attrappe = _Folge(*nachsehen)
        _bereite_vor(db, monkeypatch, attrappe)
        aas.fordere_abbruch(person.id, "lauf-1")
        ergebnis = aas.beauftrage(db, user=person, nachricht="Pruefe den Server.",
                                  abgebrochen=lambda: aas.ist_abgebrochen(person.id,
                                                                          "lauf-1"))
        aas.vergiss_abbruch(person.id, "lauf-1")
    assert len(attrappe.gesehen) == 1
    assert any("Abgebrochen" in h for h in ergebnis["hinweise"])
    assert not aas.ist_abgebrochen(person.id, "lauf-1")


def test_rundengrenze_ist_einstellbar(client, monkeypatch, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_agent_service as aas

    with SessionLocal() as db:
        person = _nutzer(db, name="a36s4")
        server = _server(db, tmp_path, slug="a36s4", port=25967)
        nachsehen = [("Nachsehen.", [{"name": "server_details",
                                      "eingabe": {"server_id": server.id},
                                      "id": f"tu_{i}"}], []) for i in range(10)]
        attrappe = _Folge(*nachsehen)
        _bereite_vor(db, monkeypatch, attrappe, agent_max_schritte=3,
                     agent_max_tokens=99_999_999)
        ergebnis = aas.beauftrage(db, user=person, nachricht="Pruefe den Server.")
    assert len(attrappe.gesehen) == 3
    assert attrappe.gesehen[0].max_tokens == 32_000, "Die Obergrenze wird gedeckelt"
    assert any("Grenze von 3" in h for h in ergebnis["hinweise"])


def test_auftrag_route_nimmt_bild_und_speichert_nur_vermerk(client, monkeypatch):
    from app.db.session import SessionLocal

    attrappe = _Folge(("Auf dem Bild ist ein Absturz zu sehen.", [], []))
    with SessionLocal() as db:
        _bereite_vor(db, monkeypatch, attrappe)
    antwort = client.post("/login", data={"username": "admin", "password": "admin123!"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    antwort = client.post("/api/ki/auftrag", json={
        "nachricht": "Was zeigt dieser Screenshot vom Server?", "lauf_id": "abc",
        "bilder": [{"name": "s.png", "daten": base64.b64encode(PNG).decode()}]})
    assert antwort.status_code == 200, antwort.text
    daten = antwort.json()
    assert daten["verbrauch"]["runden"] == 1
    gesendet = attrappe.gesehen[0].nachrichten[-1]["inhalt"]
    assert any(b.get("type") == "image" for b in gesendet)

    geladen = client.get(f"/api/ki/chats/{daten['chat_id']}").json()
    frage = geladen["nachrichten"][0]["inhalt"]
    assert "[1 Bild(er) angehaengt]" in frage
    assert "iVBOR" not in frage, "Bilddaten gehoeren nicht ins Gespraech"

    verbrauch = client.get("/api/ki/verbrauch")
    assert verbrauch.status_code == 200
    assert "kontingent" in verbrauch.json()

    falsch = client.post("/api/ki/auftrag", json={
        "nachricht": "Server?", "bilder": [{"daten": "PHN2Zz4="}]})
    assert falsch.status_code == 400
