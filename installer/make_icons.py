"""Generate PrismPDF Studio precision-paper-engineering multi-size .ico and .png icon assets."""

from pathlib import Path
from PIL import Image, ImageDraw


def generate_icons(out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    size = 512
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    # Architectural deep petrol-teal rounded square (crisp tight radius)
    margin = 28
    radius = 84
    draw.rounded_rectangle(
        [margin, margin, size - margin, size - margin],
        radius=radius,
        fill=(14, 92, 100, 255),
    )
    # Subtle inner hairline border
    draw.rounded_rectangle(
        [margin + 10, margin + 10, size - margin - 10, size - margin - 10],
        radius=radius - 8,
        outline=(118, 198, 206, 95),
        width=4,
    )

    # Corner registration ticks (signature motif)
    tick_col = (210, 240, 242, 145)
    t = 18
    for cx, cy, sx, sy in [
        (82, 82, 1, 1),
        (size - 82, 82, -1, 1),
        (82, size - 82, 1, -1),
        (size - 82, size - 82, -1, -1),
    ]:
        draw.line([(cx, cy), (cx + t * sx, cy)], fill=tick_col, width=4)
        draw.line([(cx, cy), (cx, cy + t * sy)], fill=tick_col, width=4)

    # Crisp layered paper sheets (back offset sheet + front folded cotton sheet)
    draw.rounded_rectangle([142, 114, 348, 394], radius=14, fill=(10, 68, 74, 255))
    sheet = [(158, 98), (324, 98), (376, 150), (376, 398), (158, 398)]
    draw.polygon(sheet, fill=(248, 250, 251, 255))
    # Subtle dog-ear fold
    fold = [(324, 98), (324, 150), (376, 150)]
    draw.polygon(fold, fill=(207, 224, 227, 255))
    draw.line([(324, 98), (324, 150), (376, 150)], fill=(14, 92, 100, 120), width=4)

    # Precision typography lines + warm brass ink bar on the sheet
    draw.rectangle([194, 184, 314, 200], fill=(14, 92, 100, 235))
    draw.rectangle([194, 226, 340, 238], fill=(140, 158, 168, 190))
    draw.rectangle([194, 256, 336, 268], fill=(140, 158, 168, 175))
    draw.rectangle([194, 286, 294, 298], fill=(140, 158, 168, 160))
    # Brass registration dot/rule at bottom
    draw.rectangle([194, 336, 248, 348], fill=(214, 138, 42, 245))
    draw.ellipse([262, 334, 278, 350], fill=(14, 92, 100, 220))

    png_path = out_dir / "prism_pdf.png"
    ico_path = out_dir / "prism_pdf.ico"
    img.save(png_path, format="PNG")
    img.save(
        ico_path,
        format="ICO",
        sizes=[(256, 256), (128, 128), (64, 64), (48, 48), (32, 32), (24, 24), (16, 16)],
    )
    print(f"Generated {png_path} and {ico_path}")


if __name__ == "__main__":
    root = Path(__file__).resolve().parents[1] / "assets" / "icons"
    generate_icons(root)
