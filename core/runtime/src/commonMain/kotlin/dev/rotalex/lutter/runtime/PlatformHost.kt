package dev.rotalex.lutter.runtime

/**
 * The host services a document may ask for and the engine cannot spell itself.
 *
 * File dialogs, window chrome and menus belong to the platform the app runs on,
 * so they travel behind this seam instead of each host inventing its own: the
 * editor and the samples take their dialogs from here, and a document rendered
 * by a host that provides none simply never gets one asked.
 */
public interface PlatformHost {

    /** The path the user picked to open, or null when the dialog was dismissed. */
    public suspend fun openFile(title: String, extensions: List<String> = emptyList()): String?

    /** The path the user picked to save to, seeded with [suggestedName], or null when dismissed. */
    public suspend fun saveFile(
        title: String,
        suggestedName: String = "",
        extensions: List<String> = emptyList(),
    ): String?

    /** The window chrome the host opens with; every field optional. */
    public val window: WindowOptions
        get() = WindowOptions()

    /** The menu bar the host draws, empty when the host offers none. */
    public val menus: List<MenuSpec>
        get() = emptyList()

    public companion object {

        /** The host that answers nothing: no dialogs, default chrome, no menus. */
        public val None: PlatformHost = NoopPlatformHost
    }
}

/** The host that cannot be asked anything, for previews, tests and headless runs. */
private object NoopPlatformHost : PlatformHost {
    override suspend fun openFile(title: String, extensions: List<String>): String? = null

    override suspend fun saveFile(title: String, suggestedName: String, extensions: List<String>): String? = null
}

/** The window a host opens: each fact optional, absence meaning the host's own default. */
public data class WindowOptions(
    /** Window title; null asks the host for its default. */
    public val title: String? = null,
    /** Minimum width in dp; null means unconstrained. */
    public val minWidthDp: Int? = null,
    /** Minimum height in dp; null means unconstrained. */
    public val minHeightDp: Int? = null,
)

/** One top-level menu and the items it holds, as data a host draws verbatim. */
public data class MenuSpec(
    /** The menu's title, as drawn. */
    public val title: String,
    /** The items it holds, in draw order. */
    public val items: List<MenuItemSpec>,
)

/** One menu item: its label, an optional shortcut spelling, and what selecting it does. */
public data class MenuItemSpec(
    /** The item's label, as drawn. */
    public val label: String,
    /** The shortcut spelling to show, when the item has one. */
    public val shortcut: String? = null,
    /** What selecting the item does. */
    public val onSelect: () -> Unit,
)
