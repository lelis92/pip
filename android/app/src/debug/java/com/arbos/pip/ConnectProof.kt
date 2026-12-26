package com.arbos.pip

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Debug builds only: runs one phone request through the same Hands path an agent or Just Pip uses, so the
 * Connections cards can be seen on an emulator against tools/fake_google.py. Shows the answer as Pip's line.
 *   adb shell am start -n com.arbos.pip/.ConnectProof --es act '{"act":"mail","do":"send","to":"sam@example.org","subject":"Friday","body":"Yes!"}'
 */
class ConnectProof : ComponentActivity() {
  override fun onCreate(b: Bundle?) { super.onCreate(b)
    val body = intent.getStringExtra("act")?.let(::JSONObject)
    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); finish()
    if (body != null) Brain.scope.launch { val d = Hands.local(body); Brain.jot((if (d.ok) "" else "Not done: ") + d.text.take(600)) } }
}
