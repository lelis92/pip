package com.arbos.pip

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/** The switch under Accessibility that lets him use other apps. Everything it does lives in [Screen]; a Google Play build leaves this file out. */
class Fingers : AccessibilityService() {
  override fun onServiceConnected() { Screen.attach(this) }
  override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
  override fun onInterrupt() {}
  override fun onUnbind(i: Intent?): Boolean { Screen.detach(this); return super.onUnbind(i) }
  override fun onDestroy() { Screen.detach(this); super.onDestroy() }
}
