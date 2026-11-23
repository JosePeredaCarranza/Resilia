package com.resilia.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController

@Composable
internal fun rememberFormKeyboard(): FormKeyboard {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return remember(focus, keyboard) { FormKeyboard(focus, keyboard) }
}

internal class FormKeyboard(private val focus: FocusManager, private val keyboard: SoftwareKeyboardController?) {
    private var surface: LayoutCoordinates? = null
    private var focusedField: Field? = null

    fun dismiss() {
        focus.clearFocus()
        keyboard?.hide()
    }

    fun outsideTaps(): Modifier = Modifier
        .onGloballyPositioned { surface = it }
        .pointerInput(this) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val field = focusedField ?: return@awaitEachGesture
                val parent = surface?.takeIf { it.isAttached } ?: return@awaitEachGesture
                val input = field.coordinates?.takeIf { it.isAttached }
                if (input != null && parent.localBoundingBoxOf(input).contains(down.position)) return@awaitEachGesture

                // Observe the tap without consuming the event used by buttons or scroll containers.
                do {
                    val change = awaitPointerEvent(PointerEventPass.Final).changes.singleOrNull()
                        ?: return@awaitEachGesture
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        return@awaitEachGesture
                    }
                } while (change.pressed)

                if (focusedField === field && parent.isAttached) dismiss()
            }
        }

    @Composable
    fun field(): Modifier {
        val field = remember(this) { Field() }
        return Modifier.onGloballyPositioned { field.coordinates = it }
            .onFocusChanged {
                if (it.hasFocus) focusedField = field
                else if (focusedField === field) focusedField = null
            }
    }

    private class Field(var coordinates: LayoutCoordinates? = null)
}
