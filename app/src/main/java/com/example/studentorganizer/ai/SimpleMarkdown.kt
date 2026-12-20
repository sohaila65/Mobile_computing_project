package com.example.studentorganizer.ai

import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan

/** Tiny markdown renderer for chat bubbles: **bold**, *italic*, `code`, "- " bullets and # headings. */
object SimpleMarkdown {

    private val heading = Regex("^#{1,6}\\s+(.*)$")
    private val bullet = Regex("^(\\s*)[-*•]\\s+(.*)$")
    private val inlineStyles = Regex("\\*\\*(.+?)\\*\\*|\\*([^*\\s][^*\\n]*?)\\*|`([^`\\n]+)`")

    fun render(source: String): CharSequence {
        val out = SpannableStringBuilder()
        val lines = source.replace("\r\n", "\n").split("\n")
        lines.forEachIndexed { index, raw ->
            var line = raw.trimEnd()
            var headingLine = false

            heading.matchEntire(line)?.let {
                line = it.groupValues[1]
                headingLine = true
            }
            bullet.matchEntire(line)?.let {
                line = it.groupValues[1] + "• " + it.groupValues[2]
            }

            val lineStart = out.length
            appendInline(out, line)
            if (headingLine) setSpan(out, StyleSpan(Typeface.BOLD), lineStart, out.length)
            if (index < lines.lastIndex) out.append('\n')
        }
        return out
    }

    private fun appendInline(out: SpannableStringBuilder, line: String) {
        var cursor = 0
        for (match in inlineStyles.findAll(line)) {
            out.append(line, cursor, match.range.first)
            val bold = match.groups[1]?.value
            val italic = match.groups[2]?.value
            val code = match.groups[3]?.value
            val start = out.length
            when {
                bold != null -> {
                    out.append(bold)
                    setSpan(out, StyleSpan(Typeface.BOLD), start, out.length)
                }
                italic != null -> {
                    out.append(italic)
                    setSpan(out, StyleSpan(Typeface.ITALIC), start, out.length)
                }
                code != null -> {
                    out.append(code)
                    setSpan(out, TypefaceSpan("monospace"), start, out.length)
                }
            }
            cursor = match.range.last + 1
        }
        out.append(line, cursor, line.length)
    }

    private fun setSpan(out: SpannableStringBuilder, span: Any, start: Int, end: Int) {
        if (end > start) out.setSpan(span, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
