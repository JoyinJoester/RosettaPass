"""Generate launcher resources from the supplied artwork. Requires Pillow.

Run from any directory: python tools/generate-launcher-icon.py
The source is kept outside Android resources and is not included in the APK.
"""

from pathlib import Path

from PIL import Image, ImageDraw


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "artwork" / "app-icon-source.png"
RESOURCES = ROOT / "app/src/main/res"
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
BACKGROUND = (0, 0, 0, 255)


def foreground(artwork: Image.Image, density: float) -> Image.Image:
    # Android adaptive layers are 108 dp; the launcher mask exposes 72 dp.
    # Keep the visible artwork inside the central 66 dp safe circle.
    layer_size = round(108 * density)
    width = round(62 * density)
    height = round(width * artwork.height / artwork.width)
    scaled = artwork.resize((width, height), Image.Resampling.LANCZOS)
    layer = Image.new("RGBA", (layer_size, layer_size))
    layer.alpha_composite(scaled, ((layer_size - width) // 2, (layer_size - height) // 2))
    return layer


def preview(layer: Image.Image) -> None:
    # Show the actual 72 dp launcher viewport under common icon masks.
    full = Image.new("RGBA", layer.size, BACKGROUND)
    full.alpha_composite(layer)
    visible = full.crop((72, 72, 360, 360))
    sheet = Image.new("RGB", (660, 340), "#E9E7ED")
    draw = ImageDraw.Draw(sheet)
    for index, name in enumerate(("Circle", "Rounded square", "Square")):
        mask = Image.new("L", (288, 288))
        mask_draw = ImageDraw.Draw(mask)
        if index == 0:
            mask_draw.ellipse((0, 0, 287, 287), fill=255)
        elif index == 1:
            mask_draw.rounded_rectangle((0, 0, 287, 287), radius=64, fill=255)
        else:
            mask_draw.rectangle((0, 0, 287, 287), fill=255)
        icon = visible.copy()
        icon.putalpha(mask)
        x = 30 + index * 220
        sheet.paste(icon.resize((160, 160), Image.Resampling.LANCZOS), (x, 30),
                    icon.resize((160, 160), Image.Resampling.LANCZOS))
        small = icon.resize((48, 48), Image.Resampling.LANCZOS)
        sheet.paste(small, (x + 56, 226), small)
        draw.text((x + 25, 294), name, fill="#28242E")
    output = ROOT / "build/icon-preview.png"
    output.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(output)
    print(output)


def main() -> None:
    artwork = Image.open(SOURCE).convert("RGBA")
    # Discard practically invisible alpha specks before centering the supplied image.
    alpha = artwork.getchannel("A").point(lambda value: 0 if value < 8 else value)
    artwork.putalpha(alpha)
    artwork = artwork.crop(alpha.getbbox())
    for density_name, density in DENSITIES.items():
        output = RESOURCES / f"drawable-{density_name}" / "ic_launcher_foreground.webp"
        output.parent.mkdir(parents=True, exist_ok=True)
        layer = foreground(artwork, density)
        layer.save(output, "WEBP", lossless=True, method=6)
        print(f"{output.relative_to(ROOT)}: {output.stat().st_size:,} bytes")
    preview(foreground(artwork, 4))


if __name__ == "__main__":
    main()
