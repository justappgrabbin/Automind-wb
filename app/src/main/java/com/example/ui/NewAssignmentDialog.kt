package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IceText
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TealPrimary

@Composable
fun NewAssignmentDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, targetFile: String, targetCode: String, testFile: String, testCode: String) -> Unit
) {
    var title by remember { mutableStateOf("discount.py") }
    var targetFile by remember { mutableStateOf("discount.py") }
    var targetCode by remember {
        mutableStateOf(
            """
            def apply_discount(price, pct):
                return price + (price * pct)
            """.trimIndent()
        )
    }
    var testFile by remember { mutableStateOf("test_discount.py") }
    var testCode by remember {
        mutableStateOf(
            """
            from discount import apply_discount

            def test_ten_percent_off():
                assert apply_discount(100, 0.1) == 90.0

            def test_zero_discount():
                assert apply_discount(50, 0.0) == 50.0
            """.trimIndent()
        )
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = TealPrimary,
        unfocusedBorderColor = HairlineBorder,
        focusedContainerColor = ObsidianBg,
        unfocusedContainerColor = ObsidianBg,
        focusedTextColor = IceText,
        unfocusedTextColor = IceText,
        cursorColor = TealPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        title = { Text("New Executable Assignment", style = MaterialTheme.typography.headlineSmall, color = IceText) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Create a real workspace file & test suite on disk. AutoMind will diagnose and repair it autonomously.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSteel
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        val base = it.removeSuffix(".py").lowercase().replace(Regex("[^a-z0-9_]"), "_")
                        if (base.isNotEmpty()) {
                            targetFile = "$base.py"
                            testFile = "test_$base.py"
                        }
                    },
                    label = { Text("Assignment Title", color = MutedSteel) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("new_assignment_title_input")
                )
                OutlinedTextField(
                    value = targetCode,
                    onValueChange = { targetCode = it },
                    label = { Text("Source ($targetFile)", color = MutedSteel) },
                    textStyle = MaterialTheme.typography.bodySmall,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)
                )
                OutlinedTextField(
                    value = testCode,
                    onValueChange = { testCode = it },
                    label = { Text("Tests ($testFile)", color = MutedSteel) },
                    textStyle = MaterialTheme.typography.bodySmall,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, targetFile, targetCode, testFile, testCode) },
                colors = ButtonDefaults.buttonColors(containerColor = TealPrimary, contentColor = ObsidianBg),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("confirm_new_assignment_button")
            ) {
                Text("Create Workspace", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MutedSteel)
            }
        }
    )
}
