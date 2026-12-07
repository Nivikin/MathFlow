package com.mathflow.app.ui

object ShortcutActions {
    const val ACTION_OPEN_CONVERTER = "com.mathflow.app.ACTION_OPEN_CONVERTER"
    const val ACTION_OPEN_FINANCE = "com.mathflow.app.ACTION_OPEN_FINANCE"
    const val ACTION_OPEN_GEOMETRY_3D = "com.mathflow.app.ACTION_OPEN_GEOMETRY_3D"
}

fun resolveShortcutOverlay(action: String?): AppOverlay? = when (action) {
    ShortcutActions.ACTION_OPEN_CONVERTER -> AppOverlay.Converter
    ShortcutActions.ACTION_OPEN_FINANCE -> AppOverlay.Finance
    ShortcutActions.ACTION_OPEN_GEOMETRY_3D -> AppOverlay.Geometry3D
    else -> null
}
