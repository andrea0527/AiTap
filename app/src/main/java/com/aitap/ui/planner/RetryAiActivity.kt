package com.aitap.ui.planner

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.aitap.di.AppContainer
import com.aitap.domain.model.PillolaState
import com.aitap.services.accessibility.AuroraEdgeGlow
import com.aitap.services.doubletap.PendingRetryStore
import com.aitap.ui.theme.AitapTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Activity traslucida leggera usata quando l'utente preme "Riprova" su una
 * notifica AI mentre è attivo Gemini Nano (AICore richiede l'app in primo
 * piano per evitare l'errore 30 BACKGROUND_USE_BLOCKED).
 */
class RetryAiActivity : ComponentActivity() {

    companion object {
        const val EXTRA_RETRY_ID = "extra_retry_id"
        const val EXTRA_USER_HINT = "extra_user_hint"
    }

    private var job: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)

        val retryId = intent.getStringExtra(EXTRA_RETRY_ID)
        val userHint = intent.getStringExtra(EXTRA_USER_HINT)
        val payload = retryId?.let { PendingRetryStore.take(it) }

        if (payload == null) {
            finish()
            disableTransitions()
            return
        }

        setContent {
            AitapTheme {
                RetryOverlay(
                    hint = userHint,
                    onClose = {
                        job?.cancel()
                        finish()
                        disableTransitions()
                    }
                )
            }
        }

        job = lifecycleScope.launch {
            try {
                AppContainer.doubleTapController.runRetryAndWait(
                    payload = payload,
                    userHint = userHint,
                    openMultiSelectIfForeground = true
                )
            } finally {
                if (!isFinishing && !isDestroyed) {
                    finish()
                    disableTransitions()
                }
            }
        }
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private fun disableTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

@Composable
private fun RetryOverlay(
    hint: String?,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.10f))
    ) {
        AuroraEdgeGlow(
            state = PillolaState.Analisi,
            modifier = Modifier.fillMaxSize()
        )
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color(0xCC121218),
            tonalElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color(0xFF00E5FF)
                )
                Text(
                    text = if (!hint.isNullOrBlank()) "Rianalisi: ${hint.take(28)}…" else "Rianalisi AI in corso…",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                TextButton(onClick = onClose) {
                    Text("Chiudi", color = Color(0xFFCFD8DC), fontSize = 13.sp)
                }
            }
        }
    }
}
