package com.kyrox.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Settings row icons. Mostly Phosphor "Regular" (MIT, phosphoricons.com), with the About row from
// Ionicons "Outline" (MIT, ionic.io/ionicons); both share a ~1.5px line weight on a 24px grid so they read as
// one set. The artwork is plain SVG path data, drawn in a single colour (pass the row's tint).

/** One SVG element: a filled outline, or a stroked line of [width] viewBox units. */
class Part(val d: String, val stroke: Boolean = false, val width: Float = 0f, val alpha: Float = 1f)

enum class SettingsIconKind(val viewport: Float, val parts: List<Part>) {
    /** Appearance: Phosphor palette */
    Appearance(256f, listOf(
            Part("M200.77,53.89A103.27,103.27,0,0,0,128,24h-1.07A104,104,0,0,0,24,128c0,43,26.58,79.06,69.36,94.17A32,32,0,0,0,136,192a16,16,0,0,1,16-16h46.21a31.81,31.81,0,0,0,31.2-24.88,104.43,104.43,0,0,0,2.59-24A103.28,103.28,0,0,0,200.77,53.89Zm13,93.71A15.89,15.89,0,0,1,198.21,160H152a32,32,0,0,0-32,32,16,16,0,0,1-21.31,15.07C62.49,194.3,40,164,40,128a88,88,0,0,1,87.09-88h.9a88.35,88.35,0,0,1,88,87.25A88.86,88.86,0,0,1,213.81,147.6ZM140,76a12,12,0,1,1-12-12A12,12,0,0,1,140,76ZM96,100A12,12,0,1,1,84,88,12,12,0,0,1,96,100Zm0,56a12,12,0,1,1-12-12A12,12,0,0,1,96,156Zm88-56a12,12,0,1,1-12-12A12,12,0,0,1,184,100Z")
    )),
    /** Tracking window: Phosphor timer */
    Tracking(256f, listOf(
            Part("M128,40a96,96,0,1,0,96,96A96.11,96.11,0,0,0,128,40Zm0,176a80,80,0,1,1,80-80A80.09,80.09,0,0,1,128,216ZM173.66,90.34a8,8,0,0,1,0,11.32l-40,40a8,8,0,0,1-11.32-11.32l40-40A8,8,0,0,1,173.66,90.34ZM96,16a8,8,0,0,1,8-8h48a8,8,0,0,1,0,16H104A8,8,0,0,1,96,16Z")
    )),
    /** AI logos: Phosphor sparkle */
    Sparkle(256f, listOf(
            Part("M197.58,129.06,146,110l-19-51.62a15.92,15.92,0,0,0-29.88,0L78,110l-51.62,19a15.92,15.92,0,0,0,0,29.88L78,178l19,51.62a15.92,15.92,0,0,0,29.88,0L146,178l51.62-19a15.92,15.92,0,0,0,0-29.88ZM137,164.22a8,8,0,0,0-4.74,4.74L112,223.85,91.78,169A8,8,0,0,0,87,164.22L32.15,144,87,123.78A8,8,0,0,0,91.78,119L112,64.15,132.22,119a8,8,0,0,0,4.74,4.74L191.85,144ZM144,40a8,8,0,0,1,8-8h16V16a8,8,0,0,1,16,0V32h16a8,8,0,0,1,0,16H184V64a8,8,0,0,1-16,0V48H152A8,8,0,0,1,144,40ZM248,88a8,8,0,0,1-8,8h-8v8a8,8,0,0,1-16,0V96h-8a8,8,0,0,1,0-16h8V72a8,8,0,0,1,16,0v8h8A8,8,0,0,1,248,88Z")
    )),
    /** Notifications & feedback: Phosphor bell */
    Notifications(256f, listOf(
            Part("M221.8,175.94C216.25,166.38,208,139.33,208,104a80,80,0,1,0-160,0c0,35.34-8.26,62.38-13.81,71.94A16,16,0,0,0,48,200H88.81a40,40,0,0,0,78.38,0H208a16,16,0,0,0,13.8-24.06ZM128,216a24,24,0,0,1-22.62-16h45.24A24,24,0,0,1,128,216ZM48,184c7.7-13.24,16-43.92,16-80a64,64,0,1,1,128,0c0,36.05,8.28,66.73,16,80Z")
    )),
    /** Automation: Phosphor lightning */
    Automation(256f, listOf(
            Part("M215.79,118.17a8,8,0,0,0-5-5.66L153.18,90.9l14.66-73.33a8,8,0,0,0-13.69-7l-112,120a8,8,0,0,0,3,13l57.63,21.61L88.16,238.43a8,8,0,0,0,13.69,7l112-120A8,8,0,0,0,215.79,118.17ZM109.37,214l10.47-52.38a8,8,0,0,0-5-9.06L62,132.71l84.62-90.66L136.16,94.43a8,8,0,0,0,5,9.06l52.8,19.8Z")
    )),
    /** Relay: three linked nodes (drawn to match the Permissions outline weight) */
    Relay(24f, listOf(
            Part("M15 5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", stroke = true, width = 1.5f),
            Part("M3 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", stroke = true, width = 1.5f),
            Part("M15 19a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", stroke = true, width = 1.5f),
            Part("M8.7 10.5L15.3 6.5", stroke = true, width = 1.5f),
            Part("M8.7 13.5L15.3 17.5", stroke = true, width = 1.5f)
    )),
    /** Permissions: key (drawn to match the Ionicons outline weight) */
    Permissions(24f, listOf(
            Part("M4 15a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", stroke = true, width = 1.5f),
            Part("M11 12L20 3", stroke = true, width = 1.5f),
            Part("M16.5 6.5L19 9", stroke = true, width = 1.5f),
            Part("M14 9.5L16 11.5", stroke = true, width = 1.5f)
    )),
    /** Data & backup: Google Drive mark, outlined in one colour (drawn to match the Permissions outline weight) */
    Data(24f, listOf(
            Part("M9.7 2.25H14.3L22.9 15.5L19.5 21.45H4.5L1.1 15.5Z", stroke = true, width = 1.5f),
            Part("M9.7 2.25L12 8.5L14.3 2.25", stroke = true, width = 1.5f),
            Part("M8 15.5L12 8.5L16 15.5", stroke = true, width = 1.5f),
            Part("M1.1 15.5H8L4.5 21.45", stroke = true, width = 1.5f),
            Part("M22.9 15.5H16L19.5 21.45", stroke = true, width = 1.5f)
    )),
    /** Privacy list: phone (data stays on device) */
    PrivPhone(24f, listOf(
            Part("M8 2.75h8A1.75 1.75 0 0 1 17.75 4.5v15A1.75 1.75 0 0 1 16 21.25H8A1.75 1.75 0 0 1 6.25 19.5v-15A1.75 1.75 0 0 1 8 2.75z", stroke = true, width = 1.5f),
            Part("M10.5 18h3", stroke = true, width = 1.5f)
    )),
    /** Privacy list: person with a check (optional sign-in) */
    PrivAccount(24f, listOf(
            Part("M5 9a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", stroke = true, width = 1.5f),
            Part("M2.5 20.5c0-3.3 2.9-5.5 6.5-5.5c1.2 0 2.3.2 3.2.7", stroke = true, width = 1.5f),
            Part("M14.5 18.5l2.2 2.2l4.3-4.7", stroke = true, width = 1.5f)
    )),
    /** Privacy list: eye with a slash (no trackers) */
    PrivEyeOff(24f, listOf(
            Part("M2.5 12c2-4 5.3-6.5 9.5-6.5s7.5 2.5 9.5 6.5c-2 4-5.3 6.5-9.5 6.5S4.5 16 2.5 12z", stroke = true, width = 1.5f),
            Part("M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z", stroke = true, width = 1.5f),
            Part("M4 4l16 16", stroke = true, width = 1.5f)
    )),
    /** Privacy list: globe (internet use) */
    PrivGlobe(24f, listOf(
            Part("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", stroke = true, width = 1.5f),
            Part("M3 12h18", stroke = true, width = 1.5f),
            Part("M12 3c2.5 2.6 3.8 5.6 3.8 9s-1.3 6.4-3.8 9c-2.5-2.6-3.8-5.6-3.8-9s1.3-6.4 3.8-9z", stroke = true, width = 1.5f)
    )),
    /** App lock: padlock, drawn to match the Permissions outline weight */
    Lock(24f, listOf(
            Part("M6.5 10.5h11a2 2 0 0 1 2 2v6.5a2 2 0 0 1 -2 2h-11a2 2 0 0 1 -2 -2v-6.5a2 2 0 0 1 2 -2z", stroke = true, width = 1.5f),
            Part("M8 10.5V8a4 4 0 0 1 8 0v2.5", stroke = true, width = 1.5f),
            Part("M12 15v2", stroke = true, width = 1.5f)
    )),
    /** Privacy: Phosphor shield-check */
    Privacy(256f, listOf(
            Part("M208,40H48A16,16,0,0,0,32,56v56c0,52.72,25.52,84.67,46.93,102.19,23.06,18.86,46,25.26,47,25.53a8,8,0,0,0,4.2,0c1-.27,23.91-6.67,47-25.53C198.48,196.67,224,164.72,224,112V56A16,16,0,0,0,208,40Zm0,72c0,37.07-13.66,67.16-40.6,89.42A129.3,129.3,0,0,1,128,223.62a128.25,128.25,0,0,1-38.92-21.81C61.82,179.51,48,149.3,48,112l0-56,160,0ZM82.34,141.66a8,8,0,0,1,11.32-11.32L112,148.69l50.34-50.35a8,8,0,0,1,11.32,11.32l-56,56a8,8,0,0,1-11.32,0Z")
    )),
    /** About: Ionicons information-circle */
    About(512f, listOf(
            Part("M248 64C146.39 64 64 146.39 64 248s82.39 184 184 184 184-82.39 184-184S349.61 64 248 64Z", stroke = true, width = 32f),
            Part("M220 220h32v116", stroke = true, width = 32f),
            Part("M208 340h88", stroke = true, width = 32f),
            Part("M248 130a26 26 0 1 0 26 26 26 26 0 0 0-26-26")
    )),
    /** Nav bar, Accounts tab: Phosphor users */
    NavAccounts(256f, listOf(
            Part("M117.25,157.92a60,60,0,1,0-66.5,0A95.83,95.83,0,0,0,3.53,195.63a8,8,0,1,0,13.4,8.74,80,80,0,0,1,134.14,0,8,8,0,0,0,13.4-8.74A95.83,95.83,0,0,0,117.25,157.92ZM40,108a44,44,0,1,1,44,44A44.05,44.05,0,0,1,40,108Zm210.14,98.7a8,8,0,0,1-11.07-2.33A79.83,79.83,0,0,0,172,168a8,8,0,0,1,0-16,44,44,0,1,0-16.34-84.87,8,8,0,1,1-5.94-14.85,60,60,0,0,1,55.53,105.64,95.83,95.83,0,0,1,47.22,37.71A8,8,0,0,1,250.14,206.7Z")
    )),
    /** Nav bar, Ledger tab: Phosphor book-open */
    NavLedger(256f, listOf(
            Part("M232,48H160a40,40,0,0,0-32,16A40,40,0,0,0,96,48H24a8,8,0,0,0-8,8V200a8,8,0,0,0,8,8H96a24,24,0,0,1,24,24,8,8,0,0,0,16,0,24,24,0,0,1,24-24h72a8,8,0,0,0,8-8V56A8,8,0,0,0,232,48ZM96,192H32V64H96a24,24,0,0,1,24,24V200A39.81,39.81,0,0,0,96,192Zm128,0H160a39.81,39.81,0,0,0-24,8V88a24,24,0,0,1,24-24h64Z")
    )),
    /** Nav bar, Projects tab: timeline, three staggered rounded bars. */
    NavProjects(24f, listOf(
            Part("M5 3.6h7a2 2 0 0 1 0 4H5a2 2 0 0 1 0-4z", stroke = true, width = 1.7f),
            Part("M10 10h9a2 2 0 0 1 0 4h-9a2 2 0 0 1 0-4z", stroke = true, width = 1.7f),
            Part("M7 16.4h7a2 2 0 0 1 0 4H7a2 2 0 0 1 0-4z", stroke = true, width = 1.7f)
    )),
    /** Nav bar, centre Prompt board button: a stack of cards (two faded edges peeking above the front card). */
    NavPrompts(24f, listOf(
            Part("M8.5 3.5h7", stroke = true, width = 1.7f, alpha = 0.4f),
            Part("M6 6h12", stroke = true, width = 1.7f, alpha = 0.7f),
            Part("M6.1 8.5H17.9A2.6 2.6 0 0 1 20.5 11.1V17.9A2.6 2.6 0 0 1 17.9 20.5H6.1A2.6 2.6 0 0 1 3.5 17.9V11.1A2.6 2.6 0 0 1 6.1 8.5z", stroke = true, width = 1.7f),
            Part("M7.5 13h9", stroke = true, width = 1.7f),
            Part("M7.5 16.5h5.5", stroke = true, width = 1.7f)
    )),
    /** Nav bar, Settings tab: Phosphor sliders-horizontal */
    NavSettings(256f, listOf(
            Part("M40,88H73a32,32,0,0,0,62,0h81a8,8,0,0,0,0-16H135a32,32,0,0,0-62,0H40a8,8,0,0,0,0,16Zm64-24A16,16,0,1,1,88,80,16,16,0,0,1,104,64ZM216,168H199a32,32,0,0,0-62,0H40a8,8,0,0,0,0,16h97a32,32,0,0,0,62,0h17a8,8,0,0,0,0-16Zm-48,24a16,16,0,1,1,16-16A16,16,0,0,1,168,192Z")
    )),
    /** Account card, Copy email: Phosphor copy */
    /** Prompt writer button: pencil (same 1.7 line weight as the nav icons) */
    ActionEdit(24f, listOf(
            Part("M4 20h4L18.5 9.5a2.8 2.8 0 0 0 -4 -4L4 16v4z", stroke = true, width = 1.7f),
            Part("M13.5 6.5l4 4", stroke = true, width = 1.7f)
    )),
    ActionCopy(256f, listOf(
            Part("M216,32H88a8,8,0,0,0-8,8V80H40a8,8,0,0,0-8,8V216a8,8,0,0,0,8,8H168a8,8,0,0,0,8-8V176h40a8,8,0,0,0,8-8V40A8,8,0,0,0,216,32ZM160,208H48V96H160Zm48-48H176V88a8,8,0,0,0-8-8H96V48H208Z")
    )),
    /** Account card, Open page: Phosphor arrow-square-out */
    ActionOpen(256f, listOf(
            Part("M224,104a8,8,0,0,1-16,0V59.32l-66.33,66.34a8,8,0,0,1-11.32-11.32L196.68,48H152a8,8,0,0,1,0-16h56a8,8,0,0,1,8,8Zm-40,24a8,8,0,0,0-8,8v72H48V80h72a8,8,0,0,0,0-16H48A16,16,0,0,0,32,80V208a16,16,0,0,0,16,16H176a16,16,0,0,0,16-16V136A8,8,0,0,0,184,128Z")
    )),
    /** Credits: Phosphor code */
    Credits(256f, listOf(
            Part("M69.12,94.15,28.5,128l40.62,33.85a8,8,0,1,1-10.24,12.29l-48-40a8,8,0,0,1,0-12.29l48-40a8,8,0,0,1,10.24,12.3Zm176,27.7-48-40a8,8,0,1,0-10.24,12.3L227.5,128l-40.62,33.85a8,8,0,1,0,10.24,12.29l48-40a8,8,0,0,0,0-12.29ZM162.73,32.48a8,8,0,0,0-10.25,4.79l-64,176a8,8,0,0,0,4.79,10.26A8.14,8.14,0,0,0,96,224a8,8,0,0,0,7.52-5.27l64-176A8,8,0,0,0,162.73,32.48Z")
    ))
}

@Composable
fun SettingsIcon(kind: SettingsIconKind, color: Color, size: Dp = 24.dp) {
    val paths = remember(kind) { kind.parts.map { PathParser().parsePathString(it.d).toPath() } }
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / kind.viewport
        withTransform({ scale(s, s, pivot = Offset.Zero) }) {
            kind.parts.forEachIndexed { i, part ->
                val c = if (part.alpha < 1f) color.copy(alpha = color.alpha * part.alpha) else color
                if (part.stroke) drawPath(paths[i], c, style = Stroke(part.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                else drawPath(paths[i], c)
            }
        }
    }
}
