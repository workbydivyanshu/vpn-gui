//! Profile identity, grouping, and nmcli `-t` parsing. Pure, no I/O.

use std::collections::HashMap;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Profile {
    pub id: String,
    pub label: String,
    pub country: &'static str,
    pub iface: String,
    pub mtu: Option<i64>,
}

impl Profile {
    pub fn country_code(&self) -> String {
        country_code_for(self.country, &self.id)
    }
}

#[derive(Debug, Clone)]
pub struct CountryGroup {
    pub code: String,
    pub name: String,
    pub profiles: Vec<Profile>,
}

pub fn group_by_country(profiles: &[Profile]) -> Vec<CountryGroup> {
    let mut map: HashMap<String, Vec<Profile>> = HashMap::new();
    for p in profiles {
        map.entry(p.country_code()).or_default().push(p.clone());
    }
    let mut groups: Vec<CountryGroup> = map
        .into_iter()
        .map(|(code, items)| {
            let name = items
                .iter()
                .find(|p| !p.country.is_empty())
                .map(|p| p.country.to_string())
                .unwrap_or_else(|| {
                    if code == "WG" {
                        "Other".to_string()
                    } else {
                        code.clone()
                    }
                });
            CountryGroup {
                code,
                name,
                profiles: items,
            }
        })
        .collect();
    groups.sort_by_key(|a| a.name.to_lowercase());
    groups
}

pub fn best_latency_ms(group: &CountryGroup, lat: &HashMap<String, i64>) -> Option<i64> {
    group
        .profiles
        .iter()
        .filter_map(|p| lat.get(&p.id).copied())
        .filter(|v| *v > 0)
        .min()
}

pub fn fastest_profile<'a>(group: &'a CountryGroup, lat: &HashMap<String, i64>) -> &'a Profile {
    group
        .profiles
        .iter()
        .min_by_key(|p| match lat.get(&p.id) {
            Some(&v) if v > 0 => v,
            _ => i64::MAX,
        })
        .expect("country group always has at least one profile")
}

pub fn country_code_for(country: &str, id: &str) -> String {
    for (prefix, name) in COUNTRY_PREFIXES {
        if country == name {
            return prefix_for_name(prefix, name);
        }
    }
    let lower = id.to_ascii_lowercase();
    let head: String = lower.chars().take_while(|c| c.is_ascii_alphabetic()).collect();
    if let Some(code) = code_for_head(&head) {
        return code.to_string();
    }
    if let Some(stripped) = head.strip_prefix("wg")
        && stripped.len() == 2
            && let Some(code) = code_for_head(stripped) {
                return code.to_string();
            }
    if let Some(segment) = lower.split('-').nth(1)
        && let Some(code) = code_for_head(segment) {
            return code.to_string();
        }
    "WG".to_string()
}

fn prefix_for_name(prefix: &str, name: &str) -> String {
    match name {
        "United Kingdom" => "GB".to_string(),
        "United States" => "US".to_string(),
        _ => prefix.to_ascii_uppercase(),
    }
}

fn code_for_head(head: &str) -> Option<&'static str> {
    match head {
        "ch" => Some("CH"),
        "ro" => Some("RO"),
        "de" => Some("DE"),
        "nl" => Some("NL"),
        "fr" => Some("FR"),
        "se" => Some("SE"),
        "is" => Some("IS"),
        "gb" | "uk" => Some("GB"),
        "us" => Some("US"),
        "jp" => Some("JP"),
        "sg" => Some("SG"),
        _ => None,
    }
}

pub const HANDSHAKE_STALE_SECS: i64 = 180;

pub fn format_handshake_age(age_secs: Option<i64>) -> String {
    match age_secs {
        None => "waiting".to_string(),
        Some(s) if s < 0 => "waiting".to_string(),
        Some(s) if s < 60 => format!("{}s ago", s),
        Some(s) if s < 3600 => format!("{}m ago", s / 60),
        Some(s) => format!("{}h ago", s / 3600),
    }
}

pub fn is_handshake_stale(age_secs: Option<i64>) -> bool {
    matches!(age_secs, Some(s) if s >= HANDSHAKE_STALE_SECS)
}

pub fn format_duration_secs(total_secs: i64) -> String {
    let s = total_secs.max(0);
    let h = s / 3600;
    let m = (s % 3600) / 60;
    let sec = s % 60;
    if h > 0 {
        format!("{:02}:{:02}:{:02}", h, m, sec)
    } else {
        format!("{:02}:{:02}", m, sec)
    }
}

pub fn format_bytes(bytes: i64) -> String {
    let b = bytes.max(0) as f64;
    if b < 1024.0 {
        format!("{} B", b as i64)
    } else if b < 1024.0 * 1024.0 {
        format!("{:.1} KB", b / 1024.0)
    } else if b < 1024.0 * 1024.0 * 1024.0 {
        format!("{:.1} MB", b / (1024.0 * 1024.0))
    } else {
        format!("{:.2} GB", b / (1024.0 * 1024.0 * 1024.0))
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum CheckStatus {
    Pass,
    Warn,
    Fail,
    Skip,
}

impl CheckStatus {
    pub fn label(&self) -> &'static str {
        match self {
            CheckStatus::Pass => "PASS",
            CheckStatus::Warn => "WARN",
            CheckStatus::Fail => "FAIL",
            CheckStatus::Skip => "SKIP",
        }
    }
}

#[derive(Debug, Clone)]
pub struct LeakItem {
    pub name: String,
    pub detail: String,
    pub status: CheckStatus,
}

const COUNTRY_PREFIXES: [(&str, &str); 12] = [
    ("ch", "Switzerland"),
    ("ro", "Romania"),
    ("de", "Germany"),
    ("nl", "Netherlands"),
    ("fr", "France"),
    ("se", "Sweden"),
    ("is", "Iceland"),
    ("gb", "United Kingdom"),
    ("uk", "United Kingdom"),
    ("us", "United States"),
    ("jp", "Japan"),
    ("sg", "Singapore"),
];

pub fn country_for(id: &str) -> &'static str {
    let lower = id.to_ascii_lowercase();
    let head: String = lower
        .chars()
        .take_while(|c| c.is_ascii_alphabetic())
        .collect();
    for (prefix, name) in COUNTRY_PREFIXES {
        if head == prefix {
            return name;
        }
    }
    if head.len() == 4
        && let Some(stripped) = head.strip_prefix("wg") {
            for (prefix, name) in COUNTRY_PREFIXES {
                if stripped == prefix {
                    return name;
                }
            }
        }
    if let Some(segment) = lower.split('-').nth(1) {
        for (prefix, name) in COUNTRY_PREFIXES {
            if segment == prefix {
                return name;
            }
        }
    }
    ""
}

pub fn label_for(id: &str) -> String {
    let country = country_for(id);
    let split = id.find(|c: char| c.is_ascii_digit()).unwrap_or(id.len());
    let (head, tail) = id.split_at(split);
    if !country.is_empty() && !tail.is_empty() {
        return format!("{country} {tail}");
    }
    if head.is_empty() || tail.is_empty() {
        return id.to_owned();
    }
    format!("{} {}", head.to_ascii_uppercase(), tail)
}

pub fn resolve_alias(input: &str, ids: &[String]) -> Option<String> {
    if let Some(exact) = ids.iter().find(|id| id.as_str() == input) {
        return Some(exact.clone());
    }
    let mut matches = ids.iter().filter(|id| id.starts_with(input));
    let first = matches.next()?;
    if matches.next().is_some() {
        return None;
    }
    Some(first.clone())
}

pub fn order_profiles(ids: &[String]) -> Vec<String> {
    let mut out: Vec<String> = Vec::with_capacity(ids.len());
    for id in ids {
        if !out.iter().any(|seen| seen == id) {
            out.push(id.clone());
        }
    }
    out
}

/// Split one `nmcli -t` line on unescaped colons, unescaping `\:` and `\\`.
pub fn parse_t_fields(line: &str) -> Vec<String> {
    let mut fields = Vec::new();
    let mut cur = String::new();
    let mut chars = line.chars();
    while let Some(c) = chars.next() {
        match c {
            '\\' => match chars.next() {
                Some(next) => cur.push(next),
                None => cur.push('\\'),
            },
            ':' => fields.push(std::mem::take(&mut cur)),
            _ => cur.push(c),
        }
    }
    fields.push(cur);
    fields
}

pub fn parse_wireguard_names(output: &str) -> Vec<String> {
    let mut names = Vec::new();
    for line in output.lines() {
        let fields = parse_t_fields(line);
        if fields.len() >= 2 && fields[1] == "wireguard" && !fields[0].is_empty() {
            names.push(fields[0].clone());
        }
    }
    names
}

#[cfg(test)]
mod tests {
    use super::*;

    fn prof(id: &str) -> Profile {
        Profile {
            id: id.to_string(),
            label: label_for(id),
            country: country_for(id),
            iface: id.to_string(),
            mtu: None,
        }
    }

    #[test]
    fn parses_escaped_colon_in_name() {
        let fields = parse_t_fields(r"My\:Home:802-11-wireless:abc");
        assert_eq!(fields, ["My:Home", "802-11-wireless", "abc"]);
    }

    #[test]
    fn parses_escaped_backslash() {
        let fields = parse_t_fields(r"a\\b:wireguard:u");
        assert_eq!(fields, ["a\\b", "wireguard", "u"]);
    }

    #[test]
    fn filters_wireguard_names() {
        let out = "wg-alpha:wireguard:u1\nwlan0:802-11-wireless:u2\nde7:wireguard:u3\n";
        assert_eq!(parse_wireguard_names(out), ["wg-alpha", "de7"]);
    }

    #[test]
    fn resolves_exact_and_unique_prefix() {
        let ids = [
            "alphaone".to_owned(),
            "alphatwo".to_owned(),
            "beta".to_owned(),
        ];
        assert_eq!(resolve_alias("beta", &ids), Some("beta".to_owned()));
        assert_eq!(resolve_alias("alphao", &ids), Some("alphaone".to_owned()));
        assert_eq!(resolve_alias("alpha", &ids), None);
        assert_eq!(resolve_alias("nope", &ids), None);
    }

    #[test]
    fn labels_and_countries_are_generic() {
        assert_eq!(label_for("ch2"), "Switzerland 2");
        assert_eq!(country_for("de7"), "Germany");
        assert_eq!(country_for("wg-alpha"), "");
        assert_eq!(label_for("tun9"), "TUN 9");
        assert_eq!(country_for("wgch9"), "Switzerland");
        assert_eq!(label_for("wgch9"), "Switzerland 9");
        assert_eq!(country_code_for("", "wgch9"), "CH");
        assert_eq!(label_for("wg-RO-FREE-30"), "Romania 30");
        assert_eq!(country_code_for("United Kingdom", "x"), "GB");
    }

    #[test]
    fn dedupes_preserving_order() {
        let ids = ["beta".to_owned(), "alpha".to_owned(), "beta".to_owned()];
        assert_eq!(order_profiles(&ids), ["beta", "alpha"]);
    }

    #[test]
    fn grouping_and_fastest() {
        let profiles = vec![prof("ch1"), prof("ro2"), prof("ch3"), prof("office-gw")];
        let groups = group_by_country(&profiles);
        let codes: Vec<&str> = groups.iter().map(|g| g.code.as_str()).collect();
        assert!(codes.contains(&"CH") && codes.contains(&"RO") && codes.contains(&"WG"));
        let ch = groups.iter().find(|g| g.code == "CH").unwrap();
        assert_eq!(ch.profiles.len(), 2);
        let lat: HashMap<String, i64> = HashMap::from([("ch1".into(), 120), ("ch3".into(), 42)]);
        assert_eq!(best_latency_ms(ch, &lat), Some(42));
        assert_eq!(fastest_profile(&ch, &lat).id, "ch3");
        assert_eq!(ch.name, "Switzerland");
        let other = groups.iter().find(|g| g.code == "WG").unwrap();
        assert_eq!(other.name, "Other");
    }

    #[test]
    fn handshake_and_duration_formatting() {
        assert_eq!(format_handshake_age(None), "waiting");
        assert_eq!(format_handshake_age(Some(12)), "12s ago");
        assert_eq!(format_handshake_age(Some(240)), "4m ago");
        assert_eq!(format_handshake_age(Some(7200)), "2h ago");
        assert!(is_handshake_stale(Some(180)));
        assert!(!is_handshake_stale(Some(30)));
        assert!(!is_handshake_stale(None));
        assert_eq!(format_duration_secs(65), "01:05");
        assert_eq!(format_duration_secs(3725), "01:02:05");
        assert_eq!(format_bytes(512), "512 B");
        assert_eq!(format_bytes(2048), "2.0 KB");
    }
}
