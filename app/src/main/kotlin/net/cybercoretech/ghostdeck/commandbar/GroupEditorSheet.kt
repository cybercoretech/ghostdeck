package net.cybercoretech.ghostdeck.commandbar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.model.PurposeGroups
import net.cybercoretech.ghostdeck.model.SmartGroups
import net.cybercoretech.ghostdeck.search.AppGroup
import net.cybercoretech.ghostdeck.search.Grouper
import net.cybercoretech.ghostdeck.search.GroupKind
import net.cybercoretech.ghostdeck.search.GroupRule
import net.cybercoretech.ghostdeck.search.GroupRules
import net.cybercoretech.ghostdeck.search.RuleParseException
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

private val MIN_ROW = 48.dp

/** A centred opaque Terminal Ghost sheet over the bar; a tap outside or Back dismisses it. */
@Composable
private fun Sheet(tag: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler { onDismiss() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.padding(24.dp).fillMaxWidth().testTag(tag)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            // Opaque, like Why this?: bar rows must not read through the text.
            alpha = 1f,
        ) { Column(Modifier.padding(vertical = 12.dp), content = content) }
    }
}

@Composable
private fun Title(text: String) {
    val tokens = LocalTokens.current
    Text(
        text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
        color = tokens.text, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 18.sp,
    )
}

@Composable
private fun SheetRow(label: String, tag: String, danger: Boolean = false, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    Text(
        label,
        Modifier.fillMaxWidth().heightIn(min = MIN_ROW).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag),
        color = if (danger) tokens.error else tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 15.sp,
    )
}

/**
 * A group header's long-press menu (design §5.10): Rename, Move up/down and Put on home for purpose and rule groups;
 * Edit rule and Delete (asked once, here) for rule groups; only Put on home for usage groups.
 */
@Composable
fun GroupHeaderMenu(
    group: AppGroup,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onPutOnHome: () -> Unit,
    onEditRule: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirming by remember(group.id) { mutableStateOf(false) }
    Sheet("group-menu", onDismiss) {
        if (confirming) {
            Title("Delete ${group.name}?")
            SheetRow("Delete", "group-menu-delete-confirm", danger = true) { onDelete() }
            SheetRow("Cancel", "group-menu-delete-cancel") { confirming = false }
        } else {
            Title(group.name)
            if (group.kind != GroupKind.USAGE) {
                SheetRow("Rename", "group-menu-rename", onClick = onRename)
                SheetRow("Move up", "group-menu-up") { onMove(-1) }
                SheetRow("Move down", "group-menu-down") { onMove(1) }
            }
            SheetRow("Put on home", "group-menu-home", onClick = onPutOnHome)
            if (group.kind == GroupKind.RULE) {
                SheetRow("Edit rule", "group-menu-edit", onClick = onEditRule)
                SheetRow("Delete", "group-menu-delete", danger = true) { confirming = true }
            }
        }
    }
}

/** Where "Move to group…" can send an app: every purpose group (empty ones too) and every rule group, by (id, name). */
internal fun moveTargets(choices: SmartGroups, current: String): List<Pair<String, String>> =
    (choices.rules.map { it.id to (choices.overrides[it.id]?.name ?: it.name) } +
        PurposeGroups.IDS.map { it to (choices.overrides[it]?.name ?: Grouper.defaultName(it)) })
        .filter { it.first != current }

/** "Move to group…": every purpose and rule group except the one the app is in. */
@Composable
fun GroupPickerSheet(targets: List<Pair<String, String>>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    Sheet("group-picker", onDismiss) {
        Title("Move to group")
        targets.forEach { (id, name) -> SheetRow(name, "group-pick-$id") { onPick(id) } }
    }
}

/** "matches 3 apps", or the parse error and where it is. */
private sealed interface Preview {
    data class Count(val n: Int) : Preview
    data class Error(val message: String, val position: Int) : Preview
}

/**
 * New group, rename or rule edit. [initialRule] null means a rename only (purpose groups have no rule). The rule line
 * shows the live match count or the error with a caret under its position; Save waits for a name and a valid rule.
 */
@Composable
fun GroupEditorSheet(
    title: String,
    initialName: String,
    initialRule: String?,
    count: (GroupRule) -> Int,
    onSave: (name: String, rule: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalTokens.current
    var name by remember { mutableStateOf(initialName) }
    var rule by remember { mutableStateOf(initialRule.orEmpty()) }
    // A blank rule says nothing yet (an "empty rule" error before any typing reads as a scolding); Save still waits.
    val preview: Preview? = if (initialRule == null || rule.isBlank()) null else remember(rule) {
        GroupRules.parse(rule).fold(
            onSuccess = { Preview.Count(count(it)) },
            onFailure = { e ->
                val err = (e as? RuleParseException)?.error
                Preview.Error(err?.message ?: e.message.orEmpty(), err?.position ?: 0)
            },
        )
    }
    val canSave = name.isNotBlank() && preview !is Preview.Error && (initialRule == null || rule.isNotBlank())
    Sheet("group-editor", onDismiss) {
        Title(title)
        Field(name, { name = it }, "Group name", "group-editor-name", GhostdeckFonts.ui)
        if (initialRule != null) {
            Field(rule, { rule = it }, "purpose=social OR label~/bank/i", "group-editor-rule", GhostdeckFonts.mono)
            Column(Modifier.padding(horizontal = 16.dp).testTag("group-editor-preview").semantics(mergeDescendants = true) {}) {
                when (preview) {
                    is Preview.Count -> Text(
                        "matches ${preview.n} ${if (preview.n == 1) "app" else "apps"}",
                        color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp,
                    )
                    is Preview.Error -> {
                        Text(rule, color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp, softWrap = false)
                        Text(" ".repeat(preview.position) + "^", color = tokens.error, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp, softWrap = false)
                        Text(preview.message, color = tokens.error, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp)
                    }
                    null -> Unit
                }
            }
        }
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp), horizontalArrangement = Arrangement.End,
        ) {
            Text(
                "Cancel",
                Modifier.heightIn(min = MIN_ROW).clickable(onClick = onDismiss).padding(horizontal = 16.dp, vertical = 12.dp).testTag("group-editor-cancel"),
                color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 15.sp,
            )
            Text(
                "Save",
                Modifier.heightIn(min = MIN_ROW)
                    .clickable(enabled = canSave) { onSave(name.trim(), if (initialRule == null) null else rule.trim()) }
                    .semantics { if (!canSave) disabled() }
                    .padding(horizontal = 16.dp, vertical = 12.dp).testTag("group-editor-save"),
                color = if (canSave) tokens.accent else tokens.muted, fontFamily = GhostdeckFonts.ui, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
            )
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, tag: String, font: FontFamily) {
    val tokens = LocalTokens.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag(tag),
        textStyle = TextStyle(color = tokens.text, fontFamily = font, fontSize = 15.sp),
        singleLine = true,
        cursorBrush = SolidColor(tokens.accent),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = MIN_ROW).background(tokens.ground.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(hint, color = tokens.muted, fontFamily = font, fontSize = 15.sp)
                inner()
            }
        },
    )
}
