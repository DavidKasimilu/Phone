package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.floor
import androidx.compose.material3.MaterialTheme

// ---------------------------------------------------------------------------------------------
// Expression engine
// ---------------------------------------------------------------------------------------------

private val FUNCTION_NAMES = listOf("asin", "acos", "atan", "sin", "cos", "tan", "ln", "log", "exp", "tenpow")

/**
 * Recursive-descent evaluator. Supports + − × ÷ ^ ! %, parentheses, π, e, sqrt, trig (deg/rad),
 * ln/log and their inverses, implicit multiplication, and Google-style "20,000−5%" = 19,000.
 */
private class CalcParser(private val s: String, private val degrees: Boolean) {
    private var i = 0

    private class T(val v: Double, val pct: Boolean = false)

    fun parse(): Double {
        val v = expr()
        if (i < s.length) throw IllegalArgumentException("trailing input")
        return v
    }

    private fun peek(): Char = if (i < s.length) s[i] else '\u0000'

    private fun startsPrimary(c: Char): Boolean =
        c.isDigit() || c == '.' || c == '(' || c == 'π' || c == 'e' || c == '√' || c.isLetter()

    private fun expr(): Double {
        var left = term().v
        while (true) {
            val c = peek()
            if (c == '+' || c == '−') {
                i++
                val t = term()
                val rhs = if (t.pct) left * t.v else t.v
                left = if (c == '+') left + rhs else left - rhs
            } else {
                break
            }
        }
        return left
    }

    private fun term(): T {
        var t = unary()
        while (true) {
            val c = peek()
            if (c == '×') {
                i++
                t = T(t.v * unary().v)
            } else if (c == '÷') {
                i++
                t = T(t.v / unary().v)
            } else if (startsPrimary(c)) {
                t = T(t.v * unary().v)
            } else {
                break
            }
        }
        return t
    }

    private fun unary(): T {
        val c = peek()
        if (c == '−') {
            i++
            return T(-unary().v)
        }
        if (c == '+') {
            i++
            return unary()
        }
        return power()
    }

    private fun power(): T {
        val base = postfix()
        if (peek() == '^') {
            i++
            val e = unary()
            return T(Math.pow(base.v, e.v))
        }
        return base
    }

    private fun postfix(): T {
        var t = primary()
        while (true) {
            val c = peek()
            if (c == '!') {
                i++
                t = T(factorial(t.v))
            } else if (c == '%') {
                i++
                t = T(t.v / 100.0, true)
            } else {
                break
            }
        }
        return t
    }

    private fun primary(): T {
        val c = peek()
        if (c.isDigit() || c == '.') {
            val start = i
            while (peek().isDigit() || peek() == '.') i++
            return T(s.substring(start, i).toDouble())
        }
        if (c == '(') {
            i++
            val v = expr()
            if (peek() == ')') i++
            return T(v)
        }
        if (c == 'π') {
            i++
            return T(Math.PI)
        }
        if (c == '√') {
            i++
            val arg = if (peek() == '(') primary().v else postfix().v
            return T(Math.sqrt(arg))
        }
        for (name in FUNCTION_NAMES) {
            if (s.startsWith(name, i) && i + name.length < s.length && s[i + name.length] == '(') {
                i += name.length + 1
                val v = expr()
                if (peek() == ')') i++
                return T(applyFn(name, v))
            }
        }
        if (c == 'e') {
            i++
            return T(Math.E)
        }
        throw IllegalArgumentException("unexpected '$c'")
    }

    private fun toRad(v: Double) = if (degrees) Math.toRadians(v) else v
    private fun fromRad(v: Double) = if (degrees) Math.toDegrees(v) else v
    private fun clean(v: Double) = if (abs(v) < 1e-12) 0.0 else v

    private fun applyFn(name: String, v: Double): Double = when (name) {
        "sin" -> clean(Math.sin(toRad(v)))
        "cos" -> clean(Math.cos(toRad(v)))
        "tan" -> {
            // tan(90°) is undefined
            val cosV = Math.cos(toRad(v))
            if (abs(cosV) < 1e-12) Double.NaN else clean(Math.tan(toRad(v)))
        }
        "asin" -> fromRad(Math.asin(v))
        "acos" -> fromRad(Math.acos(v))
        "atan" -> fromRad(Math.atan(v))
        "ln" -> Math.log(v)
        "log" -> Math.log10(v)
        "exp" -> Math.exp(v)
        "tenpow" -> Math.pow(10.0, v)
        else -> Double.NaN
    }

    private fun factorial(v: Double): Double {
        if (v < 0 || v != floor(v) || v > 170) return Double.NaN
        var r = 1.0
        for (k in 2..v.toInt()) r *= k
        return r
    }
}

private fun groupDigits(num: String): String {
    val neg = num.startsWith("-") || num.startsWith("−")
    val body = if (neg) num.substring(1) else num
    val parts = body.split(".")
    val grouped = parts[0].reversed().chunked(3).joinToString(",").reversed()
    return (if (neg) "−" else "") + grouped + (if (parts.size > 1) "." + parts[1] else "")
}

/** Returns the plain (ungrouped) text for a result, rounded to 10 significant digits. */
private fun plainResult(v: Double): String {
    val bd = BigDecimal(v).round(MathContext(10)).stripTrailingZeros()
    return bd.toPlainString().replace("-", "−")
}

private fun displayResult(plain: String): String = groupDigits(plain)

private val NUMBER_REGEX = Regex("(?<![\\d.])\\d+")

private fun prettyExpression(raw: String): String {
    var out = NUMBER_REGEX.replace(raw) { groupDigits(it.value) }
    out = out.replace("tenpow(", "10^(").replace("exp(", "e^(")
        .replace("asin(", "sin⁻¹(").replace("acos(", "cos⁻¹(").replace("atan(", "tan⁻¹(")
    return out
}

/** Evaluates [raw] (auto-closing open brackets). Returns null if the expression is incomplete or invalid. */
private fun evaluate(raw: String, degrees: Boolean): Double? {
    var e = raw
    while (e.isNotEmpty() && e.last() in "+−×÷^") e = e.dropLast(1)
    if (e.isEmpty()) return null
    val open = e.count { it == '(' }
    val close = e.count { it == ')' }
    if (open > close) e += ")".repeat(open - close)
    return try {
        CalcParser(e, degrees).parse()
    } catch (_: Exception) {
        null
    }
}

// ---------------------------------------------------------------------------------------------
// History persistence
// ---------------------------------------------------------------------------------------------

private data class CalcHistoryEntry(val expression: String, val result: String, val timestamp: Long)

private const val CALC_PREFS = "xeno_calculator"
private const val CALC_HISTORY_KEY = "history_v1"

private fun loadHistory(context: android.content.Context): List<CalcHistoryEntry> {
    val raw = context.getSharedPreferences(CALC_PREFS, android.content.Context.MODE_PRIVATE)
        .getString(CALC_HISTORY_KEY, null) ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            CalcHistoryEntry(o.getString("e"), o.getString("r"), o.getLong("t"))
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveHistory(context: android.content.Context, list: List<CalcHistoryEntry>) {
    val arr = JSONArray()
    list.take(100).forEach {
        arr.put(JSONObject().put("e", it.expression).put("r", it.result).put("t", it.timestamp))
    }
    context.getSharedPreferences(CALC_PREFS, android.content.Context.MODE_PRIVATE)
        .edit().putString(CALC_HISTORY_KEY, arr.toString()).apply()
}

private fun dayLabel(timestamp: Long): String {
    val dayMs = 24L * 60L * 60L * 1000L
    val offset = java.util.TimeZone.getDefault().getOffset(timestamp).toLong()
    val nowOffset = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
    val entryDay = (timestamp + offset) / dayMs
    val today = (System.currentTimeMillis() + nowOffset) / dayMs
    val diff = (today - entryDay).toInt()
    return when {
        diff <= 0 -> "Today"
        diff == 1 -> "Yesterday"
        else -> "$diff days ago"
    }
}

// ---------------------------------------------------------------------------------------------
// UI
// ---------------------------------------------------------------------------------------------


@Composable
fun CalculatorScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    UtilityTheme {
        CalculatorContent(onClose = onClose, modifier = modifier)
    }
}

@Composable
private fun CalculatorContent(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expression by remember { mutableStateOf("") }
    var degrees by remember { mutableStateOf(true) }
    var inverse by remember { mutableStateOf(false) }
    var showSci by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var justEvaluated by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val history = remember { mutableStateListOf<CalcHistoryEntry>().also { it.addAll(loadHistory(context)) } }

    BackHandler {
        if (showHistory) showHistory = false else onClose()
    }

    fun lastChar(): Char? = expression.lastOrNull()
    fun isOperand(c: Char?): Boolean = c != null && (c.isDigit() || c == ')' || c == 'π' || c == 'e' || c == '%' || c == '!')

    fun press(key: String) {
        errorText = null
        when (key) {
            "AC" -> {
                expression = ""
                justEvaluated = false
            }
            "⌫" -> {
                if (justEvaluated) justEvaluated = false
                val fn = FUNCTION_NAMES.firstOrNull { expression.endsWith("$it(") }
                expression = when {
                    fn != null -> expression.dropLast(fn.length + 1)
                    expression.endsWith("√(") -> expression.dropLast(2)
                    else -> expression.dropLast(1)
                }
            }
            "=" -> {
                if (expression.isBlank()) return
                val v = evaluate(expression, degrees)
                if (v == null) {
                    errorText = "Format error"
                } else if (v.isNaN()) {
                    errorText = "Invalid input"
                } else if (v.isInfinite()) {
                    errorText = "Can't divide by 0"
                } else {
                    val plain = plainResult(v)
                    history.add(0, CalcHistoryEntry(expression, plain, System.currentTimeMillis()))
                    saveHistory(context, history)
                    expression = plain
                    justEvaluated = true
                }
            }
            "+", "−", "×", "÷", "^" -> {
                justEvaluated = false
                val last = lastChar()
                if (expression.isEmpty()) {
                    if (key == "−") expression = "−"
                } else if (last != null && last in "+−×÷^") {
                    expression = expression.dropLast(1) + key
                } else if (last == '(') {
                    if (key == "−") expression += key
                } else {
                    expression += key
                }
            }
            "." -> {
                if (justEvaluated) {
                    expression = "0."
                    justEvaluated = false
                } else {
                    val currentNumber = expression.takeLastWhile { it.isDigit() || it == '.' }
                    if (!currentNumber.contains('.')) {
                        expression += if (currentNumber.isEmpty()) "0." else "."
                    }
                }
            }
            "%" -> {
                justEvaluated = false
                if (isOperand(lastChar())) expression += "%"
            }
            "!" -> {
                justEvaluated = false
                if (isOperand(lastChar())) expression += "!"
            }
            "()" -> {
                justEvaluated = false
                val open = expression.count { it == '(' }
                val close = expression.count { it == ')' }
                expression += if (open > close && isOperand(lastChar())) ")" else "("
            }
            "π", "e" -> {
                if (justEvaluated) {
                    expression = key
                    justEvaluated = false
                } else {
                    expression += key
                }
            }
            "√" -> {
                justEvaluated = false
                if (inverse) {
                    if (isOperand(lastChar())) expression += "^2"
                } else {
                    expression += "√("
                }
            }
            "sin", "cos", "tan" -> {
                justEvaluated = false
                expression += (if (inverse) "a$key" else key) + "("
            }
            "ln" -> {
                justEvaluated = false
                expression += (if (inverse) "exp" else "ln") + "("
            }
            "log" -> {
                justEvaluated = false
                expression += (if (inverse) "tenpow" else "log") + "("
            }
            else -> {
                // digits
                if (justEvaluated) {
                    expression = key
                    justEvaluated = false
                } else {
                    expression += key
                }
            }
        }
    }

    val liveResult: String? = remember(expression, degrees, justEvaluated) {
        if (expression.isBlank() || justEvaluated) {
            null
        } else {
            val hasOperation = expression.any { it in "+−×÷^%!√(" || it.isLetter() } &&
                !(expression.startsWith("−") && expression.drop(1).all { it.isDigit() || it == '.' })
            if (!hasOperation) {
                null
            } else {
                val v = evaluate(expression, degrees)
                if (v == null || v.isNaN() || v.isInfinite()) null else displayResult(plainResult(v))
            }
        }
    }

    val shownExpression = prettyExpression(expression)
    val exprFontSize: TextUnit = when {
        shownExpression.length <= 9 -> 64.sp
        shownExpression.length <= 13 -> 48.sp
        shownExpression.length <= 19 -> 36.sp
        else -> 28.sp
    }

    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .testTag("calculator_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxHeight()
                .fillMaxWidth()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { showHistory = !showHistory }) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = "History",
                        tint = if (showHistory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Clear history") },
                            onClick = {
                                history.clear()
                                saveHistory(context, history)
                                menuOpen = false
                            }
                        )
                    }
                }
            }

            // History panel
            if (showHistory) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    if (history.isEmpty()) {
                        Text(
                            text = "No history",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            reverseLayout = false
                        ) {
                            val snapshot = history.toList()
                            itemsIndexed(snapshot) { index, entry ->
                                val label = dayLabel(entry.timestamp)
                                val showHeader = index == 0 || dayLabel(snapshot[index - 1].timestamp) != label
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            expression = entry.result
                                            justEvaluated = true
                                            showHistory = false
                                        }
                                        .padding(horizontal = 24.dp, vertical = 8.dp)
                                ) {
                                    if (showHeader) {
                                        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                        Spacer(modifier = Modifier.height(6.dp))
                                    }
                                    Text(
                                        text = prettyExpression(entry.expression),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.titleLarge,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = displayResult(entry.result),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 26.sp,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Current expression + live result
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.End
            ) {
                if (showHistory) {
                    Text("Current expression", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.align(Alignment.Start))
                }
                Text(
                    text = shownExpression,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = exprFontSize,
                    fontWeight = FontWeight.Light,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calc_expression")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorText ?: (liveResult ?: ""),
                    color = if (errorText != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (errorText != null) 22.sp else 34.sp,
                    fontWeight = FontWeight.Light,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("calc_result"),
                    textAlign = TextAlign.End
                )
            }

            // Scientific panel toggle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(start = 8.dp)
            ) {
                IconButton(
                    onClick = { showSci = !showSci },
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    Icon(
                        imageVector = if (showSci) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                        contentDescription = "Toggle scientific keys",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Keypad
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (showSci) 2.9f else 2.0f)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showSci) {
                    KeyRow(
                        listOf(
                            KeySpec(if (inverse) "x²" else "√", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, key = "√"),
                            KeySpec("π", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface),
                            KeySpec("^", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface),
                            KeySpec("!", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
                        ),
                        onPress = ::press
                    )
                    KeyRow(
                        listOf(
                            KeySpec(if (degrees) "Deg" else "Rad", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, key = "DEGRAD"),
                            KeySpec(if (inverse) "sin⁻¹" else "sin", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, key = "sin"),
                            KeySpec(if (inverse) "cos⁻¹" else "cos", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, key = "cos"),
                            KeySpec(if (inverse) "tan⁻¹" else "tan", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, key = "tan")
                        ),
                        onPress = { k ->
                            if (k == "DEGRAD") degrees = !degrees else press(k)
                        }
                    )
                    KeyRow(
                        listOf(
                            KeySpec(
                                "Inv",
                                if (inverse) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                if (inverse) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                key = "INV"
                            ),
                            KeySpec("e", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface),
                            KeySpec(if (inverse) "eˣ" else "ln", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, key = "ln"),
                            KeySpec(if (inverse) "10ˣ" else "log", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, key = "log")
                        ),
                        onPress = { k ->
                            if (k == "INV") inverse = !inverse else press(k)
                        }
                    )
                }
                KeyRow(
                    listOf(
                        KeySpec("AC", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer),
                        KeySpec("( )", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, key = "()"),
                        KeySpec("%", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface),
                        KeySpec("÷", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
                    ),
                    onPress = ::press
                )
                KeyRow(
                    listOf(
                        KeySpec("7", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("8", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("9", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("×", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
                    ),
                    onPress = ::press
                )
                KeyRow(
                    listOf(
                        KeySpec("4", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("5", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("6", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("−", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
                    ),
                    onPress = ::press
                )
                KeyRow(
                    listOf(
                        KeySpec("1", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("2", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("3", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("+", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
                    ),
                    onPress = ::press
                )
                KeyRow(
                    listOf(
                        KeySpec("0", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec(".", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
                        KeySpec("⌫", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface, isBackspace = true),
                        KeySpec("=", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    ),
                    onPress = ::press
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private data class KeySpec(
    val label: String,
    val background: Color,
    val foreground: Color,
    val key: String = label,
    val isBackspace: Boolean = false
)

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.KeyRow(
    keys: List<KeySpec>,
    onPress: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        keys.forEach { spec ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(spec.background)
                    .clickable { onPress(spec.key) }
                    .testTag("calc_key_${spec.key}")
            ) {
                if (spec.isBackspace) {
                    Icon(
                        imageVector = Icons.Filled.Backspace,
                        contentDescription = "Delete",
                        tint = spec.foreground
                    )
                } else {
                    Text(
                        text = spec.label,
                        color = spec.foreground,
                        fontSize = if (spec.label.length > 3) 20.sp else 26.sp,
                        fontWeight = FontWeight.Normal
                    )
                }
            }
        }
    }
}
