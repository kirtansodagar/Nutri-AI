package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.viewmodel.ProfileViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SlateDark = Color(0xFF000000)
private val CardSlate = Color(0xFF0E0E10)
private val TextSecondaryDark = Color(0xFFA1A1AA)
private val EmeraldMint = Color(0xFFCCFF00)
private val DeepSkyBlue = Color(0xFF38BDF8)
private val CoralRed = Color(0xFFF87171)
private val AmberGold = Color(0xFFFB923C)
private val PurpleIndigo = Color(0xFF6366F1)

sealed interface TestingState {
    object Idle : TestingState
    object Testing : TestingState
    data class Success(val msg: String) : TestingState
    data class Error(val msg: String) : TestingState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val goal by viewModel.userGoal.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val aiLatencyMode by viewModel.aiLatencyMode.collectAsState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var weightStr by remember { mutableStateOf("") }
    var heightStr by remember { mutableStateOf("") }
    var ageStr by remember { mutableStateOf("") }
    var targetWeightStr by remember { mutableStateOf("") }

    var selectedGender by remember { mutableStateOf("Male") }
    var selectedActivityLevel by remember { mutableStateOf("Moderate") }
    var selectedGoalType by remember { mutableStateOf("Weight Loss") }

    var customApiKeyStr by remember { mutableStateOf("") }
    var groqApiKeyStr by remember { mutableStateOf("") }
    var preferredProvider by remember { mutableStateOf("groq") }
    var isGroqKeyVisible by remember { mutableStateOf(false) }

    var showSavedToast by remember { mutableStateOf(false) }
    var isApiKeyVisible by remember { mutableStateOf(false) }

    var testingState by remember { mutableStateOf<TestingState>(TestingState.Idle) }

    // Sync input states when Room goal is loaded
    LaunchedEffect(goal) {
        weightStr = goal.weightKg.toString()
        heightStr = goal.heightCm.toString()
        ageStr = goal.age.toString()
        targetWeightStr = goal.targetWeightKg.toString()
        selectedGender = goal.gender
        selectedActivityLevel = goal.activityLevel
        selectedGoalType = goal.goalType
        customApiKeyStr = goal.customApiKey
        groqApiKeyStr = goal.groqApiKey
        preferredProvider = goal.aiProvider
    }

    // Auto-dismiss saved toast after 4 seconds
    LaunchedEffect(showSavedToast) {
        if (showSavedToast) {
            delay(4000)
            showSavedToast = false
        }
    }

    // Live Calculations for Real-time math preview
    val liveWeight = weightStr.toDoubleOrNull() ?: 70.0
    val liveHeight = heightStr.toDoubleOrNull() ?: 175.0
    val liveAge = ageStr.toIntOrNull() ?: 25
    val liveGender = selectedGender
    val liveGoalType = selectedGoalType
    val liveActivityLevel = selectedActivityLevel

    // Mifflin-St Jeor Formula
    val liveBmr = if (liveGender.lowercase() == "male") {
        (10.0 * liveWeight) + (6.25 * liveHeight) - (5.0 * liveAge) + 5.0
    } else {
        (10.0 * liveWeight) + (6.25 * liveHeight) - (5.0 * liveAge) - 161.0
    }

    val liveMultiplier = when (liveActivityLevel.lowercase()) {
        "sedentary" -> 1.2
        "moderate" -> 1.55
        "active" -> 1.725
        else -> 1.375
    }
    val liveTdee = liveBmr * liveMultiplier

    val liveCalories = when (liveGoalType.lowercase()) {
        "weight loss" -> (liveTdee - 500).coerceAtLeast(1200.0).toInt()
        "muscle gain" -> (liveTdee + 350).toInt()
        else -> liveTdee.toInt()
    }

    val liveProtein = when (liveGoalType.lowercase()) {
        "weight loss" -> (2.0 * liveWeight).toInt()
        "muscle gain" -> (2.2 * liveWeight).toInt()
        else -> (1.6 * liveWeight).toInt()
    }

    val liveFat = ((liveCalories * 0.25) / 9.0).toInt()
    val liveCarbs = ((liveCalories - (liveProtein * 4) - (liveFat * 9)) / 4).coerceAtLeast(50)

    val isDirty = weightStr.toDoubleOrNull() != goal.weightKg ||
            heightStr.toDoubleOrNull() != goal.heightCm ||
            ageStr.toIntOrNull() != goal.age ||
            selectedGender != goal.gender ||
            selectedGoalType != goal.goalType ||
            selectedActivityLevel != goal.activityLevel ||
            targetWeightStr.toDoubleOrNull() != goal.targetWeightKg ||
            customApiKeyStr.trim() != goal.customApiKey.trim() ||
            groqApiKeyStr.trim() != goal.groqApiKey.trim() ||
            preferredProvider != goal.aiProvider

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SlateDark)
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Welcome Header & Visual Intro
        item {
            Spacer(modifier = Modifier.height(20.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                PurpleIndigo.copy(alpha = 0.2f),
                                DeepSkyBlue.copy(alpha = 0.15f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(colors = listOf(PurpleIndigo.copy(alpha = 0.3f), Color.Transparent)),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Profile Avatar Initials Frame
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        DeepSkyBlue,
                                        PurpleIndigo
                                    )
                                )
                            )
                            .border(width = 2.dp, color = Color.White.copy(alpha = 0.4f), shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (selectedGender.lowercase() == "female") "♀" else "♂",
                            fontSize = 32.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Black
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column {
                        Text(
                            text = "Nutri AI Premium Profile",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                letterSpacing = 0.5.sp
                            )
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldMint)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Active Target calculations synchronized",
                                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondaryDark, fontWeight = FontWeight.Medium)
                            )
                        }
                    }
                }
            }
        }

        // Live Macro Calculations Display
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (isDirty) AmberGold.copy(alpha = 0.4f) else EmeraldMint.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(24.dp)
                    ),
                colors = CardDefaults.cardColors(containerColor = CardSlate),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (isDirty) "Live Preview Targets" else "Current Saved Goals",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = if (isDirty) "Unsaved changes previewed below" else "Based on physical biometrics",
                                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondaryDark)
                            )
                        }

                        // Preview badge
                        if (isDirty) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AmberGold.copy(alpha = 0.15f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "⚡ Real-time recalculation",
                                    fontSize = 11.sp,
                                    color = AmberGold,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(EmeraldMint.copy(alpha = 0.15f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "✓ Synchronized",
                                    fontSize = 11.sp,
                                    color = EmeraldMint,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // 4-Column Grid for Calories & Macros
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val calories = if (isDirty) liveCalories else goal.targetCalories
                        val protein = if (isDirty) liveProtein else goal.targetProtein
                        val carbs = if (isDirty) liveCarbs else goal.targetCarbs
                        val fat = if (isDirty) liveFat else goal.targetFat

                        // Calorie Block
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldMint.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = EmeraldMint,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Calories",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark)
                            )
                            Text(
                                text = "$calories",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Black
                                )
                            )
                            Text(text = "kcal", style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark, fontSize = 10.sp))
                        }

                        // Protein Block
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(DeepSkyBlue.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.DirectionsRun,
                                    contentDescription = null,
                                    tint = DeepSkyBlue,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Protein",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark)
                            )
                            Text(
                                text = "${protein}g",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Black
                                )
                            )
                            Text(
                                text = "${protein * 4} kcal",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark, fontSize = 10.sp)
                            )
                        }

                        // Carbs Block
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(AmberGold.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RestaurantMenu,
                                    contentDescription = null,
                                    tint = AmberGold,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Carbs",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark)
                            )
                            Text(
                                text = "${carbs}g",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Black
                                )
                            )
                            Text(
                                text = "${carbs * 4} kcal",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark, fontSize = 10.sp)
                            )
                        }

                        // Fat Block
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(CoralRed.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WaterDrop,
                                    contentDescription = null,
                                    tint = CoralRed,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Fat",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark)
                            )
                            Text(
                                text = "${fat}g",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Black
                                )
                            )
                            Text(
                                text = "${fat * 9} kcal",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark, fontSize = 10.sp)
                            )
                        }
                    }

                    // TDEE Interactive Math Formula Explainer Dropdown
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SlateDark.copy(alpha = 0.6f))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = PurpleIndigo,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Auto-Calculation Breakdown (Mifflin-St Jeor Formula)",
                                    fontSize = 11.sp,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "BMR (Basal Metabolic Rate): ${liveBmr.toInt()} kcal (Internal cellular organs consumption)\n" +
                                        "TDEE (Total Expenditure): ${liveBmr.toInt()} × ${liveMultiplier} (Activity multiplier) = ${liveTdee.toInt()} kcal\n" +
                                        "Recommended Calorie Target: ${liveCalories} kcal based on $liveGoalType",
                                fontSize = 10.sp,
                                color = TextSecondaryDark,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }
        }

        // Physical Biometrics Inputs Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CardSlate),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(EmeraldMint.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = EmeraldMint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Physical Biometrics Profile",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    // Weight & Height
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = weightStr,
                            onValueChange = { weightStr = it },
                            label = { Text("Weight (kg)") },
                            leadingIcon = { Icon(imageVector = Icons.Default.MonitorWeight, contentDescription = null, tint = TextSecondaryDark) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_weight_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = EmeraldMint,
                                unfocusedBorderColor = TextSecondaryDark.copy(alpha = 0.3f),
                                focusedLabelColor = EmeraldMint,
                                unfocusedLabelColor = TextSecondaryDark
                            ),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = heightStr,
                            onValueChange = { heightStr = it },
                            label = { Text("Height (cm)") },
                            leadingIcon = { Icon(imageVector = Icons.Default.Straighten, contentDescription = null, tint = TextSecondaryDark) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = EmeraldMint,
                                unfocusedBorderColor = TextSecondaryDark.copy(alpha = 0.3f),
                                focusedLabelColor = EmeraldMint,
                                unfocusedLabelColor = TextSecondaryDark
                            ),
                            singleLine = true
                        )
                    }

                    // Age & Target Weight
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = ageStr,
                            onValueChange = { ageStr = it },
                            label = { Text("Age (years)") },
                            leadingIcon = { Icon(imageVector = Icons.Default.Cake, contentDescription = null, tint = TextSecondaryDark) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = EmeraldMint,
                                unfocusedBorderColor = TextSecondaryDark.copy(alpha = 0.3f),
                                focusedLabelColor = EmeraldMint,
                                unfocusedLabelColor = TextSecondaryDark
                            ),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = targetWeightStr,
                            onValueChange = { targetWeightStr = it },
                            label = { Text("Target Weight") },
                            leadingIcon = { Icon(imageVector = Icons.Default.Flag, contentDescription = null, tint = TextSecondaryDark) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = EmeraldMint,
                                unfocusedBorderColor = TextSecondaryDark.copy(alpha = 0.3f),
                                focusedLabelColor = EmeraldMint,
                                unfocusedLabelColor = TextSecondaryDark
                            ),
                            singleLine = true
                        )
                    }

                    // Gender Interactive Selector Cards
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Biological Sex profile",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark, fontWeight = FontWeight.Bold)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            listOf("Male", "Female").forEach { sex ->
                                val isSelected = selectedGender.lowercase() == sex.lowercase()
                                Card(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { selectedGender = sex }
                                        .border(
                                            width = 1.5.dp,
                                            color = if (isSelected) EmeraldMint else Color.Transparent,
                                            shape = RoundedCornerShape(16.dp)
                                        ),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) EmeraldMint.copy(alpha = 0.1f) else SlateDark
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = if (sex == "Male") Icons.Default.Male else Icons.Default.Female,
                                            contentDescription = null,
                                            tint = if (isSelected) EmeraldMint else TextSecondaryDark,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = sex,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = if (isSelected) Color.White else TextSecondaryDark,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Primary Goal Selectors
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Primary Nutrition Objective",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark, fontWeight = FontWeight.Bold)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple("Weight Loss", "Deficit (-500)", Icons.AutoMirrored.Filled.TrendingDown),
                                Triple("Maintain", "Balance (TDEE)", Icons.Default.Refresh),
                                Triple("Muscle Gain", "Surplus (+350)", Icons.AutoMirrored.Filled.TrendingUp)
                            ).forEach { (goalType, subtitle, icon) ->
                                val isSelected = selectedGoalType.lowercase() == goalType.lowercase()
                                Card(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { selectedGoalType = goalType }
                                        .border(
                                            width = 1.5.dp,
                                            color = if (isSelected) DeepSkyBlue else Color.Transparent,
                                            shape = RoundedCornerShape(16.dp)
                                        ),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) DeepSkyBlue.copy(alpha = 0.1f) else SlateDark
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = if (isSelected) DeepSkyBlue else TextSecondaryDark,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = goalType,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = if (isSelected) Color.White else TextSecondaryDark,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = TextSecondaryDark.copy(alpha = 0.6f),
                                                fontSize = 9.sp
                                            ),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Activity Level Selectors
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Daily Activity Multiplier",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondaryDark, fontWeight = FontWeight.Bold)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple("Sedentary", "1.2x (Desk)", Icons.Default.Bed),
                                Triple("Moderate", "1.55x (Active)", Icons.AutoMirrored.Filled.DirectionsWalk),
                                Triple("Active", "1.725x (Athlete)", Icons.Default.FlashOn)
                            ).forEach { (act, subtitle, icon) ->
                                val isSelected = selectedActivityLevel.lowercase() == act.lowercase()
                                Card(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { selectedActivityLevel = act }
                                        .border(
                                            width = 1.5.dp,
                                            color = if (isSelected) AmberGold else Color.Transparent,
                                            shape = RoundedCornerShape(16.dp)
                                        ),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) AmberGold.copy(alpha = 0.1f) else SlateDark
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = if (isSelected) AmberGold else TextSecondaryDark,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = act,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = if (isSelected) Color.White else TextSecondaryDark,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = TextSecondaryDark.copy(alpha = 0.6f),
                                                fontSize = 9.sp
                                            ),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Re-calculate & Save Button
                    Button(
                        onClick = {
                            val weight = weightStr.toDoubleOrNull() ?: goal.weightKg
                            val height = heightStr.toDoubleOrNull() ?: goal.heightCm
                            val age = ageStr.toIntOrNull() ?: goal.age
                            val targetWeight = targetWeightStr.toDoubleOrNull() ?: goal.targetWeightKg

                            viewModel.updateUserProfile(
                                weightKg = weight,
                                heightCm = height,
                                age = age,
                                gender = selectedGender,
                                activityLevel = selectedActivityLevel,
                                goalType = selectedGoalType,
                                targetWeightKg = targetWeight,
                                customApiKey = customApiKeyStr.trim(),
                                groqApiKey = groqApiKeyStr.trim(),
                                aiProvider = preferredProvider
                            )
                            focusManager.clearFocus()
                            showSavedToast = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("save_profile_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = Color.Black)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Recalculate & Synchronize Targets",
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                                color = Color.Black
                            )
                        }
                    }

                    // Save Confirm Feedback Banner
                    AnimatedVisibility(
                        visible = showSavedToast,
                        enter = fadeIn() + slideInVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(EmeraldMint.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                                .border(width = 1.dp, color = EmeraldMint.copy(alpha = 0.3f), shape = RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldMint)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Profile updated and local Room database synced!",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = EmeraldMint,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }
        }

        // AI Response latency settings card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = DeepSkyBlue.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(24.dp)
                    ),
                colors = CardDefaults.cardColors(containerColor = CardSlate),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(DeepSkyBlue.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = null,
                                tint = DeepSkyBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "AI Response Optimization",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    Text(
                        text = "Customize the balance between response depth and speed. Enable Ultra-Low Latency to compress network payloads and bypass artificial step delays.",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondaryDark, fontSize = 12.sp, lineHeight = 16.sp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Standard option Card
                        val isStandard = aiLatencyMode == "standard"
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isStandard) DeepSkyBlue.copy(alpha = 0.15f) else SlateDark)
                                .border(
                                    width = 1.5.dp,
                                    color = if (isStandard) DeepSkyBlue else Color.Transparent,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable { viewModel.updateAiLatencyMode("standard") }
                                .padding(14.dp)
                                .testTag("ai_opt_standard_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Standard Mode",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isStandard) Color.White else TextSecondaryDark
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Full Quality VLM\nLlama 3.3 70B / 3.2 Vision",
                                    fontSize = 10.sp,
                                    textAlign = TextAlign.Center,
                                    color = TextSecondaryDark.copy(alpha = 0.8f),
                                    lineHeight = 12.sp
                                )
                            }
                        }

                        // Low Latency option Card
                        val isLowLatency = aiLatencyMode == "low_latency"
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isLowLatency) EmeraldMint.copy(alpha = 0.15f) else SlateDark)
                                .border(
                                    width = 1.5.dp,
                                    color = if (isLowLatency) EmeraldMint else Color.Transparent,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable { viewModel.updateAiLatencyMode("low_latency") }
                                .padding(14.dp)
                                .testTag("ai_opt_low_latency_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Low Latency",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isLowLatency) Color.White else TextSecondaryDark
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Sub-Second Response\nLlama 3.1 8B Instant",
                                    fontSize = 10.sp,
                                    textAlign = TextAlign.Center,
                                    color = TextSecondaryDark.copy(alpha = 0.8f),
                                    lineHeight = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Security & Privacy Card
        item {
            val user = currentUser
            if (user != null) {
                var pinCodeInput by remember(user.pinCode) { mutableStateOf(user.pinCode ?: "") }
                var showPinEdit by remember { mutableStateOf(false) }

                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = CardSlate),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(CoralRed.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = CoralRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Security & Privacy Lock",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }

                        Text(
                            text = "Protect your visual scan history and nutrition tracking logs on this device with secure lock features.",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondaryDark, fontSize = 12.sp, lineHeight = 16.sp)
                        )

                         // Credentials Profile Details
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SlateDark.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Profile Credentials",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = EmeraldMint)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Username: ${user.username}",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Email: ${user.email}",
                                color = TextSecondaryDark,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Phone Number: ${user.phoneNumber}",
                                color = TextSecondaryDark,
                                style = MaterialTheme.typography.bodySmall
                            )
}

                        // PIN Lock Status/Edit
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "4-Digit PIN Protection",
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = if (user.pinCode.isNullOrEmpty()) "Disabled (Insecure)" else "Active (Secured)",
                                    color = if (user.pinCode.isNullOrEmpty()) CoralRed else EmeraldMint,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }

                            Button(
                                onClick = { showPinEdit = !showPinEdit },
                                colors = ButtonDefaults.buttonColors(containerColor = if (user.pinCode.isNullOrEmpty()) EmeraldMint else CoralRed),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = if (user.pinCode.isNullOrEmpty()) "Setup PIN" else "Change / Remove",
                                    color = Color.Black,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }

                        AnimatedVisibility(visible = showPinEdit) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = pinCodeInput,
                                    onValueChange = { input ->
                                        if (input.all { it.isDigit() } && input.length <= 4) {
                                            pinCodeInput = input
                                        }
                                    },
                                    label = { Text("Enter 4-Digit Passcode") },
                                    placeholder = { Text("e.g. 1234") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    visualTransformation = PasswordVisualTransformation(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = EmeraldMint,
                                        unfocusedBorderColor = TextSecondaryDark.copy(alpha = 0.3f),
                                        focusedLabelColor = EmeraldMint,
                                        unfocusedLabelColor = TextSecondaryDark
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            if (pinCodeInput.length == 4) {
                                                viewModel.setPinCode(pinCodeInput)
                                                showPinEdit = false
                                            }
                                        },
                                        enabled = pinCodeInput.length == 4,
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Save PIN", color = Color.Black, fontWeight = FontWeight.Bold)
                                    }

                                    if (!user.pinCode.isNullOrEmpty()) {
                                        Button(
                                            onClick = {
                                                viewModel.setPinCode(null)
                                                pinCodeInput = ""
                                                showPinEdit = false
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Disable PIN", color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(TextSecondaryDark.copy(alpha = 0.2f)))

                        // Biometrics Switch Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Fingerprint,
                                    contentDescription = null,
                                    tint = TextSecondaryDark,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Biometric Verification",
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = "Unlock using your fingerprint scanner",
                                        color = TextSecondaryDark,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }

                            Switch(
                                checked = user.biometricEnabled,
                                onCheckedChange = { viewModel.toggleBiometrics(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = EmeraldMint,
                                    checkedTrackColor = EmeraldMint.copy(alpha = 0.4f),
                                    uncheckedThumbColor = TextSecondaryDark,
                                    uncheckedTrackColor = SlateDark
                                )
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(TextSecondaryDark.copy(alpha = 0.2f)))

                        // Logout row
                        Button(
                            onClick = { 
                                viewModel.logoutUser() 
                                onLogout()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(imageVector = Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Log Out", tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Log Out of Session (${user.username})",
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Delete Account row
                        var showDeleteConfirmDialog by remember { mutableStateOf(false) }
                        OutlinedButton(
                            onClick = { showDeleteConfirmDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralRed),
                            border = BorderStroke(1.dp, CoralRed.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("delete_account_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(imageVector = Icons.Default.DeleteForever, contentDescription = "Delete Account", tint = CoralRed)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Delete Account & All Data",
                                    color = CoralRed,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }

                        if (showDeleteConfirmDialog) {
                            AlertDialog(
                                onDismissRequest = { showDeleteConfirmDialog = false },
                                title = { Text("Delete Account permanently?", color = Color.White, fontWeight = FontWeight.Bold) },
                                text = { 
                                    Text(
                                        "This action is irreversible. All your local and synchronized cloud logs (foods, weight, water, chat messages) will be permanently purged.",
                                        color = TextSecondaryDark,
                                        fontSize = 14.sp
                                    ) 
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            showDeleteConfirmDialog = false
                                            viewModel.deleteUserAccount(user) {
                                                onLogout()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = CoralRed)
                                    ) {
                                        Text("Confirm Delete", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showDeleteConfirmDialog = false }) {
                                        Text("Cancel", color = TextSecondaryDark)
                                    }
                                },
                                containerColor = CardSlate,
                                shape = RoundedCornerShape(24.dp)
                            )
                        }
                    }
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = CardSlate),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Currently Guest Session",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Log in to secure your visual food scans and custom biometrics details.",
                            color = TextSecondaryDark,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Privacy Policy
        item {
            val uriHandler = LocalUriHandler.current
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(onClick = { uriHandler.openUri("https://nutriai.app/privacy") }) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = TextSecondaryDark,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Privacy Policy",
                        color = TextSecondaryDark,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                TextButton(onClick = { uriHandler.openUri("https://nutriai.app/terms") }) {
                    Icon(
                        imageVector = Icons.Default.Article,
                        contentDescription = null,
                        tint = TextSecondaryDark,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Terms of Service",
                        color = TextSecondaryDark,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(100.dp))
        }
    }
}
