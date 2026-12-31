package com.example.llegadadelbebe.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.launch

/**
 * Modificador moderno de física táctil basado en [Modifier.Node] + `graphicsLayer`
 * (sin `Modifier.composed`).
 * Produce una micro-compresión elástica suave al presionar cualquier tarjeta o botón,
 * ejecutándose únicamente en la fase de dibujo para fluidez de 120Hz.
 */
fun Modifier.bouncyPress(
    pressedScale: Float = 0.96f,
    onClick: (() -> Unit)? = null
): Modifier = this then BouncyPressElement(pressedScale, onClick)

private data class BouncyPressElement(
    val pressedScale: Float,
    val onClick: (() -> Unit)?
) : ModifierNodeElement<BouncyPressNode>() {
    override fun create(): BouncyPressNode = BouncyPressNode(pressedScale, onClick)

    override fun update(node: BouncyPressNode) {
        node.pressedScale = pressedScale
        node.onClick = onClick
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "bouncyPress"
        properties["pressedScale"] = pressedScale
    }
}

private class BouncyPressNode(
    var pressedScale: Float,
    var onClick: (() -> Unit)?
) : DelegatingNode(), LayoutModifierNode {

    private val scaleAnim = Animatable(1f)

    private val springSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    private val pointerInputNode = delegate(
        SuspendingPointerInputModifierNode {
            if (onClick != null) {
                detectTapGestures(
                    onPress = {
                        coroutineScope.launch { scaleAnim.animateTo(pressedScale, springSpec) }
                        tryAwaitRelease()
                        coroutineScope.launch { scaleAnim.animateTo(1f, springSpec) }
                    },
                    onTap = { onClick?.invoke() }
                )
            } else {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val anyPressed = event.changes.any { it.pressed }
                        val target = if (anyPressed) pressedScale else 1f
                        if (scaleAnim.targetValue != target) {
                            coroutineScope.launch { scaleAnim.animateTo(target, springSpec) }
                        }
                    }
                }
            }
        }
    )

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val s = scaleAnim.value
                scaleX = s
                scaleY = s
            }
        }
    }
}
