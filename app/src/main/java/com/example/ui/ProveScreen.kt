package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.example.agent.AcceptanceProofResult
import com.example.agent.LearningLevel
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
import com.example.ui.theme.TealContainer
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.VioletMemory

private val ProofCatalog = listOf(
    "native_coding" to ("1 · Native Coding" to "Complete a repair with all LLMs disabled"),
    "learning" to ("2 · Learning" to "Demonstrate improved performance on a subsequent assignment"),
    "generalization" to ("3 · Generalization" to "Repair an unfamiliar variation of a previously encountered problem"),
    "composition" to ("4 · Composition & Self-Extend" to "Produce new functions from primitives & retain as L5 capability"),
    "self_build" to ("5 · Isolated Self-Build" to "Repair and verify an isolated copy of itself"),
    "recovery" to ("6 · Crash Recovery" to "Resume interrupted work without losing verified progress"),
    "efficiency" to ("7 · Efficiency Telemetry" to "Measure memory, time, VM steps & operations required"),
    "security" to ("8 · Sandbox Security" to "Block unauthorized OS, file, eval & infinite-loop execution")
)

@Composable
fun ProveScreen(
    state: AutoMindUiState,
    solutions: List<LearnedSolutionEntity>,
    onRunAllProofs: () -> Unit,
    onRunSingleProof: (String) -> Unit,
    onRunSwarmCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resultById = state.proofResults.associateBy { it.id }
    val passedTotal = state.proofResults.count { it.passed }
    val maxAchievedLevel = solutions.maxOfOrNull { it.learningLevel } ?: 0

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header & Launch Controls
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SlateSurface,
                border = BorderStroke(
                    1.dp,
                    if (passedTotal == ProofCatalog.size && state.proofResults.isNotEmpty()) EmeraldPass.copy(alpha = 0.6f) else HairlineBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            Icon(Icons.Filled.Verified, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(20.dp))
                            Text("Acceptance Proof Suite", style = MaterialTheme.typography.headlineSmall, color = IceText)
                        }
                        StatusPill(
                            text = if (state.proofResults.isEmpty()) "0/8 RUN" else "$passedTotal/8 PROVEN",
                            bg = if (passedTotal == 8) EmeraldContainer else TealContainer,
                            fg = if (passedTotal == 8) EmeraldPass else TealPrimary
                        )
                    }
                    Text(
                        text = "Executes all 8 real benchmarks live on-device against isolated workspaces with LLM_ENABLED=false, producing measurable proof of learning, generalization, primitive composition, self-build, recovery, efficiency, and sandbox security.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSteel
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onRunAllProofs,
                            enabled = !state.isRunningProofs,
                            colors = ButtonDefaults.buttonColors(containerColor = TealPrimary, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("run_all_proofs_button")
                        ) {
                            if (state.isRunningProofs) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = ObsidianBg
                                )
                            } else {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (state.isRunningProofs) "Proving..." else "Run All 8 Proofs",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        OutlinedButton(
                            onClick = onRunSwarmCheck,
                            enabled = !state.isRunningProofs,
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("run_swarm_verify_button")
                        ) {
                            Icon(Icons.Filled.Hub, contentDescription = null, tint = VioletMemory, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Swarm", color = IceText, style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    state.swarmSummary?.let { summary ->
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = VioletMemory,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(VioletContainer.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(10.dp)
                        )
                    }
                }
            }
        }

        // 5-Level Self-Cultivating Learning Maturity Ladder
        item {
            SectionCard(title = "Self-Cultivation Maturity Ladder (L1 → L5)") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LearningLevel.entries.forEach { lvl ->
                        val unlocked = maxAchievedLevel >= lvl.level
                        val countAtLevel = solutions.count { it.learningLevel == lvl.level }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (unlocked) VioletContainer.copy(alpha = 0.45f) else ConsoleSurface,
                                    RoundedCornerShape(10.dp)
                                )
                                .border(
                                    1.dp,
                                    if (unlocked) VioletMemory.copy(alpha = 0.55f) else HairlineBorder,
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = lvl.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (unlocked) VioletMemory else MutedSteel
                                )
                                Text(
                                    text = lvl.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (unlocked) IceText else MutedSteel
                                )
                            }
                            StatusPill(
                                text = if (countAtLevel > 0) "$countAtLevel RULE${if (countAtLevel == 1) "" else "S"}" else if (unlocked) "ACTIVE" else "STANDBY",
                                bg = if (unlocked) EmeraldContainer else ObsidianBg,
                                fg = if (unlocked) EmeraldPass else MutedSteel
                            )
                        }
                    }
                }
            }
        }

        // All 8 Executable Acceptance Proof Cards
        items(ProofCatalog, key = { it.first }) { (id, info) ->
            val result = resultById[id]
            ProofCard(
                id = id,
                title = info.first,
                requirement = info.second,
                result = result,
                enabled = !state.isRunningProofs,
                onRun = { onRunSingleProof(id) }
            )
        }
    }
}

@Composable
private fun ProofCard(
    id: String,
    title: String,
    requirement: String,
    result: AcceptanceProofResult?,
    enabled: Boolean,
    onRun: () -> Unit
) {
    val borderColor = when {
        result == null -> HairlineBorder
        result.passed -> EmeraldPass.copy(alpha = 0.5f)
        else -> CrimsonFail.copy(alpha = 0.55f)
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    if (result != null) {
                        Icon(
                            imageVector = if (result.passed) Icons.Filled.CheckCircle else Icons.Filled.Error,
                            contentDescription = if (result.passed) "Proven" else "Failed",
                            tint = if (result.passed) EmeraldPass else CrimsonFail,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = IceText,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (result != null) {
                        StatusPill(
                            text = if (result.passed) "PROVEN · ${result.durationMs}ms" else "FAILED",
                            bg = if (result.passed) EmeraldContainer else CrimsonContainer,
                            fg = if (result.passed) EmeraldPass else CrimsonFail
                        )
                    }
                    IconButton(
                        onClick = onRun,
                        enabled = enabled,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("run_proof_$id")
                    ) {
                        Icon(
                            imageVector = if (result == null) Icons.Filled.PlayArrow else Icons.Filled.Refresh,
                            contentDescription = "Run $title proof",
                            tint = TealPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = requirement,
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSteel
            )

            if (result != null) {
                Text(
                    text = result.evidenceSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = IceText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianBg, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                )
                if (result.metrics.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        result.metrics.forEach { (k, v) ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(ConsoleSurface, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(text = k, style = MaterialTheme.typography.labelSmall, color = MutedSteel)
                                Text(text = v, style = MaterialTheme.typography.labelMedium, color = TealPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}
