package com.example.mikasa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.mikasa.R
import com.example.mikasa.ui.CallPhase
import com.example.mikasa.ui.MikasaUiState
import com.example.mikasa.ui.theme.MikasaAccent
import com.example.mikasa.ui.theme.MikasaAccentFg
import com.example.mikasa.ui.theme.MikasaBg
import com.example.mikasa.ui.theme.MikasaFg
import com.example.mikasa.ui.theme.MikasaMuted
import com.example.mikasa.ui.theme.MikasaSubtle

@Composable
fun CallScreen(
    state: MikasaUiState,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
) {
    BackHandler(onBack = onEndCall)

    val phase = when {
        state.callMuted -> CallPhase.MUTED
        state.busy || state.callPhase == CallPhase.THINKING -> CallPhase.THINKING
        else -> state.callPhase
    }
    val animating = !state.callMuted && (phase == CallPhase.LISTENING || phase == CallPhase.SPEAKING)
    val lastReply = state.messages.lastOrNull { it.role == "assistant" }?.text

    val transition = rememberInfiniteTransition(label = "call_wave")
    val bars = listOf(
        transition.animateFloat(
            initialValue = 0.35f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse),
            label = "b1",
        ),
        transition.animateFloat(
            initialValue = 0.55f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(420, delayMillis = 80, easing = LinearEasing), RepeatMode.Reverse),
            label = "b2",
        ),
        transition.animateFloat(
            initialValue = 0.4f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(380, delayMillis = 160, easing = LinearEasing), RepeatMode.Reverse),
            label = "b3",
        ),
        transition.animateFloat(
            initialValue = 0.6f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(460, delayMillis = 80, easing = LinearEasing), RepeatMode.Reverse),
            label = "b4",
        ),
        transition.animateFloat(
            initialValue = 0.35f, targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse),
            label = "b5",
        ),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MikasaBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Live call", style = MaterialTheme.typography.bodyMedium, color = MikasaMuted)
            Text(phase.label, style = MaterialTheme.typography.bodyMedium, color = MikasaMuted)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_mikasa_mark),
                contentDescription = "Mikasa emblem",
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(20.dp)),
            )
            Spacer(modifier = Modifier.height(32.dp))
            Row(
                modifier = Modifier.height(48.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                val baseHeights = listOf(28.dp, 36.dp, 46.dp, 36.dp, 28.dp)
                baseHeights.forEachIndexed { index, maxH ->
                    val frac = if (animating) bars[index].value else 0.4f
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(maxH * frac)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (animating) MikasaFg else MikasaMuted),
                    )
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = state.callLine,
                style = MaterialTheme.typography.titleMedium,
                color = MikasaFg,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 300.dp),
            )
            if (!lastReply.isNullOrBlank() && phase != CallPhase.LISTENING && lastReply != state.callLine) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = lastReply,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MikasaMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 300.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onToggleMute,
                modifier = Modifier.testTag("mute_call_button"),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MikasaSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.callMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = if (state.callMuted) "Unmute" else "Mute",
                        tint = MikasaFg,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MikasaAccent,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onEndCall)
                    .testTag("end_call_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CallEnd,
                        contentDescription = null,
                        tint = MikasaAccentFg,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "End",
                        style = MaterialTheme.typography.labelLarge,
                        color = MikasaAccentFg,
                    )
                }
            }
        }
    }
}
