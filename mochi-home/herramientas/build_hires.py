import sys, json
import numpy as np
from PIL import Image

SRC = sys.argv[1]          # airi_v3 folder
OUT = sys.argv[2]          # output png
K = float(sys.argv[3])     # scale vs 192x208 cells
CW, CH, COLS, ROWS = 192, 208, 8, 11
ROWDEF = [('idle',6),('running-right',8),('running-left',8),('waving',4),('jumping',5),('failed',8),
          ('waiting',6),('running',6),('review',6),('look-row-9',8),('look-row-10',8)]

final = np.array(Image.open(SRC + '/final/spritesheet-extended-v2.png').convert('RGBA')).astype(np.float32)

def bbox(a, t=16):
    ys, xs = np.where(a[..., 3] > t)
    if len(xs) == 0: return None
    return xs.min(), ys.min(), xs.max() + 1, ys.max() + 1

def figures(path):
    a = np.array(Image.open(path).convert('RGBA'))
    col = (a[..., 3] > 32).sum(0) > 0
    segs, start, gap = [], None, 0
    for x, v in enumerate(col):
        if v:
            if start is None: start = x
            gap = 0
            end = x + 1
        elif start is not None:
            gap += 1
            if gap >= 6:
                segs.append((start, end)); start = None
    if start is not None: segs.append((start, end))
    segs = [s for s in segs if s[1] - s[0] > 40]
    out = []
    for x0, x1 in segs:
        sub = a[:, x0:x1]
        b = bbox(sub)
        out.append(sub[b[1]:b[3], b[0]:b[2]])
    return out

def despill(a):
    # only true chroma spill: semi-transparent edge pixels that are pink-magenta (r close to b, both far above g).
    # The lilac jacket (b clearly above r) must not be touched.
    a = a.astype(np.float32)
    r, g, b, al = a[..., 0], a[..., 1], a[..., 2], a[..., 3]
    m = np.minimum(r, b) - g
    sel = (al > 0) & (al < 250) & (m > 50) & (r > 0.8 * b)
    k = np.where(sel, m - 50, 0)
    a[..., 0] = r - k
    a[..., 2] = b - k
    return np.clip(a, 0, 255).astype(np.uint8)

def score(cand_small, ref):
    ma, mb = cand_small[..., 3] > 64, ref[..., 3] > 64
    iou = (ma & mb).sum() / max(1, (ma | mb).sum())
    both = ma & mb
    err = np.abs(cand_small[..., :3] - ref[..., :3])[both].mean() if both.any() else 999
    return iou, err

cards = figures(SRC + '/decoded/look-cardinals-padded.png')
out = np.zeros((int(round(CH * K)) * ROWS, int(round(CW * K)) * COLS, 4), np.uint8)
cw2, ch2 = int(round(CW * K)), int(round(CH * K))
report = []
for r, (name, n) in enumerate(ROWDEF):
    cands = figures(SRC + '/decoded/' + name + '.png')
    if len(cands) < n:   # touching figures: also try equal slices of the strip
        a = np.array(Image.open(SRC + '/decoded/' + name + '.png').convert('RGBA'))
        w = a.shape[1] / n
        for k in range(n):
            sub = a[:, int(k * w):int((k + 1) * w)]
            bb = bbox(sub)
            if bb: cands.append(sub[bb[1]:bb[3], bb[0]:bb[2]])
    if name == 'running-left':
        cands = cands + [np.ascontiguousarray(g[:, ::-1]) for g in figures(SRC + '/decoded/running-right.png')]
    if name.startswith('look'): cands = cands + cards
    for c in range(n):
        ref = final[r*CH:(r+1)*CH, c*CW:(c+1)*CW]
        b = bbox(ref)
        bw, bh = b[2] - b[0], b[3] - b[1]
        best = None
        for i, g in enumerate(cands):
            small = np.array(Image.fromarray(g).resize((bw, bh), Image.LANCZOS)).astype(np.float32)
            canvas = np.zeros_like(ref); canvas[b[1]:b[3], b[0]:b[2]] = small
            iou, err = score(canvas, ref)
            s = iou - err / 255.0
            if best is None or s > best[0]: best = (s, iou, err, i)
        s, iou, err, i = best
        cell = np.zeros((ch2, cw2, 4), np.uint8)
        ok = iou >= 0.90 and err <= 22 and name != 'running-left'   # that row was retouched: keep it uniform
        if ok:
            g = cands[i]
            W, H = max(1, int(round(bw * K))), max(1, int(round(bh * K)))
            big = np.array(Image.fromarray(g).resize((W, H), Image.LANCZOS))
            x0, y0 = int(round(b[0] * K)), int(round(b[1] * K))
            big = big[:ch2 - y0, :cw2 - x0]
            cell[y0:y0 + big.shape[0], x0:x0 + big.shape[1]] = big
            cell = despill(cell)
            # stencil: keep only what is visible in the approved sheet (removes semi-transparent leftovers)
            from PIL import ImageFilter
            st = Image.fromarray(ref[..., 3].astype(np.uint8)).resize((cw2, ch2), Image.LANCZOS).filter(ImageFilter.MaxFilter(3))
            st = np.array(st).astype(np.float32)
            st = np.clip((st - 8) * 1.6, 0, 255)
            cell[..., 3] = np.minimum(cell[..., 3].astype(np.float32), st).astype(np.uint8)
            # fill semi-transparent holes inside the body with the approved frame underneath
            under = Image.fromarray(ref.astype(np.uint8)).resize((cw2, ch2), Image.LANCZOS)
            under = Image.alpha_composite(under, Image.fromarray(cell))
            cell = np.array(under)
        else:   # keep the approved low-res frame, just scaled
            cell = np.array(Image.fromarray(ref.astype(np.uint8)).resize((cw2, ch2), Image.LANCZOS))
        out[r*ch2:(r+1)*ch2, c*cw2:(c+1)*cw2] = cell
        report.append((name, c, 'hires' if ok else 'fallback', round(float(iou), 3), round(float(err), 1), i))
Image.fromarray(out).save(OUT)
for x in report: print(*x)
print('hires', sum(1 for x in report if x[2] == 'hires'), 'of', len(report), 'size', out.shape[1], 'x', out.shape[0])
