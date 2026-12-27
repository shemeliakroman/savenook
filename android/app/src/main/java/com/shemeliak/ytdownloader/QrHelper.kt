package com.shemeliak.ytdownloader

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Compact pure-Kotlin ISO/IEC 18004 QR code generator (Byte mode, ECC-L, versions 1-10).
 * Zero external Gradle dependencies.
 */
object QrHelper {
    private data class VerInfo(
        val eccPerBlock: Int,
        val g1Blocks: Int,
        val g1Data: Int,
        val g2Blocks: Int,
        val g2Data: Int,
        val align: IntArray,
    )

    private val VER_INFO = mapOf(
        1 to VerInfo(7, 1, 19, 0, 0, intArrayOf()),
        2 to VerInfo(10, 1, 34, 0, 0, intArrayOf(6, 18)),
        3 to VerInfo(15, 1, 55, 0, 0, intArrayOf(6, 22)),
        4 to VerInfo(20, 1, 80, 0, 0, intArrayOf(6, 26)),
        5 to VerInfo(26, 1, 108, 0, 0, intArrayOf(6, 30)),
        6 to VerInfo(18, 2, 68, 0, 0, intArrayOf(6, 34)),
        7 to VerInfo(20, 2, 78, 0, 0, intArrayOf(6, 22, 38)),
        8 to VerInfo(24, 2, 97, 0, 0, intArrayOf(6, 24, 42)),
        9 to VerInfo(30, 2, 116, 0, 0, intArrayOf(6, 26, 46)),
        10 to VerInfo(18, 2, 68, 2, 69, intArrayOf(6, 28, 50)),
    )

    private val VER_BITS = mapOf(
        7 to 0x07C94,
        8 to 0x085BC,
        9 to 0x09A99,
        10 to 0x0A4D3,
    )

    private val EXP = IntArray(512)
    private val LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            EXP[i] = x
            LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) EXP[i] = EXP[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else EXP[LOG[a] + LOG[b]]

    private fun rsRemainder(data: IntArray, eccLen: Int): IntArray {
        var gen = intArrayOf(1)
        for (i in 0 until eccLen) {
            val nxt = IntArray(gen.size + 1)
            val root = EXP[i]
            for (j in gen.indices) {
                nxt[j] = nxt[j] xor gen[j]
                nxt[j + 1] = nxt[j + 1] xor gfMul(gen[j], root)
            }
            gen = nxt
        }
        val buf = IntArray(data.size + eccLen)
        data.copyInto(buf)
        for (i in data.indices) {
            val factor = buf[i]
            if (factor != 0) {
                for (j in 1 until gen.size) {
                    buf[i + j] = buf[i + j] xor gfMul(gen[j], factor)
                }
            }
        }
        return buf.copyOfRange(data.size, buf.size)
    }

    private fun chooseVersion(byteLen: Int): Int {
        for (v in 1..10) {
            val vi = VER_INFO.getValue(v)
            val capBits = (vi.g1Blocks * vi.g1Data + vi.g2Blocks * vi.g2Data) * 8
            val countBits = if (v < 10) 8 else 16
            if (4 + countBits + byteLen * 8 <= capBits) return v
        }
        return 10
    }

    private fun encodeData(raw: ByteArray, ver: Int): IntArray {
        val vi = VER_INFO.getValue(ver)
        val totalData = vi.g1Blocks * vi.g1Data + vi.g2Blocks * vi.g2Data
        val bits = ArrayList<Int>(totalData * 8)

        fun push(v: Int, n: Int) {
            for (i in n - 1 downTo 0) bits.add((v shr i) and 1)
        }

        push(0b0100, 4)
        push(raw.size, if (ver < 10) 8 else 16)
        for (b in raw) push(b.toInt() and 0xFF, 8)
        val rem = totalData * 8 - bits.size
        push(0, minOf(4, rem))
        while (bits.size % 8 != 0) bits.add(0)

        val data = ArrayList<Int>(totalData)
        var i = 0
        while (i < bits.size) {
            var v = 0
            for (j in 0 until 8) v = (v shl 1) or bits[i + j]
            data.add(v)
            i += 8
        }
        val pad = intArrayOf(0xEC, 0x11)
        var pi = 0
        while (data.size < totalData) {
            data.add(pad[pi and 1])
            pi++
        }
        val dataArr = data.toIntArray()
        val blocksData = ArrayList<IntArray>()
        val blocksEcc = ArrayList<IntArray>()
        var pos = 0
        repeat(vi.g1Blocks) {
            val blk = dataArr.copyOfRange(pos, pos + vi.g1Data)
            pos += vi.g1Data
            blocksData.add(blk)
            blocksEcc.add(rsRemainder(blk, vi.eccPerBlock))
        }
        repeat(vi.g2Blocks) {
            val blk = dataArr.copyOfRange(pos, pos + vi.g2Data)
            pos += vi.g2Data
            blocksData.add(blk)
            blocksEcc.add(rsRemainder(blk, vi.eccPerBlock))
        }
        val out = ArrayList<Int>(totalData + blocksEcc.size * vi.eccPerBlock)
        val maxD = blocksData.maxOf { it.size }
        for (k in 0 until maxD) for (b in blocksData) if (k < b.size) out.add(b[k])
        for (k in 0 until vi.eccPerBlock) for (e in blocksEcc) out.add(e[k])
        return out.toIntArray()
    }

    private fun formatBits(maskId: Int): Int {
        val data = (0b01 shl 3) or maskId
        var d = data shl 10
        val gen = 0x537
        for (i in 14 downTo 10) {
            if (((d shr i) and 1) != 0) d = d xor (gen shl (i - 10))
        }
        return ((data shl 10) or d) xor 0x5412
    }

    private fun maskCond(maskId: Int, r: Int, c: Int): Boolean = when (maskId) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> ((r / 2) + (c / 3)) % 2 == 0
        5 -> ((r * c) % 2 + (r * c) % 3) == 0
        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        else -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
    }

    private fun penalty(mat: Array<IntArray>, size: Int): Int {
        var score = 0
        for (r in 0 until size) {
            var run = 1
            var prev = mat[r][0]
            for (c in 1 until size) {
                if (mat[r][c] == prev) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score++
                } else {
                    prev = mat[r][c]; run = 1
                }
            }
        }
        for (c in 0 until size) {
            var run = 1
            var prev = mat[0][c]
            for (r in 1 until size) {
                if (mat[r][c] == prev) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score++
                } else {
                    prev = mat[r][c]; run = 1
                }
            }
        }
        for (r in 0 until size - 1) {
            for (c in 0 until size - 1) {
                val v = mat[r][c]
                if (v == mat[r][c + 1] && v == mat[r + 1][c] && v == mat[r + 1][c + 1]) score += 3
            }
        }
        var dark = 0
        for (r in 0 until size) for (c in 0 until size) dark += mat[r][c]
        val pct = (dark * 100) / (size * size)
        score += (kotlin.math.abs(pct - 50) / 5) * 10
        return score
    }

    fun makeBitmap(text: String, boxSize: Int = 8, border: Int = 3): Bitmap {
        val raw = text.encodeToByteArray()
        val ver = chooseVersion(raw.size)
        val size = ver * 4 + 17
        val mat = Array(size) { IntArray(size) }
        val func = Array(size) { BooleanArray(size) }

        fun setF(r: Int, c: Int, v: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                mat[r][c] = if (v) 1 else 0
                func[r][c] = true
            }
        }

        fun finder(top: Int, left: Int) {
            for (dr in -1..7) for (dc in -1..7) {
                val r = top + dr
                val c = left + dc
                if (r !in 0 until size || c !in 0 until size) continue
                val dark = dr in 0..6 && dc in 0..6 && (dr == 0 || dr == 6 || dc == 0 || dc == 6 || (dr in 2..4 && dc in 2..4))
                setF(r, c, dark)
            }
        }

        finder(0, 0); finder(0, size - 7); finder(size - 7, 0)
        val centers = VER_INFO.getValue(ver).align
        for (cy in centers) for (cx in centers) {
            if (func[cy][cx]) continue
            for (dr in -2..2) for (dc in -2..2) {
                setF(cy + dr, cx + dc, maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc)) != 1)
            }
        }
        for (i in 8 until size - 8) {
            if (!func[6][i]) setF(6, i, i % 2 == 0)
            if (!func[i][6]) setF(i, 6, i % 2 == 0)
        }
        for (i in 0..8) {
            if (!func[8][i]) setF(8, i, false)
            if (!func[i][8]) setF(i, 8, false)
        }
        for (i in size - 8 until size) setF(8, i, false)
        for (i in size - 7 until size) setF(i, 8, false)
        setF(size - 8, 8, true)
        VER_BITS[ver]?.let { vb ->
            for (i in 0 until 18) {
                val bit = ((vb shr i) and 1) != 0
                val r = i / 3
                val c = size - 11 + (i % 3)
                setF(r, c, bit); setF(c, r, bit)
            }
        }

        val cw = encodeData(raw, ver)
        val bits = IntArray(cw.size * 8)
        for (idx in cw.indices) for (b in 0 until 8) bits[idx * 8 + b] = (cw[idx] shr (7 - b)) and 1
        var bi = 0
        var up = true
        var col = size - 1
        while (col > 0) {
            if (col == 6) col--
            val rows = if (up) (size - 1 downTo 0) else (0 until size)
            for (r in rows) {
                for (c in intArrayOf(col, col - 1)) {
                    if (!func[r][c]) {
                        mat[r][c] = if (bi < bits.size) bits[bi++] else 0
                    }
                }
            }
            up = !up
            col -= 2
        }

        var best = mat
        var bestScore = Int.MAX_VALUE
        for (maskId in 0..7) {
            val cand = Array(size) { r -> mat[r].copyOf() }
            for (r in 0 until size) for (c in 0 until size) {
                if (!func[r][c] && maskCond(maskId, r, c)) cand[r][c] = cand[r][c] xor 1
            }
            val fb = formatBits(maskId)
            for (i in 0..5) cand[8][i] = (fb shr (14 - i)) and 1
            cand[8][7] = (fb shr 8) and 1
            cand[8][8] = (fb shr 7) and 1
            cand[7][8] = (fb shr 6) and 1
            for (i in 0..5) cand[5 - i][8] = (fb shr (5 - i)) and 1
            for (i in 0..6) cand[size - 1 - i][8] = (fb shr (14 - i)) and 1
            for (i in 0..7) cand[8][size - 8 + i] = (fb shr (7 - i)) and 1
            val sc = penalty(cand, size)
            if (sc < bestScore) {
                bestScore = sc
                best = cand
            }
        }

        val dim = (size + border * 2) * boxSize
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val fg = Color.rgb(18, 18, 24)
        for (r in 0 until size) {
            val y0 = (r + border) * boxSize
            for (c in 0 until size) {
                if (best[r][c] == 1) {
                    val x0 = (c + border) * boxSize
                    for (dy in 0 until boxSize) for (dx in 0 until boxSize) {
                        bmp.setPixel(x0 + dx, y0 + dy, fg)
                    }
                }
            }
        }
        return bmp
    }
}
