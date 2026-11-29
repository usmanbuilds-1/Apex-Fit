package com.apexfit.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.apexfit.app.data.ActiveSession
import com.apexfit.app.data.AppDatabase
import com.apexfit.app.data.WeightEntry
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Read historical literal JSON, not a fixture serialized by the same R8 build. */
@RunWith(AndroidJUnit4::class)
class ReleasePersistenceSmokeTest {
    @Test fun persistedWorkoutFieldsAndNestedProposalSurviveMinification() {
        val raw = """
          {"schemaVersion":9,"sessionId":"11111111-1111-4111-8111-111111111111",
          "planSessionId":"42","sessionType":"Upper","startTime":1795900000000,
          "cursorIndex":0,"startedLocalDate":"2026-11-28",
          "exercises":[{"exerciseId":"bench-press","exerciseName":"Bench Press","muscleGroup":"Chest",
          "sets":[{"setNumber":1,"weight":20.0,"reps":10,"rpe":8,"isWarmup":false,"completed":true,
          "completedAt":1795900010000,"repsInReserve":2,"weightUnit":"kg","restTakenSeconds":0}],
          "volumeAdjustment":{"baseSets":1,"adjustedSets":2,"reason":"fixture"},
          "progressionProposal":{"basis":"TOTAL","setup":"Rack A","priorKg":20.0,"suggestedKg":22.5,
          "sourceSessionId":"previous","sourceDate":"2026-11-25","sourceSetIds":[11],"targetSets":1}}],
          "restCheckpoint":{"exerciseKey":"bench-press","setIndex":0,"startedElapsedMs":1000,
          "deadlineElapsedMs":91000,"bootCount":1,"totalSeconds":90}}
        """.trimIndent()
        val gson = Gson()
        val restored = gson.fromJson(raw, ActiveSession::class.java)
        assertEquals("11111111-1111-4111-8111-111111111111", restored.sessionId)
        assertEquals(9, restored.schemaVersion)
        val ex = restored.exercises.single()
        assertEquals("bench-press", ex.exerciseId)
        assertEquals(20.0, ex.sets.single().weight, 0.0)
        assertEquals(10, ex.sets.single().reps)
        assertTrue(ex.sets.single().completed)
        assertEquals(2, ex.volumeAdjustment!!.adjustedSets)
        assertEquals(listOf(11L), ex.progressionProposal!!.sourceSetIds)
        assertEquals("TOTAL", ex.progressionProposal!!.basis.name)
        assertEquals(90, restored.restCheckpoint!!.totalSeconds)
        val serialized = JsonParser.parseString(gson.toJson(restored)).asJsonObject
        assertTrue(serialized.has("sessionId"))
        assertTrue(serialized.has("restCheckpoint"))
        val writtenEx = serialized.getAsJsonArray("exercises")[0].asJsonObject
        assertTrue(writtenEx.has("progressionProposal"))
        assertEquals("TOTAL", writtenEx.getAsJsonObject("progressionProposal").get("basis").asString)
        assertEquals(20.0, writtenEx.getAsJsonArray("sets")[0].asJsonObject.get("weight").asDouble, 0.0)
    }

    @Test fun receiptAndNestedRecordsPreserveHistoricalWireNames() {
        val raw = """
          {"sessionId":"saved","durationMinutes":30,"totalVolumeTonnes":0.2,
          "setsCompleted":1,"confirmedPRs":["bench-press"],"sessionType":"Upper",
          "records":[{"id":"bench-press_max_weight","exerciseId":"bench-press","type":"max_weight",
          "value":20.0,"date":"2026-11-28"}],"isPartial":false,"savedSets":[]}
        """.trimIndent()
        val gson = Gson()
        val receipt = gson.fromJson(raw, SessionCommitResult::class.java)
        assertEquals("saved", receipt.sessionId)
        assertEquals(1, receipt.setsCompleted)
        assertEquals("bench-press", receipt.records.single().exerciseId)
        assertEquals(20.0, receipt.records.single().value, 0.0)
        val serialized = JsonParser.parseString(gson.toJson(receipt)).asJsonObject
        assertEquals("saved", serialized.get("sessionId").asString)
        assertTrue(serialized.getAsJsonArray("records")[0].asJsonObject.has("exerciseId"))
    }

    @Test fun realApplicationInitializationAndRoomWrites() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<ApexFitApplication>()
        val state = withTimeout(60_000) {
            app.startupState.first { it != ApexFitApplication.StartupState.LOADING }
        }
        assertEquals(ApexFitApplication.StartupState.READY, state)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.fitnessDao()
            dao.insertWeightEntry(WeightEntry(date = "2026-11-28", time = "08:00", weight = 61.0))
            dao.insertWeightEntry(WeightEntry(date = "2026-11-28", time = "20:00", weight = 61.5))
            val rows = withTimeout(10_000) { dao.observeAllWeightEntries().first() }
            assertEquals(2, rows.size)
            assertEquals(listOf(61.0, 61.5), rows.map { it.weight }.sorted())
            assertEquals(39, db.openHelper.writableDatabase.version)
        } finally { db.close() }
    }
}
