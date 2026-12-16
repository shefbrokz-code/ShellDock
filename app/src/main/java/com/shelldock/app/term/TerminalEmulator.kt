package com.shelldock.app.term

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

object TermColors {
    val Bg = Color(0xFF07090D)
    val Fg = Color(0xFFC8D3F5)
    val Cursor = Color(0xFF3DDC97)

    private val base16 = longArrayOf(
        0xFF1B1E2B, 0xFFF7768E, 0xFF9ECE6A, 0xFFE0AF68,
        0xFF7AA2F7, 0xFFBB9AF7, 0xFF7DCFFF, 0xFFA9B1D6,
        0xFF545C7E, 0xFFFF899D, 0xFFB5E890, 0xFFFFC777,
        0xFF8DB0FF, 0xFFD0B0FF, 0xFFA4DAFF, 0xFFE6EBFF,
    )

    val palette: Array<Color> = Array(256) { i ->
        when {
            i < 16 -> Color(base16[i])
            i < 232 -> {
                val idx = i - 16
                fun lvl(v: Int) = if (v == 0) 0 else 55 + v * 40
                Color(lvl(idx / 36), lvl((idx / 6) % 6), lvl(idx % 6))
            }
            else -> {
                val g = 8 + (i - 232) * 10
                Color(g, g, g)
            }
        }
    }
}

class TerminalSnapshot(
    val lines: List<AnnotatedString>,
    /** Индекс строки с курсором в [lines], -1 если курсор скрыт. */
    val cursorLine: Int,
    val cursorCol: Int,
) {
    fun plainText(from: Int = 0): String =
        lines.drop(from).joinToString("\n") { it.text.trimEnd() }.trimEnd('\n', ' ')

    companion object {
        val EMPTY = TerminalSnapshot(emptyList(), -1, 0)
    }
}

/**
 * Компактный эмулятор VT100/xterm: курсор, прокрутка, области прокрутки,
 * альтернативный экран (vim, htop, nano, mc), 16/256/truecolor цвета, история прокрутки.
 * Все публичные методы потокобезопасны.
 */
class TerminalEmulator(initialCols: Int, initialRows: Int, private val maxScrollback: Int = 5000) {

    private class Line(cols: Int, attr: Int) {
        var chars = CharArray(cols) { ' ' }
        var attrs = IntArray(cols) { attr }
        var rendered: AnnotatedString? = null

        fun clear(from: Int, to: Int, attr: Int) {
            val end = minOf(to, chars.size)
            for (i in maxOf(0, from) until end) {
                chars[i] = ' '; attrs[i] = attr
            }
            rendered = null
        }

        fun resize(cols: Int) {
            if (cols == chars.size) return
            val nc = CharArray(cols) { ' ' }
            val na = IntArray(cols) { DEFAULT_ATTR }
            val n = minOf(cols, chars.size)
            System.arraycopy(chars, 0, nc, 0, n)
            System.arraycopy(attrs, 0, na, 0, n)
            chars = nc; attrs = na; rendered = null
        }

        fun isBlank() = chars.all { it == ' ' }
    }

    private val lock = Any()

    var cols = initialCols
        private set
    var rows = initialRows
        private set

    private val scrollback = ArrayDeque<Line>()
    private val mainScreen = ArrayList<Line>()
    private var altScreen: ArrayList<Line>? = null
    private val screen: ArrayList<Line> get() = altScreen ?: mainScreen

    private var cx = 0
    private var cy = 0
    private var attr = DEFAULT_ATTR
    private var wrapPending = false
    private var top = 0
    private var bottom = initialRows - 1
    private var savedX = 0
    private var savedY = 0
    private var savedAttr = DEFAULT_ATTR
    private var cursorVisible = true
    private var autoWrap = true

    @Volatile
    var applicationCursorKeys = false
        private set

    @Volatile
    var bracketedPaste = false
        private set

    /** Ответы терминала серверу (DSR, DA). */
    var onResponse: ((String) -> Unit)? = null

    // --- состояние парсера ---
    private var state = S_NORMAL
    private val params = IntArray(32)
    private var paramCount = 0
    private var curParam = -1
    private var privateMarker = NO_MARKER
    private var hasIntermediate = false

    init {
        repeat(rows) { mainScreen.add(Line(cols, DEFAULT_ATTR)) }
    }

    fun feed(buf: CharArray, off: Int, len: Int) = synchronized(lock) {
        for (i in off until off + len) process(buf[i])
    }

    fun feed(text: String) = feed(text.toCharArray(), 0, text.length)

    fun clearScrollback() = synchronized(lock) { scrollback.clear() }

    fun snapshot(): TerminalSnapshot = synchronized(lock) {
        val out = ArrayList<AnnotatedString>(scrollback.size + rows)
        if (altScreen == null) for (l in scrollback) out.add(render(l))
        val base = out.size
        for (l in screen) out.add(render(l))
        TerminalSnapshot(out, if (cursorVisible) base + cy else -1, cx)
    }

    fun resize(newCols: Int, newRows: Int) = synchronized(lock) {
        if (newCols < 2 || newRows < 2) return@synchronized
        if (newCols == cols && newRows == rows) return@synchronized
        for (l in mainScreen) l.resize(newCols)
        altScreen?.forEach { it.resize(newCols) }

        val alt = altScreen
        if (alt == null) {
            cy = fitRows(mainScreen, newRows, newCols, true, cy)
        } else {
            cy = fitRows(alt, newRows, newCols, false, cy)
            fitRows(mainScreen, newRows, newCols, true, savedY).also { savedY = it }
        }
        cols = newCols
        rows = newRows
        top = 0
        bottom = rows - 1
        cy = cy.coerceIn(0, rows - 1)
        cx = cx.coerceIn(0, cols - 1)
        savedY = savedY.coerceIn(0, rows - 1)
        savedX = savedX.coerceIn(0, cols - 1)
        wrapPending = false
    }

    private fun fitRows(list: ArrayList<Line>, newRows: Int, newCols: Int, isMain: Boolean, cursorY: Int): Int {
        var y = cursorY
        while (list.size > newRows) {
            if (list.lastIndex > y && list.last().isBlank()) {
                list.removeAt(list.lastIndex)
            } else {
                val l = list.removeAt(0)
                if (isMain) pushScrollback(l)
                y--
            }
        }
        while (list.size < newRows) {
            if (isMain && scrollback.isNotEmpty()) {
                list.add(0, scrollback.removeLast().also { it.resize(newCols) })
                y++
            } else {
                list.add(Line(newCols, DEFAULT_ATTR))
            }
        }
        return y
    }

    private fun pushScrollback(l: Line) {
        scrollback.addLast(l)
        while (scrollback.size > maxScrollback) scrollback.removeFirst()
    }

    // ================= парсер =================

    private fun process(c: Char) {
        when (state) {
            S_NORMAL -> normal(c)
            S_ESC -> escape(c)
            S_CSI -> csi(c)
            S_OSC -> when (c) {
                '\u0007' -> state = S_NORMAL
                '\u001b' -> state = S_OSC_ESC
            }
            S_OSC_ESC -> state = if (c == '\\') S_NORMAL else S_OSC
            S_CHARSET -> state = S_NORMAL
        }
    }

    private fun normal(c: Char) {
        when (c) {
            '\u001b' -> state = S_ESC
            '\r' -> { cx = 0; wrapPending = false }
            '\n', '\u000b', '\u000c' -> lineFeed()
            '\b' -> { if (cx > 0) cx--; wrapPending = false }
            '\t' -> { cx = minOf(cols - 1, (cx / 8 + 1) * 8); wrapPending = false }
            else -> if (c.code >= 0x20 && c.code != 0x7f && c.code !in 0x80..0x9f) putChar(c)
        }
    }

    private fun escape(c: Char) {
        state = S_NORMAL
        when (c) {
            '[' -> {
                state = S_CSI
                paramCount = 0
                curParam = -1
                privateMarker = NO_MARKER
                hasIntermediate = false
            }
            ']', 'P', 'X', '^', '_' -> state = S_OSC
            '(', ')', '*', '+' -> state = S_CHARSET
            '7' -> saveCursor()
            '8' -> restoreCursor()
            'D' -> lineFeed()
            'E' -> { cx = 0; lineFeed() }
            'M' -> reverseIndex()
            'c' -> reset()
        }
    }

    private fun csi(c: Char) {
        when {
            c.code < 0x20 -> normal(c)
            c in '0'..'9' -> curParam = minOf(99_999, (if (curParam < 0) 0 else curParam) * 10 + (c - '0'))
            c == ';' || c == ':' -> pushParam()
            c == '?' || c == '>' || c == '=' || c == '<' -> privateMarker = c
            c.code in 0x20..0x2f -> hasIntermediate = true
            c.code in 0x40..0x7e -> {
                if (curParam >= 0 || paramCount > 0) pushParam()
                state = S_NORMAL
                handleCsi(c)
            }
            else -> state = S_NORMAL
        }
    }

    private fun pushParam() {
        if (paramCount < params.size) params[paramCount++] = curParam
        curParam = -1
    }

    private fun p(i: Int, def: Int): Int {
        val v = if (i < paramCount) params[i] else -1
        return if (v < 0) def else v
    }

    private fun n1() = maxOf(1, p(0, 1))

    private fun handleCsi(c: Char) {
        if (hasIntermediate) return
        if (privateMarker == '?') {
            when (c) {
                'h' -> setPrivateModes(true)
                'l' -> setPrivateModes(false)
            }
            return
        }
        if (privateMarker != NO_MARKER) {
            if (c == 'c' && privateMarker == '>') respond("\u001b[>0;10;0c")
            return
        }
        when (c) {
            'A' -> setCursor(cx, cy - n1())
            'B', 'e' -> setCursor(cx, cy + n1())
            'C', 'a' -> setCursor(cx + n1(), cy)
            'D' -> setCursor(cx - n1(), cy)
            'E' -> setCursor(0, cy + n1())
            'F' -> setCursor(0, cy - n1())
            'G', '`' -> setCursor(p(0, 1) - 1, cy)
            'd' -> setCursor(cx, p(0, 1) - 1)
            'H', 'f' -> setCursor(p(1, 1) - 1, p(0, 1) - 1)
            'J' -> eraseDisplay(p(0, 0))
            'K' -> eraseLine(p(0, 0))
            'L' -> insertLines(n1())
            'M' -> deleteLines(n1())
            'P' -> deleteChars(n1())
            '@' -> insertChars(n1())
            'X' -> screen[cy].clear(cx, cx + n1(), blankAttr())
            'S' -> scrollUp(minOf(n1(), bottom - top + 1))
            'T' -> scrollDown(minOf(n1(), bottom - top + 1))
            'm' -> sgr()
            'r' -> {
                val t = p(0, 1) - 1
                val b = p(1, rows) - 1
                if (t in 0 until b && b < rows) {
                    top = t; bottom = b
                } else {
                    top = 0; bottom = rows - 1
                }
                setCursor(0, 0)
            }
            's' -> saveCursor()
            'u' -> restoreCursor()
            'n' -> when (p(0, 0)) {
                5 -> respond("\u001b[0n")
                6 -> respond("\u001b[${cy + 1};${cx + 1}R")
            }
            'c' -> respond("\u001b[?1;2c")
        }
    }

    private fun setPrivateModes(on: Boolean) {
        for (i in 0 until paramCount) {
            when (params[i]) {
                1 -> applicationCursorKeys = on
                7 -> autoWrap = on
                25 -> cursorVisible = on
                47, 1047 -> switchAlt(on)
                1049 -> if (on) {
                    saveCursor(); switchAlt(true)
                } else {
                    switchAlt(false); restoreCursor()
                }
                2004 -> bracketedPaste = on
            }
        }
    }

    private fun switchAlt(on: Boolean) {
        if (on && altScreen == null) {
            altScreen = ArrayList<Line>(rows).apply { repeat(rows) { add(Line(cols, DEFAULT_ATTR)) } }
        } else if (!on && altScreen != null) {
            altScreen = null
        }
        top = 0; bottom = rows - 1
        cy = cy.coerceIn(0, rows - 1)
        wrapPending = false
    }

    private fun respond(s: String) {
        onResponse?.invoke(s)
    }

    // ================= операции =================

    private fun blankAttr() = (attr and BG_MASK) or DEFAULT_FG

    private fun putChar(c: Char) {
        if (wrapPending) {
            if (autoWrap) {
                cx = 0
                lineFeed()
            }
            wrapPending = false
        }
        val line = screen[cy]
        line.chars[cx] = c
        line.attrs[cx] = attr
        line.rendered = null
        if (cx >= cols - 1) wrapPending = true else cx++
    }

    private fun setCursor(x: Int, y: Int) {
        cx = x.coerceIn(0, cols - 1)
        cy = y.coerceIn(0, rows - 1)
        wrapPending = false
    }

    private fun lineFeed() {
        wrapPending = false
        if (cy == bottom) scrollUp(1) else if (cy < rows - 1) cy++
    }

    private fun reverseIndex() {
        wrapPending = false
        if (cy == top) scrollDown(1) else if (cy > 0) cy--
    }

    private fun scrollUp(n: Int) {
        val s = screen
        repeat(n) {
            val removed = s.removeAt(top)
            if (top == 0 && altScreen == null) pushScrollback(removed)
            s.add(bottom, Line(cols, blankAttr()))
        }
    }

    private fun scrollDown(n: Int) {
        val s = screen
        repeat(n) {
            s.removeAt(bottom)
            s.add(top, Line(cols, blankAttr()))
        }
    }

    private fun insertLines(n: Int) {
        if (cy !in top..bottom) return
        val s = screen
        repeat(minOf(n, bottom - cy + 1)) {
            s.removeAt(bottom)
            s.add(cy, Line(cols, blankAttr()))
        }
        cx = 0
    }

    private fun deleteLines(n: Int) {
        if (cy !in top..bottom) return
        val s = screen
        repeat(minOf(n, bottom - cy + 1)) {
            s.removeAt(cy)
            s.add(bottom, Line(cols, blankAttr()))
        }
        cx = 0
    }

    private fun deleteChars(n0: Int) {
        val l = screen[cy]
        val n = minOf(n0, cols - cx)
        System.arraycopy(l.chars, cx + n, l.chars, cx, cols - cx - n)
        System.arraycopy(l.attrs, cx + n, l.attrs, cx, cols - cx - n)
        l.clear(cols - n, cols, blankAttr())
    }

    private fun insertChars(n0: Int) {
        val l = screen[cy]
        val n = minOf(n0, cols - cx)
        System.arraycopy(l.chars, cx, l.chars, cx + n, cols - cx - n)
        System.arraycopy(l.attrs, cx, l.attrs, cx + n, cols - cx - n)
        l.clear(cx, cx + n, blankAttr())
    }

    private fun eraseDisplay(mode: Int) {
        val s = screen
        val a = blankAttr()
        when (mode) {
            0 -> {
                s[cy].clear(cx, cols, a)
                for (y in cy + 1 until rows) s[y].clear(0, cols, a)
            }
            1 -> {
                for (y in 0 until cy) s[y].clear(0, cols, a)
                s[cy].clear(0, cx + 1, a)
            }
            2 -> for (y in 0 until rows) s[y].clear(0, cols, a)
            3 -> if (altScreen == null) scrollback.clear()
        }
    }

    private fun eraseLine(mode: Int) {
        val a = blankAttr()
        when (mode) {
            0 -> screen[cy].clear(cx, cols, a)
            1 -> screen[cy].clear(0, cx + 1, a)
            2 -> screen[cy].clear(0, cols, a)
        }
    }

    private fun saveCursor() {
        savedX = cx; savedY = cy; savedAttr = attr
    }

    private fun restoreCursor() {
        setCursor(savedX, savedY)
        attr = savedAttr
    }

    private fun reset() {
        altScreen = null
        attr = DEFAULT_ATTR
        for (l in mainScreen) l.clear(0, cols, DEFAULT_ATTR)
        top = 0; bottom = rows - 1
        setCursor(0, 0)
        cursorVisible = true
        autoWrap = true
        applicationCursorKeys = false
        bracketedPaste = false
    }

    private fun paramAt(j: Int) = if (j < paramCount && params[j] >= 0) params[j] else 0

    private fun sgr() {
        if (paramCount == 0) {
            attr = DEFAULT_ATTR; return
        }
        var i = 0
        while (i < paramCount) {
            when (val v = paramAt(i)) {
                0 -> attr = DEFAULT_ATTR
                1 -> attr = attr or BOLD
                3 -> attr = attr or ITALIC
                4 -> attr = attr or UNDERLINE
                7 -> attr = attr or INVERSE
                22 -> attr = attr and BOLD.inv()
                23 -> attr = attr and ITALIC.inv()
                24 -> attr = attr and UNDERLINE.inv()
                27 -> attr = attr and INVERSE.inv()
                in 30..37 -> setFg(v - 30)
                39 -> setFg(256)
                in 40..47 -> setBg(v - 40)
                49 -> setBg(256)
                in 90..97 -> setFg(v - 90 + 8)
                in 100..107 -> setBg(v - 100 + 8)
                38, 48 -> {
                    var color = -1
                    when (paramAt(i + 1)) {
                        5 -> { color = paramAt(i + 2).coerceIn(0, 255); i += 2 }
                        2 -> { color = rgbTo256(paramAt(i + 2), paramAt(i + 3), paramAt(i + 4)); i += 4 }
                    }
                    if (color >= 0) if (v == 38) setFg(color) else setBg(color)
                }
            }
            i++
        }
    }

    private fun setFg(c: Int) {
        attr = (attr and FG_MASK.inv()) or c
    }

    private fun setBg(c: Int) {
        attr = (attr and BG_MASK.inv()) or (c shl 9)
    }

    private fun rgbTo256(r: Int, g: Int, b: Int): Int {
        fun q(v: Int) = (v.coerceIn(0, 255) * 5 + 127) / 255
        return 16 + 36 * q(r) + 6 * q(g) + q(b)
    }

    // ================= рендеринг =================

    private fun render(l: Line): AnnotatedString {
        l.rendered?.let { return it }
        val n = l.chars.size
        val b = AnnotatedString.Builder(n)
        b.append(String(l.chars))
        var start = 0
        while (start < n) {
            val a = l.attrs[start]
            var end = start + 1
            while (end < n && l.attrs[end] == a) end++
            if (a != DEFAULT_ATTR) b.addStyle(styleFor(a), start, end)
            start = end
        }
        return b.toAnnotatedString().also { l.rendered = it }
    }

    private fun styleFor(a: Int): SpanStyle {
        var fg = a and FG_MASK
        val bg = (a and BG_MASK) shr 9
        val bold = a and BOLD != 0
        if (bold && fg < 8) fg += 8
        var fgC = if (fg == 256) TermColors.Fg else TermColors.palette[fg]
        var bgC = if (bg == 256) Color.Unspecified else TermColors.palette[bg]
        if (a and INVERSE != 0) {
            val f = fgC
            fgC = if (bg == 256) TermColors.Bg else bgC
            bgC = f
        }
        return SpanStyle(
            color = fgC,
            background = bgC,
            fontWeight = if (bold) FontWeight.Bold else null,
            fontStyle = if (a and ITALIC != 0) FontStyle.Italic else null,
            textDecoration = if (a and UNDERLINE != 0) TextDecoration.Underline else null,
        )
    }

    companion object {
        private const val S_NORMAL = 0
        private const val S_ESC = 1
        private const val S_CSI = 2
        private const val S_OSC = 3
        private const val S_OSC_ESC = 4
        private const val S_CHARSET = 5
        private const val NO_MARKER = '\u0000'

        private const val FG_MASK = 0x1FF
        private const val BG_MASK = 0x1FF shl 9
        private const val DEFAULT_FG = 256
        private const val BOLD = 1 shl 18
        private const val UNDERLINE = 1 shl 19
        private const val INVERSE = 1 shl 20
        private const val ITALIC = 1 shl 21
        const val DEFAULT_ATTR = 256 or (256 shl 9)
    }
}
