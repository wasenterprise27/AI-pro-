package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthValidation
import com.example.ui.theme.*

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
fun AccountUpgradeDialog(
    onDismiss: () -> Unit,
    onUpgraded: () -> Unit = onDismiss
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }

    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var isUpgrading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val strength = remember(password) { AuthValidation.evaluatePasswordStrength(password) }

    AlertDialog(
        onDismissRequest = { if (!isUpgrading) onDismiss() },
        containerColor = Color.White,
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = GoldAccent.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Upgrade,
                            contentDescription = null,
                            tint = RoyalBlueDeep,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "Upgrade Guest Account",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = RoyalBlueDeep
                    )
                    Text(
                        text = "Keep all saved scripts, videos & credits",
                        fontSize = 11.sp,
                        color = VibrantPurple,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = LightCanvasBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFE0E7FF))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Upgrading unlocks 100+ AI credits, cloud sync across devices, and team tools without losing your work.",
                            fontSize = 11.sp,
                            color = RoyalBlueDeep,
                            lineHeight = 15.sp
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = RoseError.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, RoseError.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            fontSize = 12.sp,
                            color = RoseError,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it; errorMessage = null },
                    label = { Text("Full Name") },
                    singleLine = true,
                    enabled = !isUpgrading,
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("upgrade_name_input")
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMessage = null },
                    label = { Text("Email Address") },
                    singleLine = true,
                    enabled = !isUpgrading,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("upgrade_email_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMessage = null },
                    label = { Text("Password (8+ chars, letter & number)") },
                    singleLine = true,
                    enabled = !isUpgrading,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    supportingText = if (password.isNotEmpty()) {
                        { Text(strength.label, fontSize = 11.sp) }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("upgrade_password_input")
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; errorMessage = null },
                    label = { Text("Confirm Password") },
                    singleLine = true,
                    enabled = !isUpgrading,
                    visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    leadingIcon = { Icon(Icons.Default.LockReset, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                            Icon(
                                imageVector = if (showConfirmPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showConfirmPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("upgrade_confirm_password_input")
                )

                Button(
                    onClick = {
                        errorMessage = null
                        isUpgrading = true
                        AuthManager.upgradeGuestWithEmail(
                            fullName = fullName,
                            email = email,
                            password = password,
                            confirmPassword = confirmPassword,
                            onSuccess = { _, message ->
                                isUpgrading = false
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                onUpgraded()
                            },
                            onError = { err ->
                                isUpgrading = false
                                errorMessage = err
                            }
                        )
                    },
                    enabled = !isUpgrading,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VibrantPurple,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("upgrade_with_email_btn")
                ) {
                    if (isUpgrading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Upgrading Account...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Upgrade with Email", fontWeight = FontWeight.ExtraBold)
                    }
                }

                OutlinedButton(
                    onClick = {
                        val host = activity ?: context.findHostActivity()
                        if (host == null) {
                            errorMessage = "Unable to open Google account selector in this window."
                            return@OutlinedButton
                        }
                        errorMessage = null
                        isUpgrading = true
                        AuthManager.upgradeGuestWithGoogle(
                            activity = host,
                            onSuccess = { profile ->
                                isUpgrading = false
                                Toast.makeText(
                                    context,
                                    "Linked Google account for ${profile.name}! All projects preserved.",
                                    Toast.LENGTH_LONG
                                ).show()
                                onUpgraded()
                            },
                            onError = { err ->
                                isUpgrading = false
                                errorMessage = err
                            }
                        )
                    },
                    enabled = !isUpgrading,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.2.dp, GoldAccent),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = GoldAccent.copy(alpha = 0.16f),
                        contentColor = RoyalBlueDeep
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("upgrade_with_google_btn")
                ) {
                    Text(
                        text = "G",
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF4285F4),
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Or Link Google Account", fontWeight = FontWeight.Bold, color = RoyalBlueDeep)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isUpgrading,
                modifier = Modifier.testTag("upgrade_dialog_cancel_btn")
            ) {
                Text("Later", color = TextSecondaryLight, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
