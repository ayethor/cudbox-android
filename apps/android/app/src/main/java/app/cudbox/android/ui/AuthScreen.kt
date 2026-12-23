package app.cudbox.android.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cudbox.android.R
import app.cudbox.android.data.LoginProvider
import androidx.activity.compose.BackHandler

@Composable
fun AuthScreen(
    busy: Boolean, error: String?, onSubmit: (String, String, Boolean) -> Unit,
    onForgot: (String) -> Unit, onClearError: () -> Unit, onLegal: (String) -> Unit,
    providers: List<LoginProvider> = emptyList(), onProvider: (String) -> Unit = {},
    browserLogin: Boolean = false, onCancelBrowser: () -> Unit = {}, onTheme: () -> Unit = {},
) {
    var register by rememberSaveable { mutableStateOf(false) }
    var emailOpen by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val motion = LocalMotionAllowed.current
    val density = LocalDensity.current
    BackHandler(emailOpen && !busy) { emailOpen = false; password = ""; confirmation = ""; localError = null; onClearError() }
    val submit = {
        focus.clearFocus()
        if (register && password != confirmation) localError = "Пароли не совпадают"
        else onSubmit(email, password, register)
    }
    Box(Modifier.fillMaxSize().background(CudColors.Canvas).safeDrawingPadding().imePadding()) {
        IconButton(onClick = onTheme, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
            Icon(if (LocalDarkTheme.current) CudIcons.LightMode else CudIcons.DarkMode,
                if (LocalDarkTheme.current) "Светлая тема" else "Тёмная тема", tint = CudColors.Muted, modifier = Modifier.size(20.dp))
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            val short = maxHeight < 600.dp
            val needsScroll = maxHeight < 460.dp || density.fontScale > 1.3f
            Column(Modifier.align(Alignment.Center).widthIn(max = 360.dp).fillMaxWidth()
                .then(if (needsScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(vertical = if (short) 12.dp else 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!short || !emailOpen) {
                    Row(Modifier.align(Alignment.Start), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        CloudLogo(Modifier.size(38.dp, 29.dp))
                        Text("CudBox", fontFamily = MiSans, style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.height(if (short) 22.dp else 36.dp))
                }
                Text(if (browserLogin) "Вход в браузере" else if (register) "Создать аккаунт" else "Войти в CudBox", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.align(Alignment.Start))
                if (!emailOpen && !browserLogin) Text("Ваши файлы и пространства — на всех устройствах.", style = MaterialTheme.typography.bodyLarge, color = CudColors.Muted, modifier = Modifier.align(Alignment.Start).padding(top = 10.dp))
                Spacer(Modifier.height(if (short) 18.dp else 26.dp))
                AnimatedContent(targetState = when { browserLogin -> "browser"; emailOpen -> "email"; else -> "methods" },
                    transitionSpec = { if (motion) (fadeIn(tween(180)) + slideInVertically { it / 20 }) togetherWith fadeOut(tween(100))
                        else EnterTransition.None togetherWith ExitTransition.None }, label = "auth.methods") { stage ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (stage == "browser") {
                            StateIllustration("mail", Modifier.size(140.dp, 110.dp))
                            Text("Завершите вход в браузере и разрешите передать его приложению.", textAlign = TextAlign.Center, color = CudColors.Muted, style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = onCancelBrowser, modifier = Modifier.padding(top = 16.dp)) { Text("Отменить вход") }
                        } else if (stage == "methods") {
                            Button(onClick = { emailOpen = true }, enabled = !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text("Продолжить с почтой") }
                            Row(Modifier.padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                HorizontalDivider(Modifier.weight(1f), color = CudColors.Line)
                                Text("ИЛИ", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                                HorizontalDivider(Modifier.weight(1f), color = CudColors.Line)
                            }
                            val options = providers.ifEmpty { listOf(LoginProvider("google", "Google", true), LoginProvider("github", "GitHub", true), LoginProvider("discord", "Discord", true)) }
                            options.forEach { provider ->
                                OutlinedButton(onClick = { onProvider(provider.id) }, enabled = !busy && provider.enabled,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, CudColors.Line),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CudColors.Ink, containerColor = CudColors.Canvas)) {
                                    Image(painterResource(when (provider.id) { "google" -> R.drawable.provider_google; "github" -> R.drawable.provider_github; else -> R.drawable.provider_discord }), null,
                                        Modifier.size(19.dp), colorFilter = if (provider.id == "github" && LocalDarkTheme.current) ColorFilter.tint(Color.White) else null)
                                    Spacer(Modifier.width(12.dp)); Text("Продолжить через ${provider.label}")
                                }
                            }
                        } else {
                            TextButton(onClick = { emailOpen = false; password = ""; confirmation = ""; localError = null; onClearError() }, modifier = Modifier.align(Alignment.Start), contentPadding = PaddingValues(0.dp)) {
                                Icon(CudIcons.ArrowBack, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); Text("Все способы входа")
                            }
                            OutlinedTextField(email, { email = it; onClearError() }, Modifier.fillMaxWidth(), label = { Text("Почта") },
                                singleLine = true, enabled = !busy, shape = RoundedCornerShape(10.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
                            Spacer(Modifier.height(10.dp))
                            PasswordField(password, { password = it; localError = null; onClearError() }, "Пароль", !busy,
                                visible, { visible = !visible }, if (register) ImeAction.Next else ImeAction.Done, submit)
                            if (register) {
                                Spacer(Modifier.height(8.dp))
                                Text("От 8 символов и хотя бы одна цифра", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, modifier = Modifier.align(Alignment.Start))
                                Spacer(Modifier.height(8.dp))
                                PasswordField(confirmation, { confirmation = it; localError = null }, "Повторите пароль", !busy, visible, { visible = !visible }, ImeAction.Done, submit)
                            } else TextButton(onClick = { focus.clearFocus(); onForgot(email) }, enabled = !busy, modifier = Modifier.align(Alignment.End)) { Text("Забыли пароль?") }
                            val message = localError ?: error
                            if (message != null) Text(message, color = CudColors.Error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = submit, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                                else Text(if (register) "Создать аккаунт" else "Войти")
                            }
                        }
                    }
                }
                if (!browserLogin) {
                    if (!emailOpen && error != null) Text(error, color = CudColors.Error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                    TextButton(onClick = { register = !register; password = ""; confirmation = ""; localError = null; onClearError() }, enabled = !busy, modifier = Modifier.padding(top = 14.dp)) {
                        Text(if (register) "Уже есть аккаунт? Войти" else "Нет аккаунта? Зарегистрироваться")
                    }
                    if (!short) {
                        Spacer(Modifier.height(28.dp))
                        Text("Продолжая, вы принимаете условия сервиса и политику конфиденциальности.", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            TextButton(onClick = { onLegal("terms") }, contentPadding = PaddingValues(0.dp)) { Text("Условия", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted) }
                            TextButton(onClick = { onLegal("privacy") }, contentPadding = PaddingValues(0.dp)) { Text("Конфиденциальность", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String, enabled: Boolean,
    visible: Boolean, toggle: () -> Unit, action: ImeAction = ImeAction.Done, onDone: () -> Unit = {}) {
    OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, enabled = enabled,
        singleLine = true, shape = RoundedCornerShape(10.dp), visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = action),
        keyboardActions = KeyboardActions(onDone = { if (enabled) onDone() }),
        trailingIcon = { IconButton(onClick = toggle) { Icon(if (visible) CudIcons.VisibilityOff else CudIcons.Visibility,
            if (visible) "Скрыть пароль" else "Показать пароль", Modifier.size(20.dp)) } })
}
