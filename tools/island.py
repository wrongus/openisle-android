#!/usr/bin/env python3
"""Makes a small island of our own to try the app with, without any files of the game. usage: island.py FOLDER"""
import math
import struct
import sys
from pathlib import Path

BLOCKS, V = 4, 17


def height(x, z):  # In cells, from 0 to 64
    d = math.hypot(x - 32, z - 32)
    h = 70 * max(0, 1 - (d / 30) ** 2) + 9 * math.sin(x * .45) * math.cos(z * .38) * max(0, 1 - d / 30)
    return 0 if d > 30 else max(2, min(200, int(h)))


def land():
    blocks, table = b'', bytearray(1024)
    for n in range(BLOCKS * BLOCKS):
        gx, gz = n // BLOCKS, n % BLOCKS
        table[(gx + 10) * 32 + gz + 10] = n + 1
        b = bytearray(2520)
        for x in range(V):
            for z in range(V):
                X, Z = gx * 16 + x, gz * 16 + z
                h = height(X, Z)
                light = max(60, min(255, 190 + 9 * (height(X - 1, Z) - h) + 5 * (h - height(X, Z + 1))))
                o = (x * V + z) * 8
                b[o + 3] = b[o + 5] = light
                b[o + 4] = h
        struct.pack_into('<IffII', b, 2312, n + 1, (gx + 10) * 160, (gz + 10) * 160, gx + 10, gz + 10)
        blocks += bytes(b)
    country = struct.pack('<I', 0)
    for a in range(256):  # Sand, then grass, then rock
        lo, hi, w = (0, 1, max(0, 255 - a * 20)) if a < 30 else (1, 2, max(0, min(255, 255 - (a - 40) * 9)))
        country += struct.pack('<III', lo, hi, w)
    materials = b''
    for r, g, b in ((25, 22, 14), (8, 16, 5), (14, 13, 12)):
        m = bytearray(struct.pack('<H', 0))
        for i in range(65536):
            k = ((i * 7919) ^ (i >> 5)) % 5 - 2
            m += struct.pack('<H', max(0, min(31, r + k)) << 10 | max(0, min(31, g + k)) << 5 | max(0, min(31, b + k)))
        materials += bytes(m)
    noise = bytes((i * 48271 >> 7) & 255 for i in range(65536))
    bump = bytes(127 + ((i * 69621 >> 9) & 31) - 16 for i in range(65536))
    head = struct.pack('<I', BLOCKS * BLOCKS + 1) + bytes(table) + struct.pack('<6I', 3, 1, 2520, 131074, 3076, 0)
    return head + blocks + country + materials + noise + bump


SCRIPT = '''LOAD_LANDSCAPE("Data\\Landscape\\Test.lnd")
CREATE_TOWN(0, "1920.0,1920.0", "PLAYER_ONE", 0, "CELTIC")
CREATE_TOWN_CENTRE(0, "1920.0,1920.0", "CELTIC_TOWN_CENTRE", 0, 1000, 0)
'''


def main(folder):
    (folder / 'Data/Landscape').mkdir(parents=True, exist_ok=True)
    (folder / 'Scripts').mkdir(exist_ok=True)
    (folder / 'Data/Landscape/Test.lnd').write_bytes(land())
    lines = [SCRIPT]
    for i in range(14):
        a, r = i * 2.4, 40 + i * 9
        lines.append(f'CREATE_ABODE(0, "{1920 + math.cos(a) * r:.1f},{1920 + math.sin(a) * r:.1f}", "CELTIC_ABODE_A", {i * 300}, 1000, 0, 0)\n')
        lines.append(f'CREATE_NEW_TREE(0, "{1920 + math.sin(a) * r * 1.3:.1f},{1920 + math.cos(a) * r * 1.3:.1f}", 1, 0, 1.0, 1.0)\n')
    (folder / 'Scripts/Land1.txt').write_text(''.join(lines))


main(Path(sys.argv[1]))
