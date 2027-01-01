package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.runOnUiThread;

import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.CustomControlsActivity;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.modloaders.LWJGL3ifyUtils;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.util.List;

import gg.projects.mobile.ui.ProjectsHomeCard;

/** TABLET-M: the home lays a wide window out itself (layout-w600dp, layout-w840dp-h480dp), no centred column. */
public class MainMenuFragment extends Fragment implements gg.projects.mobile.ui.FullWidth {
    public static final String TAG = "MainMenuFragment";

    private mcVersionSpinner mVersionSpinner;
    private ProjectsHomeCard mProjectsCard;
    private gg.projects.mobile.social.ui.SocialHomeRow mSocialRow;
    // AFKPLUS-M: 7/24 Bulut's row (players with cloud accounts) or its menu entry.
    private gg.projects.mobile.cloud.ui.CloudHomeRow mCloudRow;
    // AFK-M-UI: phone AFK's row (players with AFK accounts on this phone) or its menu entry.
    private gg.projects.mobile.afk.ui.AfkHomeRow mAfkRow;
    // Projects fork: the event reminder's bell asks for the notification permission when it is tapped.
    private final ActivityResultLauncher<String> mNotificationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (mProjectsCard != null) mProjectsCard.onNotificationPermission(granted);
            });

    private gg.projects.mobile.season.SeasonClock mSeasonClock;

    public MainMenuFragment(){
        super(R.layout.fragment_launcher);
    }

    @Override
    public boolean fillsWindow() {
        return true;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Button mCustomControlButton = view.findViewById(R.id.custom_control_button);

        ImageButton mEditProfileButton = view.findViewById(R.id.edit_profile_button);
        Button mPlayButton = view.findViewById(R.id.play_button);
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);

        // MOB-POLISH: the wiki and Discord live in the Projects card's community row (HOME1), with the
        // forum and the social accounts Studio publishes.
        mCustomControlButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        // MOB-POLISH: the .jar installer, the log to share and the game folder are tools in Ayarlar
        // (LauncherPreferenceFragment.setupTools); "Özel kontroller" stays here, the touch player's own tool.
        mEditProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));

        // Projects fork: Play starts the game. Upstream first asked about Sodium with a single
        // button that deleted every Sodium-looking jar (pack files included) before starting; Sodium
        // is now held off where it cannot run, and a start it breaks is caught afterwards
        // (gg.projects.mobile.launch.SodiumFallback).
        // AFK-M-UI: the chosen name AFK on this phone asks first ("AFK'yı durdur ve oyna", "AFK açık kalsın").
        mPlayButton.setOnClickListener(v -> gg.projects.mobile.afk.ui.AfkPlayGate.check(this, mPlayButton, () -> {
            // Projects fork (M16): the Projects profile always starts through its join, like "Projects'e
            // katıl": the pack is installed and in step first, so OYNA never starts it as plain vanilla
            // (a profile that had not joined yet showed the newest release and started without the
            // pack). This also covers REVIEW1 A2 (Sodium held off but its jars still in place).
            String current = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, "");
            if (gg.projects.mobile.join.ProjectsProfile.KEY.equals(current)) {
                mProjectsCard.playThroughJoin(mPlayButton);
                return;
            }
            // Projects fork (M18): a loader profile of the player's own without mods (upstream's "Fabric"
            // profile) asks once whether Projects, which has the mods, was meant.
            if (mProjectsCard.offerProjectsInstead(mPlayButton)) return;
            ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
        }));
        // Projects fork (M14): OYNA's gold face in its socket; the launch check confirms or rejects
        // the press (LauncherActivity). The tool rows are clipped to their rounded group.
        gg.projects.mobile.ui.PlayButtons.decoratePlay(mPlayButton);
        View menuGroup = view.findViewById(R.id.projects_menu_group);
        if (menuGroup != null) menuGroup.setClipToOutline(true);


        // Projects fork (M18): a new install plays Projects: its profile is there and chosen from the first
        // start (upstream's default profile, plain vanilla, was the only one and so Play's choice).
        if (gg.projects.mobile.join.ProjectsProfile.seedOnce(LauncherPreferences.DEFAULT_PREF,
                gg.projects.mobile.join.DefaultProfiles.recommended())) {
            mVersionSpinner.reloadProfiles();
            int projects = mVersionSpinner.getProfileAdapter().resolveProfileIndex(gg.projects.mobile.join.ProjectsProfile.KEY);
            if (projects >= 0) mVersionSpinner.setProfileSelection(projects);
        }

        mProjectsCard = new ProjectsHomeCard(this, view, mVersionSpinner, mPlayButton, mNotificationPermission);
        mSeasonClock = new gg.projects.mobile.season.SeasonClock(requireActivity());
        // Projects fork (M19): the "Arkadaşlar" row (friends on Projects, a crew call, an invite).
        mSocialRow = new gg.projects.mobile.social.ui.SocialHomeRow(this, view);
        mCloudRow = new gg.projects.mobile.cloud.ui.CloudHomeRow(this, view);
        mAfkRow = new gg.projects.mobile.afk.ui.AfkHomeRow(this, view);
        // Projects fork: "Tekrar başlat" after Sodium kept the game from starting. FIX2: the game closed for
        // "Bağlan" while it ran: the start goes into that server.
        // The request goes to the home card, whose next resumed instance takes it: the launcher turns to portrait
        // after the game's landscape and is made again meanwhile (seen on the emulator).
        final gg.projects.mobile.launch.ConnectTarget connect = gg.projects.mobile.launch.ProjectsRelaunch.takeConnect(requireActivity());
        if (connect != null) {
            if (connect.projects) gg.projects.mobile.ui.ProjectsHomeCard.requestJoin();
            else gg.projects.mobile.ui.ProjectsHomeCard.requestServer(connect);
        } else if (gg.projects.mobile.launch.ProjectsRelaunch.take(requireActivity())) view.postDelayed(() -> startAgain(40), 500);
        else if (gg.projects.mobile.launch.ProjectsRelaunch.takeMods(requireActivity())) view.post(() -> { if (isAdded()) mProjectsCard.openMods(); });



        // Upstream's hidden way to the gamepad mapper (a long press on its "News" button) stays on the
        // controls row, where it belongs.
        mCustomControlButton.setOnLongClickListener((v)->{
            Tools.swapFragment(requireActivity(), GamepadMapperFragment.class, GamepadMapperFragment.TAG, null);
            return true;
        });
    }

    /**
     * Starts the profile that just failed again: the Projects profile through its join (the sync
     * takes Sodium out first). Waits for the start-up unpacking, which Play would refuse to overlap.
     */
    private void startAgain(int triesLeft) {
        if (!isAdded() || getView() == null) return;
        if (com.kdt.mcgui.ProgressLayout.hasProcesses() && triesLeft > 0) {
            getView().postDelayed(() -> startAgain(triesLeft - 1), 300);
            return;
        }
        String current = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, "");
        if (gg.projects.mobile.join.ProjectsProfile.KEY.equals(current)) mProjectsCard.joinNow();
        else ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
    }


    @Override
    public void onResume() {
        super.onResume();
        mVersionSpinner.reloadProfiles();
        mProjectsCard.onResume();
        mSocialRow.onResume();
        mCloudRow.onResume();
        mAfkRow.onResume();
        mSeasonClock.start();
        gameDeath();
    }

    /** PHONE-061: a game the phone took away (its memory) left no exit screen: said here, once. */
    private void gameDeath() {
        final android.content.Context app = requireContext().getApplicationContext();
        net.kdt.pojavlaunch.PojavApplication.sExecutorService.execute(() -> {
            final gg.projects.mobile.launch.EndInspector.Ending ending = gg.projects.mobile.launch.GameDeath.look(app);
            if (ending == null) return;
            runOnUiThread(() -> {
                if (isAdded() && isResumed()) gg.projects.mobile.launch.EndSteps.show(requireActivity(), ending, null);
            });
        });
    }

    @Override
    public void onPause() {
        super.onPause();
        mProjectsCard.onPause();
        mSocialRow.onPause();
        mCloudRow.onPause();
        mAfkRow.onPause();
        mSeasonClock.stop();
    }
}
