package com.mathflow.cas

import android.app.Service
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** All CAS state runs in :casworker; destroying this process is the hard cancellation boundary. */
class CasRemoteService : Service() {
    companion object {
        private const val MAX_PENDING = 4
        const val MSG_STATUS = 1
        const val MSG_STATUS_RESULT = 2
        const val MSG_EXECUTE = 3
        const val MSG_RESULT = 4
        const val MSG_ACCEPTED = 5
        const val MSG_TEST_BLOCK = 6
    }

    private val pending = AtomicInteger()
    private val evaluatorLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) { SymjaCasBackend() }
    private val evaluator get() = evaluatorLazy.value
    private val executor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(3), { task ->
        Thread(task, "mathflow-cas-worker").apply { isDaemon = true }
    })
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg -> handle(msg); true })

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    private fun handle(message: Message) {
        val reply = message.replyTo ?: return
        when (message.what) {
            MSG_STATUS -> send(reply, MSG_STATUS_RESULT, message.arg1, Bundle().apply {
                putInt("pid", Process.myPid())
                putBoolean("initialized", if (isInitialized()) evaluator.status().initialized else false)
                putString("backend", "Symja 3.2.0")
            })
            MSG_EXECUTE -> {
                // Handler Message instances are recycled after handle() returns. Capture primitives
                // before enqueueing work; reading message.arg1 from the worker can yield 0/reused data.
                val requestId = message.arg1
                if (!accept(reply, requestId)) return
                val request = try { CasWireCodec.decode(requireNotNull(message.data)) } catch (e: Exception) {
                    pending.decrementAndGet(); send(reply, MSG_RESULT, requestId, CasWireCodec.encode(CasResult.Failure("Invalid typed CAS request"))); return
                }
                executor.execute {
                    val result = try { evaluator.execute(request) } catch (e: Exception) {
                        Log.e("MathFlowCAS", "Remote CAS worker failure", e)
                        CasResult.Failure("CAS operation failed")
                    }
                    pending.decrementAndGet()
                    send(reply, MSG_RESULT, requestId, CasWireCodec.encode(result))
                }
            }
            MSG_TEST_BLOCK -> {
                if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) { send(reply, MSG_RESULT, message.arg1, CasWireCodec.encode(CasResult.Unsupported("Test operation disabled"))); return }
                val requestId = message.arg1
                if (!accept(reply, requestId)) return
                val millis = message.data.getLong("millis").coerceIn(1, 30_000)
                executor.execute {
                    send(reply, MSG_ACCEPTED, requestId, Bundle())
                    try { Thread.sleep(millis) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
                    pending.decrementAndGet()
                    send(reply, MSG_RESULT, requestId, CasWireCodec.encode(CasResult.Success("test-delay", CasOperation.SIMPLIFY, millis)))
                }
            }
        }
    }

    private fun isInitialized(): Boolean = evaluatorLazy.isInitialized()

    private fun accept(reply: Messenger, requestId: Int): Boolean {
        val count = pending.incrementAndGet()
        if (count > MAX_PENDING) {
            pending.decrementAndGet()
            send(reply, MSG_RESULT, requestId, CasWireCodec.encode(CasResult.Busy))
            return false
        }
        send(reply, MSG_ACCEPTED, requestId, Bundle())
        return true
    }

    private fun send(reply: Messenger, what: Int, id: Int, data: Bundle) {
        runCatching { Message.obtain(null, what, id, 0).apply { this.data = data; reply.send(this) } }
            .onFailure { Log.e("MathFlowCAS", "Reply failed id=$id what=$what", it) }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
