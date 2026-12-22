mod bridge;
mod cleanup;
mod detect;

use serde::Serialize;
use std::{fs, path::PathBuf};
use tauri::{AppHandle, Manager, State, plugin::PluginHandle, Wry};

struct Scanner(PluginHandle<Wry>);
impl Scanner {
    fn root(&self) -> Result<PathBuf, String> {
        let response: serde_json::Value = self.0.run_mobile_plugin("storage", ())
            .map_err(|e| e.to_string())?;
        response["path"].as_str().map(PathBuf::from).ok_or("Stockage indisponible".into())
    }
}

#[derive(Serialize)]
struct Document {
    title: String,
    id: String,
    bytes: u64,
    /// Milliseconds since 1970.
    modified: u64,
}

#[derive(Serialize)]
struct Folder {
    name: String,
    documents: Vec<Document>,
}

/// Same rule as Store.NAME on the Java side. Hidden working folders start with a dot.
fn valid(name: &str) -> bool {
    !name.trim().is_empty() && name.chars().count() <= 48 &&
        name.chars().all(|c| c.is_alphanumeric() || " _()'’-".contains(c))
}

#[tauri::command]
async fn folders(scanner: State<'_, Scanner>) -> Result<Vec<Folder>, String> {
    let mut result = Vec::new();
    for entry in fs::read_dir(scanner.root()?).map_err(|e| e.to_string())?.flatten() {
        let path = entry.path();
        let name = entry.file_name().to_string_lossy().to_string();
        if !valid(&name) || !path.is_dir() || path.is_symlink() { continue; }
        let mut documents = Vec::new();
        for file in fs::read_dir(&path).map_err(|e| e.to_string())?.flatten() {
            let path = file.path();
            if path.extension().is_none_or(|ext| ext != "pdf") { continue; }
            let Ok(meta) = file.metadata() else { continue };
            documents.push(Document {
                title: path.file_stem().unwrap_or_default().to_string_lossy().to_string(),
                id: format!("{name}/{}", file.file_name().to_string_lossy()),
                bytes: meta.len(),
                modified: meta.modified().ok()
                    .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
                    .map_or(0, |d| d.as_millis() as u64),
            });
        }
        documents.sort_by_key(|d| std::cmp::Reverse(d.modified));
        result.push(Folder { name, documents });
    }
    result.sort_by_key(|f| f.name.to_lowercase());
    Ok(result)
}

/// Runs one operation of the Android engine (Engine.java). It may last as long as the camera stays open.
#[tauri::command]
async fn native(app: AppHandle, op: String, args: serde_json::Value) -> Result<serde_json::Value, String> {
    tauri::async_runtime::spawn_blocking(move || {
        app.state::<Scanner>().0
            .run_mobile_plugin("run", serde_json::json!({"op": op, "args": args.to_string()}))
            .map_err(|e| e.to_string())
    }).await.map_err(|e| e.to_string())?
}

#[tauri::mobile_entry_point]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri::plugin::Builder::<Wry>::new("scanner")
            .setup(|app, api| {
                let handle = api.register_android_plugin("app.off.local", "ScannerPlugin")?;
                app.manage(Scanner(handle));
                Ok(())
            }).build())
        .invoke_handler(tauri::generate_handler![folders, native])
        .run(tauri::generate_context!())
        .expect("OFF");
}
