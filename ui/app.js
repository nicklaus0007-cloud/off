"use strict"
const $ = s => document.querySelector(s)
const invoke = (cmd, args) => window.__TAURI__.core.invoke(cmd, args)
const run = (op, args = {}) => invoke("native", {op, args})
const h = (tag, props = {}, ...kids) => {
  const e = document.createElement(tag)
  for (const [k, v] of Object.entries(props)) {
    if (v === undefined || v === null || v === false) continue
    if (k.startsWith("on")) e[k] = v
    else if (k === "class") e.className = v
    else if (k === "value") e.value = v
    else e.setAttribute(k, v === true ? "" : v)
  }
  e.append(...kids.flat().filter(k => k !== null && k !== undefined && k !== false))
  return e
}
const fold = s => s.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase()
const size = b => b < 1e5 ? Math.max(1, Math.round(b / 1024)) + " Ko" : (b / 1048576).toLocaleString("fr-FR", {maximumFractionDigits: 1}) + " Mo"
const day = t => new Date(t).toLocaleDateString("fr-FR", {day: "numeric", month: "short", year: "numeric"})
const message = e => String(e && e.message || e).replace(/^.*?Plugin[^:]*: /, "")
const DEFAULT = "Mes scans"

let folders = [], screens = [{name: "home"}], sheetDone = null, ignorePop = null, toastTimer

const docs = () => folders.flatMap(f => f.documents.map(d => ({...d, folder: f.name})))
const recent = () => docs().sort((a, b) => b.modified - a.modified)
const find = id => docs().find(d => d.id === id)
const load = async () => { folders = await invoke("folders") }

// Retours visuels
function toast(text) {
  const t = $("#toast"); t.textContent = text; t.hidden = false
  clearTimeout(toastTimer); toastTimer = setTimeout(() => t.hidden = true, 4200)
}
let working = 0
async function busy(label, job) {
  const box = $("#busy"), p = box.querySelector("p")
  p.textContent = label; working++
  const show = setTimeout(() => box.hidden = false, 180)
  const poll = setInterval(async () => {
    try { const r = await run("progress"); if (r.text) p.textContent = r.text } catch {}
  }, 700)
  try { return await job() }
  catch (e) { toast(message(e)); return null }
  finally { clearTimeout(show); clearInterval(poll); if (!--working) box.hidden = true }
}

// Navigation : chaque écran et chaque panneau est une étape de l'historique, donc du bouton Retour
function go(name, arg) { screens.push({name, arg}); history.pushState({}, ""); draw() }
const back = () => history.back()
function swap(name, arg) { screens[screens.length - 1] = {name, arg}; draw() }
/** Revient à l'accueil puis ouvre un écran. */
async function restart(name, arg) {
  const n = screens.length - 1
  if (n > 0) await new Promise(r => { ignorePop = r; history.go(-n) })
  screens = [{name: "home"}]
  if (name) go(name, arg); else draw()
}
window.addEventListener("popstate", () => {
  if (ignorePop) { const r = ignorePop; ignorePop = null; r(); return }
  if (sheetDone) { hideSheet(null); return }
  if (screens.length > 1) screens.pop()
  draw()
})
// Le bouton touché garde le focus, ce qui annulerait aria-hidden : le focus passe d'abord au panneau
const mute = on => { if (on) $("#sheet").focus(); for (const e of [$("#view"), $("#tabs")]) on ? e.setAttribute("aria-hidden", "true") : e.removeAttribute("aria-hidden") }
function hideSheet(value) {
  mute(false)
  $("#sheet").hidden = $("#shade").hidden = true; $("#sheet").textContent = ""
  const r = sheetDone; sheetDone = null; r(value)
}
/** Panneau du bas. build(close) renvoie le contenu ; la promesse donne la valeur choisie, ou null. */
function sheet(title, build) {
  return new Promise(resolve => {
    let closing = false
    const close = value => {
      if (closing) return
      closing = true
      ignorePop = () => hideSheet(value)
      history.back()
    }
    history.pushState({}, "")
    sheetDone = resolve
    $("#sheet").replaceChildrenSafe(h("h2", {}, title), build(close))
    $("#sheet").setAttribute("aria-label", title)
    $("#sheet").hidden = $("#shade").hidden = false
    mute(true)
    $("#shade").onclick = () => close(null)
    const first = $("#sheet input[type=text],#sheet input[type=password]")
    if (first) { first.focus(); first.select() }
  })
}
// Element.replaceChildren manque aux anciennes WebView
Element.prototype.replaceChildrenSafe = function (...kids) { this.textContent = ""; this.append(...kids.flat().filter(Boolean)) }

const choose = (title, items) => sheet(title, close => h("div", {}, items.map(i =>
  h("button", {class: "row" + (i.danger ? " danger" : ""), onclick: () => close(i.value)},
    h("span", {class: "badge", style: i.danger ? "color:var(--danger)" : ""}, icon(i.icon)),
    h("span", {class: "name"}, h("b", {}, i.label), i.sub && h("small", {}, i.sub))))))
const ask = (title, o = {}) => sheet(title, close => h("form", {onsubmit: e => { e.preventDefault(); const v = e.target.elements.v.value; if (v.trim()) close(v.trim()) }},
  o.help && h("p", {}, o.help),
  h("input", {name: "v", type: o.type || "text", value: o.value || "", placeholder: o.hint || "", "aria-label": title, maxlength: o.max || 48, autocomplete: "off", enterkeyhint: "done"}),
  h("button", {class: "main"}, o.ok || "Valider")))
const sure = (title, text, ok) => sheet(title, close => h("div", {}, h("p", {}, text),
  h("button", {class: "main", style: "background:var(--danger)", onclick: () => close(true)}, ok),
  h("button", {class: "plain", onclick: () => close(null)}, "Annuler")))
const today = () => new Date().toLocaleString("fr-FR", {day: "2-digit", month: "2-digit", year: "numeric", hour: "2-digit", minute: "2-digit"}).replace(/\//g, "-").replace(/[ ,]+/, " ").replace(":", "h")

// Miniatures, chargées seulement quand elles deviennent visibles
const kept = new Map()
const watcher = new IntersectionObserver(list => {
  for (const e of list) if (e.isIntersecting) { watcher.unobserve(e.target); e.target.loadImage() }
}, {rootMargin: "300px"})
function thumb(d, page = 0, max = 320) {
  const box = h("span", {class: "thumb"}), key = d.id + d.modified + page + "-" + max
  const put = r => {
    if (r.locked) box.replaceChildrenSafe(icon("lock"))
    else { box.style.backgroundImage = `url(${r.src})`; box.textContent = "" }
  }
  if (kept.has(key)) { put(kept.get(key)); return box }
  box.append(icon("doc"))
  box.loadImage = async () => {
    try {
      const r = await run("image", {doc: d.id, page, size: max})
      if (kept.size > 120) kept.delete(kept.keys().next().value)
      kept.set(key, r); put(r)
    } catch {}
  }
  watcher.observe(box); return box
}

// Outils, rangés par usage
const TOOLS = [
  {group: "Scanner", color: "teal", items: [
    {id: "document", icon: "doc", name: "Document", go: () => scan("document")},
    {id: "id", icon: "id", name: "Carte d’identité", go: () => scan("id")},
    {id: "book", icon: "book", name: "Livre", go: () => scan("book")},
    {id: "board", icon: "board", name: "Tableau blanc", go: () => scan("board")},
    {id: "photo", icon: "photo", name: "Photo", go: () => scan("photo")},
    {id: "text", icon: "text", name: "Image en texte", go: () => onDoc("Extraire le texte", readText)},
    {id: "import", icon: "import", name: "Importer", go: () => take("any")}]},
  {group: "Convertir un PDF", color: "blue", items: [
    {id: "docx", icon: "word", name: "PDF en Word", go: () => onDoc("PDF en Word", d => convert(d, "docx"))},
    {id: "xlsx", icon: "excel", color: "green", name: "PDF en Excel", go: () => onDoc("PDF en Excel", d => convert(d, "xlsx"))},
    {id: "pptx", icon: "ppt", color: "orange", name: "PDF en PowerPoint", go: () => onDoc("PDF en PowerPoint", d => convert(d, "pptx"))},
    {id: "jpg", icon: "photo", name: "PDF en JPG", go: () => onDoc("PDF en JPG", d => convert(d, "jpg"))},
    {id: "txt", icon: "text", name: "PDF en texte", go: () => onDoc("PDF en texte", d => convert(d, "txt"))}]},
  {group: "Créer un PDF", color: "red", items: [
    {id: "fromword", icon: "word", color: "blue", name: "Word en PDF", go: () => take("docx")},
    {id: "fromexcel", icon: "excel", color: "green", name: "Excel en PDF", go: () => take("xlsx")},
    {id: "fromppt", icon: "ppt", color: "orange", name: "PowerPoint en PDF", go: () => take("pptx")},
    {id: "fromjpg", icon: "photo", name: "JPG en PDF", go: () => take("image")}]},
  {group: "Modifier un PDF", color: "violet", items: [
    {id: "merge", icon: "merge", name: "Fusionner", go: mergeDocs},
    {id: "split", icon: "split", name: "Extraire des pages", go: () => onDoc("Extraire des pages", extract)},
    {id: "organize", icon: "grid", name: "Organiser", go: () => onDoc("Organiser les pages", d => go("organize", d))},
    {id: "rotate", icon: "rotate", name: "Pivoter", go: () => onDoc("Pivoter des pages", d => go("organize", d))},
    {id: "add", icon: "plus", name: "Ajouter des pages", go: () => onDoc("Ajouter des pages", addPages)},
    {id: "annotate", icon: "marker", name: "Annoter", go: () => onDoc("Annoter", d => go("ink", {doc: d, page: 0, tool: "marker"}))},
    {id: "watermark", icon: "drop", name: "Filigrane", go: () => onDoc("Filigrane", watermark)},
    {id: "compress", icon: "compress", name: "Compresser", go: () => onDoc("Compresser", compress)},
    {id: "sheet", icon: "sheet", name: "Plusieurs pages par feuille", go: () => onDoc("Plusieurs pages par feuille", nup)}]},
  {group: "Signer et protéger", color: "rose", items: [
    {id: "sign", icon: "sign", name: "Signer", go: () => onDoc("Signer", d => go("ink", {doc: d, page: 0, tool: "sign"}))},
    {id: "protect", icon: "lock", name: "Mot de passe", go: () => onDoc("Protéger par mot de passe", protect)},
    {id: "unlock", icon: "unlock", name: "Retirer le mot de passe", go: () => onDoc("Retirer le mot de passe", unlock)}]}
]
const TOOL = Object.fromEntries(TOOLS.flatMap(g => g.items.map(i => [i.id, {...i, color: i.color || g.color}])))
const toolButton = t => h("button", {class: "tool", onclick: t.go, style: `--c:var(--${t.color || "accent"})`}, h("i", {}, icon(t.icon)), t.name)

async function scan(mode, append) {
  try {
    const s = await run("scan")
    if (s.pages.length && !append) {
      const c = await choose("Un scan est en cours", [
        {icon: "next", label: "Reprendre", sub: s.pages.length + " page(s) à enregistrer", value: "keep"},
        {icon: "trash", label: "Le supprimer et recommencer", value: "drop", danger: true}])
      if (!c) return
      if (c === "keep") return go("review", {})
      await run("scanClear")
    }
    await shoot(mode, append)
  } catch (e) { toast(message(e)) }
}
/** Ouvre l'appareil photo, puis la vérification des pages. */
async function shoot(mode, append) {
  const r = await run("camera", {mode})
  if (r.how === "gallery") return take("image", append, r.mode)
  const s = await run("scan"), here = screens[screens.length - 1].name === "review"
  if (s.pages.length) here ? draw() : go("review", {append})
}
async function take(kind, append, mode) {
  const top = screens[screens.length - 1], folder = top.name === "folder" ? top.arg : DEFAULT
  const r = await busy("Import en cours…", () => run("pick", {kind, folder, mode: mode || "document"}))
  if (!r || r.cancelled) return null
  if (r.errors.length) toast(r.errors[0])
  await load()
  if (r.pages) { top.name === "review" ? draw() : go("review", {append}); return null }
  if (r.docs.length === 1) { const d = find(r.docs[0]); go("doc", d); return d }
  if (r.docs.length) { toast(r.docs.length + " documents importés"); draw() }
  return null
}

/** Choix d'un document avant un outil. */
async function onDoc(title, action) {
  await load()
  const id = await sheet(title, close => h("div", {},
    h("button", {class: "row", onclick: () => close("import")}, h("span", {class: "badge"}, icon("import")), h("span", {class: "name"}, h("b", {}, "Importer un PDF"), h("small", {}, "Depuis le téléphone, Drive ou OneDrive"))),
    h("button", {class: "row", onclick: () => close("scan")}, h("span", {class: "badge"}, icon("camera")), h("span", {class: "name"}, h("b", {}, "Scanner maintenant"))),
    recent().slice(0, 40).map(d => row(d, () => close(d.id), true))))
  if (!id) return
  if (id === "scan") return scan("document")
  if (id === "import") {
    const r = await busy("Import en cours…", () => run("pick", {kind: "pdf", folder: DEFAULT}))
    if (!r || r.cancelled) return
    if (!r.docs.length) return toast(r.errors[0] || "Aucun document importé")
    await load(); return action(find(r.docs[0]))
  }
  action(find(id))
}
async function finished(r, text) {
  if (!r) return
  await load(); toast(text); await restart("doc", find(r.doc))
}

const convert = async (d, to) => {
  const r = await busy("Conversion en cours…", () => run("convert", {doc: d.id, to}))
  if (!r) return
  await load()
  const names = {docx: "Word", xlsx: "Excel", pptx: "PowerPoint", jpg: "image", txt: "texte"}
  deliver({files: r.files}, r.files.length > 1 ? r.files.length + " images prêtes" : "Fichier " + names[to] + " prêt", r.files.length > 1)
}
/** Que faire du résultat : partager, enregistrer, ouvrir. */
async function deliver(what, title, many) {
  const how = await choose(title, [
    {icon: "share", label: "Partager", sub: "E-mail, messagerie, Drive, OneDrive…", value: "share"},
    {icon: "save", label: "Enregistrer sur le téléphone", sub: "Dossier Téléchargements/OFF", value: "download"},
    !many && {icon: "cloud", label: "Choisir l’emplacement", sub: "Dossier du téléphone ou espace en ligne", value: "saveTo"},
    !many && {icon: "open", label: "Ouvrir avec une autre application", value: "open"},
    what.docs && !many && {icon: "print", label: "Imprimer", value: "print"}].filter(Boolean))
  if (!how) return
  try { const r = await run(how, what); if (r.message) toast(r.message) } catch (e) { toast(message(e)) }
}
async function mergeDocs(first) {
  await load()
  const chosen = first && first.id ? [first.id] : []
  const ids = await sheet("Fusionner", close => {
    const go = h("button", {class: "main", onclick: () => close(chosen.slice())}, "Fusionner")
    const label = () => { go.disabled = chosen.length < 2; go.textContent = chosen.length < 2 ? "Choisis au moins 2 documents" : "Fusionner " + chosen.length + " documents" }
    const list = recent().map(d => {
      const mark = h("span", {class: "badge"}), paint = () => { const n = chosen.indexOf(d.id); mark.textContent = n < 0 ? "" : n + 1 }
      const b = h("button", {class: "row", onclick: () => {
        const n = chosen.indexOf(d.id); n < 0 ? chosen.push(d.id) : chosen.splice(n, 1); list.forEach(x => x.paint()); label()
      }}, thumb(d), h("span", {class: "name"}, h("b", {}, d.title), h("small", {}, size(d.bytes))), mark)
      b.paint = paint; paint(); return b
    })
    label()
    return h("div", {}, h("p", {}, "Touche les documents dans l’ordre voulu."), list.length ? list : h("p", {}, "Aucun document pour le moment."), go)
  })
  if (!ids) return
  const title = await ask("Nom du document", {value: "Fusion " + today()})
  if (title) finished(await busy("Fusion en cours…", () => run("merge", {docs: ids, title, folder: DEFAULT})), "Documents fusionnés")
}
async function extract(d) {
  const range = await ask("Quelles pages extraire ?", {hint: "1-3, 5", help: "Un nouveau document est créé. L’original ne change pas.", ok: "Extraire", max: 200})
  if (range) finished(await busy("Extraction…", () => run("extract", {doc: d.id, range})), "Pages extraites")
}
async function addPages(d) {
  const c = await choose("Ajouter des pages", [{icon: "camera", label: "Scanner", value: "scan"}, {icon: "photo", label: "Importer des images", value: "image"}])
  if (!c) return
  const s = await run("scan")
  if (s.pages.length) return toast("Enregistre d’abord le scan en cours")
  c === "scan" ? scan("document", d.id) : take("image", d.id)
}
async function watermark(d) {
  const text = await ask("Texte du filigrane", {hint: "Copie pour dossier de location", help: "Le texte est répété en travers de chaque page, sur une copie. L’original ne change pas.", ok: "Ajouter"})
  if (text) finished(await busy("Ajout du filigrane…", () => run("watermark", {doc: d.id, text})), "Filigrane ajouté à une copie")
}
const compress = async d => {
  const r = await busy("Compression…", () => run("compress", {doc: d.id}))
  if (r) { await load(); const now = find(r.doc); toast(size(d.bytes) + " réduits à " + size(now.bytes)); restart("doc", now) }
}
async function nup(d) {
  const per = await choose("Pages par feuille A4", [{icon: "sheet", label: "2 pages", value: 2}, {icon: "grid", label: "4 pages", value: 4}])
  if (per) finished(await busy("Mise en page…", () => run("sheet", {doc: d.id, per})), "Planche créée")
}
async function protect(d) {
  const password = await ask("Choisis un mot de passe", {type: "password", help: "Une copie protégée est créée. Sans ce mot de passe, personne ne pourra l’ouvrir, toi non plus.", ok: "Protéger", max: 60})
  if (password) finished(await busy("Protection…", () => run("protect", {doc: d.id, password})), "Copie protégée créée")
}
async function unlock(d) {
  const password = await ask("Mot de passe du document", {type: "password", ok: "Retirer", max: 60})
  if (password) finished(await busy("Déverrouillage…", () => run("unlock", {doc: d.id, password})), "Mot de passe retiré")
}
async function readText(d) {
  const r = await busy("Lecture du texte…", () => run("text", {doc: d.id}))
  if (r) { await load(); go("text", {doc: find(d.id), text: r.text}) }
}
async function docMenu(d) {
  const a = await choose(d.title, [
    {icon: "share", label: "Partager ou enregistrer", value: "share"}, {icon: "pen", label: "Renommer", value: "rename"},
    {icon: "folder", label: "Déplacer", sub: "Dossier actuel : " + d.folder, value: "move"},
    {icon: "trash", label: "Supprimer", value: "delete", danger: true}])
  if (a === "share") return deliver({docs: [d.id]}, d.title)
  let r
  if (a === "rename") { const title = await ask("Nouveau nom", {value: d.title}); if (title) r = await busy("…", () => run("rename", {doc: d.id, title})) }
  if (a === "move") { const folder = await pickFolder(); if (folder) r = await busy("…", () => run("move", {doc: d.id, folder})) }
  if (a === "delete" && await sure("Supprimer ce document ?", "« " + d.title + " » sera effacé définitivement.", "Supprimer")) {
    if (await busy("…", () => run("delete", {docs: [d.id]}))) { await load(); screens[screens.length - 1].name === "doc" ? back() : draw(); toast("Document supprimé") }
  }
  if (r) { await load(); const top = screens[screens.length - 1]; if (top.name === "doc") top.arg = find(r.doc); draw() }
}
async function pickFolder() {
  const names = folders.map(f => f.name); if (!names.includes(DEFAULT)) names.unshift(DEFAULT)
  const f = await choose("Choisir un dossier", [...names.map(n => ({icon: "folder", label: n, value: n})), {icon: "plus", label: "Nouveau dossier", value: "/new"}])
  return f === "/new" ? newFolder() : f
}
async function newFolder() {
  const name = await ask("Nom du dossier", {ok: "Créer"})
  if (!name) return null
  const r = await busy("…", () => run("folderNew", {name})); await load(); return r && r.name
}

// Éléments communs
const row = (d, tap, plain) => {
  const inner = [thumb(d), h("span", {class: "name"}, h("b", {}, d.title), h("small", {}, day(d.modified) + "  ·  " + size(d.bytes) + (plain ? "" : "  ·  " + d.folder)))]
  return plain ? h("button", {class: "row", onclick: tap}, inner) :
    h("div", {class: "row"}, h("button", {onclick: tap}, inner), h("button", {class: "square", "aria-label": "Options de " + d.title, onclick: () => docMenu(d)}, icon("more")))
}
const header = (title, ...right) => h("div", {class: "bar"}, h("button", {class: "square", "aria-label": "Retour", onclick: back}, icon("back")), h("h1", {}, title), right)
const action = (i, name, tap, pressed) => h("button", {onclick: tap, "aria-pressed": pressed === undefined ? null : String(pressed)}, icon(i), name)
const empty = (i, title, text) => h("div", {class: "empty"}, icon(i), h("b", {}, title), text)

const SCREENS = {
  async home(view) {
    await load()
    const s = await run("scan"), list = h("div"), input = h("input", {type: "search", placeholder: "Rechercher un nom, un mot", "aria-label": "Recherche"})
    const body = h("div", {}, h("h2", {}, "Accès rapide"), h("div", {class: "panel grid"}, ["document", "id", "import", "text", "sign", "docx", "merge", "protect"].map(i => toolButton(TOOL[i]))),
      h("h2", {}, "Récents"), docs().length ? h("div", {}, recent().slice(0, 12).map(d => row(d, () => go("doc", d)))) :
        empty("camera", "Ton premier scan", "Touche le bouton appareil photo, cadre la feuille, c’est tout."))
    let turn = 0
    input.oninput = async () => {
      const term = fold(input.value.trim()), mine = ++turn
      body.hidden = !!term; list.textContent = ""
      if (!term) return
      const inside = await run("search", {term}).then(r => r.docs, () => [])
      if (mine !== turn) return
      const hits = recent().filter(d => fold(d.title).includes(term) || fold(d.folder).includes(term) || inside.includes(d.id))
      list.replaceChildrenSafe(h("h2", {}, "Résultats"), hits.length ? hits.map(d => row(d, () => go("doc", d))) : empty("search", "Aucun résultat", "Les mots d’un scan sont trouvés après « Image en texte »."))
    }
    view.replaceChildrenSafe(h("header", {class: "brand"}, h("img", {src: "off.png", alt: ""}), h("div", {}, h("b", {}, "OFF"), h("small", {}, "Tout reste sur ce téléphone"))),
      h("div", {class: "search"}, icon("search"), input),
      s.pages.length ? h("button", {class: "resume", onclick: () => go("review", {})}, icon("camera"), h("span", {}, h("b", {}, "Scan non enregistré"), h("br"), s.pages.length + " page(s)"), icon("next")) : null, list, body)
  },
  async files(view) {
    await load()
    view.replaceChildrenSafe(h("div", {class: "bar", style: "padding:0"}, h("h1", {style: "font-size:24px"}, "Fichiers"),
      h("button", {class: "square", "aria-label": "Nouveau dossier", onclick: async () => { const n = await newFolder(); if (n) go("folder", n) }}, icon("plus"))),
      folders.length ? folders.map(f => h("button", {class: "row", onclick: () => go("folder", f.name)}, h("span", {class: "badge"}, icon("folder")),
        h("span", {class: "name"}, h("b", {}, f.name), h("small", {}, f.documents.length + " document(s)  ·  " + size(f.documents.reduce((n, d) => n + d.bytes, 0)))), icon("next"))) :
        empty("folder", "Aucun dossier", "Le premier scan crée le dossier « " + DEFAULT + " »."))
  },
  async folder(view, name) {
    await load()
    const f = folders.find(x => x.name === name)
    if (!f) return back()
    const menu = async () => {
      const a = await choose(name, [{icon: "import", label: "Importer ici", value: "import"}, f.documents.length && {icon: "save", label: "Tout enregistrer sur le téléphone", sub: "Dossier Téléchargements/OFF", value: "save"},
        {icon: "pen", label: "Renommer", value: "rename"}, {icon: "trash", label: "Supprimer le dossier", value: "delete", danger: true}].filter(Boolean))
      if (a === "import") take("any")
      if (a === "save") { const r = await busy("Enregistrement…", () => run("download", {docs: f.documents.map(d => d.id)})); if (r) toast(r.message) }
      if (a === "rename") { const to = await ask("Nouveau nom", {value: name}); const r = to && await busy("…", () => run("folderRename", {name, to})); if (r) swap("folder", r.name) }
      if (a === "delete" && await sure("Supprimer le dossier ?", "« " + name + " » et ses " + f.documents.length + " document(s) seront effacés définitivement.", "Supprimer") && await busy("…", () => run("folderDelete", {name}))) back()
    }
    view.replaceChildrenSafe(h("div", {style: "margin:-12px -10px 6px"}, header(name, h("button", {class: "square", "aria-label": "Options du dossier", onclick: menu}, icon("more")))),
      f.documents.length ? f.documents.map(d => row({...d, folder: name}, () => go("doc", {...d, folder: name}))) : empty("doc", "Dossier vide", "Scanne une page ou importe un fichier."))
  },
  async tools(view) {
    view.replaceChildrenSafe(h("h1", {}, "Outils"), TOOLS.map(g => [h("h2", {}, g.group), h("div", {class: "panel grid"}, g.items.map(i => toolButton(TOOL[i.id])))]).flat())
  },
  async settings(view) {
    await load()
    const line = (i, title, text, tap) => h(tap ? "button" : "div", {class: "row", onclick: tap}, h("span", {class: "badge"}, icon(i)), h("span", {class: "name"}, h("b", {}, title), h("small", {style: "white-space:normal"}, text)), tap && icon("next"))
    view.replaceChildrenSafe(h("h1", {}, "Réglages"), h("h2", {}, "Apparence"),
      h("div", {class: "choice"}, [["light", "sun", "Clair"], ["dark", "moon", "Sombre"], ["", "phone", "Comme le téléphone"]].map(([value, i, name]) =>
        h("button", {"aria-pressed": String(Theme.get() === value), onclick: () => { Theme.set(value); run("theme", {value}).catch(() => {}); draw() }}, icon(i), name))),
      h("h2", {}, "Mes éléments"),
      line("sign", "Ma signature", "Dessiner ou remplacer la signature enregistrée", () => signaturePad()),
      line("save", "Sauvegarder tous mes documents", docs().length + " document(s), " + size(docs().reduce((n, d) => n + d.bytes, 0)) + ". Copie dans Téléchargements/OFF", docs().length ? async () => {
        const r = await busy("Enregistrement…", () => run("download", {docs: docs().map(d => d.id)})); if (r) toast(r.message)
      } : null),
      h("h2", {}, "Confidentialité"),
      line("shield", "Hors ligne", "OFF n’a pas accès à Internet. Le texte est lu et les fichiers sont convertis sur le téléphone."),
      line("camera", "Appareil photo", "Seule autorisation demandée. Il ne sert que pendant un scan."),
      line("cloud", "Drive, OneDrive, Samsung", "Choisis « Partager » ou « Choisir l’emplacement » sur un document. L’application du service fait l’envoi."),
      line("trash", "Désinstallation", "Elle efface les documents gardés dans OFF. Sauvegarde-les avant."))
  },
  review, crop, doc: showDoc, organize, ink, text: showText
}
const TABS = [["home", "home", "Accueil"], ["files", "folder", "Fichiers"], null, ["tools", "tools", "Outils"], ["settings", "gear", "Réglages"]]
const FULL = ["review", "crop", "doc", "organize", "ink", "text"]
let drawing = 0
async function draw() {
  const top = screens[screens.length - 1], old = $("#view"), mine = ++drawing
  const view = h("main", {id: "view", class: FULL.includes(top.name) ? "full" : ""})
  $("#tabs").hidden = FULL.includes(top.name)
  $("#tabs").replaceChildrenSafe(TABS.map(t => t ? h("button", {"aria-current": screens.some(s => s.name === t[0]) && (t[0] !== "home" || screens.length === 1) ? "page" : null, onclick: () => t[0] === "home" ? restart() : restart(t[0])}, icon(t[1]), t[2]) :
    h("button", {class: "shot", "aria-label": "Scanner", onclick: () => scan("document")}, icon("camera"))))
  try { await SCREENS[top.name](view, top.arg) } catch (e) { view.replaceChildrenSafe(empty("close", "Affichage impossible", message(e)), h("button", {class: "plain", onclick: () => restart()}, "Revenir à l’accueil")) }
  if (mine === drawing) (old.isConnected ? old : $("#view")).replaceWith(view)
}

// Vérification des pages scannées
const FILTERS = ["Original", "Gris", "Magique", "Noir et blanc", "Éclaircir", "Améliorer", "Sans ombre", "Éco", "Inverser", "Sans filigrane", "Sans stylo couleur"]
const filterOrder = [0, 4, 5, 2, 6, 3, 1, 7, 8, 9, 10]
// Vignettes déjà calculées : une page garde les siennes tant que son cadrage ne change pas
let looks = {key: "", src: []}
async function review(view, arg) {
  let s = await run("scan")
  if (!s.pages.length) { back(); return }
  arg.at = Math.min(arg.at || 0, s.pages.length - 1)
  const p = s.pages[arg.at]
  const img = h("img", {alt: "Page " + (arg.at + 1)})
  run("scanImage", {id: p.id, size: 1300}).then(r => img.src = r.src, e => toast(message(e)))
  const key = [p.id, p.turn, p.corners].join()
  const strip = h("div", {class: "strip looks"}, filterOrder.map(f => h("button", {"aria-pressed": String(p.filter === f), onclick: () => p.filter === f || change({filter: f}, "Filtre " + FILTERS[f] + "…")},
    h("img", {alt: "", "data-look": f}), h("span", {}, FILTERS[f]))))
  const dress = () => strip.querySelectorAll("img").forEach(i => { i.src = looks.src[i.dataset.look] })
  if (looks.key === key) dress()
  else run("scanLooks", {id: p.id}).then(r => { looks = {key, src: r.looks}; if (strip.isConnected) dress() }, () => {})
  // Maintenir « Comparer » montre la page sans filtre
  let after = "", held = false
  const compare = h("button", {class: "compare"}, icon("compare"), "Comparer")
  compare.onpointerdown = async e => {
    e.preventDefault(); compare.setPointerCapture(e.pointerId); held = true; after = after || img.src
    try { const r = await run("scanPlain", {id: p.id, size: 1300}); if (held) img.src = r.src } catch (x) { toast(message(x)) }
  }
  compare.onpointerup = compare.onpointercancel = () => { held = false; if (after) img.src = after }
  const change = async (what, label) => { if (await busy(label || "Mise à jour…", () => run("scanChange", {id: p.id, ...what}))) draw() }
  const move = n => { arg.at += n; draw() }
  const reorder = async ids => { if (await busy("…", () => run("scanOrder", {ids}))) draw() }
  const ids = s.pages.map(x => x.id)
  const more = async () => {
    const a = await choose("Page " + (arg.at + 1), [
      s.pages.length > 1 && {icon: "filter", label: "Appliquer ce filtre à toutes les pages", value: "all"},
      arg.at > 0 && {icon: "back", label: "Déplacer avant", value: "left"}, arg.at < ids.length - 1 && {icon: "next", label: "Déplacer après", value: "right"},
      {icon: "trash", label: "Supprimer cette page", value: "drop", danger: true}, {icon: "close", label: "Abandonner le scan", value: "clear", danger: true}].filter(Boolean))
    if (a === "all") change({filter: p.filter, all: true}, "Application du filtre…")
    if (a === "left" || a === "right") { const to = arg.at + (a === "left" ? -1 : 1); ids.splice(arg.at, 1); ids.splice(to, 0, p.id); arg.at = to; reorder(ids) }
    if (a === "drop") { ids.splice(arg.at, 1); reorder(ids) }
    if (a === "clear" && await sure("Abandonner ce scan ?", s.pages.length + " page(s) seront effacées.", "Abandonner")) { await run("scanClear"); restart() }
  }
  view.replaceChildrenSafe(
    header(arg.append ? "Pages à ajouter" : "Vérifier", h("button", {class: "go", onclick: () => saveScan(s, arg)}, "Enregistrer")),
    h("div", {class: "stage"}, img, p.filter !== 0 && compare, s.pages.length > 1 && h("div", {class: "pager"},
      h("button", {class: "square", "aria-label": "Page précédente", disabled: arg.at === 0, onclick: () => move(-1)}, icon("back")), (arg.at + 1) + " sur " + s.pages.length,
      h("button", {class: "square", "aria-label": "Page suivante", disabled: arg.at === s.pages.length - 1, onclick: () => move(1)}, icon("next")))),
    strip,
    h("div", {class: "actions"}, action("plus", "Ajouter", async () => {
      const c = await choose("Ajouter une page", [{icon: "camera", label: "Scanner", value: "scan"}, {icon: "photo", label: "Importer des images", value: "image"}])
      arg.at = s.pages.length
      if (c === "scan") shoot(s.mode, arg.append).catch(e => toast(message(e))); if (c === "image") take("image", arg.append, s.mode)
    }), action("crop", "Recadrer", () => go("crop", p)), action("rotate", "Pivoter", () => change({turn: p.turn + 90})), action("more", "Plus", more)))
  // Garde le filtre choisi visible dans la bande
  requestAnimationFrame(() => { const on = strip.querySelector("[aria-pressed=true]"); if (on) strip.scrollLeft = on.offsetLeft - (strip.clientWidth - on.offsetWidth) / 2 })
}
async function saveScan(s, arg) {
  if (arg.append) return finished(await busy("Ajout des pages…", () => run("scanSave", {append: arg.append})), "Pages ajoutées")
  await load()
  const names = folders.map(f => f.name); if (!names.includes(DEFAULT)) names.unshift(DEFAULT)
  const label = {id: "Carte ", book: "Livre ", board: "Tableau ", photo: "Photo "}[s.mode] || "Scan "
  const o = await sheet("Enregistrer en PDF", close => h("form", {onsubmit: e => {
    e.preventDefault(); const f = e.target.elements; if (f.v.value.trim()) close({title: f.v.value.trim(), folder: f.folder.value, compact: f.compact.checked})
  }}, h("label", {for: "v"}, "Nom"), h("input", {id: "v", name: "v", type: "text", value: label + today(), maxlength: 48, autocomplete: "off", enterkeyhint: "done"}),
    h("label", {for: "folder"}, "Dossier"), h("select", {id: "folder", name: "folder"}, names.map(n => h("option", {selected: n === DEFAULT}, n))),
    h("label", {class: "check"}, h("input", {type: "checkbox", name: "compact"}), "Fichier léger, pour l’e-mail"), h("button", {class: "main"}, "Enregistrer le PDF")))
  if (o) finished(await busy("Création du PDF…", () => run("scanSave", o)), "PDF enregistré")
}
async function crop(view, p) {
  const r = await run("scanImage", {id: p.id, raw: true, size: 1300})
  let q = p.corners.slice()
  const img = h("img", {src: r.src, alt: "Photo d’origine"}), hold = h("div", {class: "hold"}, img)
  const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg"), poly = document.createElementNS("http://www.w3.org/2000/svg", "polygon")
  svg.setAttribute("class", "quad"); svg.setAttribute("viewBox", "0 0 1 1"); svg.setAttribute("preserveAspectRatio", "none"); svg.append(poly); hold.append(svg)
  // Loupe : agrandit la photo autour du coin déplacé, du côté opposé au doigt
  const SIZE = 132, lens = h("canvas", {width: SIZE * 2, height: SIZE * 2}), glass = h("div", {class: "glass", hidden: true, "aria-hidden": "true"}, lens)
  const zoom = i => {
    const g = lens.getContext("2d"), w = hold.clientWidth, ht = hold.clientHeight, k = 3.2 * 2, x = q[i * 2] * w, y = q[i * 2 + 1] * ht
    glass.hidden = false; glass.classList.toggle("right", x < w / 2)
    g.setTransform(1, 0, 0, 1, 0, 0); g.fillStyle = "#101724"; g.fillRect(0, 0, SIZE * 2, SIZE * 2)
    g.setTransform(k, 0, 0, k, SIZE - x * k, SIZE - y * k); g.drawImage(img, 0, 0, w, ht)
    g.strokeStyle = "#14b8a6"; g.lineWidth = 4 / k; g.beginPath()
    for (const n of [(i + 3) % 4, (i + 1) % 4]) { g.moveTo(x, y); g.lineTo(q[n * 2] * w, q[n * 2 + 1] * ht) }
    g.stroke(); g.setTransform(1, 0, 0, 1, 0, 0); g.strokeStyle = "#ef4444"; g.lineWidth = 3; g.beginPath()
    g.moveTo(SIZE - 18, SIZE); g.lineTo(SIZE + 18, SIZE); g.moveTo(SIZE, SIZE - 18); g.lineTo(SIZE, SIZE + 18); g.stroke()
  }
  const dots = [0, 1, 2, 3].map(i => {
    const d = h("div", {class: "dot", role: "slider", "aria-label": "Coin " + (i + 1)})
    // Le coin garde son écart avec le doigt : il ne saute pas quand on le touche à côté
    let dx = 0, dy = 0
    d.onpointerdown = e => {
      const b = hold.getBoundingClientRect(); dx = q[i * 2] * b.width + b.left - e.clientX; dy = q[i * 2 + 1] * b.height + b.top - e.clientY
      d.setPointerCapture(e.pointerId); e.preventDefault(); zoom(i)
    }
    d.onpointerup = d.onpointercancel = () => { glass.hidden = true }
    d.onpointermove = e => {
      if (!d.hasPointerCapture(e.pointerId)) return
      const b = hold.getBoundingClientRect(), lim = v => Math.max(0, Math.min(1, v))
      q[i * 2] = lim((e.clientX + dx - b.left) / b.width); q[i * 2 + 1] = lim((e.clientY + dy - b.top) / b.height); paint(); zoom(i)
    }
    hold.append(d); return d
  })
  const paint = () => { poly.setAttribute("points", [0, 1, 2, 3].map(i => q[i * 2] + "," + q[i * 2 + 1]).join(" ")); dots.forEach((d, i) => { d.style.left = q[i * 2] * 100 + "%"; d.style.top = q[i * 2 + 1] * 100 + "%" }) }
  paint()
  view.replaceChildrenSafe(header("Recadrer", h("button", {class: "go", onclick: async () => { if (await busy("Redressement…", () => run("scanChange", {id: p.id, corners: q}))) back() }}, "Valider")),
    h("div", {class: "stage", style: "padding:26px"}, hold, glass),
    h("div", {class: "actions"}, action("crop", "Détecter les bords", async () => {
      const r = await busy("Recherche des bords…", () => run("scanDetect", {id: p.id}))
      if (r && r.found) { q = r.corners; paint() } else if (r) toast("Feuille non trouvée. Place les coins à la main.")
    }), action("photo", "Image entière", () => { q = [0, 0, 1, 0, 1, 1, 0, 1]; paint() })))
  // L'image garde ses proportions dans l'espace restant
  requestAnimationFrame(() => fit(view.querySelector(".stage"), img))
}
function fit(stage, img) {
  const set = () => {
    if (!stage.isConnected || !img.naturalWidth) return
    const css = getComputedStyle(stage), w = stage.clientWidth - parseFloat(css.paddingLeft) * 2, ht = stage.clientHeight - parseFloat(css.paddingTop) * 2, k = Math.min(w / img.naturalWidth, ht / img.naturalHeight)
    img.style.width = img.naturalWidth * k + "px"; img.style.height = img.naturalHeight * k + "px"
  }
  img.complete ? set() : img.addEventListener("load", set); setTimeout(set, 60); window.addEventListener("resize", set)
}

// Lecture d'un document
async function showDoc(view, d) {
  if (!d) return back()
  const first = await run("image", {doc: d.id, page: 0, size: 1400})
  const pages = h("div", {class: "scroll"})
  if (first.locked) pages.append(empty("lock", "Document protégé", "Il s’ouvre avec son mot de passe dans un lecteur PDF."), h("button", {class: "main", onclick: () => unlock(d)}, icon("unlock"), "Retirer le mot de passe"))
  else for (let i = 0; i < first.pages; i++) {
    const img = h("img", {alt: "Page " + (i + 1)}), f = h("figure", {}, img, h("figcaption", {}, (i + 1) + " / " + first.pages))
    f.loadImage = async () => { try { img.src = i ? (await run("image", {doc: d.id, page: i, size: 1400})).src : first.src } catch {} }
    pages.append(f); watcher.observe(f)
  }
  const visible = () => { const mid = pages.getBoundingClientRect().top + pages.clientHeight / 2; return Math.max(0, [...pages.children].findIndex(f => f.getBoundingClientRect().bottom > mid)) }
  const tools = async () => {
    const id = await sheet("Outils", close => h("div", {}, [["Modifier", ["organize", "add", "split", "merge", "watermark", "compress", "sheet", "protect"]], ["Convertir", ["docx", "xlsx", "pptx", "jpg", "txt"]]].map(([n, ids]) =>
      [h("label", {}, n), h("div", {class: "grid", style: "margin-bottom:10px"}, ids.map(i => toolButton({...TOOL[i], go: () => close(i)})))])
      .flat()))
    const act = {organize: () => go("organize", d), add: () => addPages(d), split: () => extract(d), merge: () => mergeDocs(d), watermark: () => watermark(d), compress: () => compress(d), sheet: () => nup(d), protect: () => protect(d)}
    if (id) (act[id] || (() => convert(d, id)))()
  }
  view.replaceChildrenSafe(header(d.title, h("button", {class: "square", "aria-label": "Options", onclick: () => docMenu(d)}, icon("more"))), pages,
    h("div", {class: "actions"}, action("share", "Partager", () => deliver({docs: [d.id]}, d.title)), !first.locked && [
      action("sign", "Signer", () => go("ink", {doc: d, page: visible(), tool: "sign"})), action("marker", "Annoter", () => go("ink", {doc: d, page: visible(), tool: "marker"})),
      action("text", "Texte", () => readText(d)), action("tools", "Outils", tools)]))
}
async function showText(view, a) {
  const area = h("div", {id: "text"}, a.text || "Aucun texte trouvé.")
  view.replaceChildrenSafe(header("Texte reconnu"), h("div", {class: "scroll"}, area), h("div", {class: "actions"},
    action("copy", "Copier", async () => {
      try { await navigator.clipboard.writeText(a.text); toast("Texte copié") }
      catch { const s = getSelection(); s.selectAllChildren(area); toast(document.execCommand("copy") ? "Texte copié" : "Copie impossible"); s.removeAllRanges() }
    }), action("word", "Word", () => convert(a.doc, "docx")), action("excel", "Excel", () => convert(a.doc, "xlsx")), action("share", "Partager", () => convert(a.doc, "txt"))))
}
async function organize(view, d) {
  const info = await run("image", {doc: d.id, page: 0, size: 320})
  if (info.locked) { toast("Retire d’abord le mot de passe"); return back() }
  let list = Array.from({length: info.pages}, (_, i) => ({i, turn: 0, box: thumb(d, i)})), at = 0
  const grid = h("div", {class: "scroll pages"}), bar = h("div", {class: "actions"})
  const paint = () => {
    grid.replaceChildrenSafe(list.map((p, n) => {
      p.box.style.transform = `rotate(${p.turn}deg)${p.turn % 180 ? " scale(.75)" : ""}`
      return h("div", {class: "card", "aria-selected": String(n === at)}, h("button", {"aria-label": "Page " + (n + 1), onclick: () => { at = n; paint() }}, p.box), String(n + 1))
    }))
    const shift = n => { const [p] = list.splice(at, 1); at += n; list.splice(at, 0, p); paint() }
    bar.replaceChildrenSafe(action("back", "Avant", () => at > 0 && shift(-1)), action("next", "Après", () => at < list.length - 1 && shift(1)),
      action("rotate", "Pivoter", () => { list[at].turn = (list[at].turn + 90) % 360; paint() }),
      action("trash", "Supprimer", () => { if (list.length < 2) return toast("Garde au moins une page"); list.splice(at, 1); at = Math.min(at, list.length - 1); paint() }))
  }
  paint()
  view.replaceChildrenSafe(header("Organiser", h("button", {class: "go", onclick: async () =>
    finished(await busy("Enregistrement…", () => run("arrange", {doc: d.id, pages: list.map(({i, turn}) => ({i, turn}))})), "Pages enregistrées")}, "Enregistrer")), grid, bar)
}

// Signature et annotations
function signaturePad() {
  return sheet("Ta signature", close => {
    const c = h("canvas", {id: "pad", "aria-label": "Zone de signature"}); let g, on = false, box = null
    requestAnimationFrame(() => { c.width = c.clientWidth * 3; c.height = c.clientHeight * 3; g = c.getContext("2d"); g.lineWidth = 8; g.lineCap = g.lineJoin = "round"; g.strokeStyle = "#14285a" })
    const at = e => { const b = c.getBoundingClientRect(), x = (e.clientX - b.left) * 3, y = (e.clientY - b.top) * 3; box = box ? [Math.min(box[0], x), Math.min(box[1], y), Math.max(box[2], x), Math.max(box[3], y)] : [x, y, x, y]; return [x, y] }
    c.onpointerdown = e => { c.setPointerCapture(e.pointerId); on = true; g.beginPath(); g.moveTo(...at(e)) }
    c.onpointermove = e => { if (on) { g.lineTo(...at(e)); g.stroke() } }
    c.onpointerup = c.onpointercancel = () => on = false
    return h("div", {}, h("p", {}, "Signe avec le doigt. La signature reste sur ce téléphone."), c,
      h("button", {class: "main", onclick: async () => {
        if (!box || box[2] - box[0] < 20) return toast("Dessine d’abord ta signature")
        const m = 14, w = box[2] - box[0] + 2 * m, ht = box[3] - box[1] + 2 * m, cut = h("canvas", {width: Math.ceil(w), height: Math.ceil(ht)})
        cut.getContext("2d").drawImage(c, box[0] - m, box[1] - m, w, ht, 0, 0, w, ht)
        const png = cut.toDataURL("image/png")
        try { await run("signatureSave", {png}); close(png) } catch (e) { toast(message(e)) }
      }}, "Enregistrer la signature"), h("button", {class: "plain", onclick: () => { g.clearRect(0, 0, c.width, c.height); box = null }}, "Effacer"))
  })
}
const picture = src => new Promise((ok, no) => { const i = new Image(); i.onload = () => ok(i); i.onerror = no; i.src = src })
async function ink(view, a) {
  const d = a.doc, r = await run("image", {doc: d.id, page: a.page, size: 1600})
  if (r.locked) { toast("Retire d’abord le mot de passe"); return back() }
  const base = await picture(r.src), W = base.naturalWidth, H = base.naturalHeight, u = Math.max(W, H) / 1600
  const img = h("img", {src: r.src, alt: "Page " + (a.page + 1)}), c = h("canvas", {width: W, height: H}), g = c.getContext("2d")
  const items = []; let tool = a.tool, color = tool === "marker" ? "#ffd400" : "#14285a", held = null, last = null
  const bar = h("div", {class: "actions"}), inks = h("div", {class: "inks"})
  const measure = t => { g.font = `${t.size}px sans-serif`; return g.measureText(t.text).width }
  const area = t => t.kind === "sign" ? [t.x, t.y, t.w, t.w * t.img.height / t.img.width] : [t.x, t.y - t.size, measure(t), t.size * 1.3]
  const paint = choice => {
    g.clearRect(0, 0, W, H)
    for (const t of items) {
      if (t.kind === "sign") g.drawImage(t.img, ...area(t))
      else if (t.kind === "text") { g.font = `${t.size}px sans-serif`; g.fillStyle = t.color; g.fillText(t.text, t.x, t.y) }
      else {
        g.globalAlpha = t.kind === "marker" ? .4 : 1; g.strokeStyle = t.color; g.lineWidth = t.width; g.lineCap = t.kind === "marker" ? "butt" : "round"; g.lineJoin = "round"
        g.beginPath(); t.points.forEach((p, i) => i ? g.lineTo(...p) : g.moveTo(...p)); g.stroke(); g.globalAlpha = 1
      }
    }
    if (choice !== false && last && items.includes(last)) { const [x, y, w, ht] = area(last); g.strokeStyle = "#0b9c8f"; g.lineWidth = 3 * u; g.setLineDash([12 * u, 8 * u]); g.strokeRect(x - 8 * u, y - 8 * u, w + 16 * u, ht + 16 * u); g.setLineDash([]) }
  }
  const addSign = async again => {
    let png = again ? "" : (await run("signature")).png
    if (!png) png = await signaturePad()
    if (!png) return
    const i = await picture(png), w = W * .32
    last = {kind: "sign", img: i, x: W * .58, y: Math.max(0, H * .82 - w * i.height / i.width), w}; items.push(last); paint(); controls()
  }
  const addText = async () => { const text = await ask("Texte à ajouter", {ok: "Placer", max: 120}); if (text) { last = {kind: "text", text, x: W * .1, y: H * .5, size: 34 * u, color: "#14285a"}; items.push(last); paint(); controls() } }
  const use = (t, col) => { tool = t; last = null; if (col) color = col; paint(); controls() }
  const controls = () => {
    bar.replaceChildrenSafe(action("sign", "Signature", () => { tool = "sign"; addSign() }, tool === "sign"), action("pen", "Stylo", () => use("pen", "#14285a"), tool === "pen"), action("marker", "Surligneur", () => use("marker", "#ffd400"), tool === "marker"),
      action("text", "Texte", () => { tool = "text"; addText() }, tool === "text"), action("undo", "Annuler", () => { items.pop(); last = null; paint(); controls() }))
    const colors = tool === "marker" ? ["#ffd400", "#5fe08a", "#ff9ac2"] : ["#14285a", "#111111", "#c62828"]
    inks.replaceChildrenSafe(last ? [h("input", {type: "range", min: 5, max: 100, value: last.kind === "sign" ? last.w / W * 100 : last.size / u / 1.2, "aria-label": "Taille", oninput: e => { const v = +e.target.value; if (last.kind === "sign") last.w = W * v / 100; else last.size = v * 1.2 * u; paint() }}),
      last.kind === "sign" && h("button", {class: "plain", style: "width:auto;padding:0 14px", "aria-label": "Refaire la signature", onclick: () => { items.splice(items.indexOf(last), 1); addSign(true) }}, icon("rotate"))] :
      tool === "pen" || tool === "marker" ? colors.map(k => h("button", {style: "--ink-color:" + k, "aria-label": "Couleur", "aria-pressed": String(k === color), onclick: () => use(tool, k)})) : h("p", {}, "Fais glisser l’élément pour le placer."))
  }
  const at = e => { const b = c.getBoundingClientRect(); return [(e.clientX - b.left) / b.width * W, (e.clientY - b.top) / b.height * H] }
  c.onpointerdown = e => {
    e.preventDefault(); c.setPointerCapture(e.pointerId); const [x, y] = at(e)
    if (tool === "pen" || tool === "marker") { held = {kind: tool, color, width: (tool === "pen" ? 5 : 30) * u, points: [[x, y], [x + .1, y]]}; items.push(held) }
    else {
      const hit = items.slice().reverse().find(t => { if (t.kind !== "sign" && t.kind !== "text") return false; const [l, o, w, ht] = area(t), m = 24 * u; return x > l - m && x < l + w + m && y > o - m && y < o + ht + m })
      last = hit || null; held = hit ? {drag: hit, dx: x - hit.x, dy: y - hit.y} : null; controls()
    }
    paint()
  }
  c.onpointermove = e => { if (!held) return; const [x, y] = at(e); if (held.drag) { held.drag.x = x - held.dx; held.drag.y = y - held.dy } else held.points.push([x, y]); paint() }
  c.onpointerup = c.onpointercancel = () => held = null
  controls()
  view.replaceChildrenSafe(header(r.pages > 1 ? "Page " + (a.page + 1) + " sur " + r.pages : "Signer et annoter",
    r.pages > 1 && h("button", {class: "square", "aria-label": "Page suivante", onclick: () => { if (items.length) return toast("Enregistre d’abord cette page"); swap("ink", {...a, tool, page: (a.page + 1) % r.pages}) }}, icon("next")),
    h("button", {class: "go", onclick: async () => {
      if (!items.length) return toast("Rien à enregistrer")
      paint(false); const png = c.toDataURL("image/png")
      finished(await busy("Enregistrement…", () => run("overlay", {doc: d.id, page: a.page, png})), "Page enregistrée")
    }}, "Enregistrer")), h("div", {class: "stage", style: "padding:10px"}, h("div", {class: "hold"}, img, c)), inks, bar)
  requestAnimationFrame(() => fit(view.querySelector(".stage"), img))
  if (tool === "sign") addSign(); if (tool === "text") addText()
}

run("prepare").catch(e => toast(message(e))).then(draw)
