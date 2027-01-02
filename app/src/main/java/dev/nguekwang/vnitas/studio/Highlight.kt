package dev.nguekwang.vnitas.studio

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import dev.nguekwang.vnitas.ui.theme.DarkGray

/**
 * Syntax highlighting. The one place outside the user's own work where the app shows more than its
 * three colors (owner, 2027-01-01), held to four: blue for keywords, tags and headings, green for
 * strings, orange for numbers and links, gray for comments and marks. Everything else stays
 * #F3F3F3. Keywords are also bold, and code inside Markdown sits on a #666666 fill
 * unless it names its language.
 *
 * It is a set of regular expressions per language, tried in order; a span already taken by an
 * earlier rule (a string, a comment) is not styled again. The same approach as Markor: plain
 * Kotlin, no native code, fast enough for the files a phone edits.
 */
object Highlight {
    // Google Sheets' palette, like the app's own three: light blue, green and orange 2, dark gray 1.
    private val Blue = Color(0xFF9FC5E8)
    private val Green = Color(0xFFB6D7A8)
    private val Orange = Color(0xFFF9CB9C)
    private val Gray = Color(0xFFB7B7B7)

    private val KEYWORD = SpanStyle(color = Blue, fontWeight = FontWeight.Bold)
    private val STRING = SpanStyle(color = Green)
    private val COMMENT = SpanStyle(color = Gray)
    private val NUMBER = SpanStyle(color = Orange)
    private val BOLD = SpanStyle(fontWeight = FontWeight.Bold)
    private val ITALIC = SpanStyle(fontStyle = FontStyle.Italic)
    private val CODE = SpanStyle(background = DarkGray)
    private val MARK = COMMENT

    private class Rule(val regex: Regex, val style: SpanStyle, val group: Int = 0)

    private fun words(vararg w: String) = Regex("\\b(?:" + w.joinToString("|") + ")\\b")
    private val ML = setOf(RegexOption.MULTILINE)

    private val dq = Rule(Regex("\"(?:\\\\.|[^\"\\\\\\n])*\""), STRING)
    private val sq = Rule(Regex("'(?:\\\\.|[^'\\\\\\n])*'"), STRING)
    private val bt = Rule(Regex("`(?:\\\\.|[^`\\\\])*`"), STRING)
    private val tripleDq = Rule(Regex("\"\"\"[\\s\\S]*?(?:\"\"\"|$)"), STRING)
    private val blockComment = Rule(Regex("/\\*[\\s\\S]*?(?:\\*/|$)"), COMMENT)
    private val slashComment = Rule(Regex("//[^\\n]*"), COMMENT)
    private val hashComment = Rule(Regex("#[^\\n]*"), COMMENT)
    private val dashComment = Rule(Regex("--[^\\n]*"), COMMENT)
    private val number = Rule(Regex("\\b(?:0x[0-9a-fA-F_]+|\\d[\\d_]*(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)[a-zA-Z]*\\b"), NUMBER)

    private val cLike = listOf(blockComment, slashComment)

    private val rules: Map<DocLang, List<Rule>> = mapOf(
        DocLang.KOTLIN to cLike + listOf(
            tripleDq, dq, sq,
            Rule(words("package", "import", "class", "interface", "object", "fun", "val", "var", "if", "else", "when", "for", "while", "do", "return", "break", "continue", "try", "catch", "finally", "throw", "is", "in", "as", "null", "true", "false", "this", "super", "private", "public", "internal", "protected", "override", "open", "abstract", "data", "enum", "sealed", "companion", "const", "lateinit", "suspend", "inline", "typealias", "by", "init"), KEYWORD),
            Rule(Regex("@\\w+"), KEYWORD), number,
        ),
        DocLang.JAVA to cLike + listOf(
            dq, sq,
            Rule(words("package", "import", "class", "interface", "enum", "record", "extends", "implements", "public", "private", "protected", "static", "final", "abstract", "void", "int", "long", "double", "float", "boolean", "char", "byte", "short", "new", "return", "if", "else", "switch", "case", "default", "for", "while", "do", "break", "continue", "try", "catch", "finally", "throw", "throws", "null", "true", "false", "this", "super", "var"), KEYWORD),
            Rule(Regex("@\\w+"), KEYWORD), number,
        ),
        DocLang.JS to cLike + listOf(
            bt, dq, sq,
            Rule(words("const", "let", "var", "function", "return", "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "new", "class", "extends", "import", "export", "from", "as", "async", "await", "try", "catch", "finally", "throw", "typeof", "instanceof", "in", "of", "null", "undefined", "true", "false", "this", "type", "interface", "enum", "implements", "readonly", "public", "private"), KEYWORD),
            number,
        ),
        DocLang.PYTHON to listOf(
            Rule(Regex("(?:\"\"\"|''')[\\s\\S]*?(?:\"\"\"|'''|$)"), STRING), hashComment, dq, sq,
            Rule(words("def", "class", "return", "if", "elif", "else", "for", "while", "in", "not", "and", "or", "is", "import", "from", "as", "with", "try", "except", "finally", "raise", "pass", "break", "continue", "lambda", "yield", "async", "await", "None", "True", "False", "self", "global", "nonlocal"), KEYWORD),
            Rule(Regex("@\\w+"), KEYWORD), number,
        ),
        DocLang.RUST to cLike + listOf(
            dq,
            Rule(words("fn", "let", "mut", "const", "static", "struct", "enum", "impl", "trait", "pub", "use", "mod", "crate", "self", "Self", "super", "match", "if", "else", "for", "while", "loop", "in", "return", "break", "continue", "as", "ref", "move", "where", "type", "unsafe", "async", "await", "dyn", "true", "false", "Some", "None", "Ok", "Err"), KEYWORD),
            Rule(Regex("#!?\\[[^\\]]*\\]"), MARK), number,
        ),
        DocLang.GO to cLike + listOf(
            bt, dq, sq,
            Rule(words("package", "import", "func", "var", "const", "type", "struct", "interface", "map", "chan", "go", "defer", "return", "if", "else", "for", "range", "switch", "case", "default", "break", "continue", "select", "nil", "true", "false"), KEYWORD),
            number,
        ),
        DocLang.C to cLike + listOf(
            Rule(Regex("^\\s*#\\s*\\w+[^\\n]*", ML), KEYWORD), dq, sq,
            Rule(words("int", "char", "void", "long", "short", "float", "double", "unsigned", "signed", "const", "static", "extern", "struct", "union", "enum", "typedef", "sizeof", "return", "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "goto", "class", "public", "private", "protected", "namespace", "template", "typename", "auto", "nullptr", "new", "delete", "true", "false", "this", "virtual", "override", "using"), KEYWORD),
            number,
        ),
        DocLang.SHELL to listOf(
            hashComment, dq, sq,
            Rule(words("if", "then", "else", "elif", "fi", "for", "while", "until", "do", "done", "case", "esac", "in", "function", "return", "local", "export", "readonly", "set", "unset", "echo", "exit"), KEYWORD),
            Rule(Regex("\\$\\{?\\w+\\}?"), KEYWORD),
        ),
        DocLang.SQL to listOf(
            dashComment, blockComment, sq, dq,
            Rule(Regex("(?i)\\b(?:select|from|where|and|or|not|join|left|right|inner|outer|full|on|group|by|order|having|limit|offset|insert|into|values|update|set|delete|create|table|view|drop|alter|as|distinct|case|when|then|else|end|null|is|in|like|between|union|all|with|qualify|over|partition)\\b"), KEYWORD),
            number,
        ),
        DocLang.JSON to listOf(
            Rule(Regex("\"(?:\\\\.|[^\"\\\\\\n])*\"(?=\\s*:)"), KEYWORD), dq,
            Rule(words("true", "false", "null"), KEYWORD), number,
        ),
        DocLang.YAML to listOf(
            hashComment, dq, sq,
            Rule(Regex("^\\s*-?\\s*[\\w.-]+(?=\\s*:)", ML), KEYWORD), number,
        ),
        DocLang.TOML to listOf(
            hashComment, Rule(Regex(";[^\\n]*"), COMMENT), dq, sq,
            Rule(Regex("^\\s*\\[[^\\]\\n]*\\]", ML), KEYWORD),
            Rule(Regex("^\\s*[\\w.-]+(?=\\s*=)", ML), KEYWORD), number,
        ),
        DocLang.CSS to listOf(
            blockComment, dq, sq,
            Rule(Regex("[\\w-]+(?=\\s*:)"), KEYWORD),
            Rule(Regex("@[\\w-]+"), KEYWORD),
            Rule(Regex("#[0-9a-fA-F]{3,8}\\b"), NUMBER), number,
        ),
    )

    private val markup = listOf(
        Rule(Regex("<!--[\\s\\S]*?(?:-->|$)"), COMMENT),
        Rule(Regex("<!\\[CDATA\\[[\\s\\S]*?(?:]]>|$)"), COMMENT),
        Rule(Regex("<[!?][^>]*>"), MARK),
        Rule(Regex("=\\s*(\"[^\"]*\"|'[^']*')"), STRING, 1),
        Rule(Regex("</?[\\w:.-]+"), KEYWORD),
        Rule(Regex("/?>"), KEYWORD),
        Rule(Regex("&\\w+;|&#\\w+;"), MARK),
    )

    private val markdown = listOf(
        Rule(Regex("^(```|~~~)[^\\n]*\\n[\\s\\S]*?(?:^\\1[^\\n]*$|\\z)", ML), CODE),
        Rule(Regex("<!--[\\s\\S]*?(?:-->|$)"), COMMENT),
        Rule(Regex("^#{1,6}\\s[^\\n]*", ML), KEYWORD),
        Rule(Regex("`[^`\\n]+`"), CODE),
        Rule(Regex("\\*\\*[^*\\n]+\\*\\*|__[^_\\n]+__"), BOLD),
        Rule(Regex("(?<![*\\w])\\*[^*\\n]+\\*(?!\\*)|(?<![_\\w])_[^_\\n]+_(?!\\w)"), ITALIC),
        Rule(Regex("!?\\[[^\\]\\n]*\\]\\([^)\\n]*\\)"), NUMBER),
        // Pictures and videos written as HTML.
        Rule(Regex("</?[a-zA-Z][^>\\n]*>"), NUMBER),
        Rule(Regex("^\\s*(?:[-*+]|\\d+[.)])\\s", ML), KEYWORD),
        Rule(Regex("^\\s*>[^\\n]*", ML), MARK),
        Rule(Regex("^\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*$", ML), MARK),
        Rule(Regex("^\\|?[\\s:|-]*-{3,}[\\s:|-]*$", ML), MARK),
    )

    private fun rulesFor(lang: DocLang): List<Rule> = when (lang) {
        DocLang.MARKDOWN -> markdown
        DocLang.HTML, DocLang.SVG, DocLang.XML -> markup
        else -> rules[lang].orEmpty()
    }

    /** Files bigger than this are shown without highlighting, so typing stays quick. */
    const val LIMIT = 200_000

    fun annotate(text: String, lang: DocLang): AnnotatedString {
        val rules = rulesFor(lang)
        if (rules.isEmpty() || text.length > LIMIT) return AnnotatedString(text)
        val taken = BooleanArray(text.length)
        val b = AnnotatedString.Builder(text)
        if (lang == DocLang.MARKDOWN) fences(text, b, taken)
        for (rule in rules) {
            for (m in rule.regex.findAll(text)) {
                val range = (if (rule.group == 0) m.range else m.groups[rule.group]?.range) ?: continue
                if (range.isEmpty()) continue
                var free = true
                for (i in range) if (taken[i]) { free = false; break }
                if (!free) continue
                for (i in range) taken[i] = true
                b.addStyle(rule.style, range.first, range.last + 1)
            }
        }
        return b.toAnnotatedString()
    }

    private val FENCE = Regex("^(```|~~~)[ \\t]*(\\w+)[^\\n]*\\n([\\s\\S]*?)(?:^\\1[^\\n]*$|\\z)", ML)

    /** Code blocks that name their language (```kotlin) look as a file of it does; the others sit on the fill. */
    private fun fences(text: String, b: AnnotatedString.Builder, taken: BooleanArray) {
        for (m in FENCE.findAll(text)) {
            val inner = DocLang.named(m.groupValues[2])
            if (inner == DocLang.MARKDOWN || inner == DocLang.PLAIN) continue
            val code = m.groups[3]!!
            val at = code.range.first
            b.addStyle(MARK, m.range.first, at)
            annotate(code.value, inner).spanStyles.forEach { b.addStyle(it.item, at + it.start, at + it.end) }
            b.addStyle(MARK, at + code.value.length, m.range.last + 1)
            taken.fill(true, m.range.first, m.range.last + 1)
        }
    }
}

/** Shows the text field's text highlighted for [lang]; the characters themselves are not changed. */
class HighlightTransformation(private val lang: DocLang) : VisualTransformation {
    private var lastText: String? = null
    private var last: AnnotatedString? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val out = if (s == lastText) last!! else Highlight.annotate(s, lang).also { lastText = s; last = it }
        return TransformedText(out, OffsetMapping.Identity)
    }

    override fun equals(other: Any?) = other is HighlightTransformation && other.lang == lang
    override fun hashCode() = lang.hashCode()
}
