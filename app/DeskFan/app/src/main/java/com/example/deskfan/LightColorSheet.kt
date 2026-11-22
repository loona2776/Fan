package com.example.deskfan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godaddy.android.colorpicker.ClassicColorPicker
import com.godaddy.android.colorpicker.HsvColor
import kotlinx.coroutines.launch

/**
 * Панель выбора цвета подсветки: квадрат (насыщенность и яркость) + полоса оттенка.
 * [initial] и [onColorChange] — RGB без альфы (0xRRGGBB).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LightColorSheet(
    initial: Int,
    onColorChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val c = AppTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var hsv by remember { mutableStateOf(HsvColor.from(Color(0xFF000000.toInt() or initial))) }
    val current = hsv.toColor()
    val rgb = current.toArgb() and 0xFFFFFF

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        contentColor = c.ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text("Подсветка", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.ink)

            ClassicColorPicker(
                color = hsv,
                showAlphaBar = false,
                modifier = Modifier.fillMaxWidth().height(260.dp),
                onColorChanged = { new ->
                    hsv = new
                    onColorChange(new.toColor().toArgb() and 0xFFFFFF)
                }
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .background(current, CircleShape)
                        .border(1.dp, c.line, CircleShape)
                )
                Column {
                    Text("#%06X".format(rgb), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink)
                    Text("Цвет подсветки", fontSize = 14.sp, color = c.muted)
                }
            }

            Button(
                onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.sel, contentColor = c.onSel)
            ) { Text("Готово", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
