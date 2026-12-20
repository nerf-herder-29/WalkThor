package com.nerfherder.walkthor.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which system a shortcut's game is, from the app that made it (PinnedShortcuts.systemOfApp). */
class ShortcutSystemTest {
    @Test fun asterwakeSwitch2GamesAreSwitch2() {
        assertEquals("switch2", PinnedShortcuts.systemOfApp("dev.asterwake.android", "Asterwake", "game-040074A01BF12000"))
    }

    @Test fun asterwakeSwitchGamesAreSwitch() {
        assertEquals("switch", PinnedShortcuts.systemOfApp("dev.asterwake.android", "Asterwake", "game-0100F2C0115B6000"))
    }

    @Test fun asterwakeWithoutATitleIdIsSwitch2() {
        assertEquals("switch2", PinnedShortcuts.systemOfApp("dev.asterwake.android", "Asterwake", "recent-x"))
    }

    @Test fun bananaNativeStillSwitch2() {
        assertEquals("switch2", PinnedShortcuts.systemOfApp("dev.nxnative.android.banana", "BananaNative", "some-id"))
        assertEquals("switch2", PinnedShortcuts.systemOfApp("dev.nxnative.android.banana", "BananaNative", "game-0400AABBCCDDEE00"))
    }

    @Test fun otherAppsUnchanged() {
        assertEquals("3ds", PinnedShortcuts.systemOfApp("org.azahar_emu.azahar", "Azahar", "x"))
        assertEquals(null, PinnedShortcuts.systemOfApp("com.example.notes", "Notes", "note-1"))
    }
}
