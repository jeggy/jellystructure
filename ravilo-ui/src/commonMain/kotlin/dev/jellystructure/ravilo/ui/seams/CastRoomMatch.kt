package dev.jellystructure.ravilo.ui.seams

/** How a room was matched to a Cast device on the network. */
enum class RoomMatchBy { ID, NAME }

/** A Cast device a room may be: its TXT `id` and `fn`, and whether it is a multizone group (the web target has no `:ravilo-castv2`). */
data class CastRoomCandidate(val id: String, val name: String, val group: Boolean)

data class RoomMatch(val candidate: CastRoomCandidate, val by: RoomMatchBy)

/**
 * DEB-1959 (R371, FR-R371-4/-5) — which Cast device is a room, so its own receiver can be told its level over CASTV2
 * (`MediaRouter2.setRouteVolume` is closed to an app's own router). By the TXT `id` (the Cast SDK's `deviceId`, which
 * the room's `castDeviceId` is) first, else by the TXT `fn` against the room's [roomName], the same fallback the routing
 * controller's `find` uses. A multizone group is never a room: its level is the group's, not one speaker's.
 */
fun matchCastRoom(devices: Collection<CastRoomCandidate>, castDeviceId: String, roomName: String?): RoomMatch? {
    val speakers = devices.filter { !it.group }
    speakers.firstOrNull { it.id == castDeviceId }?.let { return RoomMatch(it, RoomMatchBy.ID) }
    val name = roomName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return speakers.firstOrNull { it.name == name }?.let { RoomMatch(it, RoomMatchBy.NAME) }
}
