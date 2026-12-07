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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ConsoleSurface
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonFail
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPass
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IceText
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TealPrimary

@Composable
fun ConsoleScreen(
    state: AutoMindUiState,
    onExecuteCommand: (String) -> Unit,
    onClearConsole: () -> Unit,
    modifier: Modifier = Modifier
) {
    var commandText by remember { mutableStateOf("pytest") }
    val target = state.activeAssignment.targetFile

    val quickCommands = remember(state.activeAssignment.id) {
        buildList {
            add("pytest")
            add("python $target")
            add("ast-inspect")
            add("import os")
            when (state.activeAssignment.id) {
                "wordcount" -> {
                    add("""count_words("hello   world\nfrom automind")""")
                    add("""word_frequencies("Hello, hello! World.")""")
                }
                "log_metrics" -> add("""tag_histogram("WARN, warn! Error.")""")
                "pipeline_synth" -> add("""normalized_unique_words("Beta! alpha, ALPHA.")""")
                "automind_planner" -> add("should_continue(5, 5, False)")
                "calc_parser" -> add("safe_divide(10, 0)")
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Command Input Card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SlateSurface,
            border = BorderStroke(1.dp, HairlineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Terminal, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                        Text("Executable Sandbox · ${state.activeAssignment.title}", style = MaterialTheme.typography.titleSmall, color = IceText)
                    }
                    if (state.consoleEntries.isNotEmpty()) {
                        IconButton(onClick = onClearConsole, modifier = Modifier.testTag("clear_console_button")) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear console", tint = MutedSteel)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickCommands.forEach { preset ->
                        AssistChip(
                            onClick = {
                                commandText = preset
                                onExecuteCommand(preset)
                            },
                            label = { Text(preset, style = MaterialTheme.typography.labelSmall, color = IceText) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = ConsoleSurface),
                            border = BorderStroke(1.dp, HairlineBorder)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = commandText,
                        onValueChange = { commandText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = IceText),
                        placeholder = { Text("Enter pytest, python file.py, or Python expr", style = MaterialTheme.typography.bodySmall, color = MutedSteel) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealPrimary,
                            unfocusedBorderColor = HairlineBorder,
                            focusedContainerColor = ObsidianBg,
                            unfocusedContainerColor = ObsidianBg,
                            cursorColor = TealPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("console_input")
                    )
                    Button(
                        onClick = { onExecuteCommand(commandText) },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary, contentColor = ObsidianBg),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("console_execute_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Execute command", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // Output Stream
        if (state.consoleEntries.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SlateSurface,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Terminal, contentDescription = null, tint = MutedSteel, modifier = Modifier.size(32.dp))
                    Text("No commands executed yet", style = MaterialTheme.typography.titleSmall, color = IceText)
                    Text(
                        text = "Tap a quick command above or evaluate any Python expression against the live ${state.activeAssignment.title} workspace.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSteel
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.consoleEntries, key = { it.id }) { entry ->
                    ConsoleOutputCard(entry)
                }
            }
        }
    }
}

@Composable
private fun ConsoleOutputCard(entry: ConsoleEntry) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsidianBg, RoundedCornerShape(12.dp))
            .border(
                1.dp,
                if (entry.success) EmeraldPass.copy(alpha = 0.4f) else CrimsonFail.copy(alpha = 0.45f),
                RoundedCornerShape(12.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$ ${entry.command}",
                style = MaterialTheme.typography.bodySmall,
                color = TealPrimary,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            StatusPill(
                text = if (entry.success) "EXIT 0 · ${entry.durationMs}ms" else "EXIT 1 · ${entry.durationMs}ms",
                bg = if (entry.success) EmeraldContainer else CrimsonContainer,
                fg = if (entry.success) EmeraldPass else CrimsonFail
            )
        }
        if (entry.stdout.isNotBlank()) {
            Text(
                text = entry.stdout.trimEnd(),
                style = MaterialTheme.typography.bodySmall,
                color = IceText
            )
        }
        if (entry.stderr.isNotBlank()) {
            Text(
                text = entry.stderr.trimEnd(),
                style = MaterialTheme.typography.bodySmall,
                color = CrimsonFail
            )
        }
    }
}
