package net.kdt.pojavlaunch;

import static android.content.res.Configuration.ORIENTATION_PORTRAIT;
import static net.kdt.pojavlaunch.Tools.getMods;
import static net.kdt.pojavlaunch.Tools.hasMods;
import static net.kdt.pojavlaunch.Tools.isOnline;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;
import androidx.fragment.app.FragmentManager;

import com.kdt.mcgui.ProgressLayout;
import com.kdt.mcgui.mcAccountSpinner;

import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.extra.ExtraListener;
import net.kdt.pojavlaunch.fragments.MainMenuFragment;
import net.kdt.pojavlaunch.fragments.MicrosoftLoginFragment;
import net.kdt.pojavlaunch.fragments.SelectAuthFragment;
import net.kdt.pojavlaunch.lifecycle.ContextAwareDoneListener;
import net.kdt.pojavlaunch.lifecycle.ContextExecutor;
import net.kdt.pojavlaunch.modloaders.LWJGL3ifyUtils;
import net.kdt.pojavlaunch.modloaders.modpacks.ModloaderInstallTracker;
import net.kdt.pojavlaunch.modloaders.modpacks.api.CommonApi;
import net.kdt.pojavlaunch.modloaders.modpacks.api.ModLoader;
import net.kdt.pojavlaunch.modloaders.modpacks.api.ModpackInstaller;
import net.kdt.pojavlaunch.modloaders.modpacks.api.NotificationDownloadListener;
import net.kdt.pojavlaunch.modloaders.modpacks.imagecache.IconCacheJanitor;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;
import net.kdt.pojavlaunch.services.ProgressServiceKeeper;
import net.kdt.pojavlaunch.tasks.AsyncMinecraftDownloader;
import net.kdt.pojavlaunch.tasks.AsyncVersionList;
import net.kdt.pojavlaunch.tasks.MinecraftDownloader;
import net.kdt.pojavlaunch.utils.DateUtils;
import net.kdt.pojavlaunch.utils.NotificationUtils;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.util.List;
import java.util.Locale;

public class LauncherActivity extends BaseActivity implements gg.projects.mobile.join.JoinOutcome.FilesStarter {
    public static final String SETTING_FRAGMENT_TAG = "SETTINGS_FRAGMENT";

    public final ActivityResultLauncher<Object> modInstallerLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), (data)->{
                if(data != null) Tools.launchModInstaller(this, data);
            });
    public final ActivityResultLauncher<Object> modpackImportLauncher =
            registerForActivityResult(new OpenDocumentWithExtension(new String[]{"zip", "mrpack"}), (data)->{
                if(data != null) {
                    PojavApplication.sExecutorService.execute(() -> {
                        try {
                            // Copy ZIP file to cache
                            long fileSize = -1;
                            try (Cursor returnCursor = getContentResolver().query(data, new String[]{OpenableColumns.SIZE}, null, null, null)) {
                                if (returnCursor != null && returnCursor.moveToFirst()) {
                                    fileSize = returnCursor.getLong(0);
                                }
                            }
                            File modpackFile = new File(Tools.DIR_CACHE, "import_modpack_placeholdername.cf");
                            try (InputStream inputStream = getContentResolver().openInputStream(data)){
                                FileOutputStream output = new FileOutputStream(modpackFile);
                                byte[] b = new byte[262144];
                                int read;
                                int readTotal = 0;
                                while ((read = inputStream.read(b)) != -1) {
                                    output.write(b, 0, read);
                                    readTotal += read;
                                    String readMB = fileSize > 0 ? String.format(Locale.US, "%.2f", readTotal / (1024.0 * 1024.0)) : "unknown";
                                    String totalMB = fileSize > 0 ? String.format(Locale.US, "%.2f", fileSize / (1024.0 * 1024.0)) : "unknown";
                                    int progress = fileSize > 0 ? (int) ((readTotal * 100L) / fileSize) : 0;
                                    ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, progress, R.string.import_modpack_copy, readMB, totalMB);
                                }
                                output.flush();
                                output.close();
                            }
                            ModLoader loaderInfo = new CommonApi(getString(R.string.curseforge_api_key)).importModpack(modpackFile);
                            modpackFile.delete();
                            if (loaderInfo == null) return;
                            loaderInfo.getDownloadTask(new NotificationDownloadListener(this, loaderInfo)).run();
                        } catch (IOException e) {
                            Tools.showErrorRemote(this, R.string.modpack_install_download_failed, e);
                            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                        } catch (IllegalArgumentException e) {
                            Tools.showError(this, R.string.not_modpack_file, e);
                            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                        } catch (NoSuchAlgorithmException e) {
                            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                            // Should literally never happen because SHA-1 is required Java spec
                            throw new RuntimeException(e);
                        }
                    });
                }
            });

    private mcAccountSpinner mAccountSpinner;
    private FragmentContainerView mFragmentView;
    private gg.projects.mobile.ui.WideRoot mRoot;
    private gg.projects.mobile.ui.TopBarButton mSettingsButton;
    private gg.projects.mobile.social.ui.FriendsPill mFriendsPill;
    private View mTopBar;
    private ProgressLayout mProgressLayout;
    private ProgressServiceKeeper mProgressServiceKeeper;
    private ModloaderInstallTracker mInstallTracker;
    private NotificationManager mNotificationManager;

    /* Allows to switch from one button "type" to another */
    private final FragmentManager.FragmentLifecycleCallbacks mFragmentCallbackListener = new FragmentManager.FragmentLifecycleCallbacks() {
        @Override
        public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f, @NonNull View v,
                                          @androidx.annotation.Nullable Bundle savedInstanceState) {
            // TABLET-M: the screen's width is set before its first layout (no frame at the other width).
            applyScreenWidth(f);
        }

        @Override
        public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
            // Only the screen in the container decides (a child or a dialog fragment is not a screen).
            if (f.getParentFragment() != null || f.getId() != R.id.container_fragment) return;
            applyScreenWidth(f);
            boolean home = f instanceof MainMenuFragment;
            // Projects fork (M14): the glyph turns from settings to home instead of being swapped.
            mSettingsButton.setHome(!home);
            // Projects fork (FIX2): the friends pill sits in the top bar of the home screen only.
            if (mFriendsPill != null) mFriendsPill.setShownHere(home);
            // MOB-POLISH: "Hesap ekle" is gold only there, beside OYNA.
            if (mAccountSpinner != null) mAccountSpinner.setOnHome(home);
            // MOB-POLISH: one bar per screen. The account chip, friends and settings are the home's bar; a screen with
            // its own header (back and title) shows that alone (both second looks: two stacked bars, "Hesap ekle" above
            // a cloud page read as a cloud account, and the chip does nothing off home: mSelectAuthMethod). Upstream's
            // screens without one (the file picker, installers, the Microsoft page) keep the bar and its home button.
            // The status bar takes the colour of the bar below it.
            boolean bar = home || !hasOwnHeader(f);
            if (mTopBar != null) mTopBar.setVisibility(bar ? View.VISIBLE : View.GONE);
            getWindow().setStatusBarColor(ContextCompat.getColor(LauncherActivity.this,
                    bar ? R.color.background_status_bar : R.color.background_app));
        }
    };

    /**
     * TABLET-M: a wide window keeps the screen in the container to one centred column, unless the screen lays the
     * window out itself (the home's columns, the chats beside a conversation).
     */
    private void applyScreenWidth(@NonNull Fragment f) {
        if (mRoot == null || f.getParentFragment() != null || f.getId() != R.id.container_fragment) return;
        boolean wide = f instanceof gg.projects.mobile.ui.FullWidth && ((gg.projects.mobile.ui.FullWidth) f).fillsWindow();
        mRoot.setColumn(!wide);
    }

    /** MOB-POLISH: the screen draws its own header: the settings' back row, a ScreenHeader, or a view tagged so. */
    private static boolean hasOwnHeader(@NonNull Fragment f) {
        if (f instanceof androidx.preference.PreferenceFragmentCompat) return true;
        View root = f.getView();
        return root != null && hasHeaderView(root);
    }

    private static boolean hasHeaderView(View view) {
        if (view instanceof gg.projects.mobile.ui.ScreenHeader || "projects_own_header".equals(view.getTag())) return true;
        if (!(view instanceof android.view.ViewGroup)) return false;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (hasHeaderView(group.getChildAt(i))) return true;
        }
        return false;
    }

    /* Listener for the back button in settings */
    private final ExtraListener<String> mBackPreferenceListener = (key, value) -> {
        if(value.equals("true")) onBackPressed();
        return false;
    };

    /* Listener for the auth method selection screen */
    private final ExtraListener<Boolean> mSelectAuthMethod = (key, value) -> {
        Fragment fragment = getSupportFragmentManager().findFragmentById(mFragmentView.getId());
        // Allow starting the add account only from the main menu, should it be moved to fragment itself ?
        if(!(fragment instanceof MainMenuFragment)) return false;

        Tools.swapFragment(this, SelectAuthFragment.class, SelectAuthFragment.TAG, null);
        return false;
    };

    /* Listener for the settings fragment */
    private final View.OnClickListener mSettingButtonListener = v -> {
        Fragment fragment = getSupportFragmentManager().findFragmentById(mFragmentView.getId());
        if(fragment instanceof MainMenuFragment){
            Tools.swapFragment(this, LauncherPreferenceFragment.class, SETTING_FRAGMENT_TAG, null);
        } else{
            // The setting button doubles as a home button now
            Tools.backToMainMenu(this);
        }
    };

    private final ExtraListener<Boolean> mLaunchGameListener = (key, value) -> {
        // PHONE-059: two home screens may be open (one stacked on the other); every one of them hears the press.
        // The one on screen last acts, so one press never starts two file checks.
        LauncherActivity front = sFront.get();
        if (front != null && front != this) return false;
        launchGame(true);
        return false;
    };

    /** PHONE-059: the home screen on screen last (the newest one until another comes to the front). */
    private static WeakReference<LauncherActivity> sFront = new WeakReference<>(null);
    /** PHONE-059: a start's file check runs, from the press until it ended; its progress line comes a moment later. */
    private static final java.util.concurrent.atomic.AtomicBoolean sStarting = new java.util.concurrent.atomic.AtomicBoolean();

    /** This home screen takes the Play presses and the starts that go on while the player is away. */
    private void toFront() {
        sFront = new WeakReference<>(this);
        gg.projects.mobile.join.JoinOutcome.setFilesStarter(this);
    }

    /**
     * Play: the checks, then the file check and the game. Projects fork (M18): a method of its own, so a
     * Projects start whose pack finished away from the home screen goes on with the game files there too
     * ({@link gg.projects.mobile.join.JoinOutcome.FilesStarter}). Returns true when the file check started.
     */
    private boolean launchGame(boolean pressed) {
        // Projects fork (M14): the play press confirms when the start goes ahead and rejects when it
        // is refused (the haptic and a short shake tell the truth, the toast says why). M18: none for a
        // start the app goes on with by itself while the player is away.
        View feedback = pressed ? gg.projects.mobile.ui.PlayButtons.playButtonOf(this) : null;
        if(ProgressLayout.hasProcesses() || sStarting.get()){
            gg.projects.mobile.ui.PlayButtons.reject(feedback);
            Toast.makeText(this, R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return false;
        }

        String selectedProfile = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE,"");
        if (LauncherProfiles.mainProfileJson == null || !LauncherProfiles.mainProfileJson.profiles.containsKey(selectedProfile)){
            gg.projects.mobile.ui.PlayButtons.reject(feedback);
            Toast.makeText(this, R.string.error_no_version, Toast.LENGTH_LONG).show();
            return false;
        }
        MinecraftProfile prof = LauncherProfiles.mainProfileJson.profiles.get(selectedProfile);
        if (prof == null || prof.lastVersionId == null || "Unknown".equals(prof.lastVersionId)){
            gg.projects.mobile.ui.PlayButtons.reject(feedback);
            Toast.makeText(this, R.string.error_no_version, Toast.LENGTH_LONG).show();
            return false;
        }

        if(mAccountSpinner.getSelectedAccount() == null){
            gg.projects.mobile.ui.PlayButtons.reject(feedback);
            Toast.makeText(this, R.string.no_saved_accounts, Toast.LENGTH_LONG).show();
            ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true);
            return false;
        }

        // Override whatever version is in use and replace it with lwjgl3ify if needed
        List<File> lwjgl3ifyJars = getMods("lwjgl3ify-3");
        if (!lwjgl3ifyJars.isEmpty()) {
            if (lwjgl3ifyJars.size() > 1) {
                // "Duplicate LWJGL3ify jars found, cannot launch."
                gg.projects.mobile.ui.PlayButtons.reject(feedback);
                Tools.dialogOnUiThread(this, R.string.global_error, R.string.mc_download_failed);
                return false;
            }

            File lwjgl3ifyJar = lwjgl3ifyJars.get(0);

            // If the version contains lwjgl3ify, its probably someone who knows what they're doing
            // so lets leave that alone
            if (!prof.lastVersionId.toLowerCase().contains("lwjgl3ify")) {
                try {
                    prof.lastVersionId = LWJGL3ifyUtils.installJson(lwjgl3ifyJar).id;
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
                LauncherProfiles.mainProfileJson.profiles.put(selectedProfile, prof);
                LauncherProfiles.write();


            }
            // We just installed a json, we need internet to download so we add super
            // basic detection whether lwjgl3ify assets were downloaded
            // (Projects fork: any account may download, offline ones too.)
            try {
                String jsonPath = LWJGL3ifyUtils.getJsonPath(LWJGL3ifyUtils.getProfileID(lwjgl3ifyJar));
                File lwjgl3ifyClientJar = new File(jsonPath.replace(".json", ".jar"));
                if (!lwjgl3ifyClientJar.exists()){
                    if (!isOnline(this)){
                        gg.projects.mobile.ui.PlayButtons.reject(feedback);
                        Tools.dialogOnUiThread(this, R.string.global_error, R.string.mc_download_failed);
                        return false;
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        String normalizedVersionId = AsyncMinecraftDownloader.normalizeVersionId(prof.lastVersionId);
        JMinecraftVersionList.Version mcVersion = AsyncMinecraftDownloader.getListedVersion(normalizedVersionId);

        // Do not load when is a modded version or older than minecraft 1.3 on demo account
        if (mAccountSpinner.getSelectedAccount().isDemo()) {
            boolean isOlderThan13 = true;

            if (mcVersion != null) {
                try {
                    isOlderThan13 = DateUtils.dateBefore(DateUtils.parseReleaseDate(mcVersion.releaseTime), 2012, 6, 22);
                } catch (ParseException ignored) {}
            }

            if (isOlderThan13) {
                gg.projects.mobile.ui.PlayButtons.reject(feedback);
                Tools.dialogOnUiThread(this, R.string.global_error, R.string.demo_versions_supported);
                return false;
            }
        }

        if (!sStarting.compareAndSet(false, true)) return false;
        boolean started = false;
        try {
            mAccountSpinner.notePlayed(); // SWIPE-M: the account order's "last play"
            gg.projects.mobile.ui.PlayButtons.confirm(feedback);
            new MinecraftDownloader().start(
                    this,
                    mcVersion,
                    normalizedVersionId,
                    new ContextAwareDoneListener(this, normalizedVersionId),
                    () -> sStarting.set(false)
            );
            started = true;
        } finally {
            if (!started) sStarting.set(false);
        }
        return true;
    }

    /** Projects fork (M18): the game files of a Projects start whose pack finished while the player was away. */
    @Override
    public boolean startFiles(String profileKey) {
        if (isFinishing() || isDestroyed()) return false;
        // The game process and the file check read the choice from disk.
        LauncherPreferences.DEFAULT_PREF.edit().putString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, profileKey).commit();
        return launchGame(false);
    }

    private final TaskCountListener mDoubleLaunchPreventionListener = taskCount -> {
        // Hide the notification that starts the game if there are tasks executing.
        // Prevents the user from trying to launch the game with tasks ongoing.
        if(taskCount > 0) {
            Tools.runOnUiThread(() ->
                    mNotificationManager.cancel(NotificationUtils.NOTIFICATION_ID_GAME_START)
            );
        }
    };

    private ActivityResultLauncher<String> mRequestNotificationPermissionLauncher;
    private ActivityResultLauncher<String> mRequestMicrophonePermissionLauncher;
    private WeakReference<Runnable> mRequestNotificationPermissionRunnable;
    private WeakReference<Runnable> mRequestMicrophonePermissionRunnable;

    @Override
    protected boolean shouldIgnoreNotch() {
        return getResources().getConfiguration().orientation == ORIENTATION_PORTRAIT;
    }

    @Override
    public boolean setFullscreen() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pojav_launcher);
        FragmentManager fragmentManager = getSupportFragmentManager();
        // If we don't have a back stack root yet...
        if(fragmentManager.getBackStackEntryCount() < 1) {
            // Manually add the first fragment to the backstack to get easily back to it
            // There must be a better way to handle the root though...
            // (artDev: No, there is not. I've spent days researching this for another unrelated project.)
            fragmentManager.beginTransaction()
                    .setReorderingAllowed(true)
                    .addToBackStack("ROOT")
                    .add(R.id.container_fragment, MainMenuFragment.class, null, "ROOT").commit();
        }


        IconCacheJanitor.runJanitor();
        mRequestNotificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isAllowed -> {
                    if(!isAllowed) handleNoNotificationPermission();
                    else {
                        Runnable runnable = Tools.getWeakReference(mRequestNotificationPermissionRunnable);
                        if(runnable != null) runnable.run();
                    }
                }
        );
        mRequestMicrophonePermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isAllowed -> {
                    if(!isAllowed) handleNoNotificationPermission();
                    else {
                        Runnable runnable = Tools.getWeakReference(mRequestMicrophonePermissionRunnable);
                        if(runnable != null) runnable.run();
                    }
                }
        );
        getWindow().setBackgroundDrawable(null);
        bindViews();
        // Projects fork (MOB-PARITY): a gold ring on the focused control for a keyboard or a gamepad.
        gg.projects.mobile.ui.FocusRing.attach(this);
        // TABLET-M: registered here, not in onStart: a screen made again after a rotation or a resize creates its view
        // during onStart, before a registration there (each onStart also added one more copy).
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(mFragmentCallbackListener, true);
        // Projects fork: no notification permission prompt at start. The event reminder's bell asks
        // for it when tapped, and Settings keeps upstream's "request notification permission" entry;
        // downloads keep running without it (Android lists the foreground service in its task manager).
        mNotificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ProgressKeeper.addTaskCountListener(mDoubleLaunchPreventionListener);
        ProgressKeeper.addTaskCountListener((mProgressServiceKeeper = new ProgressServiceKeeper(this)));

        mSettingsButton.setOnClickListener(mSettingButtonListener);
        ProgressKeeper.addTaskCountListener(mProgressLayout);
        ExtraCore.addExtraListener(ExtraConstants.BACK_PREFERENCE, mBackPreferenceListener);
        ExtraCore.addExtraListener(ExtraConstants.SELECT_AUTH_METHOD, mSelectAuthMethod);

        ExtraCore.addExtraListener(ExtraConstants.LAUNCH_GAME, mLaunchGameListener);
        // Projects fork (M18): a Projects start that ends its pack away from the home screen runs its file check here.
        toFront();

        new AsyncVersionList().getVersionList(versions -> ExtraCore.setValue(ExtraConstants.RELEASE_TABLE, versions), false);

        mInstallTracker = new ModloaderInstallTracker(this);

        mProgressLayout.observe(ProgressLayout.DOWNLOAD_MINECRAFT);
        mProgressLayout.observe(ProgressLayout.UNPACK_RUNTIME);
        mProgressLayout.observe(ProgressLayout.INSTALL_MODPACK);
        mProgressLayout.observe(ProgressLayout.AUTHENTICATE_MICROSOFT);
        mProgressLayout.observe(ProgressLayout.DOWNLOAD_VERSION_LIST);
        // Projects fork (M19): notification taps and projects:// links find this launcher.
        gg.projects.mobile.social.SocialRoutes.launcherCreated();
    }

    /** Projects fork (M19): back from a projects:// link or a friends notification (CLEAR_TOP). */
    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    /** Projects fork (M19): the place a notification or link asked for, once the fragments may change. */
    @Override
    protected void onPostResume() {
        super.onPostResume();
        gg.projects.mobile.social.SocialRoutes.consume(this);
        gg.projects.mobile.afk.ui.AfkRoutes.onLauncherShown(this); // AFK-M-UI: a notification's AFK screen, AFK back after a game
    }

    @Override
    protected void onResume() {
        super.onResume();
        toFront();
        ContextExecutor.setActivity(this);
        mInstallTracker.attach();
        // Projects fork: "Otomatik" follows the time zone and the phone's language; a change made
        // while the app was away (or on Android 13+'s "App languages" page) is taken in here.
        gg.projects.mobile.language.LanguageManager.apply(this);
        if (gg.projects.mobile.language.LanguageManager.outdated(this)) recreate();
        // Projects fork (CTRL-SAVE): back from the controls editor after "Kaydet ve çık": the save, with "Geri al".
        else gg.projects.mobile.controls.SavedLayoutNotice.showPending(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ContextExecutor.clearActivity();
        mInstallTracker.detach();
    }

    /** Projects fork: "Otomatik" means Turkish in Turkey; a new time zone may change the language. */
    private final android.content.BroadcastReceiver mTimeZoneReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, android.content.Intent intent) {
            gg.projects.mobile.language.LanguageManager.apply(LauncherActivity.this);
            if (gg.projects.mobile.language.LanguageManager.outdated(LauncherActivity.this)) recreate();
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        registerReceiver(mTimeZoneReceiver, new android.content.IntentFilter(android.content.Intent.ACTION_TIMEZONE_CHANGED));
        // Projects fork (M19): the friends' presence socket is open while the launcher is on screen.
        gg.projects.mobile.social.SocialService.get(this).uiStarted(this);
    }

    @Override
    protected void onStop() {
        super.onStop();
        unregisterReceiver(mTimeZoneReceiver);
        gg.projects.mobile.social.SocialService.get(this).uiStopped();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mProgressLayout.cleanUpObservers();
        ProgressKeeper.removeTaskCountListener(mProgressLayout);
        ProgressKeeper.removeTaskCountListener(mProgressServiceKeeper);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.BACK_PREFERENCE, mBackPreferenceListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.SELECT_AUTH_METHOD, mSelectAuthMethod);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.LAUNCH_GAME, mLaunchGameListener);
        gg.projects.mobile.join.JoinOutcome.clearFilesStarter(this);
        if (sFront.get() == this) sFront.clear();
        gg.projects.mobile.social.SocialRoutes.launcherDestroyed();

        getSupportFragmentManager().unregisterFragmentLifecycleCallbacks(mFragmentCallbackListener);
    }

    /** Custom implementation to feel more natural when a backstack isn't present */
    @Override
    public void onBackPressed() {
        MicrosoftLoginFragment fragment = (MicrosoftLoginFragment) getVisibleFragment(MicrosoftLoginFragment.TAG);
        if(fragment != null){
            if(fragment.canGoBack()){
                fragment.goBack();
                return;
            }
        }

        // Check if we are at the root then
        if(getVisibleFragment("ROOT") != null){
            finish();
        }

        super.onBackPressed();
    }

    @Override
    public void onAttachedToWindow() {
        LauncherPreferences.computeNotchSize(this);
    }

    @SuppressWarnings("SameParameterValue")
    private Fragment getVisibleFragment(String tag){
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(tag);
        if(fragment != null && fragment.isVisible()) {
            return fragment;
        }
        return null;
    }

    @SuppressWarnings("unused")
    private Fragment getVisibleFragment(int id){
        Fragment fragment = getSupportFragmentManager().findFragmentById(id);
        if(fragment != null && fragment.isVisible()) {
            return fragment;
        }
        return null;
    }

    private void checkNotificationPermission() {
        if(LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK ||
            checkForNotificationPermission()) {
            return;
        }

        if(ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.POST_NOTIFICATIONS)) {
            showNotificationPermissionReasoning();
            return;
        }
        askForNotificationPermission(null);
    }

    private void showNotificationPermissionReasoning() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.notification_permission_dialog_title)
                .setMessage(R.string.notification_permission_dialog_text)
                .setPositiveButton(android.R.string.ok, (d, w) -> askForNotificationPermission(null))
                .setNegativeButton(android.R.string.cancel, (d, w)-> handleNoNotificationPermission())
                .show();
    }

    private void handleNoNotificationPermission() {
        LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK = true;
        LauncherPreferences.DEFAULT_PREF.edit()
                .putBoolean(LauncherPreferences.PREF_KEY_SKIP_NOTIFICATION_CHECK, true)
                .apply();
        Toast.makeText(this, R.string.notification_permission_toast, Toast.LENGTH_LONG).show();
    }

    public boolean checkForNotificationPermission() {
        return Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_DENIED;
    }
    public boolean checkForMicrophonePermission() {
        return ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_DENIED;
    }

    public void askForNotificationPermission(Runnable onSuccessRunnable) {
        if(Build.VERSION.SDK_INT < 33) return;
        if(onSuccessRunnable != null) {
            mRequestNotificationPermissionRunnable = new WeakReference<>(onSuccessRunnable);
        }
        mRequestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    public void askForMicrophonePermission(Runnable onSuccessRunnable) {
        if(onSuccessRunnable != null) {
            mRequestMicrophonePermissionRunnable = new WeakReference<>(onSuccessRunnable);
        }
        mRequestMicrophonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
    }

    /** Stuff all the view boilerplate here */
    private void bindViews(){
        mRoot = findViewById(R.id.projects_launcher_root);
        mFragmentView = findViewById(R.id.container_fragment);
        mSettingsButton = findViewById(R.id.setting_button);
        mFriendsPill = findViewById(R.id.projects_friends_pill);
        mTopBar = findViewById(R.id.projects_top_bar);
        mAccountSpinner = findViewById(R.id.account_spinner);
        mProgressLayout = findViewById(R.id.progress_layout);
    }
}
