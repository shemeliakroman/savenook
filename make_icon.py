"""Generates SaveNook squircle icon variants for both Windows (.png/.ico) and Android mipmaps/previews."""
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

HERE = Path(__file__).parent
WIN_ICONS_DIR = HERE / "icons"
ANDROID_RES = HERE / "android" / "app" / "src" / "main" / "res"
S = 1024  # supersample base
k = S / 1024

VARIANTS = {
    "classic": {
        "c1": (255, 92, 92),
        "c2": (176, 14, 40),
        "glyph": (255, 255, 255, 255),
        "shadow": (60, 0, 10, 255),
        "border": None,
        "gloss": 30,
    },
    "amoled": {
        "c1": (16, 16, 22),
        "c2": (0, 0, 0),
        "glyph": (255, 255, 255, 255),
        "shadow": (229, 56, 59, 255),
        "border": (229, 56, 59, 255),
        "gloss": 16,
    },
    "violet": {
        "c1": (168, 85, 247),
        "c2": (76, 29, 149),
        "glyph": (255, 255, 255, 255),
        "shadow": (30, 0, 70, 255),
        "border": None,
        "gloss": 30,
    },
    "emerald": {
        "c1": (34, 197, 94),
        "c2": (20, 83, 45),
        "glyph": (255, 255, 255, 255),
        "shadow": (0, 40, 20, 255),
        "border": None,
        "gloss": 28,
    },
    "ocean": {
        "c1": (56, 189, 248),
        "c2": (30, 58, 138),
        "glyph": (255, 255, 255, 255),
        "shadow": (10, 20, 60, 255),
        "border": None,
        "gloss": 30,
    },
    "sunset": {
        "c1": (251, 146, 60),
        "c2": (185, 28, 28),
        "glyph": (255, 255, 255, 255),
        "shadow": (70, 15, 0, 255),
        "border": None,
        "gloss": 30,
    },
    "light": {
        "c1": (255, 255, 255),
        "c2": (226, 229, 236),
        "glyph": (24, 24, 32, 255),
        "shadow": (120, 125, 140, 255),
        "border": (200, 205, 218, 255),
        "gloss": 18,
    },
}

MIPMAPS = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}


def px(v):
    return int(v * k)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def render_variant(spec, round_mask=False):
    c1, c2 = spec["c1"], spec["c2"]
    grad = Image.new("RGB", (S, S))
    gd = ImageDraw.Draw(grad)
    step = 4
    for i in range(0, 2 * S, step):
        gd.line([(i, 0), (0, i)], fill=lerp(c1, c2, i / (2 * S)), width=step + 2)

    bg_mask = Image.new("L", (S, S), 0)
    if round_mask:
        ImageDraw.Draw(bg_mask).ellipse([px(48), px(48), px(976), px(976)], fill=255)
    else:
        ImageDraw.Draw(bg_mask).rounded_rectangle([px(56), px(56), px(968), px(968)], radius=px(220), fill=255)

    icon = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    icon.paste(grad, (0, 0), bg_mask)

    # Subtle gloss
    gloss = Image.new("L", (S, S), 0)
    ImageDraw.Draw(gloss).ellipse([px(-200), px(-620), px(1224), px(470)], fill=spec["gloss"])
    gloss = gloss.filter(ImageFilter.GaussianBlur(px(6)))
    gloss = ImageChops.multiply(gloss, bg_mask)
    icon = Image.composite(Image.new("RGBA", (S, S), (255, 255, 255, 255)), icon, gloss)
    icon.putalpha(bg_mask)

    # Optional subtle border (for amoled / light)
    if spec.get("border"):
        bd = ImageDraw.Draw(icon)
        if round_mask:
            bd.ellipse([px(56), px(56), px(968), px(968)], outline=spec["border"], width=px(24))
        else:
            bd.rounded_rectangle([px(66), px(66), px(958), px(958)], radius=px(210), outline=spec["border"], width=px(24))

    # Glyph: rounded play-arrow pointing down + tray
    glyph = Image.new("L", (S, S), 0)
    g = ImageDraw.Draw(glyph)
    r = px(46)
    tri = [(px(292) + r, px(262) + r * 0.6), (px(732) - r, px(262) + r * 0.6), (px(512), px(640) - r * 1.4)]
    g.polygon(tri, fill=255)
    for a, b in zip(tri, tri[1:] + tri[:1]):
        g.line([a, b], fill=255, width=2 * r)
    for x, y in tri:
        g.ellipse([x - r, y - r, x + r, y + r], fill=255)
    g.rounded_rectangle([px(282), px(716), px(742), px(796)], radius=px(40), fill=255)

    shadow = glyph.filter(ImageFilter.GaussianBlur(px(12)))
    shadow = ImageChops.offset(shadow, 0, px(12)).point(lambda v: int(v * 0.35))
    shadow = ImageChops.multiply(shadow, bg_mask)
    icon.paste(spec["shadow"], (0, 0), shadow)
    icon.putalpha(bg_mask)
    icon.paste(spec["glyph"], (0, 0), glyph)
    return icon


def main():
    WIN_ICONS_DIR.mkdir(parents=True, exist_ok=True)
    drawable_dir = ANDROID_RES / "drawable"
    drawable_dir.mkdir(parents=True, exist_ok=True)

    for name, spec in VARIANTS.items():
        sq = render_variant(spec, round_mask=False)
        rd = render_variant(spec, round_mask=True)

        # Windows assets
        win_png = sq.resize((256, 256), Image.LANCZOS)
        win_png.save(WIN_ICONS_DIR / f"{name}.png")
        sq.save(
            WIN_ICONS_DIR / f"{name}.ico",
            sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
        )

        # Keep root classic icon.png & icon.ico synced
        if name == "classic":
            sq.save(HERE / "icon.png")
            sq.save(
                HERE / "icon.ico",
                sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
            )

        # Android preview drawable for Settings icon picker
        sq.resize((96, 96), Image.LANCZOS).save(drawable_dir / f"ic_preview_{name}.png")

        # Android mipmaps
        for folder, size in MIPMAPS.items():
            out_dir = ANDROID_RES / folder
            out_dir.mkdir(parents=True, exist_ok=True)
            sq_s = sq.resize((size, size), Image.LANCZOS)
            rd_s = rd.resize((size, size), Image.LANCZOS)
            sq_s.save(out_dir / f"ic_launcher_{name}.png")
            rd_s.save(out_dir / f"ic_launcher_{name}_round.png")
            if name == "classic":
                sq_s.save(out_dir / "ic_launcher.png")
                rd_s.save(out_dir / "ic_launcher_round.png")

    print(f"ICONS_GENERATED variants={len(VARIANTS)}")


if __name__ == "__main__":
    main()
