package com.samuel.wifidataguard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val s by Store.settings.collectAsState()
    val tick = rememberResumeTick()
    val perms = remember(tick) { Permissions.all(ctx) }
    var confirmReset by remember { mutableStateOf(false) }

    Page {
        H1("Settings")

        SectionCard {
            SectionTitle("Appearance")
            ChoiceChips(
                options = listOf("Follow system" to 0, "Light" to 1, "Dark" to 2),
                selected = s.themeMode,
                onSelect = { v -> Store.updateSettings { it.copy(themeMode = v) } },
            )
        }

        SectionCard {
            SectionTitle("General")
            ToggleRow(
                title = "Start when the phone starts",
                subtitle = "Keeps monitoring after a restart",
                checked = s.startOnBoot,
                onChange = { v -> Store.updateSettings { it.copy(startOnBoot = v) } },
            )
        }

        SectionCard {
            SectionTitle("Permissions", "Everything here helps alerts appear on top of other apps and keeps the monitor alive.")
            perms.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (p.granted) Pal.Green else Pal.Amber)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, color = Pal.Text, fontWeight = FontWeight.Medium)
                        Text(p.desc, color = Pal.Muted, fontSize = 12.sp)
                    }
                    if (!p.granted) TextButton(onClick = { p.fix(ctx) }) { Text("Fix", color = Pal.Cyan) }
                    else Text("OK", color = Pal.Green, fontSize = 13.sp)
                }
            }
            HorizontalDivider(color = Pal.Track)
            OutlinedButton(
                onClick = { Permissions.openAppDetails(ctx) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Open this app's system permissions", color = Pal.Text) }
        }

        if (Permissions.isXiaomi()) {
            SectionCard {
                SectionTitle("Xiaomi / Redmi / POCO tips")
                Text(
                    "Open the app's permissions and allow: \"Display pop-up windows while running in the background\", " +
                        "\"Show on Lock screen\", \"Wi-Fi control\" (needed for the Wi-Fi control method), and set Autostart to on. " +
                        "In the battery settings choose \"No restrictions\".",
                    color = Pal.Muted, fontSize = 13.sp,
                )
                Button(
                    onClick = { Permissions.openXiaomiPermissions(ctx) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Pal.Cyan, contentColor = Pal.OnAccent),
                ) { Text("Open Xiaomi permissions", fontWeight = FontWeight.Bold) }
            }
        }

        SectionCard {
            SectionTitle("Good to know")
            Text(
                "\u2022 If Accessibility is greyed out, open the app's info page, tap the three dots and choose \"Allow restricted settings\".\n" +
                    "\u2022 Usage is counted as all traffic minus mobile data, so it can differ a little from your router.\n" +
                    "\u2022 Wi-Fi control works because this app targets Android 9; on some newest phones the system may still refuse it, so keep \"Try the other methods\" on.",
                color = Pal.Muted, fontSize = 13.sp,
            )
        }

        OutlinedButton(
            onClick = { confirmReset = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Pal.Muted),
        ) { Text("Reset all settings (keeps limits)") }

        Text("Wi-Fi Data Guard 1.1.0", color = Pal.Muted, fontSize = 12.sp)
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset settings?") },
            text = { Text("Sounds, pop-up, stop method and appearance go back to defaults. Your limits and today's usage stay.") },
            confirmButton = {
                TextButton(onClick = {
                    Store.updateSettings { AppSettings(warnMB = it.warnMB, maxMB = it.maxMB, monitoring = it.monitoring) }
                    confirmReset = false
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}
