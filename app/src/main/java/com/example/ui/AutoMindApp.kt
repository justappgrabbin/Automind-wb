package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Loop
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.IceText
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TealContainer
import com.example.ui.theme.TealPrimary

private data class NavDestination(
    val tab: WorkbenchTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val Destinations = listOf(
    NavDestination(WorkbenchTab.LOOP, "Loop", Icons.Filled.Loop, Icons.Outlined.Loop),
    NavDestination(WorkbenchTab.PROVE, "Prove", Icons.Filled.Verified, Icons.Outlined.Verified),
    NavDestination(WorkbenchTab.WORKSPACE, "Code", Icons.Filled.Code, Icons.Outlined.Code),
    NavDestination(WorkbenchTab.CONSOLE, "Run", Icons.Filled.Terminal, Icons.Outlined.Terminal),
    NavDestination(WorkbenchTab.MEMORY, "Memory", Icons.Filled.Psychology, Icons.Outlined.Psychology)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoMindApp(viewModel: AutoMindViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val solutions by viewModel.learnedSolutions.collectAsStateWithLifecycle()
    val failedApproaches by viewModel.failedApproaches.collectAsStateWithLifecycle()
    val receipts by viewModel.provenanceReceipts.collectAsStateWithLifecycle()
    val checkpoints by viewModel.checkpoints.collectAsStateWithLifecycle()
    val runs by viewModel.executionRuns.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val activeCheckpoint = remember(checkpoints, state.activeAssignment.id) {
        checkpoints.firstOrNull { it.assignmentId == state.activeAssignment.id }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    if (state.activeTab != WorkbenchTab.LOOP) {
        BackHandler {
            viewModel.selectTab(WorkbenchTab.LOOP)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .background(TealContainer, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Loop,
                                    contentDescription = null,
                                    tint = TealPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "AutoMind",
                                style = MaterialTheme.typography.headlineSmall,
                                color = IceText
                            )
                            Spacer(Modifier.width(8.dp))
                            val maxLvl = solutions.maxOfOrNull { it.learningLevel } ?: 0
                            Text(
                                text = if (maxLvl > 0) "SELF-CULTIVATING · L$maxLvl" else "ZERO-LLM ENGINE",
                                style = MaterialTheme.typography.labelSmall,
                                color = TealPrimary,
                                modifier = Modifier
                                    .background(TealContainer, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ObsidianBg,
                        titleContentColor = IceText
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = SlateSurface,
                        tonalElevation = 0.dp
                    ) {
                        Destinations.forEach { dest ->
                            val selected = state.activeTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = TealPrimary,
                                    selectedTextColor = TealPrimary,
                                    indicatorColor = TealContainer,
                                    unselectedIconColor = MutedSteel,
                                    unselectedTextColor = MutedSteel
                                ),
                                modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = SlateSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Destinations.forEach { dest ->
                            val selected = state.activeTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = TealPrimary,
                                    selectedTextColor = TealPrimary,
                                    indicatorColor = TealContainer,
                                    unselectedIconColor = MutedSteel,
                                    unselectedTextColor = MutedSteel
                                ),
                                modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                        when (state.activeTab) {
                            WorkbenchTab.LOOP -> LoopScreen(
                                state = state,
                                learnedCount = solutions.size,
                                activeCheckpoint = activeCheckpoint,
                                onSelectAssignment = viewModel::selectAssignment,
                                onRunRepairLoop = { viewModel.runRepairLoop(stopAfterIteration = null) },
                                onStepOnce = { viewModel.runRepairLoop(stopAfterIteration = 1) },
                                onRunTestsOnly = viewModel::runTestsOnly,
                                onResetAssignment = viewModel::resetActiveAssignment,
                                onNewAssignment = { viewModel.setShowNewAssignmentDialog(true) },
                                onOpenWorkspace = { viewModel.selectTab(WorkbenchTab.WORKSPACE) }
                            )
                            WorkbenchTab.PROVE -> ProveScreen(
                                state = state,
                                solutions = solutions,
                                onRunAllProofs = viewModel::runAllAcceptanceProofs,
                                onRunSingleProof = viewModel::runSingleProof,
                                onRunSwarmCheck = viewModel::runSwarmVerification
                            )
                            WorkbenchTab.WORKSPACE -> WorkspaceScreen(
                                state = state,
                                onSelectFile = viewModel::selectFile,
                                onDraftChange = viewModel::updateEditorDraft,
                                onSaveFile = viewModel::saveEditorFile,
                                onInjectFault = viewModel::injectFault
                            )
                            WorkbenchTab.CONSOLE -> ConsoleScreen(
                                state = state,
                                onExecuteCommand = viewModel::executeConsoleCommand,
                                onClearConsole = viewModel::clearConsole
                            )
                            WorkbenchTab.MEMORY -> MemoryScreen(
                                solutions = solutions,
                                failedApproaches = failedApproaches,
                                receipts = receipts,
                                runs = runs,
                                onDeleteSolution = viewModel::deleteLearnedSolution,
                                onClearAllSolutions = viewModel::clearLearnedMemory,
                                onRevertReceipt = viewModel::revertReceipt
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showNewAssignmentDialog) {
        NewAssignmentDialog(
            onDismiss = { viewModel.setShowNewAssignmentDialog(false) },
            onCreate = viewModel::createCustomAssignment
        )
    }
}
