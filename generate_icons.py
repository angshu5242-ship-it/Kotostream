import os
from PIL import Image

# Paths
ico_path = r"C:\Users\angsh\.gemini\antigravity\scratch\Kotostream-app-for-windows-and-android\windows\Assets\KotoStream.ico"
work_dir = r"C:\Users\angsh\.gemini\antigravity\scratch\Kotostream-app-for-windows-and-android\icon_work"

os.makedirs(work_dir, exist_ok=True)

# Open ICO and get the largest image
ico = Image.open(ico_path)
print(f"ICO format: {ico.format}, size: {ico.size}, mode: {ico.mode}")

# Get all frames
frames = []
try:
    while True:
        frames.append(ico.copy())
        ico.seek(ico.tell() + 1)
except EOFError:
    pass

print(f"Found {len(frames)} frames in ICO")

# Find the largest frame
largest = max(frames, key=lambda f: f.width * f.height)
print(f"Largest frame: {largest.size}")

# Save as source PNG
source_png = os.path.join(work_dir, "source.png")
largest.save(source_png, "PNG")
print(f"Saved source PNG: {source_png}")

# Android icon sizes
sizes = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

# Generate for mobile
mobile_base = r"C:\Users\angsh\.gemini\antigravity\scratch\Kotostream-app-for-windows-and-android\android-mobile\app\src\main\res"
for dpi, size in sizes.items():
    dpi_dir = os.path.join(mobile_base, f"mipmap-{dpi}")
    os.makedirs(dpi_dir, exist_ok=True)
    
    # Regular icon
    icon = largest.resize((size, size), Image.LANCZOS)
    icon.save(os.path.join(dpi_dir, "ic_launcher.png"), "PNG")
    
    # Round icon (with rounded corners)
    mask = Image.new("L", (size, size), 0)
    from PIL import ImageDraw
    draw = ImageDraw.Draw(mask)
    draw.rounded_rectangle([0, 0, size, size], radius=size//4, fill=255)
    round_icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    round_icon.paste(icon, (0, 0), mask)
    round_icon.save(os.path.join(dpi_dir, "ic_launcher_round.png"), "PNG")
    
    print(f"Generated mobile {dpi}: {size}x{size}")

# Generate for TV
tv_base = r"C:\Users\angsh\.gemini\antigravity\scratch\Kotostream-app-for-windows-and-android\android-tv\app\src\main\res"
for dpi, size in sizes.items():
    dpi_dir = os.path.join(tv_base, f"mipmap-{dpi}")
    os.makedirs(dpi_dir, exist_ok=True)
    
    icon = largest.resize((size, size), Image.LANCZOS)
    icon.save(os.path.join(dpi_dir, "ic_launcher.png"), "PNG")
    
    # Round icon
    mask = Image.new("L", (size, size), 0)
    draw = ImageDraw.Draw(mask)
    draw.rounded_rectangle([0, 0, size, size], radius=size//4, fill=255)
    round_icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    round_icon.paste(icon, (0, 0), mask)
    round_icon.save(os.path.join(dpi_dir, "ic_launcher_round.png"), "PNG")
    
    print(f"Generated TV {dpi}: {size}x{size}")

# Generate TV banner (320x180)
tv_banner_dir = os.path.join(tv_base, "drawable-xhdpi")
os.makedirs(tv_banner_dir, exist_ok=True)

# Create banner with app name
banner = Image.new("RGBA", (320, 180), (8, 10, 15, 255))
# Paste logo centered
logo_size = 120
logo = largest.resize((logo_size, logo_size), Image.LANCZOS)
logo_x = (320 - logo_size) // 2
logo_y = (180 - logo_size) // 2 - 20
banner.paste(logo, (logo_x, logo_y), logo)

# Add text "KotoStream" below
from PIL import ImageDraw, ImageFont
draw = ImageDraw.Draw(banner)
try:
    font = ImageFont.truetype("arial.ttf", 24)
except:
    font = ImageFont.load_default()
text = "KotoStream"
text_bbox = draw.textbbox((0, 0), text, font=font)
text_w = text_bbox[2] - text_bbox[0]
text_x = (320 - text_w) // 2
text_y = logo_y + logo_size + 10
draw.text((text_x, text_y), text, fill=(255, 255, 255, 255), font=font)

banner.save(os.path.join(tv_banner_dir, "tv_banner.png"), "PNG")
print(f"Generated TV banner: 320x180")

# Also generate for other densities
for dpi, scale in [("mdpi", 1), ("hdpi", 1.5), ("xhdpi", 2), ("xxhdpi", 3), ("xxxhdpi", 4)]:
    dpi_dir = os.path.join(tv_base, f"drawable-{dpi}")
    os.makedirs(dpi_dir, exist_ok=True)
    w = int(320 * scale)
    h = int(180 * scale)
    banner_resized = banner.resize((w, h), Image.LANCZOS)
    banner_resized.save(os.path.join(dpi_dir, "tv_banner.png"), "PNG")
    print(f"Generated TV banner {dpi}: {w}x{h}")

print("All icons generated successfully!")