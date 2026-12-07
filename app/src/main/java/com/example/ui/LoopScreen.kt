package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.agent.CapabilityStage
import com.example.agent.DiffLine
import com.example.agent.LoopIterationRecord
import com.example.agent.StageStatus
import com.example.runtime.TestCaseResult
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
fun LoopScreen(
    state: AutoMindUiState,
    learnedCount: Int,
    activeCheckpoint: com.example.data.RepairCheckpointEntity?,
    onSelectAssignment: (String) -> Unit,
    onRunRepairLoop: () -> Unit,
    onStepOnce: () -> Unit,
    onRunTestsOnly: () -> Unit,
    onResetAssignment: () -> Unit,
    onNewAssignment: () -> Unit,
    onOpenWorkspace: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val suite = state.currentTestSuite
    val allPassed = suite?.allPassed == true

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Assignment Selector Strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.assignments.forEach { assignment ->
                    val selected = assignment.id == state.activeAssignment.id
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectAssignment(assignment.id) },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = assignment.title,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                val badge = assignment.badgeTag
                                if (badge != null) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (assignment.isSelfRepair || badge.startsWith("L")) VioletMemory else TealPrimary,
                                        modifier = Modifier
                                            .background(
                                                if (assignment.isSelfRepair || badge.startsWith("L")) VioletContainer else TealContainer,
                                                RoundedCornerShape(4.dp)
                                            )
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        },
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
                        modifier = Modifier.testTag("assignment_chip_${assignment.id}")
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = onNewAssignment,
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "New assignment",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("New", style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SlateSurface,
                        labelColor = IceText,
                        iconColor = TealPrimary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = false,
                        borderColor = HairlineBorder
                    ),
                    modifier = Modifier.testTag("new_assignment_button")
                )
            }
        }

        // Active Checkpoint Recovery Banner
        if (activeCheckpoint != null && !allPassed) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AmberContainer.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .border(1.dp, AmberWarn.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "RECOVERY CHECKPOINT READY",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn
                        )
                        Text(
                            text = "Paused after iter ${activeCheckpoint.completedIterations} (${activeCheckpoint.passedTests}/${activeCheckpoint.totalTests} verified). Run resumes without repeating work.",
                            style = MaterialTheme.typography.bodySmall,
                            color = IceText
                        )
                    }
                }
            }
        }

        // Hero Mission-Control Card with generated technical artwork
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SlateSurface,
                border = BorderStroke(1.dp, if (allPassed) EmeraldPass.copy(alpha = 0.55f) else HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_loop_banner_1796685166459),
                        contentDescription = "AutoMind closed-loop schematic backdrop",
                        contentScale = ContentScale.Crop,
                        alpha = 0.42f,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        ObsidianBg.copy(alpha = 0.94f),
                                        ObsidianBg.copy(alpha = 0.78f),
                                        ObsidianBg.copy(alpha = 0.40f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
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
                                StatusPill(
                                    text = when {
                                        state.isRunningLoop -> "LOOP ACTIVE"
                                        allPassed -> "VERIFIED · ${suite?.passedCount}/${suite?.totalCount}"
                                        suite?.syntaxError != null -> "SYNTAX ERROR"
                                        else -> "BROKEN · ${suite?.passedCount ?: 0}/${suite?.totalCount ?: 0}"
                                    },
                                    bg = when {
                                        state.isRunningLoop -> AmberContainer
                                        allPassed -> EmeraldContainer
                                        else -> CrimsonContainer
                                    },
                                    fg = when {
                                        state.isRunningLoop -> AmberWarn
                                        allPassed -> EmeraldPass
                                        else -> CrimsonFail
                                    }
                                )
                                StatusPill(
                                    text = "ZERO-LLM",
                                    bg = TealContainer,
                                    fg = TealPrimary
                                )
                            }
                            Text(
                                text = "$learnedCount learned",
                                style = MaterialTheme.typography.labelMedium,
                                color = VioletMemory
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = state.activeAssignment.title,
                                style = MaterialTheme.typography.headlineLarge,
                                color = IceText
                            )
                            Text(
                                text = state.activeAssignment.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MutedSteel
                            )
                        }

                        // Live Telemetry Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ObsidianBg.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (state.isRunningLoop) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = TealPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Terminal,
                                    contentDescription = null,
                                    tint = TealPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = state.liveStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = IceText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Primary Controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onRunRepairLoop,
                                enabled = !state.isRunningLoop,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TealPrimary,
                                    contentColor = ObsidianBg
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("run_repair_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoFixHigh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        state.isRunningLoop -> "Repairing..."
                                        activeCheckpoint != null && !allPassed -> "Resume Loop"
                                        else -> "Run Repair Loop"
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            OutlinedButton(
                                onClick = onStepOnce,
                                enabled = !state.isRunningLoop && !allPassed,
                                border = BorderStroke(1.dp, HairlineBorder),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("step_once_button")
                            ) {
                                Text("Step 1", color = TealPrimary, style = MaterialTheme.typography.labelLarge)
                            }

                            OutlinedButton(
                                onClick = onRunTestsOnly,
                                enabled = !state.isRunningLoop,
                                border = BorderStroke(1.dp, HairlineBorder),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("run_tests_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Run Tests",
                                    tint = IceText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            OutlinedButton(
                                onClick = onResetAssignment,
                                enabled = !state.isRunningLoop,
                                border = BorderStroke(1.dp, HairlineBorder),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("reset_workspace_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RestartAlt,
                                    contentDescription = "Reset workspace to broken state",
                                    tint = MutedSteel,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 9-Capability Closed Loop Matrix
        item {
            SectionCard(title = "Closed-Loop Capabilities (9/9)") {
                val stages = CapabilityStage.entries
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stages.chunked(3).forEach { rowStages ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowStages.forEach { stage ->
                                val status = state.stageStatuses[stage] ?: StageStatus.IDLE
                                StageCell(
                                    stage = stage,
                                    status = status,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Test Verification Matrix
        item {
            SectionCard(
                title = "Verification Suite · ${state.activeAssignment.testFile}",
                trailing = {
                    Text(
                        text = "Inspect Code →",
                        style = MaterialTheme.typography.labelMedium,
                        color = TealPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenWorkspace)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            ) {
                if (suite == null) {
                    Text("Initializing test harness...", style = MaterialTheme.typography.bodyMedium, color = MutedSteel)
                } else if (suite.syntaxError != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CrimsonContainer, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Filled.Error, contentDescription = null, tint = CrimsonFail, modifier = Modifier.size(18.dp))
                        Column {
                            Text("Compile / Syntax Verification Failed", style = MaterialTheme.typography.titleSmall, color = CrimsonFail)
                            Text(suite.syntaxError, style = MaterialTheme.typography.bodySmall, color = IceText)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        suite.tests.forEach { tc ->
                            TestCaseRow(tc)
                        }
                    }
                }
            }
        }

        // Execution Loop Iterations & Delivered Diff
        val runResult = state.lastRunResult
        if (runResult != null) {
            item {
                SectionCard(
                    title = if (runResult.verified) "Delivered Repair · ${runResult.iterations.size} Iter (${runResult.totalDurationMs}ms)" else "Execution Trace",
                    trailing = {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("AutoMind Audit Report", runResult.auditReport))
                            },
                            modifier = Modifier.testTag("copy_audit_report_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "Copy verification audit report",
                                tint = MutedSteel,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (runResult.reusedLearnedCount > 0 || runResult.newlyLearnedCount > 0) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (runResult.reusedLearnedCount > 0) {
                                    StatusPill(
                                        text = "REUSED ${runResult.reusedLearnedCount} LEARNED",
                                        bg = VioletContainer,
                                        fg = VioletMemory
                                    )
                                }
                                if (runResult.newlyLearnedCount > 0) {
                                    StatusPill(
                                        text = "+${runResult.newlyLearnedCount} LEARNED",
                                        bg = EmeraldContainer,
                                        fg = EmeraldPass
                                    )
                                }
                            }
                        }

                        if (runResult.iterations.isEmpty()) {
                            Text(
                                text = "All tests were already passing — zero edits required.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EmeraldPass
                            )
                        } else {
                            runResult.iterations.forEach { iter ->
                                IterationCard(iter)
                            }
                        }

                        // Delivered Unified Diff
                        val changedDiff = runResult.deliveredDiff.filter { it.prefix != ' ' }
                        if (changedDiff.isNotEmpty()) {
                            Text(
                                text = "Delivered Unified Diff (${state.activeAssignment.targetFile})",
                                style = MaterialTheme.typography.labelLarge,
                                color = IceText
                            )
                            DiffBlock(lines = runResult.deliveredDiff)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StageCell(
    stage: CapabilityStage,
    status: StageStatus,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = when (status) {
            StageStatus.PASSED -> EmeraldPass.copy(alpha = 0.7f)
            StageStatus.RUNNING -> TealPrimary
            StageStatus.RETRYING -> AmberWarn
            StageStatus.FAILED -> CrimsonFail
            StageStatus.IDLE -> HairlineBorder
        },
        label = "stage_border"
    )
    val bgColor = when (status) {
        StageStatus.PASSED -> EmeraldContainer.copy(alpha = 0.65f)
        StageStatus.RUNNING -> TealContainer.copy(alpha = 0.85f)
        StageStatus.RETRYING -> AmberContainer.copy(alpha = 0.85f)
        StageStatus.FAILED -> CrimsonContainer.copy(alpha = 0.85f)
        StageStatus.IDLE -> ConsoleSurface
    }
    val dotColor = when (status) {
        StageStatus.PASSED -> EmeraldPass
        StageStatus.RUNNING -> TealPrimary
        StageStatus.RETRYING -> AmberWarn
        StageStatus.FAILED -> CrimsonFail
        StageStatus.IDLE -> MutedSteel.copy(alpha = 0.45f)
    }

    Column(
        modifier = modifier
            .background(bgColor, RoundedCornerShape(10.dp))
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor, CircleShape)
            )
            Text(
                text = stage.label,
                style = MaterialTheme.typography.labelMedium,
                color = IceText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = when (status) {
                StageStatus.IDLE -> "standby"
                StageStatus.RUNNING -> "active"
                StageStatus.PASSED -> "verified"
                StageStatus.RETRYING -> "correcting"
                StageStatus.FAILED -> "halted"
            },
            style = MaterialTheme.typography.labelSmall,
            color = dotColor
        )
    }
}

@Composable
private fun TestCaseRow(tc: TestCaseResult) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ConsoleSurface, RoundedCornerShape(10.dp))
            .border(
                1.dp,
                if (tc.passed) EmeraldPass.copy(alpha = 0.35f) else CrimsonFail.copy(alpha = 0.45f),
                RoundedCornerShape(10.dp)
            )
            .padding(12.dp),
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
                Icon(
                    imageVector = if (tc.passed) Icons.Filled.CheckCircle else Icons.Filled.Error,
                    contentDescription = if (tc.passed) "Passed" else "Failed",
                    tint = if (tc.passed) EmeraldPass else CrimsonFail,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = tc.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = IceText,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "${tc.durationMs}ms",
                style = MaterialTheme.typography.labelSmall,
                color = MutedSteel
            )
        }
        if (!tc.passed && !tc.errorMessage.isNullOrBlank()) {
            Text(
                text = "${tc.errorType ?: "Error"}: ${tc.errorMessage}",
                style = MaterialTheme.typography.bodySmall,
                color = CrimsonFail
            )
            if (tc.expected != null && tc.actual != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "exp: ${tc.expected}",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldPass,
                        modifier = Modifier
                            .weight(1f)
                            .background(EmeraldContainer.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Text(
                        text = "got: ${tc.actual}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CrimsonFail,
                        modifier = Modifier
                            .weight(1f)
                            .background(CrimsonContainer.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun IterationCard(iter: LoopIterationRecord) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ConsoleSurface, RoundedCornerShape(12.dp))
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                Text(
                    text = "ITER ${iter.iteration}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TealPrimary,
                    modifier = Modifier
                        .background(TealContainer, RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
                iter.patch?.let { patch ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .background(VioletContainer, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            Icons.Filled.Psychology,
                            contentDescription = null,
                            tint = VioletMemory,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = patch.learningLevel.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = VioletMemory
                        )
                    }
                }
            }
            Text(
                text = "${iter.testsBefore.passedCount}/${iter.testsBefore.totalCount} → ${iter.testsAfter.passedCount}/${iter.testsAfter.totalCount}",
                style = MaterialTheme.typography.labelMedium,
                color = if (iter.testsAfter.allPassed) EmeraldPass else AmberWarn
            )
        }
        iter.diagnosis?.let { diag ->
            Text(
                text = "Diagnosis: ${diag.summary}",
                style = MaterialTheme.typography.bodyMedium,
                color = IceText,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = diag.rootCause,
                style = MaterialTheme.typography.bodySmall,
                color = MutedSteel
            )
        }
        iter.patch?.let { patch ->
            Text(
                text = "Patch: ${patch.description}",
                style = MaterialTheme.typography.bodySmall,
                color = TealPrimary
            )
        }
        Text(
            text = "ops: ${iter.operationsEvaluated} · vm steps: ${iter.stepsExecuted} · ${iter.durationMs}ms${iter.receiptId?.let { " · receipt #$it" } ?: ""}",
            style = MaterialTheme.typography.labelSmall,
            color = MutedSteel
        )
    }
}

@Composable
fun DiffBlock(lines: List<DiffLine>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianBg, RoundedCornerShape(10.dp))
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .padding(vertical = 8.dp)
    ) {
        val visible = lines.filterIndexed { idx, line ->
            line.prefix != ' ' ||
                lines.getOrNull(idx - 1)?.prefix != ' ' ||
                lines.getOrNull(idx + 1)?.prefix != ' '
        }.ifEmpty { lines }

        visible.forEach { dl ->
            val bg = when (dl.prefix) {
                '+' -> EmeraldContainer.copy(alpha = 0.65f)
                '-' -> CrimsonContainer.copy(alpha = 0.65f)
                else -> Color.Transparent
            }
            val fg = when (dl.prefix) {
                '+' -> EmeraldPass
                '-' -> CrimsonFail
                else -> MutedSteel
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bg)
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${dl.prefix}",
                    style = MaterialTheme.typography.bodySmall,
                    color = fg,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = dl.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (dl.prefix == ' ') MutedSteel else IceText
                )
            }
        }
    }
}

@Composable
fun StatusPill(text: String, bg: Color, fg: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        modifier = Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .border(1.dp, fg.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
fun SectionCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = IceText
                )
                trailing?.invoke()
            }
            content()
        }
    }
}
