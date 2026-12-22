"use strict"
// Chargé avant la page : le bon thème s'affiche dès la première image. Choix : "light", "dark" ou "" (téléphone)
const Theme = (() => {
  const phone = matchMedia("(prefers-color-scheme:dark)")
  const get = () => { try { return localStorage.getItem("theme") || "" } catch { return "" } }
  const apply = () => { document.documentElement.dataset.theme = get() || (phone.matches ? "dark" : "light") }
  phone.addEventListener("change", apply)
  apply()
  return {get, set(value) { localStorage.setItem("theme", value); apply() }}
})()
