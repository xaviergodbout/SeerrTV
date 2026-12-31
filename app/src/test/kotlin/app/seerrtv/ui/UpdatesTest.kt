package app.seerrtv.ui

import app.seerrtv.data.KeyValueStore
import app.seerrtv.data.Releases
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

class UpdatesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val server = MockWebServer()
    private val told = CopyOnWriteArrayList<String>()
    private val saved = HashMap<String, String?>()
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private var time = 0L

    private inner class FakeInstaller : Installer {
        override val folder: File get() = temporary.root
        override var allowed = true
        override var silent = true
        var asked = 0
        val installs = CopyOnWriteArrayList<Boolean>()
        var answer: InstallResult? = null
        override fun askPermission(): Boolean { asked++; return true }
        override fun install(apk: File, mayAsk: Boolean, onResult: (InstallResult) -> Unit) {
            assertEquals("apk", apk.readText())
            installs += mayAsk
            answer?.let(onResult)
        }
    }

    private val installer = FakeInstaller()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody(
                if (request.path == "/a.apk") "apk"
                else """{"tag_name":"v1.5.0","assets":[{"name":"a.apk","size":3,"browser_download_url":"${server.url("/a.apk")}"}]}""",
            )
        }
        server.start()
    }

    @After fun stop() {
        scope.cancel()
        server.shutdown()
    }

    private fun updates(version: String = "1.4.0") = Updates(
        object : KeyValueStore {
            override fun get(key: String) = saved[key]
            override fun set(key: String, value: String?) { saved[key] = value }
        },
        installer, Releases(server.url("/latest")), version, scope, { time }, 0,
    ) { told.add(it) }

    private fun until(what: () -> Boolean) = runBlocking { withTimeout(5000) { while (!what()) delay(5) } }
    private fun downloaded() = temporary.root.list()!!.toList() == listOf("SeerrTV-1.5.0.apk")

    @Test fun `without automatic updates it only tells, once a day`() {
        updates().shown()
        until { told.size == 1 }
        val again = updates().apply { shown() }
        until { again.status is UpdateStatus.Available }
        assertEquals(1, told.size)
        again.hidden(false)
        assertEquals(0, installer.installs.size)
        time += 24 * 60 * 60_000L
        again.shown()
        until { told.size == 2 }
    }

    @Test fun `an automatic update waits until the viewer has left`() {
        saved["updatesAutomatic"] = "on"
        val updates = updates().apply { shown() }
        until(::downloaded)
        assertEquals(0, installer.installs.size)
        updates.hidden(returning = true)
        assertEquals("not while they are only looking at a trailer elsewhere", 0, installer.installs.size)
        updates.hidden(returning = false)
        assertEquals(listOf(false), installer.installs.toList())
        assertTrue(told.isEmpty())
    }

    @Test fun `a version that Android wants to ask about is left to the viewer`() {
        saved["updatesAutomatic"] = "on"
        installer.answer = InstallResult.ASKS
        updates().apply { shown(); until(::downloaded); hidden(false) }
        val next = updates().apply { shown() }
        until { told.size == 1 }
        next.hidden(false)
        assertEquals(1, installer.installs.size)
    }

    @Test fun `an older Android is told about updates even when they are automatic`() {
        saved["updatesAutomatic"] = "on"
        installer.silent = false
        updates().apply { shown(); until { told.size == 1 }; hidden(false) }
        assertEquals(0, installer.installs.size)
    }

    @Test fun `updating by hand asks for permission first and goes on afterwards`() {
        installer.allowed = false
        val updates = updates().apply { check() }
        until { updates.status is UpdateStatus.Available }
        val update = (updates.status as UpdateStatus.Available).update
        updates.install(update)
        assertEquals(1, installer.asked)
        updates.shown()
        assertTrue((updates.status as UpdateStatus.Available).problem != null)

        updates.install(update)
        installer.allowed = true
        updates.shown()
        until { installer.installs.size == 1 }
        assertEquals(true, installer.installs.single())
        until { updates.status is UpdateStatus.Installing }
    }

    @Test fun `the new version says so once`() {
        updates("1.4.0")
        assertTrue(told.isEmpty())
        updates("1.5.0")
        updates("1.5.0")
        assertEquals(listOf("SeerrTV is now version 1.5.0"), told.toList())
    }
}
