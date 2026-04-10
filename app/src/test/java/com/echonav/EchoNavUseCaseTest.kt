package com.echonav

import android.graphics.RectF
import com.echonav.data.model.AppMode
import com.echonav.data.model.DetectedObject
import com.echonav.domain.usecase.BuildAnnouncementUseCase
import com.echonav.domain.usecase.DirectionUseCase
import com.echonav.domain.usecase.DistanceUseCase
import com.echonav.domain.usecase.FeedbackFilterUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for domain use cases.
 *
 * These run on the JVM (no Android emulator needed) because the use cases
 * are pure Kotlin — no Android framework dependencies.
 *
 * Run with: ./gradlew test
 */
class EchoNavUseCaseTest {

    // ── Helpers ───────────────────────────────────────────────────────────

    /** Creates a DetectedObject with a bounding box centered at (cx, cy) with given size */
    private fun makeObject(
        label: String,
        cx: Float,
        cy: Float = 0.5f,
        width: Float = 0.2f,
        height: Float = 0.2f,
        confidence: Float = 0.9f
    ): DetectedObject {
        val half = width / 2f
        val halfH = height / 2f
        return DetectedObject(
            label       = label,
            confidence  = confidence,
            boundingBox = RectF(cx - half, cy - halfH, cx + half, cy + halfH)
        )
    }

    // ── DirectionUseCase ──────────────────────────────────────────────────

    private val directionUseCase = DirectionUseCase()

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
    fun `direction - left boundary (0,38) is still on your left`() {
        val obj = makeObject("person", cx = 0.37f)
        assertEquals("on your left", directionUseCase.execute(obj))
    }

    @Test
    fun `direction - right boundary (0,62) is still on your right`() {
        val obj = makeObject("person", cx = 0.63f)
        assertEquals("on your right", directionUseCase.execute(obj))
    }

    // ── DistanceUseCase ───────────────────────────────────────────────────

    private val distanceUseCase = DistanceUseCase()

    @Test
    fun `distance - large bbox is very close`() {
        // 0.6 * 0.6 = 0.36 area — above 0.25 threshold
        val obj = makeObject("person", cx = 0.5f, width = 0.6f, height = 0.6f)
        assertEquals("very close", distanceUseCase.execute(obj))
    }

    @Test
    fun `distance - medium bbox is 1 step away`() {
        // 0.38 * 0.38 = ~0.144 area — above THRESHOLD_ONE_STEP (0.12) but below VERY_CLOSE (0.25)
        val obj = makeObject("chair", cx = 0.5f, width = 0.38f, height = 0.38f)
        assertEquals("1 step away", distanceUseCase.execute(obj))
    }

    @Test
    fun `distance - smallish bbox is 2 to 3 steps ahead`() {
        // 0.22 * 0.22 = ~0.048 area — above THRESHOLD_FEW_STEPS (0.04) but below ONE_STEP (0.12)
        val obj = makeObject("chair", cx = 0.5f, width = 0.22f, height = 0.22f)
        assertEquals("2 to 3 steps ahead", distanceUseCase.execute(obj))
    }

    @Test
    fun `distance - small bbox is far ahead`() {
        // 0.1 * 0.1 = 0.01 area — below THRESHOLD_FEW_STEPS (0.04)
        val obj = makeObject("door", cx = 0.5f, width = 0.1f, height = 0.1f)
        assertEquals("far ahead", distanceUseCase.execute(obj))
    }

    @Test
    fun `isDanger returns true for very close objects`() {
        val obj = makeObject("person", cx = 0.5f, width = 0.6f, height = 0.6f)
        assertTrue(distanceUseCase.isDanger(obj))
    }

    @Test
    fun `isDanger returns false for objects that are 1 step away`() {
        // 0.38 * 0.38 ≈ 0.144 — above ONE_STEP but below VERY_CLOSE
        val obj = makeObject("person", cx = 0.5f, width = 0.38f, height = 0.38f)
        assertFalse(distanceUseCase.isDanger(obj))
    }

    // ── FeedbackFilterUseCase ─────────────────────────────────────────────

    private lateinit var feedbackFilter: FeedbackFilterUseCase

    @Before
    fun setupFilter() {
        feedbackFilter = FeedbackFilterUseCase()
    }

    @Test
    fun `filter - new object should announce`() {
        val obj = makeObject("person", cx = 0.5f)
        assertTrue(feedbackFilter.shouldAnnounce(obj, "2 to 3 steps ahead"))
    }

    @Test
    fun `filter - same object same distance within cooldown should suppress`() {
        val obj = makeObject("person", cx = 0.5f)
        feedbackFilter.shouldAnnounce(obj, "2 to 3 steps ahead")          // first → true
        val second = feedbackFilter.shouldAnnounce(obj, "2 to 3 steps ahead") // within cooldown → false
        assertFalse(second)
    }

    @Test
    fun `filter - same object different distance should announce despite cooldown`() {
        val obj = makeObject("person", cx = 0.5f)
        feedbackFilter.shouldAnnounce(obj, "far ahead")           // first pass
        val changed = feedbackFilter.shouldAnnounce(obj, "very close") // distance escalated
        assertTrue(changed)
    }

    @Test
    fun `filter - different labels are tracked independently`() {
        val person = makeObject("person", cx = 0.5f)
        val chair  = makeObject("chair",  cx = 0.3f)

        feedbackFilter.shouldAnnounce(person, "1 step away")  // person: announced
        // chair hasn't been seen — should announce
        assertTrue(feedbackFilter.shouldAnnounce(chair, "far ahead"))
    }

    @Test
    fun `filter - reset clears all state`() {
        val obj = makeObject("person", cx = 0.5f)
        feedbackFilter.shouldAnnounce(obj, "1 step away")  // first
        feedbackFilter.reset()
        // After reset, should be treated as new
        assertTrue(feedbackFilter.shouldAnnounce(obj, "1 step away"))
    }

    // ── BuildAnnouncementUseCase ──────────────────────────────────────────

    private val buildAnnouncement = BuildAnnouncementUseCase(directionUseCase, distanceUseCase)

    @Test
    fun `announcement - very close person ahead includes caution`() {
        // Large bbox — very close + centered
        val obj = makeObject("person", cx = 0.5f, width = 0.6f, height = 0.6f)
        val result = buildAnnouncement.execute(obj)
        assertTrue("Expected 'person' in: $result", result.contains("person"))
        assertTrue("Expected 'ahead' in: $result", result.contains("ahead"))
        assertTrue("Expected 'very close' in: $result", result.contains("very close"))
        assertTrue("Expected 'careful' in: $result", result.contains("careful"))
    }

    @Test
    fun `announcement - nearby chair on left is correct`() {
        // 0.38*0.38=0.144 area = 1 step away
        val obj = makeObject("chair", cx = 0.2f, width = 0.38f, height = 0.38f)
        val result = buildAnnouncement.execute(obj)
        assertTrue("Expected 'chair' in: $result", result.contains("chair"))
        assertTrue("Expected 'on your left' in: $result", result.contains("on your left"))
        assertFalse("Expected no 'careful' in: $result", result.contains("careful"))
    }

    @Test
    fun `announcement - distant door ahead has no caution`() {
        // 0.05*0.1=0.005 area = far ahead
        val obj = makeObject("door", cx = 0.5f, width = 0.05f, height = 0.1f)
        val result = buildAnnouncement.execute(obj)
        assertTrue("Expected 'door' in: $result", result.contains("door"))
        assertFalse("Expected no 'careful' in: $result", result.contains("careful"))
    }

    @Test
    fun `announcement - car on right nearby`() {
        // 0.38*0.38 area = 1 step away
        val obj = makeObject("car", cx = 0.75f, width = 0.38f, height = 0.38f)
        val result = buildAnnouncement.execute(obj)
        assertTrue("Expected 'car' in: $result", result.contains("car"))
        assertTrue("Expected 'on your right' in: $result", result.contains("on your right"))
    }

    // ── AppMode ───────────────────────────────────────────────────────────

    @Test
    fun `mode cycle - NAVIGATE next is EXPLORE`() {
        assertEquals(AppMode.EXPLORE, AppMode.NAVIGATE.next())
    }

    @Test
    fun `mode cycle - EXPLORE next is SILENT`() {
        assertEquals(AppMode.SILENT, AppMode.EXPLORE.next())
    }

    @Test
    fun `mode cycle - SILENT next is ULTRA_LITE`() {
        assertEquals(AppMode.ULTRA_LITE, AppMode.SILENT.next())
    }

    @Test
    fun `mode cycle - ULTRA_LITE wraps back to NAVIGATE`() {
        assertEquals(AppMode.NAVIGATE, AppMode.ULTRA_LITE.next())
    }

    @Test
    fun `mode announcements are non-empty`() {
        AppMode.entries.forEach { mode ->
            assertTrue(
                "Mode ${mode.name} has empty announcement",
                mode.announcement().isNotEmpty()
            )
        }
    }

    // ── DetectedObject helpers ────────────────────────────────────────────

    @Test
    fun `centerX is midpoint of bounding box`() {
        val obj = DetectedObject(
            label       = "test",
            confidence  = 0.9f,
            boundingBox = RectF(0.2f, 0.2f, 0.8f, 0.8f)
        )
        assertEquals(0.5f, obj.centerX, 0.001f)
    }

    @Test
    fun `normalizedArea is width times height`() {
        val obj = DetectedObject(
            label       = "test",
            confidence  = 0.9f,
            boundingBox = RectF(0.0f, 0.0f, 0.5f, 0.4f)
        )
        // width=0.5, height=0.4 → area=0.2
        assertEquals(0.2f, obj.normalizedArea, 0.001f)
    }
}
