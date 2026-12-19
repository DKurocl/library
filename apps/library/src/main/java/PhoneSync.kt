package ua.olex.library

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import ua.olex.library.core.FolderCovers
import ua.olex.library.core.Library
import ua.olex.library.core.Pairing
import ua.olex.library.core.PairingOffer
import ua.olex.library.core.PinnedLink
import ua.olex.library.core.SyncClient
import ua.olex.library.core.SyncRefused
import ua.olex.library.core.androidDriver

/** The phone's record, one per process: the screens and the background sync use the same one. */
internal object PhoneRecord {
    @Volatile private var record: LazyRecord? = null

    fun get(context: Context): LazyRecord = record ?: synchronized(this) {
        record ?: LazyRecord { Library(androidDriver(context), device(context)) }.also { record = it }
    }

    /** This phone's id in the change log, made once. */
    fun device(context: Context): String {
        val prefs = context.getSharedPreferences("record", Context.MODE_PRIVATE)
        return prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("device", it) } }
    }
}

/**
 * The phone's side of sync with the PC (SPEC.md section 2): pairing from a scanned code, a sync when the app starts,
 * a few seconds after an edit, and every 15 minutes on Wi-Fi through JobScheduler. When the PC's address changed the
 * phone finds it again by its name on the home network. Work runs on its own thread, one sync at a time.
 */
internal class PhoneSync(private val context: Context, private val changed: () -> Unit = {}) {
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val device = PhoneRecord.device(context)
    private val client = SyncClient(device, phoneName(context), PhoneRecord.get(context), FolderCovers(File(context.filesDir, "covers")))

    var pairing by mutableStateOf(Pairing.decode(prefs.getString(KEY, null)))
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf(prefs.getString(STATUS, null))
        private set
    /** Whether the last sync reached the PC. */
    private var reached = false

    /** Pairs with the PC whose code was scanned, then syncs at once. */
    fun pair(code: String?, done: (String) -> Unit) {
        val offer = code?.let(PairingOffer::decode) ?: return done("That is not a Library pairing code")
        work {
            val result = runCatching { client.pair(offer, PinnedLink(offer.hosts, offer.port, offer.fingerprint)) }
            result.onSuccess { save(it); schedule(context) }
            done(result.fold({ "Paired with ${it.name}" }, ::explain))
            if (result.isSuccess) runSync()
        }
    }

    /** Syncs now in the background when paired; [done] gets what happened. */
    fun syncNow(done: (String) -> Unit = {}) {
        if (pairing == null) return
        work { runSync()?.let(done) }
    }

    /** Syncs on the calling thread (the background job). */
    fun syncBlocking(): Boolean = synchronized(lock) { runSync(); pairing == null || reached }

    fun unpair(done: (String) -> Unit) {
        val p = pairing ?: return
        work {
            runCatching { client.unpair(p, PinnedLink(p.hosts, p.port, p.fingerprint)) }
            forget()
            done("Unpaired ${p.name}")
        }
    }

    private fun work(block: () -> Unit) {
        thread(name = "sync") { synchronized(lock) { busy = true; try { block() } finally { busy = false } } }
    }

    /** One sync with the PC; returns the words for the result, or null when not paired. */
    private fun runSync(): String? {
        val p = pairing ?: return null
        reached = false
        val message = try {
            val (next, result) = try {
                client.sync(p, PinnedLink(p.hosts, p.port, p.fingerprint), System.currentTimeMillis())
            } catch (e: IOException) {
                // The PC may have a new address: look for it by name on the Wi-Fi and try once more.
                val found = find(p.device) ?: throw e
                val moved = p.copy(hosts = found.first, port = found.second)
                client.sync(moved, PinnedLink(moved.hosts, moved.port, moved.fingerprint), System.currentTimeMillis())
            }
            save(next)
            reached = true
            if (result.received > 0 || result.coversIn > 0) changed()
            "Synced with ${p.name}"
        } catch (e: SyncRefused) {
            if (e.status == 401) { forget(); "${p.name} unpaired this phone" } else explain(e)
        } catch (e: Exception) {
            explain(e)
        }
        status = message
        prefs.edit { putString(STATUS, message) }
        return message
    }

    private fun explain(e: Throwable): String = when (e) {
        is SyncRefused -> e.message ?: "The PC refused"
        is SecurityException -> "Allow Library to find devices on your Wi-Fi"
        is IOException -> "Could not reach ${pairing?.name ?: "the PC"} on this Wi-Fi"
        else -> "Sync failed"
    }

    private fun save(p: Pairing) {
        pairing = p
        prefs.edit { putString(KEY, p.encode()) }
    }

    private fun forget() {
        pairing = null
        prefs.edit { remove(KEY); remove(STATUS) }
        status = null
        context.getSystemService(JobScheduler::class.java).cancel(JOB)
    }

    /** The PC's addresses and port from its mDNS name (`Library-<first 8 of its id>`), or null within 6 seconds. */
    private fun find(pcDevice: String): Pair<List<String>, Int>? {
        val nsd = context.getSystemService(NsdManager::class.java)
        val executor = Executors.newSingleThreadExecutor()
        val latch = CountDownLatch(1)
        var found: Pair<List<String>, Int>? = null
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = latch.countDown()
            override fun onServiceUpdated(info: NsdServiceInfo) {
                val hosts = info.hostAddresses.mapNotNull { it.hostAddress }
                if (hosts.isNotEmpty()) { found = hosts to info.port; latch.countDown() }
            }
            override fun onServiceLost() {}
            override fun onServiceInfoCallbackUnregistered() {}
        }
        var watching = false
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = latch.countDown()
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceName != "Library-" + pcDevice.take(8) || watching) return
                watching = true
                nsd.registerServiceInfoCallback(service, executor, callback)
            }
        }
        return try {
            nsd.discoverServices(SERVICE, NsdManager.PROTOCOL_DNS_SD, listener)
            latch.await(6, TimeUnit.SECONDS)
            found
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
            if (watching) runCatching { nsd.unregisterServiceInfoCallback(callback) }
            executor.shutdown()
        }
    }

    companion object {
        private const val KEY = "pairing"
        private const val STATUS = "status"
        private const val SERVICE = "_library._tcp"
        const val JOB = 1
        private val lock = Any()

        /** Every 15 minutes on an unmetered network (home Wi-Fi), kept across restarts, while paired. */
        fun schedule(context: Context) {
            val job = JobInfo.Builder(JOB, ComponentName(context, SyncJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setPeriodic(TimeUnit.MINUTES.toMillis(15))
                .setPersisted(true)
                .build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }

        private fun phoneName(context: Context): String =
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL
    }
}

/** The 15-minute sync on Wi-Fi. Runs on its own thread and reschedules itself when the PC could not be reached. */
class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "sync-job") {
            val ok = runCatching { PhoneSync(applicationContext).syncBlocking() }.getOrDefault(false)
            jobFinished(params, !ok)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
