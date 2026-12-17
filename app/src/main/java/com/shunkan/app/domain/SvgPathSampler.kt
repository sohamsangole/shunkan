package com.shunkan.app.domain

import kotlin.math.hypot

data class StrokePoint(val x: Float, val y: Float)

/**
 * Pure-Kotlin SVG path (`d` attribute) parser and polyline sampler in KanjiVG's 109x109 space.
 * Supports M/m, L/l, H/h, V/v, C/c, S/s, Q/q, T/t, Z/z commands so geometry and grading
 * run deterministically on both Android and JVM unit tests.
 */
object SvgPathSampler {

    fun sample(pathData: String, pointsPerSegment: Int = 10): List<StrokePoint> {
        val tokens = tokenize(pathData)
        if (tokens.isEmpty()) return emptyList()

        val result = ArrayList<StrokePoint>(32)
        var i = 0
        var cmd = ' '
        var curX = 0f
        var curY = 0f
        var startX = 0f
        var startY = 0f
        var lastCtrlX = 0f
        var lastCtrlY = 0f
        var lastCmd = ' '

        fun hasNumber(): Boolean = i < tokens.size && !isCommand(tokens[i])
        fun nextFloat(): Float = tokens[i++].toFloat()

        while (i < tokens.size) {
            if (isCommand(tokens[i])) {
                cmd = tokens[i++][0]
                if (cmd == 'Z' || cmd == 'z') {
                    if (curX != startX || curY != startY) {
                        appendLine(result, curX, curY, startX, startY, pointsPerSegment)
                    }
                    curX = startX
                    curY = startY
                    lastCmd = cmd
                    continue
                }
            }

            when (cmd) {
                'M', 'm' -> {
                    val x = nextFloat() + if (cmd == 'm') curX else 0f
                    val y = nextFloat() + if (cmd == 'm') curY else 0f
                    curX = x
                    curY = y
                    startX = x
                    startY = y
                    result.add(StrokePoint(curX, curY))
                    lastCmd = cmd
                    // Subsequent coordinate pairs after M/m are implicit L/l.
                    cmd = if (cmd == 'm') 'l' else 'L'
                }

                'L', 'l' -> {
                    if (!hasNumber()) break
                    val nx = nextFloat() + if (cmd == 'l') curX else 0f
                    val ny = nextFloat() + if (cmd == 'l') curY else 0f
                    appendLine(result, curX, curY, nx, ny, pointsPerSegment)
                    curX = nx
                    curY = ny
                    lastCmd = cmd
                }

                'H', 'h' -> {
                    if (!hasNumber()) break
                    val nx = nextFloat() + if (cmd == 'h') curX else 0f
                    appendLine(result, curX, curY, nx, curY, pointsPerSegment)
                    curX = nx
                    lastCmd = cmd
                }

                'V', 'v' -> {
                    if (!hasNumber()) break
                    val ny = nextFloat() + if (cmd == 'v') curY else 0f
                    appendLine(result, curX, curY, curX, ny, pointsPerSegment)
                    curY = ny
                    lastCmd = cmd
                }

                'C', 'c' -> {
                    if (!hasNumber()) break
                    val rel = cmd == 'c'
                    val x1 = nextFloat() + if (rel) curX else 0f
                    val y1 = nextFloat() + if (rel) curY else 0f
                    val x2 = nextFloat() + if (rel) curX else 0f
                    val y2 = nextFloat() + if (rel) curY else 0f
                    val nx = nextFloat() + if (rel) curX else 0f
                    val ny = nextFloat() + if (rel) curY else 0f
                    appendCubic(result, curX, curY, x1, y1, x2, y2, nx, ny, pointsPerSegment)
                    lastCtrlX = x2
                    lastCtrlY = y2
                    curX = nx
                    curY = ny
                    lastCmd = cmd
                }

                'S', 's' -> {
                    if (!hasNumber()) break
                    val rel = cmd == 's'
                    val x1 = if (lastCmd in listOf('C', 'c', 'S', 's')) 2f * curX - lastCtrlX else curX
                    val y1 = if (lastCmd in listOf('C', 'c', 'S', 's')) 2f * curY - lastCtrlY else curY
                    val x2 = nextFloat() + if (rel) curX else 0f
                    val y2 = nextFloat() + if (rel) curY else 0f
                    val nx = nextFloat() + if (rel) curX else 0f
                    val ny = nextFloat() + if (rel) curY else 0f
                    appendCubic(result, curX, curY, x1, y1, x2, y2, nx, ny, pointsPerSegment)
                    lastCtrlX = x2
                    lastCtrlY = y2
                    curX = nx
                    curY = ny
                    lastCmd = cmd
                }

                'Q', 'q' -> {
                    if (!hasNumber()) break
                    val rel = cmd == 'q'
                    val x1 = nextFloat() + if (rel) curX else 0f
                    val y1 = nextFloat() + if (rel) curY else 0f
                    val nx = nextFloat() + if (rel) curX else 0f
                    val ny = nextFloat() + if (rel) curY else 0f
                    appendQuadratic(result, curX, curY, x1, y1, nx, ny, pointsPerSegment)
                    lastCtrlX = x1
                    lastCtrlY = y1
                    curX = nx
                    curY = ny
                    lastCmd = cmd
                }

                'T', 't' -> {
                    if (!hasNumber()) break
                    val rel = cmd == 't'
                    val x1 = if (lastCmd in listOf('Q', 'q', 'T', 't')) 2f * curX - lastCtrlX else curX
                    val y1 = if (lastCmd in listOf('Q', 'q', 'T', 't')) 2f * curY - lastCtrlY else curY
                    val nx = nextFloat() + if (rel) curX else 0f
                    val ny = nextFloat() + if (rel) curY else 0f
                    appendQuadratic(result, curX, curY, x1, y1, nx, ny, pointsPerSegment)
                    lastCtrlX = x1
                    lastCtrlY = y1
                    curX = nx
                    curY = ny
                    lastCmd = cmd
                }

                else -> {
                    // Unsupported command token: advance safely.
                    i++
                }
            }
        }

        return result
    }

    fun resample(points: List<StrokePoint>, targetCount: Int = 24): List<StrokePoint> {
        if (points.isEmpty()) return emptyList()
        if (points.size == 1 || targetCount <= 1) return List(targetCount) { points.first() }

        val lengths = FloatArray(points.size)
        var total = 0f
        for (idx in 1 until points.size) {
            total += hypot(points[idx].x - points[idx - 1].x, points[idx].y - points[idx - 1].y)
            lengths[idx] = total
        }
        if (total <= 1e-4f) return List(targetCount) { points.first() }

        val out = ArrayList<StrokePoint>(targetCount)
        var segIdx = 1
        for (step in 0 until targetCount) {
            val targetLen = total * step.toFloat() / (targetCount - 1).toFloat()
            while (segIdx < points.size - 1 && lengths[segIdx] < targetLen) {
                segIdx++
            }
            val prevLen = lengths[segIdx - 1]
            val segLen = (lengths[segIdx] - prevLen).coerceAtLeast(1e-5f)
            val t = ((targetLen - prevLen) / segLen).coerceIn(0f, 1f)
            val p0 = points[segIdx - 1]
            val p1 = points[segIdx]
            out.add(
                StrokePoint(
                    x = p0.x + (p1.x - p0.x) * t,
                    y = p0.y + (p1.y - p0.y) * t
                )
            )
        }
        return out
    }

    fun pathLength(points: List<StrokePoint>): Float {
        var total = 0f
        for (idx in 1 until points.size) {
            total += hypot(points[idx].x - points[idx - 1].x, points[idx].y - points[idx - 1].y)
        }
        return total
    }

    private fun appendLine(
        out: MutableList<StrokePoint>,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        steps: Int
    ) {
        for (s in 1..steps) {
            val t = s.toFloat() / steps.toFloat()
            out.add(StrokePoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t))
        }
    }

    private fun appendCubic(
        out: MutableList<StrokePoint>,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        x3: Float,
        y3: Float,
        steps: Int
    ) {
        for (s in 1..steps) {
            val t = s.toFloat() / steps.toFloat()
            val u = 1f - t
            val tt = t * t
            val uu = u * u
            val uuu = uu * u
            val ttt = tt * t
            val x = uuu * x0 + 3f * uu * t * x1 + 3f * u * tt * x2 + ttt * x3
            val y = uuu * y0 + 3f * uu * t * y1 + 3f * u * tt * y2 + ttt * y3
            out.add(StrokePoint(x, y))
        }
    }

    private fun appendQuadratic(
        out: MutableList<StrokePoint>,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        steps: Int
    ) {
        for (s in 1..steps) {
            val t = s.toFloat() / steps.toFloat()
            val u = 1f - t
            val x = u * u * x0 + 2f * u * t * x1 + t * t * x2
            val y = u * u * y0 + 2f * u * t * y1 + t * t * y2
            out.add(StrokePoint(x, y))
        }
    }

    private fun isCommand(token: String): Boolean =
        token.length == 1 && token[0] in "MmLlHhVvCcSsQqTtZz"

    private fun tokenize(d: String): List<String> {
        val tokens = ArrayList<String>()
        var i = 0
        val n = d.length
        while (i < n) {
            val ch = d[i]
            when {
                ch == ',' || ch.isWhitespace() -> i++
                ch in "MmLlHhVvCcSsQqTtZz" -> {
                    tokens.add(ch.toString())
                    i++
                }
                else -> {
                    val start = i
                    if (ch == '-' || ch == '+') i++
                    var seenDot = false
                    var seenExp = false
                    while (i < n) {
                        val c = d[i]
                        if (c.isDigit()) {
                            i++
                        } else if (c == '.' && !seenDot && !seenExp) {
                            seenDot = true
                            i++
                        } else if ((c == 'e' || c == 'E') && !seenExp) {
                            seenExp = true
                            i++
                            if (i < n && (d[i] == '+' || d[i] == '-')) i++
                        } else {
                            break
                        }
                    }
                    if (i > start) {
                        tokens.add(d.substring(start, i))
                    } else {
                        i++
                    }
                }
            }
        }
        return tokens
    }
}
