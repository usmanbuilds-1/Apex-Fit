package com.apexfit.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScheduleAssociationQueryTest {
    @Test fun matchesEitherWeekEndpointExactlyOnceAndPreservesJoinedSession() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.fitnessDao()
            val facts = listOf(
                Triple("source-in", "2026-11-23", "2026-11-30"),
                Triple("target-in", "2026-11-22", "2026-11-25"),
                Triple("both", "2026-11-24", "2026-11-28"),
                Triple("outside", "2026-11-20", "2026-11-22"),
                Triple("end", "2026-11-29", "2026-12-01")
            )
            facts.forEach { (id, scheduled, actual) ->
                dao.insertTrainingSession(TrainingSession(id, actual, "Upper", true, 30, 3))
                dao.insertScheduleWorkoutAssociation(ScheduleWorkoutAssociation(id, scheduled, id, 100))
            }
            val rows = dao.observeScheduleAssociationsForNutritionWeek("2026-11-23", "2026-11-29").first()
            assertEquals(4, rows.size)
            assertEquals(setOf("source-in", "target-in", "both", "end"), rows.map { it.association.occurrenceId }.toSet())
            rows.forEach { row ->
                val fact = facts.single { it.first == row.association.occurrenceId }
                assertEquals(fact.second, row.association.scheduledDate)
                assertEquals(fact.third, row.session?.date)
            }
            assertTrue(dao.observeScheduleAssociationsForNutritionWeek("2027-01-01", "2027-01-07").first().isEmpty())
        } finally { db.close() }
    }
}
