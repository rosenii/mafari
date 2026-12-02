/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.util

import java.util.regex.Pattern

/**
 * 安全正则子集：给「来自第三方规则列表 / 拓展声明」的正则做保守校验，降低 ReDoS 风险。
 *
 * 拒绝：反向引用 / 命名组 / 环视 / 原子组 / 条件组 / `\Q`，以及「带量词的分组再被量词修饰」
 * （`(a+)+`、`(.*)*` 这类灾难性回溯的典型写法）。这不是完整的 RE2 校验，但覆盖面足够。
 *
 * 调用方还应限制匹配文本长度；本工具只负责编译期校验。
 */
object SafeRegex {
    const val MAX_LENGTH = 512

    fun isSafe(pattern: String): Boolean {
        if (pattern.isEmpty() || pattern.length > MAX_LENGTH) return false
        val groups = java.util.ArrayDeque<Boolean>()
        var currentHasQuant = false
        var lastGroupHadQuant = false
        var lastWasGroup = false
        var prevQuant = false

        fun acceptQuantifier(): Boolean {
            if (prevQuant) return false
            if (lastWasGroup && lastGroupHadQuant) return false
            currentHasQuant = true
            prevQuant = true
            lastWasGroup = false
            return true
        }

        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' -> {
                    if (i + 1 >= pattern.length) return false
                    val n = pattern[i + 1]
                    if (n in '1'..'9' || n == 'k' || n == 'Q') return false
                    i += 2
                    // \p{L} / \x{1F600} 的花括号属于转义本身，不能按量词解析
                    if ((n == 'p' || n == 'P' || n == 'x' || n == 'u') && i < pattern.length && pattern[i] == '{') {
                        val close = pattern.indexOf('}', i + 1)
                        if (close < 0) return false
                        i = close + 1
                    }
                    prevQuant = false
                    lastWasGroup = false
                }
                c == '[' -> {
                    i++
                    if (i < pattern.length && pattern[i] == '^') i++
                    if (i < pattern.length && pattern[i] == ']') i++
                    while (i < pattern.length && pattern[i] != ']') {
                        if (pattern[i] == '\\') i++
                        i++
                    }
                    if (i >= pattern.length) return false
                    i++
                    prevQuant = false
                    lastWasGroup = false
                }
                c == '(' -> {
                    if (i + 1 < pattern.length && pattern[i + 1] == '?') {
                        if (i + 2 >= pattern.length) return false
                        // 只允许 (?: (?i) (?im) (?i: (?-i: 这类；拒绝 (?= (?! (?<= (?< ( ?> (?# (?( 等
                        if (pattern[i + 2] !in 'i'..'m' && pattern[i + 2] != ':' && pattern[i + 2] != '-') return false
                    }
                    groups.addLast(currentHasQuant)
                    currentHasQuant = false
                    i++
                    prevQuant = false
                    lastWasGroup = false
                }
                c == ')' -> {
                    if (groups.isEmpty()) return false
                    lastGroupHadQuant = currentHasQuant
                    currentHasQuant = groups.removeLast()
                    lastWasGroup = true
                    prevQuant = false
                    i++
                }
                c == '*' || c == '+' || c == '?' -> {
                    if (c == '?' && prevQuant) {
                        // 惰性量词后缀（*? / +? / {m,n}?），不是新的量词
                        prevQuant = false
                        i++
                    } else {
                        if (!acceptQuantifier()) return false
                        i++
                    }
                }
                c == '{' -> {
                    val close = pattern.indexOf('}', i + 1)
                    if (close < 0) return false
                    if (!pattern.substring(i + 1, close).matches(Regex("\\d+(,\\d*)?"))) return false
                    if (!acceptQuantifier()) return false
                    i = close + 1
                }
                else -> {
                    prevQuant = false
                    lastWasGroup = false
                    i++
                }
            }
        }
        return groups.isEmpty()
    }

    /** 编译；不在安全子集内、或本身编译失败时返回 null。 */
    fun compile(pattern: String, caseSensitive: Boolean = false): Pattern? {
        if (!isSafe(pattern)) return null
        return runCatching {
            Pattern.compile(pattern, if (caseSensitive) 0 else Pattern.CASE_INSENSITIVE)
        }.getOrNull()
    }
}
