package gg.projects.mobile.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.TouchDelegate;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.kdt.mcgui.ProgressLayout;
import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.PojavProfile;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import gg.projects.mobile.ProjectsContent;
import gg.projects.mobile.content.DefaultVersion;
import gg.projects.mobile.content.FeedStatus;
import gg.projects.mobile.content.HomeContent;
import gg.projects.mobile.content.LauncherConfig;
import gg.projects.mobile.content.NewsFeed;
import gg.projects.mobile.content.NewsSeen;
import gg.projects.mobile.content.NewsText;
import gg.projects.mobile.content.PackState;
import gg.projects.mobile.content.Snapshot;
import gg.projects.mobile.controls.KeyFix;
import gg.projects.mobile.controls.KeyFixer;
import gg.projects.mobile.join.DefaultProfiles;
import gg.projects.mobile.join.JoinOutcome;
import gg.projects.mobile.join.NotifyAsk;
import gg.projects.mobile.join.PlayChoice;
import gg.projects.mobile.join.ProjectsJoin;
import gg.projects.mobile.join.ProjectsProfile;
import gg.projects.mobile.join.SyncNotice;
import gg.projects.mobile.mods.Motion;
import gg.projects.mobile.mods.ModsSummary;
import gg.projects.mobile.mods.ProjectsModsFragment;
import gg.projects.mobile.reminders.EventReminders;
import gg.projects.mobile.reminders.Reminders;

/**
 * The Projects card at the top of the main menu: the notice (Studio's maintenance, else an active
 * problem on the status page), the latest news (Studio's signed content and the Discord bot's
 * feed, merged as on the desktop), the event card with its countdown and "Hatırlat" bell, the
 * newest patch notes, the "Modlar" row and the "Projects'e katıl" action. A small gold dot marks
 * news the player has not seen yet.
 *
 * <p>Re-binding with the same content changes nothing on screen. When something changes, sections
 * that come or go fade in place while the rest glides, and a block that shows something else
 * cross-fades in place ({@link CardMotion}); with animations off everything just appears.
 *
 * <p>M17: the story falls back to Minecraft's own newest update when there is no Projects story
 * (never the patch notes tile or the event card, never a "new" dot); a live event on the server
 * offers "Katıl" where the bell goes; an options.txt saved before 0.1.6 with the mods' clashing keys
 * or without a push-to-talk key gets a one-tap fix, offered once ({@link KeyFixer}), with "Geri al"
 * ({@link UndoBar}); and the
 * card is the home screen of {@link JoinOutcome}: a start that ended while the player was away
 * shows its failure, or Play ready, when the player is back.
 */
public final class ProjectsHomeCard implements ProjectsContent.Listener, ProjectsUi.BellHandler, JoinOutcome.Home {
    /** M17: the key fix was offered on the home card once (fixed, set aside, or seen before a game). */
    private static final String KEY_FIX_OFFERED = "projects_keyfix_offered";
    /** M18: Android's notification question came with a Projects start once (asked at most once). */
    private static final String KEY_START_NOTIFY_ASKED = "projects_start_notifications_asked";
    /**
     * M18: the button whose start waits for the answer to that question (0: none, else one of the
     * {@code START_FROM_*}); static, as the card may be built again while Android asks.
     */
    private static int sStartAfterPermission;
    private static final int START_FROM_PLAY = 1;
    private static final int START_FROM_JOIN = 2;
    private static final int START_FROM_EVENT = 3;
    /**
     * M18 (0.1.9): the home card's own notification question was answered or set aside. A tester who
     * updated with everything downloaded opened the app looking for the question, saw none (it came only
     * with the first Projects start) and allowed notifications in Android's settings himself.
     */
    private static final String KEY_NOTIFY_OFFER_DONE = "projects_notify_offer_done";
    /** M18 (0.1.9): Android's question was opened from that card (static: the card may be built again meanwhile). */
    private static boolean sOfferAsked;
    /** M19: "Katıl" on the friends screens: the next home screen starts Projects as "Projects'e katıl" does. */
    private static boolean sJoinRequested;
    /** M19: when it was asked for; a home screen coming back much later (another app, hours on) does not start it. */
    private static long sJoinRequestedAt;
    /** M19: the card on screen now, if any (main thread only). */
    @Nullable
    private static ProjectsHomeCard sResumedCard;
    /** FIX2: "Bağlan" to another server: the next home screen starts Play's profile into it. */
    @Nullable
    private static gg.projects.mobile.launch.ConnectTarget sServerRequested;
    private static long sServerRequestedAt;

    /**
     * M19: a friend's or the crew's "Katıl" (after its question): the home screen comes back and starts
     * the Projects profile through its join, with every check "Projects'e katıl" makes. Asked on the home
     * screen itself (its friends row), the start begins at once.
     */
    public static void requestJoin() {
        sJoinRequested = true;
        sJoinRequestedAt = android.os.SystemClock.elapsedRealtime();
        ProjectsHomeCard card = sResumedCard;
        if (card != null && card.mResumed && card.mFragment.isAdded() && card.mFragment.getView() != null) {
            card.startRequestedJoin();
        }
    }

    /**
     * The request stays until a home screen that is still on screen takes it (FIX2: the launcher opened by a
     * game that closed for "Bağlan" turns from landscape to portrait and is made again meanwhile), and it waits
     * for the home screen's own tasks (as "Tekrar başlat" does).
     */
    private void startRequestedJoin() {
        mJoinButton.postDelayed(() -> {
            if (!sJoinRequested || !mResumed || !mFragment.isAdded() || mFragment.getView() == null) return;
            if (requestWaits(sJoinRequestedAt)) {
                startRequestedJoin();
                return;
            }
            sJoinRequested = false;
            join(mJoinButton);
        }, 350);
    }

    /** A requested start waits while the home screen's tasks run, at most 15 s after it was asked for. */
    private static boolean requestWaits(long askedAt) {
        return (ProjectsJoin.isBusy() || ProgressLayout.hasProcesses())
                && android.os.SystemClock.elapsedRealtime() - askedAt < 15_000;
    }

    /**
     * FIX2: "Bağlan" to another server (a call or an invite that shares its address): the home screen
     * comes back and starts the profile Play would start, joining that server at once (the desktop's
     * choice: the selected instance). The Projects profile goes through its join, as Play does.
     */
    public static void requestServer(gg.projects.mobile.launch.ConnectTarget target) {
        sServerRequested = target;
        sServerRequestedAt = android.os.SystemClock.elapsedRealtime();
        ProjectsHomeCard card = sResumedCard;
        if (card != null && card.mResumed && card.mFragment.isAdded() && card.mFragment.getView() != null) {
            card.startRequestedServer();
        }
    }

    /** As {@link #startRequestedJoin}: taken by a home screen still on screen, after its own tasks. */
    private void startRequestedServer() {
        mPlayButton.postDelayed(() -> {
            gg.projects.mobile.launch.ConnectTarget target = sServerRequested;
            if (target == null || !mResumed || !mFragment.isAdded() || mFragment.getView() == null) return;
            if (requestWaits(sServerRequestedAt)) {
                startRequestedServer();
                return;
            }
            sServerRequested = null;
            startServer(target);
        }, 350);
    }

    /** FIX2: Play's profile, into {@code target} (written down for the game's process, which reads it at its start). */
    public void startServer(gg.projects.mobile.launch.ConnectTarget target) {
        if (target.projects) {
            joinNow();
            return;
        }
        FragmentActivity activity = mFragment.requireActivity();
        if (ProjectsJoin.isBusy() || ProgressLayout.hasProcesses()) {
            PlayButtons.reject(mPlayButton);
            Toast.makeText(activity, ProjectsJoin.isBusy() ? R.string.projects_join_busy : R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return;
        }
        gg.projects.mobile.launch.ConnectTarget.setPending(LauncherPreferences.DEFAULT_PREF, target, System.currentTimeMillis());
        String current = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, "");
        if (ProjectsProfile.KEY.equals(current)) {
            playThroughJoin(mPlayButton);
        } else {
            ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
        }
    }

    /** M19: Android's notification question came already (the home card's or the first start's). */
    public static boolean notificationsAskedBefore() {
        return LauncherPreferences.DEFAULT_PREF != null
                && LauncherPreferences.DEFAULT_PREF.getBoolean(KEY_START_NOTIFY_ASKED, false);
    }

    /** M19: the friends screen asked: the home card's question and the first start's are answered too. */
    public static void markNotificationsAnswered() {
        if (LauncherPreferences.DEFAULT_PREF == null) return;
        LauncherPreferences.DEFAULT_PREF.edit().putBoolean(KEY_NOTIFY_OFFER_DONE, true)
                .putBoolean(KEY_START_NOTIFY_ASKED, true).apply();
    }
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    /** M17: a fix made while no home screen was there to show it; the next one shows it with "Geri al". */
    @Nullable
    private static KeyFixer.Applied sUnshownFix;
    private static final int SKELETON = 0;
    private static final int CONTENT = 1;
    private static final int MESSAGE = 2;

    /** While a status notice is on screen the card asks again at most this often... */
    private static final long STATUS_RECHECK_MS = 5 * 60_000L;
    /** ...and once more this long before it would expire (the bot renews it while the problem lasts)... */
    private static final long STATUS_RECHECK_BEFORE_EXPIRY_MS = 60_000L;
    /** ...but never sooner than this (the content is cached for a minute). */
    private static final long STATUS_RECHECK_MIN_MS = 60_000L;
    private static final long DOT_FADE_MS = 200;

    private final Fragment mFragment;
    private final mcVersionSpinner mVersionSpinner;
    private final View mPlayButton;
    @Nullable
    private final ActivityResultLauncher<String> mNotificationPermission;

    private final ViewGroup mSceneRoot;
    private final TextView mStatus;
    private final View mNotice;
    private final ImageView mNoticeIcon;
    private final TextView mNoticeTitle;
    private final TextView mNoticeMessage;
    private final TextView mNoticeLink;
    private final View mSkeleton;
    private final View mNews;
    private final CoverView mNewsCover;
    private final TextView mNewsCategory;
    private final View mNewsDot;
    private final TextView mNewsDate;
    private final TextView mNewsTitle;
    private final TextView mNewsSummary;
    private final View mEvent;
    private final TextView mEventLabel;
    private final TextView mEventMore;
    private final ImageView mEventCaret;
    private final TextView mEventTitle;
    private final TextView mEventWhen;
    private final ReminderBellView mEventBell;
    private final View mPatch;
    private final View mPatchDot;
    private final TextView mPatchMeta;
    private final View mPatchWhenRow;
    private final TextView mPatchRead;
    private final TextView mPatchTitle;
    private final LinearLayout mPatchLines;
    /** HOME1: the community row, and the links it shows (rebuilt only when they change). */
    private final LinearLayout mLinks;
    @Nullable
    private String mLinksShown;
    private final View mMessage;
    private final TextView mMessageTitle;
    private final TextView mMessageBody;
    private final Button mJoinButton;
    private final Button mSecondaryButton;
    private final View mModsRow;
    private final TextView mModsCount;
    private final View mModsBadge;
    private final Drawable mAllNewsDot;
    // M17: the key fix's offer, the event's "Katıl" and the undo bar over the play bar.
    private final View mKeyFix;
    private final TextView mKeyFixTitle;
    private final TextView mKeyFixBody;
    private final Button mKeyFixButton;
    private final View mKeyFixClose;
    // M18 (0.1.9): the notification question on the card, while it is due on this visit.
    private final View mNotifyOffer;
    private final Button mNotifyOfferAllow;
    private final View mNotifyOfferClose;
    private boolean mNotifyOfferDue;
    private final View mEventActions;
    private final Button mEventJoin;
    @Nullable
    private final UndoBar mUndoBar;
    /** APK-UPD: the app's own update. */
    private final UpdateCard mUpdateCard;
    /** M17: what the key fix would change now, while the card offers it (null: no offer). */
    @Nullable
    private List<KeyFix.Change> mKeyFixPlan;
    private int mKeyFixToken;

    private Snapshot mSnapshot;
    private HomeContent mHome;
    private boolean mRefreshing;
    private int mModsToken;
    @Nullable
    private ModsSummary mModsSummary;
    private boolean mResumed;

    /** What is on screen: the card's structure and each block's identity. */
    private String mStructure;
    private String mNoticeShown;
    private String mNewsShown;
    private String mEventShown;
    private String mPatchShown;
    private String mKeyFixShown;
    @Nullable
    private HomeContent.Event mEventBound;
    private int mEventCount;
    private String mPatchLinesShown;
    /** The notice's backing drawable (the layout starts with the maintenance one). */
    private int mNoticeBackground = R.drawable.projects_maintenance_background;
    /** The news whose dot is on screen (shown, or faded out while it keeps its room). */
    @Nullable
    private String mNewsDotItem;
    @Nullable
    private String mPatchDotItem;
    /** The recommended Minecraft version the default profile was last checked against. */
    @Nullable
    private String mRecommendedChecked;
    /** A bell that waits for the notification permission. */
    @Nullable
    private PendingBell mPendingBell;

    private final Runnable mTick = this::tick;
    private final Runnable mStatusExpiry = () -> render(System.currentTimeMillis());
    private final Runnable mStatusRecheck = this::recheckStatus;
    private final Runnable mSeenChanged = this::onSeenChanged;

    /** Keeps the join button in its "preparing" state until the running join finishes. */
    private final Runnable mBusyWatcher = new Runnable() {
        @Override
        public void run() {
            if (ProjectsJoin.isBusy()) mJoinButton.postDelayed(this, 400);
            else setJoining(false);
        }
    };

    /** Turns the join button to "Hazırlanıyor" once the sheen of the accepted press has crossed it. */
    private final Runnable mShowJoining = () -> {
        if (ProjectsJoin.isBusy()) setJoining(true);
    };

    /** A join runs (its "Hazırlanıyor" shows on the join button, or on OYNA while the Projects profile is chosen). */
    private boolean mJoining;

    /** Decision 26 (0.4.5): another profile chosen brings "Projects'e katıl" back; Projects itself hides it. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mProfileChanged = (prefs, key) -> {
        if (LauncherPreferences.PREF_KEY_CURRENT_PROFILE.equals(key)) applyJoinState();
    };

    private static final class PendingBell {
        final ReminderBellView bell;
        final HomeContent.Event event;

        PendingBell(ReminderBellView bell, HomeContent.Event event) {
            this.bell = bell;
            this.event = event;
        }
    }

    public ProjectsHomeCard(Fragment fragment, View root, mcVersionSpinner versionSpinner, View playButton,
                            @Nullable ActivityResultLauncher<String> notificationPermission) {
        mFragment = fragment;
        mVersionSpinner = versionSpinner;
        mPlayButton = playButton;
        mNotificationPermission = notificationPermission;
        View card = root.findViewById(R.id.projects_card);
        SeasonHead.wear(card, card.findViewById(R.id.projects_card_head));
        mSceneRoot = card.getParent() instanceof ViewGroup ? (ViewGroup) card.getParent() : (ViewGroup) card;
        mStatus = root.findViewById(R.id.projects_status);
        mNotice = root.findViewById(R.id.projects_maintenance);
        mNoticeIcon = root.findViewById(R.id.projects_maintenance_icon);
        mNoticeTitle = root.findViewById(R.id.projects_maintenance_title);
        mNoticeMessage = root.findViewById(R.id.projects_maintenance_message);
        mNoticeLink = root.findViewById(R.id.projects_maintenance_link);
        // A text link in bone with its underline, never gold (TASTE-2: gold stays on OYNA).
        mNoticeLink.setPaintFlags(mNoticeLink.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        mSkeleton = root.findViewById(R.id.projects_skeleton);
        mNews = root.findViewById(R.id.projects_news);
        mNewsCover = root.findViewById(R.id.projects_news_cover);
        mNewsCategory = root.findViewById(R.id.projects_news_category);
        mNewsDot = root.findViewById(R.id.projects_news_dot);
        mNewsDate = root.findViewById(R.id.projects_news_date);
        mNewsTitle = root.findViewById(R.id.projects_news_title);
        mNewsSummary = root.findViewById(R.id.projects_news_summary);
        mEvent = root.findViewById(R.id.projects_event);
        mEventLabel = root.findViewById(R.id.projects_event_label);
        mEventMore = root.findViewById(R.id.projects_event_more);
        mEventCaret = root.findViewById(R.id.projects_event_caret);
        mEventTitle = root.findViewById(R.id.projects_event_title);
        mEventWhen = root.findViewById(R.id.projects_event_when);
        mEventBell = root.findViewById(R.id.projects_event_bell);
        mPatch = root.findViewById(R.id.projects_patch);
        mPatchDot = root.findViewById(R.id.projects_patch_dot);
        mPatchMeta = root.findViewById(R.id.projects_patch_meta);
        mPatchWhenRow = root.findViewById(R.id.projects_patch_when_row);
        mPatchRead = root.findViewById(R.id.projects_patch_read);
        mPatchTitle = root.findViewById(R.id.projects_patch_title);
        mPatchLines = root.findViewById(R.id.projects_patch_lines);
        mLinks = root.findViewById(R.id.projects_links);
        mMessage = root.findViewById(R.id.projects_message);
        mMessageTitle = root.findViewById(R.id.projects_message_title);
        mMessageBody = root.findViewById(R.id.projects_message_body);
        mJoinButton = root.findViewById(R.id.projects_join_button);
        mSecondaryButton = root.findViewById(R.id.projects_secondary_button);
        mModsRow = root.findViewById(R.id.projects_mods_row);
        mModsCount = root.findViewById(R.id.projects_mods_row_count);
        mModsBadge = root.findViewById(R.id.projects_mods_row_badge);
        mKeyFix = root.findViewById(R.id.projects_keyfix);
        mKeyFixTitle = root.findViewById(R.id.projects_keyfix_title);
        mKeyFixBody = root.findViewById(R.id.projects_keyfix_body);
        mKeyFixButton = root.findViewById(R.id.projects_keyfix_fix);
        mKeyFixClose = root.findViewById(R.id.projects_keyfix_close);
        mNotifyOffer = root.findViewById(R.id.projects_notify_offer);
        mNotifyOfferAllow = root.findViewById(R.id.projects_notify_offer_allow);
        mNotifyOfferClose = root.findViewById(R.id.projects_notify_offer_close);
        mEventActions = root.findViewById(R.id.projects_event_actions);
        mEventJoin = root.findViewById(R.id.projects_event_join);
        mUndoBar = root instanceof androidx.constraintlayout.widget.ConstraintLayout
                ? UndoBar.attach((androidx.constraintlayout.widget.ConstraintLayout) root, R.id._background_display_view) : null;

        Context context = root.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        // TABLET-M: 200 dp on a phone, taller in a wide column (values-w600dp).
        mNewsCover.setMaxCoverHeight(context.getResources().getDimensionPixelSize(R.dimen.projects_home_cover_max));
        // The bell's box ends 4 dp from the card's edge; its icon moves 7 dp toward it, under the
        // sections' carets (all centred 21 dp from the card's edge).
        mEventBell.setIconShift(7 * density);
        // MOB-POLISH: "Projects'e katıl" is a quiet chamfered action with the gold play mark of the
        // event's "Katıl"; OYNA below is the one gold button (two gold buttons on one screen were two
        // loud things). Every tappable part of the card presses (sections barely move, buttons sink to
        // 96%) with a haptic.
        mJoinButton.setBackground(ChamferDrawable.secondary(context));
        Press.attach(mJoinButton, Press.Style.BUTTON);
        mJoinButton.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> hugStartMark(mJoinButton));
        mSecondaryButton.setBackground(ChamferDrawable.secondary(context));
        Press.attach(mSecondaryButton, Press.Style.BUTTON);
        // The sections under the actions: a hairline along the top instead of a raised box of their own
        // (no cards inside the card); a section that opens something gets the card's ripple.
        mModsRow.setBackground(SectionDrawable.pressable(context));
        setSectionPressable(mEvent, false);
        setSectionPressable(mPatch, false);
        mLinks.setBackground(SectionDrawable.divider(context));
        Press.attach(mModsRow, Press.Style.ROW);
        Press.attach(mNews, Press.Style.CARD);
        Press.attach(mEvent, Press.Style.ROW);
        Press.attach(mPatch, Press.Style.ROW);
        Press.attach(mNotice, Press.Style.CARD);
        Press.attach(mEventMore, Press.Style.BUTTON);
        Press.attach(mEventBell, Press.Style.ICON);
        mAllNewsDot = ContextCompat.getDrawable(context, R.drawable.projects_news_dot);
        // M17: the offer's button and the event's "Katıl" are quiet outlined actions inside raised
        // blocks (OYNA stays the one loud thing); they press like every button.
        mKeyFixButton.setBackground(ChamferDrawable.outlined(context));
        Press.attach(mKeyFixButton, Press.Style.BUTTON);
        Press.attach(mKeyFixClose, Press.Style.ICON);
        mEventJoin.setBackground(ChamferDrawable.outlined(context));
        Press.attach(mEventJoin, Press.Style.BUTTON);
        mKeyFixButton.setOnClickListener(v -> fixKeys());
        mKeyFixClose.setOnClickListener(v -> setKeyFixAside());
        // M18 (0.1.9): the notification question looks and presses like the key fix's offer.
        mNotifyOfferAllow.setBackground(ChamferDrawable.outlined(context));
        Press.attach(mNotifyOfferAllow, Press.Style.BUTTON);
        Press.attach(mNotifyOfferClose, Press.Style.ICON);
        mNotifyOfferAllow.setOnClickListener(v -> allowNotificationsFromOffer());
        mNotifyOfferClose.setOnClickListener(v -> setNotifyOfferAside());
        // AFK-M-UI: a join plays the chosen account; its name AFK on this phone asks first (gg.projects.mobile.afk.ui.AfkPlayGate).
        mEventJoin.setOnClickListener(v -> gg.projects.mobile.afk.ui.AfkPlayGate.check(mFragment, mEventJoin, () -> join(mEventJoin)));
        mJoinButton.setOnClickListener(v -> gg.projects.mobile.afk.ui.AfkPlayGate.check(mFragment, mJoinButton, () -> join(mJoinButton)));
        mModsRow.setOnClickListener(v -> openMods());
        mEvent.setOnClickListener(v -> openEvent());
        mEventMore.setOnClickListener(v -> showOtherEvents());
        // The small "+N etkinlik" pill gets a full-size touch area without growing the card.
        mEvent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateMoreTouchArea());
        mUpdateCard = new UpdateCard(fragment, root, mSceneRoot);
    }

    /** Extends the "+N etkinlik" pill's touch area to the 48 dp minimum within the event block. */
    private void updateMoreTouchArea() {
        if (mEventMore.getVisibility() != View.VISIBLE || mEventMore.getWidth() == 0) {
            mEvent.setTouchDelegate(null);
            return;
        }
        Rect area = new Rect();
        mEventMore.getHitRect(area);
        View row = (View) mEventMore.getParent();
        area.offset(row.getLeft(), row.getTop());
        int min = Math.round(48 * mEvent.getResources().getDisplayMetrics().density);
        area.inset(-Math.max(0, (min - area.width() + 1) / 2), -Math.max(0, (min - area.height() + 1) / 2));
        mEvent.setTouchDelegate(new TouchDelegate(area, mEventMore));
    }

    public void onResume() {
        mResumed = true;
        mRecommendedChecked = null;
        // Shown afresh: a dot that went out since (the news list was visited) leaves no gap.
        mNewsDotItem = null;
        mPatchDotItem = null;
        NewsSeenStore.addListener(mSeenChanged);
        ProjectsContent.addListener(this);
        ProjectsContent.refresh(mFragment.requireContext(), false);
        // APK-UPD: the update block from the kept channel file, and the day's check when it is due.
        mUpdateCard.onResume();
        LauncherPreferences.DEFAULT_PREF.registerOnSharedPreferenceChangeListener(mProfileChanged);
        setJoining(ProjectsJoin.isBusy());
        // A reminder whose moment came while notifications were off is told now.
        Reminders.tellInApp(mFragment.requireContext());
        // M17: a start that ended while the player was away says how it went; a key fix asked for
        // in the game is made now that the game is closed, or offered once.
        JoinOutcome.homeResumed(mFragment.requireContext(), this);
        checkKeyFix();
        // M18 (0.1.9): the notification question, until it is answered (also from Android's settings).
        boolean offer = notifyOfferDue(mFragment.requireContext());
        if (offer != mNotifyOfferDue) {
            mNotifyOfferDue = offer;
            render(System.currentTimeMillis());
        }
        // M19: "Katıl" from the friends screens, once the home screen has settled (only when just asked for).
        sResumedCard = this;
        if (sJoinRequested) {
            if (android.os.SystemClock.elapsedRealtime() - sJoinRequestedAt < 30_000) startRequestedJoin();
            else sJoinRequested = false;
        }
        // FIX2: "Bağlan" to another server (the friends screens, or the launcher a closed game opened).
        if (sServerRequested != null) {
            if (android.os.SystemClock.elapsedRealtime() - sServerRequestedAt < 30_000) startRequestedServer();
            else sServerRequested = null;
        }
    }

    /** An article was opened somewhere: its dot goes out. */
    private void onSeenChanged() {
        if (mFragment.isAdded()) render(System.currentTimeMillis());
    }

    public void onPause() {
        mResumed = false;
        if (sResumedCard == this) sResumedCard = null;
        JoinOutcome.homePaused(this);
        LauncherPreferences.DEFAULT_PREF.unregisterOnSharedPreferenceChangeListener(mProfileChanged);
        NewsSeenStore.removeListener(mSeenChanged);
        ProjectsContent.removeListener(this);
        mUpdateCard.onPause();
        mJoinButton.removeCallbacks(mBusyWatcher);
        mJoinButton.removeCallbacks(mShowJoining);
        mEvent.removeCallbacks(mTick);
        mNotice.removeCallbacks(mStatusExpiry);
        mNotice.removeCallbacks(mStatusRecheck);
    }

    private void setJoining(boolean joining) {
        mJoinButton.removeCallbacks(mShowJoining);
        mJoinButton.removeCallbacks(mBusyWatcher);
        mJoining = joining;
        applyJoinState();
        // M17: "Katıl" waits too, and its disabled look fades (150 ms) instead of snapping.
        if (mEventJoin.isEnabled() == joining) {
            mEventJoin.setEnabled(!joining);
            float alpha = joining ? 0.45f : 1f;
            if (Motion.enabled(mEventJoin.getContext()) && mEventJoin.isShown()) {
                mEventJoin.animate().alpha(alpha).setDuration(150).setInterpolator(Motion.EASE_OUT).start();
            } else {
                mEventJoin.animate().cancel();
                mEventJoin.setAlpha(alpha);
            }
        }
        if (joining) mJoinButton.postDelayed(mBusyWatcher, 400);
    }

    /**
     * Decision 26 (MOB-POLISH, 0.4.5): on the Projects profile OYNA already is the join (the same checks, the same start),
     * so "Projects'e katıl" shows only while another profile is chosen, as the way back to Projects. A running join says
     * "Hazırlanıyor" where the player pressed it: on that button, or on OYNA (which waits, disabled) on Projects itself.
     */
    private void applyJoinState() {
        boolean projects = ProjectsProfile.KEY.equals(
                LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, ""));
        mJoinButton.setVisibility(projects ? View.GONE : View.VISIBLE);
        // MOB-NEXT (TASTE-2): alone, "Tüm haberler" lines up with the text above it (its 10 dp only part it from the join).
        android.view.ViewGroup.MarginLayoutParams secondary = (android.view.ViewGroup.MarginLayoutParams) mSecondaryButton.getLayoutParams();
        int start = projects ? 0 : Math.round(10 * mSecondaryButton.getResources().getDisplayMetrics().density);
        if (secondary.getMarginStart() != start) {
            secondary.setMarginStart(start);
            mSecondaryButton.setLayoutParams(secondary);
        }
        mJoinButton.setEnabled(!mJoining);
        mJoinButton.setText(mJoining && !projects ? R.string.projects_join_preparing_button : R.string.projects_join);
        hugStartMark(mJoinButton);
        if (mPlayButton instanceof TextView) {
            boolean onPlay = mJoining && projects;
            ((TextView) mPlayButton).setText(onPlay ? R.string.projects_join_preparing_button : R.string.main_play);
            mPlayButton.setEnabled(!onPlay);
        }
    }

    /** The Discord invite from the signed config, else {@code fallback}. */
    public static String discordUrl(String fallback) {
        Snapshot snapshot = ProjectsContent.current();
        LauncherConfig config = snapshot == null ? null : snapshot.config;
        String url = config == null ? null : config.discordUrl();
        return url != null ? url : fallback;
    }

    @Override
    public void onContent(@Nullable Snapshot snapshot, boolean refreshing) {
        if (!mFragment.isAdded()) return;
        mSnapshot = snapshot;
        mRefreshing = refreshing;
        followRecommendedVersion(snapshot);
        refreshModsRow(snapshot);
        long now = System.currentTimeMillis();
        // Reminders follow events Studio moved or hid.
        Reminders.onContent(mFragment.requireContext(), snapshot, now);
        render(now);
    }

    /**
     * Keeps upstream's default profile on the recommended Minecraft version (at start and when a
     * new config recommends another one); a version the player picked stays ({@link DefaultProfiles}).
     */
    private void followRecommendedVersion(@Nullable Snapshot snapshot) {
        LauncherConfig config = snapshot == null ? null : snapshot.config;
        String recommended = DefaultVersion.recommended(config);
        if (recommended.equals(mRecommendedChecked)) return;
        mRecommendedChecked = recommended;
        if (!DefaultProfiles.apply(mFragment.requireContext(), config)) return;
        // A reload alone refreshes the spinner's list, not the selection it shows.
        mVersionSpinner.reloadProfiles();
        String selected = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, "");
        int index = mVersionSpinner.getProfileAdapter().resolveProfileIndex(selected);
        if (index >= 0) mVersionSpinner.setSelection(index);
    }

    // ---- rendering ----

    private static boolean isBlank(String text) {
        return text == null || text.trim().isEmpty();
    }

    private static void setText(TextView view, CharSequence text) {
        if (!TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    private static void show(View view, boolean visible) {
        int visibility = visible ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
    }

    private static String coverKey(NewsFeed.NewsItem item, boolean shown) {
        return shown && item.cover != null ? String.valueOf(item.cover.sha256) : "";
    }

    /** Studio's featured covers and every Discord feed cover are shown on the card. */
    private static boolean showsCover(NewsFeed.NewsItem item) {
        return item.cover != null && (item.featured || item.fromFeed());
    }

    private void render(long now) {
        FragmentActivity activity = mFragment.getActivity();
        if (activity == null) return;
        Snapshot snapshot = mSnapshot;
        HomeContent home = snapshot == null ? null : snapshot.home(now);
        mHome = home;

        LauncherConfig.Maintenance maintenance = snapshot == null || snapshot.config == null ? null : snapshot.config.maintenance;
        boolean maintenanceOn = maintenance != null && maintenance.isActive(now);
        // Studio's maintenance notice wins; the status notice shows only while it has not expired.
        FeedStatus feedStatus = maintenanceOn || home == null ? null : home.status;
        String offline = ProjectsUi.offlineSince(activity, snapshot);

        NewsFeed.NewsItem notes = home == null ? null : home.patchNotes;
        NewsFeed.NewsItem top = null;
        if (home != null) {
            for (NewsFeed.NewsItem item : home.news) {
                // The patch notes tile already shows its article (as the desktop's column does).
                if (notes == null || !item.id.equals(notes.id)) {
                    top = item;
                    break;
                }
            }
            // M17: without a Projects story, Minecraft's newest update fills the place (never the
            // patch notes tile or the event card; content-format.md "Minecraft news").
            if (top == null && !home.minecraft.isEmpty()) top = ProjectsUi.localized(activity, home.minecraft.get(0));
        }
        HomeContent.Event event = home == null || home.events.isEmpty() ? null : home.events.get(0);
        ModsSummary pack = notes == null && mModsSummary != null && mModsSummary.changelog != null ? mModsSummary : null;
        boolean hasContent = top != null || event != null || notes != null || pack != null;

        int state;
        int messageTitle = 0;
        int messageBody = 0;
        boolean retry = false;
        if (hasContent) {
            state = CONTENT;
        } else if (snapshot == null || (mRefreshing && !snapshot.hasContent())) {
            state = SKELETON;
        } else if (snapshot.news != null || ProjectsUi.nothingPublished(snapshot)) {
            state = MESSAGE;
            messageTitle = R.string.projects_news_empty_title;
            messageBody = R.string.projects_news_empty_body;
        } else if (ProjectsUi.updateRequired(snapshot)) {
            state = MESSAGE;
            messageTitle = R.string.projects_news_update_title;
            messageBody = R.string.projects_news_update_body;
        } else {
            state = MESSAGE;
            messageTitle = R.string.projects_news_offline_title;
            messageBody = R.string.projects_news_offline_body;
            retry = true;
        }
        boolean live = event != null && event.isLive(now);
        int others = home == null ? 0 : Math.max(0, home.events.size() - 1);
        boolean eventOpens = event != null && ProjectsUi.eventOpens(home, event);
        String noticeShown = maintenanceOn ? "maintenance\n" + maintenance.title + '\n' + maintenance.message
                : feedStatus != null ? "status\n" + feedStatus.level + '\n' + feedStatus.title + '\n' + feedStatus.message
                + '\n' + (feedStatus.url != null) : null;
        String newsShown = top == null ? null : top.id + '\n' + top.title + '\n' + top.summary + '\n'
                + top.publishedAtMillis() + '\n' + coverKey(top, showsCover(top)) + '\n' + top.isMinecraft();
        String eventShown = event == null ? null : eventKey(event, now);
        String patchShown = notes != null ? "news\n" + notes.id + '\n' + notes.title
                : pack != null ? "pack\n" + pack.packName + '\n' + pack.packVersion + '\n' + pack.changelog : null;
        boolean news = state == CONTENT && top != null;
        boolean allNews = state == SKELETON || (home != null && (!home.news.isEmpty() || !home.minecraft.isEmpty()));
        boolean keyFix = mKeyFixPlan != null && !mKeyFixPlan.isEmpty();
        // M17: a clash to fix, or only push-to-talk without a key (decision B): the offer says which.
        boolean keyFixClash = keyFix && KeyFix.hasClash(mKeyFixPlan);
        String keyFixShown = keyFix ? (keyFixClash ? "clash" : "talk") : null;
        String structure = state + "|" + noticeShown + "|" + (offline != null) + "|" + messageTitle + "|" + retry + "|" + allNews
                + "|" + keyFixShown + "|" + mNotifyOfferDue
                + "|" + (news ? newsShown : "") + "|" + (state == CONTENT ? eventShown + "|" + others + "|" + eventOpens + "|" + patchShown : "");

        boolean changed = mStructure != null && !structure.equals(mStructure);
        if (changed && CardMotion.canAnimate(mSceneRoot)) {
            // Blocks that stay but show something else cross-fade in place.
            if (noticeShown != null && mNotice.getVisibility() == View.VISIBLE && mNoticeShown != null
                    && !mNoticeShown.equals(noticeShown)) {
                CardMotion.crossfade(mNotice);
            }
            if (news && mNews.getVisibility() == View.VISIBLE && mNewsShown != null && !mNewsShown.equals(newsShown)) {
                CardMotion.crossfade(mNews);
            }
            if (state == CONTENT && event != null && mEvent.getVisibility() == View.VISIBLE && mEventShown != null
                    && !mEventShown.equals(eventShown)) {
                CardMotion.crossfade(mEvent);
            }
            if (state == CONTENT && patchShown != null && mPatch.getVisibility() == View.VISIBLE && mPatchShown != null
                    && !mPatchShown.equals(patchShown)) {
                CardMotion.crossfade(mPatch);
            }
            if (keyFixShown != null && mKeyFix.getVisibility() == View.VISIBLE && mKeyFixShown != null
                    && !mKeyFixShown.equals(keyFixShown)) {
                CardMotion.crossfade(mKeyFix);
            }
            CardMotion.beginLayoutChange(mSceneRoot);
        }
        mStructure = structure;

        // The notice and the offline line.
        if (maintenanceOn) bindMaintenance(activity, maintenance);
        else if (feedStatus != null) bindStatus(activity, feedStatus);
        show(mNotice, noticeShown != null);
        mNoticeShown = noticeShown;
        scheduleStatus(feedStatus, now);
        if (offline != null) setText(mStatus, offline);
        show(mStatus, offline != null);

        show(mSkeleton, state == SKELETON);
        show(mMessage, state == MESSAGE);
        // M17: the key fix's offer, whatever the news says. The button names what it does: "Tuş
        // çakışmalarını düzelt" (push-to-talk comes along when it has no key), or "Tuş ata" when that
        // is all there is to fix.
        if (keyFix) {
            setText(mKeyFixTitle, activity.getString(keyFixClash ? R.string.projects_keyfix_title : R.string.projects_keyfix_talk_title));
            setText(mKeyFixBody, activity.getString(keyFixClash ? R.string.projects_keyfix_body : R.string.projects_keyfix_talk_body));
            setText(mKeyFixButton, activity.getString(keyFixClash ? R.string.projects_keyfix_action : R.string.projects_keyfix_bind_action));
        }
        show(mKeyFix, keyFix);
        show(mNotifyOffer, mNotifyOfferDue);
        mKeyFixShown = keyFixShown;
        if (!keyFix) mKeyFixButton.setEnabled(true);
        if (state == MESSAGE) {
            setText(mMessageTitle, activity.getString(messageTitle));
            setText(mMessageBody, activity.getString(messageBody));
        }

        NewsSeen seen = NewsSeenStore.get(activity);

        // The latest story.
        show(mNews, news);
        if (news) bindNews(activity, snapshot, top);
        mNewsShown = news ? newsShown : null;
        mNewsDotItem = bindDot(mNewsDot, mNewsDotItem, news ? top.id : null, news && seen.isNew(top, now));

        // The event card.
        boolean eventVisible = state == CONTENT && event != null;
        show(mEvent, eventVisible);
        mEventBound = eventVisible ? event : null;
        mEventShown = eventVisible ? eventShown : null;
        mEventCount = home == null ? 0 : home.events.size();
        if (eventVisible) bindEvent(activity, event, live, others, eventOpens, now);

        // The patch notes.
        boolean patchVisible = state == CONTENT && patchShown != null;
        show(mPatch, patchVisible);
        mPatchShown = patchVisible ? patchShown : null;
        if (patchVisible) bindPatch(activity, snapshot, notes, pack, now);
        boolean notesShown = patchVisible && notes != null;
        mPatchDotItem = bindDot(mPatchDot, mPatchDotItem, notesShown ? notes.id : null, notesShown && seen.isNew(notes, now));

        if (retry) {
            showSecondary(R.string.projects_retry, v -> ProjectsContent.refresh(mFragment.requireContext(), true), false);
        } else if (allNews) {
            // The dot when news the card does not show is new.
            boolean unseen = false;
            if (home != null) {
                for (NewsFeed.NewsItem item : home.news) {
                    boolean onCard = (news && item.id.equals(top.id)) || (notesShown && item.id.equals(notes.id));
                    if (!onCard && seen.isNew(item, now)) {
                        unseen = true;
                        break;
                    }
                }
            }
            showSecondary(R.string.projects_all_news, v -> openAllNews(), unseen);
        } else {
            show(mSecondaryButton, false);
        }
        bindLinks(activity, snapshot);
        scheduleTick(now);
    }

    /**
     * The wide join button's play mark right before its centred words: a Button draws its start drawable at the padding's
     * edge, so in a wide button the mark sat far left of "Projects'e katıl". The free room goes evenly to both sides.
     */
    private static void hugStartMark(final Button button) {
        Drawable mark = button.getCompoundDrawablesRelative()[0];
        int width = button.getWidth();
        if (mark == null || width == 0) return;
        int content = Math.round(button.getPaint().measureText(button.getText().toString()))
                + mark.getIntrinsicWidth() + button.getCompoundDrawablePadding();
        final int side = Math.max(Math.round(12 * button.getResources().getDisplayMetrics().density), (width - content) / 2);
        if (button.getPaddingStart() == side && button.getPaddingEnd() == side) return;
        button.post(() -> button.setPaddingRelative(side, button.getPaddingTop(), side, button.getPaddingBottom()));
    }

    /** A section's backing: the hairline, under the card's ripple while it opens something. */
    private static void setSectionPressable(View section, boolean pressable) {
        Object current = section.getTag(R.id.projects_section_pressable);
        if (current instanceof Boolean && (Boolean) current == pressable) return;
        section.setTag(R.id.projects_section_pressable, pressable);
        section.setBackground(pressable ? SectionDrawable.pressable(section.getContext())
                : SectionDrawable.divider(section.getContext()));
    }

    /**
     * HOME1 (the desktop's news column row, docs/tasks/home1.md): wiki, Discord and the forum, then the
     * social accounts Studio publishes, as quiet marks in the text colour (no brand colours; gold is
     * the one accent). Each opens its https address; the platform's name is its accessible name and
     * its tooltip. Rebuilt only when the links change.
     */
    private void bindLinks(final FragmentActivity activity, @Nullable Snapshot snapshot) {
        LauncherConfig config = snapshot == null ? null : snapshot.config;
        List<gg.projects.mobile.content.CommunityLinks.Link> links =
                gg.projects.mobile.content.CommunityLinks.of(config == null ? null : config.links);
        StringBuilder key = new StringBuilder();
        for (gg.projects.mobile.content.CommunityLinks.Link link : links) {
            key.append(link.platform.key).append(' ').append(link.url).append('\n');
        }
        String shown = key.toString();
        if (shown.equals(mLinksShown)) return;
        if (mLinksShown != null && mLinks.isShown() && CardMotion.canAnimate(mSceneRoot)) CardMotion.crossfade(mLinks);
        mLinksShown = shown;
        mLinks.removeAllViews();
        float density = activity.getResources().getDisplayMetrics().density;
        // Nine platforms at most; past seven the marks sit closer so the row never wraps at 360 dp.
        int width = Math.round((links.size() > 7 ? 36 : 44) * density);
        int height = Math.round(48 * density);
        boolean social = false;
        for (final gg.projects.mobile.content.CommunityLinks.Link link : links) {
            if (link.platform.social && !social) {
                social = true;
                mLinks.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
            }
            android.widget.ImageButton button = new android.widget.ImageButton(activity);
            button.setImageResource(linkMark(link.platform));
            button.setImageTintList(ContextCompat.getColorStateList(activity, R.color.projects_link_mark));
            button.setBackgroundResource(R.drawable.projects_icon_button_ripple);
            button.setScaleType(ImageView.ScaleType.CENTER);
            button.setContentDescription(link.platform.label);
            if (Build.VERSION.SDK_INT >= 26) button.setTooltipText(link.platform.label);
            Press.attach(button, Press.Style.ICON);
            button.setOnClickListener(v -> ProjectsUi.openUrl(activity, link.url));
            mLinks.addView(button, new LinearLayout.LayoutParams(width, height));
        }
        show(mLinks, !links.isEmpty());
    }

    private static int linkMark(gg.projects.mobile.content.CommunityLinks.Platform platform) {
        switch (platform) {
            case WIKI: return R.drawable.projects_ic_book_open_fill;
            case DISCORD: return R.drawable.projects_ic_brand_discord;
            case FORUM: return R.drawable.projects_ic_chats_fill;
            case INSTAGRAM: return R.drawable.projects_ic_brand_instagram;
            case TIKTOK: return R.drawable.projects_ic_brand_tiktok;
            case YOUTUBE: return R.drawable.projects_ic_brand_youtube;
            case X: return R.drawable.projects_ic_brand_x;
            case TWITCH: return R.drawable.projects_ic_brand_twitch;
            case KICK:
            default: return R.drawable.projects_ic_brand_kick;
        }
    }

    /**
     * Shows {@code dot} for {@code item} while it is new. A dot that goes out while its item stays
     * on screen (the article was opened) fades and keeps its room, so the date beside it does not
     * move; anything else just hides it. Returns the item whose dot is on screen.
     */
    @Nullable
    private static String bindDot(View dot, @Nullable String shownFor, @Nullable String item, boolean isNew) {
        if (isNew) {
            dot.animate().cancel();
            dot.setAlpha(1f);
            dot.setVisibility(View.VISIBLE);
            return item;
        }
        if (item != null && item.equals(shownFor) && dot.getVisibility() != View.GONE) {
            if (dot.getVisibility() == View.VISIBLE && dot.getAlpha() > 0f) {
                if (Motion.enabled(dot.getContext()) && dot.isAttachedToWindow()) {
                    dot.animate().alpha(0f).setDuration(DOT_FADE_MS).setInterpolator(Motion.EASE_OUT)
                            .withEndAction(() -> dot.setVisibility(View.INVISIBLE)).start();
                } else {
                    dot.setVisibility(View.INVISIBLE);
                }
            }
            return item;
        }
        dot.animate().cancel();
        dot.setAlpha(1f);
        dot.setVisibility(View.GONE);
        return null;
    }

    /** Swaps the notice's backing only when it changes (a new drawable would restart its ripple). */
    private void setNoticeBackground(int drawable) {
        if (mNoticeBackground == drawable) return;
        mNoticeBackground = drawable;
        mNotice.setBackgroundResource(drawable);
    }

    private void bindMaintenance(Context context, LauncherConfig.Maintenance maintenance) {
        setNoticeBackground(R.drawable.projects_maintenance_background);
        mNoticeIcon.setImageResource(R.drawable.projects_ic_wrench);
        mNoticeIcon.setImageTintList(ContextCompat.getColorStateList(context, R.color.projects_caution_300));
        setText(mNoticeTitle, isBlank(maintenance.title) ? context.getString(R.string.projects_maintenance_title) : maintenance.title.trim());
        setText(mNoticeMessage, isBlank(maintenance.message) ? "" : maintenance.message.trim());
        show(mNoticeMessage, !isBlank(maintenance.message));
        show(mNoticeLink, false);
        mNotice.setOnClickListener(null);
        mNotice.setClickable(false);
        mNotice.setFocusable(false);
    }

    /** The status page's active problem: the notices' quiet panel, its icon in the error colour for an outage, else gold. */
    private void bindStatus(final FragmentActivity activity, final FeedStatus status) {
        boolean outage = status.level == FeedStatus.Level.OUTAGE;
        setNoticeBackground(R.drawable.projects_maintenance_background);
        mNoticeIcon.setImageResource(outage ? R.drawable.projects_ic_warning_octagon
                : status.level == FeedStatus.Level.DEGRADED ? R.drawable.projects_ic_warning : R.drawable.projects_ic_megaphone);
        mNoticeIcon.setImageTintList(ContextCompat.getColorStateList(activity,
                outage ? R.color.projects_flare_400 : R.color.projects_caution_300));
        setText(mNoticeTitle, status.title.trim());
        setText(mNoticeMessage, status.message.trim());
        show(mNoticeMessage, !isBlank(status.message));
        final String url = status.url;
        boolean link = url != null;
        show(mNoticeLink, link);
        mNotice.setClickable(link);
        mNotice.setFocusable(link);
        mNotice.setOnClickListener(link ? v -> ProjectsUi.openUrl(activity, url) : null);
        if (!link) mNotice.setClickable(false);
    }

    /**
     * While a status notice is on screen: it leaves at its {@code expiresAt} without waiting for a
     * refresh, and the card asks the servers again now and then and shortly before it expires, so it
     * goes soon after the problem is over and stays while the bot keeps renewing it.
     */
    private void scheduleStatus(@Nullable FeedStatus status, long now) {
        mNotice.removeCallbacks(mStatusExpiry);
        mNotice.removeCallbacks(mStatusRecheck);
        if (status == null || !mResumed) return;
        mNotice.postDelayed(mStatusExpiry, Math.max(0, status.expiresAt - now) + 50);
        mNotice.postDelayed(mStatusRecheck, recheckDelay(status, now));
    }

    private static long recheckDelay(FeedStatus status, long now) {
        long beforeExpiry = status.expiresAt - STATUS_RECHECK_BEFORE_EXPIRY_MS - now;
        return Math.max(STATUS_RECHECK_MIN_MS, Math.min(beforeExpiry, STATUS_RECHECK_MS));
    }

    private void recheckStatus() {
        if (!mResumed || !mFragment.isAdded()) return;
        ProjectsContent.refresh(mFragment.requireContext(), true);
        FeedStatus status = mHome == null ? null : mHome.status;
        if (status != null) mNotice.postDelayed(mStatusRecheck, recheckDelay(status, System.currentTimeMillis()));
    }

    /** What the event block shows: a change cross-fades it (it went live, "Katıl" came or went). */
    private static String eventKey(HomeContent.Event event, long now) {
        return event.id + '\n' + event.isLive(now) + '\n' + event.title + '\n' + event.offersJoin(now);
    }

    private void bindNews(final FragmentActivity activity, final Snapshot snapshot, final NewsFeed.NewsItem item) {
        ProjectsUi.bindCategory(mNewsCategory, item);
        // The desktop rows' "Etkinlik" then "3 gün önce", apart by a gap (a date once it is older than a week).
        setText(mNewsDate, ProjectsUi.relative(activity, item.publishedAtMillis(), System.currentTimeMillis()));
        setText(mNewsTitle, item.title);
        setText(mNewsSummary, item.summary);
        show(mNewsSummary, !item.summary.isEmpty());
        mNewsCover.bind(snapshot, item, showsCover(item));
        mNews.setOnClickListener(v -> ProjectsUi.showArticle(activity, snapshot, item));
    }

    private void bindEvent(Context context, final HomeContent.Event event, boolean live, int others, boolean opens, long now) {
        // The block's heading says the state ("Süren etkinlik" / "Sıradaki etkinlik"); no gold, no state chip.
        setText(mEventLabel, context.getString(live ? R.string.projects_event_live : R.string.projects_event_next));
        setText(mEventTitle, event.title);
        show(mEventMore, others > 0);
        if (others > 0) setText(mEventMore, context.getResources().getQuantityString(R.plurals.projects_events_more, others, others));
        boolean article = event.newsId != null && mHome != null && mHome.find(event.newsId) != null;
        show(mEventCaret, opens);
        if (opens) mEventCaret.setImageResource(article ? R.drawable.projects_ic_caret_right : R.drawable.projects_ic_arrow_square_out);
        mEvent.setClickable(opens);
        mEvent.setFocusable(opens);
        setSectionPressable(mEvent, opens);
        // M17: a live event on the server offers "Katıl" in the bell's place (never before it starts).
        boolean joinable = event.offersJoin(now);
        show(mEventJoin, joinable);
        if (joinable) mEventJoin.setContentDescription(context.getString(R.string.projects_event_join) + ", " + event.title);
        // An upcoming event: the bell at the end of its time line.
        show(mEventBell, !live);
        if (!live) {
            boolean set = Reminders.isSet(context, event.id);
            if (mEventBell.isSet() != set) mEventBell.setSet(set, false);
            mEventBell.setOnClickListener(v -> onBell(mEventBell, event));
        }
        updateEventTime(context, now);
    }

    /**
     * The event's time as one sentence, as the desktop's card says it (HOME-TASTE: big ticking digits
     * outshouted the card): "2 saat 14 dakika kaldı", "20 dakika önce başladı", "Cumartesi 20:00'de
     * başlıyor".
     */
    private void updateEventTime(Context context, long now) {
        HomeContent.Event event = mEventBound;
        if (event == null) return;
        setText(mEventWhen, ProjectsUi.eventTime(context, event, now));
    }

    private void bindPatch(final FragmentActivity activity, final Snapshot snapshot, @Nullable final NewsFeed.NewsItem notes,
                           @Nullable ModsSummary pack, long now) {
        List<String> lines;
        if (notes != null) {
            // One link to the article ("Tamamını oku"): its title, when, and two highlights.
            setText(mPatchTitle, notes.title);
            setText(mPatchMeta, ProjectsUi.relative(activity, notes.publishedAtMillis(), now));
            show(mPatchWhenRow, true);
            show(mPatchRead, true);
            lines = NewsText.newsHighlights(notes.body, notes.summary, 2);
            mPatch.setClickable(true);
            mPatch.setFocusable(true);
            setSectionPressable(mPatch, true);
            mPatch.setOnClickListener(v -> ProjectsUi.showArticle(activity, snapshot, notes));
        } else {
            // The pack's changelog: its version as the title, no time and no link (the desktop's).
            String name = pack.packName == null ? "" : pack.packName;
            String version = pack.packVersion == null ? "" : pack.packVersion;
            setText(mPatchTitle, activity.getString(R.string.projects_pack_version, name, version).trim());
            show(mPatchWhenRow, false);
            show(mPatchRead, false);
            lines = NewsText.highlights(pack.changelog, 4);
            mPatch.setOnClickListener(null);
            mPatch.setClickable(false);
            mPatch.setFocusable(false);
            setSectionPressable(mPatch, false);
        }
        String joined = TextUtils.join("\n", lines);
        if (joined.equals(mPatchLinesShown)) return;
        mPatchLinesShown = joined;
        mPatchLines.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(activity);
        for (String line : lines) {
            View row = inflater.inflate(R.layout.item_projects_patch_line, mPatchLines, false);
            ((TextView) row.findViewById(R.id.projects_patch_line_text)).setText(line);
            mPatchLines.addView(row);
        }
        show(mPatchLines, !lines.isEmpty());
    }

    private void scheduleTick(long now) {
        mEvent.removeCallbacks(mTick);
        HomeContent.Event event = mEventBound;
        if (!mResumed || event == null) return;
        long delay;
        if (event.isLive(now) && !event.openEnded) {
            // The words round down: they change just past each whole minute, each second in the last one.
            long left = Math.max(0, event.endsAt - now);
            delay = left > 60_000 ? left % 60_000 + 1 : left % 1000 + 1;
        } else {
            // "20 dakika önce başladı" moves once a minute; "Yarın …" becomes "Bugün …" at midnight.
            delay = 60_000 - now % 60_000 + 1;
        }
        long boundary = HomeContent.nextBoundary(mHome == null ? new ArrayList<HomeContent.Event>() : mHome.events, now);
        if (boundary > 0) delay = Math.min(delay, Math.max(20, boundary - now + 20));
        mEvent.postDelayed(mTick, Math.max(20, delay));
    }

    /** When the sentence changes; when an event starts or ends, the card re-orders itself on time. */
    private void tick() {
        if (!mFragment.isAdded() || mHome == null) return;
        long now = System.currentTimeMillis();
        List<HomeContent.Event> order = HomeContent.cardEvents(mHome.events, now);
        HomeContent.Event first = order.isEmpty() ? null : order.get(0);
        String shown = first == null ? null : eventKey(first, now);
        if (order.size() != mEventCount || (shown == null ? mEventShown != null : !shown.equals(mEventShown))) {
            render(now);
            return;
        }
        updateEventTime(mFragment.requireContext(), now);
        scheduleTick(now);
    }

    private void openEvent() {
        HomeContent.Event event = mEventBound;
        FragmentActivity activity = mFragment.getActivity();
        if (event == null || activity == null || mHome == null) return;
        ProjectsUi.openEvent(activity, mSnapshot, mHome, event);
    }

    private void showOtherEvents() {
        FragmentActivity activity = mFragment.getActivity();
        if (activity == null || mHome == null || mHome.events.size() < 2) return;
        long now = System.currentTimeMillis();
        List<HomeContent.Event> order = HomeContent.cardEvents(mHome.events, now);
        if (order.size() < 2) return;
        ProjectsUi.showOtherEvents(activity, mSnapshot, mHome, order.subList(1, order.size()), now, this);
    }

    // ---- reminders ----

    /**
     * The "Hatırlat" bell: sets or removes the event's reminder. Setting one needs notifications:
     * on Android 13 and newer the permission is asked for now (never before a bell is tapped), and
     * when notifications are off for good the player is offered the settings instead.
     */
    @Override
    public void onBell(ReminderBellView bell, HomeContent.Event event) {
        FragmentActivity activity = mFragment.getActivity();
        if (activity == null) return;
        if (Reminders.isSet(activity, event.id)) {
            Reminders.toggle(activity, event);
            bell.setSet(false, true);
            return;
        }
        Reminders.ensureChannel(activity);
        if (Reminders.canNotify(activity)) {
            setReminder(activity, bell, event);
        } else if (Build.VERSION.SDK_INT >= 33 && mNotificationPermission != null
                && ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            mPendingBell = new PendingBell(bell, event);
            // M18 (0.1.9): Android asks now; the card's own question would only repeat it.
            LauncherPreferences.DEFAULT_PREF.edit().putBoolean(KEY_NOTIFY_OFFER_DONE, true).apply();
            if (mNotifyOfferDue) {
                mNotifyOfferDue = false;
                render(System.currentTimeMillis());
            }
            mNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            showNotificationsOff(activity);
        }
    }

    /** The answer to the notification permission asked for by {@link #onBell} or by a first start. */
    public void onNotificationPermission(boolean granted) {
        if (sOfferAsked) {
            // M18 (0.1.9): the card's question: the card is already gone, whatever the answer.
            sOfferAsked = false;
            return;
        }
        int start = sStartAfterPermission;
        if (start != 0) {
            // M18: the start goes on whatever the answer; without notifications the home screen tells
            // how it went when the player is back (JoinOutcome).
            sStartAfterPermission = 0;
            if (!mFragment.isAdded() || mFragment.getView() == null) return;
            join(start == START_FROM_JOIN ? mJoinButton : start == START_FROM_EVENT ? mEventJoin : mPlayButton);
            return;
        }
        PendingBell pending = mPendingBell;
        mPendingBell = null;
        FragmentActivity activity = mFragment.getActivity();
        if (pending == null || activity == null || !mFragment.isAdded()) return;
        if (granted && Reminders.canNotify(activity)) {
            setReminder(activity, pending.bell, pending.event);
        } else if (granted || !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)) {
            // Android will not ask again (or only this app's reminders are off): the settings can.
            showNotificationsOff(activity);
        } else {
            Toast.makeText(activity, R.string.projects_reminder_needs_notifications, Toast.LENGTH_SHORT).show();
        }
    }

    private void setReminder(final FragmentActivity activity, final ReminderBellView bell, HomeContent.Event event) {
        if (!Reminders.toggle(activity, event)) return;
        bell.setSet(true, true);
        if (EventReminders.ringsAt(event.startsAt) <= System.currentTimeMillis()) {
            // Less than five minutes left: the reminder itself comes at once.
            Reminders.tellInApp(activity);
        } else if (Reminders.takeFirstExplanation(activity)) {
            // A beat after the bell, so the swing is not held back by the message appearing.
            bell.postDelayed(() -> {
                if (mFragment.isAdded()) Toast.makeText(activity, R.string.projects_reminder_explained, Toast.LENGTH_LONG).show();
            }, 180);
        }
    }

    private static void showNotificationsOff(final FragmentActivity activity) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.projects_reminder_notifications_off_title)
                .setMessage(R.string.projects_reminder_notifications_off)
                .setPositiveButton(R.string.projects_open_settings, (d, w) -> openNotificationSettings(activity))
                .setNegativeButton(R.string.projects_not_now, null)
                .show();
    }

    /** The reminder channel's settings when only it is off, else the app's notification settings. */
    private static void openNotificationSettings(FragmentActivity activity) {
        Intent intent;
        if (Build.VERSION.SDK_INT >= 26) {
            boolean channel = Reminders.channelBlocked(activity);
            intent = new Intent(channel ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS : Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
            if (channel) intent.putExtra(Settings.EXTRA_CHANNEL_ID, "projects_event_reminders");
        } else {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.getPackageName(), null));
        }
        try {
            activity.startActivity(intent);
        } catch (RuntimeException e) {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.getPackageName(), null)));
        }
    }

    // ---- actions ----

    private void showSecondary(int label, View.OnClickListener listener, boolean dot) {
        Context context = mSecondaryButton.getContext();
        setText(mSecondaryButton, context.getString(label));
        mSecondaryButton.setOnClickListener(listener);
        Drawable[] current = mSecondaryButton.getCompoundDrawablesRelative();
        if ((current[0] != null) != dot) {
            mSecondaryButton.setCompoundDrawablesRelativeWithIntrinsicBounds(dot ? mAllNewsDot : null, null, null, null);
            mSecondaryButton.setCompoundDrawablePadding(dot ? Math.round(7 * context.getResources().getDisplayMetrics().density) : 0);
        }
        mSecondaryButton.setContentDescription(dot ? context.getString(R.string.projects_all_news_new) : null);
        show(mSecondaryButton, true);
    }

    private void openAllNews() {
        Tools.swapFragment(mFragment.requireActivity(), ProjectsNewsFragment.class, ProjectsNewsFragment.TAG, null);
    }

    public void openMods() {
        Tools.swapFragment(mFragment.requireActivity(), ProjectsModsFragment.class, ProjectsModsFragment.TAG, null);
    }

    /** The "Modlar" row: shown while a pack is published, with the number of mods on and "Yeni". */
    private void refreshModsRow(@Nullable Snapshot snapshot) {
        boolean published = snapshot != null && snapshot.index != null && snapshot.index.packs != null
                && !snapshot.index.packs.isEmpty();
        final int token = ++mModsToken;
        if (!published) {
            mModsRow.setVisibility(View.GONE);
            mModsSummary = null;
            return;
        }
        if (mModsRow.getVisibility() != View.VISIBLE) {
            mModsCount.setText(null);
            mModsBadge.setVisibility(View.GONE);
            mModsRow.setVisibility(View.VISIBLE);
        }
        ModsSummary.load(mFragment.requireContext(), snapshot, summary -> {
            if (token != mModsToken || !mFragment.isAdded()) return;
            String before = mModsSummary == null ? null : mModsSummary.changelog;
            mModsSummary = summary;
            String after = summary == null ? null : summary.changelog;
            // The patch notes tile falls back to the pack's changelog.
            if (before == null ? after != null : !before.equals(after)) render(System.currentTimeMillis());
            if (summary != null && !summary.hasItems) {
                mModsRow.setVisibility(View.GONE);
                return;
            }
            if (summary == null || summary.enabled < 0) {
                mModsCount.setText(null);
                mModsBadge.setVisibility(View.GONE);
                return;
            }
            mModsCount.setText(mFragment.getResources().getQuantityString(R.plurals.projects_mods_on_count, summary.enabled, summary.enabled));
            mModsBadge.setVisibility(summary.hasNews() ? View.VISIBLE : View.GONE);
        });
    }

    /** One short line for what the sync before a launch adopted or could not do. */
    @Nullable
    static String noticeText(android.content.Context context, @Nullable SyncNotice notice) {
        if (notice == null) return null;
        if (notice.droppedMinecraft != null) return context.getString(R.string.projects_notice_dropped, notice.droppedMinecraft);
        if (notice.updateWaits) return context.getString(R.string.projects_notice_update_waits);
        List<String> parts = new ArrayList<>();
        if (notice.changes.size() == 1) {
            SyncNotice.Change change = notice.changes.get(0);
            if (!change.requiredBy.isEmpty()) {
                parts.add(context.getString(R.string.projects_notice_required, change.title, join(change.requiredBy)));
            } else if (PackState.MANUAL_REMOVED.equals(change.change)) {
                parts.add(context.getString(R.string.projects_notice_removed, change.title));
            } else if (PackState.MANUAL_DISABLED.equals(change.change)) {
                parts.add(context.getString(R.string.projects_notice_disabled, change.title));
            } else if (PackState.MANUAL_ENABLED.equals(change.change)) {
                parts.add(context.getString(R.string.projects_notice_enabled, change.title));
            } else if (PackState.MANUAL_REPLACED.equals(change.change)) {
                parts.add(context.getString(R.string.projects_notice_replaced, change.title));
            }
        } else if (notice.changes.size() > 1) {
            parts.add(context.getResources().getQuantityString(R.plurals.projects_notice_many, notice.changes.size(), notice.changes.size()));
        }
        if (notice.reset) parts.add(context.getString(R.string.projects_notice_reset));
        if (notice.issues > 0) parts.add(context.getString(R.string.projects_notice_issues));
        return parts.isEmpty() ? null : join(parts, " ");
    }

    private static String join(List<String> parts) {
        return join(parts, ", ");
    }

    private static String join(List<String> parts, String separator) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) out.append(separator);
            out.append(part);
        }
        return out.toString();
    }

    /** "Projects'e katıl" without a tap: "Tekrar başlat" after Sodium kept the game from starting. */
    public void joinNow() {
        join(mJoinButton);
    }

    /**
     * M16: OYNA on the Projects profile. It goes through the join, so the pack is installed and in
     * step before the game starts (before, OYNA on a profile that had never joined started plain
     * vanilla). {@code playButton} gets the press's answer, the card's button shows the join running.
     */
    public void playThroughJoin(View playButton) {
        join(playButton);
    }

    /** M18: profiles the player chose to play although they have no mods ("Yine de oyna"). */
    private static final String KEY_MODLESS_CONFIRMED = "projects_modless_profiles_confirmed";

    /**
     * M18: OYNA on a profile of the player's own that runs a mod loader with no mods in its folder, such
     * as upstream's "Fabric" profile from the profile list (the 0.1.7 tester's report: "Fabric 26.1.2"
     * chosen, every mod ticked in "Modlar", no mods in the game). The pack's mods are only in the
     * Projects profile, so Play asks once per such profile: "Projects ile oyna" starts Projects as OYNA
     * does, "Yine de oyna" starts this profile and is remembered. Returns true when the question took
     * over the press ({@link PlayChoice#offerProjects}).
     */
    public boolean offerProjectsInstead(final View playButton) {
        final FragmentActivity activity = mFragment.getActivity();
        if (activity == null || !mFragment.isAdded()) return false;
        final String current = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, "");
        if (current.isEmpty() || ProjectsProfile.KEY.equals(current)) return false;
        if (LauncherProfiles.mainProfileJson == null || LauncherProfiles.mainProfileJson.profiles == null) return false;
        MinecraftProfile profile = LauncherProfiles.mainProfileJson.profiles.get(current);
        if (profile == null) return false;
        Snapshot snapshot = ProjectsContent.current();
        boolean published = snapshot != null && snapshot.index != null && snapshot.index.packs != null && !snapshot.index.packs.isEmpty();
        Set<String> confirmed = LauncherPreferences.DEFAULT_PREF.getStringSet(KEY_MODLESS_CONFIRMED, Collections.<String>emptySet());
        boolean hasMods = false;
        if (published && !confirmed.contains(current) && VersionLabel.isModLoader(profile.lastVersionId)) {
            hasMods = PlayChoice.hasModFiles(new File(Tools.getGameDirPath(profile), "mods").list());
        }
        if (!PlayChoice.offerProjects(profile.lastVersionId, hasMods, published, confirmed.contains(current))) return false;
        new AlertDialog.Builder(activity)
                .setTitle(R.string.projects_modless_title)
                .setMessage(R.string.projects_modless_body)
                .setPositiveButton(R.string.projects_modless_play_projects, (d, w) -> {
                    if (!mFragment.isAdded() || mFragment.getView() == null) return;
                    // The play bar shows Projects at once when it exists; a first join creates and selects it.
                    if (LauncherProfiles.mainProfileJson != null && LauncherProfiles.mainProfileJson.profiles != null
                            && LauncherProfiles.mainProfileJson.profiles.containsKey(ProjectsProfile.KEY)) {
                        select(ProjectsProfile.KEY);
                    }
                    join(playButton);
                })
                .setNegativeButton(R.string.projects_modless_play_anyway, (d, w) -> {
                    Set<String> keys = new HashSet<>(LauncherPreferences.DEFAULT_PREF.getStringSet(KEY_MODLESS_CONFIRMED,
                            Collections.<String>emptySet()));
                    keys.add(current);
                    LauncherPreferences.DEFAULT_PREF.edit().putStringSet(KEY_MODLESS_CONFIRMED, keys).apply();
                    ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
                })
                .show();
        return true;
    }

    private void join(View pressed) {
        FragmentActivity activity = mFragment.requireActivity();
        // M14: the press confirms when the join starts and rejects (a short shake) when it cannot.
        if (ProjectsJoin.isBusy()) {
            PlayButtons.reject(pressed);
            Toast.makeText(activity, R.string.projects_join_busy, Toast.LENGTH_SHORT).show();
            return;
        }
        if (ProgressLayout.hasProcesses()) {
            PlayButtons.reject(pressed);
            Toast.makeText(activity, R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return;
        }
        if (PojavProfile.getCurrentProfileContent(activity, null) == null) {
            // No account yet: ask for one first, as Play does, instead of downloading the pack
            // and asking afterwards. Any account will do, an offline one too.
            PlayButtons.reject(pressed);
            Toast.makeText(activity, R.string.no_saved_accounts, Toast.LENGTH_LONG).show();
            ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true);
            return;
        }
        // M18: the first start asks Android once whether the app may notify: a start can download for
        // minutes, and "Projects hazır" is how a player who left meanwhile learns it is done (Android 13+
        // hides it until allowed, and the app no longer asks at its first start). The start follows the
        // answer, whatever it is.
        if (askNotificationsFirst(activity, pressed)) return;
        // M17: the offer of the key fix was seen before a game; it does not come back.
        if (mKeyFix.getVisibility() == View.VISIBLE) markKeyFixOffered();
        // M17: the outcome goes to whichever home screen is up when it comes (JoinOutcome): the game
        // starts only while the player is on it; away, a notification tells how it went.
        final Context app = activity.getApplicationContext();
        boolean started = ProjectsJoin.start(activity, new ProjectsJoin.Callback() {
            @Override
            public void onReady(String profileKey, @Nullable SyncNotice notice) {
                JoinOutcome.ready(app, profileKey, notice);
            }

            @Override
            public void onFinishLoaderInstall() {
                JoinOutcome.finishLoader(app);
            }

            @Override
            public void onFailed(boolean network, String details) {
                JoinOutcome.failed(app, network, false, details);
            }
        });
        if (started) {
            // A disabled face draws no sheen: the button turns to "Hazırlanıyor" once it has crossed.
            // A second tap meanwhile meets the busy check above. A press on OYNA sheens OYNA, and the
            // card's button shows the join at once.
            boolean sheen = PlayButtons.confirm(pressed);
            // Decision 26: on the Projects profile OYNA turns to "Hazırlanıyor" itself, after its sheen as well.
            if (sheen && (pressed == mJoinButton || pressed == mPlayButton)) mJoinButton.postDelayed(mShowJoining, PlayButtonDrawable.SHEEN_MS);
            else setJoining(true);
        }
    }

    /**
     * M18: on Android 13+, while the app may not notify, the first Projects start shows Android's own
     * question first (once; never at the app's start, Decision 10) and starts when it is answered
     * ({@link #onNotificationPermission}). Returns true when the start waits for that answer.
     */
    private boolean askNotificationsFirst(FragmentActivity activity, View pressed) {
        if (mNotificationPermission == null || !NotifyAsk.startAsks(Build.VERSION.SDK_INT, !JoinOutcome.needsPermission(activity),
                LauncherPreferences.DEFAULT_PREF.getBoolean(KEY_START_NOTIFY_ASKED, false))) {
            return false;
        }
        LauncherPreferences.DEFAULT_PREF.edit().putBoolean(KEY_START_NOTIFY_ASKED, true)
                .putBoolean(KEY_NOTIFY_OFFER_DONE, true).apply();
        // M18 (0.1.9): the card's question, if it was still there, gives way to this one.
        if (mNotifyOfferDue) {
            mNotifyOfferDue = false;
            render(System.currentTimeMillis());
        }
        sStartAfterPermission = pressed == mJoinButton ? START_FROM_JOIN : pressed == mEventJoin ? START_FROM_EVENT : START_FROM_PLAY;
        try {
            mNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
            // The reason in one line under Android's question; no screen of our own in front of it.
            Toast.makeText(activity, R.string.projects_notify_reason, Toast.LENGTH_LONG).show();
            return true;
        } catch (RuntimeException e) {
            // No question could be shown: start at once.
            sStartAfterPermission = 0;
            return false;
        }
    }

    /**
     * M18 (0.1.9): the card asks on the home screen, once: Android 13+, notifications not allowed, and
     * neither the card nor a Projects start asked before. It stays until it is answered, set aside or a
     * start asks instead; allowed in Android's settings meanwhile, it goes on the next visit.
     */
    private boolean notifyOfferDue(Context context) {
        if (mNotificationPermission == null) return false;
        return NotifyAsk.offerDue(Build.VERSION.SDK_INT, !JoinOutcome.needsPermission(context),
                LauncherPreferences.DEFAULT_PREF.getBoolean(KEY_NOTIFY_OFFER_DONE, false),
                LauncherPreferences.DEFAULT_PREF.getBoolean(KEY_START_NOTIFY_ASKED, false));
    }

    /** "İzin ver": Android's own question now. The card goes, and no start asks again, whatever the answer. */
    private void allowNotificationsFromOffer() {
        LauncherPreferences.DEFAULT_PREF.edit().putBoolean(KEY_NOTIFY_OFFER_DONE, true)
                .putBoolean(KEY_START_NOTIFY_ASKED, true).apply();
        mNotifyOfferDue = false;
        render(System.currentTimeMillis());
        if (mNotificationPermission == null) return;
        sOfferAsked = true;
        try {
            mNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } catch (RuntimeException e) {
            sOfferAsked = false;
        }
    }

    /**
     * "Şimdi değil" (×): the card never comes back. The first Projects start still asks once (the lead's
     * fallback): the moment a download may start is the "later" the player asked for.
     */
    private void setNotifyOfferAside() {
        LauncherPreferences.DEFAULT_PREF.edit().putBoolean(KEY_NOTIFY_OFFER_DONE, true).apply();
        mNotifyOfferDue = false;
        render(System.currentTimeMillis());
    }

    // ---- JoinOutcome.Home (M17) ----

    @Override
    public void launch(String profileKey, @Nullable SyncNotice notice) {
        FragmentActivity activity = mFragment.getActivity();
        if (activity == null || !mFragment.isAdded()) return;
        String text = noticeText(activity, notice);
        if (text != null) Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
        launch(profileKey);
    }

    @Override
    public void showFailure(JoinOutcome.Failure failure) {
        FragmentActivity activity = mFragment.getActivity();
        if (activity == null || !mFragment.isAdded()) return;
        // M18: one tap starts it again (the join retries every step: the pack, the loader, the game files).
        ProjectsUi.showError(activity, R.string.projects_join_failed_title, JoinOutcome.message(failure), failure.details, () -> {
            if (mFragment.isAdded() && mFragment.getView() != null) join(mPlayButton);
        });
    }

    @Override
    public void showFinishLoader() {
        FragmentActivity activity = mFragment.getActivity();
        if (activity == null || !mFragment.isAdded()) return;
        new AlertDialog.Builder(activity)
                .setTitle(R.string.projects_join_finish_loader_title)
                .setMessage(R.string.projects_join_finish_loader)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /**
     * Back after a start finished while the player was away: the Projects profile is the chosen one,
     * a short line says it is ready, and one sheen crosses Play once the screen has settled, so the
     * eye finds where to press. No haptic: nothing was pressed.
     */
    @Override
    public void showReady(@Nullable SyncNotice notice) {
        FragmentActivity activity = mFragment.getActivity();
        if (activity == null || !mFragment.isAdded()) return;
        select(ProjectsProfile.KEY);
        String text = noticeText(activity, notice);
        Toast.makeText(activity, text != null ? text : activity.getString(R.string.projects_ready_title),
                text != null ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
        final Context context = activity;
        mPlayButton.postDelayed(() -> {
            if (!mResumed || !mPlayButton.isShown()) return;
            if (mPlayButton.getBackground() instanceof PlayButtonDrawable) {
                ((PlayButtonDrawable) mPlayButton.getBackground()).sheen(context);
            }
        }, 420);
    }

    /** The profile the spinner shows and Play starts, written down for the game process. */
    private void select(String profileKey) {
        if (!mFragment.isAdded() || mFragment.getView() == null) return;
        mVersionSpinner.reloadProfiles();
        int index = mVersionSpinner.getProfileAdapter().resolveProfileIndex(profileKey);
        if (index >= 0) mVersionSpinner.setProfileSelection(index);
        // The game runs in another process: write the selection to disk before it starts.
        LauncherPreferences.DEFAULT_PREF.edit()
                .putString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, profileKey)
                .commit();
    }

    /**
     * Selects the Projects profile and starts it the way Play does, so upstream's launch checks all
     * apply (not through Play's click: Play itself may send the Projects profile here, REVIEW1 A2).
     */
    private void launch(String profileKey) {
        if (!mFragment.isAdded() || mFragment.getView() == null) return;
        select(profileKey);
        ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
    }

    // ---- the key fix (M17) ----

    /**
     * Looks at the Projects profile's options.txt off the main thread: a fix asked for in the game is
     * made now that the game is closed (with "Geri al"); otherwise the fix is offered once, for a clash
     * or for push-to-talk without a key.
     */
    private void checkKeyFix() {
        final Context app = mFragment.requireContext().getApplicationContext();
        final boolean offered = keyFixOffered();
        final int token = ++mKeyFixToken;
        // A fix made while no home screen could show it (the menu left meanwhile) is shown now.
        KeyFixer.Applied unshown = sUnshownFix;
        sUnshownFix = null;
        if (unshown != null) showFixed(unshown);
        KeyFixer.run(() -> {
            File gameDir = ProjectsProfile.knownGameDir();
            KeyFixer.Applied applied = null;
            List<KeyFix.Change> plan = null;
            if (!KeyFixer.gameRunning(app)) applied = KeyFixer.applyQueued(app, gameDir);
            if (applied == null && !offered && !KeyFixer.queued(app, gameDir)) {
                List<KeyFix.Change> changes = KeyFixer.plan(app, gameDir);
                if (!changes.isEmpty()) plan = changes;
            }
            final KeyFixer.Applied done = applied;
            final List<KeyFix.Change> offer = plan;
            MAIN.post(() -> {
                // The file changed: the player hears of it and gets "Geri al", here or on the next visit.
                if (done != null) {
                    markKeyFixOffered();
                    if (mResumed && mFragment.isAdded()) showFixed(done);
                    else sUnshownFix = done;
                }
                if (token != mKeyFixToken || !mFragment.isAdded()) return;
                mKeyFixPlan = offer;
                render(System.currentTimeMillis());
            });
        });
    }

    /**
     * "Tuş çakışmalarını düzelt": the offer folds away and the bar says what happened, with "Geri al".
     * While the game runs (it keeps its keys in memory) the fix waits for it to close.
     */
    private void fixKeys() {
        if (mKeyFixPlan == null) return;
        mKeyFixButton.setEnabled(false);
        final boolean offeredClash = KeyFix.hasClash(mKeyFixPlan);
        final Context app = mFragment.requireContext().getApplicationContext();
        final int token = ++mKeyFixToken;
        KeyFixer.run(() -> {
            File gameDir = ProjectsProfile.knownGameDir();
            KeyFixer.Applied applied = null;
            boolean queued = false;
            boolean failed = false;
            try {
                if (KeyFixer.gameRunning(app)) {
                    KeyFixer.queue(app, gameDir);
                    queued = true;
                } else {
                    applied = KeyFixer.apply(app, gameDir);
                }
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("ProjectsKeyFix", "fix not made", e);
                failed = true;
            }
            final KeyFixer.Applied done = applied;
            final boolean waits = queued;
            final boolean broke = failed;
            MAIN.post(() -> {
                if (!mFragment.isAdded()) {
                    // Left meanwhile: the next visit shows the fix with its "Geri al".
                    if (done != null) {
                        markKeyFixOffered();
                        sUnshownFix = done;
                    }
                    return;
                }
                if (broke) {
                    // The file could not be written: the offer stays, the button can be pressed again.
                    Haptics.reject(mKeyFixButton);
                    mKeyFixButton.setEnabled(true);
                    Toast.makeText(mFragment.requireContext(), R.string.projects_keyfix_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                markKeyFixOffered();
                if (token == mKeyFixToken) {
                    mKeyFixPlan = null;
                    render(System.currentTimeMillis());
                }
                if (done != null) {
                    Haptics.confirm(mKeyFixButton);
                    showFixed(done);
                } else if (waits && mUndoBar != null) {
                    Haptics.confirm(mKeyFixButton);
                    mUndoBar.show(mFragment.getString(R.string.projects_keyfix_queued), () -> {
                        KeyFixer.run(() -> KeyFixer.unqueue(app));
                        mUndoBar.showResult(mFragment.getString(R.string.projects_keyfix_undone), R.drawable.projects_ic_keyboard);
                    });
                } else if (mUndoBar != null) {
                    // Nothing to fix any more (the keys were changed in the game meanwhile).
                    mUndoBar.show(mFragment.getString(offeredClash ? R.string.projects_keyfix_done : R.string.projects_keyfix_bound), null);
                }
            });
        });
    }

    /**
     * "Tuş çakışmaları düzeltildi" ("Bas-konuş tuşu atandı" when push-to-talk was all) with "Geri al",
     * which puts the old keys back.
     */
    private void showFixed(final KeyFixer.Applied applied) {
        int done = KeyFix.hasClash(applied.changes) ? R.string.projects_keyfix_done : R.string.projects_keyfix_bound;
        if (mUndoBar == null) {
            Toast.makeText(mFragment.requireContext(), done, Toast.LENGTH_SHORT).show();
            return;
        }
        final Context app = mFragment.requireContext().getApplicationContext();
        mUndoBar.show(mFragment.getString(done), () -> KeyFixer.run(() -> {
            boolean undone;
            try {
                undone = KeyFixer.undo(app, applied);
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("ProjectsKeyFix", "fix not taken back", e);
                undone = false;
            }
            final boolean back = undone;
            MAIN.post(() -> {
                if (!mFragment.isAdded()) return;
                if (back) mUndoBar.showResult(mFragment.getString(R.string.projects_keyfix_undone), R.drawable.projects_ic_keyboard);
                else mUndoBar.dismiss();
            });
        }));
    }

    /** "Şimdi değil": the offer folds away and does not come back (the MODLAR key still offers the fix). */
    private void setKeyFixAside() {
        markKeyFixOffered();
        mKeyFixToken++;
        mKeyFixPlan = null;
        render(System.currentTimeMillis());
    }

    private static boolean keyFixOffered() {
        return LauncherPreferences.DEFAULT_PREF.getBoolean(KEY_FIX_OFFERED, false);
    }

    private static void markKeyFixOffered() {
        if (!keyFixOffered()) LauncherPreferences.DEFAULT_PREF.edit().putBoolean(KEY_FIX_OFFERED, true).apply();
    }
}
