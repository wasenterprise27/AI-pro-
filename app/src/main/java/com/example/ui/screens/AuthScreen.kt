package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthState
import com.example.data.auth.AuthValidation
import com.example.data.auth.PasswordStrength
import com.example.ui.theme.*

private enum class AuthUiMode {
    LANDING,
    EMAIL_LOGIN,
    EMAIL_SIGN_UP,
    FORGOT_PASSWORD
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AuthScreen(
    onAuthenticated: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val authState by AuthManager.authState.collectAsState()

    var uiMode by remember { mutableStateOf(AuthUiMode.LANDING) }
    var activeActionLabel by remember { mutableStateOf("Authenticating...") }
    var localErrorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var contentVisible by remember { mutableStateOf(false) }

    // Form fields (kept in Compose state only — passwords are never persisted)
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showLoginPassword by remember { mutableStateOf(false) }
    var showSignupPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }

    val isLoading = authState is AuthState.Loading
    val displayedError = localErrorMessage ?: (authState as? AuthState.Error)?.message

    BackHandler(enabled = uiMode != AuthUiMode.LANDING && !isLoading) {
        localErrorMessage = null
        successMessage = null
        AuthManager.clearAuthError()
        uiMode = if (uiMode == AuthUiMode.FORGOT_PASSWORD) AuthUiMode.EMAIL_LOGIN else AuthUiMode.LANDING
    }

    LaunchedEffect(Unit) {
        contentVisible = true
    }

    LaunchedEffect(authState) {
        if (authState is AuthState.Authenticated) {
            onAuthenticated()
        }
    }

    fun switchMode(target: AuthUiMode) {
        localErrorMessage = null
        successMessage = null
        AuthManager.clearAuthError()
        if (target != AuthUiMode.EMAIL_SIGN_UP) {
            confirmPassword = ""
        }
        if (target == AuthUiMode.LANDING || target == AuthUiMode.FORGOT_PASSWORD) {
            password = ""
        }
        uiMode = target
    }

    val infiniteTransition = rememberInfiniteTransition(label = "welcome_pulse")
    val glowScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "logo_glow_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        RoyalBlueDeep,
                        VibrantPurpleDeep,
                        ElectricBlue,
                        Color(0xFFEEF2FF),
                        Color.White
                    )
                )
            )
    ) {
        // Decorative glowing purple & gold ambiance orbs
        Box(
            modifier = Modifier
                .size(260.dp)
                .offset(x = (-70).dp, y = (-50).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            VibrantPurple.copy(alpha = 0.45f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(220.dp)
                .align(Alignment.TopEnd)
                .offset(x = 65.dp, y = 40.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            GoldAccent.copy(alpha = 0.28f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Branding & Welcome Hero
            AnimatedVisibility(
                visible = contentVisible,
                enter = fadeIn(tween(500)) + slideInVertically(tween(500)) { -32 }
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .scale(glowScale)
                            .size(86.dp)
                            .shadow(18.dp, RoundedCornerShape(24.dp), spotColor = GoldAccent)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .padding(3.dp)
                            .clip(RoundedCornerShape(21.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_background),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_foreground),
                            contentDescription = "AI Pro oo1 Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .scale(1.45f)
                        )
                    }

                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "AI Pro oo1",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier.testTag("welcome_brand_title")
                            )
                        }
                    }

                    Text(
                        text = "Welcome to AI Pro oo1.",
                        fontSize = 28.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("welcome_headline")
                    )

                    Text(
                        text = "Your AI-powered content creation platform.",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .testTag("welcome_subtitle")
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Center White Rounded Card
            AnimatedVisibility(
                visible = contentVisible,
                enter = fadeIn(tween(650, delayMillis = 120)) + slideInVertically(tween(650, delayMillis = 120)) { 48 }
            ) {
                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 16.dp,
                    border = BorderStroke(1.dp, Color(0xFFE0E7FF)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Error & Success Status Banners
                        if (!displayedError.isNullOrBlank()) {
                            Surface(
                                color = RoseError.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, RoseError.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_error_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = RoseError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = displayedError,
                                        fontSize = 12.sp,
                                        color = RoseError,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        if (!successMessage.isNullOrBlank()) {
                            Surface(
                                color = EmeraldSuccess.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_success_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldSuccess,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = successMessage.orEmpty(),
                                        fontSize = 12.sp,
                                        color = RoyalBlueDeep,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        AnimatedContent(
                            targetState = uiMode,
                            label = "auth_mode_transition"
                        ) { mode ->
                            when (mode) {
                                AuthUiMode.LANDING -> {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = "Sign in to access your studio",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = RoyalBlueDeep,
                                            textAlign = TextAlign.Center
                                        )

                                        Text(
                                            text = "Create viral videos, scripts, social captions, and affiliate campaigns synced securely to your account.",
                                            fontSize = 13.sp,
                                            lineHeight = 19.sp,
                                            color = TextSecondaryLight,
                                            textAlign = TextAlign.Center
                                        )

                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            WelcomeHighlightRow(
                                                icon = Icons.Default.MovieCreation,
                                                title = "AI Videos, Scripts & Teleprompter",
                                                accent = VibrantPurple
                                            )
                                            WelcomeHighlightRow(
                                                icon = Icons.AutoMirrored.Filled.TrendingUp,
                                                title = "Viral Hooks, Auditor & Affiliate Suite",
                                                accent = ElectricBlue
                                            )
                                            WelcomeHighlightRow(
                                                icon = Icons.Default.VerifiedUser,
                                                title = "Email, Google & Guest Studio Access",
                                                accent = GoldAccentDeep
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(2.dp))

                                        // 1. Continue with Email
                                        Button(
                                            onClick = { switchMode(AuthUiMode.EMAIL_LOGIN) },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(16.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = VibrantPurple,
                                                contentColor = Color.White
                                            ),
                                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("continue_with_email_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Email,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Continue with Email",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }

                                        // 2. Create New Account
                                        OutlinedButton(
                                            onClick = { switchMode(AuthUiMode.EMAIL_SIGN_UP) },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.5.dp, ElectricBlue),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = ElectricBlue.copy(alpha = 0.08f),
                                                contentColor = RoyalBluePrimary
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("create_account_nav_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PersonAdd,
                                                contentDescription = null,
                                                tint = RoyalBluePrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Create New Account",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = RoyalBluePrimary
                                            )
                                        }

                                        // 3. Continue with Google (Gold/Yellow Theme Accent)
                                        Button(
                                            onClick = {
                                                val currentActivity = activity ?: context.findActivity()
                                                if (currentActivity == null) {
                                                    localErrorMessage = "Unable to start Google Sign-In in the current window."
                                                    return@Button
                                                }
                                                localErrorMessage = null
                                                successMessage = null
                                                activeActionLabel = "Connecting Google Account..."
                                                AuthManager.signInWithGoogle(
                                                    activity = currentActivity,
                                                    onSuccess = { profile ->
                                                        Toast.makeText(
                                                            context.applicationContext,
                                                            "Welcome, ${profile.name}!",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                        onAuthenticated()
                                                    },
                                                    onError = { message ->
                                                        localErrorMessage = message
                                                    }
                                                )
                                            },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(16.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = GoldAccent,
                                                contentColor = RoyalBlueDeep,
                                                disabledContainerColor = GoldAccent.copy(alpha = 0.65f),
                                                disabledContentColor = RoyalBlueDeep
                                            ),
                                            elevation = ButtonDefaults.buttonElevation(
                                                defaultElevation = 5.dp,
                                                pressedElevation = 2.dp
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 54.dp)
                                                .testTag("google_auth_btn")
                                        ) {
                                            if (isLoading && activeActionLabel.contains("Google")) {
                                                CircularProgressIndicator(
                                                    color = RoyalBlueDeep,
                                                    strokeWidth = 2.5.dp,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = activeActionLabel,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = RoyalBlueDeep
                                                )
                                            } else {
                                                Surface(
                                                    color = Color.White,
                                                    shape = CircleShape,
                                                    shadowElevation = 2.dp,
                                                    modifier = Modifier.size(26.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            text = "G",
                                                            fontSize = 15.sp,
                                                            fontWeight = FontWeight.Black,
                                                            color = Color(0xFF4285F4)
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = "Continue with Google",
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = RoyalBlueDeep
                                                )
                                            }
                                        }

                                        // 4. Continue as Guest (Firebase Anonymous Auth)
                                        OutlinedButton(
                                            onClick = {
                                                localErrorMessage = null
                                                successMessage = null
                                                activeActionLabel = "Starting Guest Preview..."
                                                AuthManager.signInAsGuest(
                                                    onSuccess = {
                                                        Toast.makeText(
                                                            context.applicationContext,
                                                            "Guest preview started! Upgrade anytime to keep your data.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                        onAuthenticated()
                                                    },
                                                    onError = { message ->
                                                        localErrorMessage = message
                                                    }
                                                )
                                            },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, VibrantPurple.copy(alpha = 0.35f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = LightCanvasBg,
                                                contentColor = RoyalBlueDeep
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 50.dp)
                                                .testTag("continue_as_guest_btn")
                                        ) {
                                            if (isLoading && activeActionLabel.contains("Guest")) {
                                                CircularProgressIndicator(
                                                    color = VibrantPurple,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = activeActionLabel,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = RoyalBlueDeep
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.Explore,
                                                    contentDescription = null,
                                                    tint = VibrantPurple,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Continue as Guest",
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = RoyalBlueDeep
                                                )
                                            }
                                        }
                                    }
                                }

                                AuthUiMode.EMAIL_LOGIN -> {
                                    fun submitLogin() {
                                        keyboardController?.hide()
                                        localErrorMessage = null
                                        successMessage = null
                                        activeActionLabel = "Signing in..."
                                        AuthManager.signInWithEmail(
                                            email = email,
                                            password = password,
                                            onSuccess = { profile ->
                                                Toast.makeText(
                                                    context.applicationContext,
                                                    "Welcome back, ${profile.name}!",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                onAuthenticated()
                                            },
                                            onError = { err -> localErrorMessage = err }
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        AuthSubHeader(
                                            title = "Sign In with Email",
                                            subtitle = "Access your AI Pro oo1 studio & saved campaigns.",
                                            onBack = { switchMode(AuthUiMode.LANDING) },
                                            enabled = !isLoading
                                        )

                                        OutlinedTextField(
                                            value = email,
                                            onValueChange = { email = it; localErrorMessage = null },
                                            label = { Text("Email Address") },
                                            singleLine = true,
                                            enabled = !isLoading,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Email,
                                                imeAction = ImeAction.Next
                                            ),
                                            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = VibrantPurple) },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("login_email_input")
                                        )

                                        OutlinedTextField(
                                            value = password,
                                            onValueChange = { password = it; localErrorMessage = null },
                                            label = { Text("Password") },
                                            singleLine = true,
                                            enabled = !isLoading,
                                            visualTransformation = if (showLoginPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Password,
                                                imeAction = ImeAction.Done
                                            ),
                                            keyboardActions = KeyboardActions(onDone = { submitLogin() }),
                                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = VibrantPurple) },
                                            trailingIcon = {
                                                IconButton(onClick = { showLoginPassword = !showLoginPassword }) {
                                                    Icon(
                                                        imageVector = if (showLoginPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = if (showLoginPassword) "Hide password" else "Show password"
                                                    )
                                                }
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("login_password_input")
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(
                                                onClick = { switchMode(AuthUiMode.FORGOT_PASSWORD) },
                                                enabled = !isLoading,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("forgot_password_nav_btn")
                                            ) {
                                                Text(
                                                    text = "Forgot Password?",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = RoyalBluePrimary
                                                )
                                            }
                                        }

                                        Button(
                                            onClick = { submitLogin() },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(16.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = VibrantPurple,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("email_login_submit_btn")
                                        ) {
                                            if (isLoading) {
                                                CircularProgressIndicator(
                                                    color = Color.White,
                                                    strokeWidth = 2.5.dp,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(activeActionLabel, fontWeight = FontWeight.Bold)
                                            } else {
                                                Text(
                                                    text = "Continue with Email",
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "New to AI Pro oo1?",
                                                fontSize = 12.sp,
                                                color = TextSecondaryLight
                                            )
                                            TextButton(
                                                onClick = { switchMode(AuthUiMode.EMAIL_SIGN_UP) },
                                                enabled = !isLoading,
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(
                                                    text = "Create New Account",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = VibrantPurple
                                                )
                                            }
                                        }
                                    }
                                }

                                AuthUiMode.EMAIL_SIGN_UP -> {
                                    val strength = remember(password) {
                                        AuthValidation.evaluatePasswordStrength(password)
                                    }
                                    val passwordsMatch = confirmPassword.isNotEmpty() && password == confirmPassword

                                    fun submitSignUp() {
                                        keyboardController?.hide()
                                        localErrorMessage = null
                                        successMessage = null
                                        activeActionLabel = "Creating Account..."
                                        AuthManager.signUpWithEmail(
                                            fullName = fullName,
                                            email = email,
                                            password = password,
                                            confirmPassword = confirmPassword,
                                            onSuccess = { _, msg ->
                                                Toast.makeText(
                                                    context.applicationContext,
                                                    msg,
                                                    Toast.LENGTH_LONG
                                                ).show()
                                                onAuthenticated()
                                            },
                                            onError = { err -> localErrorMessage = err }
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AuthSubHeader(
                                            title = "Create New Account",
                                            subtitle = "Register with Firebase Auth and verify your email.",
                                            onBack = { switchMode(AuthUiMode.LANDING) },
                                            enabled = !isLoading
                                        )

                                        OutlinedTextField(
                                            value = fullName,
                                            onValueChange = { fullName = it; localErrorMessage = null },
                                            label = { Text("Full Name") },
                                            singleLine = true,
                                            enabled = !isLoading,
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = VibrantPurple) },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("signup_name_input")
                                        )

                                        OutlinedTextField(
                                            value = email,
                                            onValueChange = { email = it; localErrorMessage = null },
                                            label = { Text("Email Address") },
                                            singleLine = true,
                                            enabled = !isLoading,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Email,
                                                imeAction = ImeAction.Next
                                            ),
                                            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = VibrantPurple) },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("signup_email_input")
                                        )

                                        OutlinedTextField(
                                            value = password,
                                            onValueChange = { password = it; localErrorMessage = null },
                                            label = { Text("Password") },
                                            singleLine = true,
                                            enabled = !isLoading,
                                            visualTransformation = if (showSignupPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Password,
                                                imeAction = ImeAction.Next
                                            ),
                                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = VibrantPurple) },
                                            trailingIcon = {
                                                IconButton(onClick = { showSignupPassword = !showSignupPassword }) {
                                                    Icon(
                                                        imageVector = if (showSignupPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = if (showSignupPassword) "Hide password" else "Show password"
                                                    )
                                                }
                                            },
                                            supportingText = {
                                                val color = when (strength) {
                                                    PasswordStrength.STRONG -> EmeraldSuccess
                                                    PasswordStrength.MEDIUM -> AmberWarning
                                                    PasswordStrength.WEAK -> RoseError
                                                    PasswordStrength.EMPTY -> TextSecondaryLight
                                                }
                                                Text(
                                                    text = if (password.isEmpty()) "Min 8 characters with letters and numbers" else strength.label,
                                                    color = color,
                                                    fontSize = 11.sp
                                                )
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("signup_password_input")
                                        )

                                        OutlinedTextField(
                                            value = confirmPassword,
                                            onValueChange = { confirmPassword = it; localErrorMessage = null },
                                            label = { Text("Confirm Password") },
                                            singleLine = true,
                                            enabled = !isLoading,
                                            visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Password,
                                                imeAction = ImeAction.Done
                                            ),
                                            keyboardActions = KeyboardActions(onDone = { submitSignUp() }),
                                            leadingIcon = { Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = VibrantPurple) },
                                            trailingIcon = {
                                                IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                                                    Icon(
                                                        imageVector = if (showConfirmPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = if (showConfirmPassword) "Hide password" else "Show password"
                                                    )
                                                }
                                            },
                                            supportingText = if (confirmPassword.isNotEmpty()) {
                                                {
                                                    Text(
                                                        text = if (passwordsMatch) "Passwords match" else "Passwords do not match",
                                                        color = if (passwordsMatch) EmeraldSuccess else RoseError,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            } else null,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("signup_confirm_password_input")
                                        )

                                        Button(
                                            onClick = { submitSignUp() },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(16.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = GoldAccent,
                                                contentColor = RoyalBlueDeep
                                            ),
                                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("signup_submit_btn")
                                        ) {
                                            if (isLoading) {
                                                CircularProgressIndicator(
                                                    color = RoyalBlueDeep,
                                                    strokeWidth = 2.5.dp,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(activeActionLabel, fontWeight = FontWeight.ExtraBold, color = RoyalBlueDeep)
                                            } else {
                                                Text(
                                                    text = "Create New Account",
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = RoyalBlueDeep
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Already registered?",
                                                fontSize = 12.sp,
                                                color = TextSecondaryLight
                                            )
                                            TextButton(
                                                onClick = { switchMode(AuthUiMode.EMAIL_LOGIN) },
                                                enabled = !isLoading,
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(
                                                    text = "Continue with Email",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = RoyalBluePrimary
                                                )
                                            }
                                        }
                                    }
                                }

                                AuthUiMode.FORGOT_PASSWORD -> {
                                    fun submitReset() {
                                        keyboardController?.hide()
                                        localErrorMessage = null
                                        successMessage = null
                                        activeActionLabel = "Sending Reset Email..."
                                        AuthManager.sendPasswordResetEmail(
                                            email = email,
                                            onSuccess = { msg -> successMessage = msg },
                                            onError = { err -> localErrorMessage = err }
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        AuthSubHeader(
                                            title = "Reset Your Password",
                                            subtitle = "Enter your registered email address to receive a password reset link.",
                                            onBack = { switchMode(AuthUiMode.EMAIL_LOGIN) },
                                            enabled = !isLoading
                                        )

                                        OutlinedTextField(
                                            value = email,
                                            onValueChange = { email = it; localErrorMessage = null },
                                            label = { Text("Registered Email Address") },
                                            singleLine = true,
                                            enabled = !isLoading,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Email,
                                                imeAction = ImeAction.Done
                                            ),
                                            keyboardActions = KeyboardActions(onDone = { submitReset() }),
                                            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = RoyalBluePrimary) },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("forgot_email_input")
                                        )

                                        Button(
                                            onClick = { submitReset() },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(16.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = RoyalBluePrimary,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("forgot_submit_btn")
                                        ) {
                                            if (isLoading) {
                                                CircularProgressIndicator(
                                                    color = Color.White,
                                                    strokeWidth = 2.5.dp,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(activeActionLabel, fontWeight = FontWeight.Bold)
                                            } else {
                                                Text(
                                                    text = "Send Password Reset Email",
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                )
                                            }
                                        }

                                        TextButton(
                                            onClick = { switchMode(AuthUiMode.EMAIL_LOGIN) },
                                            enabled = !isLoading,
                                            modifier = Modifier
                                                .align(Alignment.CenterHorizontally)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                text = "Back to Email Sign In",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = VibrantPurple
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = VibrantPurple,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Powered by Firebase Authentication",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondaryLight
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = VibrantPurple,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Secure token verification • Passwords are never stored",
                    fontSize = 11.sp,
                    color = TextSecondaryLight,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun AuthSubHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    enabled: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onBack,
                enabled = enabled,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("auth_subview_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = RoyalBlueDeep
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = RoyalBlueDeep
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = TextSecondaryLight,
                    lineHeight = 16.sp
                )
            }
        }
        HorizontalDivider(color = Color(0xFFE0E7FF))
    }
}

@Composable
private fun WelcomeHighlightRow(
    icon: ImageVector,
    title: String,
    accent: Color
) {
    Surface(
        color = LightCanvasBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFFE0E7FF)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(accent.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(17.dp)
                )
            }
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = RoyalBlueDeep
            )
        }
    }
}
