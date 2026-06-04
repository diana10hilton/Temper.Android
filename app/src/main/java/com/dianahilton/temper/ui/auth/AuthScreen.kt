package com.dianahilton.temper.ui.auth

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.dianahilton.temper.R
import kotlinx.coroutines.delay

// The auth screen is always the iOS dark-green treatment regardless of system
// theme, so these colors are fixed hex (from AuthView.swift), not Temper.colors.
private val AuthBg = Color(0xFF0A1A0F)
private val OnLight = Color(0xFF1E1208)
private val AuthErrorRed = Color(0xFFFF7070)
private val AuthGreen = Color(0xFF3D6647)
private val AuthPositive = Color(0xFF34C759)
private val FieldFill = Color.White.copy(alpha = 0.15f)
private val FieldStroke = Color.White.copy(alpha = 0.25f)
private val Hint = Color.White.copy(alpha = 0.5f)

private enum class AuthTab { SIGN_IN, SIGN_UP }

@Composable
fun AuthScreen(viewModel: AuthViewModel) {
    LightStatusBarIcons()

    var tab by rememberSaveable { mutableStateOf(AuthTab.SIGN_IN) }
    var showConfirmation by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(AuthBg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 24.dp)
                .padding(top = 48.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            // Logo + title
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo),
                    contentDescription = "Temper",
                    modifier = Modifier.size(90.dp).clip(CircleShape),
                )
                Text("Temper", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Text("Your chocolate journal", fontSize = 15.sp, color = Color.White.copy(alpha = 0.65f))
            }

            // Sign In / Sign Up toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.1f)),
            ) {
                TabButton("Sign In", tab == AuthTab.SIGN_IN) { tab = AuthTab.SIGN_IN; viewModel.clearError() }
                TabButton("Sign Up", tab == AuthTab.SIGN_UP) { tab = AuthTab.SIGN_UP; viewModel.clearError() }
            }

            if (tab == AuthTab.SIGN_IN) {
                SignInForm(viewModel)
            } else {
                SignUpForm(viewModel, onSignedUp = { showConfirmation = true })
            }

            Spacer(Modifier.height(48.dp))
        }
    }

    if (showConfirmation) {
        AlertDialog(
            onDismissRequest = { showConfirmation = false; tab = AuthTab.SIGN_IN },
            confirmButton = {
                TextButton(onClick = { showConfirmation = false; tab = AuthTab.SIGN_IN }) { Text("OK") }
            },
            title = { Text("Check Your Email") },
            text = {
                Text(
                    "We've sent you a confirmation email. Please check your inbox and click the " +
                        "link to verify your account, then sign in.",
                )
            },
        )
    }
}

@Composable
private fun SignInForm(vm: AuthViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showReset by rememberSaveable { mutableStateOf(false) }
    var resetEmail by rememberSaveable { mutableStateOf("") }
    var resetCode by rememberSaveable { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var resetStep by rememberSaveable { mutableIntStateOf(0) }
    var cooldown by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(cooldown) {
        if (cooldown > 0) {
            delay(1000)
            cooldown -= 1
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!showReset) {
            AuthField("Email or username", email, { email = it }, Icons.Filled.Person, keyboardType = KeyboardType.Email)
            AuthField("Password", password, { password = it }, Icons.Filled.Lock, secure = true)
            ErrorText(vm.error)
            AuthCTA("Sign In", vm.isLoading) { vm.signIn(email, password) }
            CenteredLink("Forgot password?") { resetEmail = email; showReset = true; vm.clearError() }
        } else when (resetStep) {
            0 -> {
                FormHeader("Reset Password", "We'll send a code to your email")
                AuthField("Email", resetEmail, { resetEmail = it }, Icons.Filled.Email, keyboardType = KeyboardType.Email)
                ErrorText(vm.error)
                AuthCTA(
                    label = if (cooldown > 0) "Resend in ${cooldown}s" else "Send Reset Code",
                    loading = vm.isLoading,
                    enabled = cooldown == 0,
                ) { vm.sendResetCode(resetEmail) { cooldown = 60; resetStep = 1 } }
                CenteredLink("Cancel") { showReset = false; vm.cancelReset() }
            }
            1 -> {
                FormHeader("Enter Reset Code", "Check your email for the 8-digit code")
                AuthField("8-digit code", resetCode, { resetCode = it }, Icons.Filled.Lock, keyboardType = KeyboardType.Number)
                ErrorText(vm.error)
                AuthCTA("Verify Code", vm.isLoading) { vm.verifyResetCode(resetEmail, resetCode) { resetStep = 2 } }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (cooldown > 0) "Resend in ${cooldown}s" else "Resend Code",
                        color = AuthGreen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(enabled = cooldown == 0) {
                            vm.sendResetCode(resetEmail) { cooldown = 60 }
                        },
                    )
                    Text(
                        text = "Cancel",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { resetStep = 0; showReset = false; vm.cancelReset() },
                    )
                }
            }
            else -> {
                FormHeader("Set New Password", "Choose a secure password")
                AuthField("New password (8+ chars)", newPassword, { newPassword = it }, Icons.Filled.Lock, secure = true)
                AuthField("Confirm password", confirmPassword, { confirmPassword = it }, Icons.Filled.Lock, secure = true)
                ErrorText(vm.error)
                AuthCTA("Update Password", vm.isLoading) {
                    when {
                        newPassword != confirmPassword -> vm.showError("Passwords don't match")
                        newPassword.length < 8 -> vm.showError("Password must be at least 8 characters")
                        else -> vm.updatePassword(newPassword) { showReset = false; resetStep = 0 }
                    }
                }
                CenteredLink("Cancel") { resetStep = 0; showReset = false; vm.cancelReset() }
            }
        }
    }
}

@Composable
private fun SignUpForm(vm: AuthViewModel, onSignedUp: () -> Unit) {
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AuthField("Username", username, { username = it; vm.onUsernameChanged(it) }, Icons.Filled.Person)
            UsernameStatusRow(vm.usernameStatus)
        }
        AuthField("Email", email, { email = it }, Icons.Filled.Email, keyboardType = KeyboardType.Email)
        AuthField("Password", password, { password = it }, Icons.Filled.Lock, secure = true)
        PasswordRuleRow(password)
        AuthField("Confirm password", confirm, { confirm = it }, Icons.Filled.Lock, secure = true)
        ErrorText(vm.error)
        AuthCTA(
            label = "Create Account",
            loading = vm.isLoading,
            enabled = vm.usernameStatus == UsernameStatus.AVAILABLE,
        ) {
            when {
                vm.usernameStatus != UsernameStatus.AVAILABLE -> vm.showError("Please choose an available username")
                password != confirm -> vm.showError("Passwords don't match")
                password.length < 8 -> vm.showError("Password must be at least 8 characters")
                else -> vm.signUp(email, password, username) { onSignedUp() }
            }
        }
    }
}

// ── Reusable pieces (ported from authField / authCTA / tabBtn) ──────────────────

@Composable
private fun RowScope.TabButton(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) Color.White else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) OnLight else Color.White.copy(alpha = 0.65f),
        )
    }
}

@Composable
private fun AuthField(
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    leading: ImageVector,
    secure: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(Color.White),
        visualTransformation = if (secure) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = KeyboardCapitalization.None,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(FieldFill)
            .border(1.dp, FieldStroke, RoundedCornerShape(14.dp))
            .padding(16.dp),
        decorationBox = { innerTextField ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    leading,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(22.dp),
                )
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = Hint, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    }
                    innerTextField()
                }
            }
        },
    )
}

@Composable
private fun AuthCTA(label: String, loading: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .alpha(if (enabled) 1f else 0.6f)
            .background(Color.White)
            .clickable(enabled = enabled && !loading) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(color = OnLight, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        } else {
            Text(label, color = OnLight, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun FormHeader(title: String, subtitle: String) {
    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
    Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
}

@Composable
private fun ErrorText(error: String?) {
    if (error != null) {
        Text(
            text = error,
            color = AuthErrorRed,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun CenteredLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.55f),
        fontSize = 13.sp,
        modifier = Modifier.clickable { onClick() },
    )
}

@Composable
private fun UsernameStatusRow(status: UsernameStatus) {
    Row(
        modifier = Modifier.fillMaxWidth().height(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (status) {
            UsernameStatus.IDLE -> {}
            UsernameStatus.CHECKING -> {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(12.dp))
                Text("Checking…", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
            }
            UsernameStatus.AVAILABLE -> StatusLine(Icons.Filled.CheckCircle, "Available", AuthPositive)
            UsernameStatus.TAKEN -> StatusLine(Icons.Filled.Close, "Already taken", AuthErrorRed)
            UsernameStatus.INVALID ->
                StatusLine(Icons.Filled.Warning, "Letters, numbers, underscores only (3+ chars)", AuthErrorRed)
            UsernameStatus.ERROR ->
                StatusLine(Icons.Filled.Warning, "Couldn't check availability. Check your connection.", AuthErrorRed)
        }
    }
}

@Composable
private fun PasswordRuleRow(password: String) {
    val ok = password.length >= 8
    val color = when {
        password.isEmpty() -> Color.White.copy(alpha = 0.4f)
        ok -> AuthPositive
        else -> AuthErrorRed
    }
    val icon = when {
        password.isEmpty() -> Icons.Filled.Info
        ok -> Icons.Filled.CheckCircle
        else -> Icons.Filled.Close
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
        Text("Must be at least 8 characters", color = color, fontSize = 12.sp)
    }
}

@Composable
private fun StatusLine(icon: ImageVector, text: String, color: Color) {
    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
    Text(text, color = color, fontSize = 12.sp)
}

/** The auth screen is always dark, so force light (white) status-bar icons while
 *  it's shown and restore the previous appearance on dispose. */
@Composable
private fun LightStatusBarIcons() {
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(Unit) {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            val previous = controller.isAppearanceLightStatusBars
            controller.isAppearanceLightStatusBars = false
            onDispose { controller.isAppearanceLightStatusBars = previous }
        }
    }
}
