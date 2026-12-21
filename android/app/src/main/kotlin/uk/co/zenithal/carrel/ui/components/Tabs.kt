package uk.co.zenithal.carrel.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import uk.co.zenithal.carrel.ui.theme.Carrel

/** The website's underlined tabs: each option with its label. They scroll sideways when they don't fit. */
@Composable
fun <T> Tabs(options: List<Pair<T, String>>, selected: T, onChoose: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = Carrel.colors
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind { drawLine(colors.rule, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx()) }
            .horizontalScroll(rememberScrollState()),
    ) {
        options.forEachIndexed { index, (option, label) ->
            val current = option == selected
            Text(
                label.uppercase(),
                style = Carrel.type.mono.copy(letterSpacing = 0.1.em),
                color = if (current) colors.ink else colors.inkSoft,
                modifier = Modifier
                    .selectable(selected = current, role = Role.Tab) { onChoose(option) }
                    .drawBehind {
                        if (current) drawLine(colors.accent, Offset(0f, size.height - 1.dp.toPx()), Offset(size.width, size.height - 1.dp.toPx()), 2.dp.toPx())
                    }
                    .padding(start = if (index == 0) 0.dp else 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
            )
        }
    }
}
