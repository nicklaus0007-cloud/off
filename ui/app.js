const $ = id => document.getElementById(id)
const dialog = document.querySelector("dialog")
const invoke = (cmd, args) => window.__TAURI__.core.invoke(cmd, args)
const format = bytes => (bytes / 1048576).toLocaleString("fr-FR", {maximumFractionDigits: 2}) + " Mo"
const norm = s => s.normalize("NFD").replace(/[\u0300-\u036f]/g,"").toLowerCase()
let data = []
function draw() {
  const count = data.reduce((n,f) => n + f.documents.length, 0)
  $("stats").textContent = count + " PDF  ·  " + format(data.reduce((n,f) => n + f.bytes, 0))
  const list = $("list")
  list.replaceChildren()
  const term = norm($("search").value.trim())
  for (const f of data) {
    const matches = f.documents.filter(d => norm(d).includes(term))
    if (!norm(f.name).includes(term) && !matches.length) continue
    const button = document.createElement("button")
    const title = document.createElement("span")
    const info = document.createElement("small")
    title.textContent = f.name
    info.textContent = term && matches.length ? matches.join(" · ") :
      f.documents.length + " PDF  ·  " + format(f.bytes) + (f.pages ? "  ·  Brouillon (" + f.pages + ")" : "")
    title.append(info)
    button.append(title)
    button.onclick = () => openFolder(f.name)
    list.append(button)
  }
  if (!data.length) list.innerHTML = "<article><h2>Votre premier scan</h2><p>Créez un dossier, puis photographiez vos pages. Vos scans restent privés sur cet appareil. Vous pouvez en enregistrer une copie dans Téléchargements.</p></article>"
  else if (!list.children.length) list.textContent = "Aucun résultat"
}
async function refresh() {
  try {
    data = await invoke("folders")
    $("error").textContent = ""
    draw()
  } catch (e) { $("error").textContent = String(e) }
}
async function openFolder(name) {
  try { await invoke("open_folder", {name}) }
  catch (e) { $("error").textContent = String(e) }
}
$("new").onclick = () => { $("name").value = ""; dialog.showModal(); $("name").focus() }
$("cancel").onclick = () => dialog.close()
document.querySelector("form").onsubmit = e => {
  e.preventDefault()
  dialog.close()
  openFolder($("name").value)
}
$("search").oninput = draw
window.addEventListener("focus", refresh)
document.addEventListener("visibilitychange", () => { if (!document.hidden) refresh() })
refresh()
