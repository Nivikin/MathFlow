package com.mathflow.app.ui

import android.content.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShortcutRoutingTest {
    @Test
    fun resolvesAllThreeManifestShortcutActions() {
        assertEquals(
            AppOverlay.Converter,
            resolveShortcutOverlay(ShortcutActions.ACTION_OPEN_CONVERTER)
        )
        assertEquals(
            AppOverlay.Finance,
            resolveShortcutOverlay(ShortcutActions.ACTION_OPEN_FINANCE)
        )
        assertEquals(
            AppOverlay.Geometry3D,
            resolveShortcutOverlay(ShortcutActions.ACTION_OPEN_GEOMETRY_3D)
        )
    }

    @Test
    fun returnsNullForLauncherAndUnknownActions() {
        assertNull(resolveShortcutOverlay(null))
        assertNull(resolveShortcutOverlay(Intent.ACTION_MAIN))
        assertNull(resolveShortcutOverlay("com.mathflow.app.UNKNOWN"))
    }
}
