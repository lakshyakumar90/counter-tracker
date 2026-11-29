package com.pace.app.ui.workouts

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pace.app.PaceAppIcons
import com.pace.app.R
import com.pace.app.data.local.entity.ActivityEntity
import com.pace.app.data.local.entity.HomeWorkoutDraftEntity
import com.pace.app.data.local.entity.WorkoutTemplateEntity
import com.pace.app.domain.repository.ActivityRepository
import com.pace.app.domain.repository.FinalizedActivity
import com.pace.app.domain.repository.HomeWorkoutDraftRepository
import com.pace.app.domain.repository.WorkoutRepository
import com.pace.app.domain.workouts.HomeWorkoutActivityCodec
import com.pace.app.domain.workouts.HomeWorkoutActivityDetails
import com.pace.app.domain.workouts.HomeWorkoutExerciseResult
import com.pace.app.ui.components.PacePrimaryButton
import com.pace.app.ui.components.PaceSecondaryButton
import com.pace.app.ui.components.PaceSegment
import com.pace.app.ui.components.PaceSegmentedControl
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private enum class ExerciseCategory(val label: String) {
    Strength("Strength"),
    Core("Core"),
    Hiit("HIIT"),
    Mobility("Mobility"),
    Stretching("Stretch"),
}

private data class BuiltInExercise(
    val id: String,
    val displayName: String,
    val category: ExerciseCategory,
    val cue: String,
    val defaultDurationSeconds: Int?,
    val defaultReps: Int?,
)

private data class PresetWorkout(
    val id: String,
    val title: String,
    val subtitle: String,
    val level: String,
    val rounds: Int,
    val restSeconds: Int,
    val blocks: List<WorkoutBlock>,
)

private data class WorkoutBlock(
    val id: String,
    val exerciseId: String,
    val durationSeconds: Int?,
    val repetitions: Int?,
    val completedRepRounds: List<Int> = emptyList(),
    val completedDurationRounds: List<Int> = emptyList(),
)

private val legacyExerciseNameRes = mapOf(
    "chair-squat" to R.string.pace_exercise_chair_squat,
    "wall-pushup" to R.string.pace_exercise_wall_pushup,
    "glute-bridge" to R.string.pace_exercise_glute_bridge,
    "march" to R.string.pace_exercise_march,
    "dead-bug" to R.string.pace_exercise_dead_bug,
    "cat-cow" to R.string.pace_exercise_cat_cow,
    "hamstring-stretch" to R.string.pace_exercise_hamstring_stretch,
)

private val builtInExercises = listOf(
    BuiltInExercise("jumping-jacks", "Jumping Jacks", ExerciseCategory.Hiit, "Land softly on the balls of your feet and keep a steady rhythm.", 30, null),
    BuiltInExercise("high-knees", "High Knees", ExerciseCategory.Hiit, "Drive knees to hip height while pumping your arms.", 30, null),
    BuiltInExercise("mountain-climbers", "Mountain Climbers", ExerciseCategory.Hiit, "Keep hips level and drive knees rapidly toward your chest.", 30, null),
    BuiltInExercise("burpees", "Burpees", ExerciseCategory.Hiit, "Drop to a strong plank, hop feet forward, and explode upward.", null, 10),
    BuiltInExercise("march", "March in Place", ExerciseCategory.Hiit, "Lift knees briskly with tall posture and controlled breathing.", 30, null),
    BuiltInExercise("push-ups", "Push-Ups", ExerciseCategory.Strength, "Keep body in a straight line from head to heels; lower chest with control.", null, 12),
    BuiltInExercise("wall-pushup", "Incline / Wall Push-Ups", ExerciseCategory.Strength, "Hands shoulder-width apart; brace your core throughout.", null, 12),
    BuiltInExercise("diamond-pushups", "Diamond Push-Ups", ExerciseCategory.Strength, "Form a triangle with thumbs and index fingers under your chest.", null, 8),
    BuiltInExercise("chair-squat", "Bodyweight Squats", ExerciseCategory.Strength, "Sit hips back, keep chest tall, and drive through your heels.", null, 15),
    BuiltInExercise("lunges", "Alternating Lunges", ExerciseCategory.Strength, "Step forward and lower both knees to roughly 90 degrees.", null, 12),
    BuiltInExercise("tricep-dips", "Tricep Dips", ExerciseCategory.Strength, "Use a sturdy bench or chair; lower elbows straight back.", null, 12),
    BuiltInExercise("plank", "Forearm Plank", ExerciseCategory.Core, "Squeeze glutes and brace abs; avoid letting hips sag.", 40, null),
    BuiltInExercise("crunches", "Abdominal Crunches", ExerciseCategory.Core, "Curl shoulders off the floor without pulling on your neck.", null, 16),
    BuiltInExercise("russian-twists", "Russian Twists", ExerciseCategory.Core, "Lean back slightly and rotate torso smoothly side to side.", 30, null),
    BuiltInExercise("leg-raises", "Leg Raises", ExerciseCategory.Core, "Keep lower back pressed gently into the mat as legs lower.", null, 12),
    BuiltInExercise("glute-bridge", "Glute Bridge", ExerciseCategory.Core, "Drive through heels and squeeze glutes at the top.", null, 14),
    BuiltInExercise("dead-bug", "Dead Bug", ExerciseCategory.Core, "Extend opposite arm and leg slowly while keeping core braced.", null, 10),
    BuiltInExercise("cat-cow", "Cat-Cow Mobility", ExerciseCategory.Mobility, "Flow gently between arching and rounding your spine.", 30, null),
    BuiltInExercise("cobra-stretch", "Cobra Stretch", ExerciseCategory.Stretching, "Press palms softly and lift your chest while relaxing shoulders.", 30, null),
    BuiltInExercise("hamstring-stretch", "Hamstring Stretch", ExerciseCategory.Stretching, "Hinge at the hips with a long spine and breathe deeply.", 30, null),
)

private fun presetBlock(exerciseId: String, durationSeconds: Int? = null, reps: Int? = null): WorkoutBlock {
    val def = builtInExercises.firstOrNull { it.id == exerciseId }
    val storageId = if (legacyExerciseNameRes.containsKey(exerciseId)) exerciseId else HomeWorkoutActivityCodec.customExerciseId(def?.displayName ?: exerciseId)
    return WorkoutBlock(
        id = "preset-$exerciseId-${durationSeconds ?: reps}",
        exerciseId = storageId,
        durationSeconds = durationSeconds ?: def?.defaultDurationSeconds,
        repetitions = reps ?: def?.defaultReps,
    )
}

private val presetWorkouts = listOf(
    PresetWorkout(
        id = "full-body-burn",
        title = "Full Body Burn",
        subtitle = "No-equipment athletic circuit",
        level = "Beginner",
        rounds = 2,
        restSeconds = 25,
        blocks = listOf(
            presetBlock("jumping-jacks", durationSeconds = 30),
            presetBlock("push-ups", reps = 10),
            presetBlock("chair-squat", reps = 15),
            presetBlock("plank", durationSeconds = 30),
            presetBlock("mountain-climbers", durationSeconds = 30),
            presetBlock("glute-bridge", reps = 12),
        ),
    ),
    PresetWorkout(
        id = "abs-core-blast",
        title = "Abs & Core Blast",
        subtitle = "Sculpt core stability & posture",
        level = "Intermediate",
        rounds = 2,
        restSeconds = 20,
        blocks = listOf(
            presetBlock("crunches", reps = 16),
            presetBlock("russian-twists", durationSeconds = 30),
            presetBlock("dead-bug", reps = 10),
            presetBlock("leg-raises", reps = 12),
            presetBlock("plank", durationSeconds = 45),
        ),
    ),
    PresetWorkout(
        id = "upper-body-power",
        title = "Upper Body & Chest",
        subtitle = "Push-up variations & tricep strength",
        level = "Intermediate",
        rounds = 2,
        restSeconds = 30,
        blocks = listOf(
            presetBlock("wall-pushup", reps = 12),
            presetBlock("push-ups", reps = 12),
            presetBlock("tricep-dips", reps = 12),
            presetBlock("diamond-pushups", reps = 8),
            presetBlock("cobra-stretch", durationSeconds = 30),
        ),
    ),
    PresetWorkout(
        id = "mobility-recovery",
        title = "Runner's Mobility & Stretch",
        subtitle = "Post-run cooldown & flexibility",
        level = "All Levels",
        rounds = 1,
        restSeconds = 15,
        blocks = listOf(
            presetBlock("cat-cow", durationSeconds = 40),
            presetBlock("glute-bridge", reps = 12),
            presetBlock("hamstring-stretch", durationSeconds = 40),
            presetBlock("cobra-stretch", durationSeconds = 35),
        ),
    ),
)

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun PaceHomeWorkoutLibrary(
    activityRepository: ActivityRepository,
    draftRepository: HomeWorkoutDraftRepository,
    ownerId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    workoutRepository: WorkoutRepository? = null,
) {
    val savedTemplatesFlow = remember(workoutRepository) { workoutRepository?.observeTemplates() }
    val allTemplates by (savedTemplatesFlow?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val savedHomeWorkouts = remember(allTemplates) {
        allTemplates.filter { it.template.sport == "HOME_WORKOUT" && it.template.deletedAtEpochMillis == null }
    }

    var builderOpen by rememberSaveable { mutableStateOf(false) }
    var editingTemplateId by rememberSaveable { mutableStateOf<String?>(null) }
    var workoutTitle by rememberSaveable { mutableStateOf("") }
    var exerciseName by rememberSaveable { mutableStateOf("") }
    var repetitionsText by rememberSaveable { mutableStateOf("12") }
    var durationMode by rememberSaveable { mutableStateOf(false) }
    var roundsText by rememberSaveable { mutableStateOf("2") }
    var restText by rememberSaveable { mutableStateOf("25") }
    var selectedCategory by rememberSaveable { mutableStateOf<String>("ALL") }
    var workoutBlocks by remember { mutableStateOf(emptyList<WorkoutBlock>()) }
    var circuitRepeats by remember { mutableIntStateOf(2) }
    var restSeconds by remember { mutableIntStateOf(25) }
    var playerOpen by remember { mutableStateOf(false) }
    var sessionStartedAt by remember { mutableLongStateOf(0L) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var recoveryDraft by remember { mutableStateOf<HomeWorkoutDraftEntity?>(null) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    val defaultWorkoutTitle = stringResource(R.string.pace_workout_library_title)
    val scope = rememberCoroutineScope()

    val totalSeconds = workoutBlocks.sumOf { block ->
        block.durationSeconds ?: (block.repetitions ?: 0) * 3
    } * circuitRepeats + restSeconds * (workoutBlocks.size * circuitRepeats - 1).coerceAtLeast(0)

    fun launchWorkout(title: String, blocks: List<WorkoutBlock>, rounds: Int, rest: Int) {
        if (blocks.isEmpty()) return
        val startedAt = System.currentTimeMillis()
        val firstStep = if (blocks.first().durationSeconds != null) blocks.first().durationSeconds!! * 1_000L else 0L
        workoutTitle = title
        workoutBlocks = blocks
        circuitRepeats = rounds.coerceIn(1, 20)
        restSeconds = rest.coerceIn(0, 600)
        roundsText = circuitRepeats.toString()
        restText = restSeconds.toString()
        val draft = HomeWorkoutDraftEntity(
            ownerId = ownerId,
            blocksJson = encodeWorkoutBlocks(blocks, title),
            circuitRepeats = circuitRepeats,
            restSeconds = restSeconds,
            sessionStartedAtEpochMillis = startedAt,
            stepIndex = 0,
            remainingStepMillis = firstStep,
            elapsedActiveMillis = 0,
            paused = false,
            finished = false,
            updatedAtEpochMillis = startedAt,
        )
        scope.launch {
            draftRepository.save(draft)
            recoveryDraft = draft
            sessionStartedAt = startedAt
            playerOpen = true
            saveMessage = null
        }
    }

    LaunchedEffect(ownerId) {
        playerOpen = false
        recoveryDraft = null
        workoutBlocks = emptyList()
        val saved = draftRepository.get(ownerId) ?: return@LaunchedEffect
        val recoveredBlocks = runCatching { decodeWorkoutBlocks(saved.blocksJson) }.getOrNull()
        if (recoveredBlocks.isNullOrEmpty() || saved.circuitRepeats !in 1..20 || saved.restSeconds !in 0..600 ||
            saved.stepIndex !in 0 until workoutStepCount(recoveredBlocks, saved.circuitRepeats, saved.restSeconds) ||
            saved.remainingStepMillis < 0 || saved.elapsedActiveMillis < 0 || saved.sessionStartedAtEpochMillis <= 0
        ) {
            draftRepository.delete(ownerId)
            return@LaunchedEffect
        }
        workoutBlocks = recoveredBlocks
        workoutTitle = workoutTitleFromDraft(saved.blocksJson).orEmpty()
        circuitRepeats = saved.circuitRepeats.coerceIn(1, 20)
        restSeconds = saved.restSeconds.coerceIn(0, 600)
        roundsText = circuitRepeats.toString()
        restText = restSeconds.toString()
        sessionStartedAt = saved.sessionStartedAtEpochMillis
        recoveryDraft = saved.copy(paused = true)
        showRecoveryDialog = true
    }

    BackHandler(enabled = builderOpen && !playerOpen) { builderOpen = false }

    if (!builderOpen && !playerOpen) {
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Home Workouts", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                    Text("Guided circuits with live rest/gap timers & voice cues", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onBack) { Text(stringResource(R.string.pace_action_back)) }
            }

            if (recoveryDraft != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Unfinished workout", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Resume where you left off", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { showRecoveryDialog = true }) { Text("Resume") }
                    }
                }
            }

            saveMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }

            // Create Custom Workout Hero Card
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Custom Workout Builder", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Build your own circuit from 20+ exercises or add custom moves. Adjust rounds and rest/gap timers on the fly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PacePrimaryButton(
                        label = "Create Custom Workout",
                        onClick = {
                            editingTemplateId = null
                            workoutTitle = ""
                            workoutBlocks = emptyList()
                            circuitRepeats = 2
                            restSeconds = 25
                            roundsText = "2"
                            restText = "25"
                            builderOpen = true
                        },
                        icon = PaceAppIcons.Add,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Saved Custom Workouts Section
            if (savedHomeWorkouts.isNotEmpty()) {
                Text("My Saved Workouts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                savedHomeWorkouts.forEach { item ->
                    val parsed = remember(item.template.description) {
                        runCatching { decodeSavedTemplate(item.template.description.orEmpty()) }.getOrNull()
                    }
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.template.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    val meta = parsed?.let { (blocks, rounds, rest) ->
                                        "${blocks.size} exercises · $rounds rounds · ${rest}s gap"
                                    } ?: "Custom workout"
                                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row {
                                    TextButton(onClick = {
                                        if (parsed != null) {
                                            editingTemplateId = item.template.id
                                            workoutTitle = item.template.name
                                            workoutBlocks = parsed.first
                                            circuitRepeats = parsed.second
                                            restSeconds = parsed.third
                                            roundsText = parsed.second.toString()
                                            restText = parsed.third.toString()
                                            builderOpen = true
                                        }
                                    }) { Text("Edit") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            workoutRepository?.deleteTemplate(item.template.id, System.currentTimeMillis())
                                        }
                                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                            if (parsed != null) {
                                PacePrimaryButton(
                                    label = "Start Workout",
                                    icon = PaceAppIcons.Play,
                                    onClick = { launchWorkout(item.template.name, parsed.first, parsed.second, parsed.third) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            // Guided Programs (Leap Fitness Style)
            Text("Guided Programs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            presetWorkouts.forEach { preset ->
                val estSec = preset.blocks.sumOf { it.durationSeconds ?: (it.repetitions ?: 0) * 3 } * preset.rounds +
                    preset.restSeconds * (preset.blocks.size * preset.rounds - 1).coerceAtLeast(0)
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(preset.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ) {
                                Text(preset.level, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                        Text(
                            "${preset.blocks.size} exercises · ${preset.rounds} rounds · ${preset.restSeconds}s gap · ~${(estSec / 60).coerceAtLeast(1)} min",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PacePrimaryButton(
                                label = "Start",
                                icon = PaceAppIcons.Play,
                                onClick = { launchWorkout(preset.title, preset.blocks, preset.rounds, preset.restSeconds) },
                                modifier = Modifier.weight(1f),
                            )
                            PaceSecondaryButton(
                                label = "Customize",
                                onClick = {
                                    editingTemplateId = null
                                    workoutTitle = preset.title
                                    workoutBlocks = preset.blocks.map { it.copy(id = UUID.randomUUID().toString()) }
                                    circuitRepeats = preset.rounds
                                    restSeconds = preset.restSeconds
                                    roundsText = preset.rounds.toString()
                                    restText = preset.restSeconds.toString()
                                    builderOpen = true
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    if (builderOpen && !playerOpen) {
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (editingTemplateId != null) "Edit Workout" else "Custom Workout Builder",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { builderOpen = false }) { Text(stringResource(R.string.pace_action_back)) }
            }
            OutlinedTextField(
                workoutTitle, { workoutTitle = it.take(60) }, singleLine = true,
                label = { Text("Workout Name (e.g. Morning HIIT)") },
                modifier = Modifier.fillMaxWidth(),
            )

            // Quick-Add from Built-In Exercise Library
            Text("Tap to add exercises", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = selectedCategory == "ALL", onClick = { selectedCategory = "ALL" }, label = { Text("All") })
                ExerciseCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat.name,
                        onClick = { selectedCategory = cat.name },
                        label = { Text(cat.label) },
                    )
                }
            }
            val visibleLibrary = remember(selectedCategory) {
                if (selectedCategory == "ALL") builtInExercises
                else builtInExercises.filter { it.category.name == selectedCategory }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleLibrary.forEach { ex ->
                    val metricLabel = ex.defaultDurationSeconds?.let { "${it}s" } ?: "${ex.defaultReps}x"
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.clickable {
                            if (workoutBlocks.size < HomeWorkoutActivityCodec.MAX_EXERCISES) {
                                val storageId = if (legacyExerciseNameRes.containsKey(ex.id)) ex.id else HomeWorkoutActivityCodec.customExerciseId(ex.displayName)
                                workoutBlocks += WorkoutBlock(
                                    id = UUID.randomUUID().toString(),
                                    exerciseId = storageId,
                                    durationSeconds = ex.defaultDurationSeconds,
                                    repetitions = ex.defaultReps,
                                )
                            }
                        },
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(PaceAppIcons.Add, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("${ex.displayName} · $metricLabel", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Custom Exercise Input Card
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Or add your own exercise", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        exerciseName, { exerciseName = it.take(30) }, singleLine = true,
                        label = { Text(stringResource(R.string.pace_custom_workout_name)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PaceSegmentedControl(
                        options = listOf(
                            PaceSegment(false, stringResource(R.string.pace_custom_workout_reps)),
                            PaceSegment(true, stringResource(R.string.pace_custom_workout_seconds)),
                        ),
                        selected = durationMode,
                        onSelected = { durationMode = it },
                    )
                    OutlinedTextField(
                        repetitionsText, { repetitionsText = it.filter(Char::isDigit).take(4) }, singleLine = true,
                        label = { Text(stringResource(if (durationMode) R.string.pace_custom_workout_seconds else R.string.pace_custom_workout_reps)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val amount = repetitionsText.toIntOrNull()?.takeIf { it in 1..(if (durationMode) 3600 else 500) }
                    OutlinedButton(
                        enabled = amount != null && exerciseName.isNotBlank() && workoutBlocks.size < HomeWorkoutActivityCodec.MAX_EXERCISES,
                        onClick = {
                            if (amount != null) {
                                workoutBlocks += WorkoutBlock(
                                    UUID.randomUUID().toString(),
                                    HomeWorkoutActivityCodec.customExerciseId(exerciseName),
                                    amount.takeIf { durationMode },
                                    amount.takeUnless { durationMode },
                                )
                                exerciseName = ""
                                repetitionsText = if (durationMode) "30" else "12"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.pace_workout_add_block)) }
                }
            }

            // Sequence List
            Text("Workout Sequence (${workoutBlocks.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (workoutBlocks.isEmpty()) {
                Text("Tap exercises above to build your circuit.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            workoutBlocks.forEachIndexed { index, block ->
                val exercise = workoutExerciseName(block.exerciseId)
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${index + 1}. $exercise", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            val detail = block.durationSeconds?.let { "$it sec" } ?: "${block.repetitions ?: 0} reps"
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                enabled = index > 0,
                                onClick = {
                                    workoutBlocks = workoutBlocks.toMutableList().also { list ->
                                        val previous = list[index - 1]
                                        list[index - 1] = list[index]
                                        list[index] = previous
                                    }
                                },
                            ) { Text("Up") }
                            TextButton(onClick = { workoutBlocks = workoutBlocks.filterNot { it.id == block.id } }) {
                                Text("Remove", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // Rounds & Rest/Gap Timer Config
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    roundsText, { input ->
                        roundsText = input.filter(Char::isDigit).take(2)
                        roundsText.toIntOrNull()?.takeIf { it in 1..20 }?.let { circuitRepeats = it }
                    },
                    modifier = Modifier.weight(1f), singleLine = true,
                    label = { Text("Rounds (1–20)") },
                    isError = (roundsText.toIntOrNull() ?: 0) !in 1..20,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    restText, { input ->
                        restText = input.filter(Char::isDigit).take(3)
                        restText.toIntOrNull()?.takeIf { it in 0..600 }?.let { restSeconds = it }
                    },
                    modifier = Modifier.weight(1f), singleLine = true,
                    label = { Text("Gap / Rest (sec)") },
                    isError = (restText.toIntOrNull() ?: -1) !in 0..600,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            if (workoutBlocks.isNotEmpty()) {
                Text(
                    "Estimated duration: ${totalSeconds / 60}m ${totalSeconds % 60}s (you can also adjust gap timer live during workout)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val validConfig = workoutBlocks.isNotEmpty() && (roundsText.toIntOrNull() ?: 0) in 1..20 && (restText.toIntOrNull() ?: -1) in 0..600
            if (workoutRepository != null) {
                PaceSecondaryButton(
                    label = if (editingTemplateId != null) "Save Changes to My Workouts" else "Save to My Workouts",
                    enabled = validConfig,
                    onClick = {
                        scope.launch {
                            val now = System.currentTimeMillis()
                            val templateId = editingTemplateId ?: UUID.randomUUID().toString()
                            val title = workoutTitle.trim().ifBlank { "Custom Workout" }
                            val payload = encodeSavedTemplate(workoutBlocks, circuitRepeats, restSeconds)
                            workoutRepository.saveTemplate(
                                WorkoutTemplateEntity(
                                    id = templateId,
                                    name = title,
                                    sport = "HOME_WORKOUT",
                                    description = payload,
                                    targetDurationSeconds = totalSeconds.toLong(),
                                    createdAtEpochMillis = now,
                                    updatedAtEpochMillis = now,
                                    ownerId = ownerId,
                                ),
                                intervals = emptyList(),
                            )
                            saveMessage = "Saved \"$title\" to My Workouts."
                            editingTemplateId = null
                            builderOpen = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            PacePrimaryButton(
                label = "Start Workout Now",
                icon = PaceAppIcons.Play,
                enabled = validConfig,
                onClick = {
                    val title = workoutTitle.trim().ifBlank { defaultWorkoutTitle }
                    launchWorkout(title, workoutBlocks, circuitRepeats, restSeconds)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (showRecoveryDialog && recoveryDraft != null) {
        AlertDialog(
            onDismissRequest = { showRecoveryDialog = false },
            title = { Text(stringResource(R.string.pace_workout_recovery_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.pace_workout_recovery_body), style = MaterialTheme.typography.bodyMedium)
                    Button(
                        onClick = {
                            val pausedDraft = recoveryDraft!!.copy(paused = true, updatedAtEpochMillis = System.currentTimeMillis())
                            scope.launch {
                                draftRepository.save(pausedDraft)
                                recoveryDraft = pausedDraft
                                showRecoveryDialog = false
                                playerOpen = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("Resume Workout") }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                draftRepository.delete(ownerId)
                                recoveryDraft = null
                                workoutBlocks = emptyList()
                                showRecoveryDialog = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Discard Saved Workout") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRecoveryDialog = false }) { Text(stringResource(R.string.pace_cancel)) }
            },
        )
    }

    if (playerOpen && workoutBlocks.isNotEmpty() && recoveryDraft != null) {
        Dialog(
            onDismissRequest = {
                scope.launch {
                    val pausedDraft = recoveryDraft!!.copy(paused = true, updatedAtEpochMillis = System.currentTimeMillis())
                    draftRepository.save(pausedDraft)
                    recoveryDraft = pausedDraft
                    playerOpen = false
                }
            },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            LeapStyleWorkoutPlayer(
                workoutTitle = workoutTitle.trim().ifBlank { defaultWorkoutTitle },
                blocks = workoutBlocks,
                rounds = circuitRepeats,
                restSeconds = restSeconds,
                initialDraft = recoveryDraft!!,
                onCheckpoint = { draft ->
                    draftRepository.save(draft)
                    recoveryDraft = draft
                },
                onClose = {
                    val pausedDraft = recoveryDraft!!.copy(paused = true, updatedAtEpochMillis = System.currentTimeMillis())
                    draftRepository.save(pausedDraft)
                    recoveryDraft = pausedDraft
                    playerOpen = false
                },
                onSave = { elapsedSeconds, completedBlocks ->
                    val now = System.currentTimeMillis()
                    val id = UUID.nameUUIDFromBytes("home-workout:$ownerId:$sessionStartedAt".toByteArray()).toString()
                    activityRepository.finalizeActivity(FinalizedActivity(ActivityEntity(
                        id = id,
                        sport = "HOME_WORKOUT",
                        startedAtEpochMillis = sessionStartedAt,
                        endedAtEpochMillis = now,
                        elapsedSeconds = elapsedSeconds,
                        movingSeconds = elapsedSeconds,
                        title = workoutTitle.trim().ifBlank { defaultWorkoutTitle },
                        notes = runCatching {
                            HomeWorkoutActivityCodec.encode(
                                HomeWorkoutActivityDetails(
                                    rounds = circuitRepeats,
                                    exercises = completedBlocks.map { block ->
                                        HomeWorkoutExerciseResult(
                                            exerciseId = block.exerciseId,
                                            plannedRepetitions = block.repetitions,
                                            completedRepetitions = block.completedRepRounds.sum(),
                                            durationSeconds = block.durationSeconds,
                                            completedDurationSeconds = block.completedDurationRounds.sum(),
                                        )
                                    },
                                ),
                            )
                        }.getOrElse {
                            ("${workoutBlocks.size} exercises · $circuitRepeats rounds").take(1_000)
                        },
                        dataQualityFlags = "HOME_WORKOUT;NO_GPS",
                        createdAtEpochMillis = now,
                        updatedAtEpochMillis = now,
                    )))
                    draftRepository.delete(ownerId)
                    recoveryDraft = null
                    saveMessage = "Workout saved to your activity history!"
                    playerOpen = false
                    builderOpen = false
                },
            )
        }
    }
}

fun homeWorkoutExerciseNameResource(exerciseId: String): Int? = legacyExerciseNameRes[exerciseId]

@Composable
fun workoutExerciseName(id: String): String =
    homeWorkoutExerciseNameResource(id)?.let { stringResource(it) }
        ?: HomeWorkoutActivityCodec.customExerciseName(id)
        ?: builtInExercises.firstOrNull { it.id == id }?.displayName
        ?: stringResource(R.string.pace_custom_workout_exercise)

private fun exerciseCueFor(id: String): String {
    val customName = HomeWorkoutActivityCodec.customExerciseName(id)
    return builtInExercises.firstOrNull { it.id == id || (customName != null && it.displayName.equals(customName, ignoreCase = true)) }?.cue
        ?: "Focus on controlled form and steady breathing."
}

private data class PlayerStep(val block: WorkoutBlock?, val blockIndex: Int?, val round: Int, val roundIndex: Int, val isRest: Boolean)

private fun encodeSavedTemplate(blocks: List<WorkoutBlock>, rounds: Int, restSeconds: Int): String =
    JSONObject()
        .put("rounds", rounds)
        .put("restSeconds", restSeconds)
        .put("blocks", JSONArray(encodeWorkoutBlocks(blocks, "")))
        .toString()

private fun decodeSavedTemplate(raw: String): Triple<List<WorkoutBlock>, Int, Int> {
    val obj = JSONObject(raw)
    val rounds = obj.optInt("rounds", 1).coerceIn(1, 20)
    val rest = obj.optInt("restSeconds", 25).coerceIn(0, 600)
    val blocks = decodeWorkoutBlocks(obj.getJSONArray("blocks").toString())
    return Triple(blocks, rounds, rest)
}

private fun encodeWorkoutBlocks(blocks: List<WorkoutBlock>, title: String): String = JSONArray().apply {
    blocks.forEachIndexed { index, block ->
        put(JSONObject().put("id", block.id).put("exerciseId", block.exerciseId)
            .put("durationSeconds", block.durationSeconds ?: JSONObject.NULL)
            .put("repetitions", block.repetitions ?: JSONObject.NULL)
            .put("completedRepRounds", JSONArray(block.completedRepRounds))
            .put("completedDurationRounds", JSONArray(block.completedDurationRounds))
            .apply { if (index == 0) put("workoutTitle", title.trim().take(60)) })
    }
}.toString()

private fun workoutTitleFromDraft(value: String): String? = runCatching {
    JSONArray(value).getJSONObject(0).optString("workoutTitle").trim().take(60)
}.getOrNull()?.takeIf(String::isNotBlank)

private fun decodeWorkoutBlocks(value: String): List<WorkoutBlock> {
    val json = JSONArray(value)
    require(json.length() in 1..100)
    return (0 until json.length()).map { index ->
        val item = json.getJSONObject(index)
        val exerciseId = item.getString("exerciseId")
        require(homeWorkoutExerciseNameResource(exerciseId) != null || HomeWorkoutActivityCodec.customExerciseName(exerciseId) != null)
        val duration = item.optInt("durationSeconds").takeIf { !item.isNull("durationSeconds") }
        val repetitions = item.optInt("repetitions").takeIf { !item.isNull("repetitions") }
        val completedRepRounds = item.optJSONArray("completedRepRounds")?.let { values ->
            (0 until values.length()).map { values.getInt(it) }
        }.orEmpty()
        val completedDurationRounds = item.optJSONArray("completedDurationRounds")?.let { values ->
            (0 until values.length()).map { values.getInt(it) }
        }.orEmpty()
        require((duration != null) xor (repetitions != null))
        require(duration == null || duration in 1..3600)
        require(repetitions == null || repetitions in 1..500)
        require(completedRepRounds.size <= 20 && completedRepRounds.all { it in 0..(repetitions ?: 0) })
        require(completedDurationRounds.size <= 20 && completedDurationRounds.all { it in 0..(duration ?: 0) })
        WorkoutBlock(item.getString("id"), exerciseId, duration, repetitions, completedRepRounds, completedDurationRounds)
    }
}

private fun workoutStepCount(blocks: List<WorkoutBlock>, rounds: Int, restSeconds: Int): Int =
    blocks.size * rounds + if (restSeconds > 0) ((blocks.size - 1).coerceAtLeast(0) * rounds + (rounds - 1).coerceAtLeast(0)) else 0

@Composable
private fun LeapStyleWorkoutPlayer(
    workoutTitle: String,
    blocks: List<WorkoutBlock>,
    rounds: Int,
    restSeconds: Int,
    initialDraft: HomeWorkoutDraftEntity,
    onCheckpoint: suspend (HomeWorkoutDraftEntity) -> Unit,
    onClose: suspend () -> Unit,
    onSave: suspend (Long, List<WorkoutBlock>) -> Unit,
) {
    val context = LocalContext.current
    val steps = remember(blocks, rounds, restSeconds) {
        buildList {
            repeat(rounds) { round ->
                blocks.forEachIndexed { index, block ->
                    add(PlayerStep(block, index, round + 1, round, false))
                    if (restSeconds > 0 && (index < blocks.lastIndex || round < rounds - 1)) {
                        add(PlayerStep(null, null, round + 1, round, true))
                    }
                }
            }
        }
    }
    val sessionKey = "${initialDraft.ownerId}:${initialDraft.sessionStartedAtEpochMillis}"
    var playerBlocks by remember(sessionKey) {
        mutableStateOf(blocks.map { block ->
            block.copy(
                completedRepRounds = List(rounds) { block.completedRepRounds.getOrElse(it) { 0 } },
                completedDurationRounds = List(rounds) { block.completedDurationRounds.getOrElse(it) { 0 } },
            )
        })
    }
    val nowElapsed = SystemClock.elapsedRealtime()
    var stepIndex by remember(sessionKey) { mutableIntStateOf(initialDraft.stepIndex.coerceIn(0, steps.lastIndex)) }
    var getReadySeconds by remember(sessionKey) { mutableIntStateOf(if (initialDraft.stepIndex == 0 && initialDraft.elapsedActiveMillis == 0L) 10 else 0) }
    var paused by remember(sessionKey) { mutableStateOf(initialDraft.paused) }
    var activeStepTotalMillis by remember(sessionKey) {
        val initSec = if (steps[initialDraft.stepIndex.coerceIn(0, steps.lastIndex)].isRest) restSeconds else steps[initialDraft.stepIndex.coerceIn(0, steps.lastIndex)].block?.durationSeconds
        mutableLongStateOf((initSec ?: 0) * 1_000L)
    }
    var deadlineMillis by remember(sessionKey) {
        mutableLongStateOf(if (!initialDraft.paused && !initialDraft.finished && getReadySeconds == 0 && initialDraft.remainingStepMillis > 0) nowElapsed + initialDraft.remainingStepMillis else 0L)
    }
    var remainingMillis by remember(sessionKey) { mutableLongStateOf(initialDraft.remainingStepMillis.coerceAtLeast(0)) }
    var activeElapsedBase by remember(sessionKey) { mutableLongStateOf(initialDraft.elapsedActiveMillis.coerceAtLeast(0)) }
    var activeSegmentStarted by remember(sessionKey) {
        mutableStateOf(if (!initialDraft.paused && !initialDraft.finished && getReadySeconds == 0) nowElapsed else null)
    }
    var finished by remember(sessionKey) { mutableStateOf(initialDraft.finished) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var keepScreenOn by remember { mutableStateOf(true) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var soundEnabled by remember { mutableStateOf(true) }
    var lastBeepSecond by remember { mutableIntStateOf(-1) }

    val playerScope = rememberCoroutineScope()
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    // Optional Male Voice Coach (TextToSpeech) & Soft Countdown Chimes (ToneGenerator)
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.let { t ->
                    t.language = Locale.US
                    // Prefer a clear, natural male English voice when installed on the device
                    val maleHints = listOf("male", "tpd", "iom", "iob", "rjs", "end", "ene", "iol", "sfg")
                    val voices = runCatching { t.voices }.getOrNull().orEmpty()
                        .filter { it.locale.language.equals("en", ignoreCase = true) && !it.isNetworkConnectionRequired }
                    val preferredMale = voices.firstOrNull { v ->
                        val n = v.name.lowercase(Locale.US)
                        maleHints.any { hint -> n.contains(hint) }
                    } ?: voices.firstOrNull()
                    preferredMale?.let { runCatching { t.voice = it } }
                    // Deeper, calmer coach pitch and natural cadence
                    t.setPitch(0.80f)
                    t.setSpeechRate(0.95f)
                }
                ttsReady = true
            }
        }
        engine
    }
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 38) }.getOrNull()
    }
    DisposableEffect(tts, toneGenerator) {
        onDispose {
            runCatching { tts.stop(); tts.shutdown() }
            runCatching { toneGenerator?.release() }
        }
    }
    fun speak(message: String) {
        if (voiceEnabled && ttsReady) {
            runCatching { tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "pace-coach") }
        }
    }
    fun beep(high: Boolean = false) {
        if (soundEnabled) {
            runCatching {
                toneGenerator?.startTone(
                    if (high) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_SUP_PIP,
                    if (high) 120 else 55,
                )
            }
        }
    }

    DisposableEffect(view, keepScreenOn) {
        val previous = view.keepScreenOn
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = previous }
    }

    val step = steps.getOrNull(stepIndex)
    val baseDuration = if (step?.isRest == true) restSeconds else step?.block?.durationSeconds

    fun currentActiveMillis(): Long = (activeElapsedBase + (activeSegmentStarted?.let { (SystemClock.elapsedRealtime() - it).coerceAtLeast(0) } ?: 0L)).coerceAtLeast(0)
    fun currentRemainingMillis(): Long = if (!paused && baseDuration != null && deadlineMillis > 0) {
        (deadlineMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    } else remainingMillis

    suspend fun checkpoint(pausedValue: Boolean = paused, finishedValue: Boolean = finished) {
        val timeLeft = currentRemainingMillis()
        remainingMillis = timeLeft
        onCheckpoint(initialDraft.copy(
            blocksJson = encodeWorkoutBlocks(playerBlocks, workoutTitle),
            stepIndex = stepIndex,
            remainingStepMillis = timeLeft,
            elapsedActiveMillis = currentActiveMillis(),
            paused = pausedValue,
            finished = finishedValue,
            updatedAtEpochMillis = System.currentTimeMillis(),
        ))
    }
    fun checkpointSoon() { playerScope.launch { checkpoint() } }

    fun beginStep(index: Int) {
        activeElapsedBase = currentActiveMillis()
        activeSegmentStarted = SystemClock.elapsedRealtime()
        stepIndex = index.coerceIn(0, steps.lastIndex)
        paused = false
        lastBeepSecond = -1
        val targetStep = steps[stepIndex]
        val seconds = if (targetStep.isRest) restSeconds else targetStep.block?.durationSeconds
        if (seconds != null) {
            activeStepTotalMillis = seconds * 1_000L
            remainingMillis = activeStepTotalMillis
            deadlineMillis = SystemClock.elapsedRealtime() + remainingMillis
        } else {
            activeStepTotalMillis = 0L
            remainingMillis = 0L
            deadlineMillis = 0L
        }
    }

    /** Leap Fitness-style on-the-fly gap / timer adjustment (+20s / -10s). */
    fun adjustCurrentTimer(deltaSeconds: Int) {
        val deltaMillis = deltaSeconds * 1_000L
        val current = currentRemainingMillis()
        val updated = (current + deltaMillis).coerceIn(1_000L, 600_000L)
        remainingMillis = updated
        if (updated > activeStepTotalMillis) activeStepTotalMillis = updated
        if (!paused) {
            deadlineMillis = SystemClock.elapsedRealtime() + updated
        }
        lastBeepSecond = -1
        checkpointSoon()
    }

    fun advance(completed: Boolean = true) {
        steps.getOrNull(stepIndex)?.let { current ->
            val blockIndex = current.blockIndex
            val block = current.block
            if (blockIndex != null && block != null) {
                val existing = playerBlocks[blockIndex]
                if (block.repetitions != null) {
                    val values = existing.completedRepRounds.toMutableList()
                    values[current.roundIndex] = if (completed) block.repetitions else 0
                    playerBlocks = playerBlocks.toMutableList().also { it[blockIndex] = existing.copy(completedRepRounds = values) }
                } else if (block.durationSeconds != null) {
                    val values = existing.completedDurationRounds.toMutableList()
                    values[current.roundIndex] = if (completed) block.durationSeconds else 0
                    playerBlocks = playerBlocks.toMutableList().also { it[blockIndex] = existing.copy(completedDurationRounds = values) }
                }
            }
        }
        if (stepIndex >= steps.lastIndex) {
            activeElapsedBase = currentActiveMillis()
            activeSegmentStarted = null
            remainingMillis = 0
            deadlineMillis = 0
            finished = true
            beep(high = true)
            speak("Workout complete! Great job!")
            checkpointSoon()
        } else {
            beginStep(stepIndex + 1)
            checkpointSoon()
        }
    }

    fun togglePause() {
        val now = SystemClock.elapsedRealtime()
        if (paused) {
            paused = false
            activeSegmentStarted = now
            if (baseDuration != null) deadlineMillis = now + remainingMillis
        } else {
            remainingMillis = currentRemainingMillis()
            activeElapsedBase = currentActiveMillis()
            activeSegmentStarted = null
            paused = true
            deadlineMillis = 0
        }
        checkpointSoon()
    }

    // Get Ready 10-second countdown (Leap Fitness style)
    LaunchedEffect(getReadySeconds, paused) {
        if (getReadySeconds > 0 && !paused && !finished) {
            if (getReadySeconds == 10) speak("Ready to go! Get ready for your first exercise.")
            if (getReadySeconds in 1..3) beep(high = false)
            delay(1_000L)
            getReadySeconds -= 1
            if (getReadySeconds == 0) {
                beep(high = true)
                beginStep(0)
            }
        }
    }

    // Active / Rest countdown loop
    LaunchedEffect(deadlineMillis, paused, finished, getReadySeconds) {
        while (getReadySeconds == 0 && deadlineMillis > 0 && !paused && !finished) {
            val left = (deadlineMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            remainingMillis = left
            val secLeft = ((left + 999L) / 1_000L).toInt()
            if (secLeft in 1..3 && secLeft != lastBeepSecond) {
                lastBeepSecond = secLeft
                beep(high = false)
            }
            if (left == 0L) {
                beep(high = true)
                advance(completed = true)
                break
            }
            delay(minOf(left, 100L))
        }
    }

    // Voice & haptic announcements on step transition
    val currentStepLabel = step?.let { s ->
        if (s.isRest) "Rest" else workoutExerciseName(s.block?.exerciseId.orEmpty())
    }.orEmpty()
    val nextStepLabel = steps.getOrNull(stepIndex + 1)?.let { next ->
        if (next.isRest) "Rest" else workoutExerciseName(next.block?.exerciseId.orEmpty())
    }
    LaunchedEffect(stepIndex, getReadySeconds, finished) {
        if (getReadySeconds == 0 && !finished && step != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (step.isRest) {
                val upNext = nextStepLabel?.let { " Next up, $it." }.orEmpty()
                speak("Take a rest.$upNext")
            } else {
                val metric = step.block?.durationSeconds?.let { "for $it seconds" }
                    ?: step.block?.repetitions?.let { "$it repetitions" }.orEmpty()
                speak("Start $currentStepLabel $metric.")
            }
        }
    }

    LaunchedEffect(stepIndex, paused, finished, getReadySeconds) {
        while (getReadySeconds == 0 && !finished && !paused) {
            delay(1_000L)
            remainingMillis = currentRemainingMillis()
            checkpoint()
        }
    }

    val isRestPhase = getReadySeconds == 0 && !finished && step?.isRest == true
    val containerColor = if (isRestPhase) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background
    val contentColor = MaterialTheme.colorScheme.onBackground

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Bar: Progress + Audio/Voice/Close Controls
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(workoutTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (!finished && step != null) {
                            Text(
                                "Round ${step.round}/$rounds · Step ${stepIndex + 1}/${steps.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = contentColor.copy(alpha = 0.78f),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(
                            onClick = { soundEnabled = !soundEnabled },
                            colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                        ) { Text(if (soundEnabled) "Beep On" else "Mute", style = MaterialTheme.typography.labelMedium) }
                        TextButton(
                            onClick = { voiceEnabled = !voiceEnabled },
                            colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                        ) { Text(if (voiceEnabled) "Voice On" else "Voice Off", style = MaterialTheme.typography.labelMedium) }
                        TextButton(
                            onClick = {
                                playerScope.launch {
                                    if (!paused && !finished) togglePause()
                                    checkpoint(pausedValue = true)
                                    onClose()
                                }
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                        ) { Text("Exit") }
                    }
                }
                if (!finished) {
                    LinearProgressIndicator(
                        progress = { ((stepIndex + 1).toFloat() / steps.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = contentColor.copy(alpha = 0.2f),
                    )
                }
            }

            // Center Stage
            Column(
                Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when {
                    finished -> {
                        val completedSec = (currentActiveMillis() / 1_000).coerceAtLeast(1)
                        val estKcal = (completedSec * 0.12).toInt().coerceAtLeast(5)
                        Text("WORKOUT COMPLETE!", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(workoutTitle, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(20.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CompletionStatTile("Time", "%d:%02d".format(completedSec / 60, completedSec % 60), Modifier.weight(1f))
                            CompletionStatTile("Exercises", "${blocks.size * rounds}", Modifier.weight(1f))
                            CompletionStatTile("Est. Burn", "$estKcal kcal", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(24.dp))
                        if (saveError) Text(stringResource(R.string.pace_workout_saved_error), color = MaterialTheme.colorScheme.error)
                        PacePrimaryButton(
                            label = if (saving) "Saving..." else "Save to History",
                            enabled = !saving,
                            onClick = { saving = true; saveError = false },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        )
                        LaunchedEffect(saving) {
                            if (saving) {
                                try { onSave(completedSec, playerBlocks); saving = false }
                                catch (_: Exception) { saving = false; saveError = true }
                            }
                        }
                    }

                    getReadySeconds > 0 -> {
                        Text("READY TO GO!", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "First up: ${workoutExerciseName(blocks.first().exerciseId)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                        CircularCountdownRing(
                            progress = (getReadySeconds / 10f).coerceIn(0f, 1f),
                            centerText = "$getReadySeconds",
                            subText = "seconds",
                            ringColor = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            textColor = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(24.dp))
                        Button(
                            onClick = {
                                getReadySeconds = 0
                                beep(high = true)
                                beginStep(0)
                            },
                            modifier = Modifier.height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) { Text("Start Now") }
                    }

                    isRestPhase -> {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Text(
                                "REST · GAP TIMER",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        val secLeft = ((remainingMillis + 999L) / 1_000L).toInt()
                        val ringProgress = if (activeStepTotalMillis > 0) (remainingMillis.toFloat() / activeStepTotalMillis.toFloat()).coerceIn(0f, 1f) else 0f
                        CircularCountdownRing(
                            progress = ringProgress,
                            centerText = "%02d:%02d".format(secLeft / 60, secLeft % 60),
                            subText = if (paused) "PAUSED" else "recover",
                            ringColor = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            textColor = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(22.dp))
                        // Leap Fitness iconic Gap Timer adjustment row: -10s | +20s | Skip Rest
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { adjustCurrentTimer(-10) },
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) { Text("-10s", fontWeight = FontWeight.Bold) }
                            FilledTonalButton(
                                onClick = { adjustCurrentTimer(+20) },
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) { Text("+20s", fontWeight = FontWeight.Bold) }
                            Button(
                                onClick = { advance(completed = true) },
                                modifier = Modifier.weight(1.1f).height(50.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) { Text("Skip", fontWeight = FontWeight.Bold) }
                        }
                        Spacer(Modifier.height(20.dp))
                        // Up Next Preview Card
                        steps.getOrNull(stepIndex + 1)?.block?.let { upcoming ->
                            ElevatedCard(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("NEXT UP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                        Text(workoutExerciseName(upcoming.exerciseId), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    }
                                    val upcomingTarget = upcoming.durationSeconds?.let { "${it}s" } ?: "${upcoming.repetitions ?: 0} reps"
                                    Text(upcomingTarget, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }

                    step != null -> {
                        val exId = step.block?.exerciseId.orEmpty()
                        Text(workoutExerciseName(exId), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            exerciseCueFor(exId),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(24.dp))
                        val reps = step.block?.repetitions
                        if (baseDuration != null) {
                            val secLeft = ((remainingMillis + 999L) / 1_000L).toInt()
                            val ringProgress = if (activeStepTotalMillis > 0) (remainingMillis.toFloat() / activeStepTotalMillis.toFloat()).coerceIn(0f, 1f) else 0f
                            CircularCountdownRing(
                                progress = ringProgress,
                                centerText = "%02d:%02d".format(secLeft / 60, secLeft % 60),
                                subText = if (paused) "PAUSED" else "remaining",
                                ringColor = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                textColor = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                FilledTonalButton(onClick = { adjustCurrentTimer(-10) }) { Text("-10s") }
                                FilledTonalButton(onClick = { adjustCurrentTimer(+15) }) { Text("+15s") }
                            }
                        } else if (reps != null) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(190.dp),
                            ) {
                                Column(
                                    Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text("× $reps", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text("repetitions", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        nextStepLabel?.let { nextName ->
                            Text("Up next: $nextName", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Bottom Transport Bar (Previous / Pause-Resume / Done-Skip)
            if (!finished && getReadySeconds == 0 && step != null) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        enabled = stepIndex > 0,
                        onClick = { beginStep(stepIndex - 1); checkpointSoon() },
                        modifier = Modifier.weight(0.75f).height(56.dp),
                        contentPadding = PaddingValues(0.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor),
                    ) { Icon(PaceAppIcons.Back, stringResource(R.string.pace_workout_previous), Modifier.size(22.dp)) }

                    Button(
                        onClick = { togglePause() },
                        modifier = Modifier.weight(1.4f).height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (paused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            contentColor = if (paused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary,
                        ),
                    ) {
                        Icon(if (paused) PaceAppIcons.Play else PaceAppIcons.Pause, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (paused) R.string.pace_workout_resume else R.string.pace_workout_pause), maxLines = 1, style = MaterialTheme.typography.titleMedium)
                    }

                    Button(
                        onClick = { advance(completed = baseDuration == null) },
                        modifier = Modifier.weight(1f).height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(if (baseDuration == null) "Done ✓" else "Skip", maxLines = 1, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CircularCountdownRing(
    progress: Float,
    centerText: String,
    subText: String,
    ringColor: androidx.compose.ui.graphics.Color,
    trackColor: androidx.compose.ui.graphics.Color,
    textColor: androidx.compose.ui.graphics.Color,
) {
    Box(Modifier.size(216.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerText, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = textColor)
            Text(subText, style = MaterialTheme.typography.labelLarge, color = textColor.copy(alpha = 0.72f))
        }
    }
}

@Composable
private fun CompletionStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
