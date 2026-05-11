package com.echonav

import android.graphics.RectF
import com.echonav.data.model.AppMode
import com.echonav.data.model.DetectedObject
import com.echonav.domain.usecase.BuildAnnouncementUseCase
import com.echonav.domain.usecase.DirectionEngine
import com.echonav.domain.usecase.DirectionUseCase
import com.echonav.domain.usecase.DistanceUseCase
import com.echonav.domain.usecase.FeedbackFilterUseCase
import com.echonav.domain.usecase.PriorityFilter
import com.echonav.domain.usecase.RiskAssessment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EchoNavUseCaseTest {

    private fun makeObject(
        label: String,
        cx: Float,
        cy: Float = 0.5f,
        width: Float = 0.2f,
        height: Float = 0.2f,
        confidence: Float = 0.9f
    ): DetectedObject {
        val halfW = width / 2f
        val halfH = height / 2f
        return DetectedObject(
            label = label,
            confidence = confidence,
            boundingBox = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        )
    }

    private val directionUseCase = DirectionUseCase()
    private val distanceUseCase = DistanceUseCase()
    private val buildAnnouncement = BuildAnnouncementUseCase(directionUseCase, distanceUseCase)
    private val directionEngine = DirectionEngine()
    private val riskAssessment = RiskAssessment(distanceUseCase, directionEngine)
    private val priorityFilter = PriorityFilter()

    private lateinit var feedbackFilter: FeedbackFilterUseCase

    @Before
    fun setupFilter() {
        feedbackFilter = FeedbackFilterUseCase()
    }

    @Test
    fun `direction - left zone returns on your left`() {
        val obj = makeObject("person", cx = 0.2f)
        assertEquals("on your left", directionUseCase.execute(obj))
    }

    @Test
    fun `direction - center zone returns ahead`() {
        val obj = makeObject("chair", cx = 0.5f)
        assertEquals("ahead", directionUseCase.execute(obj))
    }

    @Test
    fun `direction - right zone returns on your right`() {
        val obj = makeObject("door", cx = 0.8f)
        assertEquals("on your right", directionUseCase.execute(obj))
    }

    @Test
    fun `distance - large bbox is very close`() {
        val obj = makeObject("person", cx = 0.5f, width = 0.6f, height = 0.6f)
        assertEquals("very close", distanceUseCase.execute(obj))
    }

    @Test
    fun `distance - medium bbox is few steps ahead`() {
        val obj = makeObject("chair", cx = 0.5f, width = 0.3f, height = 0.3f)
        assertEquals("2 to 3 steps ahead", distanceUseCase.execute(obj))
    }

    @Test
    fun `distance - small bbox is far ahead`() {
        val obj = makeObject("door", cx = 0.5f, width = 0.1f, height = 0.1f)
        assertEquals("far ahead", distanceUseCase.execute(obj))
    }

    @Test
    fun `isDanger returns true for very close objects`() {
        val obj = makeObject("person", cx = 0.5f, width = 0.6f, height = 0.6f)
        assertTrue(distanceUseCase.isDanger(obj))
    }

    @Test
    fun `isDanger returns false for non-critical objects`() {
        val obj = makeObject("person", cx = 0.5f, width = 0.3f, height = 0.3f)
        assertFalse(distanceUseCase.isDanger(obj))
    }

    @Test
    fun `filter - new object should announce`() {
        val obj = makeObject("person", cx = 0.5f)
        assertTrue(feedbackFilter.shouldAnnounce(obj, "2 to 3 steps ahead"))
    }

    @Test
    fun `filter - same object same distance within cooldown should suppress`() {
        val obj = makeObject("person", cx = 0.5f)
        feedbackFilter.shouldAnnounce(obj, "2 to 3 steps ahead")
        assertFalse(feedbackFilter.shouldAnnounce(obj, "2 to 3 steps ahead"))
    }

    @Test
    fun `filter - more urgent distance change should announce despite cooldown`() {
        val obj = makeObject("person", cx = 0.5f)
        feedbackFilter.shouldAnnounce(obj, "far ahead")
        assertTrue(feedbackFilter.shouldAnnounce(obj, "very close"))
    }

    @Test
    fun `filter - less urgent distance change within cooldown should suppress`() {
        val obj = makeObject("person", cx = 0.5f)
        feedbackFilter.shouldAnnounce(obj, "very close")
        assertFalse(feedbackFilter.shouldAnnounce(obj, "far ahead"))
    }

    @Test
    fun `filter - different labels are tracked independently`() {
        val person = makeObject("person", cx = 0.5f)
        val chair = makeObject("chair", cx = 0.3f)

        feedbackFilter.shouldAnnounce(person, "2 to 3 steps ahead")
        assertTrue(feedbackFilter.shouldAnnounce(chair, "far ahead"))
    }

    @Test
    fun `filter - reset clears all state`() {
        val obj = makeObject("person", cx = 0.5f)
        feedbackFilter.shouldAnnounce(obj, "2 to 3 steps ahead")
        feedbackFilter.reset()
        assertTrue(feedbackFilter.shouldAnnounce(obj, "2 to 3 steps ahead"))
    }

    @Test
    fun `announcement - very close person ahead includes caution`() {
        val obj = makeObject("person", cx = 0.5f, width = 0.6f, height = 0.6f)
        val result = buildAnnouncement.execute(obj)
        assertTrue(result.contains("Person"))
        assertTrue(result.contains("ahead"))
        assertTrue(result.contains("very close"))
        assertTrue(result.contains("Caution"))
    }

    @Test
    fun `announcement - chair on left is correct`() {
        val obj = makeObject("chair", cx = 0.2f, width = 0.3f, height = 0.3f)
        val result = buildAnnouncement.execute(obj)
        assertTrue(result.contains("Chair"))
        assertTrue(result.contains("on your left"))
        assertFalse(result.contains("Caution"))
    }

    @Test
    fun `mode cycle follows expected order`() {
        assertEquals(AppMode.EXPLORE, AppMode.NAVIGATE.next())
        assertEquals(AppMode.SILENT, AppMode.EXPLORE.next())
        assertEquals(AppMode.ULTRA_LITE, AppMode.SILENT.next())
        assertEquals(AppMode.NAVIGATE, AppMode.ULTRA_LITE.next())
    }

    @Test
    fun `mode announcements are non-empty`() {
        AppMode.values().forEach { mode ->
            assertTrue("Mode ${mode.name} has empty announcement", mode.announcement().isNotEmpty())
        }
    }

    @Test
    fun `risk assessment - one step center is critical`() {
        val obj = makeObject("chair", cx = 0.5f, width = 0.36f, height = 0.36f)
        assertEquals(RiskAssessment.RiskLevel.CRITICAL, riskAssessment.assess(obj).level)
    }

    @Test
    fun `priority filter - close center obstacle outranks far side hazard`() {
        val farSidePerson = makeObject("person", cx = 0.1f, width = 0.12f, height = 0.12f)
        val closeCenterChair = makeObject("chair", cx = 0.5f, width = 0.45f, height = 0.45f)

        val result = priorityFilter.filter(listOf(farSidePerson, closeCenterChair))

        assertEquals("chair", result.first().label)
    }

    @Test
    fun `centerX is midpoint of bounding box`() {
        val obj = DetectedObject(
            label = "test",
            confidence = 0.9f,
            boundingBox = RectF(0.2f, 0.2f, 0.8f, 0.8f)
        )
        assertEquals(0.5f, obj.centerX, 0.001f)
    }

    @Test
    fun `normalizedArea is width times height`() {
        val obj = DetectedObject(
            label = "test",
            confidence = 0.9f,
            boundingBox = RectF(0.0f, 0.0f, 0.5f, 0.4f)
        )
        assertEquals(0.2f, obj.normalizedArea, 0.001f)
    }
}
