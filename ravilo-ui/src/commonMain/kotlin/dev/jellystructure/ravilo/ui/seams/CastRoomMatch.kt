package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.castv2.CastDevice

/** How a room was matched to a Cast device on the network. */
enum class RoomMatchBy { ID, NAME }

data class RoomMatch(val device: CastDevice, val by: RoomMatchBy)

/**
 * DEB-1959 (R371, FR-R371-4/-5) — which Cast device is a room, so its own receiver can be told its level over CASTV2
 * (`MediaRouter2.setRouteVolume` is closed to an app's own router). By the TXT `id` (the Cast SDK's `deviceId`, which
 * the room's `castDeviceId` is) first, else by the TXT `fn` against the room's [roomName], the same fallback the routing
 * controller's `find` uses. A multizone group is never a room: its level is the group's, not one speaker's.
 */
fun matchCastRoom(devices: Collection<CastDevice>, castDeviceId: String, roomName: String?): RoomMatch? {
    val speakers = devices.filter { it.kind != "group" }
    speakers.firstOrNull { it.id == castDeviceId }?.let { return RoomMatch(it, RoomMatchBy.ID) }
    val name = roomName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return speakers.firstOrNull { it.name == name }?.let { RoomMatch(it, RoomMatchBy.NAME) }
}
