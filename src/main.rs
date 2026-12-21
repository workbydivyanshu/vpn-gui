mod backend;
mod model;
mod theme;

use backend::{BackendError, Snapshot};
use eframe::egui::{
    self, Align, Button, Color32, CornerRadius, Frame, Layout, Margin, Pos2, RichText, ScrollArea,
    Sense, Stroke, TextEdit, Ui, Vec2,
};
use model::{CheckStatus, CountryGroup, LeakItem, Profile};
use std::collections::{HashMap, HashSet};
use std::sync::mpsc::{channel, Receiver, Sender};
use std::time::{Duration, Instant};

#[derive(Clone)]
struct LeakParams {
    connected: bool,
    baseline_ip: Option<String>,
    dns: Option<String>,
    tun: Option<String>,
    current: Option<(String, String)>,
}

enum Op {
    Refresh,
    Connect(String),
    Disconnect,
    Ping(Vec<String>),
    Leak(LeakParams),
}

enum OpDone {
    Snapshot(Result<Snapshot, String>),
    Changed(Result<(), String>),
    Ping(HashMap<String, i64>),
    Leak(Vec<LeakItem>),
}

enum View {
    Loading,
    Ready(Snapshot),
    Failed(String),
}

struct App {
    tx: Sender<Op>,
    rx: Receiver<OpDone>,
    view: View,
    busy: bool,
    error: Option<String>,
    last_poll: Instant,
    test_connect: Option<String>,
    test_off: bool,
    test_ping: bool,
    test_leak: bool,
    search: String,
    expanded: HashSet<String>,
    expanded_init: bool,
    latencies: HashMap<String, i64>,
    pinging: bool,
    leak_open: bool,
    leak_running: bool,
    leak_items: Vec<LeakItem>,
    connected_since: Option<Instant>,
    pending_connect: Option<String>,
    baseline: Option<(String, String)>,
    prev_active: Option<String>,
}

fn spawn_worker(tx_op: Receiver<Op>, tx_done: Sender<OpDone>) {
    std::thread::spawn(move || {
        while let Ok(op) = tx_op.recv() {
            let done = match op {
                Op::Refresh => {
                    OpDone::Snapshot(backend::snapshot().map_err(|e: BackendError| e.to_string()))
                }
                Op::Connect(id) => {
                    OpDone::Changed(backend::connect(&id).map_err(|e| e.to_string()))
                }
                Op::Disconnect => OpDone::Changed(backend::disconnect().map_err(|e| e.to_string())),
                Op::Ping(ids) => {
                    let mut map = HashMap::new();
                    for id in ids {
                        map.insert(id.clone(), backend::ping_latency(&id));
                    }
                    OpDone::Ping(map)
                }
                Op::Leak(p) => OpDone::Leak(backend::leak_test(
                    p.connected,
                    p.baseline_ip.as_deref(),
                    p.dns.as_deref(),
                    p.tun.as_deref(),
                    p.current,
                )),
            };
            if tx_done.send(done).is_err() {
                break;
            }
        }
    });
}

impl App {
    fn new() -> Self {
        let (tx_op, rx_op) = channel::<Op>();
        let (tx_done, rx_done) = channel::<OpDone>();
        spawn_worker(rx_op, tx_done);
        let mut app = App {
            tx: tx_op,
            rx: rx_done,
            view: View::Loading,
            busy: false,
            error: None,
            last_poll: Instant::now() - Duration::from_secs(10),
            test_connect: std::env::var("VPN_GUI_TEST_CONNECT").ok(),
            test_off: std::env::var("VPN_GUI_TEST_DISCONNECT").is_ok_and(|v| v == "1"),
            test_ping: std::env::var("VPN_GUI_TEST_PING").is_ok_and(|v| v == "1"),
            test_leak: std::env::var("VPN_GUI_TEST_LEAK").is_ok_and(|v| v == "1"),
            search: String::new(),
            expanded: HashSet::new(),
            expanded_init: false,
            latencies: HashMap::new(),
            pinging: false,
            leak_open: false,
            leak_running: false,
            leak_items: Vec::new(),
            connected_since: None,
            pending_connect: None,
            baseline: None,
            prev_active: None,
        };
        app.dispatch(Op::Refresh);
        app
    }

    fn dispatch(&mut self, op: Op) {
        if self.busy {
            return;
        }
        match &op {
            Op::Connect(id) => self.pending_connect = Some(id.clone()),
            Op::Disconnect => self.pending_connect = None,
            _ => {}
        }
        self.busy = true;
        if self.tx.send(op).is_err() {
            self.busy = false;
            self.pinging = false;
            self.leak_running = false;
            self.error = Some("Background worker unavailable".to_owned());
        }
    }

    fn poll(&mut self) {
        while let Ok(done) = self.rx.try_recv() {
            match done {
                OpDone::Snapshot(Ok(snap)) => {
                    if snap.active.is_some() {
                        self.pending_connect = None;
                    }
                    if snap.active != self.prev_active {
                        self.connected_since = snap.active.as_ref().map(|_| Instant::now());
                        if let Some(active) = &snap.active
                            && let Some(p) = snap.profiles.iter().find(|p| &p.id == active) {
                                self.expanded.insert(p.country_code());
                            }
                        self.prev_active = snap.active.clone();
                    }
                    if snap.active.is_none()
                        && let Some(b) = &snap.baseline {
                            self.baseline = Some(b.clone());
                        }
                    self.view = View::Ready(snap);
                    self.busy = false;
                    self.last_poll = Instant::now();
                }
                OpDone::Snapshot(Err(msg)) => {
                    self.view = View::Failed(msg);
                    self.busy = false;
                    self.last_poll = Instant::now();
                }
                OpDone::Changed(Ok(())) => {
                    self.busy = false;
                    self.dispatch(Op::Refresh);
                }
                OpDone::Changed(Err(msg)) => {
                    self.pending_connect = None;
                    self.error = Some(msg);
                    self.busy = false;
                    self.dispatch(Op::Refresh);
                }
                OpDone::Ping(map) => {
                    self.latencies = map;
                    self.pinging = false;
                    self.busy = false;
                }
                OpDone::Leak(items) => {
                    self.leak_items = items;
                    self.leak_running = false;
                    self.busy = false;
                }
            }
        }
        if !self.busy && self.last_poll.elapsed() > Duration::from_secs(2) {
            self.dispatch(Op::Refresh);
        }
    }

    fn run_test_hooks(&mut self) {
        let (connect_id, do_off, ping_ids, leak_p) = {
            let View::Ready(snap) = &self.view else {
                return;
            };
            let ids: Vec<String> = snap.profiles.iter().map(|p| p.id.clone()).collect();
            let connect_id = self
                .test_connect
                .take()
                .and_then(|want| model::resolve_alias(&want, &ids));
            let do_off = self.test_off && snap.active.is_some();
            if do_off {
                self.test_off = false;
            }
            let ping_ids = if self.test_ping {
                self.test_ping = false;
                Some(ids)
            } else {
                None
            };
            let leak_p = if self.test_leak {
                self.test_leak = false;
                Some(self.leak_params(snap))
            } else {
                None
            };
            (connect_id, do_off, ping_ids, leak_p)
        };
        if let Some(id) = connect_id {
            self.dispatch(Op::Connect(id));
            return;
        }
        if do_off {
            self.dispatch(Op::Disconnect);
        }
        if let Some(ids) = ping_ids {
            if !ids.is_empty() && !self.busy {
                self.pinging = true;
                self.dispatch(Op::Ping(ids));
            }
            return;
        }
        if let Some(params) = leak_p {
            self.leak_open = true;
            self.leak_running = true;
            self.dispatch(Op::Leak(params));
        }
    }

    fn leak_params(&self, snap: &Snapshot) -> LeakParams {
        let connected = snap.active.is_some();
        let details = snap.details.as_ref();
        LeakParams {
            connected,
            baseline_ip: self.baseline.as_ref().map(|b| b.0.clone()),
            dns: details.map(|d| d.dns.clone()),
            tun: details.map(|d| d.iface.clone()),
            current: details.and_then(|d| d.public.clone()),
        }
    }

    fn start_ping(&mut self, snap: &Snapshot) {
        if self.busy || self.pinging {
            return;
        }
        let ids: Vec<String> = snap.profiles.iter().map(|p| p.id.clone()).collect();
        if ids.is_empty() {
            return;
        }
        self.pinging = true;
        self.dispatch(Op::Ping(ids));
    }

    fn start_leak(&mut self, snap: &Snapshot) {
        if self.busy || self.leak_running {
            self.leak_open = true;
            return;
        }
        self.leak_open = true;
        self.leak_running = true;
        self.leak_items.clear();
        let params = self.leak_params(snap);
        self.dispatch(Op::Leak(params));
    }
}

fn status_dot(ui: &mut Ui, color: Color32) {
    let (rect, _) = ui.allocate_exact_size(Vec2::splat(12.0), Sense::hover());
    ui.painter().circle_filled(rect.center(), 4.5, color);
}

fn fade(c: Color32, alpha: f32) -> Color32 {
    Color32::from_rgba_unmultiplied(c.r(), c.g(), c.b(), (255.0 * alpha.clamp(0.0, 1.0)) as u8)
}

fn primary_button(ui: &mut Ui, text: &str) -> bool {
    ui.add(
        Button::new(RichText::new(text).color(theme::BG).size(13.5))
            .fill(theme::TEXT)
            .corner_radius(CornerRadius::same(theme::RADIUS_BTN)),
    )
    .clicked()
}

fn tonal_button(ui: &mut Ui, text: &str) -> bool {
    ui.add(
        Button::new(RichText::new(text).color(theme::TEXT).size(13.5))
            .fill(theme::BTN_TONAL)
            .corner_radius(CornerRadius::same(theme::RADIUS_BTN)),
    )
    .clicked()
}

fn power_orb(ui: &mut Ui, palette: theme::CountryPalette, connected: bool, busy: bool, enabled: bool) -> bool {
    let (rect, resp) = ui.allocate_exact_size(Vec2::splat(64.0), Sense::click());
    let painter = ui.painter();
    let center = rect.center();
    let ring = if connected || busy {
        palette.accent
    } else {
        fade(theme::DIM, 0.65)
    };
    if resp.hovered() && enabled {
        painter.circle_stroke(center, 30.0, Stroke::new(1.0, fade(palette.accent, 0.55)));
    }
    painter.circle_stroke(center, 26.0, Stroke::new(2.5, ring));
    if busy {
        let t = ui.ctx().input(|i| i.time);
        let start_deg = (t * 220.0) % 360.0;
        for i in 0..22 {
            let a1 = (start_deg + i as f64 * 3.4).to_radians();
            let a2 = (start_deg + (i + 1) as f64 * 3.4).to_radians();
            let p1 = Pos2::new(center.x + a1.cos() as f32 * 26.0, center.y + a1.sin() as f32 * 26.0);
            let p2 = Pos2::new(center.x + a2.cos() as f32 * 26.0, center.y + a2.sin() as f32 * 26.0);
            painter.line_segment([p1, p2], Stroke::new(2.5, palette.accent));
        }
    }
    painter.circle_filled(center, if connected { 9.0 } else { 6.0 }, if connected { palette.accent } else { theme::DIM });
    resp.clicked() && enabled
}

fn hero_card(app: &mut App, ui: &mut Ui, snap: &Snapshot) {
    let active_profile = snap
        .active
        .as_ref()
        .and_then(|id| snap.profiles.iter().find(|p| &p.id == id));
    let connected = active_profile.is_some();
    let pending_profile = app
        .pending_connect
        .as_ref()
        .and_then(|id| snap.profiles.iter().find(|p| &p.id == id));
    let connecting = !connected && pending_profile.is_some();
    let palette = active_profile
        .or(pending_profile)
        .map(|p| theme::palette_for(&p.country_code()))
        .unwrap_or(theme::NEUTRAL);
    let quick = active_profile
        .cloned()
        .or_else(|| snap.profiles.first().cloned());
    let (headline, subtitle, pill): (String, String, String) = if let Some(p) = active_profile {
        let country = if p.country.is_empty() { p.label.clone() } else { p.country.to_string() };
        (country, p.label.clone(), "Protected".to_string())
    } else if let Some(p) = pending_profile {
        let country = if p.country.is_empty() { p.label.clone() } else { p.country.to_string() };
        (country, "Negotiating WireGuard handshake…".to_string(), "Connecting…".to_string())
    } else {
        let sub = match &app.baseline {
            Some((ip, country)) if !country.is_empty() => format!("Direct · {ip} · {country}"),
            Some((ip, _)) => format!("Direct · {ip}"),
            None => "All tunnels down — pick a country below".to_string(),
        };
        ("Not connected".to_string(), sub, "Standby".to_string())
    };

    let highlighted = connected || connecting;
    let fill = if highlighted { palette.card_active } else { theme::CARD };
    let stroke = if highlighted {
        Stroke::new(1.2, fade(palette.accent, 0.75))
    } else {
        Stroke::new(1.0, theme::hairline())
    };
    let mut orb_clicked = false;
    let response = Frame::new()
        .fill(fill)
        .stroke(stroke)
        .corner_radius(CornerRadius::same(18))
        .inner_margin(Margin::same(20))
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.horizontal(|ui| {
                        status_dot(ui, if connected || connecting { palette.accent } else { theme::FAINT });
                        ui.label(RichText::new(&pill).size(11.5).color(if connected { palette.accent } else { theme::DIM }));
                    });
                    ui.add_space(8.0);
                    ui.label(RichText::new(&headline).size(26.0).color(theme::TEXT));
                    ui.add_space(2.0);
                    ui.label(RichText::new(&subtitle).size(13.0).color(if connected { fade(palette.accent, 0.9) } else { theme::DIM }));
                });
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    let enabled = !app.busy && (connected || quick.is_some());
                    if power_orb(ui, palette, connected, connecting, enabled) {
                        orb_clicked = true;
                    }
                });
            });
            if connected
                && let Some(details) = &snap.details {
                    let after = details.public.as_ref().map(|p| p.0.clone());
                    let baseline_ip = app.baseline.as_ref().map(|b| b.0.clone());
                    let changed = match (&after, &baseline_ip) {
                        (Some(a), Some(b)) => a != b,
                        _ => false,
                    };
                    ui.add_space(14.0);
                    Frame::new()
                        .fill(theme::PANEL)
                        .stroke(Stroke::new(1.0, theme::hairline()))
                        .corner_radius(CornerRadius::same(10))
                        .inner_margin(Margin::same(12))
                        .show(ui, |ui| {
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.label(RichText::new("Public IP").size(10.5).color(theme::FAINT));
                                    ui.label(
                                        RichText::new(after.as_deref().unwrap_or("Checking…"))
                                            .monospace()
                                            .size(13.0)
                                            .color(if changed { palette.accent } else { theme::TEXT }),
                                    );
                                    if changed
                                        && let Some(b) = &baseline_ip {
                                            ui.label(RichText::new(format!("was {b}")).size(11.0).color(theme::FAINT));
                                        }
                                });
                                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                    if changed {
                                        Frame::new()
                                            .fill(palette.deep)
                                            .corner_radius(CornerRadius::same(6))
                                            .inner_margin(Margin::same(7))
                                            .show(ui, |ui| {
                                                ui.label(RichText::new("Changed").size(11.0).color(palette.accent));
                                            });
                                    }
                                });
                            });
                        });
                    ui.add_space(12.0);
                    let session = app
                        .connected_since
                        .map(|t| model::format_duration_secs(t.elapsed().as_secs() as i64))
                        .unwrap_or_else(|| "00:00".to_string());
                    let mtu_val = details
                        .mtu
                        .or_else(|| active_profile.and_then(|p| p.mtu))
                        .map(|m| m.to_string())
                        .unwrap_or_else(|| "Auto".to_string());
                    ui.columns(4, |cols| {
                        let cells: [(&str, String); 4] = [
                            ("Tunnel", if details.tunnel_ip.is_empty() { "—".to_string() } else { details.tunnel_ip.clone() }),
                            ("DNS", if details.dns.is_empty() { "—".to_string() } else { details.dns.clone() }),
                            ("MTU", mtu_val.clone()),
                            ("Session", session.clone()),
                        ];
                        for (i, (name, value)) in cells.iter().enumerate() {
                            cols[i].label(RichText::new(*name).size(10.5).color(theme::FAINT));
                            cols[i].label(RichText::new(value.as_str()).monospace().size(12.5).color(theme::TEXT));
                        }
                    });
                    ui.add_space(8.0);
                    ui.horizontal(|ui| {
                        let rx = details.rx_bytes.map(model::format_bytes).unwrap_or_else(|| "—".to_string());
                        let tx = details.tx_bytes.map(model::format_bytes).unwrap_or_else(|| "—".to_string());
                        ui.label(RichText::new(format!("↓ {rx}  ↑ {tx}")).size(11.5).color(palette.accent));
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            let stale = model::is_handshake_stale(details.handshake_age_secs);
                            ui.label(
                                RichText::new(format!("Handshake {}", model::format_handshake_age(details.handshake_age_secs)))
                                    .size(11.5)
                                    .color(if stale { theme::ERROR } else { theme::FAINT }),
                            );
                        });
                    });
                }
        });
    let rect = response.response.rect;
    let center = Pos2::new(rect.right() - 96.0, rect.top() + 58.0);
    let painter = ui.painter();
    for (radius, alpha) in [(36.0f32, 0.16f32), (62.0, 0.10), (92.0, 0.06)] {
        painter.circle_stroke(
            center,
            radius,
            Stroke::new(1.0, fade(palette.accent, if connected { alpha } else { alpha * 0.5 })),
        );
    }
    if orb_clicked {
        if connected {
            app.dispatch(Op::Disconnect);
        } else if let Some(p) = quick {
            app.dispatch(Op::Connect(p.id));
        }
    }
}

fn quick_tiles(app: &mut App, ui: &mut Ui, snap: &Snapshot) {
    let dns_value = snap
        .details
        .as_ref()
        .map(|d| {
            let first = d.dns.split(',').next().unwrap_or("").trim();
            if first.is_empty() { "Default".to_string() } else { first.to_string() }
        })
        .unwrap_or_else(|| "Default".to_string());
    let best = {
        let groups = model::group_by_country(&snap.profiles);
        groups.iter().filter_map(|g| model::best_latency_ms(g, &app.latencies)).min()
    };
    let speed_value = match best {
        Some(v) => format!("{v} ms"),
        None => "—".to_string(),
    };
    let pinging = app.pinging;
    let busy = app.busy;
    ui.columns(3, |cols| {
        for (i, (label, value)) in [
            ("DNS", dns_value.as_str()),
            ("Privacy", "Leak check"),
            ("Speed", speed_value.as_str()),
        ]
        .iter()
        .enumerate()
        {
            Frame::new()
                .fill(theme::CARD)
                .stroke(Stroke::new(1.0, theme::hairline()))
                .corner_radius(CornerRadius::same(12))
                .inner_margin(Margin::same(12))
                .show(&mut cols[i], |ui| {
                    ui.label(RichText::new(*label).size(10.5).color(theme::FAINT));
                    ui.label(RichText::new(*value).size(13.0).color(theme::TEXT).strong());
                    if *label == "Privacy"
                        && tonal_button(ui, "Check") {
                            app.start_leak(snap);
                        }
                    if *label == "Speed" {
                        let text = if pinging { "Pinging…" } else { "Ping" };
                        if !busy && !pinging && tonal_button(ui, text) {
                            app.start_ping(snap);
                        }
                    }
                });
        }
    });
}

fn server_row(app: &mut App, ui: &mut Ui, profile: &Profile, active: Option<&str>) {
    let is_active = active == Some(profile.id.as_str());
    let palette = theme::palette_for(&profile.country_code());
    let fill = if is_active { palette.card_active } else { theme::CARD };
    let stroke = if is_active {
        Stroke::new(1.2, palette.accent)
    } else {
        Stroke::new(1.0, theme::hairline())
    };
    Frame::new()
        .fill(fill)
        .stroke(stroke)
        .corner_radius(CornerRadius::same(theme::RADIUS_CARD))
        .inner_margin(Margin::same(14))
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                status_dot(ui, if is_active { palette.accent } else { theme::FAINT });
                ui.vertical(|ui| {
                    ui.label(RichText::new(&profile.label).size(15.0).color(theme::TEXT).strong());
                    let mut meta = format!("{} · iface {}", profile.id, profile.iface);
                    if let Some(m) = profile.mtu {
                        meta.push_str(&format!(" · MTU {m}"));
                    }
                    ui.label(RichText::new(meta).monospace().size(11.0).color(theme::DIM));
                });
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if app.busy {
                        ui.add_enabled(false, Button::new("Working…"));
                    } else if is_active {
                        if tonal_button(ui, "Off") {
                            app.dispatch(Op::Disconnect);
                        }
                    } else {
                        let label = if active.is_some() { "Switch" } else { "Connect" };
                        if primary_button(ui, label) {
                            app.dispatch(Op::Connect(profile.id.clone()));
                        }
                    }
                    if let Some(v) = app.latencies.get(&profile.id).copied() {
                        let (text, color) = if v < 0 {
                            ("—".to_string(), theme::FAINT)
                        } else if v < 60 {
                            (format!("{v} ms"), theme::ACCENT)
                        } else if v < 150 {
                            (format!("{v} ms"), theme::WARN)
                        } else {
                            (format!("{v} ms"), theme::ERROR)
                        };
                        ui.label(RichText::new(text).size(12.0).color(color));
                        ui.add_space(6.0);
                    }
                });
            });
        });
}

fn country_card(app: &mut App, ui: &mut Ui, group: &CountryGroup, snap: &Snapshot) {
    let palette = theme::palette_for(&group.code);
    let active_in_group = snap
        .active
        .as_ref()
        .and_then(|id| group.profiles.iter().find(|p| &p.id == id));
    let is_active = active_in_group.is_some();
    let expanded = app.expanded.contains(&group.code) || !app.search.is_empty();
    let meta = if let Some(p) = active_in_group {
        format!("Active · {}", p.label)
    } else {
        let word = if group.profiles.len() == 1 { "1 server" } else { "" };
        let base = if word.is_empty() {
            format!("{} servers", group.profiles.len())
        } else {
            word.to_string()
        };
        match model::best_latency_ms(group, &app.latencies) {
            Some(v) => format!("{base} · best {v} ms"),
            None => base,
        }
    };
    let fill = if is_active { palette.card_active } else { theme::CARD };
    let stroke = if is_active {
        Stroke::new(1.2, palette.accent)
    } else {
        Stroke::new(1.0, theme::hairline())
    };
    let mut toggled = false;
    let mut quick_connect: Option<String> = None;
    let mut do_disconnect = false;
    Frame::new()
        .fill(fill)
        .stroke(stroke)
        .corner_radius(CornerRadius::same(16))
        .inner_margin(Margin::same(14))
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                Frame::new()
                    .fill(palette.deep)
                    .corner_radius(CornerRadius::same(8))
                    .inner_margin(Margin::same(8))
                    .show(ui, |ui| {
                        ui.label(RichText::new(&group.code).size(12.0).color(palette.accent).strong());
                    });
                ui.add_space(4.0);
                ui.vertical(|ui| {
                    ui.label(RichText::new(&group.name).size(15.0).color(theme::TEXT).strong());
                    ui.label(RichText::new(&meta).size(11.5).color(if is_active { palette.accent } else { theme::DIM }));
                });
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if tonal_button(ui, if expanded { "⌄" } else { "›" }) {
                        toggled = true;
                    }
                    ui.add_space(4.0);
                    if !app.busy {
                        if is_active {
                            if tonal_button(ui, "Off") {
                                do_disconnect = true;
                            }
                        } else {
                            let label = if snap.active.is_some() { "Switch" } else { "Connect" };
                            if primary_button(ui, label) {
                                quick_connect = Some(model::fastest_profile(group, &app.latencies).id.clone());
                            }
                        }
                    }
                });
            });
            if expanded {
                ui.separator();
                ui.add_space(4.0);
                for profile in &group.profiles {
                    server_row(app, ui, profile, snap.active.as_deref());
                    ui.add_space(8.0);
                }
            }
        });
    if toggled {
        if app.expanded.contains(&group.code) {
            app.expanded.remove(&group.code);
        } else {
            app.expanded.insert(group.code.clone());
        }
    }
    if do_disconnect {
        app.dispatch(Op::Disconnect);
    }
    if let Some(id) = quick_connect {
        app.dispatch(Op::Connect(id));
    }
}

fn leak_window(app: &mut App, ui: &mut Ui, snap: &Snapshot) {
    if !app.leak_open {
        return;
    }
    let params_snap = snap.clone();
    let mut open = app.leak_open;
    egui::Window::new("Privacy check")
        .open(&mut open)
        .collapsible(false)
        .resizable(false)
        .default_width(360.0)
        .show(ui.ctx(), |ui| {
            if app.leak_running && app.leak_items.is_empty() {
                ui.horizontal(|ui| {
                    ui.spinner();
                    ui.label(RichText::new("Running leak check…").size(13.0).color(theme::DIM));
                });
            } else {
                for item in &app.leak_items.clone() {
                    let color = match item.status {
                        CheckStatus::Pass => theme::ACCENT,
                        CheckStatus::Warn => theme::WARN,
                        CheckStatus::Fail => theme::ERROR,
                        CheckStatus::Skip => theme::FAINT,
                    };
                    ui.horizontal(|ui| {
                        ui.vertical(|ui| {
                            ui.label(RichText::new(&item.name).size(13.0).color(theme::TEXT).strong());
                            ui.label(RichText::new(&item.detail).size(11.5).color(theme::DIM));
                        });
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            ui.label(RichText::new(item.status.label()).size(11.5).color(color).strong());
                        });
                    });
                    ui.add_space(6.0);
                }
            }
            ui.add_space(6.0);
            if tonal_button(ui, "Run again") {
                app.start_leak(&params_snap);
            }
        });
    app.leak_open = open;
}

impl App {
    fn ready_view(&mut self, ui: &mut Ui, snap: &Snapshot) {
        hero_card(self, ui, snap);
        ui.add_space(10.0);
        quick_tiles(self, ui, snap);
        ui.add_space(12.0);
        ui.add(
            TextEdit::singleline(&mut self.search)
                .hint_text("Search country or server…")
                .desired_width(f32::INFINITY),
        );
        ui.add_space(10.0);
        if snap.profiles.is_empty() {
            Frame::new()
                .fill(theme::CARD)
                .stroke(Stroke::new(1.0, theme::hairline()))
                .corner_radius(CornerRadius::same(theme::RADIUS_CARD))
                .inner_margin(Margin::same(20))
                .show(ui, |ui| {
                    ui.label(RichText::new("No WireGuard profiles found").size(15.0).color(theme::TEXT).strong());
                    ui.add_space(6.0);
                    ui.label(
                        RichText::new("Add one with nmcli, or check the profiles managed by the vpn CLI.")
                            .size(13.0)
                            .color(theme::DIM),
                    );
                });
            leak_window(self, ui, snap);
            return;
        }
        let query = self.search.trim().to_lowercase();
        let mut groups = model::group_by_country(&snap.profiles);
        if !query.is_empty() {
            for group in &mut groups {
                group.profiles.retain(|p| {
                    p.label.to_lowercase().contains(&query)
                        || p.id.to_lowercase().contains(&query)
                        || p.country.to_lowercase().contains(&query)
                });
            }
            groups.retain(|g| !g.profiles.is_empty());
        }
        if !self.expanded_init {
            self.expanded_init = true;
            let first_code = snap
                .active
                .as_ref()
                .and_then(|id| snap.profiles.iter().find(|p| &p.id == id).map(|p| p.country_code()))
                .or_else(|| groups.first().map(|g| g.code.clone()));
            if let Some(code) = first_code {
                self.expanded.insert(code);
            }
        }
        ui.horizontal(|ui| {
            ui.label(
                RichText::new(format!("Countries · {}", groups.len()))
                    .size(11.5)
                    .color(theme::FAINT),
            );
            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                let text = if self.pinging { "Pinging…" } else { "Ping" };
                if !self.busy && !self.pinging && tonal_button(ui, text) {
                    self.start_ping(snap);
                }
            });
        });
        ui.add_space(8.0);
        if groups.is_empty() {
            ui.label(RichText::new("No servers match your search.").size(13.0).color(theme::DIM));
        }
        for group in &groups.clone() {
            country_card(self, ui, group, snap);
            ui.add_space(8.0);
        }
        leak_window(self, ui, snap);
    }

    fn failed_view(&mut self, ui: &mut Ui, msg: &str) {
        ui.label(RichText::new("NetworkManager · WireGuard").size(11.0).color(theme::FAINT));
        ui.add_space(10.0);
        ui.label(RichText::new("Couldn't read the profiles").size(20.0).color(theme::TEXT));
        ui.add_space(8.0);
        ui.add(egui::Label::new(RichText::new(msg).size(13.0).color(theme::ERROR)).wrap());
        ui.add_space(8.0);
        ui.label(
            RichText::new(
                "On this machine the app talks to NetworkManager through nmcli. Install it, or check the connection and retry.",
            )
            .size(13.0)
            .color(theme::DIM),
        );
        ui.add_space(14.0);
        if primary_button(ui, "Retry") {
            self.dispatch(Op::Refresh);
        }
    }

    fn footer(&mut self, ui: &mut Ui) {
        ui.add_space(6.0);
        ui.horizontal(|ui| {
            if tonal_button(ui, "Refresh") {
                self.dispatch(Op::Refresh);
            }
            if self.busy {
                ui.spinner();
            }
            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                let ago = self.last_poll.elapsed().as_secs();
                let text = if ago < 2 {
                    "checked just now".to_owned()
                } else {
                    format!("checked {ago}s ago")
                };
                ui.label(RichText::new(text).monospace().size(11.0).color(theme::FAINT));
            });
        });
        if let Some(err) = &self.error {
            ui.add_space(8.0);
            let err = err.clone();
            ui.add(egui::Label::new(RichText::new(err).size(12.5).color(theme::ERROR)).wrap());
        }
    }
}

impl eframe::App for App {
    fn ui(&mut self, ui: &mut Ui, _frame: &mut eframe::Frame) {
        self.poll();
        self.run_test_hooks();
        Frame::new()
            .fill(theme::BG)
            .inner_margin(Margin::same(20))
            .show(ui, |ui| {
                ScrollArea::vertical()
                    .auto_shrink([false, false])
                    .show(ui, |ui| {
                        ui.add_space(4.0);
                        let view_kind = match &self.view {
                            View::Loading => 0u8,
                            View::Ready(_) => 1u8,
                            View::Failed(_) => 2u8,
                        };
                        match view_kind {
                            0 => {
                                ui.horizontal(|ui| {
                                    ui.spinner();
                                    ui.label(RichText::new("Reading profiles…").size(14.0).color(theme::DIM));
                                });
                            }
                            1 => {
                                if let View::Ready(snap) = &self.view {
                                    let snap = snap.clone();
                                    self.ready_view(ui, &snap);
                                }
                            }
                            _ => {
                                if let View::Failed(msg) = &self.view {
                                    let msg = msg.clone();
                                    self.failed_view(ui, &msg);
                                }
                            }
                        }
                        self.footer(ui);
                    });
            });
        let delay = if self.connected_since.is_some() || self.pinging || self.leak_running || self.busy {
            250
        } else {
            600
        };
        ui.ctx().request_repaint_after(Duration::from_millis(delay));
    }
}

fn main() -> eframe::Result {
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([480.0, 760.0])
            .with_min_inner_size([400.0, 520.0])
            .with_title("VPN"),
        ..Default::default()
    };
    eframe::run_native(
        "VPN",
        options,
        Box::new(|cc| {
            theme::apply(&cc.egui_ctx);
            Ok(Box::new(App::new()))
        }),
    )
}
