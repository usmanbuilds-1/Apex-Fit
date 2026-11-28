package com.apexfit.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WeightEntry::class,
        NutritionEntry::class,
        TrainingSession::class,
        ExerciseSet::class,
        WorkoutPlan::class,
        PlanSession::class,
        PlanExercise::class,
        PersonalRecord::class,
        BodyMeasurement::class,
        DetectedPatternEntity::class,
        Exercise::class,
        ExerciseMetadata::class,
        ScheduleRevision::class,
        ScheduleRevisionSlot::class,
        ScheduleDisposition::class,
        ScheduleWorkoutAssociation::class,
        ScheduleMoveReservation::class
    ],
    version = 39,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun fitnessDao(): FitnessDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Empty migration - no schema changes between 6 and 7
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_sessionId` ON `exercise_sets` (`sessionId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_exerciseId` ON `exercise_sets` (`exerciseId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_nutrition_entries_date` ON `nutrition_entries` (`date`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_training_sessions_date` ON `training_sessions` (`date`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `training_sessions` RENAME TO `workout_sessions`")
                database.execSQL("ALTER TABLE `weight_entries` RENAME TO `body_weights`")
                database.execSQL("ALTER TABLE `nutrition_entries` RENAME TO `nutrition_logs`")
                database.execSQL("ALTER TABLE `workout_plans` RENAME TO `workout_programs`")

                database.execSQL("DROP INDEX IF EXISTS `index_nutrition_entries_date`")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_nutrition_logs_date` ON `nutrition_logs` (`date`)")
                database.execSQL("DROP INDEX IF EXISTS `index_training_sessions_date`")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_date` ON `workout_sessions` (`date`)")

                database.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `training_week_id` INTEGER")
                database.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `plan_session_id` INTEGER")
                database.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `status` TEXT DEFAULT 'completed'")
                database.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `readiness_score_at_start` INTEGER")
                database.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `notes` TEXT")
                database.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `started_at` INTEGER")
                database.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `completed_at` INTEGER")

                database.execSQL("ALTER TABLE `body_weights` ADD COLUMN `trend_weight_kg` REAL")

                database.execSQL("ALTER TABLE `workout_programs` ADD COLUMN `description` TEXT")
                database.execSQL("ALTER TABLE `workout_programs` ADD COLUMN `days_per_week` INTEGER DEFAULT 4")
                database.execSQL("ALTER TABLE `workout_programs` ADD COLUMN `is_template` INTEGER DEFAULT 0")
                database.execSQL("ALTER TABLE `workout_programs` ADD COLUMN `source` TEXT DEFAULT 'manual'")
                database.execSQL("ALTER TABLE `workout_programs` ADD COLUMN `import_raw_text` TEXT")
                database.execSQL("ALTER TABLE `workout_programs` ADD COLUMN `activated_at` INTEGER")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exercises` (
                        `id` TEXT NOT NULL, 
                        `name` TEXT NOT NULL, 
                        `category` TEXT NOT NULL, 
                        `primary_muscle` TEXT NOT NULL, 
                        `secondary_muscles` TEXT, 
                        `equipment_required` TEXT NOT NULL, 
                        `is_bilateral` INTEGER NOT NULL DEFAULT 1, 
                        `is_user_created` INTEGER NOT NULL DEFAULT 0, 
                        `is_deleted` INTEGER NOT NULL DEFAULT 0, 
                        `created_at` INTEGER NOT NULL, 
                        PRIMARY KEY(`id`)
                    )
                """)
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_exercises_name` ON `exercises` (`name`)")
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exercise_metadata` (
                        `exercise_id` TEXT NOT NULL, 
                        `fatigue_cost_coefficient` REAL NOT NULL DEFAULT 1.0, 
                        `systemic_multiplier` REAL NOT NULL DEFAULT 1.0, 
                        `default_progression_increment_kg` REAL NOT NULL DEFAULT 2.5, 
                        `min_reps` INTEGER NOT NULL DEFAULT 1, 
                        `max_reps` INTEGER NOT NULL DEFAULT 30, 
                        `default_rest_seconds` INTEGER NOT NULL DEFAULT 120, 
                        `force_type` TEXT NOT NULL DEFAULT 'push', 
                        `recovery_tau_days` REAL NOT NULL DEFAULT 1.2, 
                        `notes` TEXT, 
                        PRIMARY KEY(`exercise_id`), 
                        FOREIGN KEY(`exercise_id`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """)
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // PART A: Migration for foreign keys and nullability

                // 1. Recreate Exercises to make secondary_muscles NOT NULL
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exercises_new` (
                        `id` TEXT NOT NULL, 
                        `name` TEXT NOT NULL, 
                        `category` TEXT NOT NULL, 
                        `primary_muscle` TEXT NOT NULL, 
                        `secondary_muscles` TEXT NOT NULL, 
                        `equipment_required` TEXT NOT NULL, 
                        `is_bilateral` INTEGER NOT NULL DEFAULT 1, 
                        `is_user_created` INTEGER NOT NULL DEFAULT 0, 
                        `is_deleted` INTEGER NOT NULL DEFAULT 0, 
                        `created_at` INTEGER NOT NULL, 
                        PRIMARY KEY(`id`)
                    )
                """)
                database.execSQL("INSERT INTO `exercises_new` SELECT id, name, category, primary_muscle, COALESCE(secondary_muscles, '[]'), equipment_required, is_bilateral, is_user_created, is_deleted, created_at FROM `exercises`")
                database.execSQL("DROP TABLE `exercises`")
                database.execSQL("ALTER TABLE `exercises_new` RENAME TO `exercises`")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_exercises_name` ON `exercises` (`name`)")

                // 2. Recreate ExerciseMetadata
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exercise_metadata_new` (
                        `exercise_id` TEXT NOT NULL, 
                        `fatigue_cost_coefficient` REAL NOT NULL DEFAULT 1.0, 
                        `systemic_multiplier` REAL NOT NULL DEFAULT 1.0, 
                        `default_progression_increment_kg` REAL NOT NULL DEFAULT 2.5, 
                        `min_reps` INTEGER NOT NULL DEFAULT 1, 
                        `max_reps` INTEGER NOT NULL DEFAULT 30, 
                        `default_rest_seconds` INTEGER NOT NULL DEFAULT 120, 
                        `force_type` TEXT NOT NULL DEFAULT 'push', 
                        `recovery_tau_days` REAL NOT NULL DEFAULT 1.2, 
                        `notes` TEXT, 
                        PRIMARY KEY(`exercise_id`), 
                        FOREIGN KEY(`exercise_id`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE 
                    )
                """)
                database.execSQL("INSERT INTO `exercise_metadata_new` (exercise_id, fatigue_cost_coefficient, systemic_multiplier, default_progression_increment_kg, min_reps, max_reps, default_rest_seconds, force_type, recovery_tau_days, notes) SELECT exercise_id, fatigue_cost_coefficient, systemic_multiplier, default_progression_increment_kg, min_reps, max_reps, default_rest_seconds, force_type, recovery_tau_days, notes FROM `exercise_metadata`")
                database.execSQL("DROP TABLE `exercise_metadata`")
                database.execSQL("ALTER TABLE `exercise_metadata_new` RENAME TO `exercise_metadata`")

                // 3. ExerciseSet
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exercise_sets_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `exerciseId` TEXT NOT NULL,
                        `exerciseName` TEXT NOT NULL,
                        `muscleGroup` TEXT NOT NULL,
                        `weight` REAL NOT NULL,
                        `reps` INTEGER NOT NULL,
                        `rpe` INTEGER NOT NULL,
                        `isWarmup` INTEGER NOT NULL,
                        `restTaken` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `repsInReserve` INTEGER NOT NULL,
                        `effectiveSetValue` REAL NOT NULL,
                        FOREIGN KEY(`sessionId`) REFERENCES `workout_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """)
                database.execSQL("INSERT INTO `exercise_sets_new` (id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, restTaken, completed, repsInReserve, effectiveSetValue) SELECT id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, restTaken, completed, repsInReserve, effectiveSetValue FROM `exercise_sets`")
                database.execSQL("DROP TABLE `exercise_sets`")
                database.execSQL("ALTER TABLE `exercise_sets_new` RENAME TO `exercise_sets`")
                // AUDIT FIX (BUG-V4-008): restore indexes destroyed by the DROP above.
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_sessionId` ON `exercise_sets` (`sessionId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_exerciseId` ON `exercise_sets` (`exerciseId`)")

                // 4. PlanSession
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `plan_sessions_new` (
                        `id` INTEGER NOT NULL,
                        `planId` INTEGER NOT NULL,
                        `label` TEXT NOT NULL,
                        `day` TEXT NOT NULL,
                        `focus` TEXT NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`planId`) REFERENCES `workout_programs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """)
                database.execSQL("INSERT INTO `plan_sessions_new` (id, planId, label, day, focus) SELECT id, planId, label, day, focus FROM `plan_sessions`")
                database.execSQL("DROP TABLE `plan_sessions`")
                database.execSQL("ALTER TABLE `plan_sessions_new` RENAME TO `plan_sessions`")

                // 5. PlanExercise
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `plan_exercises_new` (
                        `id` INTEGER NOT NULL,
                        `planSessionId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `muscleGroup` TEXT NOT NULL,
                        `sets` INTEGER NOT NULL,
                        `repsMin` INTEGER NOT NULL,
                        `repsMax` INTEGER NOT NULL,
                        `weight` REAL NOT NULL,
                        `restSeconds` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`planSessionId`) REFERENCES `plan_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """)
                database.execSQL("INSERT INTO `plan_exercises_new` (id, planSessionId, name, muscleGroup, sets, repsMin, repsMax, weight, restSeconds, notes) SELECT id, planSessionId, name, muscleGroup, sets, repsMin, repsMax, weight, restSeconds, notes FROM `plan_exercises`")
                database.execSQL("DROP TABLE `plan_exercises`")
                database.execSQL("ALTER TABLE `plan_exercises_new` RENAME TO `plan_exercises`")

                // 6. PersonalRecord
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `personal_records_new` (
                        `id` TEXT NOT NULL,
                        `exerciseId` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `value` REAL NOT NULL,
                        `date` TEXT NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """)
                database.execSQL("INSERT INTO `personal_records_new` (id, exerciseId, type, value, date) SELECT id, exerciseId, type, value, date FROM `personal_records`")
                database.execSQL("DROP TABLE `personal_records`")
                database.execSQL("ALTER TABLE `personal_records_new` RENAME TO `personal_records`")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("UPDATE exercises SET secondary_muscles = '[]' WHERE secondary_muscles IS NULL")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("DROP TABLE IF EXISTS `weekly_reports`")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // No-op migration. Exercise seeding is controlled solely by DataStore's exerciseSeedVersion.
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Note (Fix D-L1): Foreign key indexes for plan_sessions, plan_exercises, and personal_records
                // are created in MIGRATION_19_20 to match the v20+ Room schema.
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE body_weights ADD COLUMN unit TEXT NOT NULL DEFAULT 'kg'"
                )
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE exercise_metadata ADD COLUMN stalledSessions INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE exercise_sets_v18 (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `exerciseId` TEXT NOT NULL,
                        `exerciseName` TEXT NOT NULL,
                        `muscleGroup` TEXT NOT NULL,
                        `weight` REAL NOT NULL,
                        `reps` INTEGER NOT NULL,
                        `rpe` INTEGER NOT NULL,
                        `isWarmup` INTEGER NOT NULL,
                        `restTaken` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `repsInReserve` INTEGER NOT NULL,
                        `effectiveSetValue` REAL NOT NULL,
                        FOREIGN KEY(sessionId) REFERENCES workout_sessions(id) ON DELETE CASCADE,
                        FOREIGN KEY(exerciseId) REFERENCES exercises(id) ON DELETE NO ACTION
                    )
                """)
                database.execSQL("INSERT INTO exercise_sets_v18 SELECT * FROM exercise_sets")
                database.execSQL("DROP TABLE exercise_sets")
                database.execSQL("ALTER TABLE exercise_sets_v18 RENAME TO exercise_sets")
                // AUDIT FIX (BUG-V4-008): restore indexes destroyed by the DROP above.
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_sessionId` ON `exercise_sets` (`sessionId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_exerciseId` ON `exercise_sets` (`exerciseId`)")
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE body_weights_new (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `time` TEXT NOT NULL,
                        `weight` REAL NOT NULL,
                        `unit` TEXT NOT NULL
                    )
                """)
                database.execSQL("INSERT INTO body_weights_new (`id`, `date`, `time`, `weight`, `unit`) SELECT `id`, `date`, `time`, `weight`, `unit` FROM body_weights")
                database.execSQL("DROP TABLE body_weights")
                database.execSQL("ALTER TABLE body_weights_new RENAME TO body_weights")
            }
        }

        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Known redundancy (Fix D-L1): These 3 indexes were already created in MIGRATION_14_15.
                // The re-creation here is retained for migration chain compatibility, and is completely
                // harmless because SQLite's CREATE INDEX IF NOT EXISTS makes it idempotent and safe.
                database.execSQL("CREATE INDEX IF NOT EXISTS index_plan_sessions_planId ON plan_sessions (planId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_plan_exercises_planSessionId ON plan_exercises (planSessionId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_personal_records_exerciseId ON personal_records (exerciseId)")
            }
        }

        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add weight_unit column to exercise_sets; default "kg"
                database.execSQL(
                    "ALTER TABLE exercise_sets ADD COLUMN weight_unit TEXT NOT NULL DEFAULT 'kg'"
                )
                // Note (Fix D-L4): Weight normalization is now implemented and actively executed
                // at application startup via DataStoreManager.canonicalizeExerciseSetWeightsIfNeeded(dao, isImperial),
                // converting any legacy pre-v21 imperial (lb) entries to kg and canonicalizing units.
            }
        }

        // FIX (§9 item 5 / BUG-V4-018): add weight_unit to plan_exercises so
        // plan weights have an explicit unit; subsequent app launch will canonicalize
        // pre-existing imperial plan weights via DataStoreManager.
        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE plan_exercises ADD COLUMN weight_unit TEXT NOT NULL DEFAULT 'kg'"
                )
            }
        }

        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_body_weights_date` ON `body_weights` (`date`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_programs_isActive` ON `workout_programs` (`isActive`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_programs_createdAt` ON `workout_programs` (`createdAt`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_body_measurements_date` ON `body_measurements` (`date`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_body_measurements_bodyPart` ON `body_measurements` (`bodyPart`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_completed` ON `workout_sessions` (`completed`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_sessionType` ON `workout_sessions` (`sessionType`)")
            }
        }

        // Note: Schema planning error — creates indexes that don't match any DAO queries,
        // retained to preserve migration compatibility for upgrading users.
        val MIGRATION_23_24 = object : androidx.room.migration.Migration(23, 24) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_sessionId_completed` ON `exercise_sets` (`sessionId`, `completed`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_date_status` ON `workout_sessions` (`date`, `status`)")
            }
        }

        val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Compound index for the most common exercise set query pattern
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_exerciseId_completed_isWarmup` ON `exercise_sets` (`exerciseId`, `completed`, `isWarmup`)")
                // Index for muscle group analytics queries
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_muscleGroup` ON `exercise_sets` (`muscleGroup`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_muscleGroup_completed_isWarmup` ON `exercise_sets` (`muscleGroup`, `completed`, `isWarmup`)")
                // Compound indexes for session queries
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_completed_date` ON `workout_sessions` (`completed`, `date`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_sessionType_completed_date` ON `workout_sessions` (`sessionType`, `completed`, `date`)")
            }
        }

        val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Drop orphan indexes from MIGRATION_22_23 (never matched entity schema)
                database.execSQL("DROP INDEX IF EXISTS `index_workout_sessions_completed`")
                database.execSQL("DROP INDEX IF EXISTS `index_workout_sessions_sessionType`")
                // Drop orphan indexes from MIGRATION_23_24 (schema planning error)
                database.execSQL("DROP INDEX IF EXISTS `index_exercise_sets_sessionId_completed`")
                database.execSQL("DROP INDEX IF EXISTS `index_workout_sessions_date_status`")
                // Create missing index declared in DetectedPatternEntity but never added via migration
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_detected_patterns_confidence` ON `detected_patterns` (`confidence`)")

                // Normalize body_weights to include DEFAULT 'kg' on unit column
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `body_weights_v26` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `time` TEXT NOT NULL,
                        `weight` REAL NOT NULL,
                        `unit` TEXT NOT NULL DEFAULT 'kg'
                    )
                """.trimIndent())
                database.execSQL("INSERT INTO `body_weights_v26` (`id`, `date`, `time`, `weight`, `unit`) SELECT `id`, `date`, `time`, `weight`, `unit` FROM `body_weights`")
                database.execSQL("DROP TABLE `body_weights`")
                database.execSQL("ALTER TABLE `body_weights_v26` RENAME TO `body_weights`")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_body_weights_date` ON `body_weights` (`date`)")

                // Normalize exercise_sets so weight_unit matches @ColumnInfo(name = "weight_unit") without SQL default mismatch
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exercise_sets_v26` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `exerciseId` TEXT NOT NULL,
                        `exerciseName` TEXT NOT NULL,
                        `muscleGroup` TEXT NOT NULL,
                        `weight` REAL NOT NULL,
                        `reps` INTEGER NOT NULL,
                        `rpe` INTEGER NOT NULL,
                        `isWarmup` INTEGER NOT NULL,
                        `restTaken` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `repsInReserve` INTEGER NOT NULL,
                        `effectiveSetValue` REAL NOT NULL,
                        `weight_unit` TEXT NOT NULL,
                        FOREIGN KEY(`sessionId`) REFERENCES `workout_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE ,
                        FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION
                    )
                """.trimIndent())
                database.execSQL("INSERT INTO `exercise_sets_v26` (`id`, `sessionId`, `exerciseId`, `exerciseName`, `muscleGroup`, `weight`, `reps`, `rpe`, `isWarmup`, `restTaken`, `completed`, `repsInReserve`, `effectiveSetValue`, `weight_unit`) SELECT `id`, `sessionId`, `exerciseId`, `exerciseName`, `muscleGroup`, `weight`, `reps`, `rpe`, `isWarmup`, `restTaken`, `completed`, `repsInReserve`, `effectiveSetValue`, `weight_unit` FROM `exercise_sets`")
                database.execSQL("DROP TABLE `exercise_sets`")
                database.execSQL("ALTER TABLE `exercise_sets_v26` RENAME TO `exercise_sets`")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_sessionId` ON `exercise_sets` (`sessionId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_exerciseId` ON `exercise_sets` (`exerciseId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_exerciseId_completed_isWarmup` ON `exercise_sets` (`exerciseId`, `completed`, `isWarmup`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_muscleGroup` ON `exercise_sets` (`muscleGroup`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_sets_muscleGroup_completed_isWarmup` ON `exercise_sets` (`muscleGroup`, `completed`, `isWarmup`)")

                // Normalize exercise_metadata so stalledSessions has DEFAULT 0
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exercise_metadata_v26` (
                        `exercise_id` TEXT NOT NULL,
                        `fatigue_cost_coefficient` REAL NOT NULL DEFAULT 1.0,
                        `systemic_multiplier` REAL NOT NULL DEFAULT 1.0,
                        `default_progression_increment_kg` REAL NOT NULL DEFAULT 2.5,
                        `min_reps` INTEGER NOT NULL DEFAULT 1,
                        `max_reps` INTEGER NOT NULL DEFAULT 30,
                        `default_rest_seconds` INTEGER NOT NULL DEFAULT 120,
                        `force_type` TEXT NOT NULL DEFAULT 'push',
                        `recovery_tau_days` REAL NOT NULL DEFAULT 1.2,
                        `notes` TEXT,
                        `stalledSessions` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`exercise_id`),
                        FOREIGN KEY(`exercise_id`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                database.execSQL("INSERT INTO `exercise_metadata_v26` (`exercise_id`, `fatigue_cost_coefficient`, `systemic_multiplier`, `default_progression_increment_kg`, `min_reps`, `max_reps`, `default_rest_seconds`, `force_type`, `recovery_tau_days`, `notes`, `stalledSessions`) SELECT `exercise_id`, `fatigue_cost_coefficient`, `systemic_multiplier`, `default_progression_increment_kg`, `min_reps`, `max_reps`, `default_rest_seconds`, `force_type`, `recovery_tau_days`, `notes`, `stalledSessions` FROM `exercise_metadata`")
                database.execSQL("DROP TABLE `exercise_metadata`")
                database.execSQL("ALTER TABLE `exercise_metadata_v26` RENAME TO `exercise_metadata`")
            }
        }

        val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Older plans stored names without requiring an exercise library entry.
                // Preserve those exercises so the new foreign key always resolves.
                database.execSQL("""
                    INSERT INTO `exercises` (`id`, `name`, `category`, `primary_muscle`,
                        `secondary_muscles`, `equipment_required`, `is_bilateral`,
                        `is_user_created`, `is_deleted`, `created_at`)
                    SELECT 'migrated-' || lower(hex(randomblob(16))), p.`name`, 'Other',
                        MIN(p.`muscleGroup`), '[]', 'None', 1, 1, 0,
                        CAST(strftime('%s', 'now') AS INTEGER) * 1000
                    FROM `plan_exercises` p
                    WHERE NOT EXISTS (SELECT 1 FROM `exercises` e WHERE e.`name` = p.`name`)
                    GROUP BY p.`name`
                """.trimIndent())
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `plan_exercises_v27` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `planSessionId` INTEGER NOT NULL,
                        `exerciseId` TEXT NOT NULL DEFAULT '',
                        `name` TEXT NOT NULL,
                        `muscleGroup` TEXT NOT NULL,
                        `sets` INTEGER NOT NULL,
                        `repsMin` INTEGER NOT NULL,
                        `repsMax` INTEGER NOT NULL,
                        `weight` REAL NOT NULL,
                        `weight_unit` TEXT NOT NULL DEFAULT 'kg',
                        `restSeconds` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        FOREIGN KEY(`planSessionId`) REFERENCES `plan_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE ,
                        FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION
                    )
                """.trimIndent())
                database.execSQL("""
                    INSERT INTO `plan_exercises_v27` (`id`, `planSessionId`, `exerciseId`, `name`, `muscleGroup`, `sets`, `repsMin`, `repsMax`, `weight`, `weight_unit`, `restSeconds`, `notes`)
                    SELECT `id`, `planSessionId`, COALESCE((SELECT `id` FROM `exercises` WHERE `name` = `plan_exercises`.`name`), ''), `name`, `muscleGroup`, `sets`, `repsMin`, `repsMax`, `weight`, `weight_unit`, `restSeconds`, `notes`
                    FROM `plan_exercises`
                """.trimIndent())
                database.execSQL("DROP TABLE `plan_exercises`")
                database.execSQL("ALTER TABLE `plan_exercises_v27` RENAME TO `plan_exercises`")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_exercises_planSessionId` ON `plan_exercises` (`planSessionId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_exercises_exerciseId` ON `plan_exercises` (`exerciseId`)")
            }
        }

        val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE workout_programs ADD COLUMN cycle_weeks INTEGER NOT NULL DEFAULT 1")
                database.execSQL("ALTER TABLE workout_programs ADD COLUMN cycle_anchor_monday TEXT")
                database.execSQL("ALTER TABLE plan_sessions ADD COLUMN cycle_week INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Historical grouping cannot be reconstructed from catalog IDs.
                // Existing rows intentionally retain NULL in all four columns.
                database.execSQL("ALTER TABLE exercise_sets ADD COLUMN occurrence_index INTEGER")
                database.execSQL("ALTER TABLE exercise_sets ADD COLUMN set_number INTEGER")
                database.execSQL("ALTER TABLE exercise_sets ADD COLUMN source_plan_exercise_id INTEGER")
                database.execSQL("ALTER TABLE exercise_sets ADD COLUMN set_completed_at INTEGER")
            }
        }

        val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE exercise_sets ADD COLUMN advanced_details TEXT")
            }
        }

        val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE exercise_sets ADD COLUMN secondary_muscle_snapshot TEXT")
            }
        }

        val MIGRATION_31_32 = object : Migration(31, 32) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE exercise_sets ADD COLUMN set_observation TEXT")
            }
        }

        val MIGRATION_32_33 = object : Migration(32, 33) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS schedule_revisions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, effectiveFrom TEXT NOT NULL, recordedAt INTEGER NOT NULL, planId INTEGER, planName TEXT, cycleWeeks INTEGER, anchorMonday TEXT)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_schedule_revisions_effectiveFrom ON schedule_revisions (effectiveFrom)")
                database.execSQL("CREATE TABLE IF NOT EXISTS schedule_revision_slots (revisionId INTEGER NOT NULL, slotId INTEGER NOT NULL, cycleWeek INTEGER NOT NULL, weekday INTEGER NOT NULL, label TEXT NOT NULL, training INTEGER NOT NULL, PRIMARY KEY(revisionId, slotId), FOREIGN KEY(revisionId) REFERENCES schedule_revisions(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                // Deliberately no historical reconstruction from the current mutable plan.
            }
        }

        val MIGRATION_33_34 = object : Migration(33, 34) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE workout_sessions ADD COLUMN schedule_occurrence_id TEXT")
                database.execSQL("CREATE TABLE IF NOT EXISTS schedule_dispositions (occurrenceId TEXT NOT NULL, scheduledDate TEXT NOT NULL, decision TEXT NOT NULL, recordedAt INTEGER NOT NULL, PRIMARY KEY(occurrenceId))")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_schedule_dispositions_scheduledDate ON schedule_dispositions (scheduledDate)")
                // Existing workouts have no captured occurrence. Preserve their dates and leave the link null.
            }
        }

        val MIGRATION_34_35 = object : Migration(34, 35) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS schedule_workout_associations (occurrenceId TEXT NOT NULL, scheduledDate TEXT NOT NULL, sessionId TEXT NOT NULL, recordedAt INTEGER NOT NULL, PRIMARY KEY(occurrenceId), FOREIGN KEY(sessionId) REFERENCES workout_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_schedule_workout_associations_sessionId ON schedule_workout_associations (sessionId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_schedule_workout_associations_scheduledDate ON schedule_workout_associations (scheduledDate)")
            }
        }

        val MIGRATION_35_36 = object : Migration(35, 36) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS schedule_move_reservations (occurrenceId TEXT NOT NULL, originalDate TEXT NOT NULL, targetDate TEXT NOT NULL, revisionId INTEGER NOT NULL, slotId INTEGER NOT NULL, recordedAt INTEGER NOT NULL, PRIMARY KEY(occurrenceId))")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_schedule_move_reservations_originalDate ON schedule_move_reservations (originalDate)")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_schedule_move_reservations_targetDate ON schedule_move_reservations (targetDate)")
            }
        }

        val MIGRATION_36_37 = object : Migration(36, 37) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE plan_exercises ADD COLUMN group_key TEXT")
                database.execSQL("ALTER TABLE plan_exercises ADD COLUMN group_transition_rest INTEGER")
                database.execSQL("ALTER TABLE plan_exercises ADD COLUMN group_round_rest INTEGER")
                // Preserve legacy ordering and prescriptions. Notes are not executable groups.
            }
        }

        val MIGRATION_37_38 = object : Migration(37, 38) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE workout_sessions ADD COLUMN training_format TEXT")
                // Legacy workouts may contain temporary circuits. Never infer sequential format.
            }
        }

        val MIGRATION_38_39 = object : Migration(38, 39) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Replace prefix indexes with order-supporting composite indexes.
                // No row or column changes; preserve chronological row-ID tie breaks.
                database.execSQL("CREATE INDEX IF NOT EXISTS index_body_weights_date_time ON body_weights(date, time)")
                database.execSQL("DROP INDEX IF EXISTS index_body_weights_date")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_body_measurements_bodyPart_date ON body_measurements(bodyPart, date)")
                database.execSQL("DROP INDEX IF EXISTS index_body_measurements_bodyPart")
            }
        }

        fun setTestDatabase(db: AppDatabase?) {
            INSTANCE = db
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "apex_fit_database"
                )
                .addMigrations(MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37, MIGRATION_37_38, MIGRATION_38_39)
                // Preserve user data for every supported schema version. Only the
                // pre-v6 prototype schemas may be recreated because no migration
                // chain exists for them; missing migrations from v6 onward must fail
                // loudly instead of silently wiping workout history.
                .fallbackToDestructiveMigrationFrom(true, 1, 2, 3, 4, 5)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
