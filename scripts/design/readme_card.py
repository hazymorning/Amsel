"""What the README's pictures share: their width and corners, and the app's colours by day and at night."""
import math

W = 1200
CORNER, SMOOTHING = 72, 0.6  # continuous corners, as ui/theme/SmoothShape.kt draws them
# Surface1 and Ink in ui/theme/Color.kt.
FIELD = {"light": "#E9E8E1", "dark": "#1B1C19"}
INK = {"light": "#191A17", "dark": "#E6E5DE"}


def corners(w, h, radius):
    budget = min(w, h) / 2
    r = min(radius, budget)
    s = max(0.0, min(SMOOTHING, budget / r - 1))
    p = min((1 + s) * r, budget)
    arc = 90 * (1 - s)
    chord = math.sin(math.radians(arc / 2)) * r * math.sqrt(2)
    c = r * math.tan(math.radians((90 - arc) / 4)) * math.cos(math.radians(45 * s))
    d = c * math.tan(math.radians(45 * s))
    b = (p - chord - c - d) / 3
    a = 2 * b
    for angle, ux, uy, vx, vy, x, y in ((-45, 1, 0, 0, 1, w, 0), (45, 0, 1, -1, 0, w, h),
                                        (135, -1, 0, 0, -1, 0, h), (225, 0, -1, 1, 0, 0, 0)):
        sx, sy, ex, ey = x - ux * p, y - uy * p, x + vx * p, y + vy * p
        cx, cy = x - ux * r + vx * r, y - uy * r + vy * r
        start, end = math.radians(angle - arc / 2), math.radians(angle + arc / 2)
        into = ((sx, sy), (sx + ux * a, sy + uy * a), (sx + ux * (a + b), sy + uy * (a + b)),
                (sx + ux * (a + b + c) + vx * d, sy + uy * (a + b + c) + vy * d))
        out = ((cx + r * math.cos(end), cy + r * math.sin(end)), (ex - vx * (a + b), ey - vy * (a + b)),
               (ex - vx * a, ey - vy * a), (ex, ey))
        yield into, (cx, cy, r, start, end), out
