package com.arbos.pip

/** Invalidates callbacks before a recognizer is stopped or destroyed. No transcript is retained here. */
internal class CaptureGate {
  private var generation = 0L
  private var accepting = false
  fun begin(): Long { generation++; accepting = true; return generation }
  fun accepts(token: Long) = accepting && token == generation
  fun close() { accepting = false; generation++ }
}
