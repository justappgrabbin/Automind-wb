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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Undo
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
import com.example.agent.LearningLevel
import com.example.data.ExecutionRunEntity
import com.example.data.FailedApproachEntity
import com.example.data.LearnedSolutionEntity
import com.example.data.ProvenanceReceiptEntity
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarn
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
import com.example.ui.theme.TealContainer
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.VioletMemory

@Composable
fun MemoryScreen(
    solutions: List<LearnedSolutionEntity>,
    failedApproaches: List<FailedApproachEntity>,
    receipts: List<ProvenanceReceiptEntity>,
    runs: List<ExecutionRunEntity>,
    onDeleteSolution: (Long) -> Unit,
    onClearAllSolutions: () -> Unit,
    onRevertReceipt: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val totalReuses = solutions.sumOf { it.timesReused }
    val maxLevel = solutions.maxOfOrNull { it.learningLevel } ?: 0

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
                MetricTile("Max Level", if (maxLevel > 0) "L$maxLevel" else "L0", VioletMemory, Modifier.weight(1f))
                MetricTile("Rules / Reuses", "${solutions.size} / ${totalReuses}x", TealPrimary, Modifier.weight(1f))
                MetricTile("Receipts", "${receipts.size}", EmeraldPass, Modifier.weight(1f))
            }
        }

        // Learned Rules & Self-Extended Capabilities (L1-L5)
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
                    Text("Knowledge Base (L1–L5)", style = MaterialTheme.typography.titleMedium, color = IceText)
                }
                if (solutions.isNotEmpty() || failedApproaches.isNotEmpty()) {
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
                            text = "Run the repair loop or the 8 Acceptance Proofs. Verified relational transforms (L1–L3) and self-extended primitive pipelines (L4–L5) accumulate here automatically.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSteel
                        )
                    }
                }
            }
        } else {
            items(solutions, key = { "sol_${it.id}" }) { rule ->
                LearnedRuleCard(rule = rule, onDelete = { onDeleteSolution(rule.id) })
            }
        }

        // Failed Approaches (Adaptation Memory)
        if (failedApproaches.isNotEmpty()) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Block, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(20.dp))
                    Text("Failed Approaches (Adaptation)", style = MaterialTheme.typography.titleMedium, color = IceText)
                }
            }
            items(failedApproaches, key = { "fail_${it.id}" }) { fa ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AmberContainer.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .border(1.dp, AmberWarn.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(fa.strategyKey, style = MaterialTheme.typography.labelLarge, color = AmberWarn)
                        StatusPill(text = "AVOIDED ${fa.timesAvoided}x", bg = AmberContainer, fg = AmberWarn)
                    }
                    Text(fa.failureReason, style = MaterialTheme.typography.bodySmall, color = IceText)
                    Text("Condition: ${fa.conditionSummary}", style = MaterialTheme.typography.labelSmall, color = MutedSteel)
                }
            }
        }

        // Provenance Receipts (Accountability & Reversible Changes)
        if (receipts.isNotEmpty()) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(20.dp))
                    Text("Provenance Receipts (Reversible)", style = MaterialTheme.typography.titleMedium, color = IceText)
                }
            }
            items(receipts.take(12), key = { "rcpt_${it.id}" }) { r ->
                ReceiptCard(receipt = r, onRevert = { onRevertReceipt(r.id) })
            }
        }

        // Execution Run Audit History
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.History, contentDescription = null, tint = EmeraldPass, modifier = Modifier.size(20.dp))
                Text("Execution History", style = MaterialTheme.typography.titleMedium, color = IceText)
            }
        }

        if (runs.isEmpty()) {
            item {
                Text(
                    text = "No completed repair runs recorded yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSteel
                )
            }
        } else {
            items(runs.take(15), key = { "run_${it.id}" }) { run ->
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
    val level = LearningLevel.fromInt(rule.learningLevel)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, VioletMemory.copy(alpha = 0.4f)),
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    StatusPill(text = level.label, bg = VioletContainer, fg = VioletMemory)
                    StatusPill(text = "REUSED ${rule.timesReused}x", bg = EmeraldContainer, fg = EmeraldPass)
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete learned rule", tint = MutedSteel, modifier = Modifier.size(18.dp))
                }
            }
            Text(text = rule.title, style = MaterialTheme.typography.titleSmall, color = IceText)
            if (rule.relationDescription.isNotBlank()) {
                Text(text = rule.relationDescription, style = MaterialTheme.typography.bodySmall, color = TealPrimary)
            }
            Text(
                text = if (!rule.primitivePipeline.isNullOrBlank()) {
                    "pipeline: ${rule.primitivePipeline}\nexpr: ${rule.replacementCode}"
                } else {
                    "match: ${rule.patternRegex}\napply: ${rule.replacementCode}${rule.requiredImport?.let { "\nimport: $it" } ?: ""}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MutedSteel,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianBg, RoundedCornerShape(8.dp))
                    .padding(8.dp)
            )
            Text(
                text = "Learned on ${rule.verifiedOnAssignment} · sig: ${rule.faultSignature}",
                style = MaterialTheme.typography.labelSmall,
                color = MutedSteel
            )
        }
    }
}

@Composable
private fun ReceiptCard(receipt: ProvenanceReceiptEntity, onRevert: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ConsoleSurface, RoundedCornerShape(12.dp))
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(receipt.targetFile, style = MaterialTheme.typography.titleSmall, color = IceText)
                StatusPill(text = "L${receipt.learningLevel}", bg = TealContainer, fg = TealPrimary)
                if (receipt.reverted) {
                    StatusPill(text = "REVERTED", bg = AmberContainer, fg = AmberWarn)
                }
            }
            Text(receipt.summary, style = MaterialTheme.typography.bodySmall, color = MutedSteel)
            Text(
                text = "sha256: ${receipt.beforeHash} → ${receipt.afterHash} · ${receipt.operationsCount} ops · ${receipt.stepsExecuted} steps",
                style = MaterialTheme.typography.labelSmall,
                color = TealPrimary
            )
        }
        if (!receipt.reverted && !receipt.assignmentId.startsWith("_isolated_")) {
            IconButton(
                onClick = onRevert,
                modifier = Modifier.testTag("revert_receipt_${receipt.id}")
            ) {
                Icon(Icons.Filled.Undo, contentDescription = "Revert patch from receipt", tint = AmberWarn)
            }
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
