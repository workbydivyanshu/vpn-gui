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
pub const WARN: Color32 = Color32::from_rgb(0xe5, 0xb1, 0x4a);
pub const BTN_TONAL: Color32 = Color32::from_rgb(0x24, 0x2a, 0x27);
pub const RADIUS_CARD: u8 = 14;
pub const RADIUS_BTN: u8 = 10;

#[derive(Debug, Clone, Copy)]
pub struct CountryPalette {
    pub accent: Color32,
    pub deep: Color32,
    pub card_active: Color32,
}

pub const NEUTRAL: CountryPalette = CountryPalette {
    accent: ACCENT,
    deep: ACCENT_DEEP,
    card_active: CARD_ACTIVE,
};

pub fn palette_for(code: &str) -> CountryPalette {
    match code {
        "CH" => CountryPalette {
            accent: Color32::from_rgb(0xe8, 0x5d, 0x6b),
            deep: Color32::from_rgb(0x3a, 0x1f, 0x24),
            card_active: Color32::from_rgb(0x28, 0x1c, 0x1f),
        },
        "RO" => CountryPalette {
            accent: Color32::from_rgb(0x5e, 0xa8, 0xff),
            deep: Color32::from_rgb(0x1e, 0x2e, 0x4a),
            card_active: Color32::from_rgb(0x1b, 0x26, 0x38),
        },
        "DE" => CountryPalette {
            accent: Color32::from_rgb(0xd9, 0xa4, 0x41),
            deep: Color32::from_rgb(0x38, 0x2d, 0x16),
            card_active: Color32::from_rgb(0x28, 0x23, 0x18),
        },
        "NL" => CountryPalette {
            accent: Color32::from_rgb(0xe0, 0x7a, 0x3f),
            deep: Color32::from_rgb(0x3a, 0x24, 0x16),
            card_active: Color32::from_rgb(0x2a, 0x20, 0x18),
        },
        "FR" => CountryPalette {
            accent: Color32::from_rgb(0x7a, 0x9c, 0xff),
            deep: Color32::from_rgb(0x22, 0x2c, 0x4d),
            card_active: Color32::from_rgb(0x1d, 0x23, 0x38),
        },
        "SE" => CountryPalette {
            accent: Color32::from_rgb(0x5b, 0xc0, 0xeb),
            deep: Color32::from_rgb(0x18, 0x30, 0x3d),
            card_active: Color32::from_rgb(0x18, 0x24, 0x2e),
        },
        "IS" => CountryPalette {
            accent: Color32::from_rgb(0x4f, 0xd1, 0xc5),
            deep: Color32::from_rgb(0x16, 0x36, 0x33),
            card_active: Color32::from_rgb(0x17, 0x28, 0x27),
        },
        "GB" => CountryPalette {
            accent: Color32::from_rgb(0xb1, 0x8c, 0xff),
            deep: Color32::from_rgb(0x2e, 0x24, 0x45),
            card_active: Color32::from_rgb(0x23, 0x1e, 0x33),
        },
        "US" => CountryPalette {
            accent: Color32::from_rgb(0x7d, 0xa8, 0xe8),
            deep: Color32::from_rgb(0x1f, 0x2c, 0x45),
            card_active: Color32::from_rgb(0x1d, 0x24, 0x35),
        },
        "JP" => CountryPalette {
            accent: Color32::from_rgb(0xff, 0x7e, 0xb6),
            deep: Color32::from_rgb(0x40, 0x22, 0x32),
            card_active: Color32::from_rgb(0x2e, 0x1e, 0x26),
        },
        "SG" => CountryPalette {
            accent: Color32::from_rgb(0x3f, 0xd9, 0xa4),
            deep: Color32::from_rgb(0x18, 0x36, 0x2b),
            card_active: Color32::from_rgb(0x18, 0x29, 0x22),
        },
        _ => NEUTRAL,
    }
}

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
