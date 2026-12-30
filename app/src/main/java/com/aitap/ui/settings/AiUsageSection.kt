package com.aitap.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aitap.R
import com.aitap.ai.usage.AiUsageBucket
import com.aitap.ai.usage.AiUsageStats
import com.aitap.ai.usage.AiUsageTracker
import com.aitap.ui.theme.expressive.BadgePill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Sezione "Utilizzo AI" delle impostazioni: mostra lo stato dei motori
 * (Gemini Nano, BYOK) e le statistiche d'uso persistenti
 * (chiamate totali, di oggi, successi, durata media, ultimo utilizzo e
 * ripartizione per motore/attività).
 */
@Composable
fun AiUsageSection(
    stats: AiUsageStats,
    geminiAvailable: Boolean?,
    geminiDetail: String? = null,
    localModelAvailable: Boolean? = null,
    localModelDetail: String? = null,
    byokAvailable: Boolean?,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Column {
                Text(
                    text = stringResource(R.string.settings_section_ai_usage),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = stringResource(R.string.ai_usage_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // --- Stato dei modelli ------------------------------------------------
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.ai_usage_status_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                EngineStatusRow(
                    icon = Icons.Default.Memory,
                    name = stringResource(R.string.ai_usage_engine_gemini),
                    statusText = when (geminiAvailable) {
                        true -> stringResource(R.string.ai_usage_status_available)
                        false -> stringResource(R.string.ai_usage_status_unavailable)
                        null -> stringResource(R.string.ai_usage_status_checking)
                    },
                    active = geminiAvailable == true,
                    detail = geminiDetail
                )
                EngineStatusRow(
                    icon = Icons.Default.Memory,
                    name = stringResource(R.string.ai_usage_engine_local_model),
                    statusText = when (localModelAvailable) {
                        true -> stringResource(R.string.ai_usage_status_available)
                        false -> stringResource(R.string.ai_usage_status_not_configured)
                        null -> stringResource(R.string.ai_usage_status_checking)
                    },
                    active = localModelAvailable == true,
                    detail = localModelDetail
                )
                EngineStatusRow(
                    icon = Icons.Default.Cloud,
                    name = stringResource(R.string.ai_usage_engine_byok),
                    statusText = when (byokAvailable) {
                        true -> stringResource(R.string.ai_usage_status_configured)
                        false -> stringResource(R.string.ai_usage_status_not_configured)
                        null -> stringResource(R.string.ai_usage_status_checking)
                    },
                    active = byokAvailable == true
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // --- Statistiche d'uso ------------------------------------------------
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.ai_usage_usage_title),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (stats.wasUsed) {
                        BadgePill(
                            text = "${stats.totalCalls}",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UsageMetricTile(
                        icon = Icons.Default.AutoAwesome,
                        label = stringResource(R.string.ai_usage_total_calls),
                        value = stats.totalCalls.toString(),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    UsageMetricTile(
                        icon = Icons.Default.Today,
                        label = stringResource(R.string.ai_usage_today),
                        value = stats.todayCalls.toString(),
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UsageMetricTile(
                        icon = Icons.Default.AutoAwesome,
                        label = stringResource(R.string.ai_usage_successes),
                        value = stats.successes.toString(),
                        subtitle = "${(stats.successRate * 100).toInt()}%",
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    UsageMetricTile(
                        icon = Icons.Default.Refresh,
                        label = stringResource(R.string.ai_usage_avg_duration),
                        value = formatDuration(stats.averageDurationMs),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.ai_usage_last_used),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (stats.lastUsedAt > 0L) {
                            val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALIAN)
                                .format(Date(stats.lastUsedAt))
                            "$date · ${stats.lastEngine ?: "—"}"
                        } else {
                            stringResource(R.string.ai_usage_never_used)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (stats.byEngine.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.ai_usage_by_engine),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    stats.byEngine.entries
                        .sortedByDescending { it.value.calls }
                        .forEach { (engine, bucket) ->
                            UsageBreakdownRow(
                                name = engine,
                                bucket = bucket,
                                total = stats.totalCalls,
                                color = engineColor(engine)
                            )
                        }
                }

                if (stats.byFeature.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.ai_usage_by_feature),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    stats.byFeature.entries
                        .sortedByDescending { it.value.calls }
                        .forEach { (feature, bucket) ->
                            UsageBreakdownRow(
                                name = feature,
                                bucket = bucket,
                                total = stats.totalCalls,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                }

                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onReset,
                    enabled = stats.totalCalls > 0,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.ai_usage_reset))
                }
            }
        }
    }
}

@Composable
private fun EngineStatusRow(
    icon: ImageVector,
    name: String,
    statusText: String,
    active: Boolean,
    detail: String? = null
) {
    val statusColor = if (active) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            BadgePill(text = statusText, color = statusColor)
        }
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 30.dp, top = 2.dp)
            )
        }
    }
}

@Composable
private fun UsageMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = color.copy(alpha = 0.10f),
        contentColor = color
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UsageBreakdownRow(
    name: String,
    bucket: AiUsageBucket,
    total: Int,
    color: Color
) {
    val fraction = if (total > 0) {
        (bucket.calls.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${bucket.calls} · ${(fraction * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
    }
}

@Composable
private fun engineColor(engine: String): Color = when (engine) {
    AiUsageTracker.ENGINE_GEMINI_NANO -> MaterialTheme.colorScheme.primary
    AiUsageTracker.ENGINE_LOCAL_MODEL -> MaterialTheme.colorScheme.secondary
    AiUsageTracker.ENGINE_BYOK -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.primary
}

private fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "—"
    return if (ms < 1000L) {
        "$ms ms"
    } else {
        String.format(Locale.ITALIAN, "%.1f s", ms / 1000f)
    }
}
