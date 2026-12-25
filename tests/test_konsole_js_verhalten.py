"""Verhalten von console.js im Browser, mit Node und einem kleinen DOM-Ersatz.

Ohne Node werden die Tests uebersprungen - sie pruefen dann nichts, statt falsche
Sicherheit zu geben.

Geprueft wird:

* **Der Verlauf gehoert dem Nutzer, nicht dem Browser.** Wer sich im selben Browser
  nach einem Admin anmeldet, darf dessen Befehle (etwa mit Passwort) nicht mit Pfeil
  hoch oder Tab zurueckholen.
* **Ein Websocket, der nie zustande kommt, wird gemeldet.** Sonst haelt der Betreiber
  die gerenderte Vorgeschichte fuer live.
* **Die Ausgabe wird erst geleert, wenn die Vorgeschichte wirklich kommt.** Bei
  abgelaufener Sitzung (1008 gleich nach dem Verbinden) bleibt die Seite stehen.
"""
import json
import shutil
import subprocess
from pathlib import Path

import pytest

KONSOLE = Path("app/web/static/js/console.js").resolve()

TREIBER = r"""
const vm = require("vm");
const fs = require("fs");
const [skript, szenario] = process.argv.slice(2);
const code = fs.readFileSync(skript, "utf-8");

class El {
  constructor(id) {
    this.id = id; this.children = []; this.handlers = {}; this.hidden = false;
    this.value = ""; this.scrollTop = 0; this.clientHeight = 100; this.textContent = "";
    this.className = ""; this.selectionStart = null; this.parentNode = null;
    this.classList = { toggle() {}, add() {}, remove() {} };
  }
  get scrollHeight() { return this.children.length * 10; }
  get childElementCount() { return this.children.length; }
  get firstElementChild() { return this.children[0] || null; }
  get firstChild() { return this.children[0] || null; }
  get offsetHeight() { return 10; }
  appendChild(c) { this.children.push(c); c.parentNode = this; return c; }
  removeChild(c) { this.children = this.children.filter((x) => x !== c); return c; }
  addEventListener(t, f) { (this.handlers[t] = this.handlers[t] || []).push(f); }
  fire(t, ev) { (this.handlers[t] || []).forEach((f) => f(ev)); }
  getAttribute(n) { return n === "action" ? "/servers/5/console/command" : null; }
  focus() {}
  setSelectionRange() {}
}

const speicher = new Map();
const localStorage = {
  getItem: (k) => (speicher.has(k) ? speicher.get(k) : null),
  setItem: (k, v) => { speicher.set(k, String(v)); },
  removeItem: (k) => { speicher.delete(k); },
};

let sockets = [];
let timer = [];
class FakeSocket {
  constructor(url) { this.url = url; sockets.push(this); }
}

let seite = null;
function starte(nutzerId, vorher) {
  const els = {};
  for (const id of ["console-output", "konsole-fenster", "konsole-pausiert",
                    "konsole-zeile", "console-command"]) {
    els[id] = new El(id);
  }
  for (const text of vorher || []) {
    const z = new El(null); z.textContent = text; els["console-output"].appendChild(z);
  }
  sockets = [];
  timer = [];
  globalThis.document = {
    getElementById: (id) => els[id] || null,
    createElement: () => new El(null),
  };
  globalThis.WebSocket = FakeSocket;
  globalThis.fetch = () => Promise.resolve({
    status: 200, ok: true, json: () => Promise.resolve({ ok: true }),
  });
  globalThis.window = {
    MCSM_CONSOLE_SERVER_ID: 5,
    MCSM_CONSOLE_USER_ID: nutzerId,
    localStorage,
    location: { protocol: "http:", host: "manager.test" },
    setTimeout: (f, ms) => { timer.push(f); return timer.length; },
    matchMedia: () => ({ matches: false }),
    getSelection: () => "",
  };
  vm.runInThisContext(code);
  seite = els;
  return els;
}

function taste(key) {
  seite["console-command"].fire("keydown", { key, isComposing: false, preventDefault() {} });
}
function zeilen() {
  return seite["console-output"].children.map((z) => z.textContent);
}
function naechsterTimer() {
  const f = timer.shift();
  if (f) { f(); }
}

const raus = {};
if (szenario === "verlauf") {
  // Alter Schluessel ohne Nutzer (aus der Fassung davor) liegt noch im Browser.
  localStorage.setItem("mcsm-konsole-verlauf-5", JSON.stringify(["alt passwort geheim"]));
  starte(1, []);
  seite["console-command"].value = "lp user Ana password geheim";
  taste("Enter");
  starte(2, []);
  taste("ArrowUp");
  raus.andererNutzer = seite["console-command"].value;
  seite["console-command"].value = "l";
  seite["console-command"].selectionStart = 1;
  taste("Tab");
  raus.andererNutzerTab = seite["console-command"].value;
  starte(1, []);
  taste("ArrowUp");
  raus.selberNutzer = seite["console-command"].value;
  raus.schluessel = Array.from(speicher.keys());
} else if (szenario === "fehlversuche") {
  starte(1, ["alt 1"]);
  sockets[0].onclose({ code: 1006 });
  raus.nachEinem = zeilen();
  naechsterTimer();
  sockets[1].onclose({ code: 1006 });
  raus.nachZwei = zeilen();
  naechsterTimer();
  sockets[2].onclose({ code: 1006 });
  raus.nachDrei = zeilen();
} else if (szenario === "abgelehnt") {
  starte(1, ["alt 1", "alt 2"]);
  sockets[0].onopen();
  sockets[0].onclose({ code: 1008 });
  raus.zeilen = zeilen();
  raus.timer = timer.length;
} else if (szenario === "vorgeschichte") {
  starte(1, ["alt 1"]);
  sockets[0].onopen();
  sockets[0].onmessage({ data: "alt 1" });
  sockets[0].onmessage({ data: "neu" });
  raus.zeilen = zeilen();
}
setTimeout(() => console.log(JSON.stringify(raus)), 0);
"""


def _lauf(tmp_path, szenario):
    node = shutil.which("node")
    if not node:
        pytest.skip("Node ist nicht installiert")
    treiber = tmp_path / "treiber.cjs"
    treiber.write_text(TREIBER, encoding="utf-8")
    ergebnis = subprocess.run(
        [node, str(treiber), str(KONSOLE), szenario],
        capture_output=True, text=True, encoding="utf-8", timeout=60)
    assert ergebnis.returncode == 0, ergebnis.stderr
    return json.loads(ergebnis.stdout.strip().splitlines()[-1])


def test_verlauf_gehoert_dem_nutzer_nicht_dem_browser(tmp_path):
    raus = _lauf(tmp_path, "verlauf")
    # Ein anderer Nutzer im selben Browser bekommt nichts zurueck ...
    assert raus["andererNutzer"] == ""
    assert raus["andererNutzerTab"] == "l"
    # ... derselbe Nutzer schon.
    assert raus["selberNutzer"] == "lp user Ana password geheim"
    # Der alte Schluessel ohne Nutzer ist weg (sonst laege dort Fremdes herum).
    assert "mcsm-konsole-verlauf-5" not in raus["schluessel"]


def test_websocket_der_nie_zustande_kommt_wird_gemeldet(tmp_path):
    raus = _lauf(tmp_path, "fehlversuche")
    assert raus["nachEinem"] == ["alt 1"]
    meldungen = [z for z in raus["nachZwei"] if z.startswith("[SYSTEM]")]
    assert len(meldungen) == 1
    assert "nicht verbunden" in meldungen[0]
    # Nicht bei jedem weiteren Versuch noch eine Zeile.
    assert raus["nachDrei"] == raus["nachZwei"]


def test_abgelehnte_verbindung_laesst_die_vorgeschichte_stehen(tmp_path):
    raus = _lauf(tmp_path, "abgelehnt")
    assert raus["zeilen"][:2] == ["alt 1", "alt 2"]
    assert raus["zeilen"][-1].startswith("[SYSTEM] Keine Live-Ausgabe mehr")
    assert raus["timer"] == 0


def test_vorgeschichte_ersetzt_die_ausgabe_ohne_doppelte_zeilen(tmp_path):
    raus = _lauf(tmp_path, "vorgeschichte")
    assert raus["zeilen"] == ["alt 1", "neu"]
