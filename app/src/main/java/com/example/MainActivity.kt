package com.example

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubble
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.ChatCoachScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ScanScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.CalAILime
import com.example.ui.theme.CalAIBlack
import com.example.ui.theme.CalAICard
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.ScanViewModel
import com.example.ui.viewmodel.CoachViewModel
import com.example.ui.viewmodel.ProfileViewModel
import com.google.android.gms.tasks.Task
import com.google.android.play.core.integrity.IntegrityManager
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import com.google.android.play.core.review.ReviewInfo
import com.google.android.play.core.review.ReviewManager
import com.google.android.play.core.review.ReviewManagerFactory
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

sealed class Screen(
    val route: String,
    val title: String,
    val filledIcon: ImageVector,
    val outlinedIcon: ImageVector
) {
    object Dashboard : Screen("dashboard", "Dashboard", Icons.Filled.Home, Icons.Outlined.Home)
    object Scan : Screen("scan", "AI Scan", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome)
    object Coach : Screen("coach", "AI Coach", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubble)
    object Profile : Screen("profile", "Profile", Icons.Filled.Person, Icons.Outlined.Person)
}

@Composable
fun MainAppLayout(
    authViewModel: AuthViewModel,
    windowInsetsController: WindowInsetsControllerCompat
) {
    val currentUser by authViewModel.currentUser.collectAsState()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    if (currentUser == null) {
        AuthScreen(viewModel = authViewModel)
    } else {
        val navController = rememberNavController()
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route

        val navItems = listOf(
            Screen.Dashboard,
            Screen.Scan,
            Screen.Coach,
            Screen.Profile
        )

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsetsCompat.Type.systemBars()),
            bottomBar = {
                NavigationBar(
                    containerColor = Color(0xFF09090B),
                    contentColor = Color.White,
                    modifier = Modifier.windowInsetsPadding(WindowInsetsCompat.Type.navigationBars())
                ) {
                    navItems.forEach { screen ->
                        val selected = currentRoute == screen.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (currentRoute != screen.route) {
                                    navController.navigate(screen.route) {
                                        popUpTo(navController.graph.startDestinationId) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) screen.filledIcon else screen.outlinedIcon,
                                    contentDescription = screen.title,
                                    tint = if (selected) CalAILime else Color(0xFF71717A)
                                )
                            },
                            label = {
                                Text(
                                    text = screen.title,
                                    color = if (selected) Color.White else Color(0xFF71717A),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = CalAILime.copy(alpha = 0.12f)
                            ),
                            modifier = Modifier.testTag("nav_item_${screen.route}")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CalAIBlack)
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = Screen.Dashboard.route
                ) {
                    composable(Screen.Dashboard.route) {
                        val dashboardViewModel: DashboardViewModel = viewModel()
                        DashboardScreen(
                            viewModel = dashboardViewModel,
                            onNavigateToScan = {
                                navController.navigate(Screen.Scan.route) {
                                    popUpTo(navController.graph.startDestinationId) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                    composable(Screen.Scan.route) {
                        val scanViewModel: ScanViewModel = viewModel()
                        ScanScreen(viewModel = scanViewModel)
                    }
                    composable(Screen.Coach.route) {
                        val coachViewModel: CoachViewModel = viewModel()
                        ChatCoachScreen(viewModel = coachViewModel)
                    }
                    composable(Screen.Profile.route) {
                        val profileViewModel: ProfileViewModel = viewModel()
                        ProfileScreen(
                            viewModel = profileViewModel,
                            onLogout = { authViewModel.logoutUser() }
                        )
                    }
                }
            }
        }
    }
}

class MainActivity : ComponentActivity() {

    private lateinit var windowInsetsController: WindowInsetsControllerCompat
    private lateinit var integrityManager: IntegrityManager
    private lateinit var reviewManager: ReviewManager
    private var reviewInfo: ReviewInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Install Splash Screen before super.onCreate()
        val splashScreen = SplashScreen.installSplashScreen()
        splashScreen.setKeepOnScreenCondition { false }

        super.onCreate(savedInstanceState)

        // Edge-to-edge setup
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Window insets controller for system bars
        windowInsetsController = WindowInsetsControllerCompat(window, window.decorView)
        windowInsetsController.isAppearanceLightStatusBars = false
        windowInsetsController.isAppearanceLightNavigationBars = false

        // System bar colors
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        // Initialize Play Integrity
        integrityManager = IntegrityManagerFactory.create(this)

        // Initialize In-App Review
        reviewManager = ReviewManagerFactory.create(this)
        requestReviewInfo()

        // Handle app shortcuts
        handleAppShortcuts(intent)

        setContent {
            MyApplicationTheme {
                val authViewModel: AuthViewModel = viewModel()
                MainAppLayout(authViewModel = authViewModel, windowInsetsController = windowInsetsController)
            }
        }

        // Perform Play Integrity check
        performIntegrityCheck()

        // Schedule in-app review prompt after user engagement
        scheduleReviewPrompt()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAppShortcuts(intent)
    }

    private fun handleAppShortcuts(intent: Intent) {
        val action = intent.action
        if (Intent.ACTION_VIEW == action) {
            val shortcutId = intent.getStringExtra("android.intent.extra.shortcut.NAME") ?: ""
            when (shortcutId) {
                "quick_log" -> {
                    // Navigate to dashboard with quick log focus
                }
                "scan_food" -> {
                    // Navigate to scan screen
                }
                "log_weight" -> {
                    // Navigate to profile weight section
                }
                "water_log" -> {
                    // Navigate to dashboard water section
                }
            }
        }
    }

    private fun performIntegrityCheck() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val request = IntegrityTokenRequest.builder()
                    .setRequestHash("nonce_${System.currentTimeMillis()}")
                    .build()

                val tokenResponse = integrityManager.requestIntegrityToken(request).await()
                val token = tokenResponse.token()
                Log.d("PlayIntegrity", "Integrity token received: ${token.length} chars")

                // Optionally send token to backend for verification
                // verifyIntegrityTokenOnServer(token)

            } catch (e: Exception) {
                Log.e("PlayIntegrity", "Integrity check failed", e)
                // Handle integrity failure - could show dialog or limit features
                runOnUiThread {
                    // showIntegrityErrorDialog()
                }
            }
        }
    }

    private fun requestReviewInfo() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val request = reviewManager.requestReviewFlow()
                val result = request.await()
                reviewInfo = result
                Log.d("InAppReview", "Review info ready")
            } catch (e: Exception) {
                Log.w("InAppReview", "Review info not available", e)
            }
        }
    }

    private fun scheduleReviewPrompt() {
        // Show review prompt after user has logged 5 meals or after 3 days
        lifecycleScope.launch(Dispatchers.IO) {
            // In a real app, check SharedPreferences for engagement metrics
            // For now, delay by 30 seconds for testing
            kotlinx.coroutines.delay(30_000)
            launchReviewIfNeeded()
        }
    }

    private fun launchReviewIfNeeded() {
        reviewInfo?.let { info ->
            runOnUiThread {
                val flow = reviewManager.launchReviewFlow(this, info)
                flow.addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        Log.d("InAppReview", "Review flow completed")
                    } else {
                        Log.w("InAppReview", "Review flow failed", task.exception)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-check integrity on resume
        performIntegrityCheck()
    }
}