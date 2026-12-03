"""Renders the iOS app icon from the same shapes as app/src/main/res/drawable/ic_launcher.xml.

Run from the project root: python tools/generate_ios_icon.py
iOS rounds the corners itself, so the image is a full opaque square.
"""
import json
import os

from PIL import Image, ImageDraw

SIZE = 1024
SUPER = 4  # draw large, then downsample for smooth edges
OUT = "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset"

scale = SIZE * SUPER / 108


def pts(coords):
    return [(x * scale, y * scale) for x, y in coords]


hexagon = pts([(54, 16), (87, 35), (87, 73), (54, 92), (21, 73), (21, 35)])
letter = pts([(34, 38), (42, 38), (42, 50), (66, 50), (66, 38), (74, 38), (74, 70), (66, 70),
              (66, 58), (42, 58), (42, 70), (34, 70)])

image = Image.new("RGB", (SIZE * SUPER, SIZE * SUPER), "#090F20")
draw = ImageDraw.Draw(image)
draw.polygon(hexagon, fill="#17305B")
# Repeat two points so the starting corner is joined like the others.
draw.line(hexagon + hexagon[:2], fill="#63A8FF", width=round(3 * scale), joint="curve")
draw.polygon(letter, fill="#EFF6FF")
image = image.resize((SIZE, SIZE), Image.LANCZOS)

os.makedirs(OUT, exist_ok=True)
image.save(os.path.join(OUT, "icon-1024.png"), optimize=True)
with open(os.path.join(OUT, "Contents.json"), "w", newline="\n") as f:
    json.dump({"images": [{"filename": "icon-1024.png", "idiom": "universal", "platform": "ios",
                           "size": "1024x1024"}], "info": {"author": "xcode", "version": 1}}, f, indent=2)
with open(os.path.join(os.path.dirname(OUT), "Contents.json"), "w", newline="\n") as f:
    json.dump({"info": {"author": "xcode", "version": 1}}, f, indent=2)
