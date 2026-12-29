package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.GROW_PICTURE
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.rememberFocusPicture
import dev.jellystructure.ravilo.ui.focus.rememberPictureEdgeProbe
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.Person

/** DEB-10675 (FR-RV-PPL1-1) — a face without a photo shows its initial, except while the focused `→` replaces it. */
internal fun castFaceShowsInitial(focused: Boolean, activatable: Boolean): Boolean = !(focused && activatable)

@Composable
fun CastCircle(
    person: Person,
    focusRequester: FocusRequester? = null,
    // R190 §A — activating a face opens the person-seeded browse page; null (not offered anywhere
    // this component is reused for a purely decorative credit list) leaves the face inert as before.
    onSelect: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    /** DEB-10870 (DEB-10830 FR-24) — the face's size (the title page's grid draws 80 dp, the rows 72 dp). */
    faceSize: Dp = 72.dp,
    /** DEB-10870 (FR-24) — the tile's width: the name and the role are cut with an ellipsis inside it. Null = as wide as its content. */
    width: Dp? = null,
    /** DEB-10870 (FR-24) — the face sits on the title page grid's white face (the grid draws it): no ring, growth or glow of its own, and dark ink while focused. */
    onFace: Boolean = false,
    /** DEB-11329 (FR-1) — where the face's growth is anchored across its width: the first face of a row passes 0 and the last 1, so neither grows past the gutter. */
    growOriginX: Float = 0.5f,
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    var isFocused by rememberFocusVisual()
    // DEB-11329 (FR-7) — a face in focus grows 1.10 and draws one 3 dp line in the ring colour inside its circle: no spring, no glow, nothing outside it.
    val probe = rememberPictureEdgeProbe(person.imageUrl)   // DEB-11706 — the line takes `ringDeep` on a light photo
    val picture = rememberFocusPicture(isFocused && !onFace, CircleShape, colors.focusRing, GROW_PICTURE, growOriginX, deep = colors.ringDeep, probe = probe)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = (if (width != null) Modifier.width(width) else Modifier).dpadFocusable(
            focusRequester = focusRequester,
            onFocused = { isFocused = true; onFocused() },
            onBlurred = { isFocused = false },
            onSelect = onSelect,
        ),
    ) {
        // R89: the focus animation runs entirely in the draw phase (scale in the layer, the edge in the draw), so the cast rail never recomposes per frame while focusing.
        Box(
            modifier = Modifier
                .size(faceSize)
                .then(picture.modifier)
                .background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val photoUrl = person.imageUrl
            if (photoUrl != null) {
                RemoteImage(
                    url = photoUrl,
                    contentDescription = person.name,
                    modifier = Modifier.matchParentSize().clip(CircleShape),
                    onLoaded = { probe.onLoaded(it) },
                )
            } else if (castFaceShowsInitial(isFocused, onSelect != null)) {
                Text(
                    text = person.name.take(1),
                    color = colors.textSecondary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = sora,
                )
            }
            // R190 §A — a focused, activatable face reads as navigable, not just a label.
            if (isFocused && onSelect != null) {
                Box(modifier = Modifier.matchParentSize().background(colors.background.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Text(text = "→", color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = sora)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = person.name,
            color = if (isFocused && onFace) colors.background else colors.textSecondary,   // FR-7 — the name keeps its resting look in focus
            fontSize = 13.sp,
            fontFamily = sora,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        val role = person.role
        if (role != null) {
            Text(
                text = role,
                color = if (isFocused && onFace) colors.background.copy(alpha = 0.7f) else colors.textDim,
                fontSize = 11.sp,
                fontFamily = sora,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
