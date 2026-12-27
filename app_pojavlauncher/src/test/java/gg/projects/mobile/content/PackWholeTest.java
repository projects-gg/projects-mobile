package gg.projects.mobile.content;

import static gg.projects.mobile.content.TestPacks.deleted;
import static gg.projects.mobile.content.TestPacks.file;
import static gg.projects.mobile.content.TestPacks.item;
import static gg.projects.mobile.content.TestPacks.list;
import static gg.projects.mobile.content.TestPacks.paths;
import static gg.projects.mobile.content.TestPacks.read;
import static gg.projects.mobile.content.TestPacks.rename;
import static gg.projects.mobile.content.TestPacks.write;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import gg.projects.mobile.join.FailureKind;

/** PHONE-059: a set two updates are mixed in never starts, and one that is whole does ({@link PackWhole}). */
public class PackWholeTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File game;
    /** sodium and zoom; two also has a new mod, and other file names as every update does. */
    private PackManifest one;
    private PackManifest two;
    private static final String[] ONE = {"sodium 1", "zoom 1"};
    private static final String[] TWO = {"sodium 2", "zoom 2", "lamp 2"};

    @Before
    public void installed() throws Exception {
        game = tmp.newFolder("game");
        one = pack("1.0.0", "1", "sodium", "zoom");
        two = pack("2.0.0", "2", "sodium", "zoom", "lamp");
        apply(plan(one), serving(ONE));
    }

    private static PackManifest pack(String version, String mods, String... ids) {
        PackManifest.Projects ext = TestPacks.ext();
        ext.items = list();
        List<PackManifest.PackFile> files = list();
        for (String id : ids) {
            files.add(file("mods/" + id + "-" + mods + ".jar", id + " " + mods));
            ext.items.add(item(id, "mods/" + id + "-" + mods + ".jar", true));
        }
        PackManifest manifest = TestPacks.manifest(files, ext);
        manifest.versionId = version;
        return manifest;
    }

    /** As the game starts: the player's choices are the set's own, a new item is on. */
    private PackSyncPlanner.Plan plan(PackManifest manifest) throws ContentException {
        PackState state = PackState.load(game);
        PackSelection all = null;
        if (state != null && manifest.projects.item("lamp") != null) all = TestPacks.select("lamp", true);
        return PackSyncPlanner.plan(manifest, PackSyncPlanner.directoryProbe(game), state, all, TestPacks.defaults().quick(true));
    }

    private void apply(PackSyncPlanner.Plan plan, TestPacks.FakeTransport transport) throws IOException {
        PackSyncApplier.apply(game, plan, transport, null, 1);
    }

    private static TestPacks.FakeTransport serving(String... contents) {
        return new TestPacks.FakeTransport().serve(contents);
    }

    /** What the join asks before it starts the installed set without internet. */
    private boolean whole(PackManifest offered) {
        return PackWhole.check(game, PackState.load(game), offered);
    }

    /** What 0.5.8 left behind: the set and its state, without the mark. */
    private void asOf058() {
        TestPacks.delete(game, ".projects/whole");
    }

    /** 0.5.8's sync: every file straight into the game's folders, then the deletions, then the state. */
    private void updateOf058(PackSyncPlanner.Plan plan, TestPacks.FakeTransport transport) throws IOException {
        PackDownloader.downloadAll(game, plan.downloads, transport, null, 1);
    }

    private String[] mods() {
        String[] names = new File(game, "mods").list();
        Arrays.sort(names);
        return names;
    }

    // ---- three ways into a mixed set ----

    @Test
    public void anUpdateOf058ThatBrokeOffDoesNotStart() throws Exception {
        asOf058();
        try {
            updateOf058(plan(two), serving("sodium 2"));
            fail("came whole");
        } catch (IOException expected) {
            // The line broke after the first file.
        }
        assertEquals("[sodium-1.jar, sodium-2.jar, zoom-1.jar]", Arrays.toString(mods()));
        assertFalse("old and new Sodium side by side", whole(two));

        // With internet the update goes on, and the set starts without it from then on.
        apply(plan(two), serving(TWO));
        assertEquals("[lamp-2.jar, sodium-2.jar, zoom-2.jar]", Arrays.toString(mods()));
        assertTrue(whole(two));
    }

    @Test
    public void aSyncThePhoneEndedBetweenTheRenamesFinishesWithoutInternet() throws Exception {
        PackSyncPlanner.Plan plan = plan(two);
        // The last file cannot be moved: what is on the disk then is what a killed app leaves.
        write(game, "mods/lamp-2.jar/blocks", "the way");
        try {
            apply(plan, serving(TWO));
            fail("moved over a folder");
        } catch (IOException e) {
            assertFalse("not the connection's: " + e, FailureKind.isNetwork(e, true));
        }
        TestPacks.delete(game, "mods/lamp-2.jar/blocks");
        TestPacks.delete(game, "mods/lamp-2.jar");
        assertEquals("[sodium-1.jar, sodium-2.jar, zoom-1.jar, zoom-2.jar]", Arrays.toString(mods()));
        assertEquals("1.0.0", PackState.load(game).versionId);
        assertFalse(whole(two));
        assertFalse("nor when nobody knows the newer pack", whole(null));

        // Every file is there already: nothing is asked for.
        TestPacks.FakeTransport offline = serving();
        apply(plan(two), offline);
        assertTrue(offline.requests.isEmpty());
        assertEquals("[lamp-2.jar, sodium-2.jar, zoom-2.jar]", Arrays.toString(mods()));
        assertEquals("2.0.0", PackState.load(game).versionId);
        assertTrue(whole(two));
        assertFalse("nothing waits any more", PackSyncApplier.incoming(game).exists());
    }

    @Test
    public void aStateThatCannotBeWrittenIsNoNetworkFailure() throws Exception {
        PackSyncPlanner.Plan plan = plan(two);
        TestPacks.delete(game, ".projects/pack-state.json");
        write(game, ".projects/pack-state.json/blocks", "the way");
        try {
            apply(plan, serving(TWO));
            fail("wrote over a folder");
        } catch (IOException e) {
            assertFalse("not the connection's: " + e, FailureKind.isNetwork(e, true));
        }
        assertFalse(PackWhole.file(game).exists());
    }

    @Test
    public void anUpdateThatOnlyWaitsFinishesWithoutInternet() throws Exception {
        // All files came, then the app was gone before the first of them moved; the mark of an older set is no help.
        for (String content : TWO) {
            write(game, ".projects/incoming/mods/" + content.replace(' ', '-') + ".jar", content);
        }
        asOf058();
        assertFalse(whole(two));
        TestPacks.FakeTransport offline = serving();
        apply(plan(two), offline);
        assertTrue(offline.requests.isEmpty());
        assertEquals("2.0.0", PackState.load(game).versionId);
        assertTrue(whole(two));
    }

    // ---- a whole set ----

    @Test
    public void everySyncMarksTheSet() throws Exception {
        assertTrue(PackWhole.file(game).isFile());
        assertEquals("projects 1.0.0", read(game, ".projects/whole"));
        // Also one with nothing to do.
        asOf058();
        PackSyncPlanner.Plan nothing = plan(one);
        assertFalse(nothing.changesFiles());
        apply(nothing, serving());
        assertTrue(PackWhole.file(game).isFile());
        // The mark is that set's own.
        PackState other = PackState.load(game);
        other.versionId = "0.9.0";
        write(game, "mods/sodium-1.jar", "another one");
        assertFalse(PackWhole.check(game, other, null));
    }

    @Test
    public void aWholeSetOf058StartsAndIsMarkedOnce() throws Exception {
        write(game, "mods/mine.jar", "the player's own");
        rename(game, "mods/zoom-1.jar", "mods/zoom-1.jar.disabled");
        asOf058();
        assertTrue(whole(two));
        assertTrue(PackWhole.file(game).isFile());

        // Its first update breaks off on the way: the set still starts.
        try {
            apply(plan(two), serving("sodium 2"));
            fail("came whole");
        } catch (IOException expected) {
            // The line broke.
        }
        assertTrue(PackSyncApplier.incoming(game).exists());
        assertTrue(whole(two));
        assertEquals("sodium 1", read(game, "mods/sodium-1.jar"));
    }

    @Test
    public void aSetOf058ThatIsNotTheRecordedOneIsNotTakenForWhole() throws Exception {
        asOf058();
        write(game, "mods/zoom-1.jar", "zoom of another day");
        assertFalse("another file under a recorded name", whole(two));
        write(game, "mods/zoom-1.jar", "zoom 1");
        assertTrue(whole(two));

        asOf058();
        TestPacks.delete(game, "mods/zoom-1.jar");
        assertFalse("a recorded mod is gone", whole(two));
        write(game, "mods/zoom-1.jar", "zoom 1");

        write(game, "mods/lamp-2.jar", "lamp 2");
        assertFalse("a mod of the newer pack is there", whole(two));
        TestPacks.delete(game, "mods/lamp-2.jar");

        write(game, "mods/lamp-2.jar.projects-download", "la");
        assertFalse("a download was cut off, and nobody knows what came before it", whole(null));
        assertTrue("nothing of the newer pack came", whole(two));
    }

    /** The newer pack's list is not on this phone (or names another update by now): the jars say what they are. */
    @Test
    public void aModBesideItsOlderFileIsSeenInTheJars() throws Exception {
        jar("mods/sodium-1.jar", "sodium");
        PackState state = PackState.load(game);
        state.files.get("mods/sodium-1.jar").sha1 = Hashes.fileHex(new File(game, "mods/sodium-1.jar"), "SHA-1");
        state.save(game);
        asOf058();
        jar("mods/own-lamp.jar", "ownlamp");
        assertTrue(whole(null));

        asOf058();
        jar("mods/sodium-1.5.jar", "sodium");
        assertFalse(whole(null));
    }

    private void jar(String path, String id) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(new File(game, path)))) {
            zip.putNextEntry(new ZipEntry("fabric.mod.json"));
            zip.write(("{\"id\": \"" + id + "\", \"version\": \"" + path + "\"}").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    @Test
    public void aVersionSwitchIsLookedAtAgain() throws Exception {
        PackState state = PackState.load(game);
        state.minecraft = "1.21.1";
        state.save(game);
        write(game, ".projects/incoming/mods/sodium-2.jar", "sodium 2");
        VersionSets sets = new VersionSets(game);
        sets.switchTo("1.21.1", "1.21.4", "projects-1.21.4", 1_000_000L);
        assertFalse(PackWhole.file(game).exists());
        assertFalse("no pack is installed for it yet", whole(null));
        sets.switchTo("1.21.4", "1.21.1", "projects", 2_000_000L);
        assertTrue("the set that came back is whole", whole(two));
    }

    // ---- what a cut-off update left is the pack's ----

    @Test
    public void aJarUnderThePacksNameIsThePacksWithoutARecord() throws Exception {
        // The same build number, another file: an update that was cut off, and then the pack was published again.
        write(game, "mods/sodium-2.jar", "sodium 2, the first try");
        PackSyncPlanner.Plan plan = plan(two);
        assertEquals(Arrays.asList("mods/sodium-2.jar (update)", "mods/zoom-2.jar (update)", "mods/lamp-2.jar"), paths(plan));
        assertEquals(Arrays.asList("mods/sodium-1.jar", "mods/zoom-1.jar"), deleted(plan));
        assertTrue(plan.kept.isEmpty());
        apply(plan, serving(TWO));
        assertEquals("sodium 2", read(game, "mods/sodium-2.jar"));

        // From now on it is recorded, and one the player puts there is the player's.
        write(game, "mods/sodium-2.jar", "patched by the player");
        assertEquals(Collections.emptyList(), paths(plan(two)));
    }

    @Test
    public void anUpdateCutOffAfterItsDeletionsSwitchesNothingOff() throws Exception {
        write(game, "mods/sodium-2.jar", "sodium 2");
        TestPacks.delete(game, "mods/sodium-1.jar");
        PackSyncPlanner.Plan plan = plan(two);
        assertTrue("the player removed nothing", plan.adopted.isEmpty());
        assertTrue(plan.status("sodium").effectivelyEnabled);
        assertEquals(Collections.singletonList("mods/sodium-2.jar"), plan.unchanged);
        assertEquals("sodium", plan.nextState.files.get("mods/sodium-2.jar").item);
    }

    // ---- the folder of arriving files ----

    @Test
    public void whatThisSyncDoesNotBringLeavesTheFolder() throws Exception {
        try {
            apply(plan(two), serving("sodium 2"));
            fail("came whole");
        } catch (IOException expected) {
            // The line broke after the first file.
        }
        File waiting = PackSyncApplier.incoming(game);
        assertTrue(new File(waiting, "mods/sodium-2.jar").isFile());
        PackManifest three = pack("3.0.0", "3", "sodium", "zoom");
        try {
            apply(plan(three), serving("sodium 3"));
            fail("came whole");
        } catch (IOException expected) {
            // And again.
        }
        assertFalse("an older update's", new File(waiting, "mods/sodium-2.jar").exists());
        assertTrue(new File(waiting, "mods/sodium-3.jar").isFile());
        assertTrue("the installed set still starts", whole(three));
    }
}
