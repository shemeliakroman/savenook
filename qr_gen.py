"""Compact pure-Python ISO/IEC 18004 QR code generator (Byte mode, ECC-L, versions 1-10)."""
from PIL import Image

# Total codewords, ECC codewords per block, blocks in group 1, data per block g1, g2 blocks, data g2
_VERSION_INFO = {
    1:  (26,  7,  1, 19, 0, 0, []),
    2:  (44,  10, 1, 34, 0, 0, [6, 18]),
    3:  (70,  15, 1, 55, 0, 0, [6, 22]),
    4:  (100, 20, 1, 80, 0, 0, [6, 26]),
    5:  (134, 26, 1, 108, 0, 0, [6, 30]),
    6:  (172, 18, 2, 68, 0, 0, [6, 34]),
    7:  (196, 20, 2, 78, 0, 0, [6, 22, 38]),
    8:  (242, 24, 2, 97, 0, 0, [6, 24, 42]),
    9:  (292, 30, 2, 116, 0, 0, [6, 26, 46]),
    10: (346, 18, 2, 68, 2, 69, [6, 28, 50]),
}

_VERSION_BITS = {
    7: 0x07C94,
    8: 0x085BC,
    9: 0x09A99,
    10: 0x0A4D3,
}

# Precomputed GF(256) exp & log tables (primitive poly 0x11d)
_EXP = [0] * 512
_LOG = [0] * 256
_x = 1
for _i in range(255):
    _EXP[_i] = _x
    _LOG[_x] = _i
    _x <<= 1
    if _x & 0x100:
        _x ^= 0x11D
for _i in range(255, 512):
    _EXP[_i] = _EXP[_i - 255]


def _gf_mul(a, b):
    if a == 0 or b == 0:
        return 0
    return _EXP[_LOG[a] + _LOG[b]]


def _rs_generator(deg):
    poly = [1]
    for i in range(deg):
        nxt = [0] * (len(poly) + 1)
        root = _EXP[i]
        for j, coef in enumerate(poly):
            nxt[j] ^= coef
            nxt[j + 1] ^= _gf_mul(coef, root)
        poly = nxt
    return poly


def _rs_remainder(data, ecc_len):
    gen = _rs_generator(ecc_len)
    buf = list(data) + [0] * ecc_len
    for i in range(len(data)):
        factor = buf[i]
        if factor != 0:
            for j in range(1, len(gen)):
                buf[i + j] ^= _gf_mul(gen[j], factor)
    return buf[len(data):]


def _choose_version(byte_len):
    for ver in range(1, 11):
        _, _, g1_b, g1_d, g2_b, g2_d, _ = _VERSION_INFO[ver]
        cap_bits = (g1_b * g1_d + g2_b * g2_d) * 8
        count_bits = 8 if ver < 10 else 16
        if 4 + count_bits + byte_len * 8 <= cap_bits:
            return ver
    raise ValueError(f"Data too long for QR v1-10 ({byte_len} bytes)")


def _encode_data(raw_bytes, ver):
    _, ecc_len, g1_b, g1_d, g2_b, g2_d, _ = _VERSION_INFO[ver]
    total_data = g1_b * g1_d + g2_b * g2_d
    bits = []

    def push(val, n):
        for i in range(n - 1, -1, -1):
            bits.append((val >> i) & 1)

    push(0b0100, 4)  # Byte mode
    push(len(raw_bytes), 8 if ver < 10 else 16)
    for b in raw_bytes:
        push(b, 8)
    rem = total_data * 8 - len(bits)
    push(0, min(4, rem))
    while len(bits) % 8 != 0:
        bits.append(0)
    data = []
    for i in range(0, len(bits), 8):
        v = 0
        for j in range(8):
            v = (v << 1) | bits[i + j]
        data.append(v)
    pad = (0xEC, 0x11)
    idx = 0
    while len(data) < total_data:
        data.append(pad[idx & 1])
        idx += 1

    blocks_data = []
    blocks_ecc = []
    pos = 0
    for _ in range(g1_b):
        blk = data[pos:pos + g1_d]
        pos += g1_d
        blocks_data.append(blk)
        blocks_ecc.append(_rs_remainder(blk, ecc_len))
    for _ in range(g2_b):
        blk = data[pos:pos + g2_d]
        pos += g2_d
        blocks_data.append(blk)
        blocks_ecc.append(_rs_remainder(blk, ecc_len))

    inter = []
    max_d = max(len(b) for b in blocks_data)
    for i in range(max_d):
        for blk in blocks_data:
            if i < len(blk):
                inter.append(blk[i])
    for i in range(ecc_len):
        for ecc in blocks_ecc:
            inter.append(ecc[i])
    return inter


def _format_bits(mask_id):
    # ECC-L = 01 (bits 14..13)
    data = (0b01 << 3) | mask_id
    d = data << 10
    gen = 0x537
    for i in range(14, 9, -1):
        if (d >> i) & 1:
            d ^= gen << (i - 10)
    return ((data << 10) | d) ^ 0x5412


def _make_base_matrix(ver):
    size = ver * 4 + 17
    mat = [[0] * size for _ in range(size)]
    func = [[False] * size for _ in range(size)]

    def set_f(r, c, v):
        if 0 <= r < size and 0 <= c < size:
            mat[r][c] = 1 if v else 0
            func[r][c] = True

    def place_finder(top, left):
        for dr in range(-1, 8):
            for dc in range(-1, 8):
                r, c = top + dr, left + dc
                if not (0 <= r < size and 0 <= c < size):
                    continue
                if 0 <= dr <= 6 and 0 <= dc <= 6:
                    dark = (
                        dr in (0, 6) or dc in (0, 6)
                        or (2 <= dr <= 4 and 2 <= dc <= 4)
                    )
                else:
                    dark = False
                set_f(r, c, dark)

    place_finder(0, 0)
    place_finder(0, size - 7)
    place_finder(size - 7, 0)

    # Alignment patterns
    centers = _VERSION_INFO[ver][6]
    for cy in centers:
        for cx in centers:
            if func[cy][cx]:
                continue
            for dr in range(-2, 3):
                for dc in range(-2, 3):
                    dark = max(abs(dr), abs(dc)) != 1
                    set_f(cy + dr, cx + dc, dark)

    # Timing patterns
    for i in range(8, size - 8):
        val = (i % 2 == 0)
        if not func[6][i]:
            set_f(6, i, val)
        if not func[i][6]:
            set_f(i, 6, val)

    # Reserve format info & dark module
    for i in range(9):
        if not func[8][i]:
            set_f(8, i, False)
        if not func[i][8]:
            set_f(i, 8, False)
    for i in range(size - 8, size):
        set_f(8, i, False)
    for i in range(size - 7, size):
        set_f(i, 8, False)
    set_f(size - 8, 8, True)

    # Version info (v >= 7)
    if ver >= 7:
        vbits = _VERSION_BITS[ver]
        for i in range(18):
            bit = bool((vbits >> i) & 1)
            r = i // 3
            c = size - 11 + (i % 3)
            set_f(r, c, bit)
            set_f(c, r, bit)

    return mat, func, size


def _place_codewords(mat, func, size, codewords):
    bits = []
    for cw in codewords:
        for i in range(7, -1, -1):
            bits.append((cw >> i) & 1)
    idx = 0
    up = True
    col = size - 1
    while col > 0:
        if col == 6:
            col -= 1
        rows = range(size - 1, -1, -1) if up else range(size)
        for r in rows:
            for c in (col, col - 1):
                if not func[r][c]:
                    mat[r][c] = bits[idx] if idx < len(bits) else 0
                    idx += 1
        up = not up
        col -= 2


def _mask_cond(mask_id, r, c):
    if mask_id == 0:
        return (r + c) % 2 == 0
    if mask_id == 1:
        return r % 2 == 0
    if mask_id == 2:
        return c % 3 == 0
    if mask_id == 3:
        return (r + c) % 3 == 0
    if mask_id == 4:
        return ((r // 2) + (c // 3)) % 2 == 0
    if mask_id == 5:
        return ((r * c) % 2 + (r * c) % 3) == 0
    if mask_id == 6:
        return (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
    return (((r + c) % 2) + ((r * c) % 3)) % 2 == 0


def _apply_format(mat, size, mask_id):
    fb = _format_bits(mask_id)
    for i in range(6):
        mat[8][i] = (fb >> (14 - i)) & 1
    mat[8][7] = (fb >> 8) & 1
    mat[8][8] = (fb >> 7) & 1
    mat[7][8] = (fb >> 6) & 1
    for i in range(6):
        mat[5 - i][8] = (fb >> (5 - i)) & 1

    for i in range(7):
        mat[size - 1 - i][8] = (fb >> (14 - i)) & 1
    for i in range(8):
        mat[8][size - 8 + i] = (fb >> (7 - i)) & 1


def _penalty(mat, size):
    score = 0
    # Rule 1: runs of >= 5
    for r in range(size):
        run = 1
        prev = mat[r][0]
        for c in range(1, size):
            if mat[r][c] == prev:
                run += 1
                if run == 5:
                    score += 3
                elif run > 5:
                    score += 1
            else:
                prev = mat[r][c]
                run = 1
    for c in range(size):
        run = 1
        prev = mat[0][c]
        for r in range(1, size):
            if mat[r][c] == prev:
                run += 1
                if run == 5:
                    score += 3
                elif run > 5:
                    score += 1
            else:
                prev = mat[r][c]
                run = 1
    # Rule 2: 2x2 blocks
    for r in range(size - 1):
        for c in range(size - 1):
            v = mat[r][c]
            if v == mat[r][c + 1] == mat[r + 1][c] == mat[r + 1][c + 1]:
                score += 3
    # Rule 3: finder-like pattern
    p1 = (1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0)
    p2 = (0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1)
    for r in range(size):
        row = mat[r]
        for c in range(size - 10):
            seg = tuple(row[c:c + 11])
            if seg == p1 or seg == p2:
                score += 40
    for c in range(size):
        for r in range(size - 10):
            seg = tuple(mat[r + k][c] for k in range(11))
            if seg == p1 or seg == p2:
                score += 40
    # Rule 4: dark ratio
    dark = sum(sum(row) for row in mat)
    total = size * size
    pct = (dark * 100) // total
    score += (abs(pct - 50) // 5) * 10
    return score


def encode_qr_matrix(text):
    raw = str(text).encode("utf-8")
    ver = _choose_version(len(raw))
    codewords = _encode_data(raw, ver)
    base, func, size = _make_base_matrix(ver)
    _place_codewords(base, func, size, codewords)

    best_mat = None
    best_score = None
    for mask_id in range(8):
        cand = [row[:] for row in base]
        for r in range(size):
            for c in range(size):
                if not func[r][c] and _mask_cond(mask_id, r, c):
                    cand[r][c] ^= 1
        _apply_format(cand, size, mask_id)
        sc = _penalty(cand, size)
        if best_score is None or sc < best_score:
            best_score = sc
            best_mat = cand
    return best_mat


def make_qr_image(text, box_size=6, border=3, fg=(18, 18, 24), bg=(255, 255, 255)):
    """Return a PIL RGB Image containing the QR code for `text`."""
    mat = encode_qr_matrix(text)
    n = len(mat)
    dim = (n + border * 2) * box_size
    img = Image.new("RGB", (dim, dim), bg)
    px = img.load()
    for r, row in enumerate(mat):
        y0 = (r + border) * box_size
        for c, val in enumerate(row):
            if val:
                x0 = (c + border) * box_size
                for dy in range(box_size):
                    for dx in range(box_size):
                        px[x0 + dx, y0 + dy] = fg
    return img


def make_qr_svg(text, border=3, fg="#121218", bg="#ffffff"):
    """Return a standalone SVG string for `text`."""
    mat = encode_qr_matrix(text)
    n = len(mat)
    vb = n + border * 2
    rects = []
    for r, row in enumerate(mat):
        for c, val in enumerate(row):
            if val:
                rects.append(f'<rect x="{c + border}" y="{r + border}" width="1" height="1"/>')
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vb} {vb}" shape-rendering="crispEdges">'
        f'<rect width="{vb}" height="{vb}" fill="{bg}"/>'
        f'<g fill="{fg}">{"".join(rects)}</g></svg>'
    )
