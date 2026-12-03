#!/usr/bin/env python3
"""Wraps the Care Log page source (published to claude.ai without a document head) into the full
document the app bundles. Must match MainActivity.wrap(), which does the same for offline copies."""
import sys
src = open(sys.argv[1], encoding="utf-8").read()
head = ('<!doctype html><html lang="en-GB"><head><meta charset="utf-8">'
        '<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">'
        '<link rel="stylesheet" href="fonts/fonts.css"><script src="seed.js"></script></head><body>')
open(sys.argv[2], "w", encoding="utf-8").write(head + src + "</body></html>")
