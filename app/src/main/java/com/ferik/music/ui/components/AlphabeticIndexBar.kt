package com.ferik.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Preferred height of one letter cell; shrinks when the bar's container is shorter. */
private val NaturalLetterHeight = 14.dp

/**
 * Slideable A–Z bar pinned to the right edge of a list. Dragging (or
 * tapping) a letter reports the first list index for that letter via
 * [onLetterSelected]; letters with no entries report nothing (but stay
 * visible). The bar overlays the list — hosts should pad list content on
 * the right.
 *
 * All 27 letters always fit: each cell is at most [NaturalLetterHeight] and
 * shrinks (with its font) when the container is shorter, e.g. the Albums
 * tab where the coverflow takes the top half. The gesture target is the
 * drawn letter column itself, so a touch's fraction of its height is
 * exactly the letter under the finger.
 */
@Composable
fun AlphabeticIndexBar(
    indexMap: Map<String, Int>,
    onLetterSelected: (listIndex: Int, letter: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember { mutableStateOf<String?>(null) }
    val letters = AlphabeticalIndex.letters

    fun selectAt(fraction: Float) {
        val letterIndex = (fraction * letters.size).toInt().coerceIn(0, letters.lastIndex)
        val letter = letters[letterIndex]
        selected = letter
        AlphabeticalIndex.indexForLetter(indexMap, letter)?.let { onLetterSelected(it, letter) }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(30.dp),
        contentAlignment = Alignment.Center,
    ) {
        val fitted = maxHeight / letters.size
        val cellHeight = if (fitted < NaturalLetterHeight) fitted else NaturalLetterHeight
        val fontSize = with(LocalDensity.current) {
            val fit = (cellHeight * 0.75f).toSp()
            if (fit < 10.sp) fit else 10.sp
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(30.dp)
                .height(cellHeight * letters.size)
                .semantics { contentDescription = "Alphabetical index" }
                .pointerInput(Unit) {
                    detectTapGestures { offset -> selectAt(offset.y / size.height) }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset -> selectAt(offset.y / size.height) },
                    ) { change, _ -> selectAt(change.position.y / size.height) }
                },
        ) {
            letters.forEach { letter ->
                val isSelected = letter == selected
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(cellHeight)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else androidx.compose.ui.graphics.Color.Transparent
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = letter,
                        fontSize = fontSize,
                        lineHeight = fontSize,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (letter in indexMap) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}
