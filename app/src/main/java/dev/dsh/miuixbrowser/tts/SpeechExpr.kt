/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.tts

import java.math.BigDecimal
import java.math.MathContext

/**
 * Legado 朗读引擎地址里常见的 `{{(speakSpeed + 5) / 10 + 4}}` 这类只含 `speakSpeed` 的四则运算。
 * Mafari 不跑 JS，这里用一个小的递归下降求值器直接算；写了别的变量 / 函数的一律不认（返回 null）。
 *
 * Legado 里 speakSpeed 是整数语速（10 = 正常速度），这里按 [speed] 倍速 × 10 代入。
 */
object SpeechExpr {
    private val SPEED_EXPR = Regex("""\{\{\s*([^{}]*?\bspeakSpeed\b[^{}]*?)\s*\}\}""")

    /** 模板里有没有带 speakSpeed 的表达式（含最简单的 `{{speakSpeed}}`）。 */
    fun hasSpeed(template: String): Boolean = SPEED_EXPR.containsMatchIn(template)

    /** 能算出结果就返回字符串（整数不带小数点），不认识的表达式返回 null。 */
    fun eval(expr: String, speed: Float): String? {
        val p = Parser(expr, speed * 10.0)
        val v = runCatching { p.parse() }.getOrNull() ?: return null
        if (v.isNaN() || v.isInfinite()) return null
        return BigDecimal(v, MathContext(8)).stripTrailingZeros().toPlainString()
    }

    private class Parser(private val s: String, private val speakSpeed: Double) {
        private var i = 0

        fun parse(): Double? {
            val v = expr() ?: return null
            skip()
            return if (i == s.length) v else null
        }

        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }

        private fun expr(): Double? {
            var v = term() ?: return null
            while (true) {
                skip()
                val c = s.getOrNull(i)
                if (c == '+') { i++; v += term() ?: return null }
                else if (c == '-') { i++; v -= term() ?: return null }
                else return v
            }
        }

        private fun term(): Double? {
            var v = factor() ?: return null
            while (true) {
                skip()
                val c = s.getOrNull(i)
                if (c == '*') { i++; v *= factor() ?: return null }
                else if (c == '/') { i++; v /= factor() ?: return null }
                else return v
            }
        }

        private fun factor(): Double? {
            skip()
            val c = s.getOrNull(i) ?: return null
            if (c == '-') { i++; return -(factor() ?: return null) }
            if (c == '+') { i++; return factor() }
            if (c == '(') {
                i++
                val v = expr() ?: return null
                skip()
                if (s.getOrNull(i) != ')') return null
                i++
                return v
            }
            if (c.isDigit() || c == '.') {
                val st = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                return s.substring(st, i).toDoubleOrNull()
            }
            if (s.startsWith("speakSpeed", i)) { i += "speakSpeed".length; return speakSpeed }
            return null
        }
    }
}
