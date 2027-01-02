package life.os.mobile.assist

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import life.os.mobile.MainActivity

/** System assistant settings entry. Opens the in-app Digital Assistant screen. */
class AssistantSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, "digital-assistant")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        finish()
    }
}
