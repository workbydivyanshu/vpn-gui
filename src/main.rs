mod backend;
mod model;
mod theme;

use backend::{BackendError, Snapshot};
use eframe::egui::{
    self, Align, Button, Color32, CornerRadius, Frame, Layout, Margin, RichText, ScrollArea, Sense,
    Stroke, Ui, Vec2,
};
use model::Profile;
use std::sync::mpsc::{Receiver, Sender, channel};
use std::time::{Duration, Instant};

enum Op {
    Refresh,
    Connect(String),
    Disconnect,
}

enum OpDone {
    Snapshot(Result<Snapshot, String>),
    Changed(Result<(), String>),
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
        };
        app.dispatch(Op::Refresh);
        app
    }

    fn dispatch(&mut self, op: Op) {
        if self.busy {
            return;
        }
        self.busy = true;
        if self.tx.send(op).is_err() {
            self.busy = false;
            self.error = Some("Background worker unavailable".to_owned());
        }
    }

    fn poll(&mut self) {
        while let Ok(done) = self.rx.try_recv() {
            match done {
                OpDone::Snapshot(Ok(snap)) => {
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
                    self.error = Some(msg);
                    self.busy = false;
                    self.dispatch(Op::Refresh);
                }
            }
        }
        if !self.busy && self.last_poll.elapsed() > Duration::from_secs(2) {
            self.dispatch(Op::Refresh);
        }
    }

    fn run_test_hooks(&mut self) {
        let View::Ready(snap) = &self.view else {
            return;
        };
        if let Some(want) = self.test_connect.take() {
            let ids: Vec<String> = snap.profiles.iter().map(|p| p.id.clone()).collect();
            if let Some(id) = model::resolve_alias(&want, &ids) {
                self.dispatch(Op::Connect(id));
            }
            return;
        }
        if self.test_off && snap.active.is_some() {
            self.test_off = false;
            self.dispatch(Op::Disconnect);
        }
    }
}

fn status_dot(ui: &mut Ui, color: Color32) {
    let (rect, _) = ui.allocate_exact_size(Vec2::splat(12.0), Sense::hover());
    ui.painter().circle_filled(rect.center(), 4.5, color);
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

fn header(ui: &mut Ui, snap: &Snapshot) {
    ui.label(
        RichText::new("NetworkManager · WireGuard")
            .size(11.0)
            .color(theme::FAINT),
    );
    ui.add_space(6.0);
    ui.horizontal(|ui| {
        let (dot, word) = match &snap.active {
            Some(_) => (theme::ACCENT, "Connected"),
            None => (theme::FAINT, "Not connected"),
        };
        status_dot(ui, dot);
        ui.label(RichText::new(word).size(26.0).color(theme::TEXT));
    });
    ui.add_space(2.0);
    let sub = match &snap.active {
        Some(id) => snap
            .profiles
            .iter()
            .find(|p| &p.id == id)
            .map_or_else(|| id.clone(), |p| p.label.clone()),
        None => "All tunnels down — pick a profile below".to_owned(),
    };
    ui.label(RichText::new(sub).size(13.0).color(theme::DIM));
}

fn readout(ui: &mut Ui, snap: &Snapshot) {
    let Some(details) = &snap.details else {
        return;
    };
    ui.add_space(14.0);
    Frame::new()
        .fill(theme::PANEL)
        .stroke(Stroke::new(1.0, theme::hairline()))
        .corner_radius(CornerRadius::same(12))
        .inner_margin(Margin::same(16))
        .show(ui, |ui| {
            ui.columns(3, |cols| {
                let stats = [
                    ("Tunnel", details.tunnel_ip.as_str()),
                    ("DNS", details.dns.as_str()),
                ];
                for (i, (name, value)) in stats.iter().enumerate() {
                    cols[i].label(RichText::new(*name).size(10.5).color(theme::FAINT));
                    cols[i].label(
                        RichText::new(if value.is_empty() { "—" } else { value })
                            .monospace()
                            .size(13.0)
                            .color(theme::TEXT),
                    );
                }
                cols[2].label(RichText::new("Public").size(10.5).color(theme::FAINT));
                match &details.public {
                    Some((ip, country)) => {
                        cols[2].label(RichText::new(ip).monospace().size(13.0).color(theme::TEXT));
                        if !country.is_empty() {
                            cols[2].label(RichText::new(country).size(11.0).color(theme::DIM));
                        }
                    }
                    None => {
                        cols[2].label(RichText::new("—").monospace().size(13.0).color(theme::TEXT));
                    }
                }
            });
        });
}

fn profile_card(app: &mut App, ui: &mut Ui, profile: &Profile, active: Option<&str>) {
    let is_active = active == Some(profile.id.as_str());
    let fill = if is_active {
        theme::CARD_ACTIVE
    } else {
        theme::CARD
    };
    let stroke = if is_active {
        Stroke::new(1.2, theme::ACCENT)
    } else {
        Stroke::new(1.0, theme::hairline())
    };
    Frame::new()
        .fill(fill)
        .stroke(stroke)
        .corner_radius(CornerRadius::same(theme::RADIUS_CARD))
        .inner_margin(Margin::same(16))
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                status_dot(
                    ui,
                    if is_active {
                        theme::ACCENT
                    } else {
                        theme::FAINT
                    },
                );
                ui.vertical(|ui| {
                    ui.label(
                        RichText::new(&profile.label)
                            .size(15.0)
                            .color(theme::TEXT)
                            .strong(),
                    );
                    let meta = format!("{} · iface {}", profile.id, profile.iface);
                    ui.label(RichText::new(meta).monospace().size(11.0).color(theme::DIM));
                });
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if app.busy {
                        ui.add_enabled(false, Button::new("Working…"));
                    } else if is_active {
                        if tonal_button(ui, "Disconnect") {
                            app.dispatch(Op::Disconnect);
                        }
                    } else {
                        let label = if active.is_some() {
                            "Switch"
                        } else {
                            "Connect"
                        };
                        if primary_button(ui, label) {
                            app.dispatch(Op::Connect(profile.id.clone()));
                        }
                    }
                });
            });
        });
}

impl App {
    fn ready_view(&mut self, ui: &mut Ui, snap: &Snapshot) {
        header(ui, snap);
        readout(ui, snap);
        ui.add_space(16.0);
        if snap.profiles.is_empty() {
            Frame::new()
                .fill(theme::CARD)
                .stroke(Stroke::new(1.0, theme::hairline()))
                .corner_radius(CornerRadius::same(theme::RADIUS_CARD))
                .inner_margin(Margin::same(20))
                .show(ui, |ui| {
                    ui.label(
                        RichText::new("No WireGuard profiles found")
                            .size(15.0)
                            .color(theme::TEXT)
                            .strong(),
                    );
                    ui.add_space(6.0);
                    ui.label(
                        RichText::new(
                            "Add one with nmcli, or check the profiles managed by the vpn CLI.",
                        )
                        .size(13.0)
                        .color(theme::DIM),
                    );
                });
            return;
        }
        let profiles = snap.profiles.clone();
        let active = snap.active.clone();
        for profile in &profiles {
            profile_card(self, ui, profile, active.as_deref());
            ui.add_space(8.0);
        }
    }

    fn failed_view(&mut self, ui: &mut Ui, msg: &str) {
        ui.label(
            RichText::new("NetworkManager · WireGuard")
                .size(11.0)
                .color(theme::FAINT),
        );
        ui.add_space(10.0);
        ui.label(
            RichText::new("Couldn't read the profiles")
                .size(20.0)
                .color(theme::TEXT),
        );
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
                ui.label(
                    RichText::new(text)
                        .monospace()
                        .size(11.0)
                        .color(theme::FAINT),
                );
            });
        });
        if let Some(err) = &self.error {
            ui.add_space(8.0);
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
                                    ui.label(
                                        RichText::new("Reading profiles…")
                                            .size(14.0)
                                            .color(theme::DIM),
                                    );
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
        ui.ctx().request_repaint_after(Duration::from_millis(400));
    }
}

fn main() -> eframe::Result {
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([460.0, 720.0])
            .with_min_inner_size([380.0, 460.0])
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
