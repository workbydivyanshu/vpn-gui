//! nmcli operations (Linux); unavailable-state stubs elsewhere.
//! Only module allowed to spawn nmcli/pkexec or open sockets.

use crate::model::{
    country_for, label_for, order_profiles, parse_wireguard_names, CheckStatus, LeakItem, Profile,
};
use std::fmt;
use std::io::{Read, Write};
use std::net::{IpAddr, Ipv6Addr, SocketAddr, TcpStream, ToSocketAddrs};
use std::process::{Command, Stdio};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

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
    pub mtu: Option<i64>,
    pub rx_bytes: Option<i64>,
    pub tx_bytes: Option<i64>,
    pub handshake_age_secs: Option<i64>,
}

#[derive(Debug, Clone)]
pub struct Snapshot {
    pub profiles: Vec<Profile>,
    pub active: Option<String>,
    pub details: Option<TunnelDetails>,
    pub baseline: Option<(String, String)>,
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
#[cfg(target_os = "linux")]
fn profile_mtu(id: &str) -> Option<i64> {
    let out = nmcli(&["-g", "wireguard.mtu", "connection", "show", id], false).ok()?;
    out.trim().parse::<i64>().ok().filter(|v| *v > 0)
}

fn sys_counter(device: &str, field: &str) -> Option<i64> {
    if device.is_empty()
        || !device
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || "._-".contains(c))
    {
        return None;
    }
    std::fs::read_to_string(format!("/sys/class/net/{device}/statistics/{field}"))
        .ok()
        .and_then(|s| s.trim().parse::<i64>().ok())
}

#[cfg(target_os = "linux")]
fn handshake_age_secs(device: &str) -> Option<i64> {
    if device.is_empty()
        || !device
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || "._-".contains(c))
    {
        return None;
    }
    let out = run_tool("wg", &["show", device, "latest-handshakes"]).ok()?;
    if !out.status.success() {
        return None;
    }
    let text = String::from_utf8_lossy(&out.stdout);
    let latest_ts: i64 = text
        .lines()
        .filter_map(|line| line.split_whitespace().nth(1))
        .filter_map(|ts| ts.parse::<i64>().ok())
        .filter(|ts| *ts > 0)
        .max()?;
    let now = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .ok()
        .map(|d| d.as_secs() as i64)?;
    Some((now - latest_ts).max(0))
}

#[cfg(not(target_os = "linux"))]
fn handshake_age_secs(_device: &str) -> Option<i64> {
    None
}

#[cfg(target_os = "linux")]
fn iface_and_mtu(id: &str) -> (String, Option<i64>) {
    use std::collections::HashMap;
    use std::sync::{Mutex, OnceLock};
    static CACHE: OnceLock<Mutex<HashMap<String, (String, Option<i64>)>>> = OnceLock::new();
    let cache = CACHE.get_or_init(|| Mutex::new(HashMap::new()));
    if let Ok(map) = cache.lock()
        && let Some(hit) = map.get(id) {
            return hit.clone();
        }
    let iface = match nmcli(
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
    };
    let entry = (iface, profile_mtu(id));
    if let Ok(mut map) = cache.lock() {
        map.insert(id.to_string(), entry.clone());
    }
    entry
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

fn dns_query_a(name: &str, server: &str) -> Option<std::net::Ipv4Addr> {
    use std::net::UdpSocket;
    let id = (SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos() as u16)
        .unwrap_or(0x1234))
        ^ (std::process::id() as u16).rotate_left(7);
    let mut packet = Vec::with_capacity(32 + name.len());
    packet.extend_from_slice(&id.to_be_bytes());
    packet.extend_from_slice(&[0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0]);
    for label in name.split('.') {
        if label.is_empty() || label.len() > 63 {
            return None;
        }
        packet.push(label.len() as u8);
        packet.extend_from_slice(label.as_bytes());
    }
    packet.push(0);
    packet.extend_from_slice(&[0, 1, 0, 1]);
    let sock = UdpSocket::bind("0.0.0.0:0").ok()?;
    sock.set_read_timeout(Some(Duration::from_millis(1200))).ok()?;
    sock.set_write_timeout(Some(Duration::from_millis(1200))).ok()?;
    sock.connect((server, 53)).ok()?;
    sock.send(&packet).ok()?;
    let mut buf = [0u8; 512];
    let n = sock.recv(&mut buf).ok()?;
    parse_dns_a(&buf[..n], id)
}

fn parse_dns_a(msg: &[u8], expect_id: u16) -> Option<std::net::Ipv4Addr> {
    if msg.len() < 12 || u16::from_be_bytes([msg[0], msg[1]]) != expect_id {
        return None;
    }
    let qd = u16::from_be_bytes([msg[4], msg[5]]) as usize;
    let an = u16::from_be_bytes([msg[6], msg[7]]) as usize;
    let mut off = 12usize;
    for _ in 0..qd {
        loop {
            let len = *msg.get(off)? as usize;
            off += 1;
            if len == 0 {
                break;
            }
            off += len;
        }
        off += 4;
    }
    for _ in 0..an {
        let first = *msg.get(off)?;
        if first & 0xc0 == 0xc0 {
            off += 2;
        } else {
            loop {
                let len = *msg.get(off)? as usize;
                off += 1;
                if len == 0 {
                    break;
                }
                off += len;
            }
        }
        let rtype = u16::from_be_bytes([*msg.get(off)?, *msg.get(off + 1)?]);
        let rdlen = u16::from_be_bytes([*msg.get(off + 8)?, *msg.get(off + 9)?]) as usize;
        off += 10;
        if rtype == 1 && rdlen == 4 {
            return msg
                .get(off..off + 4)
                .map(|b| std::net::Ipv4Addr::new(b[0], b[1], b[2], b[3]));
        }
        off += rdlen;
    }
    None
}

/// Public IP + country via plain HTTP (no TLS deps). Best-effort: None on any failure.
fn public_ip() -> Option<(String, String)> {
    let ip = dns_query_a("ip-api.com", "1.1.1.1")?;
    let addr = SocketAddr::new(IpAddr::V4(ip), 80);
    let mut stream = TcpStream::connect_timeout(&addr, Duration::from_millis(1200)).ok()?;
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
        .map(|id| {
            let (iface, mtu) = iface_and_mtu(id);
            Profile {
                label: label_for(id),
                country: country_for(id),
                iface,
                id: id.clone(),
                mtu,
            }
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
                        mtu: profile_mtu(id),
                        rx_bytes: sys_counter(&iface, "rx_bytes"),
                        tx_bytes: sys_counter(&iface, "tx_bytes"),
                        handshake_age_secs: handshake_age_secs(&iface),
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
    let baseline = if active.is_none() {
        public_ip()
    } else {
        None
    };
    Ok(Snapshot {
        profiles,
        active,
        details,
        baseline,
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

#[cfg(target_os = "linux")]
pub fn extract_endpoint(peers: &str) -> Option<(String, u16)> {
    for token in peers.split_whitespace() {
        let Some(value) = token.strip_prefix("endpoint=") else {
            continue;
        };
        let value = value.replace("\\:", ":");
        if let Some(rest) = value.strip_prefix('[') {
            let close = rest.find(']')?;
            let host = &rest[..close];
            let port_str = rest.get(close + 2..)?;
            let port: u16 = port_str.parse().ok()?;
            if !host.is_empty() && (1..=65535).contains(&port) {
                return Some((host.to_string(), port));
            }
            return None;
        }
        let (host, port_str) = value.rsplit_once(':')?;
        let port: u16 = port_str.parse().ok()?;
        let host_ok = !host.is_empty()
            && host
                .chars()
                .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_' | ':'));
        if host_ok && (1..=65535).contains(&port) {
            return Some((host.to_string(), port));
        }
        return None;
    }
    None
}

#[cfg(target_os = "linux")]
fn endpoint_for_profile(id: &str) -> Option<(String, u16)> {
    let out = nmcli(&["-g", "wireguard.peers", "connection", "show", id], false).ok()?;
    extract_endpoint(out.trim())
}

pub fn parse_ping_time(output: &str) -> Option<f64> {
    let idx = output.find("time=")?;
    let rest = &output[idx + 5..];
    let end = rest.find(|c: char| !(c.is_ascii_digit() || c == '.'))?;
    rest[..end].parse::<f64>().ok()
}

fn is_safe_ping_host(host: &str) -> bool {
    !host.is_empty()
        && !host.starts_with('-')
        && host
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_' | ':'))
}

#[cfg(target_os = "linux")]
fn icmp_rtt_ms(host: &str) -> Option<i64> {
    if !is_safe_ping_host(host) {
        return None;
    }
    let output = Command::new("ping")
        .args(["-c", "1", "-W", "1", host])
        .stdout(Stdio::piped())
        .stderr(Stdio::null())
        .output()
        .ok()?;
    let text = String::from_utf8_lossy(&output.stdout);
    parse_ping_time(&text).map(|v| (v.round() as i64).max(1))
}

fn tcp_rtt_ms(host: &str, port: u16) -> i64 {
    let addr: Option<SocketAddr> = (host, port)
        .to_socket_addrs()
        .ok()
        .and_then(|mut it| it.next());
    let Some(addr) = addr else { return -1 };
    let start = Instant::now();
    match TcpStream::connect_timeout(&addr, Duration::from_millis(1200)) {
        Ok(_) => (start.elapsed().as_millis() as i64).max(1),
        Err(e) if e.kind() == std::io::ErrorKind::ConnectionRefused => {
            (start.elapsed().as_millis() as i64).max(1)
        }
        Err(_) => -1,
    }
}

#[cfg(target_os = "linux")]
pub fn ping_latency(id: &str) -> i64 {
    let Some((host, port)) = endpoint_for_profile(id) else {
        return -1;
    };
    icmp_rtt_ms(&host).unwrap_or_else(|| tcp_rtt_ms(&host, port))
}

#[cfg(not(target_os = "linux"))]
pub fn ping_latency(_id: &str) -> i64 {
    -1
}

fn probe_ipv6_reachable() -> bool {
    let addr = SocketAddr::new(
        IpAddr::V6(Ipv6Addr::new(0x2606, 0x4700, 0x4700, 0, 0, 0, 0, 0x1111)),
        443,
    );
    TcpStream::connect_timeout(&addr, Duration::from_millis(2500)).is_ok()
}

#[cfg(target_os = "linux")]
fn default_route_device(family: &str) -> Option<String> {
    let out = run_tool("ip", &[family, "route", "show", "default"]).ok()?;
    let text = String::from_utf8_lossy(&out.stdout);
    let first = text.lines().next()?;
    let mut parts = first.split_whitespace();
    while let Some(tok) = parts.next() {
        if tok == "dev" {
            return parts.next().map(str::to_string);
        }
    }
    None
}

#[cfg(not(target_os = "linux"))]
fn default_route_device(_family: &str) -> Option<String> {
    None
}

pub fn route_item(
    connected: bool,
    v4_dev: Option<&str>,
    v6_dev: Option<&str>,
    tun_dev: Option<&str>,
) -> LeakItem {
    if !connected {
        return LeakItem {
            name: "WebRTC / STUN routes".to_string(),
            detail: "Idle — connect VPN to capture default routes".to_string(),
            status: CheckStatus::Skip,
        };
    }
    let tun = tun_dev.unwrap_or("");
    let v4_ok = v4_dev == Some(tun);
    let v6_ok = v6_dev == Some(tun);
    match (v4_ok, v6_ok) {
        (true, true) => LeakItem {
            name: "WebRTC / STUN routes".to_string(),
            detail: "0.0.0.0/0 + ::/0 via tunnel device".to_string(),
            status: CheckStatus::Pass,
        },
        (true, false) => LeakItem {
            name: "WebRTC / STUN routes".to_string(),
            detail: "IPv6 default bypasses tunnel".to_string(),
            status: CheckStatus::Warn,
        },
        _ => LeakItem {
            name: "WebRTC / STUN routes".to_string(),
            detail: "Partial tunnel routes — STUN may bypass".to_string(),
            status: CheckStatus::Warn,
        },
    }
}

pub fn leak_test(
    connected: bool,
    baseline_ip: Option<&str>,
    dns: Option<&str>,
    tun_device: Option<&str>,
    current_public: Option<(String, String)>,
) -> Vec<LeakItem> {
    let mut items = Vec::with_capacity(4);
    let current = current_public.or_else(|| if connected { public_ip() } else { None });
    let status = match (&current, baseline_ip) {
        (Some(ep), Some(base)) if connected && ep.0 != base => CheckStatus::Pass,
        (Some(ep), Some(base)) if connected && ep.0 == base => CheckStatus::Fail,
        (Some(_), _) if connected => CheckStatus::Pass,
        (Some(_), _) => CheckStatus::Skip,
        (None, _) if connected => CheckStatus::Fail,
        (None, _) => CheckStatus::Skip,
    };
    let detail = match &current {
        Some((ip, country)) if connected => format!("{ip} ({country})"),
        Some((ip, country)) => format!("{ip} ({country}) · direct"),
        None if !connected => "Idle — connect VPN to verify exit".to_string(),
        None => "Lookup timed out".to_string(),
    };
    items.push(LeakItem {
        name: "IPv4 exit".to_string(),
        detail,
        status,
    });

    let v6_reachable = probe_ipv6_reachable();
    let (v6_detail, v6_status) = if connected {
        if v6_reachable {
            (
                "IPv6 still reachable while connected".to_string(),
                CheckStatus::Fail,
            )
        } else {
            ("Blocked (zero IPv6 egress)".to_string(), CheckStatus::Pass)
        }
    } else if v6_reachable {
        (
            "Direct IPv6 active (connect VPN to block)".to_string(),
            CheckStatus::Warn,
        )
    } else {
        ("No direct IPv6".to_string(), CheckStatus::Pass)
    };
    items.push(LeakItem {
        name: "IPv6 leak".to_string(),
        detail: v6_detail,
        status: v6_status,
    });

    match dns {
        Some(d) if connected && !d.trim().is_empty() => {
            let entries: Vec<&str> = d
                .split(|c: char| c == ',' || c.is_whitespace())
                .filter(|s| !s.is_empty())
                .collect();
            let has_v6_dns = entries.iter().any(|x| x.contains(':'));
            let (detail, status) = if has_v6_dns {
                (format!("IPv6 DNS present: {}", entries.join(", ")), CheckStatus::Warn)
            } else {
                (entries.join(", "), CheckStatus::Pass)
            };
            items.push(LeakItem {
                name: "DNS resolvers".to_string(),
                detail,
                status,
            });
        }
        Some(_) if connected => items.push(LeakItem {
            name: "DNS resolvers".to_string(),
            detail: "None reported by system".to_string(),
            status: CheckStatus::Warn,
        }),
        _ => items.push(LeakItem {
            name: "DNS resolvers".to_string(),
            detail: "Connect VPN to inspect tunnel DNS".to_string(),
            status: CheckStatus::Skip,
        }),
    }

    let v4_dev = default_route_device("-4");
    let v6_dev = default_route_device("-6");
    items.push(route_item(
        connected,
        v4_dev.as_deref(),
        v6_dev.as_deref(),
        tun_device,
    ));
    items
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

    #[cfg(target_os = "linux")]
    #[test]
    fn endpoint_parsing_safe_cases() {
        assert_eq!(
            extract_endpoint("endpoint=198.51.100.10\\:51820"),
            Some(("198.51.100.10".to_string(), 51820))
        );
        assert_eq!(
            extract_endpoint("endpoint=example.com\\:51820"),
            Some(("example.com".to_string(), 51820))
        );
        assert_eq!(
            extract_endpoint("endpoint=[2001:db8::1]\\:51820"),
            Some(("2001:db8::1".to_string(), 51820))
        );
        assert_eq!(extract_endpoint("endpoint=missing-port"), None);
        assert_eq!(extract_endpoint("no-endpoint-here"), None);
    }

    #[test]
    fn dns_a_parsing_canned_response() {
        let mut msg = Vec::new();
        msg.extend_from_slice(&0x1234u16.to_be_bytes());
        msg.extend_from_slice(&[0x81, 0x80, 0, 1, 0, 1, 0, 0, 0, 0]);
        for label in ["ip-api", "com"] {
            msg.push(label.len() as u8);
            msg.extend_from_slice(label.as_bytes());
        }
        msg.push(0);
        msg.extend_from_slice(&[0, 1, 0, 1]);
        msg.extend_from_slice(&[0xc0, 0x0c, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 192, 0, 2, 55]);
        assert_eq!(
            parse_dns_a(&msg, 0x1234),
            Some(std::net::Ipv4Addr::new(192, 0, 2, 55))
        );
        assert_eq!(parse_dns_a(&msg, 0x9999), None);
    }

    #[test]
    fn ping_time_and_route_verdicts() {
        assert_eq!(parse_ping_time("64 bytes: time=12.4 ms"), Some(12.4));
        assert_eq!(parse_ping_time("no reply"), None);
        assert_eq!(route_item(true, Some("wg0"), Some("wg0"), Some("wg0")).status, CheckStatus::Pass);
        assert_eq!(route_item(true, Some("wg0"), Some("wlan0"), Some("wg0")).status, CheckStatus::Warn);
        assert_eq!(route_item(false, None, None, None).status, CheckStatus::Skip);
    }
}
