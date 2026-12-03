#!/usr/bin/env python3
"""Draws the Forever Home launcher icon (a house with a lit window on the app's blue) at every Android size."""
from PIL import Image, ImageDraw
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "android/res"
def icon(px):
    s = 4 * px                                  # draw large, then shrink for smooth edges
    im = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([0, 0, s - 1, s - 1], radius=int(s * 0.23), fill=(52, 84, 217, 255))
    d.ellipse([int(s*.18), int(s*.60), int(s*.82), int(s*.92)], fill=(43, 70, 190, 255))     # ground shadow
    w = (255, 255, 255, 255)
    roof = [(s*.50, s*.18), (s*.84, s*.47), (s*.16, s*.47)]
    d.polygon(roof, fill=w)
    d.rectangle([int(s*.24), int(s*.45), int(s*.76), int(s*.80)], fill=w)
    d.rectangle([int(s*.64), int(s*.22), int(s*.72), int(s*.36)], fill=w)                     # chimney
    d.rectangle([int(s*.44), int(s*.60), int(s*.56), int(s*.80)], fill=(52, 84, 217, 255))     # door
    d.rectangle([int(s*.30), int(s*.53), int(s*.40), int(s*.63)], fill=(242, 182, 64, 255))   # lit window
    d.rectangle([int(s*.60), int(s*.53), int(s*.70), int(s*.63)], fill=(242, 182, 64, 255))
    return im.resize((px, px), Image.LANCZOS)
for name, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
    d = os.path.join(root, "mipmap-" + name)
    os.makedirs(d, exist_ok=True)
    icon(px).save(os.path.join(d, "ic_launcher.png"))
icon(512).save(os.path.join(os.path.dirname(root), "icon-512.png"))
print("icons written")
