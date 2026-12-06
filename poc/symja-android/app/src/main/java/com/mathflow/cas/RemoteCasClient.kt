package com.mathflow.cas

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.Process
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class CasCallHandle internal constructor(val id: Int, val result: CompletableFuture<CasResult>, val started: CompletableFuture<Unit>)

/** Async client with bounded admission, deadline enforcement and process-level restart on timeout/cancel. */
class RemoteCasClient(context: Context) : AutoCloseable {
    companion object { private const val MAX_PENDING = 4 }
    private data class Pending(val result: CompletableFuture<CasResult>, val started: CompletableFuture<Unit>)

    private val appContext = context.applicationContext
    private val handlerThread = HandlerThread("mathflow-cas-client").apply { start() }
    private val pending = ConcurrentHashMap<Int, Pending>()
    private val sequence = AtomicInteger(1)
    private val admitted = AtomicInteger()
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mathflow-cas-deadlines").apply { isDaemon = true } }
    @Volatile private var remote: Messenger? = null
    @Volatile private var servicePid: Int = 0
    @Volatile private var ready = CountDownLatch(1)
    @Volatile private var closed = false
    private val replyMessenger = Messenger(Handler(handlerThread.looper, ::onMessage))

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            remote = Messenger(binder)
            requestStatus()
        }
        override fun onServiceDisconnected(name: ComponentName) {
            remote = null
            servicePid = 0
            ready = CountDownLatch(1)
            failPending("CAS worker restarted")
        }
        override fun onBindingDied(name: ComponentName) { onServiceDisconnected(name); if (!closed) bind() }
        override fun onNullBinding(name: ComponentName) { onServiceDisconnected(name) }
    }

    init { bind() }

    private fun bind() {
        if (!closed) appContext.bindService(Intent(appContext, CasRemoteService::class.java), connection, Context.BIND_AUTO_CREATE)
    }

    fun awaitReady(timeoutMillis: Long = 10_000): Boolean {
        if (servicePid > 0) return true
        return ready.await(timeoutMillis, TimeUnit.MILLISECONDS) && servicePid > 0
    }

    fun workerPid(): Int = servicePid

    fun submit(request: CasRequest, timeoutMillis: Long = 2_000): CasCallHandle {
        val id = sequence.getAndIncrement()
        val result = CompletableFuture<CasResult>()
        val started = CompletableFuture<Unit>()
        val handle = CasCallHandle(id, result, started)
        if (timeoutMillis !in 1..30_000) {
            result.complete(CasResult.ComplexityLimit("CAS timeout must be 1..30000 ms")); return handle
        }
        if (admitted.incrementAndGet() > MAX_PENDING) {
            admitted.decrementAndGet(); result.complete(CasResult.Busy); return handle
        }
        if (!awaitReady(10_000)) {
            admitted.decrementAndGet(); result.complete(CasResult.Failure("CAS worker is unavailable")); return handle
        }
        pending[id] = Pending(result, started)
        val message = Message.obtain(null, CasRemoteService.MSG_EXECUTE, id, 0).apply { data = CasWireCodec.encode(request); replyTo = replyMessenger }
        try { remote?.send(message) ?: throw RemoteException("CAS worker is disconnected") }
        catch (_: RemoteException) { pending.remove(id); admitted.decrementAndGet(); result.complete(CasResult.Failure("CAS worker is unavailable")); return handle }

        scheduler.schedule({
            val entry = pending.remove(id)
            if (entry != null) {
                admitted.decrementAndGet()
                if (entry.result.complete(CasResult.Timeout(timeoutMillis))) killWorker()
            }
        }, timeoutMillis, TimeUnit.MILLISECONDS)
        result.whenComplete { _, _ -> if (result.isCancelled) cancel(handle) }
        return handle
    }

    fun submitDebugBlockForTest(millis: Long, timeoutMillis: Long): CasCallHandle {
        val id = sequence.getAndIncrement()
        val result = CompletableFuture<CasResult>()
        val started = CompletableFuture<Unit>()
        val handle = CasCallHandle(id, result, started)
        if (admitted.incrementAndGet() > MAX_PENDING) { admitted.decrementAndGet(); result.complete(CasResult.Busy); return handle }
        if (!awaitReady(10_000)) { admitted.decrementAndGet(); result.complete(CasResult.Failure("CAS worker is unavailable")); return handle }
        pending[id] = Pending(result, started)
        try {
            val message = Message.obtain(null, CasRemoteService.MSG_TEST_BLOCK, id, 0).apply {
                data = Bundle().apply { putLong("millis", millis) }; replyTo = replyMessenger
            }
            remote?.send(message) ?: throw RemoteException("disconnected")
        } catch (_: RemoteException) { pending.remove(id); admitted.decrementAndGet(); result.complete(CasResult.Failure("CAS worker is unavailable")); return handle }
        scheduler.schedule({
            val entry = pending.remove(id)
            if (entry != null) { admitted.decrementAndGet(); if (entry.result.complete(CasResult.Timeout(timeoutMillis))) killWorker() }
        }, timeoutMillis, TimeUnit.MILLISECONDS)
        return handle
    }

    fun cancel(handle: CasCallHandle): Boolean {
        val item = pending.remove(handle.id) ?: return false
        admitted.decrementAndGet()
        item.started.completeExceptionally(java.util.concurrent.CancellationException("Cancelled"))
        item.result.complete(CasResult.Cancelled)
        killWorker()
        return true
    }

    private fun requestStatus() {
        val service = remote ?: return
        runCatching { service.send(Message.obtain(null, CasRemoteService.MSG_STATUS, 0, 0).apply { replyTo = replyMessenger }) }
    }

    private fun onMessage(message: Message): Boolean {
        when (message.what) {
            CasRemoteService.MSG_STATUS_RESULT -> {
                servicePid = message.data.getInt("pid")
                ready.countDown()
            }
            CasRemoteService.MSG_ACCEPTED -> pending[message.arg1]?.started?.complete(Unit)
            CasRemoteService.MSG_RESULT -> {
                val entry = pending.remove(message.arg1)
                if (entry != null) {
                    admitted.decrementAndGet()
                    entry.started.complete(Unit)
                    entry.result.complete(CasWireCodec.decodeResult(message.data))
                }
            }
        }
        return true
    }

    private fun killWorker() {
        val pid = servicePid
        if (pid > 0 && pid != Process.myPid()) Process.killProcess(pid)
        servicePid = 0
        remote = null
        ready = CountDownLatch(1)
        failPending("CAS worker was restarted after a cancelled or timed-out operation")
    }

    private fun failPending(reason: String) {
        val values = pending.values.toList()
        pending.clear()
        admitted.set(0)
        values.forEach { it.started.completeExceptionally(IllegalStateException(reason)); it.result.complete(CasResult.Failure(reason)) }
    }

    override fun close() {
        if (closed) return
        closed = true
        failPending("CAS client closed")
        runCatching { appContext.unbindService(connection) }
        scheduler.shutdownNow()
        handlerThread.quitSafely()
    }
}
