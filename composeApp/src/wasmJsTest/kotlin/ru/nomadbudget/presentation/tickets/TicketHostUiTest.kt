package ru.nomadbudget.presentation.tickets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.nomadbudget.domain.repository.KeyValueStore
import ru.nomadbudget.domain.repository.Ticket
import ru.nomadbudget.domain.repository.TicketDraft
import ru.nomadbudget.domain.repository.TicketRepository
import ru.nomadbudget.presentation.format.AmountMask
import ru.nomadbudget.presentation.format.CaptureMask
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import ru.nomadbudget.presentation.theme.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TicketHostUiTest {

    private class FakeTickets : TicketRepository {
        val drafts = mutableListOf<TicketDraft>()
        override suspend fun create(draft: TicketDraft): Long {
            drafts += draft
            return 42
        }
        override suspend fun mine() = emptyList<Ticket>()
    }

    private class HangingTickets : TicketRepository {
        override suspend fun create(draft: TicketDraft): Long = suspendCancellableCoroutine { }
        override suspend fun mine() = emptyList<Ticket>()
    }

    private class MemoryStore : KeyValueStore {
        private val map = mutableMapOf<String, String>()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
        override fun keys(prefix: String) = map.keys.filter { it.startsWith(prefix) }
        override fun clear() = map.clear()
    }

    private val seenMask = mutableListOf<Boolean>()
    private val seenCapture = mutableListOf<Boolean>()

    @kotlin.test.BeforeTest
    fun resetMasks() {
        AmountMask.hidden = false
        CaptureMask.active = false
    }

    private fun host(tickets: TicketRepository, enabled: Boolean = true): @androidx.compose.runtime.Composable () -> Unit = {
        AppTheme {
            TicketHost(
                screen = "Month",
                repository = tickets,
                store = MemoryStore(),
                launcher = TicketLauncher(),
                enabled = enabled,
                buttonPadding = PaddingValues(),
            ) {
                Box(Modifier.fillMaxSize().background(Color(0xFF3366CC))) {
                    seenMask += AmountMask.hidden
                    seenCapture += CaptureMask.active
                    Text(if (AmountMask.hidden) "•••" else "12 345")
                }
            }
        }
    }

    @Test
    fun markedTicketIsSentWithScreenshotMarkAndScreenAndAmountsHiddenOnlyWhileCapturing() = runComposeUiTest {
        AmountMask.hidden = false
        val tickets = FakeTickets()
        setContent(host(tickets))
        onNodeWithTag(TicketTags.BUTTON).performClick()
        waitForIdle()
        seenMask.clear()
        seenCapture.clear()
        onNodeWithTag(TicketTags.MARK_LAYER).performTouchInput { click(Offset(width * 0.25f, height * 0.5f)) }
        waitForIdle()
        assertTrue(seenMask.contains(true), "суммы не скрывались на время снимка")
        assertFalse(AmountMask.hidden, "скрытие сумм осталось после снимка")
        assertTrue(seenCapture.contains(true), "поля сумм не маскировались на время снимка")
        assertFalse(CaptureMask.active, "маска полей осталась после снимка")
        onNodeWithTag(TicketTags.SEND).assertIsNotEnabled()
        onNodeWithTag(TicketTags.BODY).performTextInput("Не сходится остаток")
        onNodeWithTag(TicketTags.SEND).performClick()
        waitForIdle()
        val draft = tickets.drafts.single()
        assertEquals("Не сходится остаток", draft.body)
        assertEquals("Month", draft.screen)
        assertEquals(0.25f, draft.markX!!, 0.02f)
        assertEquals(0.5f, draft.markY!!, 0.02f)
        assertEquals("Month", draft.tech["screen"])
        val png = assertNotNull(draft.screenshotPng)
        assertTrue(png.size > 8 && png[1] == 'P'.code.toByte() && png[2] == 'N'.code.toByte(), "скриншот не PNG")
        onNodeWithTag(TicketTags.RESULT).assertExists()
    }

    @Test
    fun ticketWithoutMarkAndWithoutScreenshot() = runComposeUiTest {
        val tickets = FakeTickets()
        setContent(host(tickets))
        onNodeWithTag(TicketTags.BUTTON).performClick()
        waitForIdle()
        onNodeWithTag(TicketTags.NO_MARK).performClick()
        waitForIdle()
        onNodeWithTag(TicketTags.ATTACH).performClick()
        onNodeWithTag(TicketTags.BODY).performTextInput("Идея")
        onNodeWithTag(TicketTags.SEND).performClick()
        waitForIdle()
        val draft = tickets.drafts.single()
        assertNull(draft.markX)
        assertNull(draft.screenshotPng)
    }

    @Test
    fun disabledHostHasNoButton() = runComposeUiTest {
        setContent(host(FakeTickets(), enabled = false))
        waitForIdle()
        onNodeWithTag(TicketTags.BUTTON).assertDoesNotExist()
    }

    @Test
    fun sendingCanBeStoppedWithoutLosingTheText() = runComposeUiTest {
        val tickets = HangingTickets()
        setContent(host(tickets))
        onNodeWithTag(TicketTags.BUTTON).performClick()
        waitForIdle()
        onNodeWithTag(TicketTags.NO_MARK).performClick()
        waitForIdle()
        onNodeWithTag(TicketTags.BODY).performTextInput("Отправка висит")
        onNodeWithTag(TicketTags.SEND).performClick()
        waitForIdle()
        onNodeWithTag(TicketTags.RESULT).assertDoesNotExist()
        onNodeWithTag(TicketTags.CANCEL).performClick()
        waitForIdle()
        onNodeWithTag(TicketTags.BODY).assertTextContains("Отправка висит")
        onNodeWithTag(TicketTags.SEND).assertIsEnabled()
        onNodeWithTag(TicketTags.CANCEL).performClick()
        waitForIdle()
        onNodeWithTag(TicketTags.SEND).assertDoesNotExist()
        onNodeWithTag(TicketTags.BUTTON).assertExists()
    }

    @Test
    fun screenshotHoldsTheAppFrameAndIsNotBlank() = runComposeUiTest {
        val tickets = FakeTickets()
        setContent(host(tickets))
        onNodeWithTag(TicketTags.BUTTON).performClick()
        waitForIdle()
        onNodeWithTag(TicketTags.MARK_LAYER).performTouchInput { click(Offset(width * 0.25f, height * 0.5f)) }
        waitForIdle()
        onNodeWithTag(TicketTags.BODY).performTextInput("Пустой кадр")
        onNodeWithTag(TicketTags.SEND).performClick()
        waitForIdle()
        val png = assertNotNull(tickets.drafts.single().screenshotPng)
        val bitmap = Bitmap.makeFromImage(Image.makeFromEncoded(png))
        val pixel = bitmap.getColor(bitmap.width / 2, bitmap.height - 4)
        val expected = 0xFF3366CC.toInt()
        assertEquals(red(expected), red(pixel), "кадр пустой: внизу снимка не фон приложения")
        assertEquals(green(expected), green(pixel), "кадр пустой: внизу снимка не фон приложения")
        assertEquals(blue(expected), blue(pixel), "кадр пустой: внизу снимка не фон приложения")
    }

    private fun red(color: Int) = (color shr 16) and 0xFF
    private fun green(color: Int) = (color shr 8) and 0xFF
    private fun blue(color: Int) = color and 0xFF
}
