//! nmcli operations (Linux); unavailable-state stubs elsewhere.
//! Only module allowed to spawn nmcli/pkexec or open sockets.

use crate::model::{Profile, country_for, label_for, order_profiles, parse_wireguard_names};
use std::fmt;
use std::io::{Read, Write};
use std::net::TcpStream;
use std::process::Command;
use std::time::Duration;

#[derive(Debug)]
pub enum BackendError {
    Unavailable(String),
    CommandFailed(String),
    Io(String),
}

impl fmt::Display for BackendError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            BackendError::Unavailable(msg) => write!(f, "{msg}"),
            BackendError::CommandFailed(msg) => write!(f, "{msg}"),
            BackendError::Io(msg) => write!(f, "{msg}"),
        }
    }
}

impl std::error::Error for BackendError {}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TunnelDetails {
    pub iface: String,
    pub tunnel_ip: String,
    pub dns: String,
    pub public: Option<(String, String)>,
}

#[derive(Debug, Clone)]
pub struct Snapshot {
    pub profiles: Vec<Profile>,
    pub active: Option<String>,
    pub details: Option<TunnelDetails>,
}

type BackendResult<T> = Result<T, BackendError>;

#[cfg(target_os = "linux")]
fn run_tool(program: &str, args: &[&str]) -> BackendResult<std::process::Output> {
    Command::new(program)
        .args(args)
        .output()
        .map_err(|e| match e.kind() {
            std::io::ErrorKind::NotFound => BackendError::Unavailable(format!(
                "{program} not found — install NetworkManager tools"
            )),
            kind => BackendError::Io(format!("failed to run {program}: {kind}")),
        })
}

#[cfg(target_os = "linux")]
fn tail_line(text: &str) -> String {
    text.lines()
        .rev()
        .find(|line| !line.trim().is_empty())
        .unwrap_or("command failed")
        .trim()
        .chars()
        .take(180)
        .collect()
}

/// True when stderr indicates a polkit/permission refusal worth a pkexec retry.
fn needs_pkexec(stderr: &str) -> bool {
    let s = stderr.to_ascii_lowercase();
    s.contains("not authorized")
        || s.contains("permission denied")
        || s.contains("authentication required")
        || s.contains("not privileged")
}

/// Run nmcli; on a permission refusal retry once through pkexec (GUI dialog).
#[cfg(target_os = "linux")]
fn nmcli(args: &[&str], may_escalate: bool) -> BackendResult<String> {
    let out = run_tool("nmcli", args)?;
    if out.status.success() {
        return Ok(String::from_utf8_lossy(&out.stdout).into_owned());
    }
    let stderr = String::from_utf8_lossy(&out.stderr).into_owned();
    if may_escalate && needs_pkexec(&stderr) {
        let mut pk_args: Vec<&str> = vec!["nmcli"];
        pk_args.extend(args.iter().copied());
        let elevated = run_tool("pkexec", &pk_args)?;
        if elevated.status.success() {
            return Ok(String::from_utf8_lossy(&elevated.stdout).into_owned());
        }
        let ese = String::from_utf8_lossy(&elevated.stderr).into_owned();
        return Err(BackendError::CommandFailed(tail_line(&ese)));
    }
    Err(BackendError::CommandFailed(tail_line(&stderr)))
}

#[cfg(target_os = "linux")]
fn iface_of(id: &str) -> String {
    match nmcli(
        &["-g", "connection.interface-name", "connection", "show", id],
        false,
    ) {
        Ok(out) => {
            let name = out.trim();
            if name.is_empty() {
                id.to_owned()
            } else {
                name.to_owned()
            }
        }
        Err(_) => id.to_owned(),
    }
}

fn parse_dev_details(output: &str) -> (String, String) {
    let mut lines = output.lines().filter(|line| !line.trim().is_empty());
    let addr = lines.next().unwrap_or("").trim().to_owned();
    let dns = lines.next().unwrap_or("").trim().to_owned();
    (addr, dns)
}

fn json_field<'a>(body: &'a str, key: &str) -> Option<&'a str> {
    let needle = format!("\"{key}\":\"");
    let start = body.find(&needle)? + needle.len();
    let rest = &body[start..];
    let end = rest.find('"')?;
    Some(&rest[..end])
}

fn parse_ipapi(body: &str) -> Option<(String, String)> {
    let ip = json_field(body, "query")?;
    let country = json_field(body, "country")?;
    Some((ip.to_owned(), country.to_owned()))
}

/// Public IP + country via plain HTTP (no TLS deps). Best-effort: None on any failure.
fn public_ip() -> Option<(String, String)> {
    let mut stream = TcpStream::connect(("ip-api.com", 80)).ok()?;
    stream.set_read_timeout(Some(Duration::from_secs(3))).ok()?;
    stream
        .set_write_timeout(Some(Duration::from_secs(3)))
        .ok()?;
    stream
        .write_all(b"GET /json?fields=status,country,query HTTP/1.0\r\nHost: ip-api.com\r\n\r\n")
        .ok()?;
    let mut raw = String::new();
    stream.read_to_string(&mut raw).ok()?;
    let body = raw.split("\r\n\r\n").nth(1)?;
    if json_field(body, "status") != Some("success") {
        return None;
    }
    parse_ipapi(body)
}

#[cfg(target_os = "linux")]
fn active_wireguard(known: &[String]) -> BackendResult<Option<String>> {
    let out = nmcli(
        &["-t", "-f", "NAME,TYPE", "connection", "show", "--active"],
        false,
    )?;
    for name in parse_wireguard_names(&out) {
        if known.iter().any(|id| id == &name) {
            return Ok(Some(name));
        }
    }
    Ok(None)
}

#[cfg(target_os = "linux")]
pub fn snapshot() -> BackendResult<Snapshot> {
    let all = nmcli(&["-t", "-f", "NAME,TYPE", "connection", "show"], false)?;
    let ordered = order_profiles(&parse_wireguard_names(&all));
    let profiles: Vec<Profile> = ordered
        .iter()
        .map(|id| Profile {
            label: label_for(id),
            country: country_for(id),
            iface: iface_of(id),
            id: id.clone(),
        })
        .collect();
    let active = active_wireguard(&ordered)?;
    let details = match &active {
        Some(id) => {
            let iface = profiles
                .iter()
                .find(|p| &p.id == id)
                .map_or_else(|| id.clone(), |p| p.iface.clone());
            match nmcli(&["-g", "IP4.ADDRESS,IP4.DNS", "dev", "show", &iface], false) {
                Ok(out) => {
                    let (addr, dns) = parse_dev_details(&out);
                    Some(TunnelDetails {
                        iface,
                        tunnel_ip: addr,
                        dns,
                        public: public_ip(),
                    })
                }
                Err(_) => None,
            }
        }
        None => None,
    };
    Ok(Snapshot {
        profiles,
        active,
        details,
    })
}

#[cfg(target_os = "linux")]
pub fn connect(id: &str) -> BackendResult<()> {
    let all = nmcli(&["-t", "-f", "NAME,TYPE", "connection", "show"], false)?;
    let known = parse_wireguard_names(&all);
    if let Some(current) = active_wireguard(&known)? {
        if current != id {
            nmcli(&["connection", "down", &current], true)?;
        } else {
            return Ok(());
        }
    }
    nmcli(&["connection", "up", id], true)?;
    Ok(())
}

#[cfg(target_os = "linux")]
pub fn disconnect() -> BackendResult<()> {
    let all = nmcli(&["-t", "-f", "NAME,TYPE", "connection", "show"], false)?;
    let known = parse_wireguard_names(&all);
    if let Some(current) = active_wireguard(&known)? {
        nmcli(&["connection", "down", &current], true)?;
    }
    Ok(())
}

#[cfg(not(target_os = "linux"))]
pub fn snapshot() -> BackendResult<Snapshot> {
    Err(BackendError::Unavailable(
        "VPN control needs NetworkManager — available on Linux only. \
         This build runs on this platform, but tunnel switching is not wired here yet."
            .to_owned(),
    ))
}

#[cfg(not(target_os = "linux"))]
pub fn connect(_id: &str) -> BackendResult<()> {
    Err(BackendError::Unavailable(
        "Not available on this platform yet".to_owned(),
    ))
}

#[cfg(not(target_os = "linux"))]
pub fn disconnect() -> BackendResult<()> {
    Err(BackendError::Unavailable(
        "Not available on this platform yet".to_owned(),
    ))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_dev_details_lines() {
        assert_eq!(
            parse_dev_details("192.0.2.2/32\n192.0.2.1\n"),
            ("192.0.2.2/32".to_owned(), "192.0.2.1".to_owned())
        );
        assert_eq!(parse_dev_details(""), ("".to_owned(), "".to_owned()));
    }

    #[test]
    fn parses_ipapi_json() {
        let body = r#"{"status":"success","country":"Netherlands","query":"198.51.100.23"}"#;
        assert_eq!(
            parse_ipapi(body),
            Some(("198.51.100.23".to_owned(), "Netherlands".to_owned()))
        );
        assert_eq!(parse_ipapi("{}"), None);
    }

    #[test]
    fn pkexec_retry_only_on_auth_errors() {
        assert!(needs_pkexec("Error: NetworkManager is not authorized"));
        assert!(needs_pkexec("Permission denied"));
        assert!(!needs_pkexec("Unknown connection"));
    }
}
