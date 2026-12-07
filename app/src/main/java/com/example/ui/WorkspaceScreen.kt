package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ConsoleSurface
import com.example.ui.theme.EmeraldPass
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IceText
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TealContainer
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.VioletMemory

private enum class WorkspaceViewMode(val label: String) {
    CODE("Code"),
    DIFF("Diff"),
    AST("AST Graph")
}

@Composable
fun WorkspaceScreen(
    state: AutoMindUiState,
    onSelectFile: (String) -> Unit,
    onDraftChange: (String) -> Unit,
    onSaveFile: () -> Unit,
    onInjectFault: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableStateOf(WorkspaceViewMode.CODE) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // File tabs + Mode switcher
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.workspaceFiles.keys.forEach { fileName ->
                        val selected = fileName == state.selectedFileName
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectFile(fileName) },
                            label = { Text(fileName, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealContainer,
                                selectedLabelColor = TealPrimary,
                                containerColor = SlateSurface,
                                labelColor = MutedSteel
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = TealPrimary
                            ),
                            modifier = Modifier.testTag("file_tab_$fileName")
                        )
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    WorkspaceViewMode.entries.forEachIndexed { idx, vm ->
                        SegmentedButton(
                            selected = mode == vm,
                            onClick = { mode = vm },
                            shape = SegmentedButtonDefaults.itemShape(idx, WorkspaceViewMode.entries.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = TealContainer,
                                activeContentColor = TealPrimary,
                                inactiveContainerColor = SlateSurface,
                                inactiveContentColor = MutedSteel,
                                activeBorderColor = TealPrimary,
                                inactiveBorderColor = HairlineBorder
                            ),
                            icon = {
                                Icon(
                                    imageVector = when (vm) {
                                        WorkspaceViewMode.CODE -> Icons.Filled.Code
                                        WorkspaceViewMode.DIFF -> Icons.Filled.Difference
                                        WorkspaceViewMode.AST -> Icons.Filled.Hub
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        ) {
                            Text(vm.label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        when (mode) {
            WorkspaceViewMode.CODE -> {
                item {
                    SectionCard(
                        title = "${state.selectedFileName}${if (state.hasUnsavedChanges) " • modified" else ""}",
                        trailing = {
                            Button(
                                onClick = onSaveFile,
                                enabled = state.hasUnsavedChanges,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TealPrimary,
                                    contentColor = ObsidianBg,
                                    disabledContainerColor = ConsoleSurface,
                                    disabledContentColor = MutedSteel
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("save_file_button")
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    ) {
                        val lines = state.editorDraft.lines()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ObsidianBg, RoundedCornerShape(10.dp))
                                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            // Line number gutter
                            Column(
                                modifier = Modifier.padding(end = 10.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                lines.indices.forEach { idx ->
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MutedSteel.copy(alpha = 0.55f)
                                    )
                                }
                            }
                            BasicTextField(
                                value = state.editorDraft,
                                onValueChange = onDraftChange,
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = IceText),
                                cursorBrush = SolidColor(TealPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 240.dp)
                                    .testTag("code_editor_field")
                            )
                        }
                    }
                }

                // Fault Injection Lab (lets user break code and test autonomous repair!)
                item {
                    SectionCard(title = "Fault Injection Lab (Stress-Test Autonomous Repair)") {
                        Text(
                            text = "Inject a real bug into ${state.activeAssignment.targetFile} on disk, then switch to Loop to watch AutoMind diagnose and repair it without an LLM.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSteel
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FaultChip("Drop Colon (:)", "missing_colon", onInjectFault)
                            FaultChip("Break .split()", "break_split", onInjectFault)
                            FaultChip("Invert Operator", "invert_op", onInjectFault)
                        }
                    }
                }
            }

            WorkspaceViewMode.DIFF -> {
                item {
                    SectionCard(title = "Baseline vs Current (${state.activeAssignment.targetFile})") {
                        val hasChanges = state.baselineDiff.any { it.prefix != ' ' }
                        if (!hasChanges) {
                            Text(
                                text = "No modifications relative to the broken baseline yet. Run the repair loop or edit the file to inspect live diffs.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MutedSteel
                            )
                        } else {
                            DiffBlock(lines = state.baselineDiff)
                        }
                    }
                }
            }

            WorkspaceViewMode.AST -> {
                item {
                    val understanding = state.understanding
                    SectionCard(title = "AST Understanding & Dependency Graph") {
                        if (understanding == null) {
                            Text("Parsing workspace AST...", style = MaterialTheme.typography.bodyMedium, color = MutedSteel)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Module Imports", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                                understanding.imports.forEach { (file, imps) ->
                                    Text(
                                        text = "$file -> ${if (imps.isEmpty()) "(no imports)" else imps.joinToString(" | ")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = IceText
                                    )
                                }

                                Spacer(Modifier.height(4.dp))
                                Text("Parsed Functions & Call Edges", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                                understanding.functions.forEach { fn ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(ConsoleSurface, RoundedCornerShape(10.dp))
                                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "def ${fn.name}(${fn.params.joinToString(", ")})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (fn.name.startsWith("test_")) VioletMemory else EmeraldPass,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "${fn.fileName}:${fn.line}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MutedSteel
                                            )
                                        }
                                        if (fn.calls.isNotEmpty()) {
                                            Text(
                                                text = "calls: ${fn.calls.joinToString(", ")}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MutedSteel
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Text("Inferred Functional Requirements", style = MaterialTheme.typography.labelLarge, color = VioletMemory)
                                understanding.inferredRequirements.forEach { req ->
                                    Text(
                                        text = "• $req",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = IceText,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(VioletContainer.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                            .padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FaultChip(label: String, faultKey: String, onInjectFault: (String) -> Unit) {
    AssistChip(
        onClick = { onInjectFault(faultKey) },
        leadingIcon = {
            Icon(
                Icons.Filled.BugReport,
                contentDescription = null,
                tint = AmberWarn,
                modifier = Modifier.size(16.dp)
            )
        },
        label = { Text(label, style = MaterialTheme.typography.labelMedium, color = IceText) },
        colors = AssistChipDefaults.assistChipColors(containerColor = AmberContainer.copy(alpha = 0.6f)),
        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
        modifier = Modifier.testTag("inject_fault_$faultKey")
    )
}
