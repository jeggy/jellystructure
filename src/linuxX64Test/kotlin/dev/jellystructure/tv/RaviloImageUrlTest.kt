package dev.jellystructure.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RaviloImageUrlTest {
    @Test fun avatarOrNullIsNullWithoutTag() = assertNull(RaviloImageUrl.avatarOrNull("u1", null))

    @Test fun avatarOrNullCarriesTag() =
        assertEquals("/api/tv/image/user/u1/avatar?v=abc", RaviloImageUrl.avatarOrNull("u1", "abc"))

    @Test fun avatarShapeUnchanged() = assertEquals("/api/tv/image/user/u1/avatar", RaviloImageUrl.avatar("u1"))
}
