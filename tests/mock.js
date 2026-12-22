// Faux moteur pour regarder l'interface dans un navigateur. Jamais copié dans l'application.
{
  const now = Date.now(), sheet = (n, w = 420, h = 594) => { const c = document.createElement("canvas"); c.width = w; c.height = h; const g = c.getContext("2d"); g.fillStyle = "#fff"; g.fillRect(0, 0, w, h); g.fillStyle = "#222"; g.font = "bold 26px sans-serif"; g.fillText("Document " + n, 40, 70); g.font = "15px sans-serif"; for (let i = 0; i < 18; i++) g.fillText("Ligne " + (i + 1) + " du texte de la page", 40, 120 + i * 24); return c.toDataURL("image/jpeg") }
  const doc = (folder, title, days) => ({title, id: folder + "/" + title + ".pdf", bytes: 250000 + days * 91000, modified: now - days * 864e5})
  const data = [{name: "Factures", documents: [doc("Factures", "Facture électricité novembre", 1), doc("Factures", "Facture internet", 20)]}, {name: "Mes scans", documents: [doc("Mes scans", "Contrat de location", 0), doc("Mes scans", "Protégé", 3), doc("Mes scans", "Un titre particulièrement long pour voir la coupe", 5)]}]
  let pages = [], sign = ""
  const page = () => ({id: "p" + Math.random(), filter: 5, turn: 0, found: true, corners: [.1, .08, .9, .1, .92, .93, .08, .9]})
  window.calls = []
  window.__TAURI__ = {core: {invoke: async (cmd, {op, args} = {}) => {
    if (op !== "progress") calls.push([cmd, op, args])
    await new Promise(r => setTimeout(r, 15))
    if (cmd === "folders") return JSON.parse(JSON.stringify(data))
    switch (op) {
      case "scan": return {mode: "document", pages}
      case "camera": pages.push(page(), page()); return {how: "done", mode: args.mode}
      case "pick": return args.kind === "image" ? (pages.push(page()), {docs: [], pages: 1, errors: []}) : {docs: [data[1].documents[0].id], pages: 0, errors: []}
      case "scanImage": return {src: sheet("scan")}
      case "scanPlain": return {src: sheet("sans filtre")}
      case "scanLooks": return {looks: Array.from({length: 11}, (_, i) => sheet(i))}
      case "scanDetect": return {found: true, corners: [.12, .1, .88, .1, .88, .9, .12, .9]}
      case "scanChange": Object.assign(pages.find(p => p.id === args.id), args); return {}
      case "scanOrder": pages = args.ids.map(i => pages.find(p => p.id === i)); return {}
      case "scanClear": pages = []; return {}
      case "scanSave": pages = []; return {doc: data[1].documents[0].id}
      case "image": return args.doc.includes("Protégé") ? {locked: true, pages: 0} : {src: sheet(args.page + 1), pages: 4}
      case "text": return {text: "Contrat de location\nEntre les soussignés"}
      case "search": return {docs: []}
      case "signature": return {png: sign}
      case "signatureSave": sign = args.png; return {}
      case "convert": return {files: ["Contrat." + args.to]}
      case "progress": return {text: ""}
      case "download": return {message: "Enregistré"}
      case "unlock": throw "Mot de passe incorrect"
      default: return {doc: data[1].documents[0].id, name: "Factures"}
    }
  }}}
}
