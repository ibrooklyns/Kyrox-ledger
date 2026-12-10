package com.kyrox.ledger

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------------------------
// Form kit: the pieces every add / edit sheet is built from (account editor, group sheet).
//
// A form is a Cancel / title header, one or more grouped cards made of rows separated by hairline
// dividers, and one pinned action at the bottom that says why it is disabled. Keeping the pieces
// here means every sheet looks and behaves the same, and a style change is made once.
// Haptics and screen-reader semantics live inside the pieces, so no sheet has to remember them.
// ---------------------------------------------------------------------------------------------

val FormCardShape = RoundedCornerShape(24.dp)

/** Cancel on the left, the title centred. */
@Composable
fun SheetHeader(title: String, onCancel: () -> Unit) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(48.dp)
    ) {
        Text(
            "Cancel", color = p.sub, fontSize = 16.sp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .pressable(Role.Button) { haptic(Haptic.TICK); onCancel() }
                .padding(vertical = 12.dp, horizontal = 2.dp)
        )
        Text(
            title,
            color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.Center)
                .semantics { heading() }
        )
    }
}

/** The action pinned under the scrolling form. While it is disabled, [hint] says why. */
@Composable
fun PinnedAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    hint: String? = null,
    hintIsError: Boolean = false
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 6.dp, bottom = 20.dp)
    ) {
        if (hint != null) {
            Text(
                hint, color = if (hintIsError) p.red else p.sub, fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )
        }
        FilledButton(
            text = text,
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            height = 52.dp
        )
    }
}

@Composable
fun CardDivider() {
    val p = LocalPalette.current
    Box(
        Modifier
            .padding(start = 16.dp)
            .fillMaxWidth()
            .height(0.5.dp)
            .background(p.sep)
    )
}

/** A row that opens something: label, optional leading icon, current value and a chevron. */
@Composable
fun TapRow(
    label: String,
    value: String,
    chevronRotation: Float,
    onClick: () -> Unit,
    leading: @Composable (() -> Unit)? = null,
    extra: @Composable (() -> Unit)? = null
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .pressable(Role.Button) { haptic(Haptic.SELECT); onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Text(label, color = p.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        extra?.invoke()
        if (value.isNotEmpty()) {
            Text(
                value, color = p.sub, fontSize = 15.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 170.dp)
                    .padding(start = 8.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        ChevronGlyph(p.faint, 12.dp, chevronRotation)
    }
}

/**
 * A form row with the label on the left and the text on the right (no box, no Done pill). The
 * keyboard key is Next, or Done on the last field, and the row scrolls into view above the keyboard.
 *
 * With [maxLength] the field stops at the limit (typing or pasting past it is refused with an error
 * buzz) and shows a live "n/max" counter while it has focus. Label and text are read together by
 * TalkBack.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RowField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    last: Boolean = false,
    maxLength: Int? = null
) {
    val p = LocalPalette.current
    val focusManager = LocalFocusManager.current
    val haptic = rememberHaptic()
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, imeBottom) {
        if (focused) {
            delay(120)
            requester.bringIntoView()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .bringIntoViewRequester(requester)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = p.text, fontSize = 15.sp, modifier = Modifier.width(84.dp))
        if (maxLength != null && focused) {
            Text(
                "${value.length}/$maxLength",
                color = if (value.length >= maxLength) p.red else p.faint,
                fontSize = 12.sp
            )
        }
        BasicTextField(
            value = value,
            onValueChange = { v ->
                if (maxLength == null || v.length <= maxLength || v.length <= value.length) {
                    onChange(v)
                } else {
                    haptic(Haptic.ERROR)
                }
            },
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = AppFont, color = p.text, fontSize = 15.sp, textAlign = TextAlign.End,
                lineHeight = AppLineHeight, lineHeightStyle = AppLineHeightStyle
            ),
            cursorBrush = SolidColor(p.text),
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                capitalization = capitalization,
                imeAction = if (last) ImeAction.Done else ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { haptic(Haptic.TICK); focusManager.moveFocus(FocusDirection.Down) },
                onDone = { haptic(Haptic.CONFIRM); focusManager.clearFocus() }
            ),
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = p.faint, fontSize = 15.sp, textAlign = TextAlign.End)
                    }
                    inner()
                }
            }
        )
    }
}

/** A free-text area that fills the width of its card, for longer notes such as a description. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteRow(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    minLines: Int = 3,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences
) {
    val p = LocalPalette.current
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, imeBottom) {
        if (focused) {
            delay(120)
            requester.bringIntoView()
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            minLines = minLines,
            maxLines = 10,
            textStyle = TextStyle(fontFamily = AppFont, color = p.text, fontSize = 15.sp, lineHeight = AppLineHeight, lineHeightStyle = AppLineHeightStyle),
            cursorBrush = SolidColor(p.text),
            keyboardOptions = KeyboardOptions(
                capitalization = capitalization,
                imeAction = ImeAction.Default
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth()) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = p.faint, fontSize = 15.sp)
                    }
                    inner()
                }
            }
        )
    }
}
