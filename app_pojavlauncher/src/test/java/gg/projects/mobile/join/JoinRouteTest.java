package gg.projects.mobile.join;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import gg.projects.mobile.content.PackChoice;

/** What a join (and since M16 OYNA on the Projects profile) does; never vanilla by accident. */
public class JoinRouteTest {
    @Test
    public void aPublishedPackIsInstalledEvenOnAProfileThatStartedAsVanilla() {
        // M14's finding: the profile showed "Minecraft 26.3" before its first join and OYNA started it
        // without the pack. Its folder has no pack state, so the pack is a new install.
        assertEquals(JoinRoute.Kind.PACK, JoinRoute.of(true, PackChoice.Kind.NEW_INSTALL, false));
        assertEquals(JoinRoute.Kind.PACK, JoinRoute.of(true, PackChoice.Kind.MEMBER, true));
        assertEquals(JoinRoute.Kind.PACK, JoinRoute.of(true, PackChoice.Kind.IN_PLACE, true));
    }

    @Test
    public void vanillaOnlyWhenTheContentPublishesNoPack() {
        assertEquals(JoinRoute.Kind.VANILLA, JoinRoute.of(true, PackChoice.Kind.NONE, false));
        assertEquals(JoinRoute.Kind.VANILLA, JoinRoute.of(true, PackChoice.Kind.NONE, true));
    }

    @Test
    public void withoutContentNothingNewStartsAndTheInstalledSetStartsAsItIs() {
        // A phone that never verified content (a first start offline): no vanilla, the join says offline.
        assertEquals(JoinRoute.Kind.NEEDS_CONTENT, JoinRoute.of(false, PackChoice.Kind.NONE, false));
        // A pack installed before: it starts as it is (nothing to sync with).
        assertEquals(JoinRoute.Kind.AS_IS, JoinRoute.of(false, PackChoice.Kind.NONE, true));
    }

    /** PHONE-059: an update the network keeps away does not keep the player from the pack they have. */
    @Test
    public void anUpdateThatCannotComeLeavesTheInstalledPackPlayable() {
        assertTrue(JoinRoute.startsAsInstalled(true, "projects 2.3.0", "projects 2.3.0", true, false, true));
        assertFalse("nothing was ever installed", JoinRoute.startsAsInstalled(true, "", "", true, false, true));
        assertFalse("a full disk or a broken pack is told", JoinRoute.startsAsInstalled(false, "projects 2.3.0", "projects 2.3.0", true, false, true));
        assertFalse("the new files are in place already", JoinRoute.startsAsInstalled(true, "projects 2.3.0", "projects 2.4.0", true, false, true));
        assertFalse("its loader is missing", JoinRoute.startsAsInstalled(true, "projects 2.3.0", "projects 2.3.0", false, false, true));
        assertFalse("Sodium would end this start", JoinRoute.startsAsInstalled(true, "projects 2.3.0", "projects 2.3.0", true, true, true));
        assertFalse("an update was cut off half way", JoinRoute.startsAsInstalled(true, "projects 2.3.0", "projects 2.3.0", true, false, false));
    }

    @Test
    public void aDroppedVersionStartsAsItIs() {
        assertEquals(JoinRoute.Kind.AS_IS, JoinRoute.of(true, PackChoice.Kind.DROPPED, true));
    }
}
