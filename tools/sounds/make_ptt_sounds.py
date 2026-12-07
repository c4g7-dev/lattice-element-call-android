#!/usr/bin/env python3

# Copyright (c) 2026 Element Creations Ltd.
#
# SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
# Please see LICENSE files in the repository root for full details.

"""Lattice: render the desktop's push to talk sounds into call/impl/src/main/res/raw.

Usage: tools/sounds/make_ptt_sounds.py call/impl/src/main/res/raw
"""

# Renders the desktop's push to talk sounds (element-call/src/voice/pushToTalkSounds.ts) as the
# Web Audio graph there plays them, at 48 kHz, 16-bit mono, without the sound effect volume
# (SoundPool applies it on Android).
import math, struct, sys, wave

RATE = 48000
SOUNDS = {
    "on": dict(frm=640.0, to=960.0, gain=0.14, length=0.055),
    "off": dict(frm=820.0, to=520.0, gain=0.10, length=0.06),
}
ATTACK = 0.006
FLOOR = 0.0001
TAIL = 0.01

def render(frm, to, gain, length):
    n = int(round((length + TAIL) * RATE))
    out = []
    phase = 0.0
    for i in range(n):
        t = i / RATE
        f = frm * (to / frm) ** (min(t, length) / length)
        if t < ATTACK:
            g = gain * t / ATTACK
        elif t < length:
            g = gain * (FLOOR / gain) ** ((t - ATTACK) / (length - ATTACK))
        else:
            g = FLOOR
        out.append(math.sin(phase) * g)
        phase += 2 * math.pi * f / RATE
    return out

for name, p in SOUNDS.items():
    samples = render(p["frm"], p["to"], p["gain"], p["length"])
    path = f"{sys.argv[1]}/element_call_lattice_ptt_{name}.wav"
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(round(s * 32767))) for s in samples))
    print(path, len(samples), max(abs(s) for s in samples))
