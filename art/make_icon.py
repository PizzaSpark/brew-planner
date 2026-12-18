"""Placeholder icon (NOT for Modrinth: rule 6.2 bans AI-made images). Draws a 32x32 potion bottle on the
Anvil Order style tile and saves it scaled up. Replace with a hand-drawn icon before publishing.

Run: python art/make_icon.py   ->  src/main/resources/assets/brew-planner/icon.png (512x512)
"""
from pathlib import Path
from PIL import Image

N = 32
img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
px = img.load()

def put(x, y, c):
    if 0 <= x < N and 0 <= y < N:
        px[x, y] = c

def rect(x0, y0, x1, y1, c):  # inclusive
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            put(x, y, c)

# background tile: dark slate gradient, rounded corners, amber rim
top, bot = (34, 39, 50), (18, 21, 28)
for y in range(N):
    t = y / (N - 1)
    c = tuple(round(top[i] * (1 - t) + bot[i] * t) for i in range(3)) + (255,)
    for x in range(N):
        put(x, y, c)
for (x, y) in [(0,0),(1,0),(0,1),(31,0),(30,0),(31,1),(0,31),(1,31),(0,30),(31,31),(30,31),(31,30)]:
    put(x, y, (0, 0, 0, 0))
rim = (214, 107, 255, 255)  # Brew Planner pink-purple
for i in range(2, 30):
    put(i, 0, rim); put(i, 31, rim); put(0, i, rim); put(31, i, rim)
put(1, 1, rim); put(30, 1, rim); put(1, 30, rim); put(30, 30, rim)

OUT = (14, 16, 21, 255)
GLASS, GLASS_HI = (170, 190, 210, 255), (225, 235, 245, 255)
L1, L2, L3 = (120, 50, 170, 255), (170, 85, 225, 255), (215, 160, 255, 255)
CORK, CORK_D = (176, 124, 72, 255), (128, 86, 48, 255)

# round flask body
cx, cy, r = 15.5, 19.5, 8.2
for y in range(N):
    for x in range(N):
        if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
            put(x, y, GLASS)
# liquid, lower part of the flask
for y in range(17, N):
    for x in range(N):
        if (x - cx) ** 2 + (y - cy) ** 2 <= (r - 1.2) ** 2:
            put(x, y, L2 if y > 17 else L3)
for y in range(22, N):
    for x in range(N):
        if (x - cx) ** 2 + (y - cy) ** 2 <= (r - 1.2) ** 2 and x > 17:
            put(x, y, L1)
# neck and cork
rect(13, 7, 18, 11, GLASS)
rect(12, 4, 19, 6, CORK); rect(12, 6, 19, 6, CORK_D)
# glass highlight
for (x, y) in [(10, 16), (10, 17), (11, 15), (9, 18), (9, 19), (14, 8), (14, 9), (14, 10)]:
    put(x, y, GLASS_HI)
# bubbles
for (x, y) in [(14, 21), (17, 19), (13, 24)]:
    put(x, y, L3)
# outline
shape = {(x, y) for y in range(N) for x in range(N) if px[x, y] in (GLASS, GLASS_HI, L1, L2, L3, CORK, CORK_D)}
for (x, y) in shape:
    for dx, dy in ((1,0),(-1,0),(0,1),(0,-1)):
        if (x+dx, y+dy) not in shape:
            put(x+dx, y+dy, OUT)
# sparkles
S, P3 = (250, 220, 255, 255), (214, 107, 255, 255)
for (x, y) in [(24, 7), (6, 9), (26, 14)]:
    put(x, y, S); put(x-1, y, P3); put(x+1, y, P3); put(x, y-1, P3); put(x, y+1, P3)

out = Path(__file__).resolve().parent.parent / "src/main/resources/assets/brew-planner/icon.png"
img.resize((512, 512), Image.NEAREST).save(out)
img.save(Path(__file__).resolve().parent / "icon-32.png")
print("saved", out)
