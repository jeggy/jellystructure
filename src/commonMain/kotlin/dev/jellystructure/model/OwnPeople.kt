package dev.jellystructure.model

import kotlinx.serialization.Serializable

/** DEB-11111 (DEB-11072 FR-10) — a person the owner added by hand: a negative [id] the server gave out, a [name], and whether a photo is on disk. */
@Serializable
data class OwnPerson(val id: Int, val name: String, val photo: Boolean = false)

/** A home video that credits an own person: what the admin's confirm names when the person is deleted (FR-10). */
@Serializable
data class OwnPersonVideo(val id: String, val title: String)

/** DEB-11111 (FR-11) — one row of `GET /api/own-people`: the person and the home videos that credit them. */
@Serializable
data class OwnPersonEntry(val id: Int, val name: String, val photo: Boolean = false, val videos: List<OwnPersonVideo> = emptyList())

/** The body of `POST /api/own-people` and `PATCH /api/own-people/{id}`. */
@Serializable
data class OwnPersonName(val name: String)
