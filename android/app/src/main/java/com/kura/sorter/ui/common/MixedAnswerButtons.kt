@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.kuraBucketColor
import com.kura.sorter.ui.theme.kuraBucketIcon
import com.kura.sorter.ui.theme.kuraBucketShape
import com.kura.sorter.ui.variants.TopTwoScores
import com.kura.sorter.ui.variants.TriageAction
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.formatTopTwoShort
import com.kura.sorter.ui.variants.newCollectionName
import com.kura.sorter.ui.variants.resolveTriageActions
import kotlin.math.roundToInt

@Composable
fun MixedAnswerButtons(
    item: IndexedImage,
    targetBuckets: List<TargetBucket>,
    bucketNames: Map<String, String>,
    onMove: (String) -> Unit,
    onTrash: () -> Unit,
    onSkip: (() -> Unit)? = null,
    showTrash: Boolean = true,
    compact: Boolean = false,
    onDarkScrim: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val palette = LocalKuraColors.current
    val validBucketKeys = remember(targetBuckets) { targetBuckets.map { it.key }.toSet() }
    val topTwo = remember(item.topTags, item.predClass, item.confidence) { extractTopTwo(item) }
    val (action1, action2) = remember(item, validBucketKeys) { resolveTriageActions(item, validBucketKeys) }

    val pct1 = (topTwo.firstProb * 100f).roundToInt().takeIf { it > 0 }
    val pct2 = if (topTwo.secondKey != null && matchesActionKey(action2, topTwo.secondKey)) {
        (topTwo.secondProb * 100f).roundToInt().takeIf { it > 0 }
    } else null

    val usedBucketKeys = remember(action1, action2) {
        buildSet {
            if (action1 is TriageAction.Move) add(action1.bucketKey)
            if (action2 is TriageAction.Move) add(action2.bucketKey)
        }
    }
    val remainingBuckets = remember(targetBuckets, usedBucketKeys) {
        targetBuckets.filterNot { it.key in usedBucketKeys }
    }
    val trashInTopTwo = action1 == TriageAction.Trash || action2 == TriageAction.Trash
    val bigHeight = if (compact) 52.dp else 58.dp
    val padSize = if (compact) 38.dp else 44.dp
    val labelTint = if (onDarkScrim) Color.White.copy(alpha = 0.86f) else MaterialTheme.colorScheme.onSurfaceVariant

    fun fire(action: TriageAction) {
        when (action) {
            is TriageAction.Move -> {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onMove(action.bucketKey)
            }
            TriageAction.Trash -> {
                haptics.performHapticFeedback(HapticFeedbackType.Reject)
                onTrash()
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BigBucketAnswerButton(
                action = action1,
                bucketNames = bucketNames,
                percent = pct1,
                emphasized = true,
                isNewCollection = action1 is TriageAction.Move && action1.bucketKey !in validBucketKeys,
                onDarkScrim = onDarkScrim,
                height = bigHeight,
                onClick = { fire(action1) },
                modifier = Modifier.weight(1f)
            )
            BigBucketAnswerButton(
                action = action2,
                bucketNames = bucketNames,
                percent = pct2,
                emphasized = false,
                isNewCollection = action2 is TriageAction.Move && action2.bucketKey !in validBucketKeys,
                onDarkScrim = onDarkScrim,
                height = bigHeight,
                onClick = { fire(action2) },
                modifier = Modifier.weight(1f)
            )
        }

        val hasPads = remainingBuckets.isNotEmpty() || (showTrash && !trashInTopTwo) || onSkip != null
        if (hasPads) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                items(remainingBuckets, key = { it.key }) { bucket ->
                    SmallBucketPad(
                        label = bucket.displayName,
                        icon = kuraBucketIcon(bucket.key),
                        color = kuraBucketColor(bucket.key),
                        contentColor = palette.onBucket,
                        shape = kuraBucketShape(bucket.key),
                        padSize = padSize,
                        labelColor = labelTint,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onMove(bucket.key)
                        }
                    )
                }
                if (showTrash && !trashInTopTwo) {
                    item(key = "__trash__") {
                        SmallBucketPad(
                            label = "Trash",
                            icon = Icons.Rounded.DeleteOutline,
                            color = palette.trash,
                            contentColor = palette.onBucket,
                            shape = kuraBucketShape("trash"),
                            padSize = padSize,
                            labelColor = labelTint,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.Reject)
                                onTrash()
                            }
                        )
                    }
                }
                if (onSkip != null) {
                    item(key = "__skip__") {
                        SmallBucketPad(
                            label = "Later",
                            icon = Icons.Rounded.Schedule,
                            color = if (onDarkScrim) Color.White.copy(alpha = 0.20f) else MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = if (onDarkScrim) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            padSize = padSize,
                            labelColor = labelTint,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSkip()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BigBucketAnswerButton(
    action: TriageAction,
    bucketNames: Map<String, String>,
    percent: Int?,
    emphasized: Boolean,
    isNewCollection: Boolean,
    onDarkScrim: Boolean,
    height: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalKuraColors.current
    val key = when (action) {
        is TriageAction.Move -> action.bucketKey
        TriageAction.Trash -> "trash"
    }
    val label = when (action) {
        is TriageAction.Move -> bucketNames[action.bucketKey] ?: newCollectionName(action.bucketKey) ?: action.bucketKey.replaceFirstChar { it.uppercase() }
        TriageAction.Trash -> "Trash"
    }
    val bucketColor = if (action == TriageAction.Trash) palette.trash else kuraBucketColor(key)
    val shape = RoundedCornerShape(26.dp)
    val bg = if (emphasized) {
        bucketColor
    } else {
        bucketColor.copy(alpha = if (onDarkScrim) 0.28f else 0.18f)
    }
    val fg = when {
        emphasized -> palette.onBucket
        onDarkScrim -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val badgeBg = if (emphasized) palette.onBucket.copy(alpha = 0.16f) else bucketColor
    val badgeFg = palette.onBucket

    Surface(
        color = bg,
        contentColor = fg,
        shape = shape,
        modifier = modifier
            .height(height)
            .clip(shape)
            .then(
                if (emphasized) Modifier else Modifier.border(1.5.dp, bucketColor.copy(alpha = 0.72f), shape)
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .background(badgeBg, kuraBucketShape(key))
            ) {
                Icon(
                    imageVector = kuraBucketIcon(key),
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val detail = listOfNotNull(percent?.let { "$it%" }, if (isNewCollection) "new collection" else null)
                if (detail.isNotEmpty()) {
                    Text(
                        text = detail.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = fg.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallBucketPad(
    label: String,
    icon: ImageVector,
    color: Color,
    contentColor: Color,
    shape: Shape,
    padSize: androidx.compose.ui.unit.Dp,
    labelColor: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .width(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(padSize)
                .background(color, shape)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(19.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun TopTwoTagStrip(
    topTwo: TopTwoScores,
    bucketNames: Map<String, String>,
    onScrim: Boolean = false,
    modifier: Modifier = Modifier
) {
    val firstColor = kuraBucketColor(topTwo.firstKey)
    val secondColor = topTwo.secondKey?.let { kuraBucketColor(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val textColor = if (onScrim) Color.White else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = formatTopTwoShort(topTwo, bucketNames),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = textColor,
            maxLines = 1
        )
        Row(
            modifier = Modifier.width(68.dp).height(5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val w1 = topTwo.firstProb.coerceAtLeast(0.05f)
            Box(
                modifier = Modifier
                    .weight(w1)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(firstColor)
            )
            if (topTwo.secondKey != null && topTwo.secondProb > 0f) {
                Box(
                    modifier = Modifier
                        .weight(topTwo.secondProb.coerceAtLeast(0.05f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(secondColor)
                )
            }
        }
    }
}

private fun matchesActionKey(action: TriageAction, classKey: String): Boolean = when (action) {
    is TriageAction.Move -> action.bucketKey == classKey
    TriageAction.Trash -> classKey == "memes" || classKey == "others" || classKey == "trash"
}
