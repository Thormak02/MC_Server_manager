// Jedes Formular dieser Seite geht nur einmal hinaus: Ein Doppelklick zeigte sonst die zweite
// Antwort ("Der Code gilt nicht mehr"), obwohl die erste geklappt hat. Kommt die Seite über
// die Zurück-Taste wieder, geht es von vorn.
document.querySelectorAll('main form[method="post"]').forEach((formular) => {
  formular.addEventListener("submit", (ereignis) => {
    if (formular.dataset.unterwegs) {
      ereignis.preventDefault();
      return;
    }
    formular.dataset.unterwegs = "1";
  });
});
window.addEventListener("pageshow", () => {
  document.querySelectorAll("form[data-unterwegs]").forEach((formular) => {
    delete formular.dataset.unterwegs;
  });
});
