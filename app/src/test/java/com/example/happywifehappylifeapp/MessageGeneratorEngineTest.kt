package com.example.happywifehappylifeapp

import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.LoveLanguage
import com.example.happywifehappylifeapp.data.model.MessageSchedule
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import com.example.happywifehappylifeapp.domain.MessageGeneratorEngine
import com.example.happywifehappylifeapp.worker.ScheduleCoordinator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class MessageGeneratorEngineTest {

    private val sampleProfile = SpouseProfile(
        fullName = "Elena Rivera",
        nicknames = listOf("Babe", "Sunshine"),
        phoneNumber = "555-0194",
        loveLanguage = LoveLanguage.WORDS_OF_AFFIRMATION,
        favoriteThings = listOf("Peonies", "Iced matcha"),
        googlePhotosAlbumKeyword = "Elena"
    )

    @Test
    fun generatesContextualMessageWithMatchedPhotoAndSocialContext() = runBlocking {
        val insights = listOf(
            ContextInsight(
                id = "li_1",
                source = InsightSource.LINKEDIN,
                title = "Product Launch Win",
                summary = "Elena led the Q4 launch with her team.",
                dateLabel = "Yesterday",
                matchedKeywords = listOf("elena")
            ),
            ContextInsight(
                id = "gp_1",
                source = InsightSource.GOOGLE_PHOTOS,
                title = "Coastal Sunset Walk",
                summary = "Golden hour photo tagged Elena",
                dateLabel = "Oct 14, 2024",
                locationLabel = "Carmel, CA",
                matchedKeywords = listOf("elena"),
                photoUri = "content://media/external/images/media/42"
            )
        )

        val generated = MessageGeneratorEngine.generateMessage(
            profile = sampleProfile,
            insights = insights,
            tone = MessageTone.PROUD_SUPPORTIVE,
            includeMatchedPhoto = true,
            preferredSource = InsightSource.LINKEDIN
        )

        assertTrue(generated.body.isNotBlank())
        assertEquals("content://media/external/images/media/42", generated.attachedPhotoUri)
        assertTrue(generated.contextReason.contains("LinkedIn"))
        assertTrue(generated.linkedInsightIds.contains("gp_1"))
    }

    @Test
    fun avoidsRepeatingPreviousMessages() = runBlocking {
        val first = MessageGeneratorEngine.generateMessage(
            profile = sampleProfile,
            insights = emptyList(),
            tone = MessageTone.ROMANTIC,
            includeMatchedPhoto = false
        )
        val second = MessageGeneratorEngine.generateMessage(
            profile = sampleProfile,
            insights = emptyList(),
            tone = MessageTone.ROMANTIC,
            includeMatchedPhoto = false,
            previousMessages = listOf(first)
        )
        assertNotEquals(first.body, second.body)
    }

    @Test
    fun scheduleCoordinatorComputesNextWeeklyOccurrence() {
        // Monday 2026-12-07 at 10:00
        val mondayMorning = ZonedDateTime.of(2026, 12, 7, 10, 0, 0, 0, ZoneId.of("UTC"))
        val wednesdaySchedule = MessageSchedule(
            title = "Midweek Cheer",
            hour = 13,
            minute = 30,
            daysOfWeek = setOf(3) // Wednesday
        )

        val next = ScheduleCoordinator.computeNextTriggerDateTime(wednesdaySchedule, now = mondayMorning)
        assertNotNull(next)
        assertEquals(9, next!!.dayOfMonth)
        assertEquals(13, next.hour)
        assertEquals(30, next.minute)
    }
}
