package com.apexfit.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.apexfit.app.utils.AppConstants
import kotlinx.coroutines.flow.Flow

@Dao
interface FitnessDao {

    // Weight Entry Queries
    @Query("SELECT * FROM body_weights WHERE date >= :cutoffDate ORDER BY date DESC, time DESC, id DESC")
    fun getWeightEntriesFromFlow(cutoffDate: String): Flow<List<WeightEntry>>

    @Query("SELECT * FROM body_weights WHERE date >= :since ORDER BY date DESC, time DESC, id DESC")
    fun getWeightEntriesSinceFlow(since: String): Flow<List<WeightEntry>>

    @Query("SELECT * FROM body_weights WHERE date >= :cutoffDate ORDER BY date DESC, time DESC, id DESC")
    suspend fun getWeightEntriesSince(cutoffDate: String): List<WeightEntry>

    @Query("SELECT * FROM body_weights ORDER BY date DESC, time DESC, id DESC LIMIT :limit")
    suspend fun getWeightEntries(limit: Int = 365): List<WeightEntry>

    @Query("SELECT * FROM body_weights ORDER BY date DESC, time DESC, id DESC")
    fun observeAllWeightEntries(): Flow<List<WeightEntry>>

    @Query("SELECT * FROM body_weights WHERE id = :id LIMIT 1")
    suspend fun getWeightEntryById(id: Long): WeightEntry?

    @Query("UPDATE body_weights SET weight = :weightKg, unit = 'kg' WHERE id = :id")
    suspend fun updateWeightById(id: Long, weightKg: Double): Int

    @Insert
    suspend fun insertWeightEntry(entry: WeightEntry)

    @Query("DELETE FROM body_weights WHERE id = :id")
    suspend fun deleteWeightEntryById(id: Long)

    @Query("DELETE FROM body_weights WHERE date = :date")
    suspend fun deleteWeightEntry(date: String)

    // Nutrition Queries
    @Query("SELECT * FROM nutrition_logs WHERE date >= :cutoffDate ORDER BY date DESC")
    fun getNutritionEntriesFromFlow(cutoffDate: String): Flow<List<NutritionEntry>>

    @Query("""
        SELECT * FROM nutrition_logs
        WHERE date >= :since
        ORDER BY date DESC
    """)
    fun getNutritionEntriesSinceFlow(since: String): Flow<List<NutritionEntry>>

    @Query("SELECT * FROM nutrition_logs WHERE date >= :cutoffDate")
    suspend fun getNutritionEntriesSince(cutoffDate: String): List<NutritionEntry>

    @Query("SELECT * FROM nutrition_logs WHERE date = :date ORDER BY time DESC")
    fun getNutritionForDateFlow(date: String): Flow<List<NutritionEntry>>

    @Query("SELECT * FROM nutrition_logs WHERE date = :date ORDER BY time DESC")
    suspend fun getNutritionForDate(date: String): List<NutritionEntry>

    @Insert
    suspend fun insertNutritionEntry(entry: NutritionEntry)

    @Query("DELETE FROM nutrition_logs WHERE id = :id")
    suspend fun deleteNutritionEntryById(id: Long)

    @Query("DELETE FROM nutrition_logs WHERE date = :date")
    suspend fun deleteNutritionEntry(date: String)

    // Immutable schedule evidence. Only inserts are exposed; reset clears the database.
    @Insert
    suspend fun insertScheduleRevision(revision: ScheduleRevision): Long

    @Insert
    suspend fun insertScheduleRevisionSlots(slots: List<ScheduleRevisionSlot>)

    @Transaction
    @Query("SELECT * FROM schedule_revisions ORDER BY id DESC LIMIT 1")
    suspend fun getLatestScheduleRevision(): ScheduleRevisionSnapshot?

    @Transaction
    @Query("SELECT * FROM schedule_revisions WHERE effectiveFrom <= :date ORDER BY effectiveFrom DESC, id DESC LIMIT 1")
    suspend fun getScheduleRevisionForDate(date: String): ScheduleRevisionSnapshot?

    @Transaction
    @Query("""
        SELECT * FROM schedule_revisions
        WHERE effectiveFrom <= :end AND
            (effectiveFrom >= :start OR id = (SELECT id FROM schedule_revisions
             WHERE effectiveFrom < :start ORDER BY effectiveFrom DESC, id DESC LIMIT 1))
        ORDER BY effectiveFrom, id
    """)
    fun observeScheduleRevisions(start: String, end: String): Flow<List<ScheduleRevisionSnapshot>>

    @Upsert
    suspend fun upsertScheduleDisposition(disposition: ScheduleDisposition)

    @Query("DELETE FROM schedule_dispositions WHERE occurrenceId = :occurrenceId")
    suspend fun clearScheduleDisposition(occurrenceId: String)

    @Query("SELECT * FROM schedule_dispositions WHERE scheduledDate BETWEEN :start AND :end")
    fun observeScheduleDispositions(start: String, end: String): Flow<List<ScheduleDisposition>>

    @Query("SELECT * FROM workout_sessions WHERE date = :date AND schedule_occurrence_id = :occurrenceId")
    suspend fun getOccurrenceWorkouts(date: String, occurrenceId: String): List<TrainingSession>

    @Insert
    suspend fun insertScheduleWorkoutAssociation(association: ScheduleWorkoutAssociation)

    @Query("DELETE FROM schedule_workout_associations WHERE occurrenceId = :occurrenceId")
    suspend fun clearScheduleWorkoutAssociation(occurrenceId: String)

    @Query("SELECT * FROM schedule_workout_associations WHERE occurrenceId = :occurrenceId")
    suspend fun getScheduleWorkoutAssociation(occurrenceId: String): ScheduleWorkoutAssociation?

    @Query("SELECT * FROM schedule_workout_associations WHERE sessionId = :sessionId")
    suspend fun getAssociationForWorkout(sessionId: String): ScheduleWorkoutAssociation?

    @Transaction
    @Query("SELECT * FROM schedule_workout_associations WHERE scheduledDate BETWEEN :start AND :end")
    fun observeScheduleWorkoutAssociations(start: String, end: String): Flow<List<RescheduledWorkoutSnapshot>>

    @Transaction
    @Query("""
        SELECT a.* FROM schedule_workout_associations a
        JOIN workout_sessions ws ON ws.id = a.sessionId
        WHERE a.scheduledDate BETWEEN :start AND :end
        UNION
        SELECT a.* FROM workout_sessions ws
        JOIN schedule_workout_associations a ON a.sessionId = ws.id
        WHERE ws.date BETWEEN :start AND :end
    """)
    fun observeScheduleAssociationsForNutritionWeek(start: String, end: String): Flow<List<RescheduledWorkoutSnapshot>>

    @Query("""
        SELECT ws.* FROM workout_sessions ws
        WHERE ws.plan_session_id = :slotId AND ws.date != :scheduledDate AND ws.date <= :today
          AND ws.schedule_occurrence_id IS NULL AND ws.started_at >= :recordedAt
          AND ws.completed_at >= ws.started_at AND ws.completed_at <= :nowMs
          AND ((ws.completed = 1 AND ws.status = 'completed') OR (ws.completed = 0 AND ws.status = 'partial'))
          AND NOT EXISTS (SELECT 1 FROM schedule_workout_associations a WHERE a.sessionId = ws.id)
        ORDER BY ws.date DESC, ws.started_at DESC, ws.id
    """)
    suspend fun getReschedulingCandidates(slotId: Long, scheduledDate: String, today: String,
                                         recordedAt: Long, nowMs: Long): List<TrainingSession>

    @Insert
    suspend fun insertScheduleMoveReservation(reservation: ScheduleMoveReservation)

    @Query("SELECT * FROM schedule_move_reservations WHERE occurrenceId = :occurrenceId")
    suspend fun getScheduleMoveReservation(occurrenceId: String): ScheduleMoveReservation?

    @Query("SELECT * FROM schedule_move_reservations WHERE originalDate = :original OR targetDate = :target")
    suspend fun getScheduleMoveConflicts(original: String, target: String): List<ScheduleMoveReservation>

    @Query("SELECT * FROM schedule_move_reservations WHERE targetDate = :date")
    suspend fun getScheduleMoveForTarget(date: String): ScheduleMoveReservation?

    @Query("""
        SELECT * FROM schedule_move_reservations
        WHERE originalDate BETWEEN :start AND :end OR targetDate BETWEEN :start AND :end
        ORDER BY originalDate, targetDate, occurrenceId
    """)
    fun observeScheduleMoveReservations(start: String, end: String): Flow<List<ScheduleMoveReservation>>

    @Query("DELETE FROM schedule_move_reservations WHERE occurrenceId = :occurrenceId")
    suspend fun deleteScheduleMoveReservation(occurrenceId: String): Int

    // Training Sessions
    @Query("SELECT * FROM workout_sessions ORDER BY date DESC")
    suspend fun getAllTrainingSessions(): List<TrainingSession>

    @Query("SELECT * FROM workout_sessions WHERE completed = 1 OR status = 'partial' ORDER BY date DESC, completed_at DESC")
    fun getSavedTrainingSessionsFlow(): Flow<List<TrainingSession>>

    @Query("""
        SELECT * FROM workout_sessions
        WHERE date BETWEEN :start AND :end AND (completed = 1 OR status = 'partial')
        ORDER BY date ASC, completed_at ASC, id ASC
    """)
    fun observeCalendarSessions(start: String, end: String): Flow<List<TrainingSession>>

    // Atomic saved-work snapshot; partial workouts are exposure, not adherence credit.
    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE date BETWEEN :start AND :end AND (completed = 1 OR status = 'partial') ORDER BY date, id")
    fun observeTrainingExposure(start: String, end: String): Flow<List<SavedWorkoutFacts>>

    @Transaction
    @Query("SELECT * FROM workout_programs WHERE isActive = 1 ORDER BY id")
    fun observeCalendarPlans(): Flow<List<CalendarPlanSnapshot>>

    @Query("SELECT * FROM workout_sessions WHERE id = :id LIMIT 1")
    suspend fun getTrainingSessionById(id: String): TrainingSession?

    @Query("SELECT * FROM workout_sessions WHERE started_at = :startedAt")
    suspend fun getTrainingSessionsStartedAt(startedAt: Long): List<TrainingSession>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrainingSession(session: TrainingSession): Long

    @Update
    suspend fun updateTrainingSession(session: TrainingSession)

    @Transaction
    suspend fun upsertTrainingSession(session: TrainingSession) {
        val id = insertTrainingSession(session)
        if (id == -1L) updateTrainingSession(session)
    }

    @Query("DELETE FROM workout_sessions WHERE id = :id")
    suspend fun deleteTrainingSession(id: String)

    // A single bounded snapshot of saved work, including completed sets in partial workouts.
    // Keep this separate from completed-session readiness and adherence inputs.
    @Query("""
        SELECT es.*, ts.date AS analyticsDate, ts.sessionType AS analyticsSessionType,
               ts.completed AS analyticsSessionCompleted, ts.status AS analyticsStatus,
               ts.started_at AS analyticsStartedAt, ts.completed_at AS analyticsCompletedAt,
               ts.training_format AS analyticsTrainingFormat,
               COALESCE(e.secondary_muscles, '[]') AS analyticsSecondaryMuscles,
               (e.id IS NOT NULL) AS analyticsCatalogPresent
        FROM workout_sessions ts
        JOIN exercise_sets es ON es.sessionId = ts.id
        LEFT JOIN exercises e ON e.id = es.exerciseId
        WHERE ts.date BETWEEN :startDate AND :endDate
          AND (ts.completed = 1 OR ts.status = 'partial')
          AND es.completed = 1 AND es.isWarmup = 0 AND es.reps > 0
        ORDER BY ts.date ASC, ts.id ASC, es.id ASC
    """)
    fun observeAnalyticsWorkingSets(startDate: String, endDate: String): Flow<List<AnalyticsWorkingSet>>

    @Query("""
        SELECT e.id AS exerciseId, e.name AS name, e.category AS category,
               e.equipment_required AS equipment
        FROM exercises e
        WHERE EXISTS (
            SELECT 1 FROM exercise_sets es JOIN workout_sessions ts ON ts.id = es.sessionId
            WHERE es.exerciseId = e.id AND es.completed = 1 AND es.isWarmup = 0
              AND es.reps > 0 AND (ts.completed = 1 OR ts.status = 'partial')
              AND ts.date <= :endDate
        )
        ORDER BY e.name COLLATE NOCASE, e.id
    """)
    fun observeStrengthExercises(endDate: String): Flow<List<StrengthExerciseOption>>

    @Query("""
        SELECT es.*, ts.date AS analyticsDate, ts.sessionType AS analyticsSessionType,
               ts.completed AS analyticsSessionCompleted, ts.status AS analyticsStatus,
               ts.started_at AS analyticsStartedAt, ts.completed_at AS analyticsCompletedAt,
               ts.training_format AS analyticsTrainingFormat,
               COALESCE(e.secondary_muscles, '[]') AS analyticsSecondaryMuscles,
               (e.id IS NOT NULL) AS analyticsCatalogPresent
        FROM exercise_sets es
        JOIN workout_sessions ts ON es.sessionId = ts.id
        LEFT JOIN exercises e ON e.id = es.exerciseId
        WHERE es.exerciseId = :exerciseId AND ts.date BETWEEN :startDate AND :endDate
          AND (ts.completed = 1 OR ts.status = 'partial')
          AND es.completed = 1 AND es.isWarmup = 0 AND es.reps > 0
        ORDER BY ts.date ASC, ts.id ASC, es.id ASC
    """)
    fun observeStrengthSets(exerciseId: String, startDate: String, endDate: String): Flow<List<AnalyticsWorkingSet>>


    // Exercise Sets
    @Query("SELECT * FROM exercise_sets WHERE sessionId = :sessionId ORDER BY id ASC")
    fun getSetsForSessionFlow(sessionId: String): Flow<List<ExerciseSet>>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE id = :sessionId AND (completed = 1 OR status = 'partial')")
    fun observeSavedWorkoutFacts(sessionId: String): Flow<SavedWorkoutFacts?>

    @Query("""
        SELECT es.*, ts.date AS analyticsDate, ts.sessionType AS analyticsSessionType,
               ts.completed AS analyticsSessionCompleted, ts.status AS analyticsStatus,
               ts.started_at AS analyticsStartedAt, ts.completed_at AS analyticsCompletedAt,
               ts.training_format AS analyticsTrainingFormat,
               COALESCE(e.secondary_muscles, '[]') AS analyticsSecondaryMuscles,
               (e.id IS NOT NULL) AS analyticsCatalogPresent
        FROM exercise_sets es JOIN workout_sessions ts ON es.sessionId = ts.id
        LEFT JOIN exercises e ON e.id = es.exerciseId
        WHERE ts.date <= :endDate AND (ts.completed = 1 OR ts.status = 'partial')
          AND es.completed = 1 AND es.isWarmup = 0 AND es.reps > 0
          AND es.exerciseId IN (SELECT exerciseId FROM exercise_sets WHERE sessionId = :sessionId)
        ORDER BY ts.date, ts.id, es.id
    """)
    fun observeWorkoutRecordHistory(sessionId: String, endDate: String): Flow<List<AnalyticsWorkingSet>>

    @Query("""
        SELECT es.*, ts.date AS analyticsDate, ts.sessionType AS analyticsSessionType,
               ts.completed AS analyticsSessionCompleted, ts.status AS analyticsStatus,
               ts.started_at AS analyticsStartedAt, ts.completed_at AS analyticsCompletedAt,
               ts.training_format AS analyticsTrainingFormat,
               COALESCE(e.secondary_muscles, '[]') AS analyticsSecondaryMuscles,
               (e.id IS NOT NULL) AS analyticsCatalogPresent
        FROM exercise_sets es JOIN workout_sessions ts ON es.sessionId = ts.id
        LEFT JOIN exercises e ON e.id = es.exerciseId
        WHERE ts.date <= :endDate AND (ts.completed = 1 OR ts.status = 'partial')
          AND es.completed = 1 AND es.isWarmup = 0 AND es.reps > 0
          AND es.exerciseId IN (SELECT exerciseId FROM exercise_sets WHERE sessionId = :sessionId)
        ORDER BY ts.date, ts.id, es.id
    """)
    suspend fun getWorkoutRecordHistory(sessionId: String, endDate: String): List<AnalyticsWorkingSet>

    @Query("SELECT * FROM exercise_sets ORDER BY sessionId, id")
    suspend fun getAllExerciseSetsForExport(): List<ExerciseSet>

    @Query("SELECT * FROM exercise_sets WHERE sessionId = :sessionId ORDER BY id ASC")
    suspend fun getSetsForSession(sessionId: String): List<ExerciseSet>

    @Query("""
        SELECT es.* FROM exercise_sets es
        INNER JOIN workout_sessions ts ON es.sessionId = ts.id
        WHERE es.exerciseId = :exerciseId
          AND es.completed = 1
          AND es.isWarmup = 0
          AND ts.completed = 1
          AND es.sessionId = (
              SELECT recent.sessionId
              FROM exercise_sets recent
              INNER JOIN workout_sessions recentSession ON recentSession.id = recent.sessionId
              WHERE recent.exerciseId = :exerciseId
                AND recent.completed = 1
                AND recent.isWarmup = 0
                AND recentSession.completed = 1
              ORDER BY COALESCE(recentSession.completed_at, recentSession.started_at, 0) DESC,
                       recentSession.date DESC,
                       recent.id DESC
              LIMIT 1
          )
        ORDER BY es.id ASC
    """)
    suspend fun getLastSetsForExercise(exerciseId: String): List<ExerciseSet>

    @Query("""
        SELECT es.* FROM exercise_sets es
        WHERE es.exerciseId IN (:exerciseIds)
    """)
    suspend fun getAllSetsForExercises(exerciseIds: List<String>): List<ExerciseSet>

    @Query("""
        SELECT es.* FROM exercise_sets es
        WHERE es.exerciseId IN (:exerciseIds)
          AND es.id = (
              SELECT MAX(id) FROM exercise_sets WHERE exerciseId = es.exerciseId
          )
    """)
    suspend fun getLastSetsForExercises(exerciseIds: List<String>): List<ExerciseSet>

    @Query("SELECT * FROM exercise_sets WHERE exerciseId = :exerciseId")
    fun getSetsForExerciseFlow(exerciseId: String): Flow<List<ExerciseSet>>

    @Insert
    suspend fun insertExerciseSets(sets: List<ExerciseSet>)

    @Insert
    suspend fun insertExerciseSet(set: ExerciseSet)

    @Query("DELETE FROM exercise_sets WHERE id = :id")
    suspend fun deleteExerciseSet(id: Long)

    @Query("DELETE FROM exercise_sets WHERE sessionId = :sessionId")
    suspend fun deleteSetsForSession(sessionId: String)

    // Workout Plans
    @Query("SELECT * FROM workout_programs ORDER BY createdAt DESC")
    fun getAllPlansFlow(): Flow<List<WorkoutPlan>>

    @Query("SELECT * FROM workout_programs ORDER BY createdAt DESC")
    suspend fun getAllPlans(): List<WorkoutPlan>

    @Query("SELECT * FROM workout_programs WHERE isActive = 1 LIMIT 1")
    fun getActivePlanFlow(): Flow<WorkoutPlan?>

    @Query("SELECT * FROM workout_programs WHERE isActive = 1 LIMIT 1")
    suspend fun getActivePlan(): WorkoutPlan?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWorkoutPlan(plan: WorkoutPlan): Long

    @Update
    suspend fun updateWorkoutPlan(plan: WorkoutPlan)

    @Transaction
    suspend fun upsertWorkoutPlan(plan: WorkoutPlan): Long {
        val id = insertWorkoutPlan(plan)
        if (id == -1L) {
            updateWorkoutPlan(plan)
            return plan.id
        }
        return id
    }

    @Query("UPDATE workout_programs SET isActive = 0 WHERE isActive = 1")
    suspend fun deactivateAllPlans()

    @Query("UPDATE workout_programs SET isActive = 1 WHERE id = :planId")
    suspend fun activatePlan(planId: Long)

    @Query("UPDATE workout_programs SET cycle_anchor_monday = :anchor WHERE id = :planId AND cycle_weeks > 1 AND cycle_anchor_monday IS NULL")
    suspend fun initializeCycleAnchor(planId: Long, anchor: String)



    @Query("DELETE FROM workout_programs")
    suspend fun deleteAllPlans()

    // Plan Sessions
    @Query("SELECT * FROM plan_sessions WHERE planId = :planId ORDER BY id ASC")
    fun getSessionsForPlanFlow(planId: Long): Flow<List<PlanSession>>

    @Query("SELECT * FROM plan_sessions WHERE planId = :planId ORDER BY id ASC")
    suspend fun getSessionsForPlan(planId: Long): List<PlanSession>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlanSessions(sessions: List<PlanSession>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlanSession(session: PlanSession): Long

    @Update
    suspend fun updatePlanSession(session: PlanSession)

    @Transaction
    suspend fun upsertPlanSession(session: PlanSession): Long {
        val id = insertPlanSession(session)
        if (id == -1L) {
            updatePlanSession(session)
            return session.id
        }
        return id
    }

    @Query("DELETE FROM plan_sessions WHERE planId = :planId")
    suspend fun deleteSessionsForPlan(planId: Long)



    // Exercise Library
    @Query("SELECT * FROM exercises WHERE is_deleted = 0 ORDER BY name ASC")
    fun getAllExercisesFlow(): Flow<List<Exercise>>

    // Soft-deleted exercises still belong to saved training history.
    @Query("SELECT * FROM exercises")
    fun getExerciseAttributionFlow(): Flow<List<Exercise>>

    @Query("SELECT * FROM exercises WHERE is_deleted = 0 ORDER BY name ASC")
    suspend fun getAllExercises(): List<Exercise>

    @Query("SELECT * FROM exercises WHERE is_user_created = 1")
    suspend fun getUserCreatedExercises(): List<Exercise>

    // Note: A true full-text search requires an FTS5 virtual table.
    // Interim prefix/word-boundary match allows B-tree index utilization on exercise name.
    @Query("SELECT * FROM exercises WHERE is_deleted = 0 AND (name LIKE :query || '%' OR name LIKE '% ' || :query || '%') ORDER BY name ASC")
    suspend fun searchExercisesByName(query: String): List<Exercise>

    @Query("SELECT * FROM exercises WHERE id = :id LIMIT 1")
    suspend fun getExerciseById(id: String): Exercise?

    @Query("SELECT * FROM exercises WHERE name = :name LIMIT 1")
    suspend fun getExerciseByName(name: String): Exercise?

    @Query("SELECT * FROM exercises WHERE id IN (:ids)")
    suspend fun getExercisesByIds(ids: List<String>): List<Exercise>



    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExercises(exercises: List<Exercise>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExercise(exercise: Exercise): Long

    @Update
    suspend fun updateExercise(exercise: Exercise)

    @Transaction
    suspend fun upsertExercise(exercise: Exercise) {
        val id = insertExercise(exercise)
        if (id == -1L) updateExercise(exercise)
    }

    @Query("SELECT * FROM exercise_metadata WHERE exercise_id = :exerciseId LIMIT 1")
    suspend fun getMetadataForExercise(exerciseId: String): ExerciseMetadata?

    @Query("SELECT * FROM exercise_metadata WHERE exercise_id IN (:exerciseIds)")
    suspend fun getMetadataForExercises(exerciseIds: List<String>): List<ExerciseMetadata>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExerciseMetadata(metadata: ExerciseMetadata): Long

    @Update
    suspend fun updateExerciseMetadata(metadata: ExerciseMetadata)

    @Transaction
    suspend fun upsertExerciseMetadata(metadata: ExerciseMetadata) {
        val id = insertExerciseMetadata(metadata)
        if (id == -1L) updateExerciseMetadata(metadata)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExerciseMetadataList(metadataList: List<ExerciseMetadata>)

    @Transaction
    suspend fun insertSeed(exercises: List<Exercise>, metadatas: List<ExerciseMetadata>) {
        insertExercises(exercises)
        insertExerciseMetadataList(metadatas)
    }

    @Query("SELECT COALESCE(stalledSessions, 0) FROM exercise_metadata WHERE exercise_id = :exerciseId")
    suspend fun getStalledCountForExercise(exerciseId: String): Int

    @Query("SELECT exercise_id AS exerciseId, COALESCE(stalledSessions, 0) AS stalledCount FROM exercise_metadata WHERE exercise_id IN (:exerciseIds)")
    suspend fun getStalledCountsForExercises(exerciseIds: List<String>): List<StalledCountResult>

    @Query("UPDATE exercise_metadata SET stalledSessions = :count WHERE exercise_id = :exerciseId")
    suspend fun updateStalledCount(exerciseId: String, count: Int)



    // Plan Exercises
    @Query("SELECT * FROM plan_exercises WHERE planSessionId = :planSessionId ORDER BY id ASC")
    fun getExercisesForSessionFlow(planSessionId: Long): Flow<List<PlanExercise>>

    @Query("SELECT * FROM plan_exercises ORDER BY id ASC")
    fun getAllPlanExercisesFlow(): Flow<List<PlanExercise>>

    @Query("SELECT * FROM plan_exercises WHERE planSessionId = :planSessionId ORDER BY id ASC")
    suspend fun getExercisesForSession(planSessionId: Long): List<PlanExercise>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlanExercises(exercises: List<PlanExercise>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlanExercise(exercise: PlanExercise): Long

    @Update
    suspend fun updatePlanExercise(exercise: PlanExercise)

    @Transaction
    suspend fun upsertPlanExercise(exercise: PlanExercise) {
        val id = insertPlanExercise(exercise)
        if (id == -1L) updatePlanExercise(exercise)
    }

    @Query("DELETE FROM plan_exercises WHERE planSessionId = :planSessionId")
    suspend fun deleteExercisesForPlanSession(planSessionId: Long)

    @Query("SELECT COUNT(*) FROM exercise_sets WHERE weight_unit IN ('lb', 'lbs')")
    suspend fun countExerciseSetsWithImperialUnit(): Int

    @Query("SELECT COUNT(*) FROM plan_exercises WHERE weight_unit IN ('lb', 'lbs')")
    suspend fun countPlanExercisesWithImperialUnit(): Int

    // FIX (§9 item 5): canonicalize plan_exercises weight for imperial users on v22 upgrade
    @Query("UPDATE plan_exercises SET weight = weight / ${AppConstants.KG_TO_LBS}, weight_unit = 'kg' WHERE weight_unit IN ('lb', 'lbs')")
    suspend fun convertAllPlanExerciseWeightsToKg()



    // Personal Records
    @Query("""
        SELECT pr.*, e.name as exerciseName
        FROM personal_records pr
        LEFT JOIN exercises e ON pr.exerciseId = e.id
        ORDER BY pr.date DESC
    """)
    fun getPersonalRecordsWithNames(): Flow<List<PersonalRecordWithName>>

    @Query("""
        SELECT pr.*, e.name as exerciseName
        FROM personal_records pr
        INNER JOIN exercises e ON pr.exerciseId = e.id
        ORDER BY pr.date DESC
        LIMIT :limit
    """)
    fun getRecentPersonalRecordsWithNames(limit: Int = 200): Flow<List<PersonalRecordWithName>>

    @Query("SELECT * FROM personal_records WHERE exerciseId = :exerciseId")
    suspend fun getPRsForExercise(exerciseId: String): List<PersonalRecord>

    @Query("UPDATE exercise_sets SET weight = weight / ${AppConstants.KG_TO_LBS}, weight_unit = 'kg' WHERE weight_unit IN ('lb', 'lbs')")
    suspend fun convertAllExerciseSetWeightsToKg()

    @Query("""
        UPDATE personal_records
        SET value = value / ${AppConstants.KG_TO_LBS}
        WHERE type IN ('max_weight', 'estimated_1rm', 'volume')
          AND exerciseId IN (
              SELECT DISTINCT exerciseId
              FROM exercise_sets
              WHERE weight_unit IN ('lb', 'lbs')
          )
    """)
    suspend fun convertImperialPersonalRecordValuesToKg()



    @Upsert
    suspend fun insertPersonalRecord(record: PersonalRecord)

    @Upsert
    suspend fun insertPersonalRecords(records: List<PersonalRecord>)

    // Body Measurements
    @Query("SELECT * FROM body_measurements ORDER BY date DESC, id DESC LIMIT :limit")
    fun getBodyMeasurementsFlow(limit: Int = 365): Flow<List<BodyMeasurement>>

    @Query("SELECT * FROM body_measurements WHERE bodyPart = :bodyPart ORDER BY date ASC, id ASC")
    fun getBodyMeasurementsForPartFlow(bodyPart: String): Flow<List<BodyMeasurement>>

    @Insert
    suspend fun insertBodyMeasurement(measurement: BodyMeasurement)

    @Query("DELETE FROM body_measurements WHERE id = :id")
    suspend fun deleteBodyMeasurement(id: Long)



    // Detected Patterns
    @Query("SELECT * FROM detected_patterns ORDER BY confidence DESC")
    fun getAllDetectedPatternsFlow(): Flow<List<DetectedPatternEntity>>

    @Insert
    suspend fun insertDetectedPatterns(patterns: List<DetectedPatternEntity>)

    @Query("DELETE FROM detected_patterns")
    suspend fun clearAllDetectedPatterns()

    // --- Required queries for Algorithm Engine ---

    @Query("SELECT * FROM workout_sessions WHERE date >= :startDate AND date <= :endDate ORDER BY date DESC")
    suspend fun getSessionsByDateRange(startDate: String, endDate: String): List<TrainingSession>

    @Query("SELECT * FROM exercise_sets WHERE exerciseId = :exerciseId ORDER BY id DESC LIMIT :limit")
    suspend fun getExerciseSetsByExerciseId(exerciseId: String, limit: Int = 1000): List<ExerciseSet>

    @Query("""
        SELECT es.weight
        FROM exercise_sets es
        INNER JOIN workout_sessions ws ON ws.id = es.sessionId
        WHERE es.exerciseId = :exerciseId
          AND es.isWarmup = 0
          AND es.completed = 1
          AND ws.completed = 1
        ORDER BY COALESCE(ws.completed_at, ws.started_at, 0) DESC,
                 ws.date DESC,
                 es.id DESC
        LIMIT 1
    """)
    suspend fun getLastWeightForExercise(exerciseId: String): Double?

    @Query("""
        SELECT es.id, es.sessionId, es.exerciseId, es.exerciseName,
               es.muscleGroup, es.weight, es.reps, es.rpe, es.isWarmup,
               es.restTaken, es.completed, es.repsInReserve, es.occurrence_index, es.advanced_details,
               es.weight_unit, es.set_observation, es.source_plan_exercise_id, es.set_number,
               ts.training_format,
               ts.date AS date
        FROM exercise_sets es
        INNER JOIN workout_sessions ts ON es.sessionId = ts.id
        WHERE es.exerciseId IN (:exerciseIds)
          AND es.completed = 1 AND es.isWarmup = 0 AND ts.completed = 1
          AND es.sessionId = (
              SELECT recent.sessionId FROM exercise_sets recent
              INNER JOIN workout_sessions recentSession ON recentSession.id = recent.sessionId
              WHERE recent.exerciseId = es.exerciseId AND recent.completed = 1
                AND recent.isWarmup = 0 AND recentSession.completed = 1
              ORDER BY COALESCE(recentSession.completed_at, recentSession.started_at, 0) DESC,
                       recentSession.date DESC,
                       recent.id DESC LIMIT 1
          )
        ORDER BY es.id DESC
    """)
    suspend fun getLastSetsWithDateForExercises(
        exerciseIds: List<String>
    ): List<LastSetWithDate>

    @Query("""
        SELECT es.id, es.sessionId, es.exerciseId, es.exerciseName,
               es.muscleGroup, es.weight, es.reps, es.rpe, es.isWarmup,
               es.restTaken, es.completed, es.repsInReserve, es.occurrence_index, es.advanced_details,
               es.weight_unit, es.set_observation, es.source_plan_exercise_id, es.set_number,
               ts.training_format,
               ts.date AS date 
        FROM exercise_sets es
        INNER JOIN workout_sessions ts ON es.sessionId = ts.id
        WHERE es.exerciseId = :exerciseId
          AND es.completed = 1
          AND es.isWarmup = 0
          AND ts.completed = 1
        ORDER BY COALESCE(ts.completed_at, ts.started_at, 0) DESC,
                 ts.date DESC,
                 es.id DESC
        LIMIT 1
    """)
    suspend fun getLastSetForExercise(exerciseId: String): LastSetWithDate?

    @Query("""
        SELECT es.id, es.sessionId, es.exerciseId, es.exerciseName,
               es.muscleGroup, es.weight, es.reps, es.rpe, es.isWarmup,
               es.restTaken, es.completed, es.repsInReserve, es.occurrence_index, es.advanced_details,
               es.weight_unit, es.set_observation, es.source_plan_exercise_id, es.set_number,
               ts.training_format,
               ts.date AS date
        FROM exercise_sets es
        INNER JOIN workout_sessions ts ON es.sessionId = ts.id
        WHERE es.exerciseId = :exerciseId
          AND es.completed = 1
          AND es.isWarmup = 0
          AND ts.completed = 1
          AND es.sessionId IN (
              SELECT recent.sessionId
              FROM exercise_sets recent
              INNER JOIN workout_sessions recentSession ON recent.sessionId = recentSession.id
              WHERE recent.exerciseId = :exerciseId
                AND recent.completed = 1
                AND recent.isWarmup = 0
                AND recentSession.completed = 1
              GROUP BY recent.sessionId
              ORDER BY COALESCE(MAX(recentSession.completed_at), MAX(recentSession.started_at), 0) DESC,
                       MAX(recentSession.date) DESC
              LIMIT :sessionLimit
          )
        ORDER BY COALESCE(ts.completed_at, ts.started_at, 0) DESC,
                 ts.date DESC,
                 es.id ASC
    """)
    suspend fun getRecentExerciseHistoryForGuide(
        exerciseId: String,
        sessionLimit: Int = 3
    ): List<LastSetWithDate>

    @Query("""
        SELECT COALESCE(SUM(es.weight * es.reps), 0.0)
        FROM exercise_sets es
        INNER JOIN workout_sessions ts ON es.sessionId = ts.id
        WHERE es.muscleGroup = :muscleGroup
          AND ts.date >= :startDate
          AND ts.date <= :endDate
          AND es.isWarmup = 0
          AND es.completed = 1
    """)
    suspend fun getMuscleGroupVolumeByDateRange(
        muscleGroup: String,
        startDate: String,
        endDate: String
    ): Double

    @Query("""
        SELECT * FROM workout_sessions 
        WHERE sessionType = :sessionType AND completed = 1
        ORDER BY date DESC LIMIT 1
    """)
    suspend fun getLatestSessionByType(sessionType: String): TrainingSession?

    @Query("SELECT * FROM workout_sessions WHERE completed = 1 ORDER BY date DESC LIMIT :limit")
    suspend fun getCompletedSessions(limit: Int = 365): List<TrainingSession>

    @Query("""  
        SELECT es.* FROM exercise_sets es  
        INNER JOIN workout_sessions ws ON es.sessionId = ws.id  
        WHERE ws.completed = 1  
        ORDER BY ws.date DESC, es.id DESC
        LIMIT :limit
    """)  
    suspend fun getRecentExerciseSetsForCompletedSessions(limit: Int = 5000): List<ExerciseSet>

    @Query("""
        SELECT * FROM body_measurements 
        WHERE bodyPart = :bodyPart 
        ORDER BY date ASC
    """)
    suspend fun getBodyMeasurementsByBodyPart(bodyPart: String): List<BodyMeasurement>

    // Flow versions for reactive UI
    @Query("SELECT * FROM workout_sessions WHERE completed = 1 ORDER BY date DESC")
    fun getAllCompletedSessionsFlow(): Flow<List<TrainingSession>>

    @Query("""
        SELECT * FROM workout_sessions
        WHERE completed = 1 AND date >= :cutoffDate
        ORDER BY date DESC
    """)
    fun getRecentCompletedSessionsFlow(cutoffDate: String): Flow<List<TrainingSession>>

    @Query("""
        SELECT * FROM workout_sessions
        WHERE completed = 1 AND date >= :cutoffDate
        ORDER BY date DESC
    """)
    suspend fun getRecentCompletedSessions(cutoffDate: String): List<TrainingSession>

    @Query("SELECT * FROM exercise_sets WHERE exerciseId = :exerciseId AND isWarmup = 0 AND completed = 1 ORDER BY id DESC")
    fun getExerciseSetsByExerciseIdFlow(exerciseId: String): Flow<List<ExerciseSet>>

    @Query("""  
        SELECT es.* FROM exercise_sets es  
        INNER JOIN workout_sessions ws ON es.sessionId = ws.id  
        WHERE ws.date >= :cutoffDate AND ws.completed = 1  
        ORDER BY es.id DESC  
    """)  
    fun getRecentExerciseSetsFlow(cutoffDate: String): Flow<List<ExerciseSet>>

    @Query("""  
        SELECT es.* FROM exercise_sets es  
        INNER JOIN workout_sessions ws ON es.sessionId = ws.id  
        WHERE ws.date >= :cutoffDate AND ws.completed = 1  
        ORDER BY es.id DESC  
    """)  
    suspend fun getRecentExerciseSets(cutoffDate: String): List<ExerciseSet>

    @Query("""
        SELECT es.id, es.sessionId, es.exerciseId, es.exerciseName,
               es.muscleGroup, es.weight, es.reps, es.rpe, es.isWarmup,
               es.restTaken, es.completed, es.repsInReserve, es.occurrence_index, es.advanced_details,
               es.weight_unit, es.set_observation, es.source_plan_exercise_id, es.set_number,
               ts.training_format,
               ts.date AS date 
        FROM exercise_sets es
        INNER JOIN workout_sessions ts ON es.sessionId = ts.id
        WHERE es.exerciseId = :exerciseId AND es.rpe = :rpe AND es.completed = 1
        ORDER BY es.id DESC LIMIT :limit
    """)
    suspend fun getExerciseSetsByExerciseIdAndRPE(exerciseId: String, rpe: Int, limit: Int): List<LastSetWithDate>

    /**
     * Batched progression data query for workout start optimization.
     * 
     * For each exercise ID in the request, returns:
     * - All completed, non-warmup sets from that exercise's latest completed session
     * - That exercise's stalledSessions count
     * 
     * Returns no rows for exercises with no completed working-set history.
     * Latest session is determined by: session date DESC, session id DESC (tie-breaker).
     * Sets within latest session ordered by id ASC (insertion order).
     *
     * This eliminates 2*N per-exercise queries during startSession.
     */
    @Query("""
        SELECT 
            es.id, es.sessionId, es.exerciseId, es.exerciseName,
            es.muscleGroup, es.weight, es.reps, es.rpe, es.isWarmup,
            es.restTaken, es.completed, es.repsInReserve, es.occurrence_index, es.advanced_details,
            ts.date AS date,
            COALESCE(em.stalledSessions, 0) AS stalledSessions
        FROM exercise_sets es
        INNER JOIN workout_sessions ts ON es.sessionId = ts.id
        LEFT JOIN exercise_metadata em ON es.exerciseId = em.exercise_id
        WHERE es.exerciseId IN (:exerciseIds)
          AND es.completed = 1
          AND es.isWarmup = 0
          AND ts.id = (
              SELECT ts2.id FROM workout_sessions ts2
              INNER JOIN exercise_sets es2 ON ts2.id = es2.sessionId
              WHERE es2.exerciseId = es.exerciseId
                AND es2.completed = 1
                AND es2.isWarmup = 0
              ORDER BY ts2.date DESC, ts2.id DESC
              LIMIT 1
          )
        ORDER BY es.exerciseId ASC, es.id ASC
    """)
    suspend fun getProgressionDataForExercises(
        exerciseIds: List<String>
    ): List<ProgressionSetWithStalled>

    @Transaction
    suspend fun insertSessionAtomic(session: TrainingSession, sets: List<ExerciseSet>) {
        check(insertTrainingSession(session) != -1L) { "Workout already saved: ${session.id}" }
        insertExerciseSets(sets)
    }

    @Transaction
    suspend fun insertSessionWithPRsAtomic(session: TrainingSession, sets: List<ExerciseSet>, prs: List<PersonalRecord>) {
        check(insertTrainingSession(session) != -1L) { "Workout already saved: ${session.id}" }
        insertExerciseSets(sets)
        insertPersonalRecords(prs)
    }

    @Query("SELECT COUNT(*) FROM workout_sessions WHERE date = :date AND completed = 1")
    fun getCompletedSessionCountFlow(date: String): Flow<Int>

    @Query("""
        SELECT es.muscleGroup, SUM(es.weight * es.reps) as totalVolume
        FROM exercise_sets es
        INNER JOIN workout_sessions ts ON es.sessionId = ts.id
        WHERE ts.date >= :cutoffDate AND es.completed = 1 AND es.isWarmup = 0
        GROUP BY es.muscleGroup
    """)
    suspend fun getMuscleGroupVolumesSince(cutoffDate: String): List<MuscleGroupVolume>
}

data class MuscleGroupVolume(val muscleGroup: String, val totalVolume: Double)

data class StalledCountResult(
    val exerciseId: String,
    val stalledCount: Int
)

/**
 * Data class for batched progression query result.
 * Combines ExerciseSet fields with stalledSessions count for progression engine input.
 */
data class ProgressionSetWithStalled(
    val id: Long,
    val sessionId: String,
    val exerciseId: String,
    val exerciseName: String,
    val muscleGroup: String,
    val weight: Double,
    val reps: Int,
    val rpe: Int,
    val isWarmup: Int,
    val restTaken: Int,
    val completed: Int,
    val repsInReserve: Int,
    val date: String,
    val stalledSessions: Int
) {
    fun toExerciseSet(): ExerciseSet = ExerciseSet(
        id = id,
        sessionId = sessionId,
        exerciseId = exerciseId,
        exerciseName = exerciseName,
        muscleGroup = muscleGroup,
        weight = weight,
        reps = reps,
        rpe = rpe,
        isWarmup = isWarmup != 0,
        restTaken = restTaken,
        completed = completed != 0,
        repsInReserve = repsInReserve,
        effectiveSetValue = 0.0,
        weightUnit = "kg"
    )
}
