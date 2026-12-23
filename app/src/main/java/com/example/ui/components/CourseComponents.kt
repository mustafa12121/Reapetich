package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.Course
import com.example.model.Enrollment
import com.example.model.EnrollmentMode
import com.example.ui.theme.PureWhite
import java.util.Locale

@DrawableRes
fun courseCoverRes(coverKey: String): Int = when (coverKey) {
    "speed", "cloud" -> R.drawable.img_course_speed_1796884128893
    "accuracy", "security" -> R.drawable.img_course_accuracy_1796884127634
    else -> R.drawable.img_course_homerow_1796884127669
}

/** Cover model for Coil: cover image URL/URI when set, else bundled artwork. */
fun courseCoverModel(course: Course): Any =
    course.coverUrl.trim().ifBlank { courseCoverRes(course.coverKey) }

@Composable
fun localizedLevelLabel(level: String): String = when (level.lowercase(Locale.ROOT)) {
    "beginner" -> stringResource(R.string.level_beginner)
    "intermediate" -> stringResource(R.string.level_intermediate)
    "advanced" -> stringResource(R.string.level_advanced)
    else -> level
}

@Composable
fun localizedCategoryLabel(category: String): String = when (category.lowercase(Locale.ROOT)) {
    "general" -> stringResource(R.string.category_general)
    "typing", "touch typing" -> stringResource(R.string.topic_typing)
    "computer basics" -> stringResource(R.string.category_computer_basics)
    "programming" -> stringResource(R.string.category_programming)
    "office", "office skills" -> stringResource(R.string.category_office)
    "security" -> stringResource(R.string.category_security)
    "networks", "networking" -> stringResource(R.string.category_networks)
    else -> category
}

@Composable
fun localizedCoverLabel(coverKey: String): String = when (coverKey.lowercase(Locale.ROOT)) {
    "homerow" -> stringResource(R.string.cover_homerow)
    "speed" -> stringResource(R.string.cover_speed)
    "accuracy" -> stringResource(R.string.cover_accuracy)
    "compose" -> stringResource(R.string.cover_compose)
    "security" -> stringResource(R.string.cover_security)
    "cloud" -> stringResource(R.string.cover_cloud)
    else -> coverKey
}

@Composable
fun formatDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    val secs = safe % 60
    return if (hrs > 0) {
        stringResource(R.string.duration_hm, hrs, mins)
    } else if (mins > 0) {
        stringResource(R.string.duration_ms, mins, secs)
    } else {
        stringResource(R.string.duration_s, secs)
    }
}

/** SDG price like the reference app: 29000 -> "29 ألف ج.س" / "29K SDG". */
@Composable
fun formatPriceSdg(amountSdg: Long): String {
    val safe = amountSdg.coerceAtLeast(0L)
    return when {
        safe == 0L -> stringResource(R.string.price_free)
        safe >= 1000L && safe % 1000L == 0L ->
            stringResource(R.string.price_sdg_thousands, safe / 1000L)
        else -> stringResource(R.string.price_sdg, safe)
    }
}

/**
 * Course price with discount (Mustafa 22 Dec 2026): when the course has a
 * discount, the ORIGINAL price is shown crossed out (muted, strikethrough)
 * with the NEW discounted price under it (bold, primary). No discount or
 * free course: single price as before. priceSdg is the original price;
 * discountedPriceSdg is what checkout charges.
 */
@Composable
fun CoursePriceText(
    course: Course,
    modifier: Modifier = Modifier,
    newPriceStyle: TextStyle = MaterialTheme.typography.titleMedium,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
) {
    Column(modifier = modifier, horizontalAlignment = horizontalAlignment) {
        if (!course.isFree && course.safeDiscountPercent > 0L && course.priceSdg > 0L) {
            Text(
                text = formatPriceSdg(course.priceSdg),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textDecoration = TextDecoration.LineThrough,
            )
        }
        Text(
            text = formatPriceSdg(course.discountedPriceSdg),
            style = newPriceStyle,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
fun formatPriceUsd(amountUsdCents: Long): String =
    stringResource(R.string.price_usd, amountUsdCents.coerceAtLeast(0L) / 100.0)

@Composable
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return stringResource(R.string.storage_zero_mb)
    val mb = bytes / (1024.0 * 1024.0)
    return stringResource(R.string.storage_mb, mb)
}

@Composable
fun CourseBadgeChip(
    label: String,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Verified,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1
            )
        }
    }
}

@Composable
fun OfflinePlaybackNoticeCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.OfflinePin,
                contentDescription = stringResource(R.string.cd_offline_practice),
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.offline_notice_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.offline_notice_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun CourseCatalogCard(
    course: Course,
    enrollment: Enrollment?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenTrainer: ((String) -> Unit)? = null,
) {
    val localizedCategory = localizedCategoryLabel(course.category)
    val localizedLevel = localizedLevelLabel(course.level)
    val durationLabel = formatDuration(course.totalDurationSec)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("course_card_${course.id}")
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            ) {
                AsyncImage(
                    model = courseCoverModel(course),
                    contentDescription = course.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f)
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .align(Alignment.TopStart),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                        ) {
                            Text(
                                text = localizedCategory,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (course.safeDiscountPercent > 0L) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.96f)
                            ) {
                                Text(
                                    text = stringResource(R.string.badge_discount, course.safeDiscountPercent),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (course.parsedEnrollmentMode == EnrollmentMode.APPROVAL) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.96f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = stringResource(R.string.badge_approval_required),
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.badge_approval_required),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                        if (course.drmProtected) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Verified,
                                        contentDescription = stringResource(R.string.cd_guided_course),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.badge_guided),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = null,
                        tint = PureWhite.copy(alpha = 0.95f),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (course.totalDurationSec > 0L) {
                            stringResource(
                                R.string.course_meta_summary,
                                course.lectureCount,
                                durationLabel,
                                localizedLevel
                            )
                        } else {
                            stringResource(
                                R.string.course_meta_no_duration,
                                course.lectureCount,
                                localizedLevel
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite.copy(alpha = 0.95f)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = course.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = course.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.course_coach_by, course.instructorName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = if (onOpenTrainer != null && course.instructorId.isNotBlank()) {
                            Modifier
                                .testTag("course_trainer_${course.id}")
                                .clickable { onOpenTrainer(course.instructorId) }
                                .padding(vertical = 4.dp)
                        } else {
                            Modifier
                        }
                    )
                    if (enrollment != null) {
                        Text(
                            text = stringResource(R.string.course_percent_complete, enrollment.progressPercent),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
                if (enrollment != null) {
                    LinearProgressIndicator(
                        progress = { (enrollment.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (course.totalDurationSec > 0L) {
                            stringResource(
                                R.string.course_meta_summary,
                                course.lectureCount,
                                durationLabel,
                                localizedLevel
                            )
                        } else {
                            stringResource(
                                R.string.course_meta_no_duration,
                                course.lectureCount,
                                localizedLevel
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Enrolled-student count, visible to everyone
                    // (including 0 so new courses show it too).
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("course_students_${course.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.People,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.course_students_count,
                                course.studentsCount.coerceAtLeast(0L)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.Start) {
                    if (!course.isFree && course.safeDiscountPercent > 0L && course.priceSdg > 0L) {
                        Text(
                            text = formatPriceSdg(course.priceSdg),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough,
                            modifier = Modifier.padding(start = 14.dp, bottom = 2.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (course.isFree) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    ) {
                        Text(
                            text = formatPriceSdg(course.discountedPriceSdg),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (course.isFree) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
