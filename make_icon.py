import struct, zlib, os

W = H = 96
px = bytearray(W * H * 4)

def setp(x, y, r, g, b, a):
    if 0 <= x < W and 0 <= y < H:
        i = (y * W + x) * 4
        px[i:i+4] = bytes((r, g, b, a))

for y in range(H):
    for x in range(W):
        # green rounded disc
        if (x - 48) ** 2 + (y - 48) ** 2 <= 46 ** 2:
            setp(x, y, 29, 185, 84, 255)
        # white note head (ellipse)
        if ((x - 36) / 11.5) ** 2 + ((y - 66) / 8.5) ** 2 <= 1:
            setp(x, y, 255, 255, 255, 255)
        # stem
        if 44 <= x <= 49 and 24 <= y <= 66:
            setp(x, y, 255, 255, 255, 255)
        # flag
        if 49 <= x <= 68 and 24 <= y <= 46 and (y - 24) <= (x - 49) * 1.15 and (y - 24) >= (x - 49) * 0.25 - 6:
            setp(x, y, 255, 255, 255, 255)
        # second note head
        if ((x - 62) / 11.5) ** 2 + ((y - 61) / 8.5) ** 2 <= 1:
            setp(x, y, 255, 255, 255, 255)
        if 70 <= x <= 75 and 20 <= y <= 61:
            setp(x, y, 255, 255, 255, 255)
        if 75 <= x <= 88 and 20 <= y <= 38 and (y - 20) <= (x - 75) * 1.0 and (y - 20) >= (x - 75) * 0.2 - 5:
            setp(x, y, 255, 255, 255, 255)

def chunk(tag, data):
    return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)

raw = b''.join(b'\x00' + bytes(px[y*W*4:(y+1)*W*4]) for y in range(H))
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', W, H, 8, 6, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b'')
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'res', 'drawable', 'ic_note.png')
os.makedirs(os.path.dirname(out), exist_ok=True)
open(out, 'wb').write(png)
print('wrote', out, len(png))
