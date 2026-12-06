package com.example.velashelf.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.velashelf.remote.HomeTakeover

/**
 * Wraps "turn on the Accessibility service": the first time, it explains what the service does and
 * asks the viewer to agree (Google Play's rule for services that aren't accessibility tools), and
 * only then runs [onAgreed]. Afterwards it runs [onAgreed] straight away. Call the returned function
 * where the service would be turned on; this composable shows the explanation when it's needed.
 */
@Composable
fun rememberAccessibilityConsent(onAgreed: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val action by rememberUpdatedState(onAgreed)
    var asking by remember { mutableStateOf(false) }
    if (asking) {
        val agree = remember { FocusRequester() }
        LaunchedEffect(Unit) { agree.requestFocusSafely() }
        GlassDialog("About Accessibility", { asking = false }, HomeTakeover.DISCLOSURE, width = 680) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassButton("Agree", onClick = {
                    HomeTakeover.acceptDisclosure(context)
                    asking = false
                    action()
                }, modifier = Modifier.focusRequester(agree))
                GlassButton("Not Now", onClick = { asking = false })
            }
        }
    }
    return remember {
        { if (HomeTakeover.disclosureAccepted(context)) action() else asking = true }
    }
}
