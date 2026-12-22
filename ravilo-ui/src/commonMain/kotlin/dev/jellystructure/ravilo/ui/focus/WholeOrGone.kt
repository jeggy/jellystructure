package dev.jellystructure.ravilo.ui.focus

/**
 * DEB-9909 (FR-1) — a list's leading block (Coming Soon's filter chips and date strip) rests whole or not drawn,
 * never cut by the list's top edge. A pure correction to a framing rule's distance, beside [edgeBandScrollDistance]:
 * [distance] is what that rule answered for a target at [offset] with height [size] in a list [containerSize] high;
 * [headOffset] and [headSize] are the block's top and height in the list right now.
 *
 * Where [distance] would leave the block partly above the list's top, the answer is one of the two whole states
 * instead: the block's top on the list's top when the target is inside the block, the block's bottom on the list's
 * top (the target's own row first under the edge) when it is below. Either way the target's top is on screen, and
 * the corrected distance there is 0, so the move ends and nothing re-aims. A block taller than the list cannot be
 * shown whole; the rule's own distance stands.
 */
fun wholeOrGoneScrollDistance(distance: Float, offset: Float, size: Float, containerSize: Float, headOffset: Float, headSize: Float): Float {
    if (headSize > containerSize) return distance
    val top = headOffset - distance
    val bottom = top + headSize
    // Half a pixel either way is a whole state: the list's offsets are integers, the target's are not.
    if (top >= -0.5f || bottom <= 0.5f) return distance
    val targetInHead = offset + size <= headOffset + headSize + 0.5f
    return if (targetInHead) headOffset else headOffset + headSize
}
