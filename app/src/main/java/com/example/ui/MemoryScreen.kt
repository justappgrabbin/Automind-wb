package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ExecutionRunEntity
import com.example.data.LearnedSolutionEntity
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
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.VioletMemory

@Composable
fun MemoryScreen(
    solutions: List<LearnedSolutionEntity>,
    runs: List<ExecutionRunEntity>,
    onDeleteSolution: (Long) -> Unit,
    onClearAllSolutions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalReuses = solutions.sumOf { it.timesReused }
    val verifiedRuns = runs.count { it.verified }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // KPI Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile("Learned Rules", "${solutions.size}", VioletMemory, Modifier.weight(1f))
                MetricTile("Total Reuses", "$totalReuses", TealPrimary, Modifier.weight(1f))
                MetricTile("Verified Runs", "$verifiedRuns/${runs.size}", EmeraldPass, Modifier.weight(1f))
            }
        }

        // Learned Solutions Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Psychology, contentDescription = null, tint = VioletMemory, modifier = Modifier.size(20.dp))
                    Text("Retained Solutions (Learn)", style = MaterialTheme.typography.titleMedium, color = IceText)
                }
                if (solutions.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearAllSolutions,
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("clear_memory_button")
                    ) {
                        Text("Reset Memory", style = MaterialTheme.typography.labelSmall, color = MutedSteel)
                    }
                }
            }
        }

        if (solutions.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Knowledge base is empty", style = MaterialTheme.typography.titleSmall, color = IceText)
                        Text(
                            text = "Run the repair loop on wordcount.py or another broken assignment. Every verified repair is stored here and automatically reused on future runs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSteel
                        )
                    }
                }
            }
        } else {
            items(solutions, key = { it.id }) { rule ->
                LearnedRuleCard(rule = rule, onDelete = { onDeleteSolution(rule.id) })
            }
        }

        // Verified Delivery Audit History
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.History, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(20.dp))
                Text("Delivery Audit History", style = MaterialTheme.typography.titleMedium, color = IceText)
            }
        }

        if (runs.isEmpty()) {
            item {
                Text(
                    text = "No completed repair loops recorded yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSteel
                )
            }
        } else {
            items(runs, key = { it.id }) { run ->
                RunHistoryCard(run)
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, accent: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(SlateSurface, RoundedCornerShape(12.dp))
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = value, style = MaterialTheme.typography.headlineSmall, color = accent, fontWeight = FontWeight.Bold)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MutedSteel)
    }
}

@Composable
private fun LearnedRuleCard(rule: LearnedSolutionEntity, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, VioletMemory.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    StatusPill(text = rule.category, bg = VioletContainer, fg = VioletMemory)
                    StatusPill(text = "REUSED ${rule.timesReused}x", bg = EmeraldContainer, fg = EmeraldPass)
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete learned rule", tint = MutedSteel, modifier = Modifier.size(18.dp))
                }
            }
            Text(text = rule.title, style = MaterialTheme.typography.titleSmall, color = IceText)
            Text(
                text = "match: ${rule.patternRegex}\napply: ${rule.replacementCode}${rule.requiredImport?.let { "\nimport: $it" } ?: ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MutedSteel,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianBg, RoundedCornerShape(8.dp))
                    .padding(8.dp)
            )
            Text(
                text = "Verified on ${rule.verifiedOnAssignment} · sig: ${rule.faultSignature}",
                style = MaterialTheme.typography.labelSmall,
                color = MutedSteel
            )
        }
    }
}

@Composable
private fun RunHistoryCard(run: ExecutionRunEntity) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ConsoleSurface, RoundedCornerShape(12.dp))
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (run.verified) Icons.Filled.CheckCircle else Icons.Filled.Error,
            contentDescription = if (run.verified) "Verified" else "Blocked",
            tint = if (run.verified) EmeraldPass else CrimsonFail,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(run.assignmentTitle, style = MaterialTheme.typography.titleSmall, color = IceText)
            Text(run.summary, style = MaterialTheme.typography.bodySmall, color = MutedSteel)
        }
        StatusPill(
            text = "${run.testsPassed}/${run.testsTotal}",
            bg = if (run.verified) EmeraldContainer else CrimsonContainer,
            fg = if (run.verified) EmeraldPass else CrimsonFail
        )
    }
}
