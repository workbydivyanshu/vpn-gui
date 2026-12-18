use eframe::egui::{self, Color32, FontId, Margin, TextStyle};

pub const BG: Color32 = Color32::from_rgb(0x0f, 0x12, 0x11);
pub const PANEL: Color32 = Color32::from_rgb(0x16, 0x1a, 0x18);
pub const CARD: Color32 = Color32::from_rgb(0x1a, 0x1f, 0x1d);
pub const CARD_ACTIVE: Color32 = Color32::from_rgb(0x16, 0x22, 0x1b);
pub fn hairline() -> Color32 {
    Color32::from_white_alpha(18)
}
pub const TEXT: Color32 = Color32::from_rgb(0xe9, 0xed, 0xea);
pub const DIM: Color32 = Color32::from_rgb(0x9f, 0xb0, 0xa6);
pub const FAINT: Color32 = Color32::from_rgb(0x66, 0x75, 0x6d);
pub const ACCENT: Color32 = Color32::from_rgb(0x3d, 0xdc, 0x97);
pub const ACCENT_DEEP: Color32 = Color32::from_rgb(0x1d, 0x3a, 0x2c);
pub const ERROR: Color32 = Color32::from_rgb(0xe0, 0x7a, 0x6e);
pub const BTN_TONAL: Color32 = Color32::from_rgb(0x24, 0x2a, 0x27);
pub const RADIUS_CARD: u8 = 14;
pub const RADIUS_BTN: u8 = 10;

pub fn apply(ctx: &egui::Context) {
    ctx.global_style_mut(|style| {
        style.visuals.panel_fill = BG;
        style.visuals.window_fill = PANEL;
        style.visuals.selection.bg_fill = ACCENT_DEEP;
        style.visuals.selection.stroke.color = ACCENT;
        style.spacing.item_spacing = egui::vec2(8.0, 10.0);
        style.spacing.button_padding = egui::vec2(16.0, 9.0);
        style.spacing.window_margin = Margin::same(20);
        style.text_styles.insert(
            TextStyle::Name("Display".into()),
            FontId::proportional(26.0),
        );
        style
            .text_styles
            .insert(TextStyle::Name("Readout".into()), FontId::monospace(13.0));
        style
            .text_styles
            .insert(TextStyle::Body, FontId::proportional(14.0));
        style
            .text_styles
            .insert(TextStyle::Button, FontId::proportional(13.5));
        style
            .text_styles
            .insert(TextStyle::Small, FontId::proportional(11.5));
    });
}
