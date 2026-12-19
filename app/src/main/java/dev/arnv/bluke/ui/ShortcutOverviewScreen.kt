package dev.arnv.bluke.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.arnv.bluke.R
import dev.arnv.bluke.keyboard.KeyboardScheme
import dev.arnv.bluke.keyboard.KeyboardShortcuts
import dev.arnv.bluke.keyboard.ShortcutCategory
import dev.arnv.bluke.keyboard.TargetHostOs

/** Read-only shortcut list for the current keyboard scheme and target host. */
@Composable
fun ShortcutOverviewPage(
    keyboardScheme: KeyboardScheme?,
    targetHostOs: TargetHostOs?,
    autoTranslate: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val groups = remember(keyboardScheme, targetHostOs, autoTranslate) {
        KeyboardShortcuts.overviewGroups(keyboardScheme, targetHostOs, autoTranslate)
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = context.getString(
                R.string.ui_shortcut_overview_summary,
                keyboardScheme?.displayName ?: "—",
                targetHostOs?.displayName ?: context.getString(R.string.ui_not_selected_short),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        groups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = categoryTitle(context, group.category),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                group.rows.forEachIndexed { index, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.combo,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            row.translatedCombo?.let { translated ->
                                Text(
                                    text = "→ $translated",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Text(
                            text = row.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (index != group.rows.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun categoryTitle(context: android.content.Context, category: ShortcutCategory): String =
    when (category) {
        ShortcutCategory.TEXT_EDITING -> context.getString(R.string.shortcut_cat_text_editing)
        ShortcutCategory.NAVIGATION -> context.getString(R.string.shortcut_cat_navigation)
        ShortcutCategory.WINDOW_SYSTEM -> context.getString(R.string.shortcut_cat_window_system)
        ShortcutCategory.BROWSER -> context.getString(R.string.shortcut_cat_browser)
        ShortcutCategory.SCREENSHOT -> context.getString(R.string.shortcut_cat_screenshot)
        ShortcutCategory.INPUT_METHOD -> context.getString(R.string.shortcut_cat_input_method)
    }
