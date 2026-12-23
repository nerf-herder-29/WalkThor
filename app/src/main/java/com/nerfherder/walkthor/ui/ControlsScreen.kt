package com.nerfherder.walkthor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.SwipeGestureService
import com.nerfherder.walkthor.controls.ControlPrefs
import com.nerfherder.walkthor.controls.ControllerInput
import com.nerfherder.walkthor.controls.FaceStyle
import com.nerfherder.walkthor.controls.ThorPad
import com.nerfherder.walkthor.controls.buttonLabel
import com.nerfherder.walkthor.controls.keyName
import com.nerfherder.walkthor.data.LaunchedGame
import kotlin.math.min

private val Line = Color.White.copy(alpha = 0.55f)
private val ButtonDark = Color(0xFF000000)

/**
 * Face Buttons: the four face buttons, labelled the way the game's system labels them (shapes for
 * PlayStation, letters for Xbox and Nintendo), each at the same spot as the Thor button that
 * presses it. With Show presses on, the one you press lights up.
 */
@Composable
fun ControlsScreen(
    game: LaunchedGame?,
    onBack: () -> Unit,
    /** The game's tab bar, in place of this screen's own header. */
    topBar: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val inspection = androidx.compose.ui.platform.LocalInspectionMode.current
    var style by remember(game?.player, game?.file) { mutableStateOf(ControlPrefs.faceStyle(context, game?.player, game?.file)) }
    // Presses are always shown here, once you've agreed to the explanation (asked on first open).
    var agreed by remember { mutableStateOf(ControlPrefs.keysConsent(context)) }
    val showPresses = agreed
    var watchProblem by remember { mutableStateOf<String?>(null) }
    val pressed by ControllerInput.pressed.collectAsState()
    val last by ControllerInput.last.collectAsState()
    // Watch presses only while this screen is open with the option on; the screen stays bright
    // then, since you're looking at it while you play.
    val holder = remember { Any() }
    LaunchedEffect(showPresses) {
        AutoDim.wake()
        if (showPresses) {
            ControllerInput.hold(holder, true)
            AutoDim.holdBright(holder, true)
            // (In screenshots there's no accessibility service; don't show its warning there.)
            val ok = if (inspection) true else SwipeGestureService.instance?.get()?.setKeyWatch(true)
            watchProblem = when (ok) {
                null -> "Button presses need Accessibility access switched on (Settings → General)."
                false -> "Switch WalkThor off and on in Android's Accessibility settings to let it see button presses."
                else -> null
            }
        } else {
            AutoDim.holdBright(holder, false)
            if (!ControllerInput.hold(holder, false)) SwipeGestureService.instance?.get()?.setKeyWatch(false)
            watchProblem = null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            AutoDim.holdBright(holder, false)
            if (!ControllerInput.hold(holder, false)) SwipeGestureService.instance?.get()?.setKeyWatch(false)
        }
    }

    val accent = frontAccent()
    val muted = Color(0xFF8A847A)
    Box(Modifier.fillMaxSize().background(backdropOr(Color.Black))) {
        Column(Modifier.fillMaxSize()) {
            if (topBar != null) topBar()
            else Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = BookColors.Text)
                }
                Text("Buttons", style = EyebrowStyle, modifier = Modifier.weight(1f))
            }
            val layout = remember { mutableStateOf(com.nerfherder.walkthor.DeviceModes.layout(context)) }
            LaunchedEffect(Unit) {
                while (true) { kotlinx.coroutines.delay(1_000); layout.value = com.nerfherder.walkthor.DeviceModes.layout(context) }
            }
            val codes = remember(layout.value) { ThorPad.FACE_ORDER.associateWith { ControlPrefs.faceCode(context, it) } }
            // Left: which system's labels, and the last button pressed. Right: the four face
            // buttons, each at the spot of the Thor button that presses it.
            ScaledToFit(620f, 470f, Modifier.weight(1f).fillMaxWidth()) {
                Row(Modifier.fillMaxSize().padding(start = 30.dp, end = 30.dp, top = 18.dp, bottom = 24.dp)) {
                    Column(Modifier.weight(0.5f).fillMaxHeight()) {
                        DrawerHeading("This game\u2019s buttons")
                        // The three ways games label the buttons, on one line.
                        Row(Modifier.padding(top = 10.dp).fillMaxWidth().offset(x = (-9).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FaceStyle.entries.filter { it != FaceStyle.THOR }.forEach { s ->
                                WordChip(s.title.replace("A at ", "A "), s == style, fontSize = 15) {
                                    style = s
                                    ControlPrefs.setFaceStyle(context, game?.player, s)
                                }
                            }
                        }
                        Text(
                            "What each button on the Thor is in this game, so the prompts on screen make sense. " +
                                if (showPresses) "Press one and it lights up." else "Switch on Light up button presses in Settings (General) to see the ones you press.",
                            color = muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 20.dp),
                        )
                        Box(Modifier.padding(vertical = 22.dp).fillMaxWidth().height(1.dp).background(Color(0xFF1E1C21)))
                        if (watchProblem != null) Text(watchProblem!!, color = Color(0xFFE0675A), fontSize = 13.sp)
                        else if (showPresses) {
                            DrawerHeading("Last pressed")
                            val l = last
                            Text(
                                l?.let { buttonLabel(it) } ?: "\u2014",
                                color = BookColors.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp),
                            )
                            if (l != null) Text("sent as ${keyName(l)}", color = muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    Box(Modifier.padding(horizontal = 26.dp).width(1.dp).fillMaxHeight().background(Color(0xFF1E1C21)))
                    Box(Modifier.weight(0.5f).fillMaxHeight()) {
                        FaceDiagram(style, codes, pressed, null, accent = accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .height(32.dp)
            .background(if (on) BookColors.ButtonFill else Color.Transparent, RoundedCornerShape(16.dp))
            .border(1.dp, if (on) BookColors.ButtonEdge else BookColors.Hairline, RoundedCornerShape(16.dp))
            .clickable { onChange(!on) }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (on) BookColors.Text else BookColors.TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * The four face buttons in a diamond, as large as fits. Each position shows the system's label,
 * lights when the Thor button at that position is held, and names that Thor button underneath.
 */
@Composable
internal fun FaceDiagram(style: FaceStyle, faceCodes: Map<String, Int>, pressed: Set<Int>, asking: String?, accent: Color? = null) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        // A square diamond, as large as fits.
        val unit = min(size.width, size.height) / 3.4f
        val r = unit * 0.6f
        val center = Offset(size.width / 2f, size.height / 2f)
        val spots = mapOf(
            "top" to Offset(0f, -unit), "right" to Offset(unit, 0f),
            "bottom" to Offset(0f, unit), "left" to Offset(-unit, 0f),
        )
        ThorPad.FACE_ORDER.forEachIndexed { i, pos ->
            val c = center + spots.getValue(pos)
            val code = faceCodes[pos]
            val down = code != null && code in pressed
            // With [accent]: thin outlines, and the one held rings in your colour; otherwise it fills white.
            val lit = down && accent == null
            drawCircle(if (lit) Color.White else ButtonDark, r, c)
            if (accent != null) drawCircle(if (down) accent else Color(0xFF4A474E), r, c, style = Stroke((if (down) 2.5 else 1.5).dp.toPx()))
            else drawCircle(Line, r, c, style = Stroke(2.dp.toPx()))
            val ink = if (lit) Color.Black else Color.White
            val label = style.labels?.get(i) ?: code?.let { buttonLabel(it) } ?: "?"
            // Which Thor button this is, unless the label already says it: small, inside the
            // button under its label, so it looks the same at any size and never overlaps.
            val thor = code?.let { buttonLabel(it) }?.takeIf { style != FaceStyle.THOR && !it.equals(label, ignoreCase = true) }
            val lc = if (thor != null) Offset(c.x, c.y - r * 0.14f) else c
            when (label) {
                "triangle", "circle", "cross", "square" -> drawSymbol(label, lc, r * (if (thor != null) 0.38f else 0.46f), ink)
                else -> {
                    val t = measurer.measure(label, TextStyle(fontFamily = AppFont.family, color = ink, fontSize = (r * (if (thor != null) 0.7f else 0.85f)).toSp(), fontWeight = FontWeight.SemiBold))
                    drawText(t, topLeft = Offset(lc.x - t.size.width / 2f, lc.y - t.size.height / 2f))
                }
            }
            if (thor != null) {
                val t = measurer.measure("Thor $thor", TextStyle(fontFamily = AppFont.family, color = if (lit) Color.Black.copy(alpha = 0.7f) else BookColors.TextMuted, fontSize = (r * 0.2f).toSp(), fontWeight = FontWeight.SemiBold))
                drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y + r * 0.5f - t.size.height / 2f))
            }
            if (pos == asking) drawCircle(Color.White, r * 1.18f, c, style = Stroke(3.dp.toPx()))
        }
    }
}

/** Plain outline shapes for the PlayStation-style buttons (no colours). */
private fun DrawScope.drawSymbol(kind: String, c: Offset, s: Float, color: Color) {
    val w = s * 0.2f
    when (kind) {
        "triangle" -> {
            val p = Path().apply {
                moveTo(c.x, c.y - s * 0.95f)
                lineTo(c.x + s * 0.95f, c.y + s * 0.7f)
                lineTo(c.x - s * 0.95f, c.y + s * 0.7f)
                close()
            }
            drawPath(p, color, style = Stroke(w))
        }
        "circle" -> drawCircle(color, s * 0.85f, c, style = Stroke(w))
        "cross" -> {
            val d = s * 0.75f
            drawLine(color, Offset(c.x - d, c.y - d), Offset(c.x + d, c.y + d), w, StrokeCap.Round)
            drawLine(color, Offset(c.x + d, c.y - d), Offset(c.x - d, c.y + d), w, StrokeCap.Round)
        }
        "square" -> {
            val d = s * 0.75f
            drawRect(color, Offset(c.x - d, c.y - d), Size(d * 2, d * 2), style = Stroke(w))
        }
    }
}
