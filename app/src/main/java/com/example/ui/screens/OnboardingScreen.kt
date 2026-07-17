package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.ui.theme.CalAICard
import com.example.ui.theme.CalAILime
import com.example.ui.theme.CalAIBlack
import com.example.ui.theme.CalAITextSecondary
import com.example.ui.theme.CalAITextMuted
import com.example.ui.theme.MyApplicationTheme
import androidx.activity.result.rememberLauncherForActivityResult
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("nutri_prefs", Context.MODE_PRIVATE) }
    val hasCompletedOnboarding = prefs.getBoolean("onboarding_completed", false)

    if (hasCompletedOnboarding) {
        onComplete()
        return
    }

    val pagerState = rememberPagerState(pageCount = 4)
    val currentPage by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && currentPage == 0) {
            hapticFeedback(context)
            scope.launch { pagerState.animateScrollToPage(1) }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && currentPage == 1) {
            hapticFeedback(context)
            scope.launch { pagerState.animateScrollToPage(2) }
        }
    }

    val animatedPage by animateFloatAsState(
        targetValue = currentPage.toFloat(),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 1000f)
    )

    val cameraPermissionGranted = remember {
        context.checkSelfPermission(Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    val notificationPermissionGranted = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true
    }

    Box(modifier = modifier.fillMaxSize().background(CalAIBlack)) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center
        ) {
            HorizontalPager(
                state = pagerState,
                pageCount = 4,
                modifier = Modifier.fillMaxSize(),
                onPageChanged = { currentPage = it }
            ) { page ->
                when (page) {
                    0 -> OnboardingPage1(
                        cameraPermissionGranted = cameraPermissionGranted,
                        onCameraPermissionClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        onSkip = { scope.launch { pagerState.animateScrollToPage(1) } }
                    )
                    1 -> OnboardingPage2(
                        notificationPermissionGranted = notificationPermissionGranted,
                        onNotificationPermissionClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onSkip = { scope.launch { pagerState.animateScrollToPage(2) } }
                    )
                    2 -> OnboardingPage3(onNext = { scope.launch { pagerState.animateScrollToPage(3) } })
                    3 -> OnboardingPage4(
                        onComplete = {
                            prefs.edit().putBoolean("onboarding_completed", true).apply()
                            onComplete()
                        }
                    )
                }
            }

            OnboardingPagerIndicator(
                pageCount = 4,
                animatedPage = animatedPage,
                onDotClick = { page ->
                    scope.launch { pagerState.animateScrollToPage(page) }
                }
            )

            if (currentPage < 3) {
                TextButton(onClick = { scope.launch { pagerState.animateScrollToPage(3) } }) {
                    Text(
                        text = "Skip",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = CalAILime
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

private fun hapticFeedback(context: Context) {
    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    if (vibrator.hasVibrator()) {
        vibrator.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingPage1(
    cameraPermissionGranted: Boolean,
    onCameraPermissionClick: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(CalAICard)
        ) {
            AnimatedIllustration(
                icon = Icons.Default.CameraAlt,
                tint = CalAILime,
                size = 96.dp
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        AnimatedText(text = "Snap. Analyze. Know.", style = TitleStyle)
        Spacer(modifier = Modifier.height(12.dp))
        AnimatedText(text = "Point your camera at any meal. Our AI instantly identifies foods, calculates macros, and logs it — all in under 2 seconds.", style = BodyStyle)

        Spacer(modifier = Modifier.height(40.dp))

        if (!cameraPermissionGranted) {
            PrimaryActionButton(
                onClick = onCameraPermissionClick,
                icon = Icons.Default.CameraAlt,
                text = "Allow Camera Access"
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Tap \"Allow\" when prompted",
                fontSize = 13.sp,
                color = CalAITextSecondary.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
        } else {
            PermissionGrantedCard(
                message = "Camera access granted ✓",
                onContinue = onSkip
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingPage2(
    notificationPermissionGranted: Boolean,
    onNotificationPermissionClick: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(CalAICard)
        ) {
            AnimatedIllustration(
                icon = Icons.Default.Sync,
                tint = CalAILime,
                size = 96.dp
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        AnimatedText(text = "Sync Everywhere", style = TitleStyle)
        Spacer(modifier = Modifier.height(12.dp))
        AnimatedText(text = "Your nutrition data stays in sync across all your devices. Cloud-first with local backup — works offline, syncs when online.", style = BodyStyle)

        Spacer(modifier = Modifier.height(40.dp))

        if (!notificationPermissionGranted) {
            PrimaryActionButton(
                onClick = onNotificationPermissionClick,
                icon = Icons.Default.Visibility,
                text = "Enable Smart Reminders"
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Get hydration nudges & meal logging reminders",
                fontSize = 13.sp,
                color = CalAITextSecondary.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
        } else {
            PermissionGrantedCard(
                message = "Notifications enabled ✓",
                onContinue = onSkip
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingPage3(
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(CalAICard)
        ) {
            AnimatedIllustration(
                icon = Icons.Default.Psychology,
                tint = CalAILime,
                size = 96.dp
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        AnimatedText(text = "Your 24/7 AI Coach", style = TitleStyle)
        Spacer(modifier = Modifier.height(12.dp))
        AnimatedText(text = "Ask anything — macros, meal ideas, fasting, supplements. Get instant, science-backed answers powered by Groq's lightning-fast LLMs.", style = BodyStyle)

        Spacer(modifier = Modifier.height(40.dp))

        PrimaryActionButton(
            onClick = onNext,
            icon = Icons.Default.ArrowForward,
            text = "Continue"
        )

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Set up your profile to unlock personalized coaching",
            fontSize = 13.sp,
            color = CalAITextSecondary.copy(alpha = 0.7f),
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingPage4(
    onComplete: () -> Unit
) {
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(CalAICard)
        ) {
            AnimatedIllustration(
                icon = Icons.Default.CheckCircle,
                tint = CalAILime,
                size = 80.dp
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        AnimatedText(text = "Ready to Start?", style = TitleStyle)
        Spacer(modifier = Modifier.height(12.dp))
        AnimatedText(text = "Create your secure profile to unlock personalized nutrition tracking, AI-powered food scanning, and 24/7 coaching.", style = BodyStyle)

        Spacer(modifier = Modifier.height(40.dp))

        PrimaryActionButton(
            onClick = onComplete,
            icon = Icons.Default.ArrowForward,
            text = "Create Profile"
        )

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { uriHandler.openUri("https://nutriai.app/privacy") }) {
                Text(
                    text = "Privacy Policy",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = CalAILime
                )
            }
            Text(
                text = " • ",
                fontSize = 13.sp,
                color = CalAITextSecondary.copy(alpha = 0.5f)
            )
            TextButton(onClick = { uriHandler.openUri("https://nutriai.app/terms") }) {
                Text(
                    text = "Terms of Service",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = CalAILime
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "By continuing, you agree to our Terms & Privacy Policy",
            fontSize = 11.sp,
            color = CalAITextSecondary.copy(alpha = 0.5f),
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrimaryActionButton(
    onClick: () -> Unit,
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = CalAILime,
            contentColor = CalAIBlack
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CalAIBlack,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = CalAIBlack
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionGrantedCard(
    message: String,
    onContinue: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CalAICard.copy(alpha = 0.8f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = CalAILime,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = message,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
            }
            Button(
                onClick = onContinue,
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = CalAILime,
                    contentColor = CalAIBlack
                )
            ) {
                Text("Continue", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun AnimatedIllustration(
    icon: ImageVector,
    tint: Color,
    size: androidx.compose.ui.unit.Dp
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}

@Composable
fun AnimatedText(text: String, style: TextStyle = BodyStyle) {
    Text(
        text = text,
        fontSize = style.fontSize,
        fontWeight = style.fontWeight,
        color = style.color,
        textAlign = style.textAlign,
        lineHeight = style.lineHeight
    )
}

data class TextStyle(
    val fontSize: androidx.compose.ui.unit.Sp,
    val fontWeight: FontWeight,
    val color: Color,
    val textAlign: TextAlign,
    val lineHeight: androidx.compose.ui.unit.Sp = 0.sp
)

val TitleStyle = TextStyle(
    fontSize = 28.sp,
    fontWeight = FontWeight.Black,
    color = Color.White,
    textAlign = TextAlign.Center
)

val BodyStyle = TextStyle(
    fontSize = 16.sp,
    fontWeight = FontWeight.Normal,
    color = CalAITextSecondary,
    textAlign = TextAlign.Center,
    lineHeight = 24.sp
)

@Composable
fun OnboardingPagerIndicator(
    pageCount: Int,
    animatedPage: Float,
    onDotClick: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        (0 until pageCount).forEach { index ->
            val progress = 1f - abs(animatedPage - index).coerceAtMost(1f)
            val width = animateDpAsState(
                targetValue = if (progress > 0.5f) 24.dp else 8.dp,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f)
            ).value
            val alpha = animateFloatAsState(
                targetValue = if (progress > 0.5f) 1f else 0.4f,
                animationSpec = tween(200)
            ).value

            Box(
                modifier = Modifier
                    .size(width, 8.dp)
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CalAILime.copy(alpha = alpha))
                    .weight(if (progress > 0.5f) 0.3f else 0.1f, fill = false)
                    .clickable { onDotClick(index) }
            )
        }
    }
}