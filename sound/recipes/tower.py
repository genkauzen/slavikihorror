"""Стон мачты и эфир прежней смены (одобрены 24.12.2026). В мод: slaviki_story sounds/mast.ogg и sounds/radio/shift.ogg."""
import sys, pathlib
sys.path.insert(0, 'sound')
from kit import *
import numpy as np
RAW = ROOT / 'sound/raw/sonniss-gdc-2026'
used = {}


def rec(part, name, **kw):
    f = sorted(p for p in RAW.rglob('*.wav') if part in p.name)
    assert f, part
    used.setdefault(name, []).append(f[0])
    return trim(load(f[0], **kw), -45)


# мачта вышки стонет под весом
n = 'mast'
x = speed(rec('Metal Scrape Low Tonal', n), .9)
save(level(fade(trim(band(x, lo=45, hi=2800), -30)[:secs(5)], .01, 1.0), -22), n)
# эфир прежней смены: приёмник поймал волну
n = 'shift'
x = rec('Radio Ham Loop Static', n)
save(level(fade(band(x, lo=300, hi=3400)[:secs(2.4)], .03, .5), -24), n)
