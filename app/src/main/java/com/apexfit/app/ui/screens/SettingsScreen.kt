package com.apexfit.app.ui.screens
import com.apexfit.app.ui.theme.ApexIcons
import androidx.compose.ui.res.painterResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.apexfit.app.R
import com.apexfit.app.utils.AppConstants
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.apexfit.app.FitnessViewModel
import com.apexfit.app.HomeViewModel
import com.apexfit.app.WorkoutExecutionViewModel
import com.apexfit.app.utils.fromDisplayWeightToKg
import com.apexfit.app.utils.toDisplayWeight
import com.apexfit.app.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: FitnessViewModel,
    homeViewModel: HomeViewModel = hiltViewModel(),
    workoutExecutionViewModel: WorkoutExecutionViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    // TODO(settings/data owner): Later version must define workout-reminder persistence,
    // scheduling/time-zone behavior, and notification permission handling, plus protein-target
    // ownership, units/range, and manual override/recalculation rules. Do not add placeholder
    // controls until those contracts and real save behavior exist.
    val fitnessViewModel = viewModel
    val username by fitnessViewModel.username.collectAsStateWithLifecycle()
    val goal by fitnessViewModel.goal.collectAsStateWithLifecycle()
    val manualCalorieTarget by fitnessViewModel.calorieTargetManual.collectAsStateWithLifecycle()
    val manualCalorieVal by fitnessViewModel.calorieTargetValue.collectAsStateWithLifecycle()
    val userHeight by fitnessViewModel.userHeight.collectAsStateWithLifecycle()
    val userAge by fitnessViewModel.userAge.collectAsStateWithLifecycle()
    val userSex by fitnessViewModel.userSex.collectAsStateWithLifecycle()
    val weeklyWorkouts by fitnessViewModel.weeklyWorkouts.collectAsStateWithLifecycle()
    val currentEquipment by fitnessViewModel.equipmentAvailable.collectAsStateWithLifecycle()
    val currentWeightVal by fitnessViewModel.currentWeight.collectAsStateWithLifecycle()
    val currentGoalWeight by fitnessViewModel.goalWeight.collectAsStateWithLifecycle()
    val units by fitnessViewModel.units.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isExporting by homeViewModel.isExporting.collectAsStateWithLifecycle()
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var exportToken by rememberSaveable { mutableStateOf<String?>(null) }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val generation = com.apexfit.app.utils.LocalResetCoordinator.pickerGeneration(exportToken)
        exportToken = null
        if (uri != null && generation == null) {
            scope.launch { snackbarHostState.showSnackbar("Local data or app session changed. Choose a new export destination.") }
        } else if (uri != null && generation != null) homeViewModel.exportUserData(uri, generation) { success ->
            scope.launch {
                snackbarHostState.showSnackbar(if (success) "Export saved." else
                    "Export failed. The selected destination may contain an incomplete file; delete it and retry.")
            }
        }
    }
    if (showExportDialog) AlertDialog(
        onDismissRequest = { showExportDialog = false },
        title = { Text("Export saved data") },
        text = { Text("Includes saved workouts, sets, plans, measurements, nutrition and profile/goal settings. The JSON file is not encrypted. Choose a trusted destination; anyone with access to the file can read it. In-progress drafts are excluded.") },
        confirmButton = { TextButton(onClick = {
            showExportDialog = false
            exportToken = com.apexfit.app.utils.LocalResetCoordinator.pickerToken()
            exportLauncher.launch("apexfit-data-${java.time.LocalDate.now()}.json")
        }) { Text("Choose destination") } },
        dismissButton = { TextButton(onClick = { showExportDialog = false }) { Text("Cancel") } }
    )

    var editName by rememberSaveable { mutableStateOf(username) }
    var editGoal by rememberSaveable { mutableStateOf(goal) }
    var editUnits by rememberSaveable { mutableStateOf(units) }
    var editWeeklyWorkouts by rememberSaveable { mutableStateOf(weeklyWorkouts) }
    var editedManualCalValue by rememberSaveable { mutableStateOf(manualCalorieVal.toString()) }
    var editHeight by rememberSaveable { mutableStateOf(userHeight.toString()) }
    var editAge by rememberSaveable { mutableStateOf(userAge.toString()) }
    var editSex by rememberSaveable { mutableStateOf(userSex) }
    var editIsManual by rememberSaveable { mutableStateOf(manualCalorieTarget) }
    var editCurrentWeight by rememberSaveable { 
        mutableStateOf(currentWeightVal.toDisplayWeight(units).toString()) 
    }
    var editGoalWeight by rememberSaveable { 
        mutableStateOf(currentGoalWeight.toDisplayWeight(units).toString()) 
    }

    var nameError by remember { mutableStateOf<String?>(null) }
    var manualCalError by remember { mutableStateOf<String?>(null) }
    var ageError by remember { mutableStateOf<String?>(null) }
    var currentWeightError by remember { mutableStateOf<String?>(null) }
    var goalWeightError by remember { mutableStateOf<String?>(null) }
    var heightError by remember { mutableStateOf<String?>(null) }
    var profileLoaded by remember { mutableStateOf(false) }
    var profileSaving by remember { mutableStateOf(false) }
    var expandedSetting by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val profile = fitnessViewModel.loadSettingsSnapshot()
        editName = profile.name
        editGoal = profile.goal
        editedManualCalValue = profile.calories.toString()
        editIsManual = profile.manual
        editHeight = profile.height.toString()
        editAge = profile.age.toString()
        editSex = profile.sex
        editUnits = profile.units
        editWeeklyWorkouts = profile.weeklyWorkouts
        editCurrentWeight = profile.weight.toDisplayWeight(profile.units).toString()
        editGoalWeight = profile.goalWeight.toDisplayWeight(profile.units).toString()
        profileLoaded = true
    }

    fun changeDraftUnits(targetUnits: String) {
        if (targetUnits == editUnits) return
        val currentKg = editCurrentWeight.toDoubleOrNull()?.fromDisplayWeightToKg(editUnits)
        val goalKg = editGoalWeight.toDoubleOrNull()?.fromDisplayWeightToKg(editUnits)
        if (currentKg != null) editCurrentWeight = currentKg.toDisplayWeight(targetUnits).toString()
        if (goalKg != null) editGoalWeight = goalKg.toDisplayWeight(targetUnits).toString()
        editUnits = targetUnits
        currentWeightError = null
        goalWeightError = null
    }

    val weightMin = if (editUnits == "kg") 30.0 else 66.0
    val weightMax = if (editUnits == "kg") 300.0 else 660.0

    Scaffold(
        containerColor = ApexColors.Canvas,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        fontFamily = InterFamily,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryText
                    )
                },
                navigationIcon = {
                    IconButton(
                        enabled = !profileSaving,
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            painter = painterResource(ApexIcons.ArrowLeft),
                            contentDescription = "Back",
                            tint = PrimaryText
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ApexColors.Canvas
                )
            )
        }
    ) { innerPadding ->
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ApexColors.Canvas)
            .padding(innerPadding)
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        SettingsSectionTitle("Profile")

        SettingsDisclosureRow(
            label = "Name",
            value = editName,
            expanded = expandedSetting == "name",
            onClick = { expandedSetting = if (expandedSetting == "name") null else "name" }
        ) {
            OutlinedTextField(
                value = editName,
                onValueChange = {
                    editName = it
                    nameError = null
                },
                isError = nameError != null,
                supportingText = nameError?.let { { Text(it, color = RedAccent) } },
                label = { Text(stringResource(R.string.settings_athlete_nickname), color = SecondaryText) },
                textStyle = TextStyle(color = PrimaryText, fontFamily = JetBrainsMonoFamily),
                modifier = Modifier.fillMaxWidth().testTag("settings_name_input"),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = DarkRaised,
                    unfocusedContainerColor = DarkRaised,
                    focusedIndicatorColor = if (nameError != null) RedAccent else ApexColors.Primary,
                    unfocusedIndicatorColor = if (nameError != null) RedAccent else BorderSubtle
                )
            )
        }

        SettingsDisclosureRow(
            label = stringResource(R.string.settings_goal_objective_profile),
            value = settingsGoalSummary(editGoal),
            expanded = expandedSetting == "goal",
            onClick = { expandedSetting = if (expandedSetting == "goal") null else "goal" }
        ) {
            SettingsGoalOptions(selectedGoal = editGoal, onGoalSelected = { editGoal = it })
        }

        SettingsDisclosureRow(
            label = "Nutrition target",
            value = if (editIsManual) {
                editedManualCalValue.toIntOrNull()?.let { "$it kcal" } ?: "Set target"
            } else "Automatic",
            expanded = expandedSetting == "nutrition",
            onClick = { expandedSetting = if (expandedSetting == "nutrition") null else "nutrition" }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(false to "AUTO", true to "MANUAL").forEach { (isManual, label) ->
                        val selected = editIsManual == isManual
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) ApexColors.PrimaryMist else DarkRaised)
                                .border(1.dp, if (selected) ApexColors.Primary else BorderSubtle, RoundedCornerShape(8.dp))
                                .semantics { this.selected = selected }
                                .clickable(role = Role.Tab) { editIsManual = isManual }
                                .heightIn(min = 48.dp)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = InterFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) ApexColors.Primary else SecondaryText
                            )
                        }
                    }
                }
                if (editIsManual) {
                    OutlinedTextField(
                        value = editedManualCalValue,
                        onValueChange = {
                            val filtered = it.filter { c -> c.isDigit() }
                            editedManualCalValue = filtered
                            val v = filtered.toIntOrNull()
                            manualCalError = if (v != null && v !in 1000..6000) "Must be 1000-6000" else null
                        },
                        isError = manualCalError != null,
                        supportingText = manualCalError?.let { { Text(it, color = RedAccent) } },
                        label = { Text("Target (1000–6000 kcal)", color = SecondaryText) },
                        textStyle = TextStyle(color = PrimaryText, fontFamily = JetBrainsMonoFamily),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().testTag("settings_manual_calorie_input"),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = DarkRaised,
                            unfocusedContainerColor = DarkRaised,
                            focusedIndicatorColor = if (manualCalError != null) RedAccent else ApexColors.Primary,
                            unfocusedIndicatorColor = if (manualCalError != null) RedAccent else BorderSubtle
                        )
                    )
                } else {
                    Text(
                        text = "Apex Fit will calculate your target based on your weight trend and goal.",
                        fontFamily = InterFamily,
                        fontSize = 14.sp,
                        color = SecondaryText
                    )
                }
            }
        }

        SettingsDisclosureRow(
            label = "Personal details",
            value = "$editHeight cm · $editAge years · ${editSex.replaceFirstChar { it.uppercase() }}",
            expanded = expandedSetting == "details",
            onClick = { expandedSetting = if (expandedSetting == "details") null else "details" }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = editHeight,
                        onValueChange = { editHeight = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.') },
                        isError = heightError != null,
                        supportingText = heightError?.let { { Text(it, color = RedAccent) } },
                        label = { Text(stringResource(R.string.settings_height_cm), color = SecondaryText) },
                        textStyle = TextStyle(color = PrimaryText, fontFamily = JetBrainsMonoFamily),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("settings_height_input"),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = DarkRaised,
                            unfocusedContainerColor = DarkRaised,
                            focusedIndicatorColor = if (heightError != null) RedAccent else ApexColors.Primary,
                            unfocusedIndicatorColor = if (heightError != null) RedAccent else BorderSubtle
                        )
                    )
                    OutlinedTextField(
                        value = editAge,
                        onValueChange = {
                            val filtered = it.filter { c -> c.isDigit() }
                            editAge = filtered
                            val v = filtered.toIntOrNull()
                            ageError = if (v != null && v !in AppConstants.MIN_AGE..AppConstants.MAX_AGE) {
                                "Apex Fit is currently for adults aged 18 to 100."
                            } else null
                        },
                        isError = ageError != null,
                        supportingText = ageError?.let { { Text(it, color = RedAccent) } },
                        label = { Text(stringResource(R.string.settings_age_yrs), color = SecondaryText) },
                        textStyle = TextStyle(color = PrimaryText, fontFamily = JetBrainsMonoFamily),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("settings_age_input"),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = DarkRaised,
                            unfocusedContainerColor = DarkRaised,
                            focusedIndicatorColor = if (ageError != null) RedAccent else ApexColors.Primary,
                            unfocusedIndicatorColor = if (ageError != null) RedAccent else BorderSubtle
                        )
                    )
                }

                Text(
                    text = "Sex used for calorie estimates",
                    fontFamily = InterFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SecondaryText
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    for (sex in listOf("Male", "Female")) {
                        val isSelected = editSex.equals(sex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) ApexColors.PrimaryMist else DarkRaised)
                                .border(
                                    border = BorderStroke(1.dp, if (isSelected) ApexColors.Primary else BorderSubtle),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .semantics { selected = isSelected }
                                .clickable(role = Role.Tab) { editSex = sex.lowercase() }
                                .padding(vertical = 12.dp)
                                .heightIn(min = 48.dp)
                                .testTag("settings_sex_${sex.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = sex,
                                fontFamily = InterFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isSelected) ApexColors.Primary else PrimaryText
                            )
                        }
                    }
                }
            }
        }

        SettingsDisclosureRow(
            label = "Weekly sessions",
            value = "$editWeeklyWorkouts per week",
            expanded = expandedSetting == "sessions",
            onClick = { expandedSetting = if (expandedSetting == "sessions") null else "sessions" }
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("1", "2", "3", "4", "5", "6+").forEach { option ->
                val optVal = if (option == "6+") 6 else option.toIntOrNull() ?: 3
                val selected = (editWeeklyWorkouts >= 6 && option == "6+") || (editWeeklyWorkouts < 6 && editWeeklyWorkouts.toString() == option)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) ApexColors.PrimaryMist else DarkRaised)
                        .border(
                            1.dp,
                            if (selected) ApexColors.Primary else BorderSubtle,
                            RoundedCornerShape(8.dp)
                        )
                        .semantics { this.selected = selected }
                        .clickable(role = Role.Tab) { editWeeklyWorkouts = optVal }
                        .padding(vertical = 12.dp)
                        .heightIn(min = 48.dp)
                        .testTag("settings_weekly_workouts_$option"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option,
                        fontFamily = SyneFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (selected) ApexColors.Primary else SecondaryText
                    )
                }
            }
        }
        }

        SettingsDisclosureRow(
            label = "Units",
            value = if (editUnits == "kg") "kg · cm" else "lb · cm",
            expanded = expandedSetting == "units",
            onClick = { expandedSetting = if (expandedSetting == "units") null else "units" }
        ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val unitOptions = listOf("Metric (kg / cm)" to "kg", "Imperial (lb)" to "lb")
            for ((label, code) in unitOptions) {
                val isSelected = editUnits == code
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) ApexColors.PrimaryMist else DarkRaised)
                        .border(
                            border = BorderStroke(1.dp, if (isSelected) ApexColors.Primary else BorderSubtle),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .semantics { selected = isSelected }
                        .clickable(role = Role.RadioButton) { changeDraftUnits(code) }
                        .padding(vertical = 12.dp)
                        .heightIn(min = 48.dp)
                        .testTag("settings_unit_$code"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isSelected) ApexColors.Primary else PrimaryText
                    )
                }
            }
        }
        }

        SettingsDisclosureRow(
            label = "Weight",
            value = "Now $editCurrentWeight · Goal $editGoalWeight $units",
            expanded = expandedSetting == "weight",
            onClick = { expandedSetting = if (expandedSetting == "weight") null else "weight" }
        ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = editCurrentWeight,
                    readOnly = true,
                    onValueChange = {
                        val filtered = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.')
                        editCurrentWeight = filtered
                        val v = filtered.toDoubleOrNull()
                        currentWeightError = if (v != null && v !in weightMin..weightMax) "Must be $weightMin-$weightMax $editUnits" else null
                    },
                    isError = currentWeightError != null,
                    supportingText = { Text("Log or edit weight in Progress.", color = SecondaryText) },
                    label = { Text(stringResource(R.string.settings_current_weight, editUnits), color = SecondaryText) },
                    textStyle = TextStyle(color = PrimaryText, fontFamily = JetBrainsMonoFamily),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("settings_current_weight_input"),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = DarkRaised,
                        unfocusedContainerColor = DarkRaised,
                        focusedIndicatorColor = if (currentWeightError != null) RedAccent else ApexColors.Primary,
                        unfocusedIndicatorColor = if (currentWeightError != null) RedAccent else BorderSubtle
                    )
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = editGoalWeight,
                    onValueChange = {
                        val filtered = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.')
                        editGoalWeight = filtered
                        val v = filtered.toDoubleOrNull()
                        goalWeightError = if (v != null && v !in weightMin..weightMax) "Must be $weightMin-$weightMax $editUnits" else null
                    },
                    isError = goalWeightError != null,
                    supportingText = goalWeightError?.let { { Text(it, color = RedAccent) } },
                    label = { Text(stringResource(R.string.settings_goal_weight, editUnits), color = SecondaryText) },
                    textStyle = TextStyle(color = PrimaryText, fontFamily = JetBrainsMonoFamily),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("settings_goal_weight_input"),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = DarkRaised,
                        unfocusedContainerColor = DarkRaised,
                        focusedIndicatorColor = if (goalWeightError != null) RedAccent else ApexColors.Primary,
                        unfocusedIndicatorColor = if (goalWeightError != null) RedAccent else BorderSubtle
                    )
                )
            }
        }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Save & Dismiss options
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                enabled = !profileSaving,
                onClick = onNavigateBack,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text(stringResource(R.string.settings_cancel), fontFamily = SyneFamily, fontWeight = FontWeight.Bold, color = PrimaryText)
            }

            Button(
                enabled = profileLoaded && !profileSaving,
                onClick = {
                    if (editName.isBlank()) {
                        nameError = "Name is required"
                        return@Button
                    } else {
                        nameError = null
                    }
                    val calVal = editedManualCalValue.toIntOrNull() ?: 0
                    if (editIsManual && calVal !in 1000..6000) {
                        manualCalError = "Calorie target must be 1000-6000"
                        return@Button
                    } else {
                        manualCalError = null
                    }
                    val ageVal = editAge.toIntOrNull() ?: 0
                    if (ageVal !in AppConstants.MIN_AGE..AppConstants.MAX_AGE) {
                        ageError = "Apex Fit is currently for adults aged 18 to 100."
                        return@Button
                    } else {
                        ageError = null
                    }
                    val cw = editCurrentWeight.toDoubleOrNull()
                    if (cw == null || cw !in weightMin..weightMax) {
                        currentWeightError = "Weight must be $weightMin-$weightMax $editUnits"
                        return@Button
                    } else {
                        currentWeightError = null
                    }
                    val gw = editGoalWeight.toDoubleOrNull()
                    if (gw == null || gw !in weightMin..weightMax) {
                        goalWeightError = "Weight must be $weightMin-$weightMax $editUnits"
                        return@Button
                    } else {
                        goalWeightError = null
                    }
                    val hVal = editHeight.toDoubleOrNull()
                    if (hVal == null || !hVal.isFinite() || hVal !in 100.0..250.0) {
                        heightError = "Height must be 100–250 cm"
                        return@Button
                    }
                    heightError = null
                    val equipmentVal = if (currentEquipment.isNotEmpty()) currentEquipment else com.apexfit.app.UserDefaults.DEFAULT_EQUIPMENT
                    profileSaving = true
                    scope.launch {
                        try {
                            fitnessViewModel.saveSettings(
                                editName, editGoal, editUnits, equipmentVal, hVal, ageVal,
                                editSex.lowercase(), cw, gw, editIsManual, calVal,
                                weeklyWorkouts = editWeeklyWorkouts
                            )
                            onNavigateBack()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.e("SettingsScreen", "Profile save failed", e)
                            snackbarHostState.showSnackbar("Could not save your profile. Please try again.")
                        } finally {
                            profileSaving = false
                        }
                    }
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ApexColors.Primary),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text(stringResource(R.string.settings_save_profile), fontFamily = SyneFamily, fontWeight = FontWeight.Bold, color = ApexColors.OnGlow)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    var hasStartedReset by rememberSaveable { mutableStateOf(false) }
    val isResetting by fitnessViewModel.isResetting.collectAsStateWithLifecycle()
    val resetError by fitnessViewModel.resetError.collectAsStateWithLifecycle()

    LaunchedEffect(isResetting, resetError, hasStartedReset) {
        if (hasStartedReset && !isResetting) {
            hasStartedReset = false
            if (resetError == null) {
                showResetDialog = false
                onNavigateBack()
            } else {
                snackbarHostState.showSnackbar(resetError.orEmpty())
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { if (!isResetting) showResetDialog = false },
            title = { Text(stringResource(R.string.settings_reset_all_data)) },
            text = { Text("Deletes saved local workouts, plans, nutrition, measurements, goals, progress photos and unfinished workout data. Previously exported files and original photos outside Apex Fit are not deleted. Only the bundled exercise catalog is restored.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        hasStartedReset = true
                        fitnessViewModel.resetAllData()
                    },
                    enabled = !isResetting
                ) {
                    Text(stringResource(R.string.settings_reset_everything), color = if (isResetting) Color.Gray else Color.Red)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetDialog = false },
                    enabled = !isResetting
                ) {
                    Text(stringResource(R.string.settings_cancel_1))
                }
            }
        )
    }

        Spacer(modifier = Modifier.height(8.dp))
        SettingsSectionTitle("Data")

        SettingsActionRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            onClick = {
                context.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(com.apexfit.app.BuildConfig.PRIVACY_POLICY_URL)
                    )
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Privacy Policy", fontFamily = InterFamily, fontSize = 14.sp, color = PrimaryText)
                Icon(painter = painterResource(ApexIcons.ExternalLink), contentDescription = "Opens Privacy Policy in browser",
                    tint = SecondaryText, modifier = Modifier.size(16.dp))
            }
        }

        SettingsActionRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            onClick = {
                if (!isExporting && !isResetting) showExportDialog = true
            }
        ) {
            Text(if (isExporting) "Exporting…" else "Export My Data (JSON)",
                fontFamily = InterFamily, fontSize = 14.sp, color = PrimaryText)
        }

        SettingsActionRow(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                context.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(com.apexfit.app.BuildConfig.TERMS_URL)
                    )
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Terms of Service", fontFamily = InterFamily, fontSize = 14.sp, color = PrimaryText)
                Icon(painter = painterResource(ApexIcons.ExternalLink), contentDescription = "Opens Terms of Service in browser",
                    tint = SecondaryText, modifier = Modifier.size(16.dp))
            }
        }

        TextButton(
            onClick = { showResetDialog = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("reset_data_button"),
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
            enabled = !isResetting && !isExporting
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                Text(
                    if (isResetting) "Deleting…" else "Delete local data",
                    fontFamily = InterFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = RedAccent
                )
            }
        }
    }
    }
}

private fun settingsGoalSummary(goal: String): String = when (goal) {
    "Gain Muscle" -> "Build muscle"
    "Lose Fat" -> "Lose fat"
    "Maintain" -> "Maintain"
    "Recomposition" -> "Recomposition"
    else -> goal
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun SettingsGoalOptions(selectedGoal: String, onGoalSelected: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2,
        modifier = Modifier.fillMaxWidth().testTag("settings_goal_input")
    ) {
        listOf("Gain Muscle", "Lose Fat", "Maintain", "Recomposition").forEach { option ->
            val isSelected = selectedGoal == option
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) ApexColors.PrimaryMist else DarkRaised)
                    .border(
                        border = BorderStroke(1.dp, if (isSelected) ApexColors.Primary else BorderSubtle),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .semantics { selected = isSelected }
                    .clickable(role = Role.Tab) { onGoalSelected(option) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = option,
                    fontFamily = InterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) ApexColors.Primary else PrimaryText
                )
            }
        }
    }
}

@Composable
internal fun SettingsDisclosureRow(
    label: String,
    value: String,
    expanded: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val useStackedValue = LocalDensity.current.fontScale > 1f
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = ApexColors.BorderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (useStackedValue) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = label,
                        fontFamily = InterFamily,
                        fontSize = 14.sp,
                        color = PrimaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = value,
                        fontFamily = InterFamily,
                        fontSize = 14.sp,
                        color = SecondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = label,
                    fontFamily = InterFamily,
                    fontSize = 14.sp,
                    color = PrimaryText,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = value,
                    fontFamily = InterFamily,
                    fontSize = 14.sp,
                    color = SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                painter = painterResource(
                    if (expanded) ApexIcons.ChevronDown else ApexIcons.ChevronRight
                ),
                contentDescription = null,
                tint = SecondaryText,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(18.dp)
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
internal fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        fontFamily = InterFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = PrimaryText,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    )
}

@Composable
internal fun SettingsActionRow(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    HorizontalDivider(color = ApexColors.BorderSubtle)
    Box(
        modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        content()
    }
}

