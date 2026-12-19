package net.cybercoretech.ghostdeck.search

/** What a Smart Group rule can see of an app. */
data class RuleApp(val label: String, val packageName: String, val purposeGroup: String, val capabilities: Set<String>)

/** A parsed Smart Group rule (parent spec §8.5a), e.g. `purpose=finance OR label~/bank|pay/i`. */
sealed interface GroupRule {
    fun matches(app: RuleApp): Boolean
}

/** Where a rule stopped making sense: [position] is a character index into the rule text. */
data class RuleError(val position: Int, val message: String)

class RuleParseException(val error: RuleError) : Exception("${error.message} at ${error.position}")

private enum class Field { PURPOSE, LABEL, PACKAGE, CAPABILITY }

private class Or(val parts: List<GroupRule>) : GroupRule {
    override fun matches(app: RuleApp) = parts.any { it.matches(app) }
}

private class And(val parts: List<GroupRule>) : GroupRule {
    override fun matches(app: RuleApp) = parts.all { it.matches(app) }
}

private class Not(val inner: GroupRule) : GroupRule {
    override fun matches(app: RuleApp) = !inner.matches(app)
}

private class Compare(val field: Field, val value: String, val prefix: Boolean) : GroupRule {
    private fun test(s: String) = if (prefix) s.startsWith(value, ignoreCase = true) else s.equals(value, ignoreCase = true)
    override fun matches(app: RuleApp) = when (field) {
        Field.LABEL -> test(app.label)
        Field.PACKAGE -> test(app.packageName)
        Field.PURPOSE -> test(app.purposeGroup) || app.capabilities.any(::test)
        Field.CAPABILITY -> app.capabilities.any(::test)
    }
}

private class Pattern(val field: Field, val regex: Regex) : GroupRule {
    override fun matches(app: RuleApp): Boolean {
        val text = if (field == Field.LABEL) app.label else app.packageName
        // A pattern that backtracks without end, e.g. (.*a){12}$, counts as no match once its budget is spent.
        return try {
            regex.containsMatchIn(BudgetedChars(text, IntArray(1)))
        } catch (_: BudgetSpent) {
            false
        }
    }
}

private class BudgetSpent : RuntimeException(null, null, false, false)

/** Throws [BudgetSpent] after [MATCH_BUDGET] character reads, shared across subSequence views through [reads]. */
private class BudgetedChars(private val text: CharSequence, private val reads: IntArray) : CharSequence {
    override val length: Int get() = text.length
    override fun get(index: Int): Char {
        if (++reads[0] > MATCH_BUDGET) throw BudgetSpent()
        return text[index]
    }
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = BudgetedChars(text.subSequence(startIndex, endIndex), reads)
    override fun toString(): String = text.toString()
}

private const val MATCH_BUDGET = 200_000

/**
 * Grammar (keywords case-blind): `expr := and (OR and)*`, `and := unary (AND unary)*`,
 * `unary := NOT unary | '(' expr ')' | atom`, `atom := field ('=' | '^=') value | field '~' /regex/[i]`.
 * Fields: purpose (group id or capability), label, package, capability. Values are bare words or "quoted".
 */
object GroupRules {
    const val MAX_PATTERN = 200

    fun parse(text: String): Result<GroupRule> = runCatching { Parser(text).parseAll() }
}

private class Parser(private val s: String) {
    private var pos = 0

    fun parseAll(): GroupRule {
        skipWs()
        if (pos >= s.length) fail("empty rule")
        val rule = expr()
        skipWs()
        if (pos < s.length) fail(if (s[pos] == ')') "unmatched ')'" else "AND or OR expected")
        return rule
    }

    private fun fail(message: String, at: Int = pos): Nothing = throw RuleParseException(RuleError(at, message))

    private fun skipWs() {
        while (pos < s.length && s[pos].isWhitespace()) pos++
    }

    /** True and consumed when the next word is [kw] (case-blind) and ends at a space, a paren or the end. */
    private fun keyword(kw: String): Boolean {
        skipWs()
        val end = pos + kw.length
        if (end > s.length || !s.regionMatches(pos, kw, 0, kw.length, ignoreCase = true)) return false
        if (end < s.length && !s[end].isWhitespace() && s[end] != '(') return false
        pos = end
        return true
    }

    private fun expr(): GroupRule {
        val parts = mutableListOf(and())
        while (keyword("or")) parts += and()
        return parts.singleOrNull() ?: Or(parts)
    }

    private fun and(): GroupRule {
        val parts = mutableListOf(unary())
        while (keyword("and")) parts += unary()
        return parts.singleOrNull() ?: And(parts)
    }

    private fun unary(): GroupRule {
        if (keyword("not")) return Not(unary())
        skipWs()
        if (pos < s.length && s[pos] == '(') {
            pos++
            val inner = expr()
            skipWs()
            if (pos >= s.length || s[pos] != ')') fail("')' expected")
            pos++
            return inner
        }
        return atom()
    }

    private fun word(): String {
        val start = pos
        while (pos < s.length && !s[pos].isWhitespace() && s[pos] !in "()=~^\"") pos++
        return s.substring(start, pos)
    }

    private fun atom(): GroupRule {
        skipWs()
        val fieldAt = pos
        val name = word()
        if (name.isEmpty()) fail("field expected")
        val field = Field.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: fail("unknown field '$name'", fieldAt)
        skipWs()
        val opAt = pos
        return when {
            s.startsWith("^=", pos) -> { pos += 2; Compare(field, value(), prefix = true) }
            s.startsWith("=", pos) -> { pos += 1; Compare(field, value(), prefix = false) }
            s.startsWith("~", pos) -> {
                if (field != Field.LABEL && field != Field.PACKAGE) fail("regex only on label or package", opAt)
                pos += 1
                pattern(field)
            }
            else -> fail("=, ^= or ~ expected")
        }
    }

    private fun value(): String {
        skipWs()
        if (pos >= s.length || s[pos] == ')' || s[pos] == '(') fail("value expected")
        if (s[pos] == '"') {
            val close = s.indexOf('"', pos + 1)
            if (close < 0) fail("closing \" expected")
            return s.substring(pos + 1, close).also { pos = close + 1 }
        }
        return word().ifEmpty { fail("value expected") }
    }

    private fun pattern(field: Field): GroupRule {
        skipWs()
        if (pos >= s.length || s[pos] != '/') fail("/pattern/ expected")
        val start = pos + 1
        var i = start
        while (i < s.length && s[i] != '/') i += if (s[i] == '\\') 2 else 1
        if (i >= s.length) fail("closing / expected")
        val body = s.substring(start, i)
        if (body.length > GroupRules.MAX_PATTERN) fail("pattern longer than ${GroupRules.MAX_PATTERN}", start)
        pos = i + 1
        var ignoreCase = false
        while (pos < s.length && s[pos] == 'i') { ignoreCase = true; pos++ }
        val regex = try {
            if (ignoreCase) Regex(body, RegexOption.IGNORE_CASE) else Regex(body)
        } catch (e: IllegalArgumentException) {
            fail("bad pattern: ${e.message?.lineSequence()?.firstOrNull().orEmpty()}", start)
        }
        return Pattern(field, regex)
    }
}
