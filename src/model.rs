//! Profile identity and nmcli `-t` parsing. Pure, no I/O.

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Profile {
    pub id: String,
    pub label: String,
    pub country: &'static str,
    pub iface: String,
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
    if !country.is_empty()
        && !tail.is_empty()
        && head.len() <= 3
        && head.chars().all(|c| c.is_ascii_alphabetic())
    {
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
    }

    #[test]
    fn dedupes_preserving_order() {
        let ids = ["beta".to_owned(), "alpha".to_owned(), "beta".to_owned()];
        assert_eq!(order_profiles(&ids), ["beta", "alpha"]);
    }
}
