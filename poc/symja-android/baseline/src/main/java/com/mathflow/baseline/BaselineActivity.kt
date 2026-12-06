package com.mathflow.baseline
import android.app.Activity
import android.os.Bundle
import android.widget.TextView
class BaselineActivity : Activity() { override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContentView(TextView(this).apply { text = "MathFlow POC baseline" }) } }
