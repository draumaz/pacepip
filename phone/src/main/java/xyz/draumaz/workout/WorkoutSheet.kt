@file:OptIn(ExperimentalMaterial3Api::class)
package xyz.draumaz.workout

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp

@Composable
internal fun WorkoutSheet(
    fromNotification: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val state = rememberBottomSheetState(
        if (fromNotification) SheetValue.Expanded else SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val corners = RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp)
    val surface = MaterialTheme.colorScheme.surface
    if (!fromNotification) {
        ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, shape = corners,
            containerColor = surface, content = content)
        return
    }

    // Material positions the expanded sheet at maxHeight - sheetHeight. In a
    // wrap-content window gravity already does this, so undo just the base offset.
    // The remaining offset is Material's drag or predictive-back animation.
    BottomSheet(
        modifier = Modifier.layout { measurable, constraints ->
            val sheet = measurable.measure(constraints)
            layout(sheet.width, sheet.height) {
                sheet.place(0, sheet.height - constraints.maxHeight)
            }
        },
        state = state,
        onDismissRequest = onDismiss,
        shape = corners,
        containerColor = surface,
        content = content
    )
}
