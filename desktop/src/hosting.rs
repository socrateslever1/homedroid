//! Minimal desktop hosting base: turn the phone store catalog (`apps.json`)
//! into a Docker Compose plan for Windows (Docker Desktop + WSL2) or Linux,
//! and report honestly what does not translate.
//!
//! Only services that already ship as OCI images become Compose services,
//! driven purely by catalog data (`images`/`services`), never by per-app
//! branches. Everything else is listed as omitted with the reason: those
//! install scripts target Alpine/proot on the phone and are not portable
//! yet. Generated ports bind to 127.0.0.1 only, secrets become environment
//! placeholders, and every YAML string is quoted.

use serde_json::Value;
use std::collections::BTreeMap;
use std::io;
use std::path::{Path, PathBuf};
use std::process::Command;

#[derive(Debug, Default, PartialEq)]
pub struct Plan {
    pub compose: String,
    pub included: Vec<String>,
    pub omitted: Vec<(String, String)>,
    pub warnings: Vec<String>,
}

/// A YAML double-quoted scalar. JSON string syntax is valid YAML here.
/// `$` is doubled so Compose does not interpolate catalog values; the one
/// deliberate placeholder (the secret) is built separately and not escaped.
fn yaml_str(value: &str) -> String {
    serde_json::to_string(&value.replace('$', "$$")).unwrap_or_else(|_| "\"\"".to_string())
}

fn valid_image(image: &str) -> bool {
    !image.is_empty()
        && image.len() <= 255
        && image
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_' | '/' | ':' | '@'))
        && !image.ends_with(":latest")
}

fn valid_name(name: &str) -> bool {
    !name.is_empty()
        && name.len() <= 64
        && name
            .chars()
            .all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '-')
}

/// Builds the Compose plan for [wanted] app ids (empty = every catalog app).
pub fn plan(catalog_json: &str, wanted: &[String]) -> io::Result<Plan> {
    let catalog: Vec<Value> = serde_json::from_str(catalog_json)
        .map_err(|e| io::Error::new(io::ErrorKind::InvalidData, format!("apps.json: {e}")))?;
    let mut out = Plan::default();
    let mut services = String::new();
    let known: Vec<&str> = catalog.iter().filter_map(|a| a["id"].as_str()).collect();
    for id in wanted {
        if !known.contains(&id.as_str()) {
            out.warnings.push(format!("unknown app id ignored: {id}"));
        }
    }
    for app in &catalog {
        let id = app["id"].as_str().unwrap_or_default();
        if !wanted.is_empty() && !wanted.iter().any(|w| w == id) {
            continue;
        }
        let images: BTreeMap<String, String> = app["images"]
            .as_object()
            .map(|o| {
                o.iter()
                    .filter_map(|(k, v)| v.as_str().map(|s| (k.clone(), s.to_string())))
                    .collect()
            })
            .unwrap_or_default();
        let app_services = app["services"].as_array().cloned().unwrap_or_default();
        let image_services: Vec<&Value> = app_services
            .iter()
            .filter(|s| s["image"].as_str().is_some_and(|k| images.contains_key(k)))
            .collect();
        if image_services.is_empty() {
            out.omitted.push((
                id.to_string(),
                "installs inside Alpine/proot on the phone; no OCI image in the catalog yet"
                    .to_string(),
            ));
            continue;
        }
        let sidecars: Vec<&str> = app_services
            .iter()
            .filter(|s| s["image"].as_str().is_none())
            .filter_map(|s| s["name"].as_str())
            .collect();
        if !sidecars.is_empty() {
            out.warnings.push(format!(
                "{id}: sidecar(s) {} run in Alpine on the phone and are NOT in the compose file; the app may not work until they are replaced",
                sidecars.join(", ")
            ));
        }
        let port = app["port"].as_u64().unwrap_or(0);
        let main = image_services
            .iter()
            .find(|s| s["name"].as_str() == Some("server"))
            .copied()
            .unwrap_or(image_services[0]);
        let mut app_ok = true;
        let mut app_yaml = String::new();
        for svc in &image_services {
            let svc_name = svc["name"].as_str().unwrap_or("server");
            let name = if image_services.len() == 1 {
                id.to_string()
            } else {
                format!("{id}-{svc_name}")
            };
            if !valid_name(&name) {
                out.warnings
                    .push(format!("{id}: invalid service name {name:?} skipped"));
                app_ok = false;
                continue;
            }
            let image = &images[svc["image"].as_str().unwrap_or_default()];
            if !valid_image(image) {
                out.warnings.push(format!(
                    "{id}: image {image:?} is not a pinned reference, skipped"
                ));
                app_ok = false;
                continue;
            }
            app_yaml.push_str(&format!("  {}:\n", yaml_str(&name)));
            app_yaml.push_str(&format!("    image: {}\n", yaml_str(image)));
            app_yaml.push_str("    restart: unless-stopped\n");
            // The catalog `run` points at proot paths; the image entrypoint
            // is the portable equivalent. Extra `args` do translate.
            if let Some(args) = svc["args"].as_array().filter(|a| !a.is_empty()) {
                let items: Vec<String> = args
                    .iter()
                    .filter_map(|a| a.as_str().map(yaml_str))
                    .collect();
                if !items.is_empty() {
                    app_yaml.push_str(&format!("    command: [{}]\n", items.join(", ")));
                }
            }
            let mut env: Vec<(String, String)> = Vec::new();
            if let Some(map) = svc["env"].as_object() {
                for (k, v) in map {
                    let Some(v) = v.as_str() else { continue };
                    if v.contains("{{secret}}") {
                        let var = format!("{}_SECRET", id.to_uppercase().replace('-', "_"));
                        env.push((k.clone(), format!("\u{1}${{{var}:?set {var} in .env}}")));
                        out.warnings.push(format!(
                            "{id}: {k} needs a secret; set {var} in .env before starting"
                        ));
                    } else {
                        if v == "127.0.0.1" && (k.ends_with("_HOSTNAME") || k.ends_with("_HOST")) {
                            out.warnings.push(format!(
                                "{id}: {k}=127.0.0.1 is phone loopback; in compose it must name the sibling service instead"
                            ));
                        }
                        env.push((k.clone(), v.to_string()));
                    }
                }
            }
            if !env.is_empty() {
                env.sort();
                app_yaml.push_str("    environment:\n");
                for (k, v) in env {
                    let rendered = match v.strip_prefix('\u{1}') {
                        Some(raw) => serde_json::to_string(raw).unwrap_or_default(),
                        None => yaml_str(&v),
                    };
                    app_yaml.push_str(&format!("      {}: {}\n", yaml_str(&k), rendered));
                }
            }
            let mut volumes: Vec<String> = Vec::new();
            if let Some(binds) = svc["binds"].as_array() {
                for bind in binds {
                    let (Some(host), Some(guest)) = (
                        bind.get(0).and_then(Value::as_str),
                        bind.get(1).and_then(Value::as_str),
                    ) else {
                        continue;
                    };
                    let local = if let Some(rest) = host.strip_prefix("@data/") {
                        Some(format!("./data/{id}/{rest}"))
                    } else if host == "@storage" {
                        Some(format!("./data/{id}/storage"))
                    } else {
                        None
                    };
                    match local {
                        Some(local) if !local.contains("..") && guest.starts_with('/') => {
                            volumes.push(format!("{local}:{guest}"))
                        }
                        _ => out.warnings.push(format!(
                            "{id}: bind {host} -> {guest} has no desktop equivalent and was skipped"
                        )),
                    }
                }
            }
            if !volumes.is_empty() {
                app_yaml.push_str("    volumes:\n");
                for v in volumes {
                    app_yaml.push_str(&format!("      - {}\n", yaml_str(&v)));
                }
            }
            if svc["name"] == main["name"] && (1..=65535).contains(&port) {
                // Loopback only by default: publishing beyond this computer
                // is a deliberate edit, ideally behind Tailscale or a tunnel.
                app_yaml.push_str("    ports:\n");
                app_yaml.push_str(&format!(
                    "      - {}\n",
                    yaml_str(&format!("127.0.0.1:{port}:{port}"))
                ));
            }
            let deps: Vec<String> = image_services
                .iter()
                .filter(|other| other["name"] != svc["name"])
                .map(|other| {
                    if image_services.len() == 1 {
                        id.to_string()
                    } else {
                        format!("{id}-{}", other["name"].as_str().unwrap_or("server"))
                    }
                })
                .collect();
            if !deps.is_empty() && svc["name"] == main["name"] {
                app_yaml.push_str("    depends_on:\n");
                for d in deps {
                    app_yaml.push_str(&format!("      - {}\n", yaml_str(&d)));
                }
            }
            if svc["sysvipc"].as_bool() == Some(true) {
                out.warnings.push(format!(
                    "{id}: the phone recipe asks for SysV IPC (proot); not translated to compose"
                ));
            }
        }
        if app_ok && !app_yaml.is_empty() {
            services.push_str(&app_yaml);
            out.included.push(id.to_string());
        } else {
            out.omitted
                .push((id.to_string(), "no usable pinned OCI service".to_string()));
        }
    }
    out.compose = format!(
        "# Generated by ServerDroid Desktop (host plan) from the phone store catalog.\n\
         # Ports bind to 127.0.0.1 only. Review before `docker compose up -d`.\n\
         services:\n{services}"
    );
    Ok(out)
}

/// The README written beside the compose file: how to run it on each OS and
/// what the plan does not cover. Kept honest on purpose.
pub fn readme(plan: &Plan) -> String {
    let mut s = String::from(
        "# ServerDroid services on this computer (base plan)\n\n\
         This folder was generated from the phone store catalog (`apps.json`).\n\
         It is a starting point, not the phone experience moved over: there is\n\
         no ServerDroid panel, store, updater or Tailscale setup here yet.\n\n\
         ## Run it\n\n\
         - Linux: install Docker Engine + Compose, then `docker compose up -d`.\n\
         - Windows: install Docker Desktop (its own licence applies) with the\n\
           WSL2 backend, keep this folder inside the Linux filesystem (not\n\
           `/mnt/c`, which is slow and breaks file permissions), then run\n\
           `docker compose up -d` from WSL2 or PowerShell.\n\
         - Check first with `homedroid-desktop host check`.\n\
         - Ports bind to 127.0.0.1 only. To reach a service from your other\n\
           devices, put Tailscale on this computer or use a tunnel; do not\n\
           just widen the port binding on an untrusted network.\n\
         - Secrets: create `.env` beside `docker-compose.yml` with the\n\
           variables the plan asks for, and keep it private.\n\n",
    );
    s.push_str("## Included\n\n");
    if plan.included.is_empty() {
        s.push_str("- (none)\n");
    }
    for id in &plan.included {
        s.push_str(&format!("- {id}\n"));
    }
    s.push_str("\n## Not included yet\n\n");
    for (id, why) in &plan.omitted {
        s.push_str(&format!("- {id}: {why}\n"));
    }
    if !plan.warnings.is_empty() {
        s.push_str("\n## Warnings\n\n");
        for w in &plan.warnings {
            s.push_str(&format!("- {w}\n"));
        }
    }
    s
}

/// Writes docker-compose.yml + README-hosting.md into [out_dir]. Refuses to
/// overwrite an existing compose file (the user is told to edit it) unless
/// [force].
pub fn write_plan(
    catalog_json: &str,
    wanted: &[String],
    out_dir: &Path,
    force: bool,
) -> io::Result<Plan> {
    let plan = plan(catalog_json, wanted)?;
    if !force && out_dir.join("docker-compose.yml").exists() {
        return Err(io::Error::new(
            io::ErrorKind::AlreadyExists,
            format!(
                "{}/docker-compose.yml already exists; review it or pass --force to regenerate",
                out_dir.display()
            ),
        ));
    }
    std::fs::create_dir_all(out_dir)?;
    std::fs::write(out_dir.join("docker-compose.yml"), &plan.compose)?;
    std::fs::write(out_dir.join("README-hosting.md"), readme(&plan))?;
    Ok(plan)
}

fn decode(bytes: &[u8]) -> String {
    // wsl.exe prints UTF-16LE; docker prints UTF-8.
    if bytes.windows(2).any(|w| w[1] == 0 && w[0] != 0) && bytes.contains(&0) {
        let units: Vec<u16> = bytes
            .as_chunks::<2>()
            .0
            .iter()
            .map(|c| u16::from_le_bytes(*c))
            .collect();
        String::from_utf16_lossy(&units).trim().to_string()
    } else {
        String::from_utf8_lossy(bytes).trim().to_string()
    }
}

fn probe(program: &str, args: &[&str]) -> Option<String> {
    let out = Command::new(program).args(args).output().ok()?;
    let text = decode(&out.stdout);
    let err = decode(&out.stderr);
    Some(if text.is_empty() { err } else { text })
}

/// Reports whether Docker (and, on Windows, WSL2) look usable here.
/// Read-only: it runs only `--version`/`--status` style probes.
pub fn check() -> String {
    let mut lines = Vec::new();
    match probe("docker", &["--version"]) {
        Some(v) if !v.is_empty() => lines.push(format!("docker: {v}")),
        _ => lines.push(
            "docker: not found (Linux: Docker Engine; Windows: Docker Desktop with WSL2)"
                .to_string(),
        ),
    }
    match probe("docker", &["compose", "version"]) {
        Some(v) if !v.is_empty() => lines.push(format!("docker compose: {v}")),
        _ => lines.push("docker compose: not found".to_string()),
    }
    #[cfg(windows)]
    match probe("wsl", &["--status"]) {
        Some(v) if !v.is_empty() => lines.push(format!("wsl: {}", v.lines().next().unwrap_or(""))),
        _ => lines.push("wsl: not found or not installed (wsl --install)".to_string()),
    }
    lines.join("\n")
}

/// `host plan <apps.json> [--apps id,id] [--out dir]` / `host check`.
pub fn run(args: &[String]) -> io::Result<()> {
    match args.first().map(String::as_str) {
        Some("check") => {
            println!("{}", check());
            Ok(())
        }
        Some("plan") => {
            let catalog_path = args.get(1).ok_or_else(|| {
                io::Error::new(
                    io::ErrorKind::InvalidInput,
                    "Usage: homedroid-desktop host plan <apps.json> [--apps id,id] [--out dir] [--force]",
                )
            })?;
            let mut wanted: Vec<String> = Vec::new();
            let mut force = false;
            let mut out_dir = PathBuf::from("serverdroid-host");
            let mut i = 2;
            while i < args.len() {
                match args[i].as_str() {
                    "--apps" => {
                        i += 1;
                        let v = args.get(i).ok_or_else(|| {
                            io::Error::new(io::ErrorKind::InvalidInput, "missing value for --apps")
                        })?;
                        wanted = v
                            .split(',')
                            .map(|s| s.trim().to_string())
                            .filter(|s| !s.is_empty())
                            .collect();
                    }
                    "--force" => force = true,
                    "--out" => {
                        i += 1;
                        out_dir = PathBuf::from(args.get(i).ok_or_else(|| {
                            io::Error::new(io::ErrorKind::InvalidInput, "missing value for --out")
                        })?);
                    }
                    other => {
                        return Err(io::Error::new(
                            io::ErrorKind::InvalidInput,
                            format!("unknown option: {other}"),
                        ))
                    }
                }
                i += 1;
            }
            let catalog = std::fs::read_to_string(catalog_path)?;
            let plan = write_plan(&catalog, &wanted, &out_dir, force)?;
            println!("Wrote {}/docker-compose.yml", out_dir.display());
            println!("Included: {}", plan.included.join(", "));
            for (id, why) in &plan.omitted {
                println!("Omitted: {id} ({why})");
            }
            for w in &plan.warnings {
                println!("Warning: {w}");
            }
            println!("Read {}/README-hosting.md before starting.", out_dir.display());
            Ok(())
        }
        _ => Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "Usage: homedroid-desktop host check | host plan <apps.json> [--apps id,id] [--out dir] [--force]",
        )),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const CATALOG: &str = r#"[
      {"id":"n8n","port":5678,"images":{"server":"docker.n8n.io/n8nio/n8n:3.7.6"},
       "services":[{"name":"server","image":"server","env":{"N8N_ENCRYPTION_KEY":"{{secret}}","TZ":"America/Manaus"},
                    "binds":[["@data/config","/home/node/.n8n"]]}]},
      {"id":"jellyfin","port":8096,"services":[]},
      {"id":"evil","port":9999,"images":{"server":"x/y:latest"},
       "services":[{"name":"server","image":"server","env":{"A":"b: c # d\ninjected: true"}}]}
    ]"#;

    #[test]
    fn oci_apps_become_loopback_compose_services() {
        let p = plan(CATALOG, &[]).unwrap();
        assert_eq!(p.included, vec!["n8n".to_string()]);
        assert!(p.compose.contains("127.0.0.1:5678:5678"));
        assert!(p.compose.contains("${N8N_SECRET:?"));
        assert!(!p.compose.contains("{{secret}}"));
        assert!(p.compose.contains("./data/n8n/config:/home/node/.n8n"));
        assert!(p.omitted.iter().any(|(id, _)| id == "jellyfin"));
        assert!(
            p.omitted.iter().any(|(id, _)| id == "evil"),
            "unpinned :latest refused"
        );
    }

    #[test]
    fn hostile_values_stay_quoted() {
        let catalog = r#"[{"id":"ok-app","port":3000,"images":{"server":"example/ok:1.0"},
          "services":[{"name":"server","image":"server","env":{"A":"b: c # d\ninjected: true"}}]}]"#;
        let p = plan(catalog, &[]).unwrap();
        assert!(!p.compose.contains("\ninjected:"));
        assert!(p.compose.contains("\\ninjected: true"));
    }

    #[test]
    fn dollars_do_not_interpolate_but_secrets_do() {
        let catalog = r#"[{"id":"ok-app","port":3000,"images":{"server":"example/ok:1.0"},
          "services":[{"name":"server","image":"server","env":{"A":"$HOME/x","B":"{{secret}}"}}]}]"#;
        let p = plan(catalog, &[]).unwrap();
        assert!(p.compose.contains("$$HOME/x"), "{}", p.compose);
        assert!(p.compose.contains("${OK_APP_SECRET:?"), "{}", p.compose);
    }

    #[test]
    fn wanted_filter_and_unknown_ids() {
        let p = plan(CATALOG, &["jellyfin".into(), "nope".into()]).unwrap();
        assert!(p.included.is_empty());
        assert!(p.warnings.iter().any(|w| w.contains("nope")));
    }
}
