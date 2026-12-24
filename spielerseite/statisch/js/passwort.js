// Ein Kästchen "Passwort anzeigen" unter jedem Feld mit data-passwort. Ohne Skript fehlt nur
// das Kästchen.
document.querySelectorAll("input[data-passwort]").forEach((feld) => {
  const kaestchen = document.createElement("input");
  kaestchen.type = "checkbox";
  const zeile = document.createElement("label");
  zeile.className = "passwort-zeigen";
  zeile.append(kaestchen, " Passwort anzeigen");
  feld.insertAdjacentElement("afterend", zeile);
  kaestchen.addEventListener("change", () => {
    feld.type = kaestchen.checked ? "text" : "password";
  });
  // Beim Absenden wieder verdeckt - sonst merkt sich der Browser es als gewöhnlichen Text.
  if (feld.form) feld.form.addEventListener("submit", () => { feld.type = "password"; });
});
