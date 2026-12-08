package com.nerfherder.walkthor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow

/** Settings' Search: the setting picked, for its section to open and its row to come into view. */
object SettingsSearch {
    /** The row to bring into view and put the controller on (its section's row clears it). */
    val target = MutableStateFlow<SettingsIndex.Entry?>(null)
    /** The section to open for it. */
    val open = MutableStateFlow<SettingsSection?>(null)

    fun go(e: SettingsIndex.Entry) {
        target.value = e
        open.value = e.section
    }

    /** Settings whose name (first) or description or group has [q] in it. */
    fun find(q: String): List<SettingsIndex.Entry> {
        val t = q.trim()
        if (t.isEmpty()) return emptyList()
        val all = SettingsIndex.all
        val byName = all.filter { it.title.contains(t, ignoreCase = true) }
        val rest = all.filter { it !in byName && ((it.subtitle?.contains(t, true) == true) || (it.group?.contains(t, true) == true)) }
        return byName + rest
    }
}

/** Settings' Search tab: a box to type in, and every matching setting with where it lives. */
@Composable
fun ColumnScope.SettingsSearchPanel() {
    var q by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    val accent = frontAccent()
    BasicTextField(
        q, { q = it },
        singleLine = true,
        textStyle = TextStyle(color = BookColors.Text, fontSize = 16.sp),
        cursorBrush = SolidColor(accent),
        modifier = Modifier.fillMaxWidth()
            .onFocusChanged { typing = it.isFocused }
            .border(2.dp, if (typing) accent else BookColors.Hairline, RoundedCornerShape(50))
            .background(BookColors.Surface, RoundedCornerShape(50))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        decorationBox = { inner ->
            if (q.isEmpty()) Text("Search settings", color = BookColors.TextMuted, fontSize = 16.sp)
            inner()
        },
    )
    val found = remember(q) { SettingsSearch.find(q) }
    Text(
        when {
            q.isBlank() -> "Type a few letters of a setting’s name, like rumble or underclock."
            found.isEmpty() -> "No settings match “${q.trim()}”."
            found.size == 1 -> "1 setting"
            else -> "${found.size} settings"
        },
        color = BookColors.TextMuted, fontSize = 12.sp,
        modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 8.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        found.forEach { e -> SearchResult(e, q.trim(), accent) }
    }
}

@Composable
private fun SearchResult(e: SettingsIndex.Entry, q: String, accent: Color) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .border(2.dp, if (focused) accent else Color.Transparent, RoundedCornerShape(11.dp))
            .background(BookColors.Surface, RoundedCornerShape(11.dp))
            .clickable { SettingsSearch.go(e) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            listOfNotNull(e.section.label, e.group).joinToString(" · ").uppercase(),
            color = BookColors.TextMuted, fontSize = 10.sp, letterSpacing = 1.sp, maxLines = 1,
        )
        // Its name, with the letters you typed in your colour.
        val title = buildAnnotatedString {
            val i = e.title.indexOf(q, ignoreCase = true)
            if (i < 0 || q.isEmpty()) append(e.title) else {
                append(e.title.substring(0, i))
                withStyle(SpanStyle(color = accent)) { append(e.title.substring(i, i + q.length)) }
                append(e.title.substring(i + q.length))
            }
        }
        Text(title, color = BookColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        e.subtitle?.let { Text(it, color = BookColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
    }
}
