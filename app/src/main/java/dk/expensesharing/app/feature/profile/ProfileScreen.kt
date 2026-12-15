package dk.expensesharing.app.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.expensesharing.app.ui.components.Avatar
import dk.expensesharing.app.ui.components.StatusMessage

private val TextPrimary = Color(0xFF111827)
private val FieldBorder = Color(0xFFD1D5DB)
private val ButtonBackground = Color(0xFFDCE0E6)

data class UserProfile(
    val name: String,
    val email: String,
    val phone: String,
    val notificationsEnabled: Boolean,
    // A profile change is waiting to be uploaded.
    val isPending: Boolean = false,
    val syncFailed: Boolean = false
)

@Composable
fun ProfileScreen(
    profile: UserProfile,
    onSaveChanges: (UserProfile) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    // Whether the phone lets the app show notifications (Android permission + settings).
    systemNotificationsAllowed: Boolean = true,
    // Shows Android's "Allow notifications?" popup, or opens the phone's settings.
    onAllowSystemNotifications: () -> Unit = {},
    isLoading: Boolean = false,
    message: String? = null,
    // Unsynced changes exist: ask before [onConfirmSignOut] discards them.
    confirmSignOut: Boolean = false,
    onConfirmSignOut: () -> Unit = {},
    onDismissSignOut: () -> Unit = {}
) {
    // Keyed on the saved values, so a newer copy from the server replaces stale
    // fields (but the sync status changing does not reset what is being typed).
    var name by remember(profile.name) { mutableStateOf(profile.name) }
    var email by remember(profile.email) { mutableStateOf(profile.email) }
    var phone by remember(profile.phone) { mutableStateOf(profile.phone) }
    var notificationsEnabled by remember(profile.notificationsEnabled) {
        mutableStateOf(profile.notificationsEnabled)
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = onDismissSignOut,
            title = { Text("Sign out?") },
            text = {
                Text(
                    "Some changes on this phone have not been uploaded yet. " +
                        "If you sign out now, they will be lost. Connect to the internet first to keep them."
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmSignOut) {
                    Text("Sign out anyway", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSignOut) { Text("Cancel") }
            }
        )
    }

    // Saving keeps the screen open, so the keyboard must close for the
    // bottom bar to come back.
    val keyboard = LocalSoftwareKeyboardController.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Profile",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        Spacer(Modifier.height(24.dp))

        Avatar(
            name = name.ifBlank { profile.name },
            size = 72.dp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "My Profile",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(Modifier.height(20.dp))

        ProfileField("Name", name, { name = it })
        ProfileField("Email", email, { email = it }, KeyboardType.Email)
        ProfileField("Phone", phone, { phone = it }, KeyboardType.Phone)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Enable Notifications",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Switch(
                checked = notificationsEnabled,
                onCheckedChange = { enabled ->
                    notificationsEnabled = enabled
                    if (enabled && !systemNotificationsAllowed) onAllowSystemNotifications()
                },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = TextPrimary,
                    uncheckedBorderColor = TextPrimary,
                    uncheckedThumbColor = TextPrimary,
                    uncheckedTrackColor = Color.White
                )
            )
        }

        if (notificationsEnabled && !systemNotificationsAllowed) {
            Text(
                text = "Notifications are blocked on this phone. Tap here to allow them.",
                fontSize = 12.sp,
                color = TextPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onAllowSystemNotifications)
                    .padding(vertical = 8.dp)
            )
        }

        message?.let { StatusMessage(it) }
        Spacer(Modifier.height(40.dp))

        Button(
            enabled = !isLoading,
            onClick = {
                keyboard?.hide()
                onSaveChanges(UserProfile(name, email, phone, notificationsEnabled))
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RoundedCornerShape(2.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = ButtonBackground,
                contentColor = TextPrimary
            )
        ) {
            Text("Save Changes", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }

        if (profile.isPending) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (profile.syncFailed) {
                    "Not saved yet. It will retry when you're online."
                } else {
                    "Waiting to sync"
                },
                fontSize = 12.sp,
                color = if (profile.syncFailed) Color(0xFFB3261E) else Color(0xFF6B7280),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }

        Spacer(Modifier.height(12.dp))

        OutlinedButton(
            onClick = onSignOut,
            enabled = !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RoundedCornerShape(2.dp),
            border = BorderStroke(1.dp, TextPrimary),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
        ) {
            Text("Sign Out", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ProfileField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    Text(
        text = label,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = TextPrimary
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = TextStyle(fontSize = 14.sp, color = TextPrimary),
        shape = RoundedCornerShape(2.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = FieldBorder,
            focusedBorderColor = TextPrimary
        )
    )
    Spacer(Modifier.height(12.dp))
}

@Preview(showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun ProfileScreenPreview() {
    ProfileScreen(
        profile = UserProfile(
            name = "Lucas Barlach",
            email = "johndoe@test.com",
            phone = "+45 12 34 56 78",
            notificationsEnabled = false
        ),
        onSaveChanges = {},
        onSignOut = {}
    )
}
