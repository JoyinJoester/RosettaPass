package takagi.ru.rosettapass.ui.components

import android.graphics.Matrix
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType

/**
 * Custom Compose [Shape] driven by [androidx.graphics.shapes.Morph] between two normalized
 * Material 3 Expressive [RoundedPolygon]s. Scales cleanly to the composable's bounds and
 * supports smooth rotation during shape transitions.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
    private val rotationDegrees: Float = 0f
) : Shape {
    private val matrix = Matrix()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = morph.toPath(progress = progress.coerceIn(0f, 1f))
        matrix.reset()
        matrix.setScale(size.width, size.height)
        if (rotationDegrees != 0f) {
            matrix.postRotate(rotationDegrees, size.width / 2f, size.height / 2f)
        }
        val transformed = path.asAndroidPath().apply { transform(matrix) }.asComposePath()
        return Outline.Generic(transformed)
    }
}

/**
 * Morphing polygon container that smoothly interpolates between [restingShape] and [activeShape]
 * using Material 3 Expressive spring physics (`MotionScheme.expressive()`).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphingShapeContainer(
    restingShape: RoundedPolygon,
    activeShape: RoundedPolygon,
    active: Boolean,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    activeRotationDegrees: Float = 24f,
    content: @Composable BoxScope.() -> Unit
) {
    val morph = remember(restingShape, activeShape) { Morph(restingShape, activeShape) }
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "polygonMorphProgress"
    )
    val rotation by animateFloatAsState(
        targetValue = if (active) activeRotationDegrees else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "polygonMorphRotation"
    )
    val animatedBg by animateColorAsState(
        targetValue = containerColor,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "polygonBg"
    )
    val animatedFg by animateColorAsState(
        targetValue = contentColor,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "polygonFg"
    )
    val shape = remember(morph, progress, rotation) {
        MorphPolygonShape(morph = morph, progress = progress, rotationDegrees = rotation)
    }
    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = animatedBg,
        contentColor = animatedFg
    ) {
        Box(contentAlignment = Alignment.Center, content = content)
    }
}

/**
 * Icon wrapped inside a live Material 3 Expressive morphing polygon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveShapeIcon(
    icon: ImageVector,
    restingShape: RoundedPolygon,
    activeShape: RoundedPolygon = MaterialShapes.Circle,
    active: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    size: Dp = 44.dp,
    iconSize: Dp = (size.value * 0.48f).dp,
    activeRotationDegrees: Float = 20f,
    modifier: Modifier = Modifier
) {
    MorphingShapeContainer(
        restingShape = restingShape,
        activeShape = activeShape,
        active = active,
        containerColor = containerColor,
        contentColor = contentColor,
        size = size,
        activeRotationDegrees = activeRotationDegrees,
        modifier = modifier
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Clickable surface with Material 3 Expressive press corner-radius morphing
 * (generous resting corners spring to tighter corners while pressed).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    restingRadius: Dp = 26.dp,
    pressedRadius: Dp = 14.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    pressedContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable (pressed: Boolean) -> Unit
) {
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed && enabled) pressedRadius else restingRadius,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "expressiveSurfaceCorner"
    )
    val bg by animateColorAsState(
        targetValue = if (pressed && enabled) pressedContainerColor else containerColor,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "expressiveSurfaceBg"
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        color = bg,
        contentColor = contentColor,
        border = border,
        interactionSource = interactionSource,
        modifier = modifier.semantics { role = Role.Button }
    ) {
        content(pressed && enabled)
    }
}

/**
 * Sculptural living backdrop silhouette for hero cards: gently breathes and morphs between
 * two Material 3 Expressive polygons (`Cookie12Sided` <-> `SoftBurst`).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveHeroBackdropShape(
    color: Color,
    modifier: Modifier = Modifier,
    from: RoundedPolygon = MaterialShapes.Cookie12Sided,
    to: RoundedPolygon = MaterialShapes.SoftBurst
) {
    val morph = remember(from, to) { Morph(from, to) }
    val infinite = rememberInfiniteTransition(label = "heroShapeBreath")
    val progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "heroMorph"
    )
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 36000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "heroSpin"
    )
    val path = remember { Path() }
    val matrix = remember { Matrix() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val raw = morph.toPath(progress = progress, path = path)
        matrix.reset()
        matrix.setScale(size.width, size.height)
        val scaled = raw.asAndroidPath().apply { transform(matrix) }.asComposePath()
        withTransform({
            rotate(degrees = rotation, pivot = center)
        }) {
            drawPath(path = scaled, color = color)
        }
    }
}

/** Domain-specific Material 3 Expressive polygon assignments for format groups. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun FormatGroup.restingPolygon(): RoundedPolygon = when (this) {
    FormatGroup.MANAGERS -> MaterialShapes.Cookie4Sided
    FormatGroup.BROWSERS -> MaterialShapes.Sunny
    FormatGroup.AUTHENTICATORS -> MaterialShapes.Cookie9Sided
    FormatGroup.EXCHANGE -> MaterialShapes.Clover4Leaf
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun FormatGroup.activePolygon(): RoundedPolygon = when (this) {
    FormatGroup.MANAGERS -> MaterialShapes.SoftBurst
    FormatGroup.BROWSERS -> MaterialShapes.Circle
    FormatGroup.AUTHENTICATORS -> MaterialShapes.Flower
    FormatGroup.EXCHANGE -> MaterialShapes.Cookie6Sided
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun FormatId.restingPolygon(): RoundedPolygon = when {
    this == FormatId.MONICA_ZIP || this == FormatId.MONICA_ZIP_ENCRYPTED -> MaterialShapes.Cookie9Sided
    this == FormatId.KEEPASS_KDBX -> MaterialShapes.Clover4Leaf
    this == FormatId.BITWARDEN_JSON || this == FormatId.BITWARDEN_JSON_ENCRYPTED -> MaterialShapes.Gem
    this.requiresPasswordOnExport -> MaterialShapes.PuffyDiamond
    else -> this.group().restingPolygon()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun FormatId.activePolygon(): RoundedPolygon = when {
    this == FormatId.MONICA_ZIP || this == FormatId.MONICA_ZIP_ENCRYPTED -> MaterialShapes.SoftBurst
    this == FormatId.KEEPASS_KDBX -> MaterialShapes.Cookie6Sided
    this == FormatId.BITWARDEN_JSON || this == FormatId.BITWARDEN_JSON_ENCRYPTED -> MaterialShapes.Circle
    else -> this.group().activePolygon()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun ItemType.restingPolygon(): RoundedPolygon = when (this) {
    ItemType.LOGIN -> MaterialShapes.Cookie4Sided
    ItemType.PASSKEY -> MaterialShapes.Clover4Leaf
    ItemType.TOTP -> MaterialShapes.Sunny
    ItemType.NOTE -> MaterialShapes.Arch
    ItemType.CARD -> MaterialShapes.Slanted
    ItemType.IDENTITY -> MaterialShapes.Oval
    ItemType.ADDRESS -> MaterialShapes.Gem
    ItemType.SSH_KEY -> MaterialShapes.PuffyDiamond
    ItemType.WIFI -> MaterialShapes.Cookie6Sided
    ItemType.LICENSE -> MaterialShapes.Cookie9Sided
}

/** Expressive full-pill search field shared across Format Picker, Formats Guide, and Inspector. */
@Composable
fun ExpressiveSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(placeholder, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        leadingIcon = {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.clear_search)
                    )
                }
            }
        },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    )
}
