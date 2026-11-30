// NOTE: This file contains the canonical data layer entities.
// com.apexfit.app.utils.Typealiases.kt provides aliases (e.g., utils.WeightEntry = data.WeightEntry)
// for historical reasons. Always import from com.apexfit.app.data directly.
package com.apexfit.app.data

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Embedded
import com.apexfit.app.utils.exerciseNameToSlug

@Entity(
    tableName = "body_weights",
    indices = [Index(value = ["date", "time"])]
)
data class WeightEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, // YYYY-MM-DD
    val time: String = "12:00", // HH:mm
    val weight: Double,
    @ColumnInfo(name = "unit", defaultValue = "'kg'") val unit: String = "kg"
) {
    constructor(date: String, weight: Double) : this(id = 0, date = date, time = "12:00", weight = weight)
}

data class TrendPoint(
    val date: String,
    val weight: Double,
    val trendWeight: Double
) {
    val raw: Double get() = weight
    val trend: Double get() = trendWeight
}

@Entity(
    tableName = "nutrition_logs",
    indices = [Index(value = ["date"])]
)
data class NutritionEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, // YYYY-MM-DD
    val name: String = "Logged Meal", // Food/meal name description
    val time: String = "12:00", // HH:mm
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double
) {
    constructor(date: String, calories: Int, protein: Int, carbs: Int, fat: Int) : this(
        id = 0,
        date = date,
        name = "Logged Meal",
        time = "12:00",
        calories = calories,
        protein = protein.toDouble(),
        carbs = carbs.toDouble(),
        fat = fat.toDouble()
    )
}

/**
 * A completed (or partial) workout session.
 * @param id UUID string generated at commit time by WorkoutSessionManager.commitToDatabase.
 *   Used as the FK target for ExerciseSet.sessionId.
 *   Format: UUID.randomUUID().toString()
 */
@Entity(
    tableName = "workout_sessions",
    indices = [
        Index(value = ["date"]),
        // Fix D-L8: The single-column index on 'completed' is made redundant by the compound index
        // [completed, date] which covers queries filtering on completed (as the leading column).
        // Similarly, the single-column index on 'sessionType' is made redundant by the compound index
        // [sessionType, completed, date] which covers queries filtering on sessionType.
        Index(value = ["completed", "date"]),
        Index(value = ["sessionType", "completed", "date"])
    ]
)
data class TrainingSession(
    @PrimaryKey val id: String, // unique session UUID or string
    val date: String, // YYYY-MM-DD
    val sessionType: String, // e.g. "Upper A"
    val completed: Boolean,
    val durationMinutes: Int,
    val sessionFeel: Int, // 1 to 5
    @ColumnInfo(name = "training_week_id") val trainingWeekId: Long? = null,
    @ColumnInfo(name = "plan_session_id") val planSessionId: Long? = null,
    @ColumnInfo(name = "status", defaultValue = "'completed'") val status: String? = "completed",
    @ColumnInfo(name = "readiness_score_at_start") val readinessScoreAtStart: Int? = null,
    @ColumnInfo(name = "notes") val notes: String? = null,
    @ColumnInfo(name = "started_at") val startedAt: Long? = null,
    @ColumnInfo(name = "completed_at") val completedAt: Long? = null,
    @ColumnInfo(name = "schedule_occurrence_id") val scheduleOccurrenceId: String? = null,
    @ColumnInfo(name = "training_format") val trainingFormat: String? = null
)

@Entity(
    tableName = "exercise_sets",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["exerciseId"]),
        Index(value = ["exerciseId", "completed", "isWarmup"]),
        Index(value = ["muscleGroup"]),
        Index(value = ["muscleGroup", "completed", "isWarmup"])
    ],
    foreignKeys = [
        ForeignKey(
            entity = TrainingSession::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Exercise::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.NO_ACTION
        )
    ]
)
/**
 * Represents a single set within a workout session.
 *
 * @param effectiveSetValue A 0.0-1.0 app-specific effort weighting derived
 *   from RPE. It is a heuristic summary score, not a percentage of hypertrophy.
 *   ProgressionEngine.calculateEffectiveSetValue(rpe).
 *   Values: RPE 10→1.0, 9→0.90, 8→0.75, 7→0.50, 5–6→0.25.
 *   Used in AlgorithmEngine.calcEffectiveSets for effort-weighted set summaries.
 */
data class ExerciseSet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String = "",
    val exerciseId: String = "",
    val exerciseName: String = "",
    val muscleGroup: String = "",
    val weight: Double,
    val reps: Int,
    val rpe: Int,
    val isWarmup: Boolean,
    val restTaken: Int = 0,
    val completed: Boolean,
    val repsInReserve: Int = 2,
    val effectiveSetValue: Double = 0.0,
    @ColumnInfo(name = "weight_unit") val weightUnit: String = "kg",
    @ColumnInfo(name = "occurrence_index") val occurrenceIndex: Int? = null,
    @ColumnInfo(name = "set_number") val setNumber: Int? = null,
    @ColumnInfo(name = "source_plan_exercise_id") val sourcePlanExerciseId: Long? = null,
    @ColumnInfo(name = "set_completed_at") val setCompletedAt: Long? = null,
    @ColumnInfo(name = "advanced_details") val advancedDetails: String? = null,
    @ColumnInfo(name = "secondary_muscle_snapshot") val secondaryMuscleSnapshot: String? = null,
    @ColumnInfo(name = "set_observation") val setObservation: String? = null
) {
    constructor(weight: Double, reps: Int, rpe: Int = 7, isWarmup: Boolean = false, completed: Boolean = true) : this(
        id = 0,
        sessionId = "",
        exerciseId = "",
        exerciseName = "",
        muscleGroup = "",
        weight = weight,
        reps = reps,
        rpe = rpe,
        isWarmup = isWarmup,
        restTaken = 0,
        completed = completed,
        repsInReserve = 2,
        effectiveSetValue = 0.0,
        weightUnit = "kg"
    )
}

data class SessionResult(
    val sessionFeel: Int,
    val durationMinutes: Int,
    val exercises: List<ExerciseSet>
)

data class PlateauResult(
    val isPlateaued: Boolean = false,
    val interventionRecommendation: String = "", // Deload Week, Rep Range Shift, Exercise Swap, Volume Increase
    val severity: String = "",
    val interventions: List<String> = emptyList(),
    val daysStalled: Int = 0
)

data class FatigueRatio(
    val ratio: Double, // acute to chronic volume ratio
    val riskStatus: String // Low, Medium, High
)

data class VolumeData(
    val muscleGroup: String,
    val setVolume: Int,
    val effectiveSets: Int,
    val hypertrophicScore: Double
)

@Entity(
    tableName = "workout_programs",
    indices = [Index(value = ["isActive"]), Index(value = ["createdAt"])]
)
data class WorkoutPlan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val goal: String,
    val isActive: Boolean,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "description") val description: String? = null,
    @ColumnInfo(name = "days_per_week", defaultValue = "4") val daysPerWeek: Int? = 4,
    @ColumnInfo(name = "is_template", defaultValue = "0") val isTemplate: Int? = 0,
    @ColumnInfo(name = "source", defaultValue = "'manual'") val source: String? = "manual",
    @ColumnInfo(name = "import_raw_text") val importRawText: String? = null,
    @ColumnInfo(name = "activated_at") val activatedAt: Long? = null,
    @ColumnInfo(name = "cycle_weeks", defaultValue = "1") val cycleWeeks: Int = 1,
    @ColumnInfo(name = "cycle_anchor_monday") val cycleAnchorMonday: String? = null
)

@Entity(
    tableName = "plan_sessions",
    indices = [Index(value = ["planId"])],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutPlan::class,
            parentColumns = ["id"],
            childColumns = ["planId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class PlanSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val label: String, // e.g., "Upper A"
    val day: String, // e.g., "Monday"
    val focus: String, // Muscle group description
    @ColumnInfo(name = "cycle_week", defaultValue = "1") val cycleWeek: Int = 1
)

@Entity(
    tableName = "plan_exercises",
    indices = [
        Index(value = ["planSessionId"]),
        Index(value = ["exerciseId"])
    ],
    foreignKeys = [
        ForeignKey(
            entity = PlanSession::class,
            parentColumns = ["id"],
            childColumns = ["planSessionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Exercise::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.NO_ACTION
        )
    ]
)
data class PlanExercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planSessionId: Long,
    @ColumnInfo(name = "exerciseId", defaultValue = "")
    var exerciseId: String = "",
    val name: String,
    val muscleGroup: String,
    val sets: Int,
    val repsMin: Int,
    val repsMax: Int,
    val weight: Double,
    // FIX (§9 item 5 / BUG-V4-018): explicit unit column — "kg" for all new
    // plans; pre-existing rows get "kg" as column default, then canonicalization
    // in DataStoreManager converts any lb-authored rows on first v22 launch.
    @ColumnInfo(name = "weight_unit", defaultValue = "'kg'")
    val weightUnit: String = "kg",
    val restSeconds: Int,
    val notes: String,
    @ColumnInfo(name = "group_key") val groupKey: String? = null,
    @ColumnInfo(name = "group_transition_rest") val groupTransitionRest: Int? = null,
    @ColumnInfo(name = "group_round_rest") val groupRoundRest: Int? = null
)

@Entity(
    tableName = "personal_records",
    indices = [Index(value = ["exerciseId"])],
    foreignKeys = [
        ForeignKey(
            entity = Exercise::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
@Keep
data class PersonalRecord(
    @PrimaryKey val id: String, // exerciseId_type
    val exerciseId: String,
    val type: String, // max_weight, volume, estimated_1rm
    val value: Double,
    val date: String
)

data class PersonalRecordWithName(
    @Embedded val record: PersonalRecord,
    @ColumnInfo(name = "exerciseName") val displayName: String?
)

@Entity(
    tableName = "body_measurements",
    indices = [Index(value = ["date"]), Index(value = ["bodyPart", "date"])]
)
data class BodyMeasurement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bodyPart: String, // Neck, Shoulders, Chest, Left Bicep, etc.
    val value: Double,
    val unit: String, // "cm" or "inches"
    val date: String // YYYY-MM-DD
)

data class MuscleRecoveryStatus(
    val muscleGroup: String,
    val hoursRemaining: Int,
    val recoveryFraction: Float, // 0.0 to 1.0
    val lastTrainedDate: String
)

@Entity(
    tableName = "detected_patterns",
    indices = [Index(value = ["confidence"])]
)
data class DetectedPatternEntity(
    @PrimaryKey val id: String,
    val type: String,
    val title: String,
    val description: String,
    val confidence: Float,
    val actionable: String,
    val detectedAt: String
)

// ── Active session state — lives in memory during a workout ──────

@Keep
data class ActiveSet(
    val setNumber: Int,
    val weight: Double,
    val reps: Int,
    val rpe: Int = 0,
    val isWarmup: Boolean = false,
    val restTakenSeconds: Int = 0,
    val completedAt: Long = 0L,
    val completed: Boolean = false,
    val repsInReserve: Int = 2,
    val weightUnit: String = "kg",
    val advancedDetails: String? = null,
    val setObservation: String? = null
)

@Keep
data class ActiveExercise(
    val exerciseId: String,
    val exerciseName: String,
    val muscleGroup: String,
    val sets: MutableList<ActiveSet>,
    val restSeconds: Int? = null,
    val targetRepsMin: Int? = null,
    val targetRepsMax: Int? = null,
    val loadContext: String? = null,
    val volumeAdjustment: com.apexfit.app.utils.SetVolumeAdjustment? = null,
    val occurrenceKey: String? = null,
    val sourcePlanExerciseId: Long? = null,
    val secondaryMuscleSnapshot: String? = null,
    val progressionProposal: com.apexfit.app.utils.ConfirmedProgressionProposal? = null
) {
    /** Execution identity; catalog exerciseId is always preserved for historical records. */
    val executionKey: String get() = occurrenceKey ?: exerciseId
}

/** Monotonic checkpoint: only comparable within the same verified boot. */
@Keep
data class ActiveRestCheckpoint(
    val exerciseKey: String,
    val setIndex: Int,
    val startedElapsedMs: Long,
    val deadlineElapsedMs: Long,
    val bootCount: Int?,
    val totalSeconds: Int,
    val adjustmentSeconds: Int = 0
)

/** Explicit session-local group of consecutive initial exercise occurrences. */
@Keep
data class ActiveCircuit(
    val memberCount: Int,
    val transitionRestSeconds: Int,
    val roundRestSeconds: Int
)

/** Frozen occurrence range copied from an explicitly grouped plan at workout start. */
@Keep
data class ActiveWorkoutGroup(val key: String, val firstIndex: Int, val memberCount: Int,
                              val transitionRestSeconds: Int, val roundRestSeconds: Int)

/** Persisted unfinished working bout; never a completed exercise-set row. */
@Keep
data class ActiveBoutDraft(val exerciseKey: String, val setIndex: Int, val payload: String)

@Keep
data class ActiveSession(
    val planSessionId: String,
    val sessionType: String,
    val startTime: Long = System.currentTimeMillis(),
    val readinessScore: Int? = null,
    val notes: String? = null,
    val exercises: MutableList<ActiveExercise>,
    val schemaVersion: Int = 10,
    val sessionId: String = java.util.UUID.randomUUID().toString(),
    val cursorIndex: Int? = null,
    val skippedOccurrenceIndices: List<Int>? = null,
    val restCheckpoint: ActiveRestCheckpoint? = null,
    val circuit: ActiveCircuit? = null,
    val startedLocalDate: String? = null,
    val scheduleOccurrenceId: String? = null,
    val reservedOccurrenceId: String? = null,
    val reservationRecordedAt: Long? = null,
    val permanentGroups: List<ActiveWorkoutGroup>? = null,
    val liveBout: ActiveBoutDraft? = null
) {
    companion object {
        const val CURRENT_VERSION = 10
    }
}

data class LastSetWithDate(
    val id: Long,
    val sessionId: String,
    val exerciseId: String,
    val exerciseName: String,
    val muscleGroup: String,
    val weight: Double,
    val reps: Int,
    val rpe: Int,
    val isWarmup: Boolean,
    val restTaken: Int,
    val completed: Boolean,
    val date: String,
    val repsInReserve: Int = 2,
    @ColumnInfo(name = "occurrence_index") val occurrenceIndex: Int? = null,
    @ColumnInfo(name = "advanced_details") val advancedDetails: String? = null,
    @ColumnInfo(name = "weight_unit") val weightUnit: String = "kg",
    @ColumnInfo(name = "set_observation") val setObservation: String? = null,
    @ColumnInfo(name = "source_plan_exercise_id") val sourcePlanExerciseId: Long? = null,
    @ColumnInfo(name = "set_number") val setNumber: Int? = null,
    @ColumnInfo(name = "training_format") val trainingFormat: String? = null
)

data class EffectiveSetsData(
    val exerciseId: String,
    val currentEffectiveSets: Double,  // e.g., 2.4
    val targetEffectiveSets: Double,   // e.g., 12.0
    val lastSetEffectiveness: Double,  // e.g., 0.75
    val lastSetRPE: Int,
    val progress: Double               // e.g., 20.0 (percent)
)

// Consolidated Utility and Algorithm Models
data class NutritionTargets(val calories: Int, val protein: Int, val carbs: Int, val fat: Int, val weeklyTrainingSessions: Int = 4)
data class TrainingDayTargets(
    val trainingDayCalories: Int,
    val restDayCalories: Int,
    val trainingDayProtein: Int,
    val restDayProtein: Int,
    val trainingDayCarbs: Int,
    val restDayCarbs: Int,
    val fat: Int  // fat stays constant both days
)
data class TDEEResult(val tdee: Int?, val confidence: String, val avgCalories: Int, val weightChangeKg: Double)
data class ComplianceResult(
    val calories: Int, val protein: Int, val training: Int, val overall: Int, val weakestDay: String?,
    val confirmedNutritionDays: Int = 0, val evaluatedDays: Int = 0, val nutritionCoverage: Int = 0,
    val nutritionComparisonAvailable: Boolean = false, val trainingComparisonAvailable: Boolean = false
)
data class FatigueResult(val ratio: Double?, val status: String, val statusLabel: String, val recommendation: String, val acuteLoad: Double, val chronicLoad: Double)
data class DiminishingResult(val status: String, val message: String, val suggestions: List<String> = emptyList(), val slope: Double = 0.0)
data class WeakPoint(val muscle: String, val displayName: String, val overallScore: Int, val trend: String)
data class DeloadResult(val recommendation: String, val urgency: String, val signals: Int, val protocol: List<String> = emptyList())
data class HeatmapEntry(val volume: Int, val intensity: Int, val level: String, val colorHex: String)

data class DetectedPattern(
    val id: String,
    val type: String,
    val title: String,
    val description: String,
    val confidence: Float,
    val actionable: String,
    val detectedAt: String
)

data class SessionReadiness(
    val score: Int,
    val label: String,
    val colorHex: String,
    val prediction: String,
    val recommendation: String,
    val factors: List<ReadinessFactor>
)

data class ReadinessFactor(
    val name: String,
    val impact: String,
    val value: String
)

data class PersonalPattern(
    val dayOfWeek: String,
    val avgCalories: Double,
    val avgProtein: Double,
    val avgCompliance: Double
)


data class UserIntelligenceProfile(
    val totalSessionsLogged: Int,
    val avgWeeklyCompliance: Int,
    val strongestDay: String,
    val weakestDay: String,
    val bestPerformingSessionType: String,
    val personalMEV: Map<String, Int>,
    val personalMAV: Map<String, Int>,
    val detectedPatterns: List<DetectedPattern>,
    val dataRichness: String,
    val lastUpdated: String
)

data class StreakInfo(val current: Int, val max: Int = 0)
data class StreakResult(val nutrition: StreakInfo, val training: StreakInfo = StreakInfo(0))

data class ExerciseLog(
    val id: String,
    val name: String,
    val muscleGroup: String,
    val sets: List<com.apexfit.app.data.ExerciseSet>,
    val secondaryMuscles: List<String> = emptyList()
)

data class RichTrainingSession(
    val date: String,
    val sessionType: String,
    val completed: Boolean,
    val sessionFeel: Int = 3,
    val durationMinutes: Int = 0,
    val exercises: List<ExerciseLog> = emptyList(),
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val savedPartial: Boolean = false
)

/** Atomic active-plan read projection. Not an immutable historical schedule. */
data class CalendarPlanSnapshot(
    @Embedded val plan: WorkoutPlan,
    @androidx.room.Relation(parentColumn = "id", entityColumn = "planId")
    val sessions: List<PlanSession>
)

data class SavedWorkoutFacts(
    @Embedded val session: TrainingSession,
    @androidx.room.Relation(parentColumn = "id", entityColumn = "sessionId")
    val sets: List<ExerciseSet>
)

data class StrengthExerciseOption(val exerciseId: String, val name: String, val category: String, val equipment: String)

/** Read projection only; does not change the Room schema. */
data class AnalyticsWorkingSet(
    @androidx.room.Embedded val set: ExerciseSet,
    val analyticsDate: String,
    val analyticsSessionType: String,
    val analyticsSessionCompleted: Boolean,
    val analyticsStatus: String?,
    val analyticsStartedAt: Long?,
    val analyticsCompletedAt: Long?,
    val analyticsSecondaryMuscles: List<String>,
    val analyticsCatalogPresent: Boolean = true,
    val analyticsTrainingFormat: String? = null
)

@Entity(
    tableName = "exercises",
    indices = [androidx.room.Index(value = ["name"], unique = true)]
)
data class Exercise(
    @PrimaryKey val id: String,
    val name: String,
    val category: String, // e.g., "Barbell", "Dumbbell", "Machine", "Cable", "Bodyweight"
    @ColumnInfo(name = "primary_muscle") val primaryMuscle: String, // e.g., "Chest", "Back", "Quads"
    @ColumnInfo(name = "secondary_muscles") val secondaryMuscles: List<String> = emptyList(), // JSON array of strings
    @ColumnInfo(name = "equipment_required") val equipmentRequired: String,
    @ColumnInfo(name = "is_bilateral", defaultValue = "1") val isBilateral: Int = 1,
    @ColumnInfo(name = "is_user_created", defaultValue = "0") val isUserCreated: Int = 0,
    @ColumnInfo(name = "is_deleted", defaultValue = "0") val isDeleted: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "exercise_metadata",
    foreignKeys = [
        androidx.room.ForeignKey(
            entity = Exercise::class,
            parentColumns = ["id"],
            childColumns = ["exercise_id"],
            onDelete = androidx.room.ForeignKey.CASCADE
        )
    ]
)
data class ExerciseMetadata(
    @PrimaryKey @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "fatigue_cost_coefficient", defaultValue = "1.0") val fatigueCostCoefficient: Double = 1.0,
    @ColumnInfo(name = "systemic_multiplier", defaultValue = "1.0") val systemicMultiplier: Double = 1.0,
    @ColumnInfo(name = "default_progression_increment_kg", defaultValue = "2.5") val defaultProgressionIncrementKg: Double = 2.5,
    @ColumnInfo(name = "min_reps", defaultValue = "1") val minReps: Int = 1,
    @ColumnInfo(name = "max_reps", defaultValue = "30") val maxReps: Int = 30,
    @ColumnInfo(name = "default_rest_seconds", defaultValue = "120") val defaultRestSeconds: Int = 120,
    @ColumnInfo(name = "force_type", defaultValue = "'push'") val forceType: String = "push",
    @ColumnInfo(name = "recovery_tau_days", defaultValue = "1.2") val recoveryTauDays: Double = 1.2,
    @ColumnInfo(name = "notes") val notes: String? = null,
    @ColumnInfo(name = "stalledSessions", defaultValue = "0") val stalledSessions: Int = 0
)

