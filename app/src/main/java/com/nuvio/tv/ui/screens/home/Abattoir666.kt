package com.nuvio.tv.ui.screens.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier

/**
 * 12/12 (allègement) : l'ancien abattoir vivant (sang, néon, corps pendu) n'existait plus que dans le code.
 * Il ne reste que le calque de l'entrée (le cimetière, image fixe).
 */
/** À poser juste au-dessus de l'image de fond (Crop, aligné en haut à droite). */
@Composable
fun Abattoir666Layer(visible: Boolean, modifier: Modifier = Modifier, fade: () -> Float = { 1f }) {
    val opening = Door666.opening || Morgue666.opening
    // la porte : le néon meurt d'abord (1,2 s dans le noir), puis le cimetière apparaît
    val alpha by animateFloatAsState(
        targetValue = if (visible && !opening) 1f else 0f,
        animationSpec = if (opening) {
            tween(durationMillis = DOOR_FADE_MS_666 - 1_200, delayMillis = 1_200, easing = LinearEasing)
        } else {
            tween(durationMillis = 400, easing = LinearEasing)
        },
        label = "abattoir666"
    )
    // 23/11 : le son de l'Abattoir ne joue plus ici en boucle : une fois, à l'ouverture des portes du cinéma
    if (alpha <= 0f) return
    // 04/12 (David) : plus d'Abattoir : l'entrée est le cimetière de l'écran de veille (lune + neige)
    Entree666Layer(modifier, alpha = alpha * fade().coerceIn(0f, 1f))
    // 18/12 (David) : la cendre grise qui tombe, façon Silent Hill
    Cendres666Layer(modifier, alpha = alpha * fade().coerceIn(0f, 1f))
}
