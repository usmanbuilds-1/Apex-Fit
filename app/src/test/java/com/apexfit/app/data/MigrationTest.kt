package com.apexfit.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import java.io.IOException
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class MigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    private val TEST_DB = "migration_test_db"
    private val migrationTestHelper get() = helper

    @Test
    @Throws(IOException::class)
    fun migrate8To10() {
        val dbName = "test_db"
        
        // Create database in version 8
        var db = helper.createDatabase(dbName, 8)
        
        // Insert sample data matching v8 schema
        db.execSQL("""
            INSERT INTO training_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel)
            VALUES ('s1', '2023-10-01', 'Upper A', 1, 60, 4)
        """.trimIndent())
        
        db.execSQL("""
            INSERT INTO weight_entries (date, time, weight)
            VALUES ('2023-10-01', '08:00 AM', 75.0)
        """.trimIndent())
        
        db.execSQL("""
            INSERT INTO nutrition_entries (date, name, time, calories, protein, carbs, fat)
            VALUES ('2023-10-01', 'Breakfast', '08:00 AM', 500, 30.0, 40.0, 15.0)
        """.trimIndent())
        
        db.execSQL("""
            INSERT INTO workout_plans (id, name, goal, isActive, createdAt)
            VALUES (1, 'Beginner', 'Hypertrophy', 1, 1696118400000)
        """.trimIndent())
        
        // Close DB
        db.close()

        // Run migrations to 10
        db = helper.runMigrationsAndValidate(
            dbName, 
            10, 
            true, 
            AppDatabase.MIGRATION_8_9, 
            AppDatabase.MIGRATION_9_10
        )
        
        // Query to check if data is there
        var cursor = db.query("SELECT * FROM workout_sessions WHERE id = 's1'")
        assertTrue(cursor.moveToFirst())
        cursor.close()
        
        cursor = db.query("SELECT * FROM body_weights")
        assertTrue(cursor.moveToFirst())
        cursor.close()
        
        cursor = db.query("SELECT * FROM nutrition_logs")
        assertTrue(cursor.moveToFirst())
        cursor.close()
        
        cursor = db.query("SELECT * FROM workout_programs WHERE id = 1")
        assertTrue(cursor.moveToFirst())
        cursor.close()
    }

    @Test
    @Throws(IOException::class)
    fun migrate10To12() {
        val dbName = "test_db_migration_12"

        // 1. Create database in version 10
        var db = helper.createDatabase(dbName, 10)

        // Insert parents
        db.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel) VALUES ('s_v10', '2023-10-01', 'Upper', 1, 60, 4)")
        db.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('e_v10', 'Push Up', 'Bodyweight', 'Chest', '[\"Triceps\"]', 'None', 1696118400000)")
        db.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('e_null', 'Null Exercise', 'None', 'None', NULL, 'None', 1696118400000)")
        db.execSQL("INSERT INTO workout_programs (id, name, goal, isActive, createdAt) VALUES (10, 'Plan v10', 'Strength', 1, 1696118400000)")
        db.execSQL("INSERT INTO plan_sessions (id, planId, label, day, focus) VALUES (100, 10, 'Day 1', 'Monday', 'Push')")

        // Insert children
        db.execSQL("INSERT INTO exercise_sets (id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, completed, restTaken, repsInReserve, effectiveSetValue) VALUES (1000, 's_v10', 'e_v10', 'Push Up', 'Chest', 0.0, 10, 8, 0, 1, 60, 2, 10.0)")
        db.execSQL("INSERT INTO plan_exercises (id, planSessionId, name, muscleGroup, sets, repsMin, repsMax, weight, restSeconds, notes) VALUES (10000, 100, 'Push Up', 'Chest', 3, 8, 12, 0.0, 60, 'Keep form')")
        db.execSQL("INSERT INTO personal_records (id, exerciseId, type, value, date) VALUES ('e_v10_max_weight', 'e_v10', 'max_weight', 100.0, '2023-10-01')")

        db.close()

        // 2. Run migrations to 12
        // We skip validation for version 11 because 11.json is missing
        db = helper.runMigrationsAndValidate(
            dbName,
            12,
            true,
            AppDatabase.MIGRATION_10_11,
            AppDatabase.MIGRATION_11_12
        )

        db.execSQL("PRAGMA foreign_keys = ON")

        // 3. Verify data is preserved
        var cursor = db.query("SELECT * FROM exercise_sets WHERE id = 1000")
        assertTrue("ExerciseSet data lost", cursor.moveToFirst())
        cursor.close()

        cursor = db.query("SELECT * FROM plan_exercises WHERE id = 10000")
        assertTrue("PlanExercise data lost", cursor.moveToFirst())
        cursor.close()

        cursor = db.query("SELECT * FROM personal_records WHERE id = 'e_v10_max_weight'")
        assertTrue("PersonalRecord data lost", cursor.moveToFirst())
        cursor.close()

        // 4. Verify FK constraints are enforced (try inserting child with non-existent parent)
        try {
            db.execSQL("INSERT INTO exercise_sets (id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, completed) VALUES (1001, 'non_existent', 'e_v10', 'Name', 'Group', 0.0, 10, 8, 0, 1)")
            fail("Should have thrown ForeignKeyConstraintException")
        } catch (e: android.database.sqlite.SQLiteConstraintException) {
            // Expected
        }

        // 5. Verify cascade delete works
        db.execSQL("DELETE FROM workout_sessions WHERE id = 's_v10'")
        cursor = db.query("SELECT * FROM exercise_sets WHERE sessionId = 's_v10'")
        assertTrue("ExerciseSet not cascaded", !cursor.moveToFirst())
        cursor.close()

        db.execSQL("DELETE FROM workout_programs WHERE id = 10")
        cursor = db.query("SELECT * FROM plan_sessions WHERE planId = 10")
        assertTrue("PlanSession not cascaded", !cursor.moveToFirst())
        cursor.close()

        cursor = db.query("SELECT * FROM plan_exercises WHERE planSessionId = 100")
        assertTrue("PlanExercise not cascaded", !cursor.moveToFirst())
        cursor.close()

        // 6. Verify secondaryMuscles (List<String>)
        cursor = db.query("SELECT secondary_muscles FROM exercises WHERE id = 'e_v10'")
        assertTrue(cursor.moveToFirst())
        val json = cursor.getString(0)
        assertTrue("Secondary muscles mapping failed", json.contains("Triceps"))
        cursor.close()

        cursor = db.query("SELECT secondary_muscles FROM exercises WHERE id = 'e_null'")
        assertTrue(cursor.moveToFirst())
        assertEquals("[]", cursor.getString(0))
        cursor.close()
    }

    @Test
    @Throws(IOException::class)
    fun migrate12To13() {
        val db = migrationTestHelper.createDatabase(TEST_DB, 12)
        db.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel) VALUES ('s1', '2024-01-01', 'Upper A', 1, 45, 4)")
        db.close()
        val migrated = migrationTestHelper.runMigrationsAndValidate(
            TEST_DB, 13, true, AppDatabase.MIGRATION_12_13
        )
        val cursor = migrated.query("SELECT COUNT(*) FROM workout_sessions")
        cursor.moveToFirst()
        assertEquals(1, cursor.getInt(0))
        cursor.close()
    }

    @Test
    fun migrate13to14() {
        val db = helper.createDatabase("test_db_migration_14", 13)
        db.execSQL("""INSERT INTO workout_sessions (id, date, sessionType, completed,
            durationMinutes, sessionFeel) VALUES ('test-uuid-1', '2024-01-01', 'Upper A', 1, 60, 4)""")
        db.execSQL("""INSERT INTO body_weights (date, time, weight)
            VALUES ('2024-01-01', '08:00', 80.5)""")
        db.close()

        val migratedDb = helper.runMigrationsAndValidate(
            "test_db_migration_14", 14, true, AppDatabase.MIGRATION_13_14
        )

        val sessionCursor = migratedDb.query("SELECT COUNT(*) FROM workout_sessions")
        sessionCursor.moveToFirst()
        assertEquals(1, sessionCursor.getInt(0))
        sessionCursor.close()

        val weightCursor = migratedDb.query("SELECT COUNT(*) FROM body_weights")
        weightCursor.moveToFirst()
        assertEquals(1, weightCursor.getInt(0))
        weightCursor.close()

        migratedDb.close()
    }

    @Test
    @Throws(IOException::class)
    fun migrate14To15() {
        val db = migrationTestHelper.createDatabase(TEST_DB, 14)
        db.execSQL("INSERT INTO body_weights (date, time, weight, trend_weight_kg) VALUES ('2024-01-01', '08:00', 80.0, 80.0)")
        db.close()
        val migrated = migrationTestHelper.runMigrationsAndValidate(
            TEST_DB, 15, true, AppDatabase.MIGRATION_14_15
        )
        val cursor = migrated.query("SELECT weight FROM body_weights LIMIT 1")
        cursor.moveToFirst()
        assertEquals(80.0, cursor.getDouble(0), 0.001)
        cursor.close()
    }

    @Test
    fun migrate15To16() {
        val dbName = "test_db_migration_16"
        var db = helper.createDatabase(dbName, 15)
        db.execSQL("INSERT INTO body_weights (date, time, weight) VALUES ('2024-01-01', '08:00', 80.0)")
        db.close()

        val migratedDb = helper.runMigrationsAndValidate(
            dbName, 16, true, AppDatabase.MIGRATION_15_16
        )

        val cursor = migratedDb.query("SELECT unit FROM body_weights LIMIT 1")
        assertTrue(cursor.moveToFirst())
        assertEquals("kg", cursor.getString(0))
        cursor.close()
        migratedDb.close()
    }

    @Test
    fun migrate16To17() {
        val dbName = "test_db_migration_17"
        var db = helper.createDatabase(dbName, 16)
        db.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('e1', 'Bench Press', 'Chest', 'Chest', '[]', 'Barbell', 1000)")
        db.execSQL("INSERT INTO exercise_metadata (exercise_id) VALUES ('e1')")
        db.close()

        val migratedDb = helper.runMigrationsAndValidate(
            dbName, 17, true, AppDatabase.MIGRATION_16_17
        )

        val cursor = migratedDb.query("SELECT stalledSessions FROM exercise_metadata LIMIT 1")
        assertTrue(cursor.moveToFirst())
        assertEquals(0, cursor.getInt(0))
        cursor.close()
        migratedDb.close()
    }

    @Test
    fun migrate17To18() {
        val dbName = "test_db_migration_18"
        var db = helper.createDatabase(dbName, 17)
        db.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel) VALUES ('s1', '2024-01-01', 'Upper', 1, 60, 4)")
        db.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('e1', 'Bench Press', 'Chest', 'Chest', '[]', 'Barbell', 1000)")
        db.execSQL("""
            INSERT INTO exercise_sets (id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, restTaken, completed, repsInReserve, effectiveSetValue)
            VALUES (1, 's1', 'e1', 'Bench Press', 'Chest', 100.0, 10, 8, 0, 90, 1, 2, 1.0)
        """.trimIndent())
        db.close()

        val migratedDb = helper.runMigrationsAndValidate(
            dbName, 18, true, AppDatabase.MIGRATION_17_18
        )

        val cursor = migratedDb.query("SELECT COUNT(*) FROM exercise_sets")
        assertTrue(cursor.moveToFirst())
        assertEquals(1, cursor.getInt(0))
        cursor.close()
        migratedDb.close()
    }

    @Test
    fun migrate18To19() {
        val dbName = "test_db_migration_19"
        var db = helper.createDatabase(dbName, 18)
        db.execSQL("INSERT INTO body_weights (date, time, weight, unit) VALUES ('2024-01-01', '08:00', 80.0, 'kg')")
        db.close()

        val migratedDb = helper.runMigrationsAndValidate(
            dbName, 19, true, AppDatabase.MIGRATION_18_19
        )

        val cursor = migratedDb.query("SELECT weight FROM body_weights LIMIT 1")
        assertTrue(cursor.moveToFirst())
        assertEquals(80.0, cursor.getDouble(0), 0.001)
        cursor.close()
        migratedDb.close()
    }

    @Test
    fun migrateAll8To20() {
        val dbName = "test_migrate_8_to_20"
        var db = helper.createDatabase(dbName, 8)
        db.execSQL("INSERT INTO weight_entries (date, time, weight) VALUES ('2023-01-01', '08:00', 75.5)")
        db.close()

        val migratedDb = helper.runMigrationsAndValidate(
            dbName,
            20,
            true,
            AppDatabase.MIGRATION_8_9,
            AppDatabase.MIGRATION_9_10,
            AppDatabase.MIGRATION_10_11,
            AppDatabase.MIGRATION_11_12,
            AppDatabase.MIGRATION_12_13,
            AppDatabase.MIGRATION_13_14,
            AppDatabase.MIGRATION_14_15,
            AppDatabase.MIGRATION_15_16,
            AppDatabase.MIGRATION_16_17,
            AppDatabase.MIGRATION_17_18,
            AppDatabase.MIGRATION_18_19,
            AppDatabase.MIGRATION_19_20
        )

        val cursor = migratedDb.query("SELECT weight FROM body_weights LIMIT 1")
        assertTrue("Canary row should survive migrations from 8 to 20", cursor.moveToFirst())
        assertEquals(75.5, cursor.getDouble(0), 0.001)
        cursor.close()
        migratedDb.close()
    }

    // ─── AUDIT FIX (MY-001): Native-mode tests for rebuild migrations.
    // The class-level @SQLiteMode(LEGACY) annotation masks index divergence.
    // These three tests run in native SQLite mode and will catch it.
    // They use a helper that validates the migrated schema and asserts indexes.

    @Test
    @SQLiteMode(SQLiteMode.Mode.NATIVE)
    @Throws(IOException::class)
    fun migration10To11_recreatesExerciseSetIndexes() {
        helper.createDatabase(TEST_DB, 10).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 11, true,
            AppDatabase.MIGRATION_10_11)
        val cursor = db.query("PRAGMA index_list(`exercise_sets`)")
        val indexNames = buildList {
            while (cursor.moveToNext()) {
                add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
        }
        cursor.close()
        db.close()
        assert(indexNames.any { it.contains("sessionId") }) {
            "index_exercise_sets_sessionId missing after MIGRATION_10_11"
        }
        assert(indexNames.any { it.contains("exerciseId") }) {
            "index_exercise_sets_exerciseId missing after MIGRATION_10_11"
        }
    }

    @Test
    @SQLiteMode(SQLiteMode.Mode.NATIVE)
    @Throws(IOException::class)
    fun migration17To18_recreatesExerciseSetIndexes() {
        helper.createDatabase(TEST_DB, 17).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 18, true,
            AppDatabase.MIGRATION_17_18)
        val cursor = db.query("PRAGMA index_list(`exercise_sets`)")
        val indexNames = buildList {
            while (cursor.moveToNext()) {
                add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
        }
        cursor.close()
        db.close()
        assert(indexNames.any { it.contains("sessionId") }) {
            "index_exercise_sets_sessionId missing after MIGRATION_17_18"
        }
        assert(indexNames.any { it.contains("exerciseId") }) {
            "index_exercise_sets_exerciseId missing after MIGRATION_17_18"
        }
    }

    @Test
    @SQLiteMode(SQLiteMode.Mode.NATIVE)
    @Throws(IOException::class)
    fun migration20To21_addsWeightUnitColumn() {
        helper.createDatabase(TEST_DB, 20).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 21, true,
            AppDatabase.MIGRATION_20_21)
        val cursor = db.query("PRAGMA table_info(`exercise_sets`)")
        val columns = buildList {
            while (cursor.moveToNext()) {
                add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
        }
        cursor.close()
        db.close()
        assert(columns.contains("weight_unit")) {
            "weight_unit column missing after MIGRATION_20_21"
        }
    }

    @Test
    fun migrate25To26() {
        val db = helper.createDatabase(TEST_DB, 25)
        db.close()
        val migratedDb = helper.runMigrationsAndValidate(TEST_DB, 26, true, AppDatabase.MIGRATION_25_26)
        migratedDb.close()
    }

    @Test
    fun migrate26To27() {
        val db = helper.createDatabase(TEST_DB, 26)
        db.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('bench-press', 'Bench Press', 'Barbell', 'Chest', '[]', 'Barbell', 1000)")
        db.execSQL("INSERT INTO workout_programs (id, name, goal, isActive, createdAt) VALUES (1, 'Plan', 'Strength', 1, 1000)")
        db.execSQL("INSERT INTO plan_sessions (id, planId, label, day, focus) VALUES (10, 1, 'Upper', 'Monday', 'Chest')")
        db.execSQL("INSERT INTO plan_exercises (id, planSessionId, name, muscleGroup, sets, repsMin, repsMax, weight, weight_unit, restSeconds, notes) VALUES (100, 10, 'Bench Press', 'Chest', 3, 8, 12, 80.0, 'kg', 90, '')")
        db.close()

        val migratedDb = helper.runMigrationsAndValidate(TEST_DB, 27, true, AppDatabase.MIGRATION_26_27)
        val cursor = migratedDb.query("SELECT exerciseId FROM plan_exercises WHERE id = 100")
        assertTrue(cursor.moveToFirst())
        assertEquals("bench-press", cursor.getString(0))
        cursor.close()
        migratedDb.close()
    }

    @Test
    fun migrate26To27PreservesExercisesMissingFromLibrary() {
        val db = helper.createDatabase(TEST_DB, 26)
        db.execSQL("INSERT INTO workout_programs (id, name, goal, isActive, createdAt) VALUES (1, 'Plan', 'Strength', 1, 1000)")
        db.execSQL("INSERT INTO plan_sessions (id, planId, label, day, focus) VALUES (10, 1, 'Upper', 'Monday', 'Chest')")
        db.execSQL("INSERT INTO plan_exercises (id, planSessionId, name, muscleGroup, sets, repsMin, repsMax, weight, weight_unit, restSeconds, notes) VALUES (100, 10, 'Custom Press', 'Chest', 3, 8, 12, 30.0, 'kg', 90, '')")
        db.close()

        val migratedDb = helper.runMigrationsAndValidate(TEST_DB, 27, true, AppDatabase.MIGRATION_26_27)
        val cursor = migratedDb.query("SELECT e.name, p.weight FROM plan_exercises p JOIN exercises e ON e.id = p.exerciseId WHERE p.id = 100")
        assertTrue(cursor.moveToFirst())
        assertEquals("Custom Press", cursor.getString(0))
        assertEquals(30.0, cursor.getDouble(1), 0.0)
        cursor.close()
        val violations = migratedDb.query("PRAGMA foreign_key_check")
        assertEquals(0, violations.count)
        violations.close()
        migratedDb.close()
    }

    @Test
    fun migrateAll8To27() {
        val db = helper.createDatabase(TEST_DB, 8)
        db.close()
        val migratedDb = helper.runMigrationsAndValidate(
            TEST_DB, 27, true,
            AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10,
            AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12,
            AppDatabase.MIGRATION_12_13, AppDatabase.MIGRATION_13_14,
            AppDatabase.MIGRATION_14_15, AppDatabase.MIGRATION_15_16,
            AppDatabase.MIGRATION_16_17, AppDatabase.MIGRATION_17_18,
            AppDatabase.MIGRATION_18_19, AppDatabase.MIGRATION_19_20,
            AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22,
            AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24,
            AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26,
            AppDatabase.MIGRATION_26_27
        )
        migratedDb.close()
    }

    @Test
    fun migrate27To28PreservesExistingPlanExerciseAndWeightHistory() {
        val old = helper.createDatabase(TEST_DB, 27)
        old.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('bench-press', 'Bench Press', 'Barbell', 'Chest', '[]', 'Barbell', 1000)")
        old.execSQL("INSERT INTO workout_programs (id, name, goal, isActive, createdAt) VALUES (1, 'Legacy weekly plan', 'Strength', 1, 1000)")
        old.execSQL("INSERT INTO plan_sessions (id, planId, label, day, focus) VALUES (10, 1, 'Upper', 'Monday', 'Chest')")
        old.execSQL("INSERT INTO plan_exercises (id, planSessionId, exerciseId, name, muscleGroup, sets, repsMin, repsMax, weight, weight_unit, restSeconds, notes) VALUES (100, 10, 'bench-press', 'Bench Press', 'Chest', 3, 8, 12, 80.0, 'kg', 90, 'keep')")
        old.execSQL("INSERT INTO body_weights (id, date, time, weight, unit) VALUES (11, '2026-11-24', '07:00', 61.0, 'kg'), (12, '2026-11-24', '08:00', 62.0, 'kg')")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 28, true, AppDatabase.MIGRATION_27_28)
        migrated.query("SELECT cycle_weeks, cycle_anchor_monday, name, isActive FROM workout_programs WHERE id=1").use {
            assertTrue(it.moveToFirst())
            assertEquals(1, it.getInt(0))
            assertTrue(it.isNull(1))
            assertEquals("Legacy weekly plan", it.getString(2))
            assertEquals(1, it.getInt(3))
        }
        migrated.query("SELECT day, cycle_week FROM plan_sessions WHERE id=10").use {
            assertTrue(it.moveToFirst())
            assertEquals("Monday", it.getString(0))
            assertEquals(1, it.getInt(1))
        }
        migrated.query("SELECT exerciseId, weight, notes FROM plan_exercises WHERE id=100").use {
            assertTrue(it.moveToFirst())
            assertEquals("bench-press", it.getString(0))
            assertEquals(80.0, it.getDouble(1), 0.0)
            assertEquals("keep", it.getString(2))
        }
        migrated.query("SELECT COUNT(*) FROM body_weights WHERE id IN (11,12)").use {
            assertTrue(it.moveToFirst())
            assertEquals(2, it.getInt(0))
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrateAll8To28() {
        helper.createDatabase(TEST_DB, 8).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 28, true,
            AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10,
            AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12,
            AppDatabase.MIGRATION_12_13, AppDatabase.MIGRATION_13_14,
            AppDatabase.MIGRATION_14_15, AppDatabase.MIGRATION_15_16,
            AppDatabase.MIGRATION_16_17, AppDatabase.MIGRATION_17_18,
            AppDatabase.MIGRATION_18_19, AppDatabase.MIGRATION_19_20,
            AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22,
            AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24,
            AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26,
            AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28
        ).close()
    }

    @Test
    fun migrate28To29PreservesLegacySetsAndDoesNotInventOccurrences() {
        val old = helper.createDatabase(TEST_DB, 28)
        old.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('bench-press', 'Bench Press', 'Barbell', 'Chest', '[]', 'Barbell', 1000)")
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel, status) VALUES ('legacy', '2026-11-01', 'Upper', 0, 25, 4, 'partial')")
        old.execSQL("INSERT INTO exercise_sets (id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, restTaken, completed, repsInReserve, effectiveSetValue, weight_unit) VALUES (1, 'legacy', 'bench-press', 'Bench Press', 'Chest', 40.0, 5, 8, 0, 91, 1, 2, 0.75, 'kg'), (2, 'legacy', 'bench-press', 'Bench Press', 'Chest', 20.0, 11, 9, 0, 37, 1, 1, 0.9, 'kg')")
        old.execSQL("INSERT INTO body_weights (id, date, time, weight, unit) VALUES (11, '2026-11-24', '07:00', 61.0, 'kg'), (12, '2026-11-24', '08:00', 62.0, 'kg')")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 29, true, AppDatabase.MIGRATION_28_29)
        migrated.query("SELECT id, weight, reps, restTaken, occurrence_index, set_number, source_plan_exercise_id, set_completed_at FROM exercise_sets ORDER BY id").use {
            assertEquals(2, it.count)
            assertTrue(it.moveToFirst())
            assertEquals(1L, it.getLong(0))
            assertEquals(40.0, it.getDouble(1), 0.0)
            assertEquals(5, it.getInt(2))
            assertEquals(91, it.getInt(3))
            for (i in 4..7) assertTrue(it.isNull(i))
            assertTrue(it.moveToNext())
            assertEquals(2L, it.getLong(0))
            assertEquals(20.0, it.getDouble(1), 0.0)
            assertEquals(11, it.getInt(2))
            assertEquals(37, it.getInt(3))
            for (i in 4..7) assertTrue(it.isNull(i))
        }
        migrated.query("SELECT COUNT(*) FROM body_weights WHERE id IN (11,12)").use {
            assertTrue(it.moveToFirst())
            assertEquals(2, it.getInt(0))
        }
        migrated.query("SELECT status FROM workout_sessions WHERE id='legacy'").use {
            assertTrue(it.moveToFirst())
            assertEquals("partial", it.getString(0))
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrate29To30KeepsOriginalSetAndAddsUnknownAdvancedDetails() {
        val old = helper.createDatabase(TEST_DB, 29)
        old.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('bench-press', 'Bench Press', 'Barbell', 'Chest', '[]', 'Barbell', 1000)")
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel, status) VALUES ('legacy', '2026-11-01', 'Upper', 1, 25, 4, 'completed')")
        old.execSQL("INSERT INTO exercise_sets (id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, restTaken, completed, repsInReserve, effectiveSetValue, weight_unit, occurrence_index, set_number) VALUES (1, 'legacy', 'bench-press', 'Bench Press', 'Chest', 40.0, 5, 8, 0, 91, 1, 2, 0.75, 'kg', 0, 1)")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 30, true, AppDatabase.MIGRATION_29_30)
        migrated.query("SELECT weight,reps,occurrence_index,set_number,advanced_details FROM exercise_sets WHERE id=1").use {
            assertTrue(it.moveToFirst())
            assertEquals(40.0, it.getDouble(0), 0.0)
            assertEquals(5, it.getInt(1))
            assertEquals(0, it.getInt(2))
            assertEquals(1, it.getInt(3))
            assertTrue(it.isNull(4))
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrate30To31KeepsLegacySnapshotUnknown() {
        val old = helper.createDatabase(TEST_DB, 30)
        old.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('row', 'Row', 'Cable', 'Back', '[\"Biceps\"]', 'Cable', 1000)")
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel, status) VALUES ('legacy', '2026-11-01', 'Pull', 1, 25, 4, 'completed')")
        old.execSQL("INSERT INTO exercise_sets (id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, restTaken, completed, repsInReserve, effectiveSetValue, weight_unit, occurrence_index, set_number) VALUES (1, 'legacy', 'row', 'Row', 'Back', 25.0, 8, 8, 0, 90, 1, 2, 0.75, 'kg', 0, 1)")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 31, true, AppDatabase.MIGRATION_30_31)
        migrated.query("SELECT weight,reps,secondary_muscle_snapshot FROM exercise_sets WHERE id=1").use {
            assertTrue(it.moveToFirst())
            assertEquals(25.0, it.getDouble(0), 0.0)
            assertEquals(8, it.getInt(1))
            assertTrue(it.isNull(2))
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrate31To32KeepsLegacyObservationUnknown() {
        val old = helper.createDatabase(TEST_DB, 31)
        old.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('row', 'Row', 'Cable', 'Back', '[]', 'Cable', 1000)")
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel, status) VALUES ('legacy', '2026-11-01', 'Pull', 1, 25, 4, 'completed')")
        old.execSQL("INSERT INTO exercise_sets (id, sessionId, exerciseId, exerciseName, muscleGroup, weight, reps, rpe, isWarmup, restTaken, completed, repsInReserve, effectiveSetValue, weight_unit, secondary_muscle_snapshot) VALUES (1, 'legacy', 'row', 'Row', 'Back', 25.0, 8, 8, 0, 90, 1, 2, 0.75, 'kg', '[]')")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 32, true, AppDatabase.MIGRATION_31_32)
        migrated.query("SELECT weight,reps,rpe,repsInReserve,secondary_muscle_snapshot,set_observation FROM exercise_sets WHERE id=1").use {
            assertTrue(it.moveToFirst())
            assertEquals(25.0, it.getDouble(0), 0.0)
            assertEquals(8, it.getInt(1))
            assertEquals(8, it.getInt(2))
            assertEquals(2, it.getInt(3))
            assertEquals("[]", it.getString(4))
            assertTrue(it.isNull(5))
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrate32To33DoesNotInventScheduleHistory() {
        val old = helper.createDatabase(TEST_DB, 32)
        old.execSQL("INSERT INTO workout_programs (id, name, goal, isActive, createdAt) VALUES (1, 'Existing', 'Strength', 1, 1000)")
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel) VALUES ('legacy', '2026-11-01', 'Upper', 1, 25, 4)")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 33, true, AppDatabase.MIGRATION_32_33)
        migrated.query("SELECT COUNT(*) FROM schedule_revisions").use {
            assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
        }
        migrated.query("SELECT COUNT(*) FROM schedule_revision_slots").use {
            assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
        }
        migrated.query("SELECT name FROM workout_programs WHERE id=1").use {
            assertTrue(it.moveToFirst()); assertEquals("Existing", it.getString(0))
        }
        migrated.query("SELECT completed FROM workout_sessions WHERE id='legacy'").use {
            assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate33To34KeepsOldWorkoutUnlinked() {
        val old = helper.createDatabase(TEST_DB, 33)
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel) VALUES ('legacy', '2026-11-01', 'Upper', 1, 25, 4)")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 34, true, AppDatabase.MIGRATION_33_34)
        migrated.query("SELECT COUNT(*) FROM schedule_dispositions").use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }
        migrated.query("SELECT date, completed, schedule_occurrence_id FROM workout_sessions WHERE id='legacy'").use {
            assertTrue(it.moveToFirst())
            assertEquals("2026-11-01", it.getString(0))
            assertEquals(1, it.getInt(1))
            assertTrue(it.isNull(2))
        }
        migrated.close()
    }

    @Test
    fun migrate34To35PreservesWorkoutAndStartsWithNoManualAssociations() {
        val old = helper.createDatabase(TEST_DB, 34)
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel, schedule_occurrence_id) VALUES ('legacy', '2026-11-01', 'Upper', 1, 25, 4, '1:2026-11-01:2')")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 35, true, AppDatabase.MIGRATION_34_35)
        migrated.query("SELECT COUNT(*) FROM schedule_workout_associations").use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }
        migrated.query("SELECT date, schedule_occurrence_id FROM workout_sessions WHERE id='legacy'").use {
            assertTrue(it.moveToFirst())
            assertEquals("2026-11-01", it.getString(0))
            assertEquals("1:2026-11-01:2", it.getString(1))
        }
        migrated.close()
    }

    @Test
    fun migrate35To36StartsWithoutReservationsAndPreservesAssociations() {
        val old = helper.createDatabase(TEST_DB, 35)
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel) VALUES ('saved', '2026-11-03', 'Upper', 1, 25, 4)")
        old.execSQL("INSERT INTO schedule_workout_associations (occurrenceId, scheduledDate, sessionId, recordedAt) VALUES ('1:2026-11-02:2', '2026-11-02', 'saved', 1000)")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 36, true, AppDatabase.MIGRATION_35_36)
        migrated.query("SELECT COUNT(*) FROM schedule_move_reservations").use {
            assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
        }
        migrated.query("SELECT sessionId FROM schedule_workout_associations").use {
            assertTrue(it.moveToFirst()); assertEquals("saved", it.getString(0))
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrate36To37DoesNotInferGroupsFromLegacyNotes() {
        val old = helper.createDatabase(TEST_DB, 36)
        old.execSQL("INSERT INTO workout_programs (id, name, goal, isActive, createdAt) VALUES (1, 'Existing', 'Strength', 1, 1000)")
        old.execSQL("INSERT INTO plan_sessions (id, planId, label, day, focus) VALUES (1, 1, 'Upper', 'Monday', 'Upper')")
        old.execSQL("INSERT INTO exercises (id, name, category, primary_muscle, secondary_muscles, equipment_required, created_at) VALUES ('row', 'Row', 'Cable', 'Back', '[]', 'Cable', 1000)")
        old.execSQL("INSERT INTO plan_exercises (id, planSessionId, exerciseId, name, muscleGroup, sets, repsMin, repsMax, weight, restSeconds, notes) VALUES (7, 1, 'row', 'Row', 'Back', 3, 8, 12, 20, 90, 'Imported group: A')")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 37, true, AppDatabase.MIGRATION_36_37)
        migrated.query("SELECT notes, sets, restSeconds, group_key, group_transition_rest, group_round_rest FROM plan_exercises WHERE id=7").use {
            assertTrue(it.moveToFirst())
            assertEquals("Imported group: A", it.getString(0))
            assertEquals(3, it.getInt(1)); assertEquals(90, it.getInt(2))
            assertTrue(it.isNull(3)); assertTrue(it.isNull(4)); assertTrue(it.isNull(5))
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrate37To38LeavesHistoricalTrainingFormatUnknown() {
        val old = helper.createDatabase(TEST_DB, 37)
        old.execSQL("INSERT INTO workout_sessions (id, date, sessionType, completed, durationMinutes, sessionFeel, notes) VALUES ('legacy', '2026-11-01', 'Upper', 1, 25, 4, 'Session-local circuit: first 2 exercises')")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 38, true, AppDatabase.MIGRATION_37_38)
        migrated.query("SELECT training_format, completed, durationMinutes, notes FROM workout_sessions WHERE id='legacy'").use {
            assertTrue(it.moveToFirst()); assertTrue(it.isNull(0))
            assertEquals(1, it.getInt(1)); assertEquals(25, it.getInt(2))
            assertEquals("Session-local circuit: first 2 exercises", it.getString(3))
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrate38To39ReplacesIndexesWithoutLosingMeasurementsOrTieOrder() {
        val old = helper.createDatabase(TEST_DB, 38)
        old.execSQL("INSERT INTO body_weights (id,date,time,weight,unit) VALUES (1,'2026-11-20','08:00',60,'kg'),(2,'2026-11-20','08:00',61,'kg'),(3,'2026-11-20','20:00',62,'kg'),(4,'2026-11-21','08:00',63,'kg')")
        old.execSQL("INSERT INTO body_measurements (id,bodyPart,value,unit,date) VALUES (1,'Chest',90,'cm','2026-11-21'),(2,'Chest',89,'cm','2026-11-20'),(3,'Chest',91,'cm','2026-11-21'),(4,'Waist',75,'cm','2026-11-20')")
        old.close()
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 39, true, AppDatabase.MIGRATION_38_39)
        migrated.query("SELECT id,weight FROM body_weights WHERE date >= '2026-11-20' ORDER BY date DESC,time DESC,id DESC").use {
            val ids = mutableListOf<Long>()
            val weights = mutableListOf<Double>()
            while (it.moveToNext()) { ids += it.getLong(0); weights += it.getDouble(1) }
            assertEquals(listOf(4L,3L,2L,1L), ids)
            assertEquals(listOf(63.0,62.0,61.0,60.0), weights)
        }
        migrated.query("SELECT id FROM body_measurements WHERE bodyPart='Chest' ORDER BY date ASC,id ASC").use {
            val ids = mutableListOf<Long>()
            while (it.moveToNext()) ids += it.getLong(0)
            assertEquals(listOf(2L,1L,3L), ids)
        }
        for ((table, expected) in listOf("body_weights" to setOf("index_body_weights_date_time"),
            "body_measurements" to setOf("index_body_measurements_date", "index_body_measurements_bodyPart_date"))) {
            migrated.query("PRAGMA index_list($table)").use {
                val names = mutableSetOf<String>()
                while (it.moveToNext()) names += it.getString(1)
                assertEquals(expected, names)
            }
        }
        migrated.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        migrated.close()
    }

    @Test
    fun migrateAll8To39() {
        helper.createDatabase(TEST_DB, 8).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 39, true,
            AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10,
            AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12,
            AppDatabase.MIGRATION_12_13, AppDatabase.MIGRATION_13_14,
            AppDatabase.MIGRATION_14_15, AppDatabase.MIGRATION_15_16,
            AppDatabase.MIGRATION_16_17, AppDatabase.MIGRATION_17_18,
            AppDatabase.MIGRATION_18_19, AppDatabase.MIGRATION_19_20,
            AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22,
            AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24,
            AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26,
            AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30, AppDatabase.MIGRATION_30_31, AppDatabase.MIGRATION_31_32, AppDatabase.MIGRATION_32_33, AppDatabase.MIGRATION_33_34, AppDatabase.MIGRATION_34_35, AppDatabase.MIGRATION_35_36, AppDatabase.MIGRATION_36_37, AppDatabase.MIGRATION_37_38, AppDatabase.MIGRATION_38_39
        ).close()
    }
}
