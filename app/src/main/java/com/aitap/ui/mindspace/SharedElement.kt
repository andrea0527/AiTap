package com.aitap.ui.mindspace

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * Helper per transizioni shared-element / container transform tra card
 * e schermata di dettaglio nel Mind Space.
 */
@Composable
fun SharedElementTransition(
    isExpanded: Boolean,
    sharedElementState: SharedElementState,
    content: @Composable () -> Unit
) {
    if (isExpanded) {
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .animateContentSize()
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    content()
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

class SharedElementState {
    var isExpanded: Boolean by mutableStateOf(false)
}
