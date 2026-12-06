package com.mathflow.cas

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PocActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var client: RemoteCasClient
    private lateinit var output: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        output = TextView(this).apply { text = "Connecting to isolated CAS worker…"; textSize = 20f }
        setContentView(output)
        client = RemoteCasClient(applicationContext)
        worker.execute {
            val result = if (client.awaitReady(10_000)) {
                client.submit(CasRequestParser.simplify("x+x"), 5_000).result.get(6, TimeUnit.SECONDS)
            } else CasResult.Failure("CAS worker did not start")
            runOnUiThread { output.text = "Symja POC: $result" }
        }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        if (::client.isInitialized) client.close()
        super.onDestroy()
    }
}
