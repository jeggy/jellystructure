package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.i18n.InMemoryLastLanguageStore
import dev.jellystructure.ravilo.i18n.LastLanguage
import dev.jellystructure.ravilo.i18n.LastLanguageStore
import dev.jellystructure.ravilo.i18n.t
import dev.jellystructure.ravilo.ui.apps.AllAppsOrder
import dev.jellystructure.ravilo.ui.apps.AppsFlow
import dev.jellystructure.ravilo.ui.apps.TvApp
import dev.jellystructure.ravilo.ui.apps.TvAppsModel
import dev.jellystructure.ravilo.ui.apps.TvAppsPlatform
import dev.jellystructure.ravilo.ui.apps.TvAppsStore
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.setupLanguage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-8528 (restores R279 FR-R279-12) — server setup and Apps opened from it draw in the device's remembered language, else English. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ServerSetupLanguageTest {
    private lateinit var previous: LastLanguageStore

    @BeforeTest fun save() { previous = LastLanguage.store }
    @AfterTest fun restore() { LastLanguage.store = previous }

    private fun remembering(code: String?) { LastLanguage.store = InMemoryLastLanguageStore(code) }

    @Test fun `setup language is the remembered one, else English`() {
        remembering("da"); assertEquals("da", setupLanguage())
        remembering("fo-FO"); assertEquals("fo", setupLanguage())
        remembering(null); assertEquals("en", setupLanguage())
        remembering(""); assertEquals("en", setupLanguage())
        remembering("xx"); assertEquals("en", setupLanguage())
    }

    @Test fun `server setup draws in the remembered language`() = runComposeUiTest {
        remembering("da")
        setContent { WithLocale(setupLanguage()) { ServerSetupScreen(onUrlSaved = {}) } }
        onNodeWithText(t("setup.server_prompt", "da")).assertIsDisplayed()
    }

    @Test fun `Apps opened from setup shows the Danish back hint`() = runComposeUiTest {
        remembering("da")
        val platform = object : TvAppsPlatform {
            override val ownPackage = "dev.ravilo"
            override fun installedApps() = listOf(TvApp("app.kodi", "Kodi", hasBanner = false))
            override fun launch(packageName: String) = true
            override fun openSettings() {}
            override fun banner(packageName: String): ImageBitmap? = null
            override fun icon(packageName: String): ImageBitmap? = null
        }
        val store = object : TvAppsStore {
            override var pins: List<String> = emptyList()
            override var order = AllAppsOrder.AZ
            override var lastOpened: Map<String, Long> = emptyMap()
        }
        val model = TvAppsModel(platform, store, { 1L }, stockHomeLabel = { null }, openStockHomeAction = {})
        setContent { WithLocale(setupLanguage()) { AppsFlow(model, onExit = {}, topBar = null, backHintKey = "apps.back_to_setup") } }
        onNodeWithText(t("apps.back_to_setup", "da")).assertIsDisplayed()
    }
}
