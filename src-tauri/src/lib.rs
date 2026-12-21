mod bridge;
mod cleanup;
mod detect;

use serde::Serialize;
use std::{fs, path::PathBuf};
use tauri::{Manager, State, plugin::PluginHandle, Wry};

struct Scanner(PluginHandle<Wry>);
impl Scanner {
    fn root(&self) -> Result<PathBuf, String> {
        let response: serde_json::Value = self.0.run_mobile_plugin("storage", ())
            .map_err(|e| e.to_string())?;
        response["path"].as_str().map(PathBuf::from).ok_or("Stockage indisponible".into())
    }
}

#[derive(Serialize)]
struct Folder {
    name: String,
    documents: Vec<String>,
    bytes: u64,
    pages: usize,
}

fn valid(name: &str) -> bool {
    !name.trim().is_empty() && name.chars().count() <= 48 &&
        name.chars().all(|c| c.is_alphanumeric() || " _()-".contains(c))
}

#[tauri::command]
async fn folders(scanner: State<'_, Scanner>) -> Result<Vec<Folder>, String> {
    let mut result = Vec::new();
    for entry in fs::read_dir(scanner.root()?).map_err(|e| e.to_string())?.flatten() {
        let path = entry.path();
        let name = entry.file_name().to_string_lossy().to_string();
        if !valid(&name) || !path.is_dir() || path.is_symlink() { continue; }
        let mut documents = Vec::new();
        let mut bytes = 0;
        for file in fs::read_dir(&path).map_err(|e| e.to_string())?.flatten() {
            if file.path().extension().is_some_and(|ext| ext == "pdf") {
                bytes += file.metadata().map(|m| m.len()).unwrap_or_default();
                documents.push(file.file_name().to_string_lossy().to_string());
            }
        }
        let pages = fs::read_dir(path.join("pages")).into_iter().flatten().flatten()
            .filter(|f| f.path().extension().is_some_and(|ext| ext == "jpg")).count();
        documents.sort();
        result.push(Folder { name, documents, bytes, pages });
    }
    result.sort_by_key(|f| f.name.to_lowercase());
    Ok(result)
}

#[tauri::command]
async fn open_folder(scanner: State<'_, Scanner>, name: String) -> Result<(), String> {
    let name = name.trim();
    if !valid(name) { return Err("Nom invalide. Utilisez des lettres, chiffres, espaces ou tirets.".into()); }
    let dir = scanner.root()?.join(name);
    if dir.is_symlink() { return Err("Dossier invalide".into()); }
    fs::create_dir_all(dir).map_err(|e| e.to_string())?;
    scanner.0.run_mobile_plugin::<serde_json::Value>("openFolder", serde_json::json!({"name": name}))
        .map_err(|e| e.to_string())?;
    Ok(())
}

#[tauri::mobile_entry_point]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri::plugin::Builder::<Wry>::new("scanner")
            .setup(|app, api| {
                let handle = api.register_android_plugin("app.odf.local", "ScannerPlugin")?;
                app.manage(Scanner(handle));
                Ok(())
            }).build())
        .invoke_handler(tauri::generate_handler![folders, open_folder])
        .run(tauri::generate_context!())
        .expect("ODF");
}
