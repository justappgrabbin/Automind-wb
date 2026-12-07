package com.example.data

import com.example.agent.AssignmentSpec
import com.example.agent.BuiltInAssignments
import java.io.File

class WorkspaceStore(private val rootDir: File) {
    private val workspacesRoot = File(rootDir, "automind_workspaces").apply { mkdirs() }
    private val customSpecs = linkedMapOf<String, AssignmentSpec>()

    init {
        ensureBuiltInsInitialized()
        loadCustomMetadata()
    }

    private fun ensureBuiltInsInitialized() {
        for (spec in BuiltInAssignments.all) {
            val dir = workspaceDir(spec.id)
            if (!dir.exists() || dir.listFiles().isNullOrEmpty()) {
                dir.mkdirs()
                spec.initialFiles.forEach { (name, content) ->
                    File(dir, name).writeText(content)
                }
            }
        }
    }

    private fun loadCustomMetadata() {
        workspacesRoot.listFiles()?.forEach { dir ->
            if (!dir.isDirectory) return@forEach
            val id = dir.name
            if (BuiltInAssignments.all.any { it.id == id }) return@forEach
            val metaFile = File(dir, ".automind_spec")
            if (metaFile.exists()) {
                val lines = metaFile.readLines()
                val map = lines.mapNotNull { line ->
                    val idx = line.indexOf('=')
                    if (idx > 0) line.substring(0, idx) to line.substring(idx + 1) else null
                }.toMap()
                val target = map["targetFile"] ?: "solution.py"
                val test = map["testFile"] ?: "test_solution.py"
                val title = map["title"] ?: target
                val desc = map["description"] ?: "Custom executable assignment"
                customSpecs[id] = AssignmentSpec(
                    id = id,
                    title = title,
                    subtitle = "Custom Workspace",
                    isSelfRepair = false,
                    targetFile = target,
                    testFile = test,
                    entryCommand = "pytest $test",
                    description = desc,
                    initialFiles = readWorkspaceFiles(id)
                )
            }
        }
    }

    fun workspaceDir(assignmentId: String): File = File(workspacesRoot, assignmentId)

    fun listAssignments(): List<AssignmentSpec> = BuiltInAssignments.all + customSpecs.values

    fun getAssignment(id: String): AssignmentSpec =
        BuiltInAssignments.all.firstOrNull { it.id == id }
            ?: customSpecs[id]
            ?: BuiltInAssignments.all.first()

    fun readWorkspaceFiles(assignmentId: String): Map<String, String> {
        val dir = workspaceDir(assignmentId)
        if (!dir.exists()) return emptyMap()
        val files = linkedMapOf<String, String>()
        dir.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") }
            ?.sortedBy { if (it.name.startsWith("test_")) 1 else 0 }
            ?.forEach { file ->
                files[file.name] = file.readText()
            }
        return files
    }

    fun writeFile(assignmentId: String, fileName: String, content: String) {
        val safeName = fileName.replace("/", "_").replace("..", "")
        val dir = workspaceDir(assignmentId).apply { mkdirs() }
        File(dir, safeName).writeText(content)
    }

    fun resetWorkspace(assignmentId: String): Map<String, String> {
        val spec = getAssignment(assignmentId)
        val dir = workspaceDir(assignmentId).apply { mkdirs() }
        dir.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }?.forEach { it.delete() }
        spec.initialFiles.forEach { (name, content) ->
            File(dir, name).writeText(content)
        }
        return readWorkspaceFiles(assignmentId)
    }

    fun createCustomAssignment(
        title: String,
        targetFileName: String,
        targetCode: String,
        testFileName: String,
        testCode: String,
        description: String
    ): AssignmentSpec {
        val cleanTarget = if (targetFileName.endsWith(".py")) targetFileName else "$targetFileName.py"
        val cleanTest = if (testFileName.endsWith(".py")) testFileName else "$testFileName.py"
        val id = "custom_${cleanTarget.removeSuffix(".py").lowercase().replace(Regex("[^a-z0-9_]"), "_")}_${System.currentTimeMillis() % 10000}"
        val dir = workspaceDir(id).apply { mkdirs() }
        File(dir, cleanTarget).writeText(targetCode)
        File(dir, cleanTest).writeText(testCode)
        File(dir, ".automind_spec").writeText(
            """
            title=$title
            targetFile=$cleanTarget
            testFile=$cleanTest
            description=$description
            """.trimIndent()
        )
        val spec = AssignmentSpec(
            id = id,
            title = title,
            subtitle = "Custom Workspace",
            isSelfRepair = false,
            targetFile = cleanTarget,
            testFile = cleanTest,
            entryCommand = "pytest $cleanTest",
            description = description,
            initialFiles = mapOf(cleanTarget to targetCode, cleanTest to testCode)
        )
        customSpecs[id] = spec
        return spec
    }
}
